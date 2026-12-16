package com.lastwill.ops.service;

import com.lastwill.ops.ai.AiClient;
import com.lastwill.ops.ai.AiDtos;
import com.lastwill.ops.common.BizException;
import com.lastwill.ops.config.AiProps;
import com.lastwill.ops.dto.AiAnswerResp;
import com.lastwill.ops.dto.AiAskReq;
import com.lastwill.ops.dto.AiSource;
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

    public AiService(AiClient aiClient, AiProps aiProps, AlAlarmRepository alarmRepository,
                     CmDeviceRepository deviceRepository, CmLinkRepository linkRepository,
                     DictService dictService) {
        this.aiClient = aiClient;
        this.aiProps = aiProps;
        this.alarmRepository = alarmRepository;
        this.deviceRepository = deviceRepository;
        this.linkRepository = linkRepository;
        this.dictService = dictService;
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
                        false))
                .orElseGet(() -> new AiAnswerResp(
                        "智能服务暂时不可用，请稍后重试，或直接查阅规程原文。",
                        List.of(), false, "offline", true));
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
