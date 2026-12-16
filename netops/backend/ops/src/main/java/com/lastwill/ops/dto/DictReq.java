package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DictReq(
        @NotBlank(message = "不能为空") @Size(max = 32, message = "最多 32 个字符") String dictType,
        @NotBlank(message = "不能为空") @Size(max = 32, message = "最多 32 个字符") String dictCode,
        @NotBlank(message = "不能为空") @Size(max = 64, message = "最多 64 个字符") String dictName,
        Integer sortNo,
        @Size(max = 255, message = "最多 255 个字符") String remark) {
}