package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.dto.PasswordReq;
import com.lastwill.ops.dto.UserOption;
import com.lastwill.ops.dto.UserReq;
import com.lastwill.ops.dto.UserUpdateReq;
import com.lastwill.ops.dto.UserVo;
import com.lastwill.ops.entity.SysTeam;
import com.lastwill.ops.entity.SysUser;
import com.lastwill.ops.repository.SysTeamRepository;
import com.lastwill.ops.repository.SysUserRepository;
import com.lastwill.ops.security.AuthContext;
import com.lastwill.ops.security.CurrentUser;
import com.lastwill.ops.security.Perms;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 账号管理：管理员维护登录账号、岗位与所属班组；同时给派单、筛选提供轻量人员目录。
 * 口令一律 BCrypt 入库，任何返回体都不带 password 字段。
 */
@Service
public class UserService {

    private static final Set<String> ROLES = Set.of("DUTY", "LEADER", "ENGINEER", "ADMIN", "MANAGER");

    private final SysUserRepository userRepository;
    private final SysTeamRepository teamRepository;
    private final OpLogService opLogService;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public UserService(SysUserRepository userRepository,
                       SysTeamRepository teamRepository,
                       OpLogService opLogService) {
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.opLogService = opLogService;
    }

    public PageResult<UserVo> page(String kw, String roleCode, Long teamId, Integer status, int page, int size) {
        int current = Math.max(page, 1);
        int rows = Math.min(Math.max(size, 1), 100);
        Page<SysUser> result = userRepository.search(
                kw == null ? "" : kw.trim(),
                roleCode == null ? "" : roleCode.trim(),
                teamId,
                status,
                PageRequest.of(current - 1, rows));
        Map<Long, String> teamNames = new LinkedHashMap<>();
        for (SysTeam team : teamRepository.findByDeletedOrderByIdAsc(0)) {
            teamNames.put(team.getId(), team.getTeamName());
        }
        List<UserVo> list = result.getContent().stream()
                .map(user -> toVo(user, teamNames.get(user.getTeamId())))
                .toList();
        return new PageResult<>(result.getTotalElements(), current, rows, list);
    }

    /** 人员目录：只列启用且未删除的账号，可按班组过滤（派单时先选班组再选人）。 */
    public List<UserOption> options(Long teamId) {
        return userRepository.findByDeletedAndStatusOrderByIdAsc(0, 1).stream()
                .filter(user -> teamId == null || teamId.equals(user.getTeamId()))
                .map(user -> new UserOption(user.getId(), user.getRealName(), user.getUsername(),
                        user.getRoleCode(), Perms.roleName(user.getRoleCode()), user.getTeamId()))
                .toList();
    }

    @Transactional
    public UserVo create(UserReq req) {
        String username = req.username().trim();
        String role = req.roleCode().trim();
        checkRole(role);
        Long teamId = checkTeam(req.teamId());
        int status = normalizeStatus(req.status(), 1);

        SysUser existing = userRepository.findByUsername(username).orElse(null);
        if (existing != null && existing.getDeleted() == 0) {
            throw new BizException("登录名已存在：" + username);
        }
        // 唯一键 uk_username 不区分逻辑删除：同名旧记录还在时直接复活它，否则 insert 会撞唯一键
        SysUser user = existing != null ? existing : new SysUser();
        user.setUsername(username);
        user.setPassword(encoder.encode(req.password()));
        user.setRealName(req.realName().trim());
        user.setPhone(emptyToNull(req.phone()));
        user.setTeamId(teamId);
        user.setRoleCode(role);
        user.setStatus(status);
        user.setDeleted(0);
        user = userRepository.save(user);
        opLogService.record("user", "create", user.getId(),
                "新增账号 " + user.getUsername() + "（" + user.getRealName() + "，" + Perms.roleName(role) + "）");
        return toVo(user, teamName(teamId));
    }

