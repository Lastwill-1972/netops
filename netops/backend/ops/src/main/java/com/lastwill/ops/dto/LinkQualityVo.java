package com.lastwill.ops.dto;

/** 链路质量：由链路两端设备最近一次丢包率、时延、端口利用率综合评分。 */
public record LinkQualityVo(Long linkId,
                            String linkCode,
                            Long aDeviceId,
                            Long zDeviceId,
                            String aDeviceCode,
                            String aDeviceName,
                            String zDeviceCode,
                            String zDeviceName,
                            String mediaType,
                            String bandwidth,
                            Double latencyMs,
                            Double packetLossPct,
                            Double portUtilPct,
                            Integer score,
                            String levelCode,
                            String levelLabel) {
}