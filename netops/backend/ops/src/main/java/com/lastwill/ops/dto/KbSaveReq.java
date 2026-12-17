package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record KbSaveReq(@NotBlank(message = "文档内容不能为空")
                        @Size(max = 20000, message = "文档内容最多 20000 个字符")
                        String content) {
}