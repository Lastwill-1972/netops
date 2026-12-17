package com.lastwill.ops.ai;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 与 opsllm 之间的报文形状，字段名必须和 Python 侧 app/schemas.py 对齐。
 * 放在一个类里用嵌套 record：这些类型只在这里进出，不值得各占一个文件。
 */
public final class AiDtos {

    private AiDtos() {
    }

    /** 最近几轮对话（通用助手对话模式下带给模型）。 */
    public record ChatTurn(String role, String content) {
    }

    /** 对应 schemas.QaRequest。 */
    public record QaReq(String question, @JsonProperty("top_k") Integer topK, List<ChatTurn> history) {
    }

    public record QaSource(String id, String doc, String clause, String text, Double score) {
    }

    /** 对应 schemas.QaResponse；mode 是 llm / chat / rule / mock / guard，前端要显示出来。 */
    public record QaResp(String answer, List<QaSource> sources, Boolean hit, String mode, Double confidence) {
    }

    /** 对应 schemas.AlarmItem：后端把告警译成模型看得懂的字段，模型不碰数据库。 */
    public record Alarm(String alarmNo, String deviceCode, String deviceName,
                        String alarmType, String alarmTypeName, String alarmLevel, String occurTime) {
    }

    public record Link(String aDeviceCode, String zDeviceCode, String mediaType) {
    }

    public record RcaReq(List<Alarm> alarms, List<Link> links,
                         @JsonProperty("window_minutes") Integer windowMinutes) {
    }

    /** 对应 schemas.RcaResponse：只给建议，采纳与否由人在页面上点。 */
    public record RcaResp(String rootCauseAlarmNo, String rootCauseDevice, String reason, String suggestion,
                          List<String> evidence, Double confidence, String mode) {
    }

    /** 对应 schemas.InspectionSummaryRequest，facts 由后端从监测、拓扑、告警数据拼好。 */
    public record InspectionSummaryReq(String facts, @JsonProperty("period_hours") Integer periodHours) {
    }

    public record InspectionSummaryResp(String summary, String mode) {
    }
}
