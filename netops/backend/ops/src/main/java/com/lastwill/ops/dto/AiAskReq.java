package com.lastwill.ops.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 提问请求。history 可选：前端把最近几轮对话带上来，规程检索不到时走通用助手对话也能接上上下文；
 * 不传等同于单轮提问（兼容旧客户端 / 告警页的「问 AI」入口）。
 */
public record AiAskReq(
        @NotBlank(message = "不能为空")
        @Size(max = 500, message = "最多 500 字")
        String question,
        List<ChatTurn> history) {

    public record ChatTurn(String role, String content) {
    }
}