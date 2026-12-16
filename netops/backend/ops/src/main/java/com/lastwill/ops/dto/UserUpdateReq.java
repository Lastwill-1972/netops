package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 编辑账号：登录名不可改（它是登录凭证，也挂在审计日志上）。 */
public record UserUpdateReq(
        @NotBlank(message = "不能为空") @Size(max = 50, message = "最多 50 个字符") String realName,
        @Size(max = 32, message = "最多 32 个字符") String phone,
        Long teamId,
        @NotBlank(message = "不能为空") String roleCode,
        Integer status) {
}