package com.lastwill.ops.security;

import java.util.Set;

/**
 * 当前请求的登录人。登录时解出来放进 ThreadLocal，请求结束就清掉。
 */
public record CurrentUser(Long userId,
                          String username,
                          String realName,
                          String roleCode,
                          String roleName,
                          Long teamId,
                          Set<String> perms) {

    public boolean has(String perm) {
        return perms != null && perms.contains(perm);
    }
}