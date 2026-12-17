package com.lastwill.ops.dto;

/** 巡检报告摘要：内容由模型仅依据后端提供的巡检数据生成，degraded 时是数据原文摘录。 */
public record InspectionSummaryResp(String summary, String mode, boolean degraded, int hours) {
}