package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.CaptchaResp;
import com.lastwill.ops.service.CaptchaService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class CaptchaController {

    private final CaptchaService captchaService;

    public CaptchaController(CaptchaService captchaService) {
        this.captchaService = captchaService;
    }

    /** 取一张验证码：登录/注册前先调它，把 captchaKey 和用户输入的字符一起提交。 */
    @GetMapping("/captcha")
    public Result<CaptchaResp> captcha() {
        return Result.ok(captchaService.create());
    }
}
