<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageHead from '@/components/PageHead.vue'
import AppIcon from '@/components/AppIcon.vue'
import PagerBar from '@/components/PagerBar.vue'
import EmptyState from '@/components/EmptyState.vue'
import BaseModal from '@/components/BaseModal.vue'
import { userApi, teamApi, dictApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { usePager } from '@/composables/usePager'
import { clearDictCache } from '@/composables/useDict'
import { toast } from '@/composables/useToast'
import { fmtTime } from '@/utils/format'

const auth = useAuthStore()

const ROLE_OPTIONS = [
  { code: 'DUTY', name: '值班员' },
  { code: 'LEADER', name: '班组长' },
  { code: 'ENGINEER', name: '检修工' },
  { code: 'ADMIN', name: '系统管理员' },
  { code: 'MANAGER', name: '部门负责人' },
]
const roleName = (code) => ROLE_OPTIONS.find((r) => r.code === code)?.name || code || '—'

/* ---------- 页签 ---------- */
const TABS = computed(() => [
  { key: 'user', label: '用户管理', icon: 'user', show: auth.hasPerm('user:manage') },
  { key: 'team', label: '班组管理', icon: 'site', show: auth.hasPerm('user:manage') },
  { key: 'dict', label: '字典管理', icon: 'log', show: auth.hasPerm('dict:manage') },
].filter((t) => t.show))
const tab = ref('user')
function pickTab(key) {
  if (tab.value === key) return
  tab.value = key
}
const tabMeta = computed(() => ({
  user: '维护登录账号、岗位与所属班组',
  team: '维护班组编码、班组长与成员归属',
  dict: '维护业务字典，保存后立即生效',
}[tab.value] || ''))

/* ---------- 公共：班组下拉 / 人员目录 ---------- */
const teamOptions = ref([])
const userOptions = ref([])

async function refreshTeamOptions() {
  try {
    const list = await teamApi.options()
    teamOptions.value = (list || []).map((t) => ({ id: t.id, name: t.name, code: t.code }))
  } catch {
    teamOptions.value = []
  }
}
async function refreshUserOptions() {
  try {
    const list = await userApi.options()
    userOptions.value = (list || []).map((u) => ({
      id: u.id, name: u.name, username: u.username, roleCode: u.roleCode, roleName: u.roleName, teamId: u.teamId ?? null,
    }))
  } catch {
    userOptions.value = []
  }
}
const leaderOptions = computed(() => userOptions.value.filter((u) => u.roleCode === 'LEADER'))

/* ---------- 用户管理 ---------- */
const uKwInput = ref('')
const uKw = ref('')
const uRole = ref('')
const uTeam = ref('')
const uStatus = ref('')

const {
  rows: userRows, total: userTotal, page: userPage, size: userSize, pages: userPages,
  loading: userLoading, load: loadUserPage, go: goUserPage, reset: resetUserPage,
} = usePager(
  (q) => userApi.page({
    ...q,
    kw: uKw.value || undefined,
    roleCode: uRole.value || undefined,
    teamId: uTeam.value || undefined,
    status: uStatus.value === '' ? undefined : uStatus.value,
  }),
  { size: 10 },
)

async function refreshUsers() {
  try {
    await loadUserPage()
    if (!userRows.value.length && userTotal.value > 0 && userPage.value > 1) await goUserPage(userPage.value - 1)
  } catch (e) {
    toast.err(e)
  }
}
async function resetUsers() {
  try {
    await resetUserPage()
  } catch (e) {
    toast.err(e)
  }
}
function applyUserKw() {
  const next = uKwInput.value.trim()
  if (next === uKw.value) {
    refreshUsers()
    return
  }
  uKw.value = next
  resetUsers()
}
function clearUserKw() {
  uKwInput.value = ''
  if (!uKw.value) return
  uKw.value = ''
  resetUsers()
}
const userFiltered = computed(() => !!(uKw.value || uRole.value || uTeam.value || uStatus.value !== ''))
function resetUserFilters() {
  uKwInput.value = ''
  uKw.value = ''
  uRole.value = ''
  uTeam.value = ''
  uStatus.value = ''
  resetUsers()
}
function onUserFilterChange() {
  resetUsers()
}
function goUserPageSafe(n) {
  goUserPage(n).catch((e) => toast.err(e))
}
const teamNameOf = (id) => (id == null ? '' : (teamOptions.value.find((t) => t.id === id)?.name || '班组 #' + id))

const userModal = reactive({ open: false, editing: null, saving: false, error: '' })
const userForm = reactive({ username: '', realName: '', roleCode: 'DUTY', teamId: '', phone: '', status: '1', password: '' })

function openCreateUser() {
  Object.assign(userForm, { username: '', realName: '', roleCode: 'DUTY', teamId: '', phone: '', status: '1', password: '' })
  userModal.editing = null
  userModal.error = ''
  userModal.open = true
}
function openEditUser(row) {
  Object.assign(userForm, {
    username: row.username || '',
    realName: row.realName || '',
    roleCode: row.roleCode || 'DUTY',
    teamId: row.teamId != null ? String(row.teamId) : '',
    phone: row.phone || '',
    status: String(row.status ?? 1),
    password: '',
  })
  userModal.editing = row
  userModal.error = ''
  userModal.open = true
}
const userFormError = computed(() => {
  const f = userForm
  if (!userModal.editing) {
    const name = f.username.trim()
    if (!name) return '登录名不能为空'
    if (name.length > 50) return '登录名最多 50 个字符'
    if (/[\s\u4e00-\u9fa5]/.test(name)) return '登录名不能包含空格或中文'
    if (f.password.length < 6 || f.password.length > 32) return '初始密码长度需在 6-32 个字符之间'
  }
  if (!f.realName.trim()) return '姓名不能为空'
  if (f.realName.trim().length > 50) return '姓名最多 50 个字符'
  if ((f.phone || '').trim().length > 32) return '手机号最多 32 个字符'
  if (!f.roleCode) return '请选择岗位'
  return ''
})
async function saveUser() {
  if (userFormError.value || userModal.saving) return
  userModal.saving = true
  userModal.error = ''
  const base = {
    realName: userForm.realName.trim(),
    phone: userForm.phone.trim(),
    teamId: userForm.teamId ? Number(userForm.teamId) : null,
    roleCode: userForm.roleCode,
    status: Number(userForm.status),
  }
  try {
    if (userModal.editing) {
      await userApi.update(userModal.editing.id, base)
      toast.ok('账号已更新')
    } else {
      await userApi.create({ ...base, username: userForm.username.trim(), password: userForm.password })
      toast.ok('账号已新增')
    }
    userModal.open = false
    await Promise.allSettled([refreshUsers(), refreshUserOptions(), refreshTeams()])
  } catch (e) {
    userModal.error = e.message || '保存失败'
  } finally {
    userModal.saving = false
  }
}

const pwdModal = reactive({ open: false, row: null, value: '', saving: false, error: '' })
function openResetPwd(row) {
  pwdModal.row = row
  pwdModal.value = ''
  pwdModal.error = ''
  pwdModal.open = true
}
const pwdError = computed(() => {
  if (pwdModal.value.length < 6 || pwdModal.value.length > 32) return '新密码长度需在 6-32 个字符之间'
  return ''
})
async function savePassword() {
  if (pwdError.value || pwdModal.saving) return
  pwdModal.saving = true
  pwdModal.error = ''
  try {
    await userApi.resetPassword(pwdModal.row.id, { password: pwdModal.value })
    pwdModal.open = false
    toast.ok(`已重置「${pwdModal.row.realName || pwdModal.row.username}」的登录密码`)
  } catch (e) {
    pwdModal.error = e.message || '重置失败'
  } finally {
    pwdModal.saving = false
  }
}

/* ---------- 班组管理 ---------- */
const teams = ref([])
const teamsLoading = ref(false)
async function refreshTeams() {
  teamsLoading.value = true
  try {
    teams.value = (await teamApi.list()) || []
  } catch (e) {
    toast.err(e)
  } finally {
    teamsLoading.value = false
  }
}

const teamModal = reactive({ open: false, editing: null, saving: false, error: '' })
const teamForm = reactive({ teamCode: '', teamName: '', leaderUserId: '', phone: '', remark: '' })

function openCreateTeam() {
  Object.assign(teamForm, { teamCode: '', teamName: '', leaderUserId: '', phone: '', remark: '' })
  teamModal.editing = null
  teamModal.error = ''
  teamModal.open = true
  if (!leaderOptions.value.length) refreshUserOptions()
}
function openEditTeam(row) {
  Object.assign(teamForm, {
    teamCode: row.teamCode || '',
    teamName: row.teamName || '',
    leaderUserId: row.leaderUserId != null ? String(row.leaderUserId) : '',
    phone: row.phone || '',
    remark: row.remark || '',
  })
  teamModal.editing = row
  teamModal.error = ''
  teamModal.open = true
  if (!leaderOptions.value.length) refreshUserOptions()
}
const teamFormError = computed(() => {
  const f = teamForm
  if (!f.teamCode.trim()) return '班组编码不能为空'
  if (f.teamCode.trim().length > 32) return '班组编码最多 32 个字符'
  if (/\s/.test(f.teamCode.trim())) return '班组编码不能包含空格'
  if (!f.teamName.trim()) return '班组名称不能为空'
  if (f.teamName.trim().length > 64) return '班组名称最多 64 个字符'
  if ((f.phone || '').trim().length > 32) return '联系电话最多 32 个字符'
  if ((f.remark || '').trim().length > 255) return '备注最多 255 个字符'
  return ''
})
async function saveTeam() {
  if (teamFormError.value || teamModal.saving) return
  teamModal.saving = true
  teamModal.error = ''
  const body = {
    teamCode: teamForm.teamCode.trim(),
    teamName: teamForm.teamName.trim(),
    leaderUserId: teamForm.leaderUserId ? Number(teamForm.leaderUserId) : null,
    phone: teamForm.phone.trim(),
    remark: teamForm.remark.trim(),
  }
  try {
    if (teamModal.editing) {
      await teamApi.update(teamModal.editing.id, body)
      toast.ok('班组已更新')
    } else {
      await teamApi.create(body)
      toast.ok('班组已新增')
    }
    teamModal.open = false
    await Promise.allSettled([refreshTeams(), refreshTeamOptions()])
  } catch (e) {
    teamModal.error = e.message || '保存失败'
  } finally {
    teamModal.saving = false
  }
}

/* ---------- 字典管理 ---------- */
const dictTypes = ref([])
const dictActiveType = ref('')
const dKwInput = ref('')
const dKw = ref('')
const dictRows = ref([])
const dictLoading = ref(false)
const dictTotalCount = computed(() => dictTypes.value.reduce((sum, t) => sum + (t.count || 0), 0))

async function refreshDictTypes() {
  try {
    dictTypes.value = (await dictApi.types()) || []
  } catch (e) {
    toast.err(e)
  }
}
async function refreshDictRows() {
  dictLoading.value = true
  try {
    dictRows.value = (await dictApi.list({
      kw: dKw.value || undefined,
      dictType: dictActiveType.value || undefined,
    })) || []
  } catch (e) {
    toast.err(e)
  } finally {
    dictLoading.value = false
  }
}
function refreshDictAll() {
  return Promise.allSettled([refreshDictTypes(), refreshDictRows()])
}
function pickDictType(type) {
  if (dictActiveType.value === type) return
  dictActiveType.value = type
  refreshDictRows()
}
function applyDictKw() {
  const next = dKwInput.value.trim()
  if (next === dKw.value) {
    refreshDictRows()
    return
  }
  dKw.value = next
  refreshDictRows()
}
function clearDictKw() {
  dKwInput.value = ''
  if (!dKw.value) return
  dKw.value = ''
  refreshDictRows()
}
const dictTypeLabel = (type) => dictTypes.value.find((t) => t.dictType === type)?.label || type
const dictActiveLabel = computed(() => dictActiveType.value ? dictTypeLabel(dictActiveType.value) : '全部字典项')

const dictModal = reactive({ open: false, editing: null, saving: false, error: '' })
const dictForm = reactive({ dictType: 'site_type', dictCode: '', dictName: '', sortNo: '', remark: '' })
const dictTypeOptions = computed(() => {
  const list = dictTypes.value.map((t) => ({ dictType: t.dictType, label: t.label }))
  if (dictForm.dictType && !list.some((t) => t.dictType === dictForm.dictType)) {
    list.push({ dictType: dictForm.dictType, label: dictForm.dictType })
  }
  return list
})

function openCreateDict() {
  const fallbackType = dictActiveType.value || dictTypes.value[0]?.dictType || 'site_type'
  const sameType = dictRows.value.filter((r) => r.dictType === dictActiveType.value)
  const maxSort = sameType.reduce((m, r) => Math.max(m, r.sortNo ?? 0), 0)
  Object.assign(dictForm, {
    dictType: fallbackType,
    dictCode: '',
    dictName: '',
    sortNo: dictActiveType.value && sameType.length ? String(maxSort + 10) : '',
    remark: '',
  })
  dictModal.editing = null
  dictModal.error = ''
  dictModal.open = true
}
function openEditDict(row) {
  Object.assign(dictForm, {
    dictType: row.dictType || '',
    dictCode: row.dictCode || '',
    dictName: row.dictName || '',
    sortNo: row.sortNo != null ? String(row.sortNo) : '',
    remark: row.remark || '',
  })
  dictModal.editing = row
  dictModal.error = ''
  dictModal.open = true
}
const dictFormError = computed(() => {
  const f = dictForm
  if (!f.dictType) return '请选择字典类型'
  if (!f.dictCode.trim()) return '字典编码不能为空'
  if (f.dictCode.trim().length > 32) return '字典编码最多 32 个字符'
  if (/\s/.test(f.dictCode.trim())) return '字典编码不能包含空格'
  if (!f.dictName.trim()) return '字典名称不能为空'
  if (f.dictName.trim().length > 64) return '字典名称最多 64 个字符'
  if (f.sortNo !== '' && !/^-?\d+$/.test(String(f.sortNo).trim())) return '排序号必须是整数'
  if ((f.remark || '').trim().length > 255) return '备注最多 255 个字符'
  return ''
})
async function saveDict() {
  if (dictFormError.value || dictModal.saving) return
  dictModal.saving = true
  dictModal.error = ''
  const body = {
    dictType: dictForm.dictType,
    dictCode: dictForm.dictCode.trim(),
    dictName: dictForm.dictName.trim(),
    sortNo: dictForm.sortNo === '' ? 0 : Number(String(dictForm.sortNo).trim()),
    remark: dictForm.remark.trim(),
  }
  try {
    if (dictModal.editing) {
      await dictApi.update(dictModal.editing.id, body)
      toast.ok('字典项已更新，各页面已同步')
    } else {
      await dictApi.create(body)
      toast.ok('字典项已新增，各页面已同步')
    }
    dictModal.open = false
    clearDictCache()
    await refreshDictAll()
  } catch (e) {
    dictModal.error = e.message || '保存失败'
  } finally {
    dictModal.saving = false
  }
}

/* ---------- 删除确认（用户 / 班组 / 字典共用） ---------- */
const del = reactive({ open: false, kind: '', row: null, busy: false })
const DEL_META = {
  user: { title: '删除账号', noun: '账号' },
  team: { title: '删除班组', noun: '班组' },
  dict: { title: '删除字典项', noun: '字典项' },
}
function askDelete(kind, row) {
  del.kind = kind
  del.row = row
  del.open = true
}
const delName = computed(() => {
  const r = del.row
  if (!r) return ''
  if (del.kind === 'user') return r.realName || r.username
  if (del.kind === 'team') return r.teamName
  return r.dictName
})
const delHint = computed(() => {
  if (del.kind === 'user') return '删除后该账号无法登录，同时会从对应班组的班组长设置中移除；历史工单记录保留。'
  if (del.kind === 'team') return '仅当班组下没有成员、也没有关联工单时才能删除，删除后不可在界面恢复。'
  return '删除后引用该编码的历史记录会显示原始编码，新建的告警/设备表单不再提供该选项。'
})
async function doDelete() {
  if (del.busy || !del.row) return
  del.busy = true
  try {
    if (del.kind === 'user') {
      await userApi.remove(del.row.id)
      toast.ok('账号已删除')
      await Promise.allSettled([refreshUsers(), refreshUserOptions(), refreshTeams()])
    } else if (del.kind === 'team') {
      await teamApi.remove(del.row.id)
      toast.ok('班组已删除')
      await Promise.allSettled([refreshTeams(), refreshTeamOptions()])
    } else {
      await dictApi.remove(del.row.id)
      toast.ok('字典项已删除，各页面已同步')
      clearDictCache()
      await refreshDictAll()
    }
    del.open = false
  } catch (e) {
    toast.err(e)
  } finally {
    del.busy = false
  }
}

/* ---------- 初始化 ---------- */
onMounted(async () => {
  if (!TABS.value.length) {
    toast.err('当前账号没有系统管理权限')
    return
  }
  tab.value = TABS.value[0].key
  await Promise.allSettled([refreshTeamOptions(), refreshUserOptions(), refreshUsers(), refreshTeams(), refreshDictTypes(), refreshDictRows()])
})
</script>

<template>
  <div class="sys">
    <PageHead title="系统管理" :meta="tabMeta" />

    <div class="lg lg--thin">
      <div class="lg-in tabs-in">
        <div class="chips" role="tablist" aria-label="系统管理分类">
          <button
            v-for="t in TABS"
            :key="t.key"
            class="chip"
            :class="{ on: tab === t.key }"
            type="button"
            role="tab"
            :aria-selected="tab === t.key"
            @click="pickTab(t.key)"
          >
            <AppIcon :name="t.icon" :size="15" />{{ t.label }}
          </button>
        </div>
        <span class="ink3">改动会即时保存到后端，并在「操作日志」里留痕</span>
      </div>
    </div>

    <!-- ===== 用户管理 ===== -->
    <template v-if="tab === 'user'">
      <div class="lg lg--thin">
        <div class="lg-in filters-in">
          <label class="search kwbox">
            <AppIcon name="search" :size="15" />
            <input v-model="uKwInput" type="text" placeholder="登录名 / 姓名 / 手机" aria-label="关键字" @keyup.enter="applyUserKw" />
            <button v-if="uKwInput" class="kw-clear" type="button" aria-label="清空关键字" @click="clearUserKw">
              <AppIcon name="close" :size="12" />
            </button>
          </label>
          <select v-model="uRole" class="field fsel" aria-label="按岗位筛选" @change="onUserFilterChange">
            <option value="">全部岗位</option>
            <option v-for="r in ROLE_OPTIONS" :key="r.code" :value="r.code">{{ r.name }}</option>
          </select>
          <select v-model="uTeam" class="field fsel" aria-label="按班组筛选" @change="onUserFilterChange">
            <option value="">全部班组</option>
            <option v-for="t in teamOptions" :key="t.id" :value="String(t.id)">{{ t.name }}</option>
          </select>
          <select v-model="uStatus" class="field fsel fsel--sm" aria-label="按状态筛选" @change="onUserFilterChange">
            <option value="">全部状态</option>
            <option value="1">启用</option>
            <option value="0">停用</option>
          </select>
          <button class="btn btn--sm btn--primary" type="button" @click="applyUserKw">
            <AppIcon name="search" :size="14" />查询
          </button>
          <button v-if="userFiltered" class="btn btn--sm btn--ghost" type="button" @click="resetUserFilters">重置</button>
          <span class="spacer" />
          <button class="btn btn--sm btn--primary" type="button" @click="openCreateUser">
            <AppIcon name="plus" :size="14" />新增账号
          </button>
        </div>
      </div>

      <div class="lg panel">
        <div class="lg-in">
          <div class="panel-head">
            <div class="h2">账号列表 <span class="count-badge">{{ userTotal }}</span></div>
            <span class="ink3">停用或删除后无法登录 · 修改角色/班组需重新登录生效</span>
            <span class="spacer" />
            <button class="btn btn--sm btn--ghost" type="button" :disabled="userLoading" @click="refreshUsers">
              <AppIcon name="refresh" :size="14" />刷新
            </button>
          </div>
          <div class="tbl-wrap">
            <table class="tbl tbl--user">
              <colgroup>
                <col style="width: 11%" />
                <col style="width: 11%" />
                <col style="width: 11%" />
                <col style="width: 10%" />
                <col style="width: 12%" />
                <col style="width: 8%" />
                <col style="width: 15%" />
                <col style="width: 22%" />
              </colgroup>
              <thead>
                <tr>
                  <th>登录名</th>
                  <th>姓名</th>
                  <th>岗位</th>
                  <th>所属班组</th>
                  <th>手机号</th>
                  <th>状态</th>
                  <th>创建时间</th>
                  <th class="right">操作</th>
                </tr>
              </thead>
              <tbody>
                <template v-if="userLoading && !userRows.length">
                  <tr v-for="n in 6" :key="'usk-' + n">
                    <td v-for="c in 8" :key="'uskc-' + c"><div class="skeleton" /></td>
                  </tr>
                </template>
                <tr v-else-if="!userRows.length">
                  <td colspan="8" class="empty-cell">
                    <EmptyState icon="user" :text="userFiltered ? '没有符合筛选条件的账号' : '还没有账号'" />
                  </td>
                </tr>
                <template v-else>
                  <tr v-for="row in userRows" :key="row.id" :class="{ on: auth.user?.userId === row.id }">
                    <td><span class="mono strong" :title="row.username">{{ row.username }}</span></td>
                    <td><span class="strong" :title="row.realName">{{ row.realName || '—' }}</span></td>
                    <td><span class="tag" :class="row.roleCode === 'ADMIN' ? 'work' : ''">{{ row.roleName || roleName(row.roleCode) }}</span></td>
                    <td :title="row.teamName || ''">{{ row.teamName || teamNameOf(row.teamId) || '未分配' }}</td>
                    <td class="tnum">{{ row.phone || '—' }}</td>
                    <td><span class="tag" :class="row.status === 1 ? 'done' : ''">{{ row.status === 1 ? '启用' : '停用' }}</span></td>
                    <td><span class="tm">{{ fmtTime(row.createTime) }}</span></td>
                    <td>
                      <div class="acts">
                        <button class="btn btn--ghost btn--sm" type="button" @click="openEditUser(row)">编辑</button>
                        <button class="btn btn--ghost btn--sm" type="button" @click="openResetPwd(row)">重置密码</button>
                        <button class="btn btn--ghost btn--sm danger" type="button" :disabled="auth.user?.userId === row.id" @click="askDelete('user', row)">删除</button>
                      </div>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
          </div>
          <div class="panel-foot">
            <span>共 {{ userTotal }} 个账号 ·「{{ auth.user?.realName || auth.user?.username }}」当前登录，不能停用或删除自己</span>
            <span class="spacer" />
            <PagerBar :page="userPage" :pages="userPages" :total="userTotal" :size="userSize" @go="goUserPageSafe" />
          </div>
        </div>
      </div>
    </template>

    <!-- ===== 班组管理 ===== -->
    <template v-else-if="tab === 'team'">
      <div class="lg panel">
        <div class="lg-in">
          <div class="panel-head">
            <div class="h2">班组列表 <span class="count-badge">{{ teams.length }}</span></div>
            <span class="ink3">班组长需为启用状态的「班组长」岗位账号 · 有成员或关联工单的班组不能删除</span>
            <span class="spacer" />
            <button class="btn btn--sm btn--ghost" type="button" :disabled="teamsLoading" @click="refreshTeams">
              <AppIcon name="refresh" :size="14" />刷新
            </button>
            <button class="btn btn--sm btn--primary" type="button" @click="openCreateTeam">
              <AppIcon name="plus" :size="14" />新增班组
            </button>
          </div>
          <div class="tbl-wrap">
            <table class="tbl tbl--team">
              <colgroup>
                <col style="width: 12%" />
                <col style="width: 15%" />
                <col style="width: 11%" />
                <col style="width: 13%" />
                <col style="width: 8%" />
                <col />
                <col style="width: 15%" />
              </colgroup>
              <thead>
                <tr>
                  <th>班组编码</th>
                  <th>班组名称</th>
                  <th>班组长</th>
                  <th>联系电话</th>
                  <th>成员数</th>
                  <th>备注</th>
                  <th class="right">操作</th>
                </tr>
              </thead>
              <tbody>
                <template v-if="teamsLoading && !teams.length">
                  <tr v-for="n in 3" :key="'tsk-' + n">
                    <td v-for="c in 7" :key="'tskc-' + c"><div class="skeleton" /></td>
                  </tr>
                </template>
                <tr v-else-if="!teams.length">
                  <td colspan="7" class="empty-cell">
                    <EmptyState icon="site" text="还没有班组，点右上角「新增班组」创建" />
                  </td>
                </tr>
                <template v-else>
                  <tr v-for="row in teams" :key="row.id">
                    <td><span class="mono strong" :title="row.teamCode">{{ row.teamCode }}</span></td>
                    <td><span class="strong" :title="row.teamName">{{ row.teamName }}</span></td>
                    <td>
                      <span v-if="row.leaderName">{{ row.leaderName }}</span>
                      <span v-else class="dim">未指定</span>
                    </td>
                    <td class="tnum">{{ row.phone || '—' }}</td>
                    <td><span class="tag" :class="row.memberCount ? 'work' : ''">{{ row.memberCount ?? 0 }} 人</span></td>
                    <td :title="row.remark || ''">{{ row.remark || '—' }}</td>
                    <td>
                      <div class="acts">
                        <button class="btn btn--ghost btn--sm" type="button" @click="openEditTeam(row)">编辑</button>
                        <button class="btn btn--ghost btn--sm danger" type="button" @click="askDelete('team', row)">删除</button>
                      </div>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
          </div>
          <div class="panel-foot">
            <span>共 {{ teams.length }} 个班组 · 成员在「用户管理」里按所属班组分配</span>
          </div>
        </div>
      </div>
    </template>

    <!-- ===== 字典管理 ===== -->
    <template v-else-if="tab === 'dict'">
      <div class="lg panel">
        <div class="lg-in">
          <div class="panel-head">
            <div class="h2">字典项 <span class="count-badge">{{ dictRows.length }}</span></div>
            <span class="ink3">编码与类型创建后不可改 · 保存后后端缓存立即失效</span>
            <span class="spacer" />
            <button class="btn btn--sm btn--ghost" type="button" :disabled="dictLoading" @click="refreshDictAll">
              <AppIcon name="refresh" :size="14" />刷新
            </button>
            <button class="btn btn--sm btn--primary" type="button" @click="openCreateDict">
              <AppIcon name="plus" :size="14" />新增字典项
            </button>
          </div>
          <div class="dict-body">
            <div class="type-list" role="group" aria-label="字典类型">
              <button class="type-item" :class="{ on: dictActiveType === '' }" type="button" @click="pickDictType('')">
                <span class="type-name">全部字典项</span>
                <span class="type-count">{{ dictTotalCount }}</span>
              </button>
              <button
                v-for="t in dictTypes"
                :key="t.dictType"
                class="type-item"
                :class="{ on: dictActiveType === t.dictType }"
                type="button"
                @click="pickDictType(t.dictType)"
              >
                <span class="type-copy">
                  <span class="type-name">{{ t.label }}</span>
                  <span class="type-code">{{ t.dictType }}</span>
                </span>
                <span class="type-count">{{ t.count }}</span>
              </button>
            </div>
            <div class="dict-main">
              <div class="dict-toolbar">
                <span class="dict-title">{{ dictActiveLabel }}</span>
                <span class="spacer" />
                <label class="search kwbox">
                  <AppIcon name="search" :size="15" />
                  <input v-model="dKwInput" type="text" placeholder="编码 / 名称 / 备注" aria-label="字典关键字" @keyup.enter="applyDictKw" />
                  <button v-if="dKwInput" class="kw-clear" type="button" aria-label="清空关键字" @click="clearDictKw">
                    <AppIcon name="close" :size="12" />
                  </button>
                </label>
                <button class="btn btn--sm btn--primary" type="button" @click="applyDictKw">
                  <AppIcon name="search" :size="14" />查询
                </button>
              </div>
              <div class="tbl-wrap">
                <table class="tbl tbl--dict">
                  <colgroup>
                    <col style="width: 11%" />
                    <col style="width: 13%" />
                    <col style="width: 15%" />
                    <col style="width: 7%" />
                    <col />
                    <col style="width: 15%" />
                  </colgroup>
                  <thead>
                    <tr>
                      <th>类型</th>
                      <th>编码</th>
                      <th>名称</th>
                      <th>排序</th>
                      <th>备注</th>
                      <th class="right">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    <template v-if="dictLoading && !dictRows.length">
                      <tr v-for="n in 6" :key="'dsk-' + n">
                        <td v-for="c in 6" :key="'dskc-' + c"><div class="skeleton" /></td>
                      </tr>
                    </template>
                    <tr v-else-if="!dictRows.length">
                      <td colspan="6" class="empty-cell">
                        <EmptyState icon="log" :text="dKw ? '没有匹配的字典项' : '该类型下还没有字典项'" />
                      </td>
                    </tr>
                    <template v-else>
                      <tr v-for="row in dictRows" :key="row.id">
                        <td><span class="tag">{{ dictTypeLabel(row.dictType) }}</span></td>
                        <td><span class="mono strong" :title="row.dictCode">{{ row.dictCode }}</span></td>
                        <td><span class="strong" :title="row.dictName">{{ row.dictName }}</span></td>
                        <td class="tnum">{{ row.sortNo ?? 0 }}</td>
                        <td :title="row.remark || ''">{{ row.remark || '—' }}</td>
                        <td>
                          <div class="acts">
                            <button class="btn btn--ghost btn--sm" type="button" @click="openEditDict(row)">编辑</button>
                            <button class="btn btn--ghost btn--sm danger" type="button" @click="askDelete('dict', row)">删除</button>
                          </div>
                        </td>
                      </tr>
                    </template>
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </div>
      </div>
    </template>

    <EmptyState v-if="!TABS.length" icon="user" text="当前账号没有系统管理权限" />

    <!-- ===== 账号表单 ===== -->
    <BaseModal v-model:open="userModal.open" :title="userModal.editing ? '编辑账号' : '新增账号'" @close="userModal.error = ''">
      <div v-if="userModal.error" class="err-banner">
        <AppIcon name="warning" :size="15" />
        <span>{{ userModal.error }}</span>
      </div>
      <div class="form-grid">
        <div class="form-item">
          <label for="uf-username">登录名 <span class="req">*</span></label>
          <input id="uf-username" v-model="userForm.username" class="field" maxlength="50" autocomplete="off" :disabled="!!userModal.editing" placeholder="如 engineer02" />
          <div v-if="userModal.editing" class="hint">登录名创建后不可修改</div>
        </div>
        <div class="form-item">
          <label for="uf-realname">姓名 <span class="req">*</span></label>
          <input id="uf-realname" v-model="userForm.realName" class="field" maxlength="50" placeholder="如 张检修" />
        </div>
        <div class="form-item">
          <label for="uf-role">岗位 <span class="req">*</span></label>
          <select id="uf-role" v-model="userForm.roleCode" class="field">
            <option v-for="r in ROLE_OPTIONS" :key="r.code" :value="r.code">{{ r.name }}</option>
          </select>
          <div class="hint">岗位决定账号能看到的菜单和可执行的操作</div>
        </div>
        <div class="form-item">
          <label for="uf-team">所属班组</label>
          <select id="uf-team" v-model="userForm.teamId" class="field">
            <option value="">不分配班组</option>
            <option v-for="t in teamOptions" :key="t.id" :value="String(t.id)">{{ t.name }}（{{ t.code }}）</option>
          </select>
        </div>
        <div class="form-item">
          <label for="uf-phone">手机号</label>
          <input id="uf-phone" v-model="userForm.phone" class="field" maxlength="32" placeholder="选填" />
        </div>
        <div class="form-item">
          <label for="uf-status">状态</label>
          <select id="uf-status" v-model="userForm.status" class="field">
            <option value="1">启用</option>
            <option value="0">停用（不能登录）</option>
          </select>
        </div>
        <div v-if="!userModal.editing" class="form-item full">
          <label for="uf-pwd">初始密码 <span class="req">*</span></label>
          <input id="uf-pwd" v-model="userForm.password" class="field" type="password" maxlength="32" autocomplete="new-password" placeholder="6-32 个字符" />
          <div class="hint">密码以 BCrypt 加密保存，请通过安全渠道告知本人，登录后可自行修改</div>
        </div>
      </div>
      <template #foot>
        <span v-if="userFormError" class="foot-err">{{ userFormError }}</span>
        <button class="btn" type="button" @click="userModal.open = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!!userFormError || userModal.saving" @click="saveUser">
          {{ userModal.saving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <!-- ===== 重置密码 ===== -->
    <BaseModal v-model:open="pwdModal.open" title="重置登录密码" @close="pwdModal.error = ''">
      <div v-if="pwdModal.error" class="err-banner">
        <AppIcon name="warning" :size="15" />
        <span>{{ pwdModal.error }}</span>
      </div>
      <p class="sub">
        为账号「<span class="strong">{{ pwdModal.row?.username }}</span>」（{{ pwdModal.row?.realName || '未填写姓名' }}）设置新的登录密码，原密码立即失效。
      </p>
      <div class="form-item" style="margin-top: 14px">
        <label for="pf-pwd">新密码 <span class="req">*</span></label>
        <input id="pf-pwd" v-model="pwdModal.value" class="field" type="password" maxlength="32" autocomplete="new-password" placeholder="6-32 个字符" />
        <div class="hint">建议包含字母与数字，重置操作会写入操作日志</div>
      </div>
      <template #foot>
        <span v-if="pwdError" class="foot-err">{{ pwdError }}</span>
        <button class="btn" type="button" @click="pwdModal.open = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!!pwdError || pwdModal.saving" @click="savePassword">
          {{ pwdModal.saving ? '提交中…' : '重置密码' }}
        </button>
      </template>
    </BaseModal>

    <!-- ===== 班组表单 ===== -->
    <BaseModal v-model:open="teamModal.open" :title="teamModal.editing ? '编辑班组' : '新增班组'" @close="teamModal.error = ''">
      <div v-if="teamModal.error" class="err-banner">
        <AppIcon name="warning" :size="15" />
        <span>{{ teamModal.error }}</span>
      </div>
      <div class="form-grid">
        <div class="form-item">
          <label for="tf-code">班组编码 <span class="req">*</span></label>
          <input id="tf-code" v-model="teamForm.teamCode" class="field" maxlength="32" placeholder="如 TRANS" />
          <div class="hint">编码全局唯一，设备/工单按编码关联</div>
        </div>
        <div class="form-item">
          <label for="tf-name">班组名称 <span class="req">*</span></label>
          <input id="tf-name" v-model="teamForm.teamName" class="field" maxlength="64" placeholder="如 传输班" />
        </div>
        <div class="form-item">
          <label for="tf-leader">班组长</label>
          <select id="tf-leader" v-model="teamForm.leaderUserId" class="field">
            <option value="">暂不指定</option>
            <option v-for="u in leaderOptions" :key="u.id" :value="String(u.id)">{{ u.name }}（{{ u.username }}）</option>
          </select>
          <div class="hint">{{ leaderOptions.length ? '只列出岗位为「班组长」且启用的账号' : '暂无「班组长」岗位的启用账号，请先在用户管理里创建' }}</div>
        </div>
        <div class="form-item">
          <label for="tf-phone">联系电话</label>
          <input id="tf-phone" v-model="teamForm.phone" class="field" maxlength="32" placeholder="选填" />
        </div>
        <div class="form-item full">
          <label for="tf-remark">备注</label>
          <textarea id="tf-remark" v-model="teamForm.remark" class="field" maxlength="255" placeholder="选填，最多 255 字" />
        </div>
      </div>
      <template #foot>
        <span v-if="teamFormError" class="foot-err">{{ teamFormError }}</span>
        <button class="btn" type="button" @click="teamModal.open = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!!teamFormError || teamModal.saving" @click="saveTeam">
          {{ teamModal.saving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <!-- ===== 字典表单 ===== -->
    <BaseModal v-model:open="dictModal.open" :title="dictModal.editing ? '编辑字典项' : '新增字典项'" @close="dictModal.error = ''">
      <div v-if="dictModal.error" class="err-banner">
        <AppIcon name="warning" :size="15" />
        <span>{{ dictModal.error }}</span>
      </div>
      <div class="form-grid">
        <div class="form-item">
          <label for="df-type">字典类型 <span class="req">*</span></label>
          <select id="df-type" v-model="dictForm.dictType" class="field" :disabled="!!dictModal.editing">
            <option v-for="t in dictTypeOptions" :key="t.dictType" :value="t.dictType">{{ t.label }}（{{ t.dictType }}）</option>
          </select>
          <div v-if="dictModal.editing" class="hint">类型与编码创建后不可修改</div>
        </div>
        <div class="form-item">
          <label for="df-code">字典编码 <span class="req">*</span></label>
          <input id="df-code" v-model="dictForm.dictCode" class="field mono" maxlength="32" :disabled="!!dictModal.editing" placeholder="如 FIBER_BREAK" />
        </div>
        <div class="form-item">
          <label for="df-name">显示名称 <span class="req">*</span></label>
          <input id="df-name" v-model="dictForm.dictName" class="field" maxlength="64" placeholder="如 光缆中断" />
        </div>
        <div class="form-item">
          <label for="df-sort">排序号</label>
          <input id="df-sort" v-model="dictForm.sortNo" class="field" type="number" step="1" placeholder="数字越小越靠前" />
        </div>
        <div class="form-item full">
          <label for="df-remark">备注</label>
          <textarea id="df-remark" v-model="dictForm.remark" class="field" maxlength="255" placeholder="选填，最多 255 字" />
        </div>
      </div>
      <template #foot>
        <span v-if="dictFormError" class="foot-err">{{ dictFormError }}</span>
        <button class="btn" type="button" @click="dictModal.open = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!!dictFormError || dictModal.saving" @click="saveDict">
          {{ dictModal.saving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <!-- ===== 删除确认 ===== -->
    <BaseModal v-model:open="del.open" :title="DEL_META[del.kind]?.title || '确认删除'">
      <p class="sub">
        确认删除{{ DEL_META[del.kind]?.noun }}「<span class="strong">{{ delName }}</span>」？
      </p>
      <p class="ink3" style="margin-top: 8px">{{ delHint }}</p>
      <template #foot>
        <button class="btn" type="button" @click="del.open = false">取消</button>
        <button class="btn btn--danger" type="button" :disabled="del.busy" @click="doDelete">
          {{ del.busy ? '删除中…' : '删除' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.sys { flex: 0 0 auto; display: flex; flex-direction: column; gap: 14px; }
.tabs-in { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; padding: 11px 14px; }
.chips { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

.filters-in { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 11px 14px; }
.kwbox { width: 240px; padding: 0 6px 0 13px; }
.kwbox input { flex: 1; min-width: 0; height: 100%; border: 0; outline: none; background: transparent; color: var(--ink); font: 13px var(--font); }
.kwbox input::placeholder { color: rgba(233, 240, 248, .36); }
.kw-clear { width: 22px; height: 22px; flex: 0 0 22px; border-radius: 50%; display: grid; place-items: center; border: 0; background: rgba(255, 255, 255, .08); color: var(--ink3); cursor: pointer; }
.kw-clear:hover { background: rgba(255, 255, 255, .15); color: var(--ink); }
.filters-in .field.fsel { width: auto; min-width: 112px; height: 34px; padding: 0 30px 0 12px; font-size: 13px; background-position: calc(100% - 17px) 14px, calc(100% - 12px) 14px; }
.filters-in .field.fsel--sm { min-width: 96px; }

.panel { flex: 0 0 auto; }
.panel > .lg-in { display: flex; flex-direction: column; }
.panel-head { flex-wrap: wrap; row-gap: 8px; }
.count-badge { display: inline-grid; place-items: center; min-width: 24px; height: 22px; margin-left: 4px; padding: 0 7px; border-radius: 999px; color: var(--blue-ink); background: rgba(10,132,255,.14); border: 1px solid rgba(10,132,255,.25); font-size: 11px; font-weight: 600; vertical-align: 2px; }
.tbl-wrap { overflow-x: auto; }
/* 窄屏下表格保持可读列宽，在卡片内横向滚动，不把列压成一字一行 */
.tbl th { white-space: nowrap; }
.tbl--user { min-width: 860px; }
.tbl--team { min-width: 760px; }
.tbl--dict { min-width: 640px; }
.tbl .right { text-align: right; }
.tbl tbody tr.on td { background: rgba(10, 132, 255, .1); }
.empty-cell { height: auto !important; white-space: normal; overflow: visible; padding: 0 !important; }
.mono { font-variant-numeric: tabular-nums; letter-spacing: .01em; }
.tnum { font-variant-numeric: tabular-nums; }
.tm { font-size: 12.5px; font-variant-numeric: tabular-nums; }
.acts { display: flex; justify-content: flex-end; gap: 2px; }
.acts .btn { height: 26px; padding: 0 7px; font-size: 12px; white-space: nowrap; }
.acts .btn.danger { color: #ffb3ad; }
.acts .btn.danger[disabled] { opacity: .35; }
.panel-foot { flex-wrap: wrap; row-gap: 6px; }
.panel-foot .spacer { margin-left: auto; }

.dict-body { display: grid; grid-template-columns: 204px minmax(0, 1fr); gap: 12px; padding: 0 16px 14px; align-items: start; }
.type-list { display: flex; flex-direction: column; gap: 4px; }
.type-item { display: flex; align-items: center; gap: 8px; width: 100%; min-height: 40px; padding: 6px 10px; border: 1px solid transparent; border-radius: var(--r-sm); background: transparent; color: var(--ink2); font: inherit; text-align: left; cursor: pointer; transition: background .2s var(--ease), color .2s var(--ease); }
.type-item:hover { background: rgba(255, 255, 255, .07); color: var(--ink); }
.type-item.on { background: rgba(255, 255, 255, .12); border-color: var(--edge-soft); color: var(--ink); }
.type-copy { display: flex; flex-direction: column; gap: 2px; min-width: 0; flex: 1; }
.type-name { font-size: 13px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.type-code { font-size: 11px; color: var(--ink3); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.type-item > .type-name { flex: 1; }
.type-count { flex: 0 0 auto; min-width: 22px; height: 20px; display: inline-grid; place-items: center; padding: 0 6px; border-radius: 999px; font-size: 11px; font-variant-numeric: tabular-nums; color: var(--ink3); background: rgba(255, 255, 255, .07); }
.type-item.on .type-count { color: var(--blue-ink); background: rgba(10, 132, 255, .16); }
.dict-main { min-width: 0; display: flex; flex-direction: column; gap: 10px; }
.dict-toolbar { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 2px 0; }
.dict-title { font-size: 13px; font-weight: 600; color: var(--ink); }
.dict-toolbar .kwbox { width: 220px; }
.dict-main .tbl-wrap { border: 1px solid rgba(255, 255, 255, .07); border-radius: var(--r-sm); }

.err-banner { display: flex; align-items: flex-start; gap: 8px; margin-bottom: 12px; padding: 9px 12px; border-radius: var(--r-sm); background: rgba(255, 69, 58, .12); border: 1px solid rgba(255, 69, 58, .32); color: #ffb3ad; font-size: 12.5px; line-height: 1.55; word-break: break-word; }
.err-banner svg { flex: 0 0 auto; margin-top: 1px; }
.req { color: #ffb3ad; }
.field[disabled] { opacity: .6; cursor: not-allowed; }
.foot-err { margin-right: auto; color: #ffb3ad; font-size: 12px; line-height: 1.4; text-align: left; }

@media (max-width: 900px) {
  .dict-body { grid-template-columns: 1fr; }
  .type-list { flex-direction: row; flex-wrap: wrap; }
  .type-item { width: auto; flex: 0 0 auto; }
  .type-code { display: none; }
  .type-item > .type-name { flex: 0 0 auto; }
}
@media (max-width: 640px) {
  .kwbox { width: 100%; flex: 1 1 100%; }
  .filters-in .field.fsel { flex: 1 1 30%; }
  .dict-toolbar .kwbox { width: 100%; flex: 1 1 100%; }
  .panel-head .ink3 { width: 100%; order: 3; }
}
</style>