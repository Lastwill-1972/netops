package com.lastwill.ops.dto;

import java.time.LocalDateTime;

/** 账号列表项：不含密码字段。 */
public record UserVo(Long id, String username, String realName, String phone,
                     Long teamId, String teamName,
                     String roleCode, String roleName,
                     Integer status, LocalDateTime createTime) {
}