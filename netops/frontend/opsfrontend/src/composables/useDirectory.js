// composables/useDirectory.js — 班组/人员目录
// 后端目前没有「班组列表」「成员列表」接口（MetaController 只有 dicts / ticket-transitions / stats）。
// 班组：先用 /api/stats/teams（需要 stat:view，班组长/主管/管理员都有），取不到回落到种子班组。
// 人员：只能给种子账号映射，界面明确提示「手填用户ID」，后端补 /api/users 之后替换 loadUsers。
import { ref } from 'vue'
import { statsApi } from '@/api/endpoints'

export const SEED_TEAMS = [
  { id: 1, name: '传输班' },
  { id: 2, name: '电源班' },
]

export const SEED_USERS = [
  { id: 1, name: '王值班', role: '值班员' },
  { id: 2, name: '李班组', role: '班组长' },
  { id: 3, name: '张检修', role: '检修员' },
  { id: 4, name: '系统管理员', role: '管理员' },
  { id: 5, name: '赵部门', role: '部门主管' },
]

export function useDirectory() {
  const teams = ref([])
  const users = ref([])
  const teamsFromApi = ref(false)

  async function loadTeams() {
    try {
      const list = await statsApi.teams()
      if (Array.isArray(list) && list.length) {
        teams.value = list.map((t) => ({ id: t.teamId, name: t.teamName }))
        teamsFromApi.value = true
        return teams.value
      }
    } catch {
      /* 403 或后端不可用：回落到种子班组 */
    }
    teams.value = SEED_TEAMS
    teamsFromApi.value = false
    return teams.value
  }

  async function loadUsers() {
    users.value = SEED_USERS
    return users.value
  }

  return { teams, users, teamsFromApi, loadTeams, loadUsers }
}
