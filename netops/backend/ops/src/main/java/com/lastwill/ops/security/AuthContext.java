package com.lastwill.ops.security;

import com.lastwill.ops.common.BizException;

/**
 * 保存本次请求的登录人。用 ThreadLocal 是因为一个线程处理一个请求，用完必须 clear，否则线程复用时串号。
 */
public final class AuthContext {

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(CurrentUser user) {
        HOLDER.set(user);
    }

    public static CurrentUser get() {
        return HOLDER.get();
    }

    public static CurrentUser require() {
        CurrentUser user = HOLDER.get();
        if (user == null) {
            throw new BizException(401, "未登录，请先登录");
        }
        return user;
    }

    public static void clear() {
        HOLDER.remove();
    }
}