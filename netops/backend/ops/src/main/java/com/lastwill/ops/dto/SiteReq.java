package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SiteReq(
        @NotBlank(message = "不能为空") @Size(max = 32, message = "最多 32 个字符") String siteCode,
        @NotBlank(message = "不能为空") @Size(max = 64, message = "最多 64 个字符") String siteName,
        @NotBlank(message = "不能为空") String siteType,
        @Size(max = 255, message = "最多 255 个字符") String address,
        @Size(max = 255, message = "最多 255 个字符") String remark) {
}