package com.lastwill.ops.common;

import java.util.List;

/** 分页返回：前端表格要的就是 total + 当前页数据。 */
public record PageResult<T>(long total, int page, int size, List<T> list) {
}