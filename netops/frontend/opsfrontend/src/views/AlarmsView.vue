<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { alarmApi, deviceApi } from '@/api/endpoints'
import { dictLabels } from '@/composables/useDict'
import { usePager } from '@/composables/usePager'
import { toast } from '@/composables/useToast'
import { openAi } from '@/composables/useAiDrawer'
import { useAuthStore } from '@/stores/auth'
import { fmtTime, fromNow, levelText } from '@/utils/format'
import PageHead from '@/components/PageHead.vue'
import AppIcon from '@/components/AppIcon.vue'
import LevelTag from '@/components/LevelTag.vue'
import StatusTag from '@/components/StatusTag.vue'
import PagerBar from '@/components/PagerBar.vue'
import EmptyState from '@/components/EmptyState.vue'
import RcaDrawer from './alarms/RcaDrawer.vue'
import ExpandableStatsChart from '@/components/ExpandableStatsChart.vue'

const auth = useAuthStore()
const route = useRoute()

const LEVELS = [
  { code: '', label: '全部' },
  { code: 'CRITICAL' },
  { code: 'MAJOR' },
  { code: 'MINOR' },
  { code: 'WARNING' },
]
const STATUSES = [
  { code: '', label: '全部' },
  { code: 'NEW', label: '待处理' },
  { code: 'TICKETED', label: '已建单' },
]

const filters = reactive({ level: '', status: '', deviceId: '' })
const noDraft = ref(typeof route.query.alarmNo === 'string' ? route.query.alarmNo : '')
const noApplied = ref(typeof route.query.alarmNo === 'string' ? route.query.alarmNo : '')
const devices = ref([])
const typeLabel = ref((code) => code)
const confirmingId = ref(null)
const rcaOpen = ref(false)
const rcaAlarm = ref(null)
const severityStats = ref([])

const hasFilter = computed(
  () => !!(filters.level || filters.status || filters.deviceId !== '' || noApplied.value),
)
const deviceMap = computed(() => {
  const map = {}
  for (const d of devices.value) map[d.id] = d
  return map
})

const { page, size, total, rows, loading, pages, load, go, reset } = usePager(
  (q) =>
    alarmApi.page({
      ...q,
      level: filters.level,
      status: filters.status,
      deviceId: filters.deviceId,
      alarmNo: noApplied.value,
    }),
  { size: 10 },
)

async function run(task) {
  try {
    await task()
  } catch (e) {
    toast.err(e)
  }
}
const applyReset = async () => {
  await Promise.all([run(() => reset()), loadSeverityStats()])
}
const doRefresh = () => Promise.all([run(() => load()), loadSeverityStats()])
const doGo = (n) => run(() => go(n))

function setLevel(code) {
  if (filters.level === code) return
  filters.level = code
  applyReset()
}
function setStatus(code) {
  if (filters.status === code) return
  filters.status = code
  applyReset()
}
function searchNo() {
  noApplied.value = noDraft.value.trim()
  applyReset()
}
function clearNo() {
  noDraft.value = ''
  noApplied.value = ''
  applyReset()
}
function resetFilters() {
  filters.level = ''
  filters.status = ''
  filters.deviceId = ''
  noDraft.value = ''
  noApplied.value = ''
  applyReset()
}

async function loadSeverityStats() {
  const levels = [
    { code: 'CRITICAL', label: '紧急', color: 'var(--crit)' },
    { code: 'MAJOR', label: '重要', color: 'var(--warn)' },
    { code: 'MINOR', label: '次要', color: '#e5b800' },
    { code: 'WARNING', label: '提示', color: 'var(--info)' },
  ]
  const pages = await Promise.allSettled(levels.map((item) => alarmApi.page({
    page: 1, size: 1, level: item.code, status: filters.status,
    deviceId: filters.deviceId, alarmNo: noApplied.value,
  })))
  severityStats.value = levels.map((item, i) => ({
    ...item,
    value: pages[i].status === 'fulfilled' ? pages[i].value?.total ?? 0 : null,
  }))
}

const typeName = (code) => typeLabel.value(code)
function deviceName(row) {
  return deviceMap.value[row.deviceId]?.deviceName || '设备 #' + row.deviceId
}
function deviceCode(row) {
  return deviceMap.value[row.deviceId]?.deviceCode || '—'
}

