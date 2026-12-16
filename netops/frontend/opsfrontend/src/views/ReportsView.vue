<script setup>
import { computed, onMounted, ref } from 'vue'
import { statsApi } from '@/api/endpoints'
import { toast } from '@/composables/useToast'
import PageHead from '@/components/PageHead.vue'
import KpiCard from '@/components/KpiCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import TrendChart from './reports/TrendChart.vue'

const DAYS = [7, 14, 30]
const days = ref(30)
const loading = ref(true)
const exporting = ref(false)
const trendExpanded = ref(true)
const overview = ref(null)
const causes = ref([])
const teams = ref([])
const trend = ref([])
const updatedAt = ref('')

async function load() {
  loading.value = true
  try {
    const [o, c, t, tr] = await Promise.all([
      statsApi.overview(days.value),
      statsApi.faultCauses(days.value),
      statsApi.teams(days.value),
      statsApi.trend(days.value),
    ])
    overview.value = o || null
    causes.value = Array.isArray(c) ? c : []
    teams.value = Array.isArray(t) ? t : []
    trend.value = Array.isArray(tr) ? tr : []
    updatedAt.value = new Date().toTimeString().slice(0, 5)
  } catch (e) {
    overview.value = null
    causes.value = []
    teams.value = []
    trend.value = []
    toast.err(e)
  } finally {
    loading.value = false
  }
}

onMounted(load)

function pick(d) {
  if (d === days.value) return
  days.value = d
  load()
}

async function exportXlsx() {
  if (exporting.value) return
  exporting.value = true
  try {
    const name = await statsApi.exportExcel(days.value)
    toast.ok('已导出 ' + name)
  } catch (e) {
    toast.err(e)
  } finally {
    exporting.value = false
  }
}

const kpis = computed(() => {
  const o = overview.value
  const n = (v) => (o ? Number(v || 0) : '—')
  const rate = o && o.ticketTotal ? Math.round((o.ticketClosed / o.ticketTotal) * 100) : 0
  const overdue = o ? Number(o.overdueOpen || 0) + Number(o.overdueClosed || 0) : 0
  return [
    { label: '工单总量', value: n(o?.ticketTotal), desc: o ? `近 ${days.value} 天口径 · 告警 ${o.alarmTotal || 0} 条` : '统计接口未返回', dot: 'var(--blue)' },
    { label: '已闭环', value: n(o?.ticketClosed), desc: o ? `闭环率 ${rate}%` : '统计接口未返回', dot: 'var(--ok)' },
    { label: '未闭环（含超时）', value: n(o?.ticketOpen), desc: o ? `其中超时 ${overdue} 单` : '统计接口未返回', dot: 'var(--warn)' },
    { label: '平均处理时长', value: o ? Number(o.avgHandleHours || 0).toFixed(1) : '—', unit: ' 小时', desc: '已闭环工单的平均值', dot: '' },
  ]
})

const causeTotal = computed(() => causes.value.reduce((s, c) => s + (c.count || 0), 0))

function barWidth(c) {
  const max = causes.value.length ? Math.max(...causes.value.map((x) => x.ratio || 0)) : 1
  const pct = max > 0 ? ((c.ratio || 0) / max) * 100 : 0
  return Math.max(pct, 2).toFixed(2) + '%'
}
const pctText = (r) => (Number(r || 0) * 100).toFixed(1) + '%'
const hours = (v) => Number(v || 0).toFixed(1)
</script>

