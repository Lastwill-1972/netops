package com.lastwill.ops.dto;

public record KbDocDetailVo(String name,
                            String title,
                            int clauses,
                            long size,
                            String updatedAt,
                            String content) {
}