async function loadDevices() {
  try {
    const data = await deviceApi.page({ page: 1, size: 100 })
    devices.value = data?.list || []
  } catch (e) {
    toast.err(e)
  }
}

async function confirmAlarm(row) {
  if (confirmingId.value != null) return
  confirmingId.value = row.id
  try {
    const ticket = await alarmApi.confirm(row.id)
    row.status = 'TICKETED'
    if (ticket?.id) row.ticketId = ticket.id
    const bits = ['已建单']
    if (ticket?.ticketNo) bits.push(ticket.ticketNo)
    if (ticket?.title) bits.push(ticket.title)
    toast.ok(bits.join(' · '))
  } catch (e) {
    toast.err(e)
  } finally {
    confirmingId.value = null
  }
}

function openRca(row) {
  rcaAlarm.value = row
  rcaOpen.value = true
}

function askAi(row) {
  const q =
    '告警 ' + row.alarmNo + '：' + typeName(row.alarmType) + '（' + levelText(row.alarmLevel) + '），' +
    (row.content || '无描述') + '。请分析可能原因并给出处置建议。'
  openAi(q)
}

onMounted(() => {
  loadDevices()
  dictLabels('alarm_type')
    .then((fn) => { typeLabel.value = fn })
    .catch(() => {})
  doRefresh()
  loadSeverityStats()
})

watch(() => route.query.alarmNo, (value) => {
  noDraft.value = typeof value === 'string' ? value : ''
  noApplied.value = noDraft.value
  applyReset()
})
</script>

<template>
  <PageHead
    title="告警监控"
    meta="按接入顺序倒序"
  >
    <template #actions>
      <button class="btn btn--sm" type="button" :disabled="loading" @click="doRefresh">
        <AppIcon name="refresh" :size="15" />刷新
      </button>
    </template>
  </PageHead>

  <section class="lg filters">
    <div class="lg-in filters-in">
      <div class="frow">
        <span class="flabel">级别</span>
        <button
          v-for="lv in LEVELS"
          :key="lv.code || 'all'"
          class="chip lv"
          :class="{ on: filters.level === lv.code }"
          type="button"
          @click="setLevel(lv.code)"
        >
          <LevelTag v-if="lv.code" :level="lv.code" />
          <template v-else>全部</template>
        </button>
        <span class="vsep" />
        <span class="flabel">状态</span>
        <button
          v-for="st in STATUSES"
          :key="st.code || 'all'"
          class="chip"
          :class="{ on: filters.status === st.code }"
          type="button"
          @click="setStatus(st.code)"
        >
          {{ st.label }}
        </button>
      </div>

      <div class="frow">
        <span class="flabel">设备</span>
        <select v-model="filters.deviceId" class="field dev-sel" aria-label="按设备筛选" @change="applyReset">
          <option value="">全部设备</option>
          <option v-for="d in devices" :key="d.id" :value="d.id">{{ d.deviceName }} · {{ d.deviceCode }}</option>
        </select>

        <span class="flabel flabel--gap">告警编号</span>
        <input
          v-model="noDraft"
          class="field no-input"
          type="text"
          placeholder="输入编号后回车"
          aria-label="告警编号"
          @keyup.enter="searchNo"
        />
        <button v-if="noDraft || noApplied" class="btn btn--ghost btn--sm" type="button" aria-label="清除编号" @click="clearNo">
          <AppIcon name="close" :size="14" />
        </button>
        <button class="btn btn--sm" type="button" @click="searchNo">
          <AppIcon name="search" :size="14" />查询
        </button>
        <span class="spacer" />
        <button v-if="hasFilter" class="btn btn--ghost btn--sm" type="button" @click="resetFilters">重置筛选</button>
      </div>
    </div>
  </section>

  <ExpandableStatsChart title="告警级别统计" :items="severityStats" note="按状态、设备和编号筛选 · 点击展开" />

  <section class="lg table-card">
    <div class="lg-in">
      <div class="panel-head">
        <div class="h2">告警列表</div>
        <span class="ink3">{{ loading ? '读取中…' : '共 ' + total + ' 条' }}</span>
      </div>

      <div class="panel-body">
        <table class="tbl" :aria-busy="loading">
          <colgroup>
            <col style="width: 142px" />
            <col style="width: 68px" />
            <col style="width: 92px" />
            <col style="width: 126px" />
            <col />
            <col style="width: 106px" />
            <col style="width: 76px" />
            <col style="width: 90px" />
            <col style="width: 120px" />
          </colgroup>
          <thead>
            <tr>
              <th>告警编号</th>
              <th>级别</th>
              <th>类型</th>
              <th>设备</th>
              <th>内容</th>
              <th>发生时间</th>
              <th>来源</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody v-if="loading">
            <tr v-for="i in 6" :key="'sk' + i">
              <td v-for="(w, j) in [92, 38, 58, 96, 128, 66, 46, 48, 118]" :key="j">
                <div class="skeleton" :style="{ width: w + 'px' }" />
              </td>
            </tr>
          </tbody>
          <tbody v-else-if="rows.length">
            <tr v-for="row in rows" :key="row.id">
              <td class="strong num">{{ row.alarmNo }}</td>
              <td><LevelTag :level="row.alarmLevel" /></td>
              <td>{{ typeName(row.alarmType) }}</td>
              <td class="dev">
                <div class="dev-name" :title="deviceName(row)">{{ deviceName(row) }}</div>
                <div class="dev-code">{{ deviceCode(row) }}</div>
              </td>
              <td :title="row.content || ''">{{ row.content || '—' }}</td>
              <td>
                <div class="num t-time" :title="row.occurTime || ''">{{ fmtTime(row.occurTime) }}</div>
                <div class="t-rel">{{ fromNow(row.occurTime) }}</div>
              </td>
              <td class="dim">{{ row.source || '—' }}</td>
              <td><StatusTag :status="row.status" kind="alarm" /></td>
              <td class="act">
                <button
                  v-if="row.status === 'NEW' && auth.hasPerm('alarm:confirm')"
                  class="btn btn--primary act-btn"
                  type="button"
                  :disabled="confirmingId === row.id"
                  @click="confirmAlarm(row)"
                >
                  建单
                </button>
                <button class="btn btn--ghost act-btn" type="button" @click="openRca(row)">分析</button>
              </td>
            </tr>
          </tbody>
          <tbody v-else>
            <tr>
              <td colspan="9" class="empty-cell">
                <EmptyState :text="hasFilter ? '没有符合条件的告警' : '暂无告警数据'" icon="alarm" />
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="panel-foot">
        <span class="ink3">每页 {{ size }} 条 · 建单后可到工单管理派单</span>
        <PagerBar v-if="total > 0" :page="page" :pages="pages" :total="total" :size="size" @go="doGo" />
      </div>
    </div>
  </section>

  <RcaDrawer v-model:open="rcaOpen" :alarm="rcaAlarm" @ask-ai="askAi(rcaAlarm)" />
