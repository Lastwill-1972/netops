package com.lastwill.ops.dto;

import java.util.List;

/** 告警影响范围估计：以告警设备为中心，沿拓扑找直连设备、关联链路和受影响的业务通道。 */
public record ImpactVo(Long alarmId,
                       String alarmNo,
                       String alarmLevel,
                       String alarmContent,
                       Long sourceDeviceId,
                       String sourceDeviceCode,
                       String sourceDeviceName,
                       String summary,
                       List<ImpactDevice> devices,
                       List<ImpactLink> links,
                       List<ImpactChannel> channels) {

    public record ImpactDevice(Long deviceId,
                               String deviceCode,
                               String deviceName,
                               String siteName,
                               String relation,
                               Long pendingAlarms) {
    }

    public record ImpactLink(Long linkId,
                             String linkCode,
                             String aDeviceCode,
                             String zDeviceCode,
                             String relation,
                             String levelCode,
                             String levelLabel,
                             Integer score) {
    }

    public record ImpactChannel(Long channelId,
                                String channelNo,
                                String channelName,
                                String channelType,
                                String aDeviceCode,
                                String zDeviceCode,
                                String importance,
                                String status,
                                String relation) {
    }
}