package com.lastwill.ops.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;

/** 北向指标采样：一台设备一个指标一个点。collectTime 为空时按服务端当前时间记。 */
public record MetricSampleReq(
        String deviceCode,
        String metricCode,
        Double value,
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime collectTime,
        String source) {
}