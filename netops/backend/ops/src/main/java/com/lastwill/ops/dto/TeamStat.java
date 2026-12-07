package com.lastwill.ops.dto;

public record TeamStat(Long teamId, String teamName, long total, long closed, long overdueOpen, double avgHandleHours) {
}