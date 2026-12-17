package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.InspectionExecuteReq;
import com.lastwill.ops.dto.InspectionPlanReq;
import com.lastwill.ops.dto.InspectionPlanVo;
import com.lastwill.ops.dto.InspectionRecordVo;
import com.lastwill.ops.entity.CmSite;
import com.lastwill.ops.entity.InspectionPlan;
import com.lastwill.ops.entity.InspectionRecord;
import com.lastwill.ops.repository.CmSiteRepository;
import com.lastwill.ops.repository.InspectionPlanRepository;
import com.lastwill.ops.repository.InspectionRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
public class InspectionService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyMMddHHmmss");
    private static final Set<String> CYCLES = Set.of("DAILY", "WEEKLY", "MONTHLY");
    private static final Set<String> STATUSES = Set.of("ENABLED", "PAUSED");
    private static final Set<String> RESULTS = Set.of("NORMAL", "ABNORMAL");

    private final InspectionPlanRepository planRepository;
    private final InspectionRecordRepository recordRepository;
    private final CmSiteRepository siteRepository;
    private final OpLogService opLogService;

    public InspectionService(InspectionPlanRepository planRepository,
                             InspectionRecordRepository recordRepository,
                             CmSiteRepository siteRepository,
                             OpLogService opLogService) {
        this.planRepository = planRepository;
        this.recordRepository = recordRepository;
        this.siteRepository = siteRepository;
        this.opLogService = opLogService;
    }

    public List<InspectionPlanVo> list() {
        Map<Long, String> sites = siteRepository.findByDeleted(0).stream()
                .collect(Collectors.toMap(CmSite::getId, CmSite::getSiteName));
        Map<Long, InspectionRecord> latest = new HashMap<>();
        for (InspectionRecord r : recordRepository.findTop200ByOrderByExecuteTimeDescIdDesc()) {
            latest.putIfAbsent(r.getPlanId(), r);
        }
        return planRepository.findActive().stream().map(p -> toVo(p, sites, latest.get(p.getId()))).toList();
    }

    public List<InspectionRecordVo> records(Long planId) {
        List<InspectionRecord> list = planId == null
                ? recordRepository.findTop200ByOrderByExecuteTimeDescIdDesc()
                : recordRepository.findByPlanIdOrderByExecuteTimeDescIdDesc(planId);
        return list.stream().map(InspectionService::toRecordVo).toList();
    }

    @Transactional
    public InspectionRecordVo execute(Long planId, InspectionExecuteReq req) {
        InspectionPlan plan = planRepository.findByIdAndDeleted(planId, 0)
                .orElseThrow(() -> new BizException(404, "巡检计划不存在"));
        if (!"ENABLED".equals(plan.getStatus())) {
            throw new BizException("巡检计划已暂停，不能执行");
        }
        if (!RESULTS.contains(req.result())) {
            throw new BizException("巡检结果只能是 NORMAL / ABNORMAL");
        }
        String issue = req.issueDesc() == null || req.issueDesc().isBlank() ? null : req.issueDesc().trim();
        if ("ABNORMAL".equals(req.result()) && issue == null) {
            throw new BizException("异常结果需填写异常描述");
        }
        InspectionRecord record = new InspectionRecord();
        record.setPlanId(plan.getId());
        record.setPlanNo(plan.getPlanNo());
        record.setPlanName(plan.getPlanName());
        record.setExecutorName(req.executorName().trim());
        record.setResult(req.result());
        record.setSummary(req.summary().trim());
        record.setIssueDesc(issue);
        record.setExecuteTime(LocalDateTime.now());
        record = recordRepository.save(record);

        LocalDate base = LocalDate.now();
        LocalDate next = switch (plan.getCycleType()) {
            case "DAILY" -> base.plusDays(1);
            case "MONTHLY" -> base.plusMonths(1);
            default -> base.plusWeeks(1);
        };
        plan.setNextRunDate(next);
        planRepository.save(plan);

        opLogService.record("inspection", "execute", plan.getId(),
                "执行巡检计划 " + plan.getPlanNo() + "，结果 " + ("NORMAL".equals(req.result()) ? "正常" : "异常")
                        + "，执行人 " + record.getExecutorName());
        return toRecordVo(record);
    }

    @Transactional
    public InspectionPlanVo create(InspectionPlanReq req) {
        validate(req);
        InspectionPlan plan = new InspectionPlan();
        plan.setPlanNo(nextPlanNo());
        apply(plan, req);
        plan = planRepository.save(plan);
        opLogService.record("inspection", "create", plan.getId(),
                "新增巡检计划 " + plan.getPlanNo() + "：" + plan.getPlanName());
        return toVo(plan, siteNames(), null);
    }

    @Transactional
    public InspectionPlanVo update(Long id, InspectionPlanReq req) {
        validate(req);
        InspectionPlan plan = planRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "巡检计划不存在"));
        apply(plan, req);
        plan = planRepository.save(plan);
        opLogService.record("inspection", "update", plan.getId(),
                "修改巡检计划 " + plan.getPlanNo() + "：" + plan.getPlanName());
        return toVo(plan, siteNames(), recordRepository.findFirstByPlanIdOrderByExecuteTimeDescIdDesc(plan.getId()));
    }

    @Transactional
    public void delete(Long id) {
        InspectionPlan plan = planRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "巡检计划不存在"));
        plan.setDeleted(1);
        planRepository.save(plan);
        opLogService.record("inspection", "delete", plan.getId(),
                "删除巡检计划 " + plan.getPlanNo() + "：" + plan.getPlanName());
    }

    private void validate(InspectionPlanReq req) {
        if (!CYCLES.contains(req.cycleType())) {
            throw new BizException("巡检周期只能是 DAILY / WEEKLY / MONTHLY");
        }
        if (req.status() != null && !req.status().isBlank() && !STATUSES.contains(req.status())) {
            throw new BizException("计划状态只能是 ENABLED / PAUSED");
        }
        if (req.siteId() != null) {
            siteRepository.findByIdAndDeleted(req.siteId(), 0)
                    .orElseThrow(() -> new BizException("站点不存在：" + req.siteId()));
        }
    }

    private void apply(InspectionPlan plan, InspectionPlanReq req) {
        plan.setPlanName(req.planName().trim());
        plan.setSiteId(req.siteId());
        plan.setCycleType(req.cycleType());
        plan.setNextRunDate(req.nextRunDate());
        plan.setOwnerName(req.ownerName() == null ? null : req.ownerName().trim());
        plan.setStatus(req.status() == null || req.status().isBlank() ? "ENABLED" : req.status());
        plan.setRemark(req.remark());
    }

    private String nextPlanNo() {
        for (int i = 0; i < 10; i++) {
            String no = "IP" + LocalDateTime.now().format(STAMP)
                    + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
            if (!planRepository.existsByPlanNo(no)) {
                return no;
            }
        }
        throw new BizException("巡检计划编号生成失败，请重试");
    }

    private Map<Long, String> siteNames() {
        return siteRepository.findByDeleted(0).stream()
                .collect(Collectors.toMap(CmSite::getId, CmSite::getSiteName));
    }

    private static InspectionPlanVo toVo(InspectionPlan p, Map<Long, String> sites, InspectionRecord last) {
        return new InspectionPlanVo(p.getId(), p.getPlanNo(), p.getPlanName(), p.getSiteId(),
                p.getSiteId() == null ? "—" : sites.getOrDefault(p.getSiteId(), "—"),
                p.getCycleType(), p.getNextRunDate(), p.getOwnerName(), p.getStatus(), p.getRemark(),
                last == null ? null : last.getExecuteTime(), last == null ? null : last.getResult());
    }

    private static InspectionRecordVo toRecordVo(InspectionRecord r) {
        return new InspectionRecordVo(r.getId(), r.getPlanId(), r.getPlanNo(), r.getPlanName(),
                r.getExecutorName(), r.getResult(), r.getSummary(), r.getIssueDesc(), r.getExecuteTime());
    }
}