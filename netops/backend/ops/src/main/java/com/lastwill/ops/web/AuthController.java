package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.LoginReq;
import com.lastwill.ops.dto.LoginResp;
import com.lastwill.ops.dto.RegisterReq;
import com.lastwill.ops.dto.UserInfo;
import com.lastwill.ops.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /** 登录：带验证码；成功返回 token + 该岗位全部权限码，前端据此决定按钮显示。 */
    @PostMapping("/login")
    public Result<LoginResp> login(@Valid @RequestBody LoginReq req) {
        return Result.ok(authService.login(req));
    }

    /** 自注册：先 GET /api/captcha 拿 key 与图片，再带上 captchaKey/captchaCode 提交。 */
    @PostMapping("/register")
    public Result<UserInfo> register(@Valid @RequestBody RegisterReq req) {
        return Result.ok(authService.register(req));
    }

    /** 当前登录人：刷新页面后用它恢复身份。 */
    @GetMapping("/me")
    public Result<UserInfo> me() {
        return Result.ok(authService.me());
    }
}
