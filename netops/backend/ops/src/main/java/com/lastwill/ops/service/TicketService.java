package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.dto.AcceptReq;
import com.lastwill.ops.dto.DispatchReq;
import com.lastwill.ops.dto.RejectReq;
import com.lastwill.ops.dto.SubmitReq;
import com.lastwill.ops.dto.TicketAction;
import com.lastwill.ops.dto.TicketDetail;
import com.lastwill.ops.entity.SysUser;
import com.lastwill.ops.entity.WoTicket;
import com.lastwill.ops.entity.WoTicketTransition;
import com.lastwill.ops.repository.SysTeamRepository;
import com.lastwill.ops.repository.SysUserRepository;
import com.lastwill.ops.repository.WoTicketRepository;
import com.lastwill.ops.repository.WoTicketTransitionRepository;
import com.lastwill.ops.security.AuthContext;
import com.lastwill.ops.security.CurrentUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 工单流转。核心一条：能不能改状态、改成什么状态，全部查 wo_ticket_transition，
 * 代码里不写 if (status == PENDING_DISPATCH)。加一个动作只改表、不改代码。
 */
@Service
public class TicketService {

    private static final Map<String, String> STATUS_NAME = Map.of(
            "PENDING_DISPATCH", "待派单",
            "PROCESSING", "处理中",
            "PENDING_ACCEPT", "待验收",
            "CLOSED", "已关闭");

    private final WoTicketRepository ticketRepository;
    private final WoTicketTransitionRepository transitionRepository;
    private final SysUserRepository userRepository;
    private final SysTeamRepository teamRepository;
    private final DictService dictService;
    private final OpLogService opLogService;
    private final CacheService cacheService;

    public TicketService(WoTicketRepository ticketRepository,
                         WoTicketTransitionRepository transitionRepository,
                         SysUserRepository userRepository,
                         SysTeamRepository teamRepository,
                         DictService dictService,
                         OpLogService opLogService,
                         CacheService cacheService) {
        this.ticketRepository = ticketRepository;
        this.transitionRepository = transitionRepository;
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.dictService = dictService;
        this.opLogService = opLogService;
        this.cacheService = cacheService;
    }

    public PageResult<WoTicket> page(String status, String level, Long teamId, Long assigneeId,
                                     String kw, int page, int size) {
        int current = Math.max(page, 1);
        int rows = Math.min(Math.max(size, 1), 100);
        Page<WoTicket> result = ticketRepository.search(
                status == null ? "" : status.trim(),
                level == null ? "" : level.trim(),
                teamId, assigneeId,
                kw == null ? "" : kw.trim(),
                PageRequest.of(current - 1, rows));
        return new PageResult<>(result.getTotalElements(), current, rows, result.getContent());
    }

    public TicketDetail detail(Long id) {
        WoTicket ticket = requireTicket(id);
        CurrentUser user = AuthContext.require();
        List<TicketAction> actions = transitionRepository
                .findByFromStatusAndEnabledOrderBySortNoAsc(ticket.getStatus(), 1).stream()
                .filter(tr -> allows(tr, user.roleCode()))
                .map(tr -> new TicketAction(tr.getActionCode(), tr.getActionName()))
                .toList();
        return new TicketDetail(ticket, actions);
    }

    @Transactional
    public WoTicket dispatch(Long id, DispatchReq req) {
        WoTicket ticket = requireTicket(id);
        WoTicketTransition transition = requireTransition(ticket, "dispatch");
        if (!teamRepository.existsById(req.teamId())) {
            throw new BizException(404, "班组不存在");
        }
        SysUser assignee = userRepository.findByIdAndDeleted(req.assigneeId(), 0)
                .orElseThrow(() -> new BizException("处理人不存在"));
        if (assignee.getStatus() == null || assignee.getStatus() == 0) {
            throw new BizException("处理人已停用");
        }
        if (!req.teamId().equals(assignee.getTeamId())) {
            throw new BizException("所选处理人不属于该班组");
        }
        ticket.setTeamId(req.teamId());
        ticket.setAssigneeId(req.assigneeId());
        ticket.setDispatchTime(LocalDateTime.now());
        move(ticket, transition);
        opLogService.record("ticket", "dispatch", ticket.getId(),
                "派单 " + ticket.getTicketNo() + " 给 " + assignee.getRealName());
        cacheService.bump("stats");
        return ticket;
    }

