package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.entity.SysDict;
import com.lastwill.ops.entity.SysTeam;
import com.lastwill.ops.entity.WoTicketTransition;
import com.lastwill.ops.repository.AlAlarmRepository;
import com.lastwill.ops.repository.CmDeviceRepository;
import com.lastwill.ops.repository.CmLinkRepository;
import com.lastwill.ops.repository.CmSiteRepository;
import com.lastwill.ops.repository.SysDictRepository;
import com.lastwill.ops.repository.SysTeamRepository;
import com.lastwill.ops.repository.SysUserRepository;
import com.lastwill.ops.repository.WoTicketRepository;
import com.lastwill.ops.repository.WoTicketTransitionRepository;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.service.DictService;
import com.lastwill.ops.security.RequirePerm;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/meta")
public class MetaController {

    private final SysDictRepository dictRepository;
    private final SysTeamRepository teamRepository;
    private final SysUserRepository userRepository;
    private final CmSiteRepository siteRepository;
    private final CmDeviceRepository deviceRepository;
    private final CmLinkRepository linkRepository;
    private final AlAlarmRepository alarmRepository;
    private final WoTicketRepository ticketRepository;
    private final WoTicketTransitionRepository transitionRepository;
    private final DictService dictService;

    public MetaController(SysDictRepository dictRepository,
                          SysTeamRepository teamRepository,
                          SysUserRepository userRepository,
                          CmSiteRepository siteRepository,
                          CmDeviceRepository deviceRepository,
                          CmLinkRepository linkRepository,
                          AlAlarmRepository alarmRepository,
                          WoTicketRepository ticketRepository,
                          WoTicketTransitionRepository transitionRepository,
                          DictService dictService) {
        this.dictRepository = dictRepository;
        this.teamRepository = teamRepository;
        this.userRepository = userRepository;
        this.siteRepository = siteRepository;
        this.deviceRepository = deviceRepository;
        this.linkRepository = linkRepository;
        this.alarmRepository = alarmRepository;
        this.ticketRepository = ticketRepository;
        this.transitionRepository = transitionRepository;
        this.dictService = dictService;
    }

    /**
     * 某类字典，按 sort_no 排序；例：/api/meta/dicts/alarm_level。
     * 状态与班组不是 sys_dict 里的行，而是枚举/班组表：这里按同一结构返回，避免调用方拿到空数组。
     */
    @GetMapping("/dicts/{dictType}")
    @RequirePerm(Perms.DICT_VIEW)
    public Result<List<SysDict>> dicts(@PathVariable String dictType) {
        if ("ALARM_STATUS".equals(dictType)) {
            return Result.ok(virtual("ALARM_STATUS", List.of(
                    new String[]{"NEW", "待处理"},
                    new String[]{"TICKETED", "已建单"},
                    new String[]{"IGNORED", "已忽略"})));
        }
        if ("TICKET_STATUS".equals(dictType)) {
            return Result.ok(virtual("TICKET_STATUS", List.of(
                    new String[]{"PENDING_DISPATCH", "待派单"},
                    new String[]{"PROCESSING", "处理中"},
                    new String[]{"PENDING_ACCEPT", "待验收"},
                    new String[]{"CLOSED", "已关闭"})));
        }
        if ("TEAM".equals(dictType)) {
            List<SysDict> rows = new java.util.ArrayList<>();
            int sort = 1;
            for (SysTeam team : teamRepository.findByDeletedOrderByIdAsc(0)) {
                SysDict d = new SysDict();
                d.setDictType("TEAM");
                d.setDictCode(team.getTeamCode());
                d.setDictName(team.getTeamName());
                d.setSortNo(sort++);
                d.setRemark(team.getRemark());
                rows.add(d);
            }
            return Result.ok(rows);
        }
        return Result.ok(dictService.list(dictType));
    }

    private List<SysDict> virtual(String type, List<String[]> pairs) {
        List<SysDict> rows = new java.util.ArrayList<>();
        int sort = 1;
        for (String[] pair : pairs) {
            SysDict d = new SysDict();
            d.setDictType(type);
            d.setDictCode(pair[0]);
            d.setDictName(pair[1]);
            d.setSortNo(sort++);
            rows.add(d);
        }
        return rows;
    }

    /** 从某状态出发允许的迁移；例：/api/meta/ticket-transitions/PENDING_DISPATCH */
    @GetMapping("/ticket-transitions/{fromStatus}")
    @RequirePerm(Perms.TICKET_VIEW)
    public Result<List<WoTicketTransition>> transitions(@PathVariable String fromStatus) {
        return Result.ok(transitionRepository.findByFromStatusAndEnabledOrderBySortNoAsc(fromStatus, 1));
    }

    /** 九张表各有多少行：连库通不通看这一个接口 */
    @GetMapping("/stats")
    @RequirePerm(Perms.STAT_VIEW)
    public Result<Map<String, Long>> stats() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("site", siteRepository.count());
        m.put("device", deviceRepository.count());
        m.put("link", linkRepository.count());
        m.put("alarm", alarmRepository.count());
        m.put("ticket", ticketRepository.count());
        m.put("team", teamRepository.count());
        m.put("user", userRepository.count());
        m.put("dict", dictRepository.count());
        m.put("transition", transitionRepository.count());
        return Result.ok(m);
    }
}
