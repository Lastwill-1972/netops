<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { channelApi, metricApi } from '@/api/endpoints'
import { toast } from '@/composables/useToast'
import { useAuthStore } from '@/stores/auth'
import PageHead from '@/components/PageHead.vue'
import BaseModal from '@/components/BaseModal.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'

const auth = useAuthStore()
const canEdit = computed(() => auth.hasPerm('device:edit'))
const loading = ref(true)
const topology = ref(null)
const latest = ref([])
const channels = ref([])
const selectedId = ref(null)
const updatedAt = ref('')

async function load() {
  loading.value = true
  try {
    const [t, l, ch] = await Promise.all([metricApi.topology(), metricApi.latest(24), channelApi.list()])
    topology.value = t || { sites: [], devices: [], links: [] }
    latest.value = Array.isArray(l) ? l : []
    channels.value = Array.isArray(ch) ? ch : []
    const nodes = topology.value.devices || []
    if (!nodes.some((n) => n.id === selectedId.value)) {
      selectedId.value = nodes[0]?.id ?? null
    }
    updatedAt.value = new Date().toTimeString().slice(0, 5)
  } catch (e) {
    topology.value = { sites: [], devices: [], links: [] }
    toast.err(e)
  } finally {
    loading.value = false
  }
}

onMounted(load)

const latestById = computed(() => {
  const map = {}
  for (const d of latest.value) map[d.deviceId] = d
  return map
})
const selectedNode = computed(() => (topology.value?.devices || []).find((d) => d.id === selectedId.value) || null)
const selectedMetrics = computed(() => latestById.value[selectedId.value]?.metrics || [])
const selectedLinks = computed(() => {
  if (!selectedId.value) return []
  return (topology.value?.links || []).filter((l) => l.aDeviceId === selectedId.value || l.zDeviceId === selectedId.value)
})

const stats = computed(() => {
  const t = topology.value || { sites: [], devices: [], links: [] }
  const scored = t.links.filter((l) => l.score != null)
  const avg = scored.length ? Math.round((scored.reduce((s, l) => s + l.score, 0) / scored.length) * 10) / 10 : null
  const alarmNodes = t.devices.filter((d) => d.status === 'ALARM').length
  const interrupted = channels.value.filter((c) => c.status === 'INTERRUPTED').length
  return { sites: t.sites.length, devices: t.devices.length, links: t.links.length, alarmNodes, avg, channels: channels.value.length, interrupted }
})

const LEVEL_COLOR = {
  EXCELLENT: '#30d158',
  GOOD: '#0a84ff',
  FAIR: '#ff9f0a',
  POOR: '#ff453a',
  UNKNOWN: 'rgba(255,255,255,.28)',
}

const layout = computed(() => {
  const t = topology.value
  if (!t || !t.sites || !t.sites.length) return null
  const W = 1000
  const NODE_W = 196
  const NODE_H = 76
  const ROW_H = 136
  const colW = W / t.sites.length
  const cols = t.sites.map((s) => ({ ...s, devices: t.devices.filter((d) => d.siteId === s.id) }))
  const maxCount = Math.max(1, ...cols.map((c) => c.devices.length))
  const H = 78 + maxCount * ROW_H + 18
  const pos = {}
  const nodes = []
  cols.forEach((col, ci) => {
    col.devices.forEach((d, di) => {
      const node = {
        ...d,
        cx: colW * ci + colW / 2,
        cy: 78 + di * ROW_H + NODE_H / 2,
        w: NODE_W,
        h: NODE_H,
      }
      pos[d.id] = node
      nodes.push(node)
    })
  })
  const backdrops = cols.map((c, ci) => ({
    key: 'bd' + ci,
    x: colW * ci + 12,
    y: 46,
    w: colW - 24,
    h: H - 62,
    label: c.siteName,
    code: c.siteCode,
    cx: colW * ci + colW / 2,
  }))
  const edges = []
  for (const l of t.links) {
    const a = pos[l.aDeviceId]
    const b = pos[l.zDeviceId]
    if (!a || !b) continue
    const dx = b.cx - a.cx
    let d
    let lx
    let ly
    if (Math.abs(dx) < 4) {
      const down = b.cy > a.cy
      const y1 = a.cy + (down ? 1 : -1) * (a.h / 2)
      const y2 = b.cy - (down ? 1 : -1) * (b.h / 2)
      const off = a.cx + a.w / 2 + 42
      d = `M ${a.cx} ${y1} C ${off} ${y1}, ${off} ${y2}, ${b.cx} ${y2}`
      lx = off + 4
      ly = (y1 + y2) / 2 + 3
    } else {
      const right = dx > 0
      const x1 = a.cx + (right ? 1 : -1) * (a.w / 2)
      const x2 = b.cx - (right ? 1 : -1) * (b.w / 2)
      const bend = Math.abs(x2 - x1) * 0.42
      d = `M ${x1} ${a.cy} C ${x1 + (right ? 1 : -1) * bend} ${a.cy}, ${x2 - (right ? 1 : -1) * bend} ${b.cy}, ${x2} ${b.cy}`
      lx = (x1 + x2) / 2
      ly = (a.cy + b.cy) / 2 - 8
    }
    edges.push({
      ...l,
      d,
      lx,
      ly,
      color: LEVEL_COLOR[l.levelCode] || LEVEL_COLOR.UNKNOWN,
    })
  }
  return { W, H, nodes, backdrops, edges }
})

