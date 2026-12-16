// composables/useDirectory.js — 班组/人员目录
// 班组：/api/teams/options（最小字段，能看工单的账号都可取）。
// 人员：/api/users/options（启用且未删除的账号，可按 teamId 过滤，含岗位与所属班组）。
import { ref } from 'vue'
import { teamApi, userApi } from '@/api/endpoints'

export function useDirectory() {
  const teams = ref([])
  const users = ref([])
  const loadingTeams = ref(false)
  const loadingUsers = ref(false)

  async function loadTeams() {
    loadingTeams.value = true
    try {
      const list = await teamApi.options()
      teams.value = (list || []).map((t) => ({
        id: t.id,
        name: t.name,
        code: t.code,
        leaderUserId: t.leaderUserId ?? null,
      }))
    } catch {
      teams.value = []
    } finally {
      loadingTeams.value = false
    }
    return teams.value
  }

  async function loadUsers(teamId) {
    loadingUsers.value = true
    try {
      const list = await userApi.options(teamId != null && teamId !== '' ? { teamId } : undefined)
      users.value = (list || []).map((u) => ({
        id: u.id,
        name: u.name,
        username: u.username,
        role: u.roleName,
        roleCode: u.roleCode,
        teamId: u.teamId ?? null,
      }))
    } catch {
      users.value = []
    } finally {
      loadingUsers.value = false
    }
    return users.value
  }

  return { teams, users, loadingTeams, loadingUsers, loadTeams, loadUsers }
}