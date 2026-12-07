package com.lastwill.ops.web;

import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.common.Result;
import com.lastwill.ops.entity.SysOpLog;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.OpLogService;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/op-logs")
public class OpLogController {

    private final OpLogService opLogService;

    public OpLogController(OpLogService opLogService) {
        this.opLogService = opLogService;
    }

    /** 只有系统管理员能看操作日志。 */
    @GetMapping
    @RequirePerm(Perms.USER_MANAGE)
    public Result<PageResult<SysOpLog>> page(@RequestParam(defaultValue = "") String module,
                                             @RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "10") int size) {
        Page<SysOpLog> result = opLogService.page(module, page, size);
        return Result.ok(new PageResult<>(result.getTotalElements(),
                Math.max(page, 1), Math.min(Math.max(size, 1), 100), result.getContent()));
    }
}