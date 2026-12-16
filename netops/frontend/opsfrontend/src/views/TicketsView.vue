<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import PageHead from '@/components/PageHead.vue'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import LevelTag from '@/components/LevelTag.vue'
import PagerBar from '@/components/PagerBar.vue'
import EmptyState from '@/components/EmptyState.vue'
import BaseDrawer from '@/components/BaseDrawer.vue'
import BaseModal from '@/components/BaseModal.vue'
import { alarmApi, ticketApi } from '@/api/endpoints'
import { usePager } from '@/composables/usePager'
import { useDict } from '@/composables/useDict'
import { useDirectory } from '@/composables/useDirectory'
import { toast } from '@/composables/useToast'
import { deadlineText, fmtTime, isOverdue } from '@/utils/format'
import ExpandableStatsChart from '@/components/ExpandableStatsChart.vue'

const route = useRoute()

const STATUS_TABS = [
  { key: '', label: '全部' },
  { key: 'PENDING_DISPATCH', label: '待派单' },
  { key: 'PROCESSING', label: '处理中' },
  { key: 'PENDING_ACCEPT', label: '待验收' },
  { key: 'CLOSED', label: '已关闭' },
]

const ACTION_TITLE = { dispatch: '派单到人', submit: '提交处理', accept: '验收关闭', reject: '退回处理' }
const ACTION_CONFIRM = { dispatch: '确认派单', submit: '提交处理', accept: '验收关闭', reject: '确认退回' }
const ACTION_OK = {
  dispatch: '派单成功，工单进入处理中',
  submit: '处理已提交，等待验收',
  accept: '验收通过，工单已关闭',
  reject: '已退回处理人',
}
const status = ref('')

const kwInput = ref(typeof route.query.kw === 'string' ? route.query.kw : '')
const kw = ref(typeof route.query.kw === 'string' ? route.query.kw : '')

const { teams, users, loadingUsers, loadTeams, loadUsers } = useDirectory()
const { list: faultCauses, labelOf: faultLabel, load: loadFaultDict } = useDict('fault_cause')
const statusStats = ref([])

const { rows, total, page, size, pages, loading, load, go, reset } = usePager(
  (q) => ticketApi.page({ ...q, status: status.value || undefined, kw: kw.value || undefined }),
  { size: 10 },
)

const teamOptions = computed(() => (teams.value || []).filter((t) => t.id != null))
const teamLabel = (id) => {
  const t = (teams.value || []).find((x) => x.id === id)
  return t ? t.name : '班组 #' + id
}
const userLabel = (id) => {
  const u = (users.value || []).find((x) => x.id === id)
  return u ? u.name : '用户 #' + id
}
// 派单时先选班组，处理人只能从该班组的启用成员里挑
const teamMembers = computed(() =>
  (users.value || []).filter((u) => u.teamId != null && String(u.teamId) === String(form.teamId)),
)
const selectedTeamName = computed(() => {
  const t = teamOptions.value.find((x) => String(x.id) === String(form.teamId))
  return t ? t.name : ''
})

async function refreshList() {
  try {
    await Promise.all([load(), loadStatusStats()])
    if (!rows.value.length && total.value > 0 && page.value > 1) await go(page.value - 1)
  } catch (e) {
    toast.err(e)
  }
}

async function resetList() {
  try {
    await Promise.all([reset(), loadStatusStats()])
  } catch (e) {
    toast.err(e)
  }
}

async function loadStatusStats() {
  const statuses = STATUS_TABS.slice(1)
  const pages = await Promise.allSettled(statuses.map((item) => ticketApi.page({
    page: 1, size: 1, status: item.key, kw: kw.value || undefined,
  })))
  statusStats.value = statuses.map((item, i) => ({
    label: item.label,
    value: pages[i].status === 'fulfilled' ? pages[i].value?.total ?? null : null,
    color: item.key === 'CLOSED' ? 'var(--ok)' : item.key === 'PENDING_ACCEPT' ? 'var(--warn)' : 'var(--blue)',
  }))
}

function pickStatus(key) {
  if (status.value === key) return
  status.value = key
  resetList()
}

function applyKw() {
  const next = kwInput.value.trim()
  if (next === kw.value) {
    refreshList()
    return
  }
  kw.value = next
  resetList()
}

