<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

const props = defineProps({
  points: { type: Array, default: () => [] },
})

const wrap = ref(null)
const box = ref({ w: 0, h: 0 })
let ro = null

function measure() {
  const el = wrap.value
  if (!el) return
  box.value = { w: el.clientWidth, h: el.clientHeight }
}

onMounted(() => {
  measure()
  ro = new ResizeObserver(measure)
  ro.observe(wrap.value)
})
onBeforeUnmount(() => ro?.disconnect())

const PAD = { l: 32, r: 14, t: 18, b: 24 }

const view = computed(() => {
  const { w, h } = box.value
  const list = props.points || []
  const n = list.length
  const iw = w - PAD.l - PAD.r
  const ih = h - PAD.t - PAD.b
  if (!n || iw < 40 || ih < 40) return null

  let peak = 0
  for (const p of list) peak = Math.max(peak, p.created || 0, p.closed || 0)
  const step = Math.max(1, Math.ceil(Math.max(peak, 3) / 3))
  const top = step * 3

  const px = (i) => (n === 1 ? PAD.l + iw / 2 : PAD.l + (iw * i) / (n - 1))
  const py = (v) => PAD.t + ih - (ih * (v || 0)) / top

  const rows = list.map((p, i) => ({
    i,
    date: p.date || '',
    created: p.created || 0,
    closed: p.closed || 0,
    x: px(i),
    yc: py(p.created),
    yd: py(p.closed),
  }))
  const path = (k) => rows.map((r, j) => (j ? 'L' : 'M') + r.x.toFixed(1) + ' ' + r[k].toFixed(1)).join(' ')

  const ticks = [0, 1, 2, 3].map((k) => ({ v: k * step, y: py(k * step) }))
  const every = Math.max(1, Math.ceil(n / 7))
  const GAP = 38
  const xTicks = []
  for (const r of rows) {
    const isLast = r.i === n - 1
    if (!isLast && r.i % every !== 0) continue
    const prev = xTicks[xTicks.length - 1]
    if (prev && r.x - prev.x < GAP) {
      if (isLast) xTicks[xTicks.length - 1] = { i: r.i, x: r.x, label: r.date.slice(5) }
      continue
    }
    xTicks.push({ i: r.i, x: r.x, label: r.date.slice(5) })
  }

  return {
    w, h, rows, ticks, xTicks,
    lineCreated: path('yc'),
    lineClosed: path('yd'),
    dense: n > 10,
    band: n > 1 ? iw / (n - 1) : iw * 0.6,
    gridX2: w - PAD.r,
  }
})
</script>

<template>
  <div ref="wrap" class="tc">
    <svg
      v-if="view"
      :width="view.w"
      :height="view.h"
      :viewBox="`0 0 ${view.w} ${view.h}`"
      role="img"
      aria-label="工单新建与闭环趋势折线图"
    >
      <g class="tc-grid">
        <line
          v-for="t in view.ticks"
          :key="'g' + t.v"
          :x1="PAD.l"
          :x2="view.gridX2"
          :y1="t.y"
          :y2="t.y"
        />
      </g>

      <g class="tc-yaxis">
        <text v-for="t in view.ticks" :key="'y' + t.v" :x="PAD.l - 8" :y="t.y + 3.5">{{ t.v }}</text>
      </g>

      <path class="tc-line tc-line--created" :d="view.lineCreated" />
      <path class="tc-line tc-line--closed" :d="view.lineClosed" />

      <g class="tc-dots">
        <template v-for="r in view.rows" :key="'d' + r.i">
          <circle class="tc-dot tc-dot--created" :cx="r.x" :cy="r.yc" r="2.6" />
          <circle class="tc-dot tc-dot--closed" :cx="r.x" :cy="r.yd" r="2.6" />
        </template>
      </g>

      <g class="tc-val">
        <template v-for="r in view.rows" :key="'v' + r.i">
          <text v-if="r.created > 0 || (r.closed === 0 && !view.dense)" :x="r.x" :y="r.yc - 7">{{ r.created }}</text>
          <text v-if="r.closed > 0" :x="r.x" :y="r.yd + 13">{{ r.closed }}</text>
        </template>
      </g>

      <g class="tc-xaxis">
        <text v-for="t in view.xTicks" :key="'x' + t.i" :x="t.x" :y="view.h - 7">{{ t.label }}</text>
      </g>

      <g class="tc-hot">
        <rect
          v-for="r in view.rows"
          :key="'h' + r.i"
          :x="r.x - view.band / 2"
          :y="PAD.t"
          :width="view.band"
          :height="view.h - PAD.t - PAD.b"
          fill="transparent"
          pointer-events="all"
        >
          <title>{{ r.date }} · 新建 {{ r.created }} 单 · 闭环 {{ r.closed }} 单</title>
        </rect>
      </g>
    </svg>
  </div>
</template>

<style scoped>
.tc { position: relative; flex: 1; min-width: 0; min-height: 0 }
.tc svg { position: absolute; left: 0; top: 0; display: block; overflow: visible }
.tc-grid line { stroke: rgba(255, 255, 255, .09); stroke-width: 1; shape-rendering: crispEdges }
.tc-yaxis text { fill: rgba(233, 240, 248, .46); font-size: 10.5px; text-anchor: end; font-variant-numeric: tabular-nums }
.tc-xaxis text { fill: rgba(233, 240, 248, .46); font-size: 10.5px; text-anchor: middle; font-variant-numeric: tabular-nums }
.tc-val text { fill: rgba(233, 240, 248, .62); font-size: 10.5px; text-anchor: middle; font-variant-numeric: tabular-nums }
.tc-line { fill: none; stroke-width: 2; stroke-linejoin: round; stroke-linecap: round }
.tc-line--created { stroke: var(--blue) }
.tc-line--closed { stroke: var(--ok); stroke-dasharray: 5 4 }
.tc-dot--created { fill: var(--blue); stroke: rgba(10, 15, 22, .85); stroke-width: 1.2 }
.tc-dot--closed { fill: var(--ok); stroke: rgba(10, 15, 22, .85); stroke-width: 1.2 }
.tc-hot rect { cursor: default }
</style>
