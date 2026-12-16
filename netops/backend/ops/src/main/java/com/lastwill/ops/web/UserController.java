package com.lastwill.ops.web;

import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.PasswordReq;
import com.lastwill.ops.dto.UserOption;
import com.lastwill.ops.dto.UserReq;
import com.lastwill.ops.dto.UserUpdateReq;
import com.lastwill.ops.dto.UserVo;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @RequirePerm(Perms.USER_MANAGE)
    public Result<PageResult<UserVo>> page(@RequestParam(defaultValue = "") String kw,
                                           @RequestParam(defaultValue = "") String roleCode,
                                           @RequestParam(required = false) Long teamId,
                                           @RequestParam(required = false) Integer status,
                                           @RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int size) {
        return Result.ok(userService.page(kw, roleCode, teamId, status, page, size));
    }

    /** 人员目录：派单选处理人、列表展示姓名用，可按班组过滤。 */
    @GetMapping("/options")
    @RequirePerm({Perms.TICKET_VIEW, Perms.USER_MANAGE})
    public Result<List<UserOption>> options(@RequestParam(required = false) Long teamId) {
        return Result.ok(userService.options(teamId));
    }

    @PostMapping
    @RequirePerm(Perms.USER_MANAGE)
    public Result<UserVo> create(@Valid @RequestBody UserReq req) {
        return Result.ok(userService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm(Perms.USER_MANAGE)
    public Result<UserVo> update(@PathVariable Long id, @Valid @RequestBody UserUpdateReq req) {
        return Result.ok(userService.update(id, req));
    }

    @PostMapping("/{id}/password")
    @RequirePerm(Perms.USER_MANAGE)
    public Result<Void> resetPassword(@PathVariable Long id, @Valid @RequestBody PasswordReq req) {
        userService.resetPassword(id, req);
        return Result.ok();
    }

    @DeleteMapping("/{id}")
    @RequirePerm(Perms.USER_MANAGE)
    public Result<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return Result.ok();
    }
}