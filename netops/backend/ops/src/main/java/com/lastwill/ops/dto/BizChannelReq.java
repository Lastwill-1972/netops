package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BizChannelReq(
        @NotBlank(message = "不能为空") @Size(max = 32, message = "最多 32 个字符") String channelNo,
        @NotBlank(message = "不能为空") @Size(max = 100, message = "最多 100 个字符") String channelName,
        @NotBlank(message = "不能为空") @Size(max = 32, message = "最多 32 个字符") String channelType,
        @NotNull(message = "不能为空") Long aDeviceId,
        @NotNull(message = "不能为空") Long zDeviceId,
        @Size(max = 32, message = "最多 32 个字符") String bandwidth,
        @Size(max = 16, message = "最多 16 个字符") String importance,
        @Size(max = 16, message = "最多 16 个字符") String status,
        @Size(max = 64, message = "最多 64 个字符") String ownerDept,
        @Size(max = 255, message = "最多 255 个字符") String remark) {
}