package com.lastwill.ops.dto;

/**
 * 验证码：captchaKey 要随登录/注册请求一起回传，image 是可直接塞进 img src 的 data URL。
 */
public record CaptchaResp(String captchaKey, String image, int expireSeconds) {
}
