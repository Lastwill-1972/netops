package com.lastwill.ops.dto;

import java.time.LocalDateTime;

/** 某设备某指标的最近一次采样与阈值状态：NORMAL / WARN / CRITICAL。 */
public record MetricValueVo(String metricCode,
                            String metricName,
                            String unit,
                            Double value,
                            LocalDateTime collectTime,
                            String status,
                            Double warnMin,
                            Double warnMax,
                            Double critMin,
                            Double critMax) {
}