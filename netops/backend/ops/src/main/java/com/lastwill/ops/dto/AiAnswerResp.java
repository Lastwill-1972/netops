package com.lastwill.ops.dto;

import java.util.List;

/**
 * 问答结果。hit=false 表示资料里没查到（通用对话模式下是正常回答）；
 * degraded=true 表示智能服务没连上，这个回答是后端自己降级给的；
 * confidence 为 0~1 的置信参考值，mode=guard 时为 0。
 */
public record AiAnswerResp(String answer, List<AiSource> sources, boolean hit, String mode,
                           boolean degraded, Double confidence) {
}