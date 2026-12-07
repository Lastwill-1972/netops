package com.lastwill.ops.common;

/**
 * 业务异常：抛出它，前端收到的是带业务码的普通结果，不是 500 堆栈。
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(String message) {
        this(400, message);
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
