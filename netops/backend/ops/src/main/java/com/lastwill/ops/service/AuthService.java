package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.LoginReq;
import com.lastwill.ops.dto.LoginResp;
import com.lastwill.ops.dto.RegisterReq;
import com.lastwill.ops.dto.UserInfo;
import com.lastwill.ops.entity.SysUser;
import com.lastwill.ops.repository.SysUserRepository;
import com.lastwill.ops.security.AuthContext;
import com.lastwill.ops.security.CurrentUser;
import com.lastwill.ops.security.JwtUtil;
import com.lastwill.ops.security.Perms;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final String DEFAULT_ROLE = "DUTY";

    private final SysUserRepository userRepository;
    private final JwtUtil jwtUtil;
    private final CaptchaService captchaService;
    private final LoginGuard loginGuard;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public AuthService(SysUserRepository userRepository, JwtUtil jwtUtil,
                       CaptchaService captchaService, LoginGuard loginGuard) {
        this.userRepository = userRepository;
        this.jwtUtil = jwtUtil;
        this.captchaService = captchaService;
        this.loginGuard = loginGuard;
    }

    /** 先验验证码再验密码：验证码错了就不该去查库，挡掉一半撞库。 */
    public LoginResp login(LoginReq req) {
        captchaService.verify(req.captchaKey(), req.captchaCode());
        loginGuard.ensureAllowed(req.username());

        SysUser user = userRepository.findByUsernameAndDeleted(req.username(), 0).orElse(null);
        if (user == null) {
            loginGuard.onFailure(req.username());
            throw new BizException(401, "账号或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException(401, "账号已停用，请联系管理员");
        }
        if (!encoder.matches(req.password(), user.getPassword())) {
            loginGuard.onFailure(req.username());
            log.warn("登录失败 username={}", req.username());
            throw new BizException(401, "账号或密码错误");
        }
        loginGuard.onSuccess(req.username());
        Set<String> perms = Perms.of(user.getRoleCode());
        log.info("登录成功 username={} role={}", user.getUsername(), user.getRoleCode());
        return new LoginResp(jwtUtil.issue(user), "Bearer", jwtUtil.getExpireSeconds(),
                user.getId(), user.getUsername(), user.getRealName(),
                user.getRoleCode(), Perms.roleName(user.getRoleCode()), user.getTeamId(), perms);
    }

    /** 自注册：角色固定值班员、状态直接可登录；要别的岗位由管理员改库。 */
    @Transactional
    public UserInfo register(RegisterReq req) {
        captchaService.verify(req.captchaKey(), req.captchaCode());

        String username = req.username().trim();
        if (userRepository.findByUsername(username).isPresent()) {
            throw new BizException(400, "用户名已被占用：" + username);
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(encoder.encode(req.password()));
        user.setRealName(req.realName().trim());
        user.setRoleCode(DEFAULT_ROLE);
        user.setStatus(1);
        user.setDeleted(0);
        userRepository.save(user);

        log.info("注册成功 username={} role={}", username, DEFAULT_ROLE);
        return new UserInfo(user.getId(), user.getUsername(), user.getRealName(), user.getRoleCode(),
                Perms.roleName(user.getRoleCode()), user.getTeamId(), Perms.of(user.getRoleCode()));
    }

    public UserInfo me() {
        CurrentUser user = AuthContext.require();
        return new UserInfo(user.userId(), user.username(), user.realName(), user.roleCode(),
                user.roleName(), user.teamId(), user.perms());
    }
}
