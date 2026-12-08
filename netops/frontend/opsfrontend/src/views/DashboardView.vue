<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { alarmApi, deviceApi, statsApi, ticketApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/composables/useToast'
import { openAi } from '@/composables/useAiDrawer'
import { dictLabels } from '@/composables/useDict'
import { deadlineText, fmtTime, isOverdue } from '@/utils/format'
import PageHead from '@/components/PageHead.vue'
import KpiCard from '@/components/KpiCard.vue'
import AppIcon from '@/components/AppIcon.vue'
import LevelTag from '@/components/LevelTag.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import ExpandableLineChart from '@/components/ExpandableLineChart.vue'

const auth = useAuthStore()
const router = useRouter()

const ROLE_HOME = {
  DUTY: {
    title: '值班工作台', queueStatus: 'PENDING_DISPATCH', queueTitle: '待派单工单',
    queueNote: '值班登记的告警工单会进入派单队列',
    quick: ['alarms', 'tickets', 'assets', 'ai'],
  },
  LEADER: {
    title: '班组工作台', queueStatus: 'PENDING_DISPATCH', queueTitle: '待派单工单',
    queueNote: '优先处理待派单任务，跟进班组工单流转',
    quick: ['tickets', 'alarms', 'reports', 'ai'],
  },
  ENGINEER: {
    title: '检修工作台', queueStatus: 'PROCESSING', queueTitle: '处理中工单',
    queueNote: '跟进处理中任务，及时提交处置结果',
    quick: ['tickets', 'alarms', 'assets', 'ai'],
  },
  MANAGER: {
    title: '验收工作台', queueStatus: 'PENDING_ACCEPT', queueTitle: '待验收工单',
    queueNote: '检查处理结果并完成验收或退回',
    quick: ['tickets', 'reports', 'alarms', 'ai'],
  },
  ADMIN: {
    title: '运维总览', queueStatus: 'PENDING_DISPATCH', queueTitle: '待派单工单',
    queueNote: '查看当前待派单任务与平台运行情况',
    quick: ['alarms', 'tickets', 'assets', 'reports', 'logs', 'ai'],
  },
  DEFAULT: {
    title: '运维工作台', queueStatus: 'PENDING_DISPATCH', queueTitle: '待派单工单',
    queueNote: '查看当前待办工单',
    quick: ['alarms', 'tickets', 'assets', 'reports', 'logs', 'ai'],
  },
}
const roleCode = computed(() => auth.user?.roleCode || '')
const profile = computed(() => ROLE_HOME[roleCode.value] || ROLE_HOME.DEFAULT)

const canStat = auth.hasPerm('stat:view')
// stat：有统计权限，走 /api/stats/overview；live：没有权限（或统计接口挂了）时用分页 total 实时凑数
const mode = ref(canStat ? 'stat' : 'live')
const live = computed(() => mode.value === 'live')

const updatedAt = ref('')
function nowText() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${p(d.getHours())}:${p(d.getMinutes())}`
}

const kpi = ref({ alarmTotal: '—', ticketOpen: '—', overdueOpen: '—', ticketClosed: '—', avgHandleHours: '—' })
const pendingAlarm = ref(null)

const alarmRows = ref([])
const alarmTotal = ref(0)
const alarmLoading = ref(true)
const alarmError = ref('')
const typeLabel = ref((code) => code)
const deviceNames = ref({})
let deviceCache = null

const ticketRows = ref([])
const ticketTotal = ref(0)
const ticketLoading = ref(true)
const ticketError = ref('')
const queueStats = ref([])
const TICKET_STAGES = [
  { code: 'PENDING_DISPATCH', label: '待派单', color: 'var(--warn)' },
  { code: 'PROCESSING', label: '处理中', color: 'var(--blue)' },
  { code: 'PENDING_ACCEPT', label: '待验收', color: 'var(--info)' },
  { code: 'CLOSED', label: '已关闭', color: 'var(--ok)' },
]

const LIVE_NOTE = '无统计权限，实时计数'
const NO_METRIC = '无统计权限，无该指标'
const kpiCards = computed(() => [
  {
    label: live.value ? '待处理告警' : '告警总量',
    value: kpi.value.alarmTotal,
    desc: live.value ? LIVE_NOTE : '后端按全量统计，不随天数过滤',
  },
  {
    label: '未闭环工单',
    value: kpi.value.ticketOpen,
    desc: live.value ? LIVE_NOTE : '待派单 / 处理中 / 待验收',
  },
  {
    label: '已超时',
    value: kpi.value.overdueOpen,
    dot: live.value ? '' : 'var(--crit)',
    desc: live.value ? NO_METRIC : '已过截止时间且未闭环',
  },
  {
    label: '已闭环',
    value: kpi.value.ticketClosed,
    desc: live.value ? NO_METRIC : '已验收关闭的工单总数',
  },
  {
    label: '平均处理时长',
    value: kpi.value.avgHandleHours,
    unit: typeof kpi.value.avgHandleHours === 'number' ? '小时' : '',
    desc: live.value ? NO_METRIC : '从建单到关闭的平均耗时',
  },
])

const QUICK = {
  alarms: { label: '告警监控', icon: 'alarm', to: '/alarms', perm: 'alarm:view', desc: '查看告警并登记工单' },
  tickets: { label: '工单管理', icon: 'ticket', to: '/tickets', perm: 'ticket:view', desc: '处理当前岗位待办' },
  assets: { label: '站点与设备', icon: 'site', to: '/assets', perm: 'site:view', desc: '查询站点设备台账' },
  reports: { label: '统计报表', icon: 'chart', to: '/reports', perm: 'stat:view', desc: '查看工单与班组统计' },
  logs: { label: '操作日志', icon: 'log', to: '/logs', perm: 'user:manage', desc: '追溯平台操作记录' },
  ai: { label: '智能问答', icon: 'ai', perm: 'ai:ask', desc: '查询规程与处置建议' },
}
const quickList = computed(() => profile.value.quick.map((key) => QUICK[key]).filter((q) => q && auth.hasPerm(q.perm)))

function runQuick(q) {
  if (q.to) return router.push(q.to)
  openAi('今天有哪些需要优先处理的告警？')
}

async function loadKpi() {
  try {
    const newAlarm = await alarmApi.page({ page: 1, size: 1, status: 'NEW' })
    pendingAlarm.value = newAlarm?.total || 0
    if (mode.value === 'stat') {
      const o = await statsApi.overview(30) // 后端 overview 不按 days 过滤，取 30 只是拿全量
      kpi.value = {
        alarmTotal: o?.alarmTotal ?? 0,
        ticketOpen: o?.ticketOpen ?? 0,
        overdueOpen: o?.overdueOpen ?? 0,
        ticketClosed: o?.ticketClosed ?? 0,
        avgHandleHours: Number(o?.avgHandleHours ?? 0).toFixed(1),
      }
      return
    }
    kpi.value = { ...kpi.value, alarmTotal: pendingAlarm.value, overdueOpen: '—', ticketClosed: '—', avgHandleHours: '—' }
  } catch (e) {
    // 统计接口 403/超时：降级成实时计数，不让整屏跟着挂
    if (mode.value === 'stat') { mode.value = 'live'; return loadKpi() }
    toast.err(e)
  }
}

async function loadDevices() {
  if (!auth.hasPerm('device:view')) return
  try {
    if (!deviceCache) {
      const data = await deviceApi.page({ page: 1, size: 100 })
      deviceCache = Object.fromEntries((data?.list || []).map((x) => [x.id, x.deviceName || x.deviceCode]))
    }
    deviceNames.value = deviceCache
  } catch {
    // 设备名拿不到就退回设备编号，不影响告警本身
  }
}

async function loadAlarms() {
  alarmLoading.value = true
  alarmError.value = ''
  try {
    const page = await alarmApi.page({ page: 1, size: 8 })
    alarmRows.value = page?.list || []
    alarmTotal.value = page?.total || 0
    loadDevices()
    try { typeLabel.value = await dictLabels('alarm_type') } catch { /* 字典不可用时显示编码 */ }
  } catch (e) {
    alarmError.value = e?.message || '告警加载失败'
    toast.err(e)
  } finally {
    alarmLoading.value = false
  }
}

async function loadTickets() {
  ticketLoading.value = true
  ticketError.value = ''
  try {
    const [page, ...counts] = await Promise.all([
      ticketApi.page({ page: 1, size: 5, status: profile.value.queueStatus }),
      ...TICKET_STAGES.map((stage) => ticketApi.page({ page: 1, size: 1, status: stage.code })),
    ])
    ticketRows.value = page?.list || []
    ticketTotal.value = page?.total || 0
    queueStats.value = TICKET_STAGES.map((stage, i) => ({ ...stage, value: counts[i]?.total ?? null }))
    if (live.value) {
      const open = queueStats.value.filter((item) => item.code !== 'CLOSED').reduce((sum, item) => sum + (Number(item.value) || 0), 0)
      kpi.value.ticketOpen = open
    }
  } catch (e) {
    ticketError.value = e?.message || '工单加载失败'
    toast.err(e)
  } finally {
    ticketLoading.value = false
  }
}

const deviceOf = (row) => deviceNames.value[row.deviceId] || (row.deviceId ? `设备 #${row.deviceId}` : '—')
const overdue = (row) => isOverdue(row.deadlineTime)

onMounted(() => {
  Promise.all([loadKpi(), loadAlarms(), loadTickets()]).finally(() => { updatedAt.value = nowText() })
})
</script>

<template>
  <div class="dash">
    <PageHead :title="profile.title">
      <template #meta>
        <div>{{ auth.displayName }} · {{ auth.user?.roleName || '运维人员' }}</div>
        <div style="margin-top: 2px">数据更新 {{ updatedAt || '—' }}</div>
      </template>
    </PageHead>

    <div class="g5">
      <KpiCard
        v-for="c in kpiCards"
        :key="c.label"
        :label="c.label"
        :value="c.value"
        :unit="c.unit || ''"
        :desc="c.desc"
        :dot="c.dot || ''"
      />
    </div>

    <ExpandableLineChart title="工单状态统计" :items="queueStats" note="全量工单 · 点击展开" />

    <div class="q-grid">
      <button v-for="q in quickList" :key="q.label" class="lg lg--float q" type="button" @click="runQuick(q)">
        <span class="lg-in q-in">
          <span class="q-ico"><AppIcon :name="q.icon" :size="17" /></span>
          <span class="q-txt">
            <span class="q-label">{{ q.label }}</span>
            <span class="q-desc">{{ q.desc }}</span>
          </span>
        </span>
      </button>
    </div>

    <div class="cols">
      <section class="lg panel">
        <div class="lg-in panel-in">
          <div class="panel-head">
            <div class="h2">最近告警</div>
            <span class="ink3">共 {{ alarmTotal }} 条</span>
            <button class="link" type="button" @click="router.push('/alarms')">全部 ›</button>
          </div>
          <div class="panel-body">
            <table class="tbl">
              <colgroup>
                <col style="width: 22%" />
                <col style="width: 12%" />
                <col style="width: 19%" />
                <col style="width: 15%" />
                <col style="width: 17%" />
                <col style="width: 15%" />
              </colgroup>
              <thead>
                <tr>
                  <th>告警编号</th>
                  <th>级别</th>
                  <th>设备</th>
                  <th>类型</th>
                  <th>发生时间</th>
                  <th>状态</th>
                </tr>
              </thead>
              <tbody v-if="alarmLoading">
                <tr v-for="i in 8" :key="'sk' + i" class="loading-row">
                  <td v-for="j in 6" :key="j"><div class="skeleton" :style="{ width: j === 1 ? '78%' : '60%' }"></div></td>
                </tr>
              </tbody>
              <tbody v-else-if="alarmRows.length">
                <tr v-for="a in alarmRows" :key="a.id" class="rowlink" @click="router.push('/alarms')">
                  <td class="strong tnum">{{ a.alarmNo }}</td>
                  <td><LevelTag :level="a.alarmLevel" /></td>
                  <td>{{ deviceOf(a) }}</td>
                  <td>{{ typeLabel(a.alarmType) }}</td>
                  <td class="tnum">{{ fmtTime(a.occurTime) }}</td>
                  <td><StatusTag :status="a.status" kind="alarm" /></td>
                </tr>
              </tbody>
            </table>
            <EmptyState
              v-if="!alarmLoading && !alarmRows.length"
              :icon="'alarm'"
              :text="alarmError || '近期没有告警接入'"
            />
          </div>
        </div>
      </section>

      <section class="lg panel panel--ticket">
        <div class="lg-in panel-in">
          <div class="panel-head">
            <div class="h2">{{ profile.queueTitle }}</div>
            <span class="ink3">共 {{ ticketTotal }} 单</span>
          </div>

          <div v-if="ticketLoading" class="tlist">
            <div v-for="i in 5" :key="'tsk' + i" class="titem">
              <div class="tskel">
                <div class="skeleton" style="width: 42%; height: 11px"></div>
                <div class="skeleton" style="width: 74%; height: 13px"></div>
              </div>
            </div>
          </div>

          <div v-else-if="ticketRows.length" class="tlist">
            <div v-for="t in ticketRows" :key="t.id" class="titem rowlink" @click="router.push('/tickets')">
              <div class="tmain">
                <div class="tno tnum">{{ t.ticketNo }}</div>
                <div class="ttl">{{ t.title }}</div>
              </div>
              <span class="tag due" :class="overdue(t) ? 'crit' : 'warn'">
                <AppIcon v-if="overdue(t)" name="clock" :size="12" />
                {{ deadlineText(t.deadlineTime) }}
              </span>
            </div>
          </div>

          <EmptyState
            v-else
            icon="ticket"
            :text="ticketError || '当前没有' + profile.queueTitle"
          />

          <div class="panel-foot">
            <span>{{ profile.queueNote }}</span>
            <button class="link" type="button" @click="router.push('/tickets')">查看全部 ›</button>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.dash { display: flex; flex-direction: column; gap: 11px; min-width: 0 }

.q-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(148px, 1fr)); gap: 10px }
.q { padding: 12px 14px; width: 100%; text-align: left; font: inherit; color: var(--ink); cursor: pointer; display: block }
.q-in { display: flex; align-items: center; gap: 11px; min-width: 0 }
.q-ico { flex: 0 0 34px; width: 34px; height: 34px; border-radius: 11px; display: grid; place-items: center; background: rgba(255,255,255,.09); border: 1px solid var(--edge-soft); color: var(--blue-ink) }
.q-txt { display: flex; flex-direction: column; gap: 2px; min-width: 0 }
.q-label { font-size: 13.5px; font-weight: 600; white-space: nowrap }
.q-desc { font-size: 11.5px; color: var(--ink3); white-space: nowrap; overflow: hidden; text-overflow: ellipsis }
.q:focus-visible { outline: none; box-shadow: 0 0 0 3px rgba(10,132,255,.55) }