<template>
  <div class="rpt">
    <PageHead title="统计报表">
      <template #meta>
        <span v-if="updatedAt">更新 {{ updatedAt }}</span>
      </template>
      <template #actions>
        <button
          v-for="d in DAYS"
          :key="d"
          class="chip"
          :class="{ on: days === d }"
          type="button"
          @click="pick(d)"
        >
          {{ d }} 天
        </button>
        <button class="btn btn--primary" type="button" :aria-disabled="exporting" @click="exportXlsx">
          <AppIcon name="download" :size="15" />
          {{ exporting ? '导出中…' : '导出 xlsx' }}
        </button>
      </template>
    </PageHead>

    <div v-if="loading" class="kpi-grid">
      <div v-for="i in 4" :key="'sk' + i" class="lg sk-kpi">
        <div class="lg-in col" style="gap: 10px">
          <span class="skeleton" style="width: 58px" />
          <span class="skeleton" style="height: 30px; width: 88px" />
          <span class="skeleton" style="width: 116px; height: 11px" />
        </div>
      </div>
    </div>
    <div v-else class="kpi-grid">
      <KpiCard v-for="k in kpis" :key="k.label" v-bind="k" />
    </div>

    <div class="rpt-mid">
      <section class="lg rpt-card">
        <div class="lg-in rpt-in">
          <div class="panel-head">
            <div class="h2">近 {{ days }} 日趋势</div>
            <span class="lgd"><i class="ln ln--created" />工单新建</span>
            <span class="lgd"><i class="ln ln--closed" />工单闭环</span>
            <span class="spacer" />
            <button class="btn btn--sm btn--ghost" type="button" :aria-expanded="trendExpanded" @click="trendExpanded = !trendExpanded">
              <AppIcon :name="trendExpanded ? 'left' : 'right'" :size="14" />{{ trendExpanded ? '收起' : '展开折线图' }}
            </button>
          </div>
          <div v-if="trendExpanded" class="rpt-body">
            <TrendChart v-if="!loading && trend.length" :points="trend" />
            <div v-else-if="loading" class="sk-chart"><span class="skeleton" style="width: 100%; height: 100%" /></div>
            <EmptyState v-else text="区间内没有趋势数据" icon="chart" />
          </div>
        </div>
      </section>

      <section class="lg rpt-card">
        <div class="lg-in rpt-in">
          <div class="panel-head">
            <div class="h2">故障原因占比</div>
            <span class="ink3">{{ causeTotal }} 单已闭环</span>
          </div>
          <div class="rpt-body rpt-body--cau">
            <div v-if="loading" class="cau-list">
              <div v-for="i in 5" :key="'cs' + i" class="cau">
                <span class="skeleton" style="width: 62px; height: 11px" />
                <span class="skeleton" :style="{ width: 40 + i * 9 + '%', height: '8px' }" />
                <span class="skeleton" style="width: 34px; height: 11px" />
              </div>
            </div>
            <div v-else-if="causes.length" class="cau-list">
              <div v-for="(c, i) in causes" :key="c.code" class="cau">
                <span class="cau-l">{{ c.label }}</span>
                <span class="cau-t">
                  <i :style="{ width: barWidth(c), background: i === 0 ? 'var(--crit)' : 'var(--blue)' }" />
                </span>
                <span class="cau-p tnum">{{ pctText(c.ratio) }}</span>
                <span class="cau-c tnum">{{ c.count }}</span>
              </div>
            </div>
            <EmptyState v-else text="区间内还没有已闭环工单，暂无故障原因" icon="chart" />
          </div>
          <div v-if="!loading && causes.length" class="panel-foot">
            <span>占比按已闭环工单计算</span>
            <span class="spacer">共 {{ causeTotal }} 单</span>
          </div>
        </div>
      </section>
    </div>

    <section class="lg rpt-teams">
      <div class="lg-in rpt-in">
        <div class="panel-head">
          <div class="h2">班组对比</div>
          <span class="ink3">按工单量排序 · 近 {{ days }} 天</span>
        </div>
        <div class="rpt-tblwrap">
          <table class="tbl">
            <colgroup>
              <col style="width: 34%" />
              <col style="width: 16%" />
              <col style="width: 16%" />
              <col style="width: 18%" />
              <col style="width: 16%" />
            </colgroup>
            <thead>
              <tr>
                <th>班组</th>
                <th class="right">工单数</th>
                <th class="right">已闭环</th>
                <th class="right">未闭环超时</th>
                <th class="right">平均时长（小时）</th>
              </tr>
            </thead>
            <tbody v-if="loading">
              <tr v-for="i in 3" :key="'ts' + i">
                <td><span class="skeleton" style="width: 92px" /></td>
                <td><span class="skeleton" style="width: 34px" /></td>
                <td><span class="skeleton" style="width: 34px" /></td>
                <td><span class="skeleton" style="width: 34px" /></td>
                <td><span class="skeleton" style="width: 44px" /></td>
              </tr>
            </tbody>
            <tbody v-else>
              <tr v-for="(t, i) in teams" :key="t.teamId ?? 'none' + i">
                <td class="strong">{{ t.teamName }}</td>
                <td class="right tnum">{{ t.total }}</td>
                <td class="right tnum">{{ t.closed }}</td>
                <td class="right tnum" :class="{ 'over': t.overdueOpen > 0 }">{{ t.overdueOpen }}</td>
                <td class="right tnum">{{ hours(t.avgHandleHours) }}</td>
              </tr>
            </tbody>
          </table>
          <EmptyState v-if="!loading && !teams.length" text="区间内没有班组工单数据" icon="ticket" />
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.rpt { display: flex; flex-direction: column; gap: 14px; flex: 0 0 auto; min-width: 0 }
.rpt-mid { display: grid; grid-template-columns: 1.55fr 1fr; gap: 14px; flex: 0 0 auto; min-height: 0; align-items:start }
.rpt-card { display: flex; flex-direction: column; min-height: 0; min-width: 0 }
.rpt-in { display: flex; flex-direction: column; height: 100%; min-height: 0 }
.rpt-body { height:300px; min-height:300px; flex:0 0 auto; padding: 2px 10px 8px; display: flex }
.rpt-body--cau { padding: 4px 16px 10px; flex-direction: column }
.sk-kpi { min-height:176px; padding: 22px 24px }
.sk-chart { flex: 1; display: flex; padding: 4px 0 6px }
.sk-chart .skeleton { border-radius: 10px; height: auto }

