package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 注册：只开放值班员角色，别的一律由管理员在后台改，避免自己注册成管理员。
 */
public record RegisterReq(
        @NotBlank(message = "不能为空")
        @Pattern(regexp = "^[A-Za-z0-9_]{4,20}$", message = "只能是 4-20 位字母、数字或下划线")
        String username,

        @NotBlank(message = "不能为空")
        @Size(min = 6, max = 32, message = "长度需在 6-32 位之间")
        String password,

        @NotBlank(message = "不能为空")
        @Size(max = 20, message = "最多 20 个字")
        String realName,

        @NotBlank(message = "不能为空") String captchaKey,
        @NotBlank(message = "不能为空") String captchaCode) {
}
