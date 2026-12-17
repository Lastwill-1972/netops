package com.lastwill.ops.dto;

import java.time.LocalDate;

public record InspectionPlanVo(Long id,
                               String planNo,
                               String planName,
                               Long siteId,
                               String siteName,
                               String cycleType,
                               LocalDate nextRunDate,
                               String ownerName,
                               String status,
                               String remark) {
}