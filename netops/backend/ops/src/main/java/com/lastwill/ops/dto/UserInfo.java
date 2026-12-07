package com.lastwill.ops.dto;

import java.util.Set;

/** 当前登录人：刷新页面后前端用它恢复身份和按钮权限。 */
public record UserInfo(Long userId,
                       String username,
                       String realName,
                       String roleCode,
                       String roleName,
                       Long teamId,
                       Set<String> perms) {
}