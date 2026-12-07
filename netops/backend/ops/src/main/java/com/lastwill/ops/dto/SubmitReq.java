package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SubmitReq(@NotBlank(message = "处理描述不能为空") @Size(max = 500, message = "处理描述不能超过 500 字") String handleDesc) {
}