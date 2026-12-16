package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.DictReq;
import com.lastwill.ops.dto.DictTypeVo;
import com.lastwill.ops.entity.SysDict;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.DictService;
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

/** 字典后台管理：读接口在 /api/meta/dicts/{type}，这里提供带权限的维护接口。 */
@RestController
@RequestMapping("/api/dicts")
public class DictController {

    private final DictService dictService;

    public DictController(DictService dictService) {
        this.dictService = dictService;
    }

    @GetMapping
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<List<SysDict>> list(@RequestParam(defaultValue = "") String kw,
                                      @RequestParam(defaultValue = "") String dictType) {
        return Result.ok(dictService.all(kw, dictType));
    }

    @GetMapping("/types")
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<List<DictTypeVo>> types() {
        return Result.ok(dictService.types());
    }

    @PostMapping
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<SysDict> create(@Valid @RequestBody DictReq req) {
        return Result.ok(dictService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<SysDict> update(@PathVariable Long id, @Valid @RequestBody DictReq req) {
        return Result.ok(dictService.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(Perms.DICT_MANAGE)
    public Result<Void> delete(@PathVariable Long id) {
        dictService.delete(id);
        return Result.ok();
    }
}