function statusClass(n) {
  return n.status === 'ALARM' ? 'alarm' : n.status === 'MAINTENANCE' ? 'maint' : 'normal'
}
function statusLabel(n) {
  if (n.status === 'ALARM') return '有未闭环告警'
  if (n.status === 'MAINTENANCE') return '检修'
  return '正常'
}
function fmtValue(m) {
  if (m.value == null) return '—'
  const n = Number(m.value)
  return (Number.isInteger(n) ? String(n) : String(Math.round(n * 100) / 100)) + (m.unit || '')
}
function fmtNum(v, s = '') {
  if (v == null) return '—'
  const n = Number(v)
  return (Number.isInteger(n) ? String(n) : n.toFixed(2)) + s
}
function linkTag(code) {
  return { EXCELLENT: 'done', GOOD: 'done', FAIR: 'warn', POOR: 'crit' }[code] || ''
}

const CH_TYPES = [
  { code: 'PROTECTION', label: '继电保护' },
  { code: 'DISPATCH', label: '调度数据网' },
  { code: 'SCADA', label: '配网自动化' },
  { code: 'VIDEO', label: '视频监控' },
  { code: 'VOICE', label: '语音业务' },
  { code: 'OTHER', label: '其他' },
]
const IMPORTANCE = [
  { code: 'CRITICAL', label: '关键' },
  { code: 'MAJOR', label: '重要' },
  { code: 'MINOR', label: '一般' },
]
const CH_STATUS = [
  { code: 'NORMAL', label: '正常' },
  { code: 'DEGRADED', label: '劣化' },
  { code: 'INTERRUPTED', label: '中断' },
]
const labelOf = (list, code) => list.find((x) => x.code === code)?.label || code || '—'

const chOpen = ref(false)
const chEditingId = ref(null)
const chSaving = ref(false)
const chForm = reactive({
  channelNo: '',
  channelName: '',
  channelType: 'PROTECTION',
  aDeviceId: '',
  zDeviceId: '',
  bandwidth: '',
  importance: 'MAJOR',
  status: 'NORMAL',
  ownerDept: '',
  remark: '',
})
const chValid = computed(() =>
  !!chForm.channelNo.trim() && !!chForm.channelName.trim() && !!chForm.channelType
  && chForm.aDeviceId !== '' && chForm.zDeviceId !== '' && chForm.aDeviceId !== chForm.zDeviceId,
)
const chDelete = reactive({ open: false, row: null, busy: false })

function openCreateChannel() {
  chEditingId.value = null
  const devices = topology.value?.devices || []
  chForm.channelNo = ''
  chForm.channelName = ''
  chForm.channelType = 'PROTECTION'
  chForm.aDeviceId = devices[0]?.id ?? ''
  chForm.zDeviceId = devices[1]?.id ?? ''
  chForm.bandwidth = ''
  chForm.importance = 'MAJOR'
  chForm.status = 'NORMAL'
  chForm.ownerDept = ''
  chForm.remark = ''
  chOpen.value = true
}