    @Transactional
    public UserVo update(Long id, UserUpdateReq req) {
        SysUser user = requireUser(id);
        String role = req.roleCode().trim();
        checkRole(role);
        Long teamId = checkTeam(req.teamId());
        int status = normalizeStatus(req.status(), user.getStatus() == null ? 1 : user.getStatus());

        if (id.equals(currentUserId()) && status == 0) {
            throw new BizException("不能停用当前登录的账号");
        }
        boolean wasActiveAdmin = "ADMIN".equals(user.getRoleCode()) && user.getStatus() != null && user.getStatus() == 1;
        boolean staysActiveAdmin = "ADMIN".equals(role) && status == 1;
        if (wasActiveAdmin && !staysActiveAdmin && activeAdminCount() <= 1) {
            throw new BizException("系统至少保留一名启用状态的管理员");
        }

        user.setRealName(req.realName().trim());
        user.setPhone(emptyToNull(req.phone()));
        user.setTeamId(teamId);
        user.setRoleCode(role);
        user.setStatus(status);
        user = userRepository.save(user);
        opLogService.record("user", "update", user.getId(),
                "修改账号 " + user.getUsername() + "（" + user.getRealName() + "，" + Perms.roleName(role) + "，"
                        + (status == 1 ? "启用" : "停用") + "）");
        return toVo(user, teamName(teamId));
    }

    @Transactional
    public void resetPassword(Long id, PasswordReq req) {
        SysUser user = requireUser(id);
        user.setPassword(encoder.encode(req.password()));
        userRepository.save(user);
        opLogService.record("user", "reset", user.getId(), "重置账号 " + user.getUsername() + " 的登录密码");
    }

    @Transactional
    public void delete(Long id) {
        SysUser user = requireUser(id);
        if (id.equals(currentUserId())) {
            throw new BizException("不能删除当前登录的账号");
        }
        if ("ADMIN".equals(user.getRoleCode()) && user.getStatus() != null && user.getStatus() == 1
                && activeAdminCount() <= 1) {
            throw new BizException("系统至少保留一名启用状态的管理员");
        }
        user.setDeleted(1);
        user.setStatus(0);
        userRepository.save(user);
        // 账号被删后不能继续当班组长：把班组上的 leader_user_id 清掉
        for (SysTeam team : teamRepository.findByDeletedOrderByIdAsc(0)) {
            if (id.equals(team.getLeaderUserId())) {
                team.setLeaderUserId(null);
                teamRepository.save(team);
            }
        }
        opLogService.record("user", "delete", user.getId(), "删除账号 " + user.getUsername() + "（" + user.getRealName() + "）");
    }

    private SysUser requireUser(Long id) {
        return userRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "账号不存在"));
    }

    private void checkRole(String roleCode) {
        if (!ROLES.contains(roleCode)) {
            throw new BizException("岗位不在允许范围内：" + roleCode);
        }
    }

    private Long checkTeam(Long teamId) {
        if (teamId == null) {
            return null;
        }
        teamRepository.findByIdAndDeleted(teamId, 0)
                .orElseThrow(() -> new BizException("所属班组不存在：" + teamId));
        return teamId;
    }

    private String teamName(Long teamId) {
        if (teamId == null) {
            return null;
        }
        return teamRepository.findById(teamId).map(SysTeam::getTeamName).orElse(null);
    }

    private int normalizeStatus(Integer status, int fallback) {
        if (status == null) {
            return fallback;
        }
        return status == 0 ? 0 : 1;
    }

    private long activeAdminCount() {
        return userRepository.countByRoleCodeAndStatusAndDeleted("ADMIN", 1, 0);
    }

    private Long currentUserId() {
        CurrentUser user = AuthContext.get();
        return user == null ? null : user.userId();
    }

    private String emptyToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private UserVo toVo(SysUser user, String teamName) {
        return new UserVo(user.getId(), user.getUsername(), user.getRealName(), user.getPhone(),
                user.getTeamId(), teamName, user.getRoleCode(), Perms.roleName(user.getRoleCode()),
                user.getStatus(), user.getCreateTime());
    }
}