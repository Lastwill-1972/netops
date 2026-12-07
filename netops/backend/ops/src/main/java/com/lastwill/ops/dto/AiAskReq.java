package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiAskReq(
        @NotBlank(message = "不能为空")
        @Size(max = 500, message = "最多 500 字")
        String question) {
}
