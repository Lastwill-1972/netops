package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.TeamOption;
import com.lastwill.ops.dto.TeamReq;
import com.lastwill.ops.dto.TeamVo;
import com.lastwill.ops.entity.SysTeam;
import com.lastwill.ops.entity.SysUser;
import com.lastwill.ops.repository.SysTeamRepository;
import com.lastwill.ops.repository.SysUserRepository;
import com.lastwill.ops.repository.WoTicketRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 班组管理：维护班组编码、名称、班组长和联系方式；删除前先确认没有成员和关联工单。
 */
@Service
public class TeamService {

    private final SysTeamRepository teamRepository;
    private final SysUserRepository userRepository;
    private final WoTicketRepository ticketRepository;
    private final OpLogService opLogService;

    public TeamService(SysTeamRepository teamRepository,
                       SysUserRepository userRepository,
                       WoTicketRepository ticketRepository,
                       OpLogService opLogService) {
        this.teamRepository = teamRepository;
        this.userRepository = userRepository;
        this.ticketRepository = ticketRepository;
        this.opLogService = opLogService;
    }

    public List<TeamVo> list() {
        List<TeamVo> result = new ArrayList<>();
        for (SysTeam team : teamRepository.findByDeletedOrderByIdAsc(0)) {
            result.add(toVo(team));
        }
        return result;
    }

    /** 下拉目录：只给最小字段，任何能看工单的账号都能取。 */
    public List<TeamOption> options() {
        return teamRepository.findByDeletedOrderByIdAsc(0).stream()
                .map(team -> new TeamOption(team.getId(), team.getTeamName(), team.getTeamCode(), team.getLeaderUserId()))
                .toList();
    }

    @Transactional
    public TeamVo create(TeamReq req) {
        String code = req.teamCode().trim();
        SysTeam existing = teamRepository.findByTeamCode(code).orElse(null);
        if (existing != null && existing.getDeleted() == 0) {
            throw new BizException("班组编码已存在：" + code);
        }
        String leaderName = validateLeader(req.leaderUserId());
        SysTeam team = existing != null ? existing : new SysTeam();
        team.setTeamCode(code);
        team.setTeamName(req.teamName().trim());
        team.setLeaderUserId(req.leaderUserId());
        team.setPhone(emptyToNull(req.phone()));
        team.setRemark(emptyToNull(req.remark()));
        team.setDeleted(0);
        team = teamRepository.save(team);
        opLogService.record("team", "create", team.getId(),
                "新增班组 " + team.getTeamCode() + " " + team.getTeamName()
                        + (leaderName == null ? "" : "，班组长 " + leaderName));
        return toVo(team);
    }

    @Transactional
    public TeamVo update(Long id, TeamReq req) {
        SysTeam team = requireTeam(id);
        String code = req.teamCode().trim();
        if (!team.getTeamCode().equals(code)) {
            SysTeam sameCode = teamRepository.findByTeamCode(code).orElse(null);
            if (sameCode != null && !sameCode.getId().equals(id)) {
                throw new BizException("班组编码已存在：" + code);
            }
        }
        String leaderName = validateLeader(req.leaderUserId());
        team.setTeamCode(code);
        team.setTeamName(req.teamName().trim());
        team.setLeaderUserId(req.leaderUserId());
        team.setPhone(emptyToNull(req.phone()));
        team.setRemark(emptyToNull(req.remark()));
        team = teamRepository.save(team);
        opLogService.record("team", "update", team.getId(),
                "修改班组 " + team.getTeamCode() + " " + team.getTeamName()
                        + (leaderName == null ? "" : "，班组长 " + leaderName));
        return toVo(team);
    }

    @Transactional
    public void delete(Long id) {
        SysTeam team = requireTeam(id);
        long members = userRepository.countByTeamIdAndDeleted(id, 0);
        if (members > 0) {
            throw new BizException("该班组下还有 " + members + " 名成员，请先调整他们的所属班组");
        }
        if (ticketRepository.existsByTeamIdAndDeleted(id, 0)) {
            throw new BizException("该班组仍关联着工单，无法删除");
        }
        team.setDeleted(1);
        teamRepository.save(team);
        opLogService.record("team", "delete", team.getId(), "删除班组 " + team.getTeamCode() + " " + team.getTeamName());
    }

    private SysTeam requireTeam(Long id) {
        return teamRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "班组不存在"));
    }

    /** 班组长可为空；填了就必须是启用状态的「班组长」岗位账号。返回姓名用于日志。 */
    private String validateLeader(Long leaderUserId) {
        if (leaderUserId == null) {
            return null;
        }
        SysUser leader = userRepository.findByIdAndDeleted(leaderUserId, 0)
                .orElseThrow(() -> new BizException("所选班组长账号不存在"));
        if (!"LEADER".equals(leader.getRoleCode())) {
            throw new BizException("班组长必须选择岗位为「班组长」的账号：" + leader.getRealName());
        }
        if (leader.getStatus() == null || leader.getStatus() == 0) {
            throw new BizException("所选班组长账号已停用：" + leader.getRealName());
        }
        return leader.getRealName();
    }

    private String emptyToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private TeamVo toVo(SysTeam team) {
        String leaderName = null;
        if (team.getLeaderUserId() != null) {
            leaderName = userRepository.findById(team.getLeaderUserId())
                    .filter(user -> user.getDeleted() == null || user.getDeleted() == 0)
                    .map(SysUser::getRealName)
                    .orElse(null);
        }
        long members = userRepository.countByTeamIdAndDeleted(team.getId(), 0);
        return new TeamVo(team.getId(), team.getTeamCode(), team.getTeamName(),
                team.getLeaderUserId(), leaderName, team.getPhone(), team.getRemark(),
                members, team.getCreateTime());
    }
}