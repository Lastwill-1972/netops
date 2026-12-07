package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DeviceReq(
        @NotBlank(message = "不能为空") @Size(max = 64, message = "最多 64 个字符") String deviceCode,
        @NotBlank(message = "不能为空") @Size(max = 64, message = "最多 64 个字符") String deviceName,
        @NotNull(message = "不能为空") Long siteId,
        @NotBlank(message = "不能为空") String deviceType,
        @Size(max = 64, message = "最多 64 个字符") String vendor,
        @Size(max = 64, message = "最多 64 个字符") String model,
        @Size(max = 64, message = "最多 64 个字符") String ip,
        String runState,
        @Size(max = 255, message = "最多 255 个字符") String remark) {
}