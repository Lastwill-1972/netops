package com.lastwill.ops.dto;

/** 派单、筛选用的最小人员条目。 */
public record UserOption(Long id, String name, String username, String roleCode, String roleName, Long teamId) {
}