package com.lastwill.ops.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 智能服务（opsllm，Python + FastAPI，默认 127.0.0.1:8081）的连接参数。
 * 超时给短一点：AI 挂了不能把后端请求一起拖死，宁可降级回规则。
 */
@Component
@ConfigurationProperties(prefix = "app.ai")
public class AiProps {

    private String baseUrl = "http://127.0.0.1:8081";

    private int connectTimeoutMs = 1000;

    private int readTimeoutMs = 20000;

    private int windowMinutes = 5;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public int getWindowMinutes() {
        return windowMinutes;
    }

    public void setWindowMinutes(int windowMinutes) {
        this.windowMinutes = windowMinutes;
    }
}
