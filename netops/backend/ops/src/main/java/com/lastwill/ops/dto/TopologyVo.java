package com.lastwill.ops.dto;

import java.util.List;

/** 拓扑视图：站点、设备节点（带未闭环告警数）、连接关系（带链路质量）。 */
public record TopologyVo(List<SiteNode> sites, List<DeviceNode> devices, List<LinkQualityVo> links) {

    public record SiteNode(Long id, String siteCode, String siteName, String siteType) {
    }

    /** status: NORMAL / ALARM / MAINTENANCE。 */
    public record DeviceNode(Long id,
                             String deviceCode,
                             String deviceName,
                             String deviceType,
                             Long siteId,
                             String siteName,
                             String vendor,
                             String model,
                             String ip,
                             String runState,
                             long pendingAlarms,
                             String status) {
    }
}