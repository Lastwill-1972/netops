package com.lastwill.ops.dto;

import java.util.List;

/**
 * 问答结果。hit=false 表示资料里没查到，此时 answer 是一句固定话术；
 * degraded=true 表示智能服务没连上，这个回答是后端自己降级给的。
 */
public record AiAnswerResp(String answer, List<AiSource> sources, boolean hit, String mode, boolean degraded) {
}
