package com.lastwill.ops.service;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

/**
 * Redis 缓存：字典、站点下拉、统计概览这类「读多写少、能容忍几十秒旧值」的数据。
 *
 * 原则跟验证码、告警去重一致——Redis 只是加速，不是数据源：
 * 任何异常都吞掉当作未命中，绝不让接口因为缓存挂掉而失败。
 */
@Service
public class CacheService {

    private static final Logger log = LoggerFactory.getLogger(CacheService.class);
    private static final String VERSION = "netops:cache:ver:";

    private final StringRedisTemplate redis;
    /** Jackson 3（Boot 4 自带）：java.time 已内置，实体上的 LocalDateTime 可直接往返。 */
    private final JsonMapper mapper = JsonMapper.builder().build();

    public CacheService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public <T> Optional<T> get(String key, TypeReference<T> type) {
        try {
            String raw = redis.opsForValue().get(key);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(mapper.readValue(raw, type));
        } catch (Exception e) {
            log.debug("缓存读取失败 key={}", key, e);
            return Optional.empty();
        }
    }

    public void put(String key, Object value, Duration ttl) {
        try {
            redis.opsForValue().set(key, mapper.writeValueAsString(value), ttl);
        } catch (Exception e) {
            log.debug("缓存写入失败 key={}", key, e);
        }
    }

    /** 删除单个缓存键：字典这类按类型固定键的数据，写入后直接删该类型的键。 */
    public void evict(String key) {
        try {
            redis.delete(key);
        } catch (Exception e) {
            log.debug("缓存删除失败 key={}", key, e);
        }
    }

    /** 版本号自增即失效：老 key 带旧版本号，TTL 到期自然消失，不用 SCAN 批量删。 */
    public void bump(String name) {
        try {
            redis.opsForValue().increment(VERSION + name);
        } catch (Exception e) {
            log.debug("缓存版本自增失败 name={}", name, e);
        }
    }

    public long version(String name) {
        try {
            String raw = redis.opsForValue().get(VERSION + name);
            return raw == null ? 0L : Long.parseLong(raw);
        } catch (Exception e) {
            return 0L;
        }
    }

    public String versioned(String prefix, String suffix, String name) {
        return prefix + version(name) + ":" + suffix;
    }
}
