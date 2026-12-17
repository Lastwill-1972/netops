package com.lastwill.ops.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** 巡检计划新增/修改请求；planNo 由后端生成，前端不传。 */
public record InspectionPlanReq(
        @NotBlank(message = "不能为空") @Size(max = 100, message = "最多 100 个字符") String planName,
        Long siteId,
        @NotBlank(message = "不能为空") @Size(max = 16, message = "最多 16 个字符") String cycleType,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate nextRunDate,
        @Size(max = 32, message = "最多 32 个字符") String ownerName,
        @Size(max = 16, message = "最多 16 个字符") String status,
        @Size(max = 255, message = "最多 255 个字符") String remark) {
}