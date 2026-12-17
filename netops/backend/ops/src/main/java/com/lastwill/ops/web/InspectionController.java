package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.InspectionExecuteReq;
import com.lastwill.ops.dto.InspectionPlanReq;
import com.lastwill.ops.dto.InspectionPlanVo;
import com.lastwill.ops.dto.InspectionRecordVo;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.InspectionService;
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
@RequestMapping("/api/inspections")
public class InspectionController {

    private final InspectionService inspectionService;

    public InspectionController(InspectionService inspectionService) {
        this.inspectionService = inspectionService;
    }

    @GetMapping
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<List<InspectionPlanVo>> list() {
        return Result.ok(inspectionService.list());
    }

    @PostMapping
    @RequirePerm(Perms.ALARM_CONFIRM)
    public Result<InspectionPlanVo> create(@Valid @RequestBody InspectionPlanReq req) {
        return Result.ok(inspectionService.create(req));
    }

    @GetMapping("/records")
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<List<InspectionRecordVo>> records(@RequestParam(required = false) Long planId) {
        return Result.ok(inspectionService.records(planId));
    }

    @PostMapping("/{id}/execute")
    @RequirePerm(Perms.ALARM_CONFIRM)
    public Result<InspectionRecordVo> execute(@PathVariable Long id, @Valid @RequestBody InspectionExecuteReq req) {
        return Result.ok(inspectionService.execute(id, req));
    }

    @PutMapping("/{id}")
    @RequirePerm(Perms.ALARM_CONFIRM)
    public Result<InspectionPlanVo> update(@PathVariable Long id, @Valid @RequestBody InspectionPlanReq req) {
        return Result.ok(inspectionService.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(Perms.ALARM_CONFIRM)
    public Result<String> delete(@PathVariable Long id) {
        inspectionService.delete(id);
        return Result.ok("已删除");
    }
}