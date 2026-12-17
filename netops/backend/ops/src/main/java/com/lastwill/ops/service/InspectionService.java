package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.InspectionPlanReq;
import com.lastwill.ops.dto.InspectionPlanVo;
import com.lastwill.ops.entity.CmSite;
import com.lastwill.ops.entity.InspectionPlan;
import com.lastwill.ops.repository.CmSiteRepository;
import com.lastwill.ops.repository.InspectionPlanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InspectionService {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyMMddHHmmss");
    private static final Set<String> CYCLES = Set.of("DAILY", "WEEKLY", "MONTHLY");
    private static final Set<String> STATUSES = Set.of("ENABLED", "PAUSED");

    private final InspectionPlanRepository planRepository;
    private final CmSiteRepository siteRepository;
    private final OpLogService opLogService;

    public InspectionService(InspectionPlanRepository planRepository,
                             CmSiteRepository siteRepository,
                             OpLogService opLogService) {
        this.planRepository = planRepository;
        this.siteRepository = siteRepository;
        this.opLogService = opLogService;
    }

    public List<InspectionPlanVo> list() {
        Map<Long, String> sites = siteRepository.findByDeleted(0).stream()
                .collect(Collectors.toMap(CmSite::getId, CmSite::getSiteName));
        return planRepository.findActive().stream().map(p -> toVo(p, sites)).toList();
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
        return toVo(plan, siteNames());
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
        return toVo(plan, siteNames());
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

    private static InspectionPlanVo toVo(InspectionPlan p, Map<Long, String> sites) {
        return new InspectionPlanVo(p.getId(), p.getPlanNo(), p.getPlanName(), p.getSiteId(),
                p.getSiteId() == null ? "—" : sites.getOrDefault(p.getSiteId(), "—"),
                p.getCycleType(), p.getNextRunDate(), p.getOwnerName(), p.getStatus(), p.getRemark());
    }
}