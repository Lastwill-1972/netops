<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { metricApi, aiApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/composables/useToast'
import PageHead from '@/components/PageHead.vue'
import KpiCard from '@/components/KpiCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'

const HOURS = [6, 24, 72]
const hours = ref(24)
const loading = ref(true)
const chartLoading = ref(false)
const overview = ref(null)
const devices = ref([])
const rules = ref([])
const links = ref([])
const series = ref(null)
const selectedDeviceId = ref(null)
const selectedMetricCode = ref('')
const updatedAt = ref('')
let seriesSeq = 0
const auth = useAuthStore()
const canAsk = computed(() => auth.hasPerm('ai:ask'))
const summaryOpen = ref(false)
const summaryLoading = ref(false)
const summary = ref(null)
const summaryError = ref('')

async function openSummary() {
  summaryOpen.value = true
  summaryLoading.value = true
  summaryError.value = ''
  summary.value = null
  try {
    summary.value = await aiApi.inspectionSummary(hours.value)
  } catch (e) {
    summaryError.value = (e && e.message) || '巡检摘要生成失败'
  } finally {
    summaryLoading.value = false
  }
}

const ALARM_TYPE_TEXT = {
  HIGH_TEMP: '温度过高',
  LOS: '光信号丢失',
  PERF_THRESHOLD: '性能越限',
  LINK_DOWN: '链路中断',
  POWER_FAULT: '电源故障',
  DEVICE_OFFLINE: '设备离线',
  LOOP: '环路',
}

const deviceOptions = computed(() => devices.value.filter((d) => d.metrics && d.metrics.length))
const metricOptions = computed(() => {
  const d = devices.value.find((x) => x.deviceId === selectedDeviceId.value)
  return d && d.metrics ? d.metrics.map((m) => ({ code: m.metricCode, name: m.metricName, unit: m.unit })) : []
})

async function loadAll() {
  loading.value = true
  try {
    const [o, d, r, l] = await Promise.all([
      metricApi.overview(hours.value),
      metricApi.latest(hours.value),
      metricApi.rules(),
      metricApi.linkQuality(),
    ])
    overview.value = o || null
    devices.value = Array.isArray(d) ? d : []
    rules.value = Array.isArray(r) ? r : []
    links.value = Array.isArray(l) ? l : []
    const opts = deviceOptions.value
    if (opts.length) {
      if (!opts.some((x) => x.deviceId === selectedDeviceId.value)) {
        selectedDeviceId.value = opts[0].deviceId
      }
      const dev = opts.find((x) => x.deviceId === selectedDeviceId.value)
      if (dev && !dev.metrics.some((m) => m.metricCode === selectedMetricCode.value)) {
        selectedMetricCode.value = dev.metrics[0]?.metricCode || ''
      }
    } else {
      selectedDeviceId.value = null
      selectedMetricCode.value = ''
    }
    updatedAt.value = new Date().toTimeString().slice(0, 5)
    await loadSeries()
  } catch (e) {
    toast.err(e)
  } finally {
    loading.value = false
  }
}

async function loadSeries() {
  if (!selectedDeviceId.value || !selectedMetricCode.value) {
    series.value = null
    return
  }
  const seq = ++seriesSeq
  chartLoading.value = true
  try {
    const res = await metricApi.series(selectedDeviceId.value, selectedMetricCode.value, hours.value)
    if (seq === seriesSeq) series.value = res
  } catch (e) {
    if (seq === seriesSeq) {
      series.value = null
      toast.err(e)
    }
  } finally {
    if (seq === seriesSeq) chartLoading.value = false
  }
}

watch(selectedDeviceId, () => {
  const d = devices.value.find((x) => x.deviceId === selectedDeviceId.value)
  if (d && d.metrics && d.metrics.length && !d.metrics.some((m) => m.metricCode === selectedMetricCode.value)) {
    selectedMetricCode.value = d.metrics[0].metricCode
  } else {
    loadSeries()
  }
})
watch(selectedMetricCode, () => loadSeries())
watch(hours, () => loadAll())
onMounted(loadAll)

function pickDevice(d) {
  if (!d.metrics || !d.metrics.length) return
  selectedDeviceId.value = d.deviceId
}

const kpis = computed(() => {
  const o = overview.value
  return [
    {
      label: '上报设备',
      value: o ? `${o.reportingDevices}/${o.deviceTotal}` : '—',
      desc: o ? `近 ${o.hours} 小时内有指标采样的设备` : '监测接口未返回',
      dot: 'var(--blue)',
    },
    {
      label: '指标采样点',
      value: o ? o.samples : '—',
      desc: '时序表 mon_metric 入库点数',
      dot: 'var(--ok)',
    },
    {
      label: '指标预警',
      value: o ? o.perfAlarms : '—',
      unit: ' 条',
      desc: o ? `同窗口全部告警 ${o.alarmTotal} 条` : '监测接口未返回',
      dot: 'var(--warn)',
    },
    {
      label: '平均链路质量',
      value: o && o.avgLinkQuality != null ? o.avgLinkQuality : '—',
      unit: ' 分',
      desc: o ? `${o.linkTotal} 条链路参与评分` : '暂无链路数据',
      dot: 'var(--blue)',
    },
  ]
})

const chart = computed(() => {
  const s = series.value
  const pts = s?.points || []
  if (!pts.length) return null
  const W = 760
  const H = 258
  const PAD = { l: 46, r: 18, t: 18, b: 28 }
  const iw = W - PAD.l - PAD.r
  const ih = H - PAD.t - PAD.b
  const values = pts.map((p) => Number(p.value))
  const bounds = [...values]
  const rule = s.rule || {}
  ;[rule.warnMin, rule.warnMax, rule.critMin, rule.critMax].forEach((v) => {
    if (v != null) bounds.push(Number(v))
  })
  let min = Math.min(...bounds)
  let max = Math.max(...bounds)
  if (min === max) {
    min -= 1
    max += 1
  }
  const pad = (max - min) * 0.12
  min -= pad
  max += pad
  const x = (i) => PAD.l + (pts.length === 1 ? iw / 2 : (iw * i) / (pts.length - 1))
  const y = (v) => PAD.t + ih - (ih * (Number(v) - min)) / (max - min)
  const path = pts
    .map((p, i) => (i ? 'L' : 'M') + x(i).toFixed(1) + ' ' + y(p.value).toFixed(1))
    .join(' ')
  const area = path + ` L ${x(pts.length - 1).toFixed(1)} ${(PAD.t + ih).toFixed(1)} L ${x(0).toFixed(1)} ${(PAD.t + ih).toFixed(1)} Z`
  const ticks = [max, (min + max) / 2, min].map((v) => ({ v: Number(v.toFixed(2)), y: y(v) }))
  const lines = []
  const pushLine = (v, label, cls) => {
    if (v == null) return
    const n = Number(v)
    if (n < min || n > max) return
    lines.push({ y: y(n), label: `${label} ${n}${s.unit || ''}`, cls })
  }
  pushLine(rule.critMax, '紧急上限', 'crit')
  pushLine(rule.warnMax, '告警上限', 'warn')
  pushLine(rule.critMin, '紧急下限', 'crit')
  pushLine(rule.warnMin, '告警下限', 'warn')
  const idxs = [...new Set([0, Math.floor((pts.length - 1) / 2), pts.length - 1])]
  const xTicks = idxs.map((i) => ({ x: x(i), label: shortTime(pts[i].time) }))
  const last = pts[pts.length - 1]
  return {
    W,
    H,
    PAD,
    ih,
    points: pts.map((p, i) => ({
      x: x(i),
      y: y(p.value),
      value: p.value,
      time: p.time,
    })),
    path,
    area,
    ticks,
    lines,
    xTicks,
    last,
  }
})

function cleanSummary(s) {
  return String(s || '')
    .replace(/\*\*(.+?)\*\*/g, '$1')
    .replace(/^#{1,6}\s*/gm, '')
    .trim()
}

function shortTime(t) {
  const s = String(t || '').replace('T', ' ')
  return s.length >= 16 ? s.slice(5, 16).replace(' ', ' ') : s
}
function fmtValue(m) {
  if (m.value == null) return '—'
  const n = Number(m.value)
  const text = Number.isInteger(n) ? String(n) : String(Math.round(n * 100) / 100)
  return text + (m.unit || '')
}
function fmtNum(v, suffix = '') {
  if (v == null) return '—'
  const n = Number(v)
  return (Number.isInteger(n) ? String(n) : n.toFixed(2)) + suffix
}
function limitText(min, max, unit = '') {
  if (min != null && max != null) return `${min} ~ ${max}${unit}`
  if (max != null) return `> ${max}${unit}`
  if (min != null) return `< ${min}${unit}`
  return '—'
}
function statusText(s) {
  if (s === 'CRITICAL') return '越限'
  if (s === 'WARN') return '预警'
  return '正常'
}
function linkTag(code) {
  return { EXCELLENT: 'done', GOOD: 'done', FAIR: 'warn', POOR: 'crit' }[code] || ''
}
</script>

<template>
  <div class="mon">
    <PageHead title="监测中心">
      <template #meta>
        <span v-if="updatedAt">更新 {{ updatedAt }}</span>
      </template>
      <template #actions>
        <button
          v-for="h in HOURS"
          :key="h"
          class="chip"
          :class="{ on: hours === h }"
          type="button"
          @click="hours = h"
        >
          {{ h }} 小时
        </button>
        <button v-if="canAsk" class="btn btn--primary" type="button" @click="openSummary">
          <AppIcon name="ai" :size="15" />巡检摘要
        </button>
        <button class="btn btn--ghost" type="button" @click="loadAll">
          <AppIcon name="refresh" :size="15" />刷新
        </button>
      </template>
    </PageHead>

    <div v-if="loading && !overview" class="kpi-grid">
      <div v-for="i in 4" :key="'sk' + i" class="lg sk-kpi">
        <div class="lg-in col" style="gap: 10px">
          <span class="skeleton" style="width: 58px" />
          <span class="skeleton" style="height: 30px; width: 88px" />
        </div>
      </div>
    </div>
    <div v-else class="kpi-grid">
      <KpiCard v-for="k in kpis" :key="k.label" v-bind="k" />
    </div>

    <div class="mon-mid">
      <section class="lg mon-card">
        <div class="lg-in mon-in">
          <div class="panel-head">
            <div class="h2">指标时序</div>
            <span class="ink3" style="font-size: 12px">{{ series?.deviceCode || '—' }} · 近 {{ hours }} 小时</span>
          </div>
          <div class="mon-controls">
            <select v-model="selectedDeviceId" class="field" aria-label="选择设备" :disabled="!deviceOptions.length">
              <option v-for="d in deviceOptions" :key="d.deviceId" :value="d.deviceId">{{ d.deviceName }}（{{ d.deviceCode }}）</option>
            </select>
            <select v-model="selectedMetricCode" class="field" aria-label="选择指标" :disabled="!metricOptions.length">
              <option v-for="m in metricOptions" :key="m.code" :value="m.code">{{ m.name }}</option>
            </select>
            <span class="spacer" />
            <span v-if="chart" class="ink3" style="font-size: 12px">
              最新 <b class="strong tnum">{{ fmtNum(chart.last.value) }}{{ series?.unit || '' }}</b>
            </span>
          </div>
          <div class="mon-chart">
            <svg
              v-if="chart"
              :viewBox="`0 0 ${chart.W} ${chart.H}`"
              preserveAspectRatio="xMidYMid meet"
              role="img"
              aria-label="设备指标时序折线图"
            >
              <defs>
                <linearGradient id="monArea" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="rgba(10,132,255,.34)" />
                  <stop offset="100%" stop-color="rgba(10,132,255,0)" />
                </linearGradient>
              </defs>
              <g class="mc-grid">
                <line
                  v-for="t in chart.ticks"
                  :key="'g' + t.v"
                  :x1="chart.PAD.l"
                  :x2="chart.W - chart.PAD.r"
                  :y1="t.y"
                  :y2="t.y"
                />
              </g>
              <g class="mc-y">
                <text v-for="t in chart.ticks" :key="'y' + t.v" :x="chart.PAD.l - 8" :y="t.y + 3.5">{{ t.v }}</text>
              </g>
              <g class="mc-th">
                <template v-for="(l, i) in chart.lines" :key="'th' + i">
                  <line :x1="chart.PAD.l" :x2="chart.W - chart.PAD.r" :y1="l.y" :y2="l.y" :class="l.cls" />
                  <text :x="chart.W - chart.PAD.r - 2" :y="l.y - 4" :class="l.cls">{{ l.label }}</text>
                </template>
              </g>
              <path :d="chart.area" fill="url(#monArea)" />
              <path class="mc-line" :d="chart.path" />
              <g>
                <circle v-for="(p, i) in chart.points" :key="'p' + i" class="mc-dot" :cx="p.x" :cy="p.y" r="2.4">
                  <title>{{ String(p.time).replace('T', ' ') }} · {{ p.value }}{{ series?.unit || '' }}</title>
                </circle>
              </g>
              <g class="mc-x">
                <text v-for="(t, i) in chart.xTicks" :key="'x' + i" :x="t.x" :y="chart.H - 8">{{ t.label }}</text>
              </g>
            </svg>
            <div v-else-if="chartLoading" class="mon-chart-sk"><span class="skeleton" style="width: 100%; height: 100%" /></div>
            <EmptyState v-else text="所选设备在该时间范围内没有指标采样" icon="chart" />
          </div>
        </div>
      </section>

      <section class="lg mon-card">
        <div class="lg-in mon-in">
          <div class="panel-head">
            <div class="h2">阈值预警规则</div>
            <span class="ink3" style="font-size: 12px">越限自动生成告警</span>
          </div>
          <div class="mon-rules">
            <table class="tbl mon-tbl">
              <thead>
                <tr>
                  <th>指标</th>
                  <th>告警阈值</th>
                  <th>紧急阈值</th>
                  <th>告警类型</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="r in rules" :key="r.metricCode">
                  <td>
                    <div class="strong">{{ r.metricName }}</div>
                    <div class="ink3" style="font-size: 11px">{{ r.metricCode }}</div>
                  </td>
                  <td class="tnum">{{ limitText(r.warnMin, r.warnMax, r.unit) }}</td>
                  <td class="tnum">{{ limitText(r.critMin, r.critMax, r.unit) }}</td>
                  <td>{{ ALARM_TYPE_TEXT[r.alarmType] || r.alarmType }}</td>
                </tr>
              </tbody>
            </table>
            <EmptyState v-if="!loading && !rules.length" text="尚未配置指标阈值规则" icon="settings" />
          </div>
        </div>
      </section>
    </div>

    <section class="lg mon-card">
      <div class="lg-in mon-in">
        <div class="panel-head">
          <div class="h2">设备最新指标</div>
          <span class="ink3" style="font-size: 12px">点击设备切换上方时序 · 状态按阈值规则判定</span>
        </div>
        <div class="mon-devices">
          <button
            v-for="d in devices"
            :key="d.deviceId"
            class="mon-dev"
            :class="{ on: d.deviceId === selectedDeviceId, off: !d.metrics || !d.metrics.length }"
            type="button"
            @click="pickDevice(d)"
          >
            <div class="row" style="gap: 8px">
              <span class="strong">{{ d.deviceName }}</span>
              <span class="ink3" style="font-size: 11.5px">{{ d.deviceCode }}</span>
              <span class="spacer tag" :class="!d.metrics || !d.metrics.length ? '' : (d.runState === 'MAINTENANCE' ? 'warn' : 'done')">
                {{ d.runState === 'MAINTENANCE' ? '检修' : (d.metrics && d.metrics.length ? '有采样' : '无采样') }}
              </span>
            </div>
            <div class="ink3" style="font-size: 11.5px; margin-top: 2px">{{ d.siteName }} · {{ d.deviceType }}</div>
            <div class="mon-metrics">
              <div v-for="m in d.metrics" :key="m.metricCode" class="mon-metric">
                <span class="ink3">{{ m.metricName }}</span>
                <span class="strong tnum">{{ fmtValue(m) }}</span>
                <span class="st-dot" :class="'st-' + String(m.status || 'NORMAL').toLowerCase()" :title="statusText(m.status)" />
              </div>
              <div v-if="!d.metrics || !d.metrics.length" class="ink3" style="font-size: 12px">该时间范围内无采样</div>
            </div>
          </button>
        </div>
      </div>
    </section>

    <section class="lg mon-card">
      <div class="lg-in mon-in">
        <div class="panel-head">
          <div class="h2">链路质量分析</div>
          <span class="ink3" style="font-size: 12px">评分 = 100 − 丢包扣分 − 时延扣分 − 端口利用率扣分（取链路两端最近 24 小时最新采样）</span>
        </div>
        <div class="mon-links">
          <table class="tbl">
            <thead>
              <tr>
                <th>链路</th>
                <th>两端设备</th>
                <th>介质 / 带宽</th>
                <th class="right">时延 ms</th>
                <th class="right">丢包率 %</th>
                <th class="right">端口利用率 %</th>
                <th class="right">质量评分</th>
                <th>等级</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="l in links" :key="l.linkId">
                <td class="strong">{{ l.linkCode }}</td>
                <td>{{ l.aDeviceCode }} → {{ l.zDeviceCode }}</td>
                <td>{{ l.mediaType || '—' }} / {{ l.bandwidth || '—' }}</td>
                <td class="right tnum">{{ fmtNum(l.latencyMs) }}</td>
                <td class="right tnum">{{ fmtNum(l.packetLossPct) }}</td>
                <td class="right tnum">{{ fmtNum(l.portUtilPct) }}</td>
                <td class="right tnum strong">{{ l.score != null ? l.score : '—' }}</td>
                <td><span class="tag" :class="linkTag(l.levelCode)">{{ l.levelLabel }}</span></td>
              </tr>
            </tbody>
          </table>
          <EmptyState v-if="!loading && !links.length" text="尚未配置站点间的连接关系" icon="topology" />
        </div>
      </div>
    </section>

    <div v-if="summaryOpen" class="sum-mask" @click.self="summaryOpen = false">
      <div class="sum-dialog lg" role="dialog" aria-modal="true" aria-label="巡检报告摘要">
        <div class="lg-in sum-in">
          <div class="panel-head">
            <div class="h2">巡检报告摘要</div>
            <span class="ink3" style="font-size: 12px">最近 {{ hours }} 小时 · 设备指标 / 链路质量 / 告警</span>
            <span class="spacer" />
            <button class="btn btn--ghost" type="button" @click="summaryOpen = false">关闭</button>
          </div>
          <div class="sum-body">
            <div v-if="summaryLoading" class="sum-loading">
              <span class="skeleton" style="width: 42%" />
              <span class="skeleton" style="width: 100%" />
              <span class="skeleton" style="width: 92%" />
              <span class="skeleton" style="width: 68%" />
            </div>
            <div v-else-if="summaryError" class="sum-err">{{ summaryError }}</div>
            <template v-else-if="summary">
              <div class="sum-tags">
                <span class="tag" :class="summary.degraded ? 'warn' : 'done'">
                  {{ summary.degraded ? '降级：数据摘录' : (summary.mode === 'llm' ? 'LLM 生成' : summary.mode === 'mock' ? '模拟输出' : '规则输出') }}
                </span>
                <span class="ink3" style="font-size: 12px">模型输出仅作辅助决策，请人工核对后使用</span>
              </div>
              <div class="sum-text">{{ cleanSummary(summary.summary) }}</div>
            </template>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.mon { display: flex; flex-direction: column; gap: 14px; flex: 0 0 auto; min-width: 0 }
.sk-kpi { min-height: 176px; padding: 22px 24px }
.mon-mid { display: grid; grid-template-columns: 1.55fr 1fr; gap: 14px; align-items: start; flex: 0 0 auto; min-width: 0 }
.mon-card { display: flex; flex-direction: column; min-width: 0 }
.mon-in { display: flex; flex-direction: column; min-height: 0; height: 100% }
.mon-controls { display: flex; align-items: center; gap: 10px; padding: 0 18px 10px; flex-wrap: wrap }
.mon-controls .field { width: auto; min-width: 150px; height: 34px; font-size: 13px }
.mon-chart { height: 300px; padding: 4px 10px 10px; display: flex; position: relative }
.mon-chart svg { width: 100%; height: 100%; display: block }
.mon-chart-sk { flex: 1; display: flex }
.mon-chart-sk .skeleton { height: auto; border-radius: 10px }
.mc-grid line { stroke: rgba(255, 255, 255, .08); stroke-width: 1; shape-rendering: crispEdges }
.mc-y text { fill: rgba(233, 240, 248, .46); font-size: 10.5px; text-anchor: end; font-variant-numeric: tabular-nums }
.mc-x text { fill: rgba(233, 240, 248, .46); font-size: 10.5px; text-anchor: middle }
.mc-line { fill: none; stroke: var(--blue); stroke-width: 2; stroke-linejoin: round; stroke-linecap: round }
.mc-dot { fill: var(--blue); stroke: rgba(10, 15, 22, .85); stroke-width: 1.2; cursor: default }
.mc-th line { stroke-width: 1; stroke-dasharray: 5 4 }
.mc-th .warn { stroke: rgba(255, 159, 10, .65); fill: rgba(255, 201, 120, .82); font-size: 10px; text-anchor: end }
.mc-th .crit { stroke: rgba(255, 69, 58, .7); fill: rgba(255, 157, 149, .88); font-size: 10px; text-anchor: end }
.mon-rules { padding: 0 12px 12px; overflow: auto; max-height: 344px }
.mon-rules .empty { padding: 26px 10px }
.mon-tbl td, .mon-tbl th { font-size: 12px; padding: 7px 8px }
.mon-devices { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 250px), 1fr)); gap: 10px; padding: 0 18px 16px }
.mon-dev { display: flex; flex-direction: column; gap: 4px; padding: 12px 13px; border-radius: 12px; border: 1px solid var(--edge-soft); background: rgba(255, 255, 255, .035); color: inherit; font: inherit; text-align: left; cursor: pointer; transition: background .2s var(--ease), border-color .2s var(--ease) }
.mon-dev:hover { background: rgba(255, 255, 255, .07) }
.mon-dev.on { border-color: rgba(10, 132, 255, .55); background: rgba(10, 132, 255, .1) }
.mon-dev.off { cursor: default; opacity: .72 }
.mon-metrics { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 4px 10px; margin-top: 6px }
.mon-metric { display: flex; align-items: center; gap: 5px; font-size: 11.5px; min-width: 0 }
.mon-metric .ink3 { overflow: hidden; text-overflow: ellipsis; white-space: nowrap }
.mon-metric .strong { margin-left: auto; font-size: 12px }
.st-dot { flex: 0 0 7px; width: 7px; height: 7px; border-radius: 50%; background: var(--ok) }
.st-dot.st-warn { background: var(--warn) }
.st-dot.st-critical { background: var(--crit) }
.mon-links { padding: 0 14px 14px; overflow-x: auto }
.mon-links .empty { padding: 26px 10px }
.sum-mask { position: fixed; inset: 0; z-index: 60; background: rgba(4, 8, 14, .62); backdrop-filter: blur(4px); display: flex; align-items: center; justify-content: center; padding: 20px }
.sum-dialog { width: min(640px, 100%); max-height: 82vh; display: flex; flex-direction: column }
.sum-in { display: flex; flex-direction: column; min-height: 0 }
.sum-dialog .panel-head { flex-wrap: wrap; row-gap: 4px }
.sum-dialog .h2 { white-space: nowrap }
.sum-dialog .panel-head .spacer { display: none }
.sum-dialog .panel-head .btn { white-space: nowrap; flex: 0 0 auto; margin-left: auto }
.sum-body { padding: 4px 18px 18px; overflow: auto; min-height: 120px }
.sum-loading { display: flex; flex-direction: column; gap: 10px; padding-top: 6px }
.sum-err { color: var(--crit); font-size: 13px; padding: 12px 0 }
.sum-tags { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-bottom: 10px }
.sum-text { white-space: pre-wrap; line-height: 1.75; font-size: 13.5px; color: var(--ink2, #cdd7e3) }
@media (max-width: 1000px) {
  .mon-mid { grid-template-columns: 1fr }
}
</style>