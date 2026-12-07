package com.lastwill.ops.dto;

import java.util.List;

/** 导入回执：成功几条、失败几条、每一条失败的原因，前端直接列表展示。 */
public record ImportResult(int total, int success, int fail, List<RowError> errors) {

    public record RowError(int row, String message) {
    }
}