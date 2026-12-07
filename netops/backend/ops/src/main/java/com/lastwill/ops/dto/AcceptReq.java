package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 验收关闭：故障原因分类和处理描述都是必填，事后统计靠这两个字段。 */
public record AcceptReq(@NotBlank(message = "故障原因分类不能为空") String faultCause,
                        @NotBlank(message = "处理描述不能为空") @Size(max = 500, message = "处理描述不能超过 500 字") String handleDesc) {
}