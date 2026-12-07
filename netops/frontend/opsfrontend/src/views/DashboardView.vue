<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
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

const auth = useAuthStore()
const router = useRouter()

const canStat = auth.hasPerm('stat:view')
// stat：有统计权限，走 /api/stats/overview；live：没有权限（或统计接口挂了）时用分页 total 实时凑数
const mode = ref(canStat ? 'stat' : 'live')
const live = computed(() => mode.value === 'live')

const clock = ref('')
const updatedAt = ref('')
function nowText() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}
let clockTimer = null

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

const sub = computed(() => {
  const who = auth.displayName || '值班员'
  if (pendingAlarm.value === null) return `${who}，正在汇总本班告警…`
  if (pendingAlarm.value === 0) return `${who}，本班暂无待处理告警`
  return `${who}，本班还有 ${pendingAlarm.value} 条待处理告警`
})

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

const QUICK = [
  { label: '新建工单', icon: 'plus', to: '/tickets', perm: 'ticket:view', desc: '登记故障并派单' },
  { label: '告警监控', icon: 'alarm', to: '/alarms', perm: 'alarm:view', desc: '实时告警与建单' },
  { label: '站点台账', icon: 'site', to: '/assets', perm: 'site:view', desc: '站点、设备与链路' },
  { label: '统计报表', icon: 'chart', to: '/reports', perm: 'stat:view', desc: '趋势与班组绩效' },
  { label: '操作日志', icon: 'log', to: '/logs', perm: 'user:manage', desc: '关键操作留痕' },
  { label: '智能问答', icon: 'ai', perm: 'ai:ask', desc: '让 AI 先过一遍' },
]
const quickList = computed(() => QUICK.filter((q) => auth.hasPerm(q.perm)))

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
    const [pd, pr, pa] = await Promise.all([
      ticketApi.page({ page: 1, size: 1, status: 'PENDING_DISPATCH' }),
      ticketApi.page({ page: 1, size: 1, status: 'PROCESSING' }),
      ticketApi.page({ page: 1, size: 1, status: 'PENDING_ACCEPT' }),
    ])
    kpi.value = {
      alarmTotal: pendingAlarm.value,
      ticketOpen: (pd?.total || 0) + (pr?.total || 0) + (pa?.total || 0),
      overdueOpen: '—',
      ticketClosed: '—',
      avgHandleHours: '—',
    }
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
    const page = await ticketApi.page({ page: 1, size: 5, status: 'PENDING_DISPATCH' })
    ticketRows.value = page?.list || []
    ticketTotal.value = page?.total || 0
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
  clock.value = nowText()
  clockTimer = setInterval(() => { clock.value = nowText() }, 20000)
  Promise.all([loadKpi(), loadAlarms(), loadTickets()]).finally(() => { updatedAt.value = nowText() })
})
onBeforeUnmount(() => clearInterval(clockTimer))
</script>

<template>
  <div class="dash">
    <PageHead title="工作台" :sub="sub">
      <template #meta>
        <div>当前 {{ clock }}</div>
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
            <div class="h2">待派单工单</div>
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
            :text="ticketError || '没有待派单的工单'"
          />

          <div class="panel-foot">
            <span>派单后由对应班组接单处理</span>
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