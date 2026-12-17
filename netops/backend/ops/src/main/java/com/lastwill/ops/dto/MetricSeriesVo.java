package com.lastwill.ops.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 单个设备单指标的时间序列，点数过多时按等步长抽稀。 */
public record MetricSeriesVo(Long deviceId,
                             String deviceCode,
                             String metricCode,
                             String metricName,
                             String unit,
                             int hours,
                             List<Point> points,
                             MetricRuleVo rule) {

    public record Point(LocalDateTime time, Double value) {
    }
}