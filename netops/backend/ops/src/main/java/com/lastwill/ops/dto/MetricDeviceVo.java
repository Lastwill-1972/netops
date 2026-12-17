package com.lastwill.ops.dto;

import java.util.List;

/** 设备维度最新指标列表。 */
public record MetricDeviceVo(Long deviceId,
                             String deviceCode,
                             String deviceName,
                             Long siteId,
                             String siteName,
                             String deviceType,
                             String runState,
                             List<MetricValueVo> metrics) {
}