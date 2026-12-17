package com.lastwill.ops.dto;

/** 监测看板总览。 */
public record MetricOverviewVo(int hours,
                               long deviceTotal,
                               long reportingDevices,
                               long samples,
                               long perfAlarms,
                               long alarmTotal,
                               int linkTotal,
                               Double avgLinkQuality) {
}