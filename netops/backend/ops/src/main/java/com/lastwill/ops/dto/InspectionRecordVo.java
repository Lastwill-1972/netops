package com.lastwill.ops.dto;

import java.time.LocalDateTime;

public record InspectionRecordVo(Long id,
                                 Long planId,
                                 String planNo,
                                 String planName,
                                 String executorName,
                                 String result,
                                 String summary,
                                 String issueDesc,
                                 LocalDateTime executeTime) {
}