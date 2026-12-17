package com.lastwill.ops.dto;

/** 指标阈值规则视图。 */
public record MetricRuleVo(Long id,
                           String metricCode,
                           String metricName,
                           String unit,
                           Double warnMin,
                           Double warnMax,
                           Double critMin,
                           Double critMax,
                           String warnLevel,
                           String critLevel,
                           String alarmType,
                           Integer enabled,
                           String remark) {
}