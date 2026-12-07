package com.lastwill.ops.dto;

/** 当前用户在当前状态下能点的按钮，前端照着画，不在页面里写死。 */
public record TicketAction(String code, String name) {
}