package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 管理员重置密码。 */
public record PasswordReq(
        @NotBlank(message = "不能为空") @Size(min = 6, max = 32, message = "长度需在 6-32 个字符之间") String password) {
}