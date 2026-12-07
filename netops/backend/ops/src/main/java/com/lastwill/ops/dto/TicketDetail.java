package com.lastwill.ops.dto;

import com.lastwill.ops.entity.WoTicket;

import java.util.List;

public record TicketDetail(WoTicket ticket, List<TicketAction> actions) {
}