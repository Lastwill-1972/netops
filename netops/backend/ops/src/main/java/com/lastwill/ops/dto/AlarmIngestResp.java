package com.lastwill.ops.dto;

/** 接入回执：这条告警收没收、是否被判重复、有没有顺手建单。 */
public record AlarmIngestResp(Long alarmId,
                              String alarmNo,
                              boolean duplicate,
                              String alarmStatus,
                              Long ticketId,
                              String ticketNo,
                              String message) {
}