package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.BizChannelReq;
import com.lastwill.ops.dto.BizChannelVo;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.ChannelService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/channels")
public class ChannelController {

    private final ChannelService channelService;

    public ChannelController(ChannelService channelService) {
        this.channelService = channelService;
    }

    @GetMapping
    @RequirePerm(Perms.DEVICE_VIEW)
    public Result<List<BizChannelVo>> list() {
        return Result.ok(channelService.list());
    }

    @PostMapping
    @RequirePerm(Perms.DEVICE_EDIT)
    public Result<BizChannelVo> create(@Valid @RequestBody BizChannelReq req) {
        return Result.ok(channelService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm(Perms.DEVICE_EDIT)
    public Result<BizChannelVo> update(@PathVariable Long id, @Valid @RequestBody BizChannelReq req) {
        return Result.ok(channelService.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(Perms.DEVICE_EDIT)
    public Result<String> delete(@PathVariable Long id) {
        channelService.delete(id);
        return Result.ok("已删除");
    }
}