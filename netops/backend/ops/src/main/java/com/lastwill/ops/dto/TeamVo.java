package com.lastwill.ops.dto;

import java.time.LocalDateTime;

public record TeamVo(Long id, String teamCode, String teamName,
                     Long leaderUserId, String leaderName,
                     String phone, String remark, long memberCount,
                     LocalDateTime createTime) {
}