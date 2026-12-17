package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record InspectionExecuteReq(
        @NotBlank(message = "不能为空") @Size(max = 32, message = "最多 32 个字符") String executorName,
        @NotBlank(message = "不能为空") String result,
        @NotBlank(message = "不能为空") @Size(max = 500, message = "最多 500 个字符") String summary,
        @Size(max = 500, message = "最多 500 个字符") String issueDesc) {
}