function clearKw() {
  kwInput.value = ''
  if (!kw.value) return
  kw.value = ''
  resetList()
}

function resetFilters() {
  status.value = ''
  kwInput.value = ''
  kw.value = ''
  resetList()
}

function goPage(n) {
  go(n).catch((e) => toast.err(e))
}

const emptyText = computed(() =>
  kw.value || status.value ? '没有符合筛选条件的工单' : '还没有工单，告警建单后会出现在这里',
)

const drawerOpen = ref(false)
const detail = ref(null)
const actions = ref([])
const detailLoading = ref(false)
const detailError = ref('')
const alarmNo = ref('')

async function fetchDetail(id) {
  try {
    const d = await ticketApi.detail(id)
    detail.value = d?.ticket || null
    actions.value = (d?.actions || []).map((a) => ({ code: a.code || a.actionCode, name: a.name || a.actionName }))
    if (detail.value?.alarmId) fetchAlarm(detail.value.alarmId)
  } catch (e) {
    detail.value = null
    actions.value = []
    detailError.value = e.message
  }
}

async function fetchAlarm(alarmId) {
  try {
    const a = await alarmApi.detail(alarmId)
    alarmNo.value = a?.alarmNo || ''
  } catch {
    alarmNo.value = ''
  }
}

async function openDetail(id) {
  drawerOpen.value = true
  detailLoading.value = true
  detailError.value = ''
  detail.value = null
  actions.value = []
  alarmNo.value = ''
  await fetchDetail(id)
  detailLoading.value = false
}

function onDrawerClose() {
  detail.value = null
  actions.value = []
  alarmNo.value = ''
}

const modalOpen = ref(false)
const actionCode = ref('')
const formErr = ref('')
const submitting = ref(false)
const form = reactive({ teamId: '', assigneeId: '', handleDesc: '', faultCause: '', reason: '' })

const modalTitle = computed(() => ACTION_TITLE[actionCode.value] || '工单动作')
const confirmText = computed(() => ACTION_CONFIRM[actionCode.value] || '确认')

function openAction(code) {
  const t = detail.value
  if (!t) return
  formErr.value = ''
  actionCode.value = code
  if (code === 'dispatch') {
    form.teamId = t.teamId != null ? String(t.teamId) : teamOptions.value[0] ? String(teamOptions.value[0].id) : ''
    form.assigneeId = t.assigneeId != null ? String(t.assigneeId) : ''
    if (!teams.value.length) loadTeams()
    if (!users.value.length) loadUsers()
  } else if (code === 'submit') {
    form.handleDesc = ''
  } else if (code === 'accept') {
    form.faultCause = t.faultCause || ''
    form.handleDesc = t.handleDesc || ''
    if (!faultCauses.value.length) loadFaultDict().catch((e) => toast.err(e))
  } else if (code === 'reject') {
    form.reason = ''
  }
  drawerOpen.value = false
  modalOpen.value = true
}

// 切换班组（或人员目录刷新）后，原来选的处理人不在新班组里就清空，避免提交到错误的人
watch(teamMembers, (members) => {
  if (form.assigneeId && !members.some((u) => String(u.id) === String(form.assigneeId))) {
    form.assigneeId = ''
  }
})

function cancelModal() {
  modalOpen.value = false
  if (detail.value) drawerOpen.value = true
}

function onModalClose() {
  if (detail.value) drawerOpen.value = true
}