function openEditChannel(c) {
  chEditingId.value = c.id
  chForm.channelNo = c.channelNo || ''
  chForm.channelName = c.channelName || ''
  chForm.channelType = c.channelType || 'OTHER'
  chForm.aDeviceId = c.aDeviceId
  chForm.zDeviceId = c.zDeviceId
  chForm.bandwidth = c.bandwidth || ''
  chForm.importance = c.importance || 'MAJOR'
  chForm.status = c.status || 'NORMAL'
  chForm.ownerDept = c.ownerDept || ''
  chForm.remark = c.remark || ''
  chOpen.value = true
}

async function saveChannel() {
  if (!chValid.value || chSaving.value) return
  chSaving.value = true
  const body = {
    channelNo: chForm.channelNo.trim(),
    channelName: chForm.channelName.trim(),
    channelType: chForm.channelType,
    aDeviceId: chForm.aDeviceId,
    zDeviceId: chForm.zDeviceId,
    bandwidth: chForm.bandwidth.trim(),
    importance: chForm.importance,
    status: chForm.status,
    ownerDept: chForm.ownerDept.trim(),
    remark: chForm.remark.trim(),
  }
  try {
    if (chEditingId.value) {
      await channelApi.update(chEditingId.value, body)
      toast.ok('业务通道已更新')
    } else {
      await channelApi.create(body)
      toast.ok('业务通道已新增')
    }
    chOpen.value = false
    await load()
  } catch (e) {
    toast.err(e)
  } finally {
    chSaving.value = false
  }
}

function askDeleteChannel(c) {
  chDelete.row = c
  chDelete.open = true
}

async function doDeleteChannel() {
  if (!chDelete.row || chDelete.busy) return
  chDelete.busy = true
  try {
    await channelApi.remove(chDelete.row.id)
    toast.ok('业务通道已删除')
    chDelete.open = false
    await load()
  } catch (e) {
    toast.err(e)
  } finally {
    chDelete.busy = false
  }
}

function impTag(v) {
  return v === 'CRITICAL' ? 'crit' : v === 'MAJOR' ? 'warn' : ''
}
function chStatusTag(v) {
  return v === 'INTERRUPTED' ? 'crit' : v === 'DEGRADED' ? 'warn' : 'done'
}
</script>

