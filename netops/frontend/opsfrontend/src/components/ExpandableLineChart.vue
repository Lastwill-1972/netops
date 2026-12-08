<script setup>
import { computed, ref } from 'vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  title: { type: String, required: true },
  items: { type: Array, default: () => [] },
  note: { type: String, default: '' },
})

const expanded = ref(false)
const chartSize = ref('compact')
const chartWidth = computed(() => ({ compact: '560px', standard: '720px', wide: '920px' })[chartSize.value])
const maxValue = computed(() => Math.max(1, ...props.items.map((item) => Number(item.value) || 0)))
const points = computed(() => {
  const list = props.items
  const max = maxValue.value
  const left = 42
  const right = 700
  const top = 22
  const bottom = 142
  const span = Math.max(1, list.length - 1)
  return list.map((item, i) => ({
    ...item,
    x: list.length < 2 ? (left + right) / 2 : left + ((right - left) * i) / span,
    y: bottom - ((Number(item.value) || 0) / max) * (bottom - top),
  }))
})
const linePath = computed(() => points.value.map((point, i) => `${i ? 'L' : 'M'} ${point.x} ${point.y}`).join(' '))
const sparkPath = computed(() => {
  const list = props.items
  if (!list.length) return ''
  const max = maxValue.value
  const span = Math.max(1, list.length - 1)
  return list.map((item, i) => {
    const x = 3 + (94 * i) / span
    const y = 25 - ((Number(item.value) || 0) / max) * 20
    return `${i ? 'L' : 'M'} ${x.toFixed(1)} ${y.toFixed(1)}`
  }).join(' ')
})

function toggle() { expanded.value = !expanded.value }
</script>

<template>
  <section class="lg lg--thin line-chart" :class="{ expanded }">
    <div class="lg-in">
      <button class="chart-summary" type="button" :aria-expanded="expanded" @click="toggle">
        <span class="summary-copy">
          <span class="summary-title">{{ title }}</span>
          <span v-if="note" class="summary-note">{{ note }}</span>
        </span>
        <svg v-if="items.length" class="sparkline" viewBox="0 0 100 30" role="img" :aria-label="title + '预览'">
          <path :d="sparkPath" />
        </svg>
        <span class="chart-toggle"><AppIcon :name="expanded ? 'left' : 'right'" :size="14" />{{ expanded ? '收起' : '展开折线图' }}</span>
      </button>

      <div v-if="expanded" class="chart-body">
        <div v-if="points.length" class="chart-tools" role="group" aria-label="折线图宽度">
          <span>图表宽度</span>
          <button v-for="size in [{ key: 'compact', label: '紧凑' }, { key: 'standard', label: '标准' }, { key: 'wide', label: '宽屏' }]" :key="size.key" class="chart-size" :class="{ on: chartSize === size.key }" type="button" :aria-pressed="chartSize === size.key" @click="chartSize = size.key">{{ size.label }}</button>
        </div>
        <div v-if="points.length" class="line-chart-scroll">
          <svg class="line-chart-svg" :style="{ maxWidth: chartWidth }" viewBox="0 0 720 190" role="img" :aria-label="title">
            <g class="grid-lines">
              <line v-for="tick in [0, 0.5, 1]" :key="tick" x1="42" x2="700" :y1="142 - tick * 120" :y2="142 - tick * 120" />
            </g>
            <path class="trend-line" :d="linePath" />
            <g v-for="point in points" :key="point.label" class="trend-point">
              <circle :cx="point.x" :cy="point.y" r="4"><title>{{ point.label }}：{{ point.value }}</title></circle>
              <text class="point-value" :x="point.x" :y="point.y - 10">{{ point.value ?? '—' }}</text>
              <text class="point-label" :x="point.x" y="169">{{ point.label }}</text>
            </g>
            <g class="axis-values">
              <text x="32" y="145">0</text>
              <text x="32" y="85">{{ Math.round(maxValue / 2) }}</text>
              <text x="32" y="25">{{ maxValue }}</text>
            </g>
          </svg>
        </div>
        <div v-else class="chart-empty">暂无统计数据</div>
      </div>
    </div>
  </section>
</template>

<style scoped>
.line-chart { min-width:0; }
.chart-summary { width:100%; min-height:56px; display:flex; align-items:center; gap:16px; padding:10px 16px; border:0; color:var(--ink); background:transparent; font:inherit; text-align:left; cursor:pointer; }
.chart-summary:hover { background:rgba(255,255,255,.035); }
.summary-copy { display:flex; flex-direction:column; gap:2px; min-width:0; }
.summary-title { font-size:13.5px; font-weight:600; white-space:nowrap; }
.summary-note { color:var(--ink3); font-size:11px; }
.sparkline { width:100px; height:30px; margin-left:auto; overflow:visible; }
.sparkline path { fill:none; stroke:var(--blue-ink); stroke-width:2; stroke-linecap:round; stroke-linejoin:round; }
.chart-toggle { flex:0 0 auto; display:flex; align-items:center; gap:5px; color:var(--ink2); font-size:11.5px; }
.chart-body { border-top:1px solid rgba(255,255,255,.08); padding:8px 12px 12px; animation:chart-open .24s var(--ease); }
.chart-tools { display:flex; align-items:center; justify-content:flex-end; gap:5px; margin:0 0 6px; color:var(--ink3); font-size:11px; }
.chart-size { height:25px; padding:0 9px; border:1px solid var(--edge-soft); border-radius:var(--pill); color:var(--ink2); background:rgba(255,255,255,.035); font:inherit; cursor:pointer; }
.chart-size:hover { color:var(--ink); background:rgba(255,255,255,.10); }
.chart-size.on { color:#101419; background:#fff; border-color:rgba(255,255,255,.9); }
.line-chart-scroll { width:100%; overflow-x:auto; display:flex; justify-content:center; }
.line-chart-svg { display:block; width:100%; min-width:360px; height:160px; }
.grid-lines line { stroke:rgba(255,255,255,.10); stroke-width:1; }
.trend-line { fill:none; stroke:var(--blue); stroke-width:3; stroke-linecap:round; stroke-linejoin:round; filter:drop-shadow(0 0 5px rgba(10,132,255,.34)); }
.trend-point circle { fill:var(--blue-ink); stroke:#131920; stroke-width:2; }
.point-value { fill:var(--ink); font-size:11px; text-anchor:middle; }
.point-label { fill:var(--ink3); font-size:11px; text-anchor:middle; }
.axis-values text { fill:var(--ink3); font-size:10px; text-anchor:end; }
.chart-empty { padding:12px 4px; color:var(--ink3); font-size:12px; }
@keyframes chart-open { from { opacity:0; transform:translateY(-4px); } to { opacity:1; transform:none; } }
@media (max-width:560px) { .chart-summary { gap:8px; padding:9px 11px; } .sparkline { width:60px; } .summary-note { max-width:135px; } .line-chart-svg { height:145px; } }
</style>
