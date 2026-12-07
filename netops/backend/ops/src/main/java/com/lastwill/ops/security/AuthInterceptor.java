package com.lastwill.ops.security;

import com.lastwill.ops.common.BizException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/**
 * 登录与越权检查都在这里：每次请求先解 token 放进 AuthContext，再看接口上有没有 @RequirePerm。
 * 无 token / token 过期 -> 401；有登录但权限码不匹配 -> 403。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;

    public AuthInterceptor(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 浏览器跨域预检不带 token，直接放过
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new BizException(401, "未登录，请先登录");
        }

        Claims claims;
        try {
            claims = jwtUtil.parse(header.substring(7).trim());
        } catch (ExpiredJwtException e) {
            throw new BizException(401, "登录已过期，请重新登录");
        } catch (RuntimeException e) {
            throw new BizException(401, "登录凭证无效，请重新登录");
        }

        String role = claims.get("role", String.class);
        Set<String> perms = Perms.of(role);
        AuthContext.set(new CurrentUser(
                Long.valueOf(claims.getSubject()),
                claims.get("username", String.class),
                claims.get("realName", String.class),
                role,
                Perms.roleName(role),
                toLong(claims.get("teamId")),
                perms));

        checkPerm(handler, perms);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        AuthContext.clear();
    }

    private void checkPerm(Object handler, Set<String> perms) {
        if (!(handler instanceof HandlerMethod method)) {
            return;
        }
        RequirePerm ann = method.getMethodAnnotation(RequirePerm.class);
        if (ann == null) {
            ann = method.getBeanType().getAnnotation(RequirePerm.class);
        }
        if (ann == null || ann.value().length == 0) {
            return;
        }
        for (String code : ann.value()) {
            if (perms.contains(code)) {
                return;
            }
        }
        throw new BizException(403, "没有权限执行该操作：" + String.join("/", ann.value()));
    }

    private static Long toLong(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }
}