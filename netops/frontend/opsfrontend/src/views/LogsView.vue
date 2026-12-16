<script setup>
import { onMounted, ref, computed } from 'vue'
import PageHead from '@/components/PageHead.vue'
import PagerBar from '@/components/PagerBar.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import ExpandableStatsChart from '@/components/ExpandableStatsChart.vue'
import { usePager } from '@/composables/usePager'
import { toast } from '@/composables/useToast'
import { logApi, metaApi } from '@/api/endpoints'
import { fmtTime } from '@/utils/format'

const moduleFilter = ref('')

const MODULES = [
  { code: '', label: '全部' },
  { code: 'alarm', label: '告警' },
  { code: 'ticket', label: '工单' },
  { code: 'site', label: '站点' },
  { code: 'device', label: '设备' },
  { code: 'auth', label: '认证' },
  { code: 'user', label: '用户' },
  { code: 'team', label: '班组' },
  { code: 'dict', label: '字典' },
]
const MODULE_LABEL = { alarm: '告警', ticket: '工单', site: '站点', device: '设备', auth: '认证', dict: '字典', user: '用户', team: '班组' }
const ACTION_LABEL = {
  dispatch: '派单', confirm: '人工确认', ingest: '接入', 'auto-ticket': '自动建单',
  submit: '提交', accept: '验收', reject: '驳回', create: '新建', update: '修改',
  delete: '删除', login: '登录', logout: '退出', export: '导出', import: '导入', ask: '问答',
  reset: '重置密码',
}

const meta = ref(null)
const { page, size, total, rows, loading, pages, load, go, reset } = usePager(
  (params) => logApi.page({ ...params, module: moduleFilter.value || undefined }),
  { size: 15 },
)

const moduleLabel = (m) => MODULE_LABEL[m] || m || '—'
const actionLabel = (a) => ACTION_LABEL[a] || a || '—'
const moduleChartItems = computed(() => {
  const counts = new Map()
  for (const row of rows.value) {
    const key = row.module || 'unknown'
    counts.set(key, (counts.get(key) || 0) + 1)
  }
  return [...counts.entries()].map(([code, value], i) => ({
    label: moduleLabel(code), value, color: i === 0 ? 'var(--blue)' : 'var(--info)',
  }))
})

const statChips = computed(() => {
  const m = meta.value
  if (!m) return []
  return [
    { k: '站点', v: m.site }, { k: '设备', v: m.device }, { k: '链路', v: m.link },
    { k: '告警', v: m.alarm }, { k: '工单', v: m.ticket }, { k: '班组', v: m.team },
    { k: '用户', v: m.user }, { k: '字典', v: m.dict }, { k: '流转', v: m.transition },
  ]
})

function pickModule(code) {
  if (moduleFilter.value === code) return
  moduleFilter.value = code
  reset()
}

async function refresh() {
  try {
    await load()
    toast.ok('已刷新')
  } catch (e) {
    toast.err(e.message || '加载失败')
  }
}

onMounted(async () => {
  refresh()
  try {
    meta.value = await metaApi.stats()
  } catch (e) {
    meta.value = null
  }
})
</script>

<template>
  <PageHead title="操作日志">
    <template #meta>
      <span v-if="total" class="ink3">共 {{ total }} 条</span>
    </template>
    <template #actions>
      <button class="btn btn--sm" @click="refresh">
        <AppIcon name="refresh" :size="14" /> 刷新
      </button>
    </template>
  </PageHead>

  <section v-if="statChips.length" class="lg lg--thin">
    <div class="lg-in" style="padding: 12px 16px">
      <div class="row" style="gap: 18px; flex-wrap: wrap">
        <span class="ink3" style="font-size: 11.5px; letter-spacing: .08em">数据结构</span>
        <span v-for="c in statChips" :key="c.k" class="stat-chip">
          {{ c.k }} <b class="num">{{ c.v ?? '—' }}</b>
        </span>
      </div>
    </div>
  </section>

  <ExpandableStatsChart title="操作模块统计" :items="moduleChartItems" note="当前页日志 · 点击展开" />

  <section class="lg">
    <div class="lg-in">
      <div class="module-filter-bar">
        <span class="filter-caption">模块</span>
        <div class="row log-filter-options" style="gap: 6px">
          <button
            v-for="m in MODULES"
            :key="m.code"
            class="chip"
            :class="{ on: moduleFilter === m.code }"
            @click="pickModule(m.code)"
          >{{ m.label }}</button>
        </div>
        <span class="spacer" />
        <div class="dim filter-count">
          <span v-if="loading">加载中…</span>
          <span v-else>共 {{ total }} 条 · 第 {{ page }} / {{ pages }} 页</span>
        </div>
      </div>

      <div class="panel-body" style="padding: 0">
        <table class="tbl">
          <colgroup>
            <col style="width: 158px" /><col style="width: 88px" /><col style="width: 104px" />
            <col style="width: 132px" /><col /><col style="width: 116px" />
          </colgroup>
          <thead>
            <tr>
              <th>时间</th><th>模块</th><th>动作</th><th>操作人</th><th>详情</th><th>IP</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id">
              <td class="num">{{ fmtTime(r.createTime) }}</td>
              <td>{{ moduleLabel(r.module) }}</td>
              <td><StatusTag :status="actionLabel(r.action)" kind="log" /></td>
              <td>
                <span>{{ r.realName || r.username || '—' }}</span>
                <span v-if="r.username" class="dim" style="margin-left: 6px; font-size: 11.5px">{{ r.username }}</span>
              </td>
              <td class="detail" :title="r.detail || ''">{{ r.detail || '—' }}</td>
              <td class="num dim">{{ r.ip || '—' }}</td>
            </tr>
          </tbody>
        </table>
        <EmptyState v-if="!loading && !rows.length" text="没有匹配的操作日志" icon="log" />
        <div v-if="loading && !rows.length" style="padding: 28px">
          <div class="skeleton" style="height: 14px; margin-bottom: 10px"></div>
          <div class="skeleton" style="height: 14px; width: 70%; margin-bottom: 10px"></div>
          <div class="skeleton" style="height: 14px; width: 45%"></div>
        </div>
      </div>

      <div class="panel-foot">
        <PagerBar :page="page" :pages="pages" :total="total" :size="size" @go="(n) => go(n)" />
      </div>
    </div>
  </section>
</template>

<style scoped>
.stat-chip{font-size: 12px; color: var(--ink2)}
.stat-chip b{color: var(--ink); font-weight: 600; margin-left: 4px}
.module-filter-bar { display:flex; align-items:center; gap:10px; flex-wrap:wrap; padding:11px 16px; border-bottom:1px solid rgba(255,255,255,.08); }
.filter-caption { font-size:12px; color:var(--ink3); }
.log-filter-options { flex-wrap:wrap; }
.filter-count { font-size:12px; }
.tbl td.detail{max-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--ink2)}
</style>
