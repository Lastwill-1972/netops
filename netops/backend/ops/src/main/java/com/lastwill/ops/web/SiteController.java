package com.lastwill.ops.web;

import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.SiteReq;
import com.lastwill.ops.entity.CmSite;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.SiteService;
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
@RequestMapping("/api/sites")
public class SiteController {

    private final SiteService siteService;

    public SiteController(SiteService siteService) {
        this.siteService = siteService;
    }

    @GetMapping
    @RequirePerm(Perms.SITE_VIEW)
    public Result<PageResult<CmSite>> page(@RequestParam(defaultValue = "") String kw,
                                           @RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int size) {
        return Result.ok(siteService.page(kw, page, size));
    }

    /** 下拉框用：一次拿全部站点，不分页。 */
    @GetMapping("/all")
    @RequirePerm(Perms.SITE_VIEW)
    public Result<List<CmSite>> all() {
        return Result.ok(siteService.all());
    }

    @PostMapping
    @RequirePerm(Perms.SITE_EDIT)
    public Result<CmSite> create(@Valid @RequestBody SiteReq req) {
        return Result.ok(siteService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm(Perms.SITE_EDIT)
    public Result<CmSite> update(@PathVariable Long id, @Valid @RequestBody SiteReq req) {
        return Result.ok(siteService.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(Perms.SITE_EDIT)
    public Result<Void> delete(@PathVariable Long id) {
        siteService.delete(id);
        return Result.ok();
    }
}