<template>
  <div class="topo">
    <PageHead title="网络拓扑">
      <template #meta>
        <span v-if="updatedAt">更新 {{ updatedAt }}</span>
      </template>
      <template #actions>
        <button class="btn btn--ghost" type="button" @click="load">
          <AppIcon name="refresh" :size="15" />刷新
        </button>
      </template>
    </PageHead>

    <div class="topo-sum">
      <span class="lg lg--pill topo-pill"><b>{{ stats.sites }}</b> 个站点</span>
      <span class="lg lg--pill topo-pill"><b>{{ stats.devices }}</b> 台设备</span>
      <span class="lg lg--pill topo-pill"><b>{{ stats.links }}</b> 条连接</span>
      <span class="lg lg--pill topo-pill" :class="{ hot: stats.interrupted > 0 }"><b>{{ stats.channels }}</b> 条业务通道{{ stats.interrupted > 0 ? `（${stats.interrupted} 条中断）` : '' }}</span>
      <span class="lg lg--pill topo-pill" :class="{ hot: stats.alarmNodes > 0 }"><b>{{ stats.alarmNodes }}</b> 台设备有未闭环告警</span>
      <span class="lg lg--pill topo-pill">平均链路质量 <b>{{ stats.avg != null ? stats.avg : '—' }}</b></span>
    </div>

    <section class="lg topo-card">
      <div class="lg-in">
        <div class="panel-head">
          <div class="h2">站点与设备拓扑</div>
          <span class="topo-legend"><i class="lg-n normal" />正常</span>
          <span class="topo-legend"><i class="lg-n alarm" />有未闭环告警</span>
          <span class="topo-legend"><i class="lg-n maint" />检修</span>
          <span class="topo-legend"><i class="ln-st" style="background:#30d158" />优</span>
          <span class="topo-legend"><i class="ln-st" style="background:#0a84ff" />良</span>
          <span class="topo-legend"><i class="ln-st" style="background:#ff9f0a" />中</span>
          <span class="topo-legend"><i class="ln-st" style="background:#ff453a" />差</span>
        </div>
        <div v-if="loading" class="topo-sk"><span class="skeleton" style="width: 100%; height: 100%" /></div>
        <div v-else-if="layout" class="topo-canvas">
          <svg :viewBox="`0 0 ${layout.W} ${layout.H}`" preserveAspectRatio="xMidYMid meet" role="img" aria-label="站点与设备拓扑图">
            <g v-for="b in layout.backdrops" :key="b.key">
              <rect class="topo-bd" :x="b.x" :y="b.y" :width="b.w" :height="b.h" rx="16" />
              <text class="topo-site" :x="b.cx" :y="31">{{ b.label }}</text>
              <text class="topo-site-code" :x="b.cx" :y="45">{{ b.code }}</text>
            </g>

            <g v-for="(e, i) in layout.edges" :key="'e' + i">
              <path class="topo-edge" :d="e.d" :stroke="e.color" />
              <text class="topo-edge-label" :x="e.lx" :y="e.ly">
                {{ e.linkCode }} · {{ e.bandwidth || e.mediaType || '—' }}{{ e.score != null ? ' · ' + e.score : '' }}
              </text>
            </g>

            <g
              v-for="n in layout.nodes"
              :key="n.id"
              class="topo-node"
              :class="[statusClass(n), { on: n.id === selectedId }]"
              role="button"
              tabindex="0"
              @click="selectedId = n.id"
              @keydown.enter="selectedId = n.id"
            >
              <rect :x="n.cx - n.w / 2" :y="n.cy - n.h / 2" :width="n.w" :height="n.h" rx="14" />
              <circle class="node-dot" :cx="n.cx - n.w / 2 + 18" :cy="n.cy - 14" r="4.5" />
              <text class="node-name" :x="n.cx - n.w / 2 + 30" :y="n.cy - 10">{{ n.deviceName }}</text>
              <text class="node-code" :x="n.cx - n.w / 2 + 16" :y="n.cy + 10">{{ n.deviceCode }} · {{ n.deviceType }}</text>
              <text class="node-site" :x="n.cx - n.w / 2 + 16" :y="n.cy + 26">{{ n.ip || '—' }}</text>
              <g v-if="n.pendingAlarms > 0">
                <circle class="alarm-badge" :cx="n.cx + n.w / 2 - 17" :cy="n.cy - n.h / 2 + 17" r="10" />
                <text class="alarm-badge-text" :x="n.cx + n.w / 2 - 17" :y="n.cy - n.h / 2 + 21">{{ n.pendingAlarms }}</text>
              </g>
            </g>
          </svg>
        </div>
        <EmptyState v-else text="还没有站点数据，先在「站点与设备」中维护资源台账" icon="topology" />
      </div>
    </section>

    <div class="topo-bottom">
      <section class="lg topo-card">
        <div class="lg-in">
          <div class="panel-head">
            <div class="h2">设备详情</div>
            <span v-if="selectedNode" class="tag" :class="selectedNode.status === 'ALARM' ? 'crit' : (selectedNode.status === 'MAINTENANCE' ? 'warn' : 'done')">
              {{ statusLabel(selectedNode) }}
            </span>
          </div>
          <div v-if="selectedNode" class="topo-detail">
            <div class="row" style="gap: 8px; flex-wrap: wrap">
              <span class="strong" style="font-size: 15px">{{ selectedNode.deviceName }}</span>
              <span class="ink3">{{ selectedNode.deviceCode }}</span>
            </div>
            <dl class="kv" style="margin: 12px 0 0">
              <dt>所属站点</dt><dd>{{ selectedNode.siteName }}</dd>
              <dt>设备类型</dt><dd>{{ selectedNode.deviceType }}</dd>
              <dt>厂商 / 型号</dt><dd>{{ selectedNode.vendor || '—' }} / {{ selectedNode.model || '—' }}</dd>
              <dt>管理 IP</dt><dd>{{ selectedNode.ip || '—' }}</dd>
              <dt>运行状态</dt><dd>{{ selectedNode.runState }}</dd>
              <dt>未闭环告警</dt><dd>{{ selectedNode.pendingAlarms }} 条</dd>
            </dl>
            <div class="ink3" style="font-size: 12px; margin-top: 14px">近 24 小时最新指标</div>
            <div v-if="selectedMetrics.length" class="topo-metrics">
              <div v-for="m in selectedMetrics" :key="m.metricCode" class="topo-metric">
                <span class="ink3">{{ m.metricName }}</span>
                <span class="strong tnum">{{ fmtValue(m) }}</span>
                <span class="st-dot" :class="'st-' + String(m.status || 'NORMAL').toLowerCase()" />
              </div>
            </div>
            <div v-else class="ink3" style="font-size: 12px; margin-top: 6px">暂无指标采样</div>
            <div v-if="selectedLinks.length" class="col" style="gap: 6px; margin-top: 14px">
              <div class="ink3" style="font-size: 12px">关联链路</div>
              <div v-for="l in selectedLinks" :key="l.linkId" class="row" style="gap: 8px; font-size: 12px">
                <span class="strong">{{ l.linkCode }}</span>
                <span class="ink3">{{ l.aDeviceCode }} → {{ l.zDeviceCode }}</span>
                <span class="spacer tag" :class="linkTag(l.levelCode)">{{ l.levelLabel }}{{ l.score != null ? ' ' + l.score : '' }}</span>
              </div>
            </div>
          </div>
          <EmptyState v-else text="点击拓扑图中的设备查看详情" icon="site" />
        </div>
      </section>

      <section class="lg topo-card">
        <div class="lg-in">
          <div class="panel-head">
            <div class="h2">链路质量</div>
            <span class="ink3" style="font-size: 12px">按最近 24 小时最新采样评分</span>
          </div>
          <div class="topo-links">
            <table class="tbl">
              <thead>
                <tr>
                  <th>链路</th>
                  <th>两端</th>
                  <th class="right">时延 ms</th>
                  <th class="right">丢包 %</th>
                  <th class="right">利用率 %</th>
                  <th class="right">评分</th>
                  <th>等级</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="l in topology?.links || []" :key="l.linkId">
                  <td>
                    <div class="strong">{{ l.linkCode }}</div>
                    <div class="ink3" style="font-size: 11px">{{ l.mediaType }} / {{ l.bandwidth }}</div>
                  </td>
                  <td>{{ l.aDeviceCode }} → {{ l.zDeviceCode }}</td>
                  <td class="right tnum">{{ fmtNum(l.latencyMs) }}</td>
                  <td class="right tnum">{{ fmtNum(l.packetLossPct) }}</td>
                  <td class="right tnum">{{ fmtNum(l.portUtilPct) }}</td>
                  <td class="right tnum strong">{{ l.score != null ? l.score : '—' }}</td>
                  <td><span class="tag" :class="linkTag(l.levelCode)">{{ l.levelLabel }}</span></td>
                </tr>
              </tbody>
            </table>
            <EmptyState v-if="!loading && !(topology?.links || []).length" text="暂无链路数据" icon="topology" />
          </div>
        </div>
      </section>
    </div>

    <section class="lg topo-card">
      <div class="lg-in">
        <div class="panel-head">
          <div class="h2">业务通道台账</div>
          <span class="ink3" style="font-size: 12px">共 {{ channels.length }} 条 · 告警影响范围估计会联动这些通道</span>
          <span class="spacer" />
          <button v-if="canEdit" class="btn btn--ghost btn--sm" type="button" @click="openCreateChannel">
            <AppIcon name="plus" :size="14" />新增通道
          </button>
        </div>
        <div class="topo-links">
          <table class="tbl topo-ch-tbl">
            <thead>
              <tr>
                <th>通道编号</th>
                <th>通道名称</th>
                <th>业务类型</th>
                <th>A 端 → Z 端</th>
                <th>带宽</th>
                <th>重要级别</th>
                <th>状态</th>
                <th>承载部门</th>
                <th v-if="canEdit">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="c in channels" :key="c.id">
                <td class="strong">{{ c.channelNo }}</td>
                <td>
                  <div class="strong">{{ c.channelName }}</div>
                  <div v-if="c.remark" class="ink3" style="font-size: 11px">{{ c.remark }}</div>
                </td>
                <td><span class="tag">{{ labelOf(CH_TYPES, c.channelType) }}</span></td>
                <td>{{ c.aDeviceCode }} → {{ c.zDeviceCode }}</td>
                <td>{{ c.bandwidth || '—' }}</td>
                <td><span class="tag" :class="impTag(c.importance)">{{ labelOf(IMPORTANCE, c.importance) }}</span></td>
                <td><span class="tag" :class="chStatusTag(c.status)">{{ labelOf(CH_STATUS, c.status) }}</span></td>
                <td>{{ c.ownerDept || '—' }}</td>
                <td v-if="canEdit">
                  <div class="acts">
                    <button class="btn btn--ghost btn--sm" type="button" @click="openEditChannel(c)">编辑</button>
                    <button class="btn btn--ghost btn--sm danger" type="button" @click="askDeleteChannel(c)">删除</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
          <EmptyState v-if="!loading && !channels.length" text="还没有业务通道，点击右上角新增" icon="topology" />
        </div>
      </div>
    </section>

    <BaseModal v-model:open="chOpen" :title="chEditingId ? '编辑业务通道' : '新增业务通道'">
      <div class="form-grid">
        <div class="form-item">
          <label for="ch-no">通道编号 <span class="req">*</span></label>
          <input id="ch-no" v-model="chForm.channelNo" class="field" maxlength="32" placeholder="如 CH-006" />
        </div>
        <div class="form-item">
          <label for="ch-type">业务类型 <span class="req">*</span></label>
          <select id="ch-type" v-model="chForm.channelType" class="field">
            <option v-for="t in CH_TYPES" :key="t.code" :value="t.code">{{ t.label }}</option>
          </select>
        </div>
        <div class="form-item full">
          <label for="ch-name">通道名称 <span class="req">*</span></label>
          <input id="ch-name" v-model="chForm.channelName" class="field" maxlength="100" placeholder="如 龙泉—双流备用保护通道" />
        </div>
        <div class="form-item">
          <label for="ch-a">A 端设备 <span class="req">*</span></label>
          <select id="ch-a" v-model="chForm.aDeviceId" class="field">
            <option v-for="d in topology?.devices || []" :key="d.id" :value="d.id">{{ d.deviceCode }} · {{ d.deviceName }}</option>
          </select>
        </div>
        <div class="form-item">
          <label for="ch-z">Z 端设备 <span class="req">*</span></label>
          <select id="ch-z" v-model="chForm.zDeviceId" class="field">
            <option v-for="d in topology?.devices || []" :key="d.id" :value="d.id">{{ d.deviceCode }} · {{ d.deviceName }}</option>
          </select>
        </div>
        <div class="form-item">
          <label for="ch-bw">带宽</label>
          <input id="ch-bw" v-model="chForm.bandwidth" class="field" maxlength="32" placeholder="如 2.5G / 155M" />
        </div>
        <div class="form-item">
          <label for="ch-imp">重要级别</label>
          <select id="ch-imp" v-model="chForm.importance" class="field">
            <option v-for="i in IMPORTANCE" :key="i.code" :value="i.code">{{ i.label }}</option>
          </select>
        </div>
        <div class="form-item">
          <label for="ch-st">运行状态</label>
          <select id="ch-st" v-model="chForm.status" class="field">
            <option v-for="s in CH_STATUS" :key="s.code" :value="s.code">{{ s.label }}</option>
          </select>
        </div>
        <div class="form-item">
          <label for="ch-dept">承载部门</label>
          <input id="ch-dept" v-model="chForm.ownerDept" class="field" maxlength="64" placeholder="如 检修一班" />
        </div>
        <div class="form-item full">
          <label for="ch-remark">备注</label>
          <textarea id="ch-remark" v-model="chForm.remark" class="field" maxlength="255" placeholder="选填，如业务影响说明" />
        </div>
        <div v-if="chForm.aDeviceId !== '' && chForm.aDeviceId === chForm.zDeviceId" class="form-item full">
          <span class="tag crit">A/Z 两端不能是同一台设备</span>
        </div>
      </div>
      <template #foot>
        <button class="btn" type="button" @click="chOpen = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!chValid || chSaving" @click="saveChannel">
          {{ chSaving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal v-model:open="chDelete.open" title="删除业务通道">
      <p class="sub">确认删除业务通道「<span class="strong">{{ chDelete.row?.channelNo }} · {{ chDelete.row?.channelName }}</span>」？</p>
      <p class="ink3" style="margin-top: 8px">删除后该通道不再参与告警影响范围估计，本页无法撤销。</p>
      <template #foot>
        <button class="btn" type="button" @click="chDelete.open = false">取消</button>
        <button class="btn btn--danger" type="button" :disabled="chDelete.busy" @click="doDeleteChannel">
          {{ chDelete.busy ? '删除中…' : '删除' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.topo { display: flex; flex-direction: column; gap: 14px; flex: 0 0 auto; min-width: 0 }
.topo-sum { display: flex; flex-wrap: wrap; gap: 8px }
.topo-pill { height: 34px; padding: 0 15px; display: inline-flex; align-items: center; gap: 5px; font-size: 12.5px; color: var(--ink2) }
.topo-pill b { color: var(--ink); font-weight: 650 }
.topo-pill.hot b { color: #ff9d95 }
.topo-card { min-width: 0 }
.topo-card .panel-head { flex-wrap: wrap; row-gap: 6px; }
.topo-card .panel-head .h2 { white-space: nowrap; }
.topo-legend { display: inline-flex; align-items: center; gap: 5px; font-size: 11.5px; color: var(--ink3); white-space: nowrap }
.lg-n { width: 9px; height: 9px; border-radius: 50%; display: inline-block }
.lg-n.normal { background: var(--ok) }
.lg-n.alarm { background: var(--crit) }
.lg-n.maint { background: #9aa4b2 }
.ln-st { width: 16px; height: 0; border-top: 2px solid; display: inline-block }
.topo-canvas { padding: 0 10px 12px; overflow-x: auto }
.topo-canvas svg { display: block; width: 100%; min-width: 820px; height: auto }
.topo-sk { height: 360px; padding: 14px 18px; display: flex }
.topo-sk .skeleton { height: auto; border-radius: 12px }
.topo-bd { fill: rgba(255, 255, 255, .028); stroke: rgba(255, 255, 255, .09); stroke-width: 1 }
.topo-site { fill: var(--ink); font-size: 13px; font-weight: 600; text-anchor: middle }
.topo-site-code { fill: rgba(233, 240, 248, .46); font-size: 10px; text-anchor: middle }
.topo-edge { fill: none; stroke-width: 2.4; stroke-linecap: round; opacity: .82 }
.topo-edge-label { fill: rgba(233, 240, 248, .58); font-size: 10px; text-anchor: middle; paint-order: stroke; stroke: rgba(10, 14, 20, .85); stroke-width: 3px }
.topo-node { cursor: pointer; outline: none }
.topo-node rect { fill: rgba(20, 26, 34, .92); stroke: rgba(255, 255, 255, .16); stroke-width: 1.2; transition: stroke .2s var(--ease), fill .2s var(--ease) }
.topo-node:hover rect, .topo-node:focus-visible rect { stroke: rgba(255, 255, 255, .45) }
.topo-node.on rect { stroke: rgba(10, 132, 255, .9); stroke-width: 2; fill: rgba(16, 34, 54, .94) }
.topo-node.alarm rect { stroke: rgba(255, 69, 58, .68) }
.topo-node.maint rect { stroke-dasharray: 5 4; stroke: rgba(154, 164, 178, .6) }
.node-dot { fill: var(--ok) }
.topo-node.alarm .node-dot { fill: var(--crit) }
.topo-node.maint .node-dot { fill: #9aa4b2 }
.node-name { fill: var(--ink); font-size: 13px; font-weight: 600 }
.node-code { fill: rgba(233, 240, 248, .62); font-size: 10.5px }
.node-site { fill: rgba(233, 240, 248, .4); font-size: 10px }
.alarm-badge { fill: rgba(255, 69, 58, .9) }
.alarm-badge-text { fill: #fff; font-size: 10.5px; font-weight: 700; text-anchor: middle }
.topo-bottom { display: grid; grid-template-columns: 1fr 1.45fr; gap: 14px; align-items: start }
.topo-detail { padding: 2px 18px 16px }
.topo-metrics { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px 12px; margin-top: 8px }
.topo-metric { display: flex; align-items: center; gap: 6px; padding: 7px 9px; border-radius: 9px; border: 1px solid var(--edge-soft); background: rgba(255, 255, 255, .035); font-size: 12px }
.topo-metric .strong { margin-left: auto }
.st-dot { flex: 0 0 7px; width: 7px; height: 7px; border-radius: 50%; background: var(--ok) }
.st-dot.st-warn { background: var(--warn) }
.st-dot.st-critical { background: var(--crit) }
.topo-links { padding: 0 14px 14px; overflow-x: auto }
.topo-links .empty { padding: 28px 10px }
.topo-ch-tbl { min-width: 900px; white-space: nowrap }
.topo-ch-tbl .acts { display: flex; gap: 6px; flex-wrap: nowrap }
@media (max-width: 1000px) {
  .topo-bottom { grid-template-columns: 1fr }
}
</style>