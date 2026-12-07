package com.lastwill.ops.dto;

import java.util.Map;

/** 首页概览：一眼看清这段时间有多少单、关了多少、超时几单。 */
public record Overview(int days,
                       long ticketTotal,
                       long ticketClosed,
                       long ticketOpen,
                       long overdueOpen,
                       long overdueClosed,
                       long alarmTotal,
                       double avgHandleHours,
                       Map<String, Long> byStatus,
                       Map<String, Long> byLevel) {
}