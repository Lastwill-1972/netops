package com.lastwill.ops.dto;

/** 引用的规程片段：编号 S1、S2 是后端给的，模型只能指这些编号。 */
public record AiSource(String id, String doc, String clause, String text, Double score) {
}
