package com.lastwill.ops.service;

import com.lastwill.ops.ai.AiClient;
import com.lastwill.ops.ai.AiDtos;
import com.lastwill.ops.common.BizException;
import com.lastwill.ops.config.AiProps;
import com.lastwill.ops.dto.AiAnswerResp;
import com.lastwill.ops.dto.AiAskReq;
import com.lastwill.ops.dto.AiSource;
import com.lastwill.ops.dto.InspectionSummaryResp;
import com.lastwill.ops.dto.LinkQualityVo;
import com.lastwill.ops.dto.MetricDeviceVo;
import com.lastwill.ops.dto.MetricValueVo;
import com.lastwill.ops.dto.RcaSuggestionResp;
import com.lastwill.ops.entity.AlAlarm;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.repository.AlAlarmRepository;
import com.lastwill.ops.repository.CmDeviceRepository;
import com.lastwill.ops.repository.CmLinkRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 大模型在系统里只有两处：规程问答、同窗告警根因建议。
 * 两处都只出建议：问答必须能点回规程原文，根因判断由人决定要不要采纳。
 */
@Service
public class AiService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final AiClient aiClient;
    private final AiProps aiProps;
    private final AlAlarmRepository alarmRepository;
    private final CmDeviceRepository deviceRepository;
    private final CmLinkRepository linkRepository;
    private final DictService dictService;
    private final OpLogService opLogService;
    private final MetricService metricService;

    public AiService(AiClient aiClient, AiProps aiProps, AlAlarmRepository alarmRepository,
                     CmDeviceRepository deviceRepository, CmLinkRepository linkRepository,
                     DictService dictService, OpLogService opLogService, MetricService metricService) {
        this.aiClient = aiClient;
        this.aiProps = aiProps;
        this.alarmRepository = alarmRepository;
        this.deviceRepository = deviceRepository;
        this.linkRepository = linkRepository;
        this.dictService = dictService;
        this.opLogService = opLogService;
        this.metricService = metricService;
    }

    /**
     * 智能问答：先检索规程库，命中走 RAG（带条款出处）；没命中时 opsllm 会转成通用助手对话（mode=chat）。
     * history 只取最近 12 条、单条截到 1000 字，角色只认 user / assistant，避免前端脏数据撑爆请求。
     */
    public AiAnswerResp ask(String question, List<AiAskReq.ChatTurn> history) {
        return aiClient.qa(question, sanitizeHistory(history))
                .map(r -> new AiAnswerResp(
                        r.answer(),
                        r.sources() == null ? List.of() : r.sources().stream()
                                .map(s -> new AiSource(s.id(), s.doc(), s.clause(), s.text(), s.score()))
                                .toList(),
                        Boolean.TRUE.equals(r.hit()),
                        r.mode(),
                        false,
                        r.confidence()))
                .orElseGet(() -> new AiAnswerResp(
                        "智能服务暂时不可用，请稍后重试，或直接查阅规程原文。",
                        List.of(), false, "offline", true, 0.0));
    }

    /** 人工审核 AI 回答：采纳/存疑只记审计日志，提示模型输出仅作辅助决策。 */
    public String feedback(String question, String verdict, String mode) {
        String v = verdict == null ? "" : verdict.trim().toLowerCase();
        if (!"adopt".equals(v) && !"doubt".equals(v)) {
            throw new BizException("审核结论只能是 adopt 或 doubt");
        }
        String q = question == null ? "" : question.strip();
        if (q.length() > 120) {
            q = q.substring(0, 120);
        }
        opLogService.record("ai", "review", null,
                "人工审核智能问答：" + ("adopt".equals(v) ? "采纳" : "存疑")
                        + "（mode=" + (mode == null ? "" : mode) + "）问题：" + q);
        return "已记录人工审核意见";
    }

    /** 巡检报告摘要：后端只把监测、链路、告警数据整理成 facts，摘要由 opsllm 依据这些数据生成。 */
    public InspectionSummaryResp inspectionSummary(int hours) {
        int h = Math.min(Math.max(hours, 1), 168);
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime from = now.minusHours(h);
        StringBuilder sb = new StringBuilder();
        List<MetricDeviceVo> latest = metricService.latest(h);
        long abnormalDevices = latest.stream()
                .filter(d -> d.metrics().stream().anyMatch(m -> !"NORMAL".equals(m.status())))
                .count();
        sb.append("巡检周期：最近 ").append(h).append(" 小时\n");
        sb.append("设备总数：").append(latest.size()).append("，存在指标异常的设备：").append(abnormalDevices).append("\n");
        sb.append("异常指标：\n");
        boolean anyMetric = false;
        for (MetricDeviceVo d : latest) {
            for (MetricValueVo m : d.metrics()) {
                if ("NORMAL".equals(m.status())) {
                    continue;
                }
                anyMetric = true;
                String unit = m.unit() == null ? "" : m.unit();
                sb.append("- ").append(d.deviceName()).append("（").append(d.deviceCode()).append("）")
                        .append(m.metricName()).append("=").append(m.value()).append(unit)
                        .append("（").append("CRITICAL".equals(m.status()) ? "越限" : "预警").append("）\n");
            }
        }
        if (!anyMetric) {
            sb.append("- 无\n");
        }
        sb.append("链路质量：\n");
        List<LinkQualityVo> links = metricService.linkQuality();
        for (LinkQualityVo l : links) {
            sb.append("- ").append(l.linkCode()).append(" ").append(l.aDeviceCode()).append("→")
                    .append(l.zDeviceCode()).append(" 评分 ")
                    .append(l.score() == null ? "无数据" : l.score())
                    .append("（").append(l.levelLabel()).append("）\n");
        }
        if (links.isEmpty()) {
            sb.append("- 无\n");
        }
        List<AlAlarm> alarms = alarmRepository.findByOccurTimeBetweenOrderByOccurTimeAsc(from, now);
        long pending = alarms.stream().filter(a -> "NEW".equals(a.getStatus())).count();
        long ticketed = alarms.stream().filter(a -> "TICKETED".equals(a.getStatus())).count();
        long critical = alarms.stream().filter(a -> "CRITICAL".equals(a.getAlarmLevel())).count();
        sb.append("周期内告警：共 ").append(alarms.size()).append(" 条，其中紧急 ").append(critical)
                .append(" 条，待确认 ").append(pending).append(" 条，已建单 ").append(ticketed).append(" 条\n");
        sb.append("近期告警摘录：\n");
        List<AlAlarm> recent = alarms.stream()
                .sorted(Comparator.comparing((AlAlarm a) -> a.getOccurTime() == null
                        ? LocalDateTime.MIN : a.getOccurTime()).reversed())
                .limit(5).toList();
        for (AlAlarm a : recent) {
            sb.append("- ").append(a.getOccurTime() == null ? "" : a.getOccurTime().format(FMT)).append(" ")
                    .append(dictService.label("alarm_type", a.getAlarmType())).append("（")
                    .append(dictService.label("alarm_level", a.getAlarmLevel())).append("）")
                    .append(a.getContent() == null ? "" : a.getContent()).append("\n");
        }
        if (recent.isEmpty()) {
            sb.append("- 无\n");
        }
        String facts = sb.length() > 3800 ? sb.substring(0, 3800) : sb.toString();
        return aiClient.inspectionSummary(facts, h)
                .map(r -> new InspectionSummaryResp(r.summary(), r.mode(), false, h))
                .orElseGet(() -> new InspectionSummaryResp(
                        "智能服务暂时不可用，以下为本次巡检数据摘录：\n" + facts, "offline", true, h));
    }

    private List<AiDtos.ChatTurn> sanitizeHistory(List<AiAskReq.ChatTurn> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        List<AiAskReq.ChatTurn> clean = history.stream()
                .filter(Objects::nonNull)
                .filter(t -> t.content() != null && !t.content().isBlank())
                .toList();
        if (clean.size() > 12) {
            clean = clean.subList(clean.size() - 12, clean.size());
        }
        List<AiDtos.ChatTurn> turns = new ArrayList<>();
        for (AiAskReq.ChatTurn t : clean) {
            boolean assistant = "assistant".equalsIgnoreCase(t.role()) || "ai".equalsIgnoreCase(t.role());
            String content = t.content().strip();
            if (content.length() > 1000) {
                content = content.substring(0, 1000);
            }
            turns.add(new AiDtos.ChatTurn(assistant ? "assistant" : "user", content));
        }
        return turns;
    }

    /**
     * 根因建议：时间窗内的告警和这些设备之间的连接关系由后端查好再传过去，
     * 模型只在这个范围内选一条最像根因的告警，不直连数据库。
     */
    public RcaSuggestionResp suggestRootCause(Long alarmId) {
        AlAlarm alarm = alarmRepository.findById(alarmId)
                .orElseThrow(() -> new BizException(404, "告警不存在：" + alarmId));
        if (alarm.getOccurTime() == null) {
            throw new BizException(400, "该告警没有发生时间，无法取同窗告警");
        }

        LocalDateTime from = alarm.getOccurTime().minusMinutes(aiProps.getWindowMinutes());
        LocalDateTime to = alarm.getOccurTime().plusMinutes(aiProps.getWindowMinutes());
        List<AlAlarm> window = alarmRepository.findByOccurTimeBetweenOrderByOccurTimeAsc(from, to);

        List<Long> deviceIds = window.stream()
                .map(AlAlarm::getDeviceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, CmDevice> devices = deviceRepository.findAllById(deviceIds).stream()
                .collect(Collectors.toMap(CmDevice::getId, d -> d));

        List<AiDtos.Alarm> alarms = window.stream()
                .map(a -> toWire(a, devices.get(a.getDeviceId())))
                .toList();
        List<AiDtos.Link> links = links(deviceIds, devices);

        return aiClient.rca(alarms, links, aiProps.getWindowMinutes())
                .map(r -> new RcaSuggestionResp(alarm.getId(), alarm.getAlarmNo(),
                        r.rootCauseAlarmNo(), r.rootCauseDevice(), r.reason(), r.suggestion(),
                        r.evidence() == null ? List.of() : r.evidence(),
                        r.confidence(), r.mode(), false))
                .orElseGet(() -> new RcaSuggestionResp(alarm.getId(), alarm.getAlarmNo(),
                        null, null, "智能服务暂时不可用，请按告警级别和发生先后人工判断。",
                        null, List.of(), null, "offline", true));
    }

    private AiDtos.Alarm toWire(AlAlarm alarm, CmDevice device) {
        return new AiDtos.Alarm(alarm.getAlarmNo(),
                device == null ? "" : device.getDeviceCode(),
                device == null ? "" : device.getDeviceName(),
                alarm.getAlarmType(),
                dictService.label("alarm_type", alarm.getAlarmType()),
                alarm.getAlarmLevel(),
                alarm.getOccurTime() == null ? "" : alarm.getOccurTime().format(FMT));
    }

    /** 只传两端都在时间窗内的连接：一端不在窗内的连接对判断根因没意义。 */
    private List<AiDtos.Link> links(List<Long> deviceIds, Map<Long, CmDevice> devices) {
        if (deviceIds.isEmpty()) {
            return List.of();
        }
        List<AiDtos.Link> links = new ArrayList<>();
        for (var link : linkRepository.findAllBetweenDevices(deviceIds)) {
            CmDevice a = devices.get(link.getADeviceId());
            CmDevice z = devices.get(link.getZDeviceId());
            if (a != null && z != null) {
                links.add(new AiDtos.Link(a.getDeviceCode(), z.getDeviceCode(), link.getMediaType()));
            }
        }
        return links;
    }
}
