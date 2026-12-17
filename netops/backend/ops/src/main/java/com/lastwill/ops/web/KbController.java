package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.KbDocDetailVo;
import com.lastwill.ops.dto.KbDocVo;
import com.lastwill.ops.dto.KbSaveReq;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.KbService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/kb")
public class KbController {

    private final KbService kbService;

    public KbController(KbService kbService) {
        this.kbService = kbService;
    }

    @GetMapping("/documents")
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<List<KbDocVo>> list() {
        return Result.ok(kbService.list());
    }

    @GetMapping("/documents/{name}")
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<KbDocDetailVo> detail(@PathVariable String name) {
        return Result.ok(kbService.get(name));
    }

    @PutMapping("/documents/{name}")
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<KbDocDetailVo> save(@PathVariable String name, @Valid @RequestBody KbSaveReq req) {
        return Result.ok(kbService.save(name, req.content()));
    }

    @DeleteMapping("/documents/{name}")
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<String> delete(@PathVariable String name) {
        kbService.delete(name);
        return Result.ok("已删除");
    }
}