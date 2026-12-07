package com.lastwill.ops.web;

import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.DeviceReq;
import com.lastwill.ops.dto.ImportResult;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.DeviceService;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/devices")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @GetMapping
    @RequirePerm(Perms.DEVICE_VIEW)
    public Result<PageResult<CmDevice>> page(@RequestParam(defaultValue = "") String kw,
                                             @RequestParam(required = false) Long siteId,
                                             @RequestParam(defaultValue = "") String deviceType,
                                             @RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "10") int size) {
        return Result.ok(deviceService.page(kw, siteId, deviceType, page, size));
    }

    @PostMapping
    @RequirePerm(Perms.DEVICE_EDIT)
    public Result<CmDevice> create(@Valid @RequestBody DeviceReq req) {
        return Result.ok(deviceService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm(Perms.DEVICE_EDIT)
    public Result<CmDevice> update(@PathVariable Long id, @Valid @RequestBody DeviceReq req) {
        return Result.ok(deviceService.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(Perms.DEVICE_EDIT)
    public Result<Void> delete(@PathVariable Long id) {
        deviceService.delete(id);
        return Result.ok();
    }

    /** 导入模板表头，前端照着生成空表。 */
    @GetMapping("/import-template")
    @RequirePerm(Perms.DEVICE_IMPORT)
    public Result<List<String>> importTemplate() {
        return Result.ok(deviceService.headers());
    }

    @PostMapping("/import")
    @RequirePerm(Perms.DEVICE_IMPORT)
    public Result<ImportResult> importExcel(@RequestParam("file") MultipartFile file) {
        return Result.ok(deviceService.importExcel(file));
    }
}