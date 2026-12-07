package com.lastwill.ops.dto;

import java.util.List;

/** 根因建议。rootCauseAlarmNo 为空表示模型也判断不出来，只给了理由。 */
public record RcaSuggestionResp(Long alarmId, String alarmNo,
                                String rootCauseAlarmNo, String rootCauseDevice,
                                String reason, String suggestion, List<String> evidence,
                                Double confidence, String mode, boolean degraded) {
}