async function submitAction() {
  formErr.value = ''
  const t = detail.value
  const code = actionCode.value
  if (!t) return
  let payload = null

  if (code === 'dispatch') {
    const assignee = Number(form.assigneeId)
    if (!form.teamId) {
      formErr.value = '请选择班组'
      return
    }
    if (!teamMembers.value.length) {
      formErr.value = '所选班组暂无可用成员，请先在系统管理里为该班组分配人员'
      return
    }
    if (!Number.isInteger(assignee) || assignee < 1 || !teamMembers.value.some((u) => u.id === assignee)) {
      formErr.value = '请选择该班组下的处理人'
      return
    }
    payload = { teamId: Number(form.teamId), assigneeId: assignee }
  } else if (code === 'submit') {
    if (!form.handleDesc.trim()) {
      formErr.value = '处理描述不能为空'
      return
    }
    if (form.handleDesc.length > 500) {
      formErr.value = '处理描述不能超过 500 字'
      return
    }
    payload = { handleDesc: form.handleDesc.trim() }
  } else if (code === 'accept') {
    if (!form.faultCause) {
      formErr.value = '故障原因分类不能为空'
      return
    }
    if (!form.handleDesc.trim()) {
      formErr.value = '处理描述不能为空'
      return
    }
    if (form.handleDesc.length > 500) {
      formErr.value = '处理描述不能超过 500 字'
      return
    }
    payload = { faultCause: form.faultCause, handleDesc: form.handleDesc.trim() }
  } else if (code === 'reject') {
    if (!form.reason.trim()) {
      formErr.value = '退回原因不能为空'
      return
    }
    if (form.reason.length > 200) {
      formErr.value = '退回原因不能超过 200 字'
      return
    }
    payload = { reason: form.reason.trim() }
  } else {
    return
  }

  submitting.value = true
  try {
    if (code === 'dispatch') await ticketApi.dispatch(t.id, payload)
    else if (code === 'submit') await ticketApi.submit(t.id, payload)
    else if (code === 'accept') await ticketApi.accept(t.id, payload)
    else await ticketApi.reject(t.id, payload)
    toast.ok(ACTION_OK[code])
    modalOpen.value = false
    await Promise.allSettled([refreshList(), fetchDetail(t.id)])
    drawerOpen.value = true
  } catch (e) {
    formErr.value = e.message || '操作失败'
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loadUsers()
  loadTeams()
  refreshList()
  loadFaultDict().catch((e) => toast.err(e))
})

watch(() => route.query.kw, (value) => {
  kwInput.value = typeof value === 'string' ? value : ''
  kw.value = kwInput.value
  resetList()
})
</script>