    @Transactional
    public WoTicket submit(Long id, SubmitReq req) {
        WoTicket ticket = requireTicket(id);
        WoTicketTransition transition = requireTransition(ticket, "submit");
        ticket.setHandleDesc(req.handleDesc());
        ticket.setSubmitTime(LocalDateTime.now());
        move(ticket, transition);
        opLogService.record("ticket", "submit", ticket.getId(),
                "提交处理 " + ticket.getTicketNo() + "：" + req.handleDesc());
        cacheService.bump("stats");
        return ticket;
    }

    @Transactional
    public WoTicket accept(Long id, AcceptReq req) {
        WoTicket ticket = requireTicket(id);
        WoTicketTransition transition = requireTransition(ticket, "accept");
        if (!dictService.has("fault_cause", req.faultCause())) {
            throw new BizException("故障原因分类不在字典里：" + req.faultCause());
        }
        ticket.setFaultCause(req.faultCause());
        ticket.setHandleDesc(req.handleDesc());
        ticket.setCloseTime(LocalDateTime.now());
        move(ticket, transition);
        opLogService.record("ticket", "accept", ticket.getId(),
                "验收关闭 " + ticket.getTicketNo() + "，原因 " + dictService.label("fault_cause", req.faultCause()));
        cacheService.bump("stats");
        return ticket;
    }

    @Transactional
    public WoTicket reject(Long id, RejectReq req) {
        WoTicket ticket = requireTicket(id);
        WoTicketTransition transition = requireTransition(ticket, "reject");
        String old = ticket.getHandleDesc();
        ticket.setHandleDesc((old == null || old.isBlank() ? "" : old + "；") + "退回原因：" + req.reason());
        ticket.setSubmitTime(null);
        move(ticket, transition);
        opLogService.record("ticket", "reject", ticket.getId(),
                "退回工单 " + ticket.getTicketNo() + "：" + req.reason());
        cacheService.bump("stats");
        return ticket;
    }

    private WoTicket requireTicket(Long id) {
        return ticketRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "工单不存在"));
    }

    /**
     * 这一步就是整套流转的全部约束：状态 + 动作能在表里查到，且当前岗位在 role_codes 里。
     * 目标状态也从表里取（transition.getToStatus()），不在代码里写死。
     */
    private WoTicketTransition requireTransition(WoTicket ticket, String actionCode) {
        CurrentUser user = AuthContext.require();
        WoTicketTransition transition = transitionRepository
                .findByFromStatusAndActionCodeAndEnabled(ticket.getStatus(), actionCode, 1)
                .orElseThrow(() -> new BizException("当前状态（"
                        + STATUS_NAME.getOrDefault(ticket.getStatus(), ticket.getStatus())
                        + "）不允许执行该操作：" + actionCode));
        if (!allows(transition, user.roleCode())) {
            throw new BizException(403, "当前岗位无权执行该操作：" + transition.getActionName());
        }
        return transition;
    }

    private boolean allows(WoTicketTransition transition, String roleCode) {
        if (transition.getRoleCodes() == null || roleCode == null) {
            return false;
        }
        return Arrays.stream(transition.getRoleCodes().split(","))
                .map(String::trim)
                .anyMatch(roleCode::equals);
    }

    private void move(WoTicket ticket, WoTicketTransition transition) {
        ticket.setStatus(transition.getToStatus());
        ticketRepository.save(ticket);
    }
}