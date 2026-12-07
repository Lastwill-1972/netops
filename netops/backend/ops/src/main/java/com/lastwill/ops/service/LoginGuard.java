package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 登录暴破限流：同一账号 5 分钟内失败 5 次，锁 15 分钟。
 * 计数与锁都放 Redis，重启后端不会把攻击者的进度清零。
 */
@Service
public class LoginGuard {

    private static final Logger log = LoggerFactory.getLogger(LoginGuard.class);
    private static final String FAIL = "netops:login:fail:";
    private static final String LOCK = "netops:login:lock:";
    private static final int MAX_FAIL = 5;
    private static final Duration WINDOW = Duration.ofMinutes(5);
    private static final Duration LOCK_TIME = Duration.ofMinutes(15);

    private final StringRedisTemplate redis;

    public LoginGuard(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void ensureAllowed(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        try {
            if (Boolean.TRUE.equals(redis.hasKey(LOCK + username))) {
                throw new BizException(429, "登录失败次数过多，请 15 分钟后再试");
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("登录限流检查失败，放行 username={}", username, e);
        }
    }

    public void onFailure(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        try {
            Long count = redis.opsForValue().increment(FAIL + username);
            if (count != null && count == 1L) {
                redis.expire(FAIL + username, WINDOW);
            }
            if (count != null && count >= MAX_FAIL) {
                redis.opsForValue().set(LOCK + username, String.valueOf(count), LOCK_TIME);
                redis.delete(FAIL + username);
                log.warn("登录失败 {} 次，锁定 15 分钟 username={}", count, username);
            }
        } catch (Exception e) {
            log.warn("登录失败计数写入失败 username={}", username, e);
        }
    }

    public void onSuccess(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        try {
            redis.delete(FAIL + username);
            redis.delete(LOCK + username);
        } catch (Exception e) {
            log.debug("登录计数清理失败 username={}", username, e);
        }
    }
}