<template>
  <div class="page">
    <PageHead title="工单管理" />

    <div class="lg lg--thin filters">
      <div class="lg-in filters-in">
        <div class="chips status-tabs" role="group" aria-label="按状态筛选">
          <button
            v-for="tab in STATUS_TABS"
            :key="tab.key"
            class="chip"
            :class="{ on: status === tab.key }"
            type="button"
            @click="pickStatus(tab.key)"
          >{{ tab.label }}</button>
        </div>
        <div class="filter-search">
          <span class="filter-label">工单筛选</span>
          <span class="spacer" />
          <label class="search kwbox">
            <AppIcon name="search" :size="15" />
            <input v-model="kwInput" type="text" placeholder="工单号 / 标题关键字" aria-label="关键字" @keyup.enter="applyKw" />
            <button v-if="kwInput" class="kw-clear" type="button" aria-label="清空关键字" @click="clearKw">
              <AppIcon name="close" :size="12" />
            </button>
          </label>
          <button class="btn btn--sm btn--primary" type="button" @click="applyKw">
            <AppIcon name="search" :size="14" />查询
          </button>
          <button v-if="kw || status" class="btn btn--sm btn--ghost" type="button" @click="resetFilters">重置</button>
        </div>
      </div>
    </div>

    <ExpandableStatsChart title="工单状态统计" :items="statusStats" note="按关键词筛选 · 点击展开" />

    <div class="lg panel">
      <div class="lg-in">
        <div class="panel-head">
          <div class="h2">工单列表 <span class="count-badge">{{ total }}</span></div>
          <span class="ink3">按创建时间倒序 · 每页 {{ size }} 条</span>
          <span class="spacer" />
          <button class="btn btn--sm btn--ghost" type="button" :disabled="loading" @click="refreshList">
            <AppIcon name="refresh" :size="14" />刷新
          </button>
        </div>

        <div class="tbl-wrap">
          <table class="tbl">
            <colgroup>
              <col style="width: 17%" />
              <col />
              <col style="width: 7%" />
              <col style="width: 8.5%" />
              <col style="width: 9%" />
              <col style="width: 11%" />
              <col style="width: 10.5%" />
              <col style="width: 8.5%" />
            </colgroup>
            <thead>
              <tr>
                <th>工单号</th>
                <th>标题</th>
                <th>级别</th>
                <th>状态</th>
                <th>处理人</th>
                <th>时限</th>
                <th>创建时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <template v-if="loading && !rows.length">
                <tr v-for="n in 6" :key="'sk-' + n">
                  <td v-for="c in 8" :key="'skc-' + c"><div class="skeleton" /></td>
                </tr>
              </template>
              <tr v-else-if="!rows.length">
                <td colspan="8">
                  <EmptyState icon="ticket" :text="emptyText" />
                </td>
              </tr>
              <template v-else>
                <tr v-for="t in rows" :key="t.id" :class="{ on: detail && detail.id === t.id }">
                  <td><span class="no" :title="t.ticketNo">{{ t.ticketNo }}</span></td>
                  <td><span class="ttl" :title="t.title">{{ t.title }}</span></td>
                  <td><LevelTag :level="t.level" /></td>
                  <td><StatusTag :status="t.status" /></td>
                  <td>{{ t.assigneeId ? userLabel(t.assigneeId) : '—' }}</td>
                  <td><span class="tm" :class="{ over: isOverdue(t.deadlineTime) }">{{ deadlineText(t.deadlineTime) }}</span></td>
                  <td><span class="tm">{{ fmtTime(t.createTime) }}</span></td>
                  <td>
                    <button class="btn btn--ghost btn--sm" type="button" @click="openDetail(t.id)">详情</button>
                  </td>
                </tr>
              </template>
            </tbody>
          </table>
        </div>

        <div class="panel-foot">
          <PagerBar :page="page" :pages="pages" :total="total" :size="size" @go="goPage" />
        </div>
      </div>
    </div>

    <BaseDrawer
      v-model:open="drawerOpen"
      wide
      :title="detail ? detail.ticketNo : '工单详情'"
      :subtitle="detail ? detail.title : ''"
      @close="onDrawerClose"
    >
      <div v-if="detailLoading" class="dtl-loading">
        <div class="skeleton" style="height: 26px; width: 46%" />
        <div class="skeleton" style="height: 116px" />
        <div class="skeleton" style="height: 116px" />
      </div>

      <template v-else-if="detail">
        <div class="hero">
          <StatusTag :status="detail.status" />
          <LevelTag :level="detail.level" />
          <span class="deadline" :class="{ over: isOverdue(detail.deadlineTime) }">
            <AppIcon name="clock" :size="14" />{{ deadlineText(detail.deadlineTime) }}
          </span>
        </div>

        <section class="lg lg--thin dtl-block">
          <div class="lg-in">
            <div class="blk-title">工单信息</div>
            <dl class="kv">
              <dt>标题</dt>
              <dd>{{ detail.title }}</dd>
              <dt>关联告警</dt>
              <dd>
                <RouterLink
                  v-if="detail.alarmId"
                  class="lnk"
                  :to="'/alarms?alarmNo=' + encodeURIComponent(alarmNo || detail.alarmId)"
                >{{ alarmNo || '告警 #' + detail.alarmId }}</RouterLink>
                <span v-else class="dim">—</span>
              </dd>
              <dt>班组</dt>
              <dd>{{ detail.teamId ? teamLabel(detail.teamId) : '—' }}</dd>
              <dt>处理人</dt>
              <dd>{{ detail.assigneeId ? userLabel(detail.assigneeId) : '—' }}</dd>
            </dl>
          </div>
        </section>

        <section class="lg lg--thin dtl-block">
          <div class="lg-in">
            <div class="blk-title">流转时间</div>
            <dl class="kv">
              <dt>创建</dt>
              <dd class="tnum">{{ fmtTime(detail.createTime, true) }}</dd>
              <dt>派单</dt>
              <dd class="tnum">{{ fmtTime(detail.dispatchTime, true) }}</dd>
              <dt>提交</dt>
              <dd class="tnum">{{ fmtTime(detail.submitTime, true) }}</dd>
              <dt>关闭</dt>
              <dd class="tnum">{{ fmtTime(detail.closeTime, true) }}</dd>
            </dl>
          </div>
        </section>

        <section class="lg lg--thin dtl-block">
          <div class="lg-in">
            <div class="blk-title">处理内容</div>
            <dl class="kv">
              <dt>故障原因</dt>
              <dd>{{ detail.faultCause ? faultLabel(detail.faultCause) : '—' }}</dd>
              <dt>处理描述</dt>
              <dd class="pre">{{ detail.handleDesc || '—' }}</dd>
            </dl>
          </div>
        </section>
      </template>

      <EmptyState v-else icon="ticket" :text="detailError || '工单不存在或已被删除'" />

      <template #foot>
        <div v-if="actions.length" class="foot-actions">
          <span class="ink3">当前角色可执行</span>
          <span class="spacer" />
          <button
            v-for="a in actions"
            :key="a.code"
            class="btn btn--sm"
            :class="a.code === 'reject' ? 'btn--danger' : 'btn--primary'"
            type="button"
            :disabled="!detail"
            @click="openAction(a.code)"
          >{{ a.name }}</button>
        </div>
        <div v-else class="foot-empty">
          <AppIcon name="warning" :size="14" />当前角色无可执行动作，仅可查看工单信息
        </div>
      </template>
    </BaseDrawer>

    <BaseModal v-model:open="modalOpen" :title="modalTitle" @close="onModalClose">
      <div class="mform">
        <div v-if="formErr" class="err-banner">
          <AppIcon name="warning" :size="15" />
          <span>{{ formErr }}</span>
        </div>

        <template v-if="actionCode === 'dispatch'">
          <div class="form-item">
            <label for="dispatch-team">班组</label>
            <select id="dispatch-team" v-model="form.teamId" class="field">
              <option value="">请选择班组</option>
              <option v-for="t in teamOptions" :key="t.id" :value="String(t.id)">{{ t.name }}</option>
            </select>
          </div>
          <div class="form-item">
            <label for="dispatch-assignee">处理人</label>
            <select id="dispatch-assignee" v-model="form.assigneeId" class="field" :disabled="!form.teamId || loadingUsers">
              <option value="">
                {{ loadingUsers ? '正在加载人员…' : !form.teamId ? '请先选择班组' : teamMembers.length ? '请选择处理人' : '该班组暂无可用成员' }}
              </option>
              <option v-for="u in teamMembers" :key="u.id" :value="String(u.id)">{{ u.name }}（{{ u.role }} · {{ u.username }}）</option>
            </select>
            <div v-if="form.teamId && !loadingUsers && !teamMembers.length" class="hint">
              「{{ selectedTeamName }}」下还没有启用状态的账号，请先在「系统管理 → 用户管理」里调整人员归属。
            </div>
            <div v-else class="hint">只列出所选班组的启用成员，人员与班组在「系统管理」里维护。</div>
          </div>
        </template>

        <template v-else-if="actionCode === 'submit'">
          <div class="form-item">
            <label>处理描述</label>
            <textarea v-model="form.handleDesc" class="field" maxlength="500" rows="5" placeholder="写清现象、处理步骤和结果，验收会看这一段" />
            <div class="hint count">{{ form.handleDesc.length }} / 500</div>
          </div>
        </template>

        <template v-else-if="actionCode === 'accept'">
          <div class="form-item">
            <label>故障原因分类</label>
            <select v-model="form.faultCause" class="field">
              <option value="">请选择（字典 fault_cause）</option>
              <option v-for="d in faultCauses" :key="d.dictCode" :value="d.dictCode">{{ d.dictName }}</option>
            </select>
          </div>
          <div class="form-item">
            <label>处理描述</label>
            <textarea v-model="form.handleDesc" class="field" maxlength="500" rows="4" placeholder="写清根因和处理结果" />
            <div class="hint count">{{ form.handleDesc.length }} / 500</div>
          </div>
        </template>

        <template v-else-if="actionCode === 'reject'">
          <div class="form-item">
            <label>退回原因</label>
            <textarea v-model="form.reason" class="field" maxlength="200" rows="4" placeholder="说明哪里不达标，退回后工单回到处理中" />
            <div class="hint count">{{ form.reason.length }} / 200</div>
          </div>
        </template>
      </div>

      <template #foot>
        <button class="btn" type="button" :disabled="submitting" @click="cancelModal">取消</button>
        <span class="spacer" />
        <button
          class="btn"
          :class="actionCode === 'reject' ? 'btn--danger' : 'btn--primary'"
          type="button"
          :disabled="submitting"
          @click="submitAction"
        >{{ submitting ? '提交中…' : confirmText }}</button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.page { flex: 0 0 auto; min-height: 0; display: flex; flex-direction: column; gap: 14px; }

