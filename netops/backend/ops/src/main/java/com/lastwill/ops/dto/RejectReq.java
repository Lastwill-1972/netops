package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RejectReq(@NotBlank(message = "退回原因不能为空") @Size(max = 200, message = "退回原因不能超过 200 字") String reason) {
}