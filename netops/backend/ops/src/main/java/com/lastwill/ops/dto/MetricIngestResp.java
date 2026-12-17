package com.lastwill.ops.dto;

import java.util.List;

/** 指标接入回执：收了多少点、触发/去重/失败了多少条预警。 */
public record MetricIngestResp(int accepted, int alerts, int deduped, List<String> messages) {
}