.filters { flex: 0 0 auto; }
.filters-in { display: flex; flex-direction: column; gap: 10px; padding: 11px 14px; }
.chips { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.status-tabs { padding-bottom: 10px; border-bottom: 1px solid rgba(255,255,255,.08); }
.filter-search { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.filter-label { font-size: 12px; color: var(--ink3); }
.count-badge { display: inline-grid; place-items: center; min-width: 24px; height: 22px; margin-left: 4px; padding: 0 7px; border-radius: 999px; color: var(--blue-ink); background: rgba(10,132,255,.14); border: 1px solid rgba(10,132,255,.25); font-size: 11px; font-weight: 600; vertical-align: 2px; }
.kwbox { width: 248px; padding: 0 6px 0 13px; }
.kwbox input { flex: 1; min-width: 0; height: 100%; border: 0; outline: none; background: transparent; color: var(--ink); font: 13px var(--font); }
.kwbox input::placeholder { color: rgba(233, 240, 248, .36); }
.kw-clear { width: 22px; height: 22px; flex: 0 0 22px; border-radius: 50%; display: grid; place-items: center; border: 0; background: rgba(255, 255, 255, .08); color: var(--ink3); cursor: pointer; }
.kw-clear:hover { background: rgba(255, 255, 255, .15); color: var(--ink); }

.panel { flex: 0 0 auto; min-height: 0; display: flex; flex-direction: column; }
.panel > .lg-in { flex: 1; min-height: 0; display: flex; flex-direction: column; }
.tbl-wrap { flex: 1; min-height: 0; overflow: auto; }
.tbl tbody tr.on td { background: rgba(10, 132, 255, .1); }
.no { font-size: 12.5px; color: var(--ink); font-variant-numeric: tabular-nums; }
.ttl { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--ink); }
.tm { font-size: 12.5px; font-variant-numeric: tabular-nums; }
.tm.over { color: #ff9d95; }
.skeleton { width: 68%; }
.skeleton + .skeleton { margin-top: 0; }

.dtl-loading { display: flex; flex-direction: column; gap: 12px; }
.hero { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.deadline { display: inline-flex; align-items: center; gap: 6px; height: 26px; padding: 0 11px; border-radius: var(--pill); font-size: 12.5px; color: var(--ink2); background: rgba(255, 255, 255, .055); border: 1px solid var(--edge-soft); font-variant-numeric: tabular-nums; }
.deadline.over { color: #ff9d95; background: rgba(255, 69, 58, .12); border-color: rgba(255, 69, 58, .34); }
.dtl-block { padding: 14px 16px; }
.blk-title { font-size: 11.5px; letter-spacing: .06em; color: var(--ink3); margin-bottom: 10px; }
.dtl-block .kv { grid-template-columns: 76px 1fr; gap: 9px 12px; }
.dtl-block .kv dd { min-width: 0; word-break: break-word; }
.pre { white-space: pre-wrap; line-height: 1.7; }
.lnk { color: var(--blue-ink); text-decoration: none; border-bottom: 1px dashed rgba(156, 203, 255, .45); }
.lnk:hover { color: #fff; }
.foot-actions { display: flex; align-items: center; gap: 8px; width: 100%; }
.foot-empty { display: flex; align-items: center; gap: 8px; color: var(--ink3); font-size: 12.5px; }

@media (max-width: 680px) {
  .kwbox { width: 100%; flex: 1 1 100%; }
  .filter-label { display: none; }
  .panel-head > .ink3 { width: 100%; order: 3; }
}

.mform { display: flex; flex-direction: column; gap: 14px; padding: 6px 0 2px; }
.err-banner { display: flex; align-items: flex-start; gap: 8px; padding: 9px 12px; border-radius: var(--r-sm); background: rgba(255, 69, 58, .12); border: 1px solid rgba(255, 69, 58, .32); color: #ffb3ad; font-size: 12.5px; line-height: 1.55; word-break: break-word; }
.err-banner svg { flex: 0 0 auto; margin-top: 1px; }
.hint { font-size: 11.5px; color: var(--ink3); line-height: 1.65; }
.count { text-align: right; font-variant-numeric: tabular-nums; }
</style>
