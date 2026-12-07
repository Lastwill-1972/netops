package com.lastwill.ops.web;

import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.AcceptReq;
import com.lastwill.ops.dto.DispatchReq;
import com.lastwill.ops.dto.RejectReq;
import com.lastwill.ops.dto.SubmitReq;
import com.lastwill.ops.dto.TicketDetail;
import com.lastwill.ops.entity.WoTicket;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.TicketService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @GetMapping
    @RequirePerm(Perms.TICKET_VIEW)
    public Result<PageResult<WoTicket>> page(@RequestParam(defaultValue = "") String status,
                                             @RequestParam(defaultValue = "") String level,
                                             @RequestParam(required = false) Long teamId,
                                             @RequestParam(required = false) Long assigneeId,
                                             @RequestParam(defaultValue = "") String kw,
                                             @RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "10") int size) {
        return Result.ok(ticketService.page(status, level, teamId, assigneeId, kw, page, size));
    }

    @GetMapping("/{id}")
    @RequirePerm(Perms.TICKET_VIEW)
    public Result<TicketDetail> detail(@PathVariable Long id) {
        return Result.ok(ticketService.detail(id));
    }

    @PostMapping("/{id}/dispatch")
    @RequirePerm(Perms.TICKET_DISPATCH)
    public Result<WoTicket> dispatch(@PathVariable Long id, @Valid @RequestBody DispatchReq req) {
        return Result.ok(ticketService.dispatch(id, req));
    }

    @PostMapping("/{id}/submit")
    @RequirePerm(Perms.TICKET_HANDLE)
    public Result<WoTicket> submit(@PathVariable Long id, @Valid @RequestBody SubmitReq req) {
        return Result.ok(ticketService.submit(id, req));
    }

    @PostMapping("/{id}/accept")
    @RequirePerm(Perms.TICKET_ACCEPT)
    public Result<WoTicket> accept(@PathVariable Long id, @Valid @RequestBody AcceptReq req) {
        return Result.ok(ticketService.accept(id, req));
    }

    @PostMapping("/{id}/reject")
    @RequirePerm(Perms.TICKET_ACCEPT)
    public Result<WoTicket> reject(@PathVariable Long id, @Valid @RequestBody RejectReq req) {
        return Result.ok(ticketService.reject(id, req));
    }
}