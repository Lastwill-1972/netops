package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotNull;

/** 派单：派到哪个班组、派给谁，两个都要填，避免出现"有班组没人"的工单。 */
public record DispatchReq(@NotNull(message = "班组不能为空") Long teamId,
                          @NotNull(message = "处理人不能为空") Long assigneeId) {
}