.lgd { display: inline-flex; align-items: center; gap: 6px; font-size: 11.5px; color: var(--ink3) }
.lgd + .lgd { margin-left: 2px }
.ln { width: 14px; height: 0; border-top: 2px solid var(--blue); display: inline-block }
.ln--closed { border-top-style: dashed; border-top-color: var(--ok) }

.cau-list { flex: 1; display: flex; flex-direction: column; justify-content: center; gap: 14px; min-height: 0 }
.cau { display: grid; grid-template-columns: 78px 1fr 46px 26px; align-items: center; gap: 10px }
.cau-l { font-size: 12.5px; color: var(--ink2); overflow: hidden; text-overflow: ellipsis; white-space: nowrap }
.cau-t { height: 8px; border-radius: 5px; background: rgba(255, 255, 255, .07); overflow: hidden }
.cau-t i { display: block; height: 100%; border-radius: 5px; transition: width .5s var(--ease) }
.cau-p { font-size: 12.5px; color: var(--ink); text-align: right }
.cau-c { font-size: 12px; color: var(--ink3); text-align: right }

.rpt-teams { flex: 0 0 auto; min-width: 0 }
.rpt-teams .panel-head { padding-bottom: 4px }
.rpt-tblwrap { overflow-x: auto }
.rpt-tblwrap .empty { padding: 34px 20px }
.over { color: #ff9d95 }

@media (max-width: 1366px) {
  .rpt-mid { grid-template-columns: 1.4fr 1fr }
  .cau { grid-template-columns: 70px 1fr 44px 22px; gap: 8px }
}
@media (max-width: 900px) { .rpt-mid { grid-template-columns:1fr; } }
</style>