.g5 :deep(.lg-in) { padding: 16px 0 }

.cols { display: grid; grid-template-columns: minmax(0, 1.5fr) minmax(0, 1fr); gap: 12px; align-items: stretch; min-width: 0 }
.panel { min-width: 0 }
.panel-in { display: flex; flex-direction: column; height: 100%; min-height: 0 }
.panel .panel-head { padding: 15px 18px 12px }
.panel .tbl th, .panel .tbl td { padding-left: 10px; padding-right: 10px }
.panel .panel-head .ink3 { font-size: 11.5px }

.link { margin-left: auto; padding: 2px 0; background: none; border: 0; font: 600 12px var(--font); color: var(--blue-ink); cursor: pointer }
.link:hover { color: #fff }
.panel-head .link + .link { margin-left: 12px }

tbody tr.rowlink { cursor: pointer }

.tskel { display: flex; flex-direction: column; gap: 7px; width: 100% }

.tlist { flex: 1; min-height: 0; display: flex; flex-direction: column }
.titem { display: flex; align-items: center; gap: 12px; padding: 13px 18px; border-bottom: 1px solid rgba(255,255,255,.055); flex: 1 1 0; min-height: 54px; max-height: 140px }
.titem:last-child { border-bottom: 0 }
.titem:hover { background: rgba(255,255,255,.045) }
.tmain { min-width: 0; flex: 1 }
.tno { font-size: 11.5px; color: var(--ink3); letter-spacing: .01em }
.ttl { margin-top: 3px; font-size: 13.5px; color: var(--ink2); white-space: nowrap; overflow: hidden; text-overflow: ellipsis }
.due { flex: 0 0 auto; gap: 5px; font-variant-numeric: tabular-nums }
.due.crit { color: #ff9d95 }

.panel-foot .link { margin-left: auto }

@media (max-width: 1330px) {
  .cols { grid-template-columns: minmax(0, 1.65fr) minmax(0, 1fr) }
  .panel--alarm .tbl th, .panel--alarm .tbl td { padding-left: 8px; padding-right: 8px }
}
</style>
