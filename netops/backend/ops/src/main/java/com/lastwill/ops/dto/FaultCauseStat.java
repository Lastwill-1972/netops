package com.lastwill.ops.dto;

public record FaultCauseStat(String code, String label, long count, double ratio) {
}