</template>

<style scoped>
.filters { padding: 12px 16px; }
.filters-in { display: flex; flex-direction: column; gap: 10px; }
.frow { display: flex; align-items: center; gap: 8px; min-width: 0; flex-wrap: wrap; }
.flabel { flex: 0 0 auto; font-size: 12px; color: var(--ink3); }
.flabel--gap { margin-left: 6px; }
.vsep { flex: 0 0 1px; width: 1px; height: 18px; margin: 0 6px; background: rgba(255, 255, 255, 0.12); }
.chip.lv { padding: 0 12px; }
.dev-sel { flex: 0 0 208px; width: 208px; }
.no-input { flex: 0 0 218px; width: 218px; }
.table-card .panel-body { padding: 0 0 4px; }
.tbl th, .tbl td { padding-left: 12px; padding-right: 12px; }
.dev-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; line-height: 1.25; color: var(--ink); }
.dev-code { margin-top: 2px; font-size: 11px; line-height: 1.3; color: var(--ink3); letter-spacing: 0.02em; }
.t-time { font-size: 13px; line-height: 1.25; color: var(--ink); }
.t-rel { margin-top: 2px; font-size: 11px; line-height: 1.3; color: var(--ink3); }
.act { display: flex; align-items: center; justify-content: flex-end; gap: 6px; white-space: nowrap; }
.act-btn { height: 26px; padding: 0 8px; border-radius: 8px; font-size: 12px; font-weight: 600; }
.tbl td.empty-cell { height: auto; padding: 0; white-space: normal; overflow: visible; }
</style>
