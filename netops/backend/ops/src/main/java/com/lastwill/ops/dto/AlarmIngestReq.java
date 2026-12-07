package com.lastwill.ops.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** 北向系统推过来的告警。occurTime 是源系统的发生时间，入库时间由数据库自己记。 */
public record AlarmIngestReq(
        @NotBlank(message = "不能为空") @Size(max = 64, message = "最多 64 个字符") String alarmNo,
        @NotBlank(message = "不能为空") String deviceCode,
        @NotBlank(message = "不能为空") String alarmType,
        @NotBlank(message = "不能为空") String alarmLevel,
        @Size(max = 500, message = "最多 500 个字符") String content,
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime occurTime,
        @Size(max = 32, message = "最多 32 个字符") String source) {
}