package com.lastwill.ops.dto;

import java.util.Set;

/** 登录成功的返回：前端拿 token 存起来，拿 perms 决定哪些按钮能显示。 */
public record LoginResp(String token,
                        String tokenType,
                        long expiresIn,
                        Long userId,
                        String username,
                        String realName,
                        String roleCode,
                        String roleName,
                        Long teamId,
                        Set<String> perms) {
}