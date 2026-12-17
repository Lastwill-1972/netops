package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 人工审核 AI 回答：verdict 只接受 adopt（采纳）/ doubt（存疑），仅写审计日志，不自动执行任何操作。 */
public record AiFeedbackReq(
        @NotBlank(message = "问题不能为空") @Size(max = 500, message = "最多 500 字") String question,
        @NotBlank(message = "审核结论不能为空") String verdict,
        @Size(max = 16, message = "最多 16 个字符") String mode) {
}