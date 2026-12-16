package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.TeamOption;
import com.lastwill.ops.dto.TeamReq;
import com.lastwill.ops.dto.TeamVo;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.TeamService;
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
@RequestMapping("/api/teams")
public class TeamController {

    private final TeamService teamService;

    public TeamController(TeamService teamService) {
        this.teamService = teamService;
    }

    @GetMapping
    @RequirePerm(Perms.USER_MANAGE)
    public Result<List<TeamVo>> list() {
        return Result.ok(teamService.list());
    }

    /** 班组下拉目录：派单、账号表单选班组用。 */
    @GetMapping("/options")
    @RequirePerm({Perms.TICKET_VIEW, Perms.USER_MANAGE})
    public Result<List<TeamOption>> options() {
        return Result.ok(teamService.options());
    }

    @PostMapping
    @RequirePerm(Perms.USER_MANAGE)
    public Result<TeamVo> create(@Valid @RequestBody TeamReq req) {
        return Result.ok(teamService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm(Perms.USER_MANAGE)
    public Result<TeamVo> update(@PathVariable Long id, @Valid @RequestBody TeamReq req) {
        return Result.ok(teamService.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm(Perms.USER_MANAGE)
    public Result<Void> delete(@PathVariable Long id) {
        teamService.delete(id);
        return Result.ok();
    }
}