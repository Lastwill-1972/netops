package com.lastwill.ops.dto;

public record BizChannelVo(Long id,
                           String channelNo,
                           String channelName,
                           String channelType,
                           Long aDeviceId,
                           String aDeviceCode,
                           String aDeviceName,
                           Long zDeviceId,
                           String zDeviceCode,
                           String zDeviceName,
                           String bandwidth,
                           String importance,
                           String status,
                           String ownerDept,
                           String remark) {
}