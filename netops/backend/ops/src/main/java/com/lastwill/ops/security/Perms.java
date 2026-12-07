package com.lastwill.ops.security;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 按钮级权限：角色 -> 权限码。权限码就是前端按钮上的 data-perm，后端用它判越权。
 * 集中放一个类，是为了改权限只改这一处；将来要后台可配，把这里换成查库即可。
 */
public final class Perms {

    private Perms() {
    }

    public static final String SITE_VIEW = "site:view";
    public static final String SITE_EDIT = "site:edit";
    public static final String DEVICE_VIEW = "device:view";
    public static final String DEVICE_EDIT = "device:edit";
    public static final String DEVICE_IMPORT = "device:import";
    public static final String ALARM_VIEW = "alarm:view";
    public static final String ALARM_CONFIRM = "alarm:confirm";
    public static final String TICKET_VIEW = "ticket:view";
    public static final String TICKET_CREATE = "ticket:create";
    public static final String TICKET_DISPATCH = "ticket:dispatch";
    public static final String TICKET_HANDLE = "ticket:handle";
    public static final String TICKET_ACCEPT = "ticket:accept";
    public static final String STAT_VIEW = "stat:view";
    public static final String USER_MANAGE = "user:manage";
    public static final String DICT_MANAGE = "dict:manage";
    public static final String DICT_VIEW = "dict:view";
    public static final String AI_ASK = "ai:ask";

    private static final Set<String> DUTY = Set.of(SITE_VIEW, DEVICE_VIEW, ALARM_VIEW, ALARM_CONFIRM,
            TICKET_VIEW, TICKET_CREATE, DICT_VIEW, AI_ASK);

    private static final Set<String> LEADER = Set.of(SITE_VIEW, DEVICE_VIEW, ALARM_VIEW, TICKET_VIEW,
            TICKET_DISPATCH, TICKET_ACCEPT, STAT_VIEW, DICT_VIEW, AI_ASK);

    private static final Set<String> ENGINEER = Set.of(SITE_VIEW, DEVICE_VIEW, ALARM_VIEW, TICKET_VIEW,
            TICKET_HANDLE, DICT_VIEW, AI_ASK);

    private static final Set<String> MANAGER = Set.of(SITE_VIEW, DEVICE_VIEW, ALARM_VIEW, TICKET_VIEW,
            TICKET_ACCEPT, STAT_VIEW, DICT_VIEW, AI_ASK);

    private static final Set<String> ADMIN;

    static {
        Set<String> all = new LinkedHashSet<>(Set.of(SITE_VIEW, SITE_EDIT, DEVICE_VIEW, DEVICE_EDIT, DEVICE_IMPORT,
                ALARM_VIEW, ALARM_CONFIRM, TICKET_VIEW, TICKET_CREATE, TICKET_DISPATCH, TICKET_HANDLE,
                TICKET_ACCEPT, STAT_VIEW, USER_MANAGE, DICT_MANAGE, DICT_VIEW, AI_ASK));
        ADMIN = Set.copyOf(all);
    }

    public static Set<String> of(String roleCode) {
        if (roleCode == null) {
            return Set.of();
        }
        return switch (roleCode) {
            case "DUTY" -> DUTY;
            case "LEADER" -> LEADER;
            case "ENGINEER" -> ENGINEER;
            case "ADMIN" -> ADMIN;
            case "MANAGER" -> MANAGER;
            default -> Set.of();
        };
    }

    public static String roleName(String roleCode) {
        if (roleCode == null) {
            return "未知岗位";
        }
        return switch (roleCode) {
            case "DUTY" -> "值班员";
            case "LEADER" -> "班组长";
            case "ENGINEER" -> "检修工";
            case "ADMIN" -> "系统管理员";
            case "MANAGER" -> "部门负责人";
            default -> roleCode;
        };
    }
}