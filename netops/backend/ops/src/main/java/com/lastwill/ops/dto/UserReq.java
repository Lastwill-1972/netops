package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 新建账号：登录名与初始密码必填，岗位必须在五种角色编码里。 */
public record UserReq(
        @NotBlank(message = "不能为空") @Size(max = 50, message = "最多 50 个字符") String username,
        @NotBlank(message = "不能为空") @Size(min = 6, max = 32, message = "长度需在 6-32 个字符之间") String password,
        @NotBlank(message = "不能为空") @Size(max = 50, message = "最多 50 个字符") String realName,
        @Size(max = 32, message = "最多 32 个字符") String phone,
        Long teamId,
        @NotBlank(message = "不能为空") String roleCode,
        Integer status) {
}