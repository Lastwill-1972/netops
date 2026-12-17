package com.lastwill.ops.dto;

public record KbDocVo(String name,
                      String title,
                      int clauses,
                      long size,
                      String updatedAt) {
}