<script setup>
import { computed, ref } from 'vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  title: { type: String, required: true },
  items: { type: Array, default: () => [] },
  note: { type: String, default: '' },
})

const expanded = ref(false)
const values = computed(() => props.items.map((item) => {
  if (item.value == null || item.value === '') return null
  const value = Number(item.value)
  return Number.isFinite(value) ? value : null
}))
const maxValue = computed(() => Math.max(1, ...values.value.filter((value) => value != null)))
const total = computed(() => values.value.reduce((sum, value) => sum + (value ?? 0), 0))
const longTrack = computed(() => props.items.length > 4)

function barHeight(value) {
  if (value == null) return '3px'
  return `${Math.max(4, 28 * value / maxValue.value)}px`
}

function barWidth(value) {
  if (value == null) return '0%'
  return `${Math.max(value > 0 ? 2 : 0, 100 * value / maxValue.value)}%`
}

function share(value) {
  if (value == null || total.value <= 0) return '—'
  return `${Math.round(value / total.value * 100)}%`
}

function toggle() {
  expanded.value = !expanded.value
}
</script>

<template>
  <section class="stats-chart" :class="{ expanded }">
    <div class="lg lg--thin stats-head">
      <div class="lg-in">
        <button class="stats-summary" type="button" :aria-expanded="expanded" @click="toggle">
          <span class="stats-summary-copy">
            <span class="stats-title">{{ title }}</span>
            <span v-if="note" class="stats-note">{{ note }}</span>
          </span>
          <span v-if="items.length" class="stats-preview" aria-hidden="true">
            <i
              v-for="(item, i) in items"
              :key="item.label + i"
              :style="{ height: barHeight(values[i]), background: item.color || 'var(--blue-ink)' }"
            />
          </span>
          <span class="stats-toggle"><AppIcon :name="expanded ? 'left' : 'right'" :size="14" />{{ expanded ? '收起' : '展开统计' }}</span>
        </button>
      </div>
    </div>

    <div v-if="expanded" class="stats-panel">
      <div class="stats-body-head">
        <span>{{ items.length }} 项统计</span>
        <span v-if="total > 0">合计 {{ total }}<template v-if="longTrack"> · 可左右滑动查看</template></span>
        <span v-else-if="longTrack">可左右滑动查看</span>
      </div>
      <div v-if="items.length" class="stats-cards-scroll" role="list" :aria-label="title">
        <article v-for="(item, i) in items" :key="item.label + i" class="lg stats-card" role="listitem">
          <div class="lg-in stats-card-in">
            <div class="stats-card-label">
              <i :style="{ background: item.color || 'var(--blue-ink)' }" />
              <span :title="item.label">{{ item.label }}</span>
            </div>
            <div class="stats-card-value">{{ values[i] == null ? '—' : values[i] }}</div>
            <div class="stats-card-share">占比 <strong>{{ share(values[i]) }}</strong></div>
            <div class="stats-bar-track" aria-hidden="true">
              <span :style="{ width: barWidth(values[i]), background: item.color || 'var(--blue-ink)' }" />
            </div>
          </div>
        </article>
      </div>
      <div v-else class="stats-empty">暂无统计数据</div>
    </div>
  </section>
</template>

<style scoped>
.stats-chart { display:flex; flex-direction:column; gap:10px; min-width:0; }
.stats-head { min-width:0; }
.stats-summary { width:100%; min-height:72px; display:flex; align-items:center; gap:18px; padding:12px 20px; border:0; color:var(--ink); background:transparent; font:inherit; text-align:left; cursor:pointer; }
.stats-summary:hover { background:rgba(255,255,255,.035); }
.stats-summary-copy { display:flex; flex-direction:column; gap:4px; min-width:0; }
.stats-title { font-size:15px; font-weight:650; white-space:nowrap; }
.stats-note { color:var(--ink3); font-size:12px; }
.stats-preview { height:40px; display:flex; align-items:flex-end; gap:5px; margin-left:auto; padding:4px 8px; border-left:1px solid rgba(255,255,255,.1); }
.stats-preview i { width:8px; min-height:3px; border-radius:4px 4px 1px 1px; opacity:.82; }
.stats-toggle { flex:0 0 auto; display:flex; align-items:center; gap:6px; color:var(--ink2); font-size:12px; }

/* 统计卡轨道放在玻璃裁切容器之外：每页只有这一条横向滚动轨道，纵向留给主内容区 */
.stats-panel { display:flex; flex-direction:column; min-width:0; padding:0 2px; animation:stats-open .24s var(--ease); }
.stats-body-head { display:flex; align-items:center; justify-content:space-between; margin:0 4px 8px; color:var(--ink3); font-size:12px; }
.stats-cards-scroll { display:flex; gap:12px; overflow-x:auto; overscroll-behavior-inline:contain; scroll-snap-type:x mandatory; padding:2px 4px 16px; }
.stats-cards-scroll::-webkit-scrollbar { height:8px; }
.stats-cards-scroll::-webkit-scrollbar-thumb { background:rgba(255,255,255,.2); border-radius:999px; border:2px solid transparent; background-clip:content-box; }
.stats-card { flex:0 0 clamp(232px,22vw,300px); min-height:190px; display:flex; scroll-snap-align:start; }
.stats-card-in { flex:1; min-width:0; display:flex; flex-direction:column; padding:20px 22px; }
.stats-card-label { display:flex; align-items:center; gap:9px; color:var(--ink2); font-size:13px; }
.stats-card-label i { width:8px; height:8px; flex:0 0 8px; border-radius:50%; }
.stats-card-label span { overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.stats-card-value { margin-top:14px; color:var(--ink); font-size:40px; font-weight:650; line-height:1.05; font-variant-numeric:tabular-nums; }
.stats-card-share { margin-top:7px; color:var(--ink3); font-size:12px; }
.stats-card-share strong { margin-left:4px; color:var(--ink2); font-weight:600; }
.stats-bar-track { height:7px; margin-top:auto; overflow:hidden; border-radius:999px; background:rgba(255,255,255,.09); }
.stats-bar-track span { display:block; height:100%; border-radius:inherit; opacity:.9; transition:width .35s var(--ease); }
.stats-empty { padding:26px 8px; color:var(--ink3); font-size:13px; }
@keyframes stats-open { from { opacity:0; transform:translateY(-4px); } to { opacity:1; transform:none; } }
@media (max-width:600px) {
  .stats-summary { min-height:66px; gap:10px; padding:10px 13px; }
  .stats-title { font-size:14px; }
  .stats-preview { height:34px; gap:3px; padding:4px 5px; }
  .stats-preview i { width:6px; }
  .stats-toggle { font-size:11px; }
  .stats-card { flex-basis:min(78vw,300px); min-height:176px; }
  .stats-card-in { padding:18px; }
}
</style>