<script setup>
import { computed, ref, watch } from 'vue'
import { alarmApi } from '@/api/endpoints'
import { toast } from '@/composables/useToast'
import { fmtTime, levelText } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import BaseDrawer from '@/components/BaseDrawer.vue'
import EmptyState from '@/components/EmptyState.vue'

const props = defineProps({
  alarm: { type: Object, default: null },
})
const emit = defineEmits(['ask-ai'])
const open = defineModel('open', { type: Boolean, default: false })

const data = ref(null)
const impact = ref(null)
const impactError = ref('')
const loading = ref(false)
const error = ref('')
let seq = 0

const MODE = { online: '在线模型', offline: '离线降级', llm: '大模型', rag: '检索增强' }

const subtitle = computed(() => {
  const a = props.alarm
  if (!a) return ''
  return [a.alarmNo, levelText(a.alarmLevel), fmtTime(a.occurTime)].filter(Boolean).join(' · ')
})
const modeText = computed(() => MODE[data.value?.mode] || data.value?.mode || '—')
const confidence = computed(() => {
  const c = data.value?.confidence
  if (c === null || c === undefined || Number.isNaN(Number(c))) return null
  const n = Number(c)
  return Math.max(0, Math.min(100, n <= 1 ? n * 100 : n))
})
const confPct = computed(() => (confidence.value == null ? 0 : Math.round(confidence.value)))
const confText = computed(() =>
  confidence.value == null ? '未给出' : Math.round(confidence.value) + '%',
)
const evidence = computed(() => (Array.isArray(data.value?.evidence) ? data.value.evidence : []))

function evidenceText(item) {
  if (typeof item === 'string') return item
  if (item && typeof item === 'object') {
    return item.text || item.content || item.desc || JSON.stringify(item)
  }
  return String(item ?? '')
}

async function fetchRca() {
  const a = props.alarm
  if (!a?.id) return
  const mine = ++seq
  loading.value = true
  error.value = ''
  impactError.value = ''
  data.value = null
  impact.value = null
  const [r, im] = await Promise.allSettled([alarmApi.rca(a.id), alarmApi.impact(a.id)])
  if (mine !== seq) return
  if (r.status === 'fulfilled') {
    data.value = r.value || {}
  } else {
    error.value = r.reason?.message || '根因分析失败'
    toast.err(r.reason)
  }
  if (im.status === 'fulfilled') {
    impact.value = im.value || null
  } else {
    impactError.value = im.reason?.message || '影响范围估计失败'
  }
  loading.value = false
}

watch([open, () => props.alarm?.id], ([v]) => {
  if (v) fetchRca()
})
</script>

<template>
  <BaseDrawer v-model:open="open" title="根因建议" :subtitle="subtitle" wide>
    <div v-if="loading" class="sk">
      <div class="skeleton" style="width: 42%; height: 13px" />
      <div class="skeleton" style="width: 100%; height: 66px; border-radius: 12px" />
      <div class="skeleton" style="width: 100%; height: 8px; border-radius: 999px" />
      <div class="skeleton" style="width: 76%; height: 13px" />
      <div class="skeleton" style="width: 100%; height: 78px; border-radius: 12px" />
      <div class="skeleton" style="width: 58%; height: 13px" />
    </div>

    <div v-else-if="error" class="err-card">
      <AppIcon name="warning" :size="16" />
      <div class="flex1">
        <div class="strong">根因分析没有返回</div>
        <div class="ink3" style="margin-top: 4px">{{ error }}</div>
      </div>
      <button class="btn btn--sm" type="button" @click="fetchRca">重试</button>
    </div>

    <template v-else-if="data">
      <div class="chips">
        <span class="tag" :class="{ work: data.mode !== 'offline', warn: data.mode === 'offline' }">
          模式 · {{ modeText }}
        </span>
        <span v-if="data.degraded" class="tag warn">降级</span>
        <span class="spacer" />
        <span class="ink3">{{ data.alarmNo || alarm?.alarmNo }}</span>
      </div>

      <div v-if="data.degraded" class="notice">
        <AppIcon name="warning" :size="15" />
        <span>智能服务暂时不可用，以下为后端降级结论，未做同窗告警推断。</span>
      </div>

      <section>
        <div class="sec-head">
          <span class="sec-title">置信度</span>
          <span class="num strong">{{ confText }}</span>
        </div>
        <div class="conf-track" :class="{ 'is-off': confidence == null }">
          <i v-if="confidence != null" :style="{ width: confPct + '%' }" />
        </div>
      </section>

      <div class="lg lg--thin block">
        <div class="lg-in">
          <div class="sec-title">根因定位</div>
          <div class="rc-no num">{{ data.rootCauseAlarmNo || '未给出根因告警' }}</div>
          <div class="rc-dev">{{ data.rootCauseDevice || '未给出根因设备' }}</div>
        </div>
      </div>

      <section>
        <div class="sec-title">判断理由</div>
        <p class="body-text">{{ data.reason || '—' }}</p>
      </section>

      <section>
        <div class="sec-title">处置建议</div>
        <p class="body-text">{{ data.suggestion || '—' }}</p>
      </section>

      <section v-if="impact">
        <div class="sec-head">
          <span class="sec-title">影响范围估计</span>
          <span class="ink3">一跳拓扑 · 台账联动</span>
        </div>
        <p class="body-text">{{ impact.summary }}</p>
        <div class="imp-block">
          <div class="imp-h">受影响设备 · {{ impact.devices?.length || 0 }}</div>
          <div v-for="d in impact.devices || []" :key="d.deviceId" class="imp-row">
            <span class="strong">{{ d.deviceCode }}</span>
            <span class="ink3">{{ d.deviceName }} · {{ d.siteName }}</span>
            <span class="spacer tag" :class="d.relation === '故障源设备' ? 'crit' : 'warn'">{{ d.relation }}</span>
          </div>
        </div>
        <div class="imp-block">
          <div class="imp-h">关联链路 · {{ impact.links?.length || 0 }}</div>
          <div v-for="l in impact.links || []" :key="l.linkId" class="imp-row">
            <span class="strong">{{ l.linkCode }}</span>
            <span class="ink3">{{ l.aDeviceCode }} → {{ l.zDeviceCode }}</span>
            <span class="spacer tag" :class="{ done: l.levelCode === 'EXCELLENT' || l.levelCode === 'GOOD', warn: l.levelCode === 'FAIR', crit: l.levelCode === 'POOR' }">
              {{ l.levelLabel }}{{ l.score != null ? ' ' + l.score : '' }}
            </span>
          </div>
          <div v-if="!(impact.links || []).length" class="ink3 imp-none">该设备暂无直连链路</div>
        </div>
        <div class="imp-block">
          <div class="imp-h">受影响业务通道 · {{ impact.channels?.length || 0 }}</div>
          <div v-for="c in impact.channels || []" :key="c.channelId" class="imp-row">
            <span class="strong">{{ c.channelNo }}</span>
            <span class="ink3">{{ c.channelName }}</span>
            <span class="spacer tag" :class="c.importance === 'CRITICAL' ? 'crit' : (c.importance === 'MAJOR' ? 'warn' : '')">
              {{ c.importance === 'CRITICAL' ? '关键' : (c.importance === 'MAJOR' ? '重要' : '一般') }} · {{ c.status === 'INTERRUPTED' ? '中断' : (c.status === 'DEGRADED' ? '劣化' : '正常') }}
            </span>
          </div>
          <div v-if="!(impact.channels || []).length" class="ink3 imp-none">未关联到业务通道</div>
        </div>
      </section>
      <section v-else-if="impactError">
        <div class="sec-head">
          <span class="sec-title">影响范围估计</span>
        </div>
        <p class="ink3" style="font-size: 12.5px">影响范围暂不可用：{{ impactError }}</p>
      </section>

      <section>
        <div class="sec-head">
          <span class="sec-title">证据</span>
          <span class="ink3">共 {{ evidence.length }} 条</span>
        </div>
        <div class="col" style="gap: 8px">
          <div v-for="(item, i) in evidence" :key="i" class="lg lg--thin evi">
            <div class="lg-in evi-in">
              <span class="evi-n num">{{ String(i + 1).padStart(2, '0') }}</span>
              <span class="evi-t">{{ evidenceText(item) }}</span>
            </div>
          </div>
          <div v-if="!evidence.length" class="lg lg--thin evi">
            <div class="lg-in evi-in">
              <span class="evi-n">—</span>
              <span class="evi-t dim">
                {{ data.degraded ? '降级模式下未返回证据条目' : '本次未返回证据条目' }}
              </span>
            </div>
          </div>
        </div>
      </section>
    </template>

    <EmptyState v-else text="没有可展示的根因结果" icon="ai" />

    <template #foot>
      <span class="ink3">根因建议由模型给出，采纳与处置由值班员决定</span>
      <span class="spacer" />
      <button class="btn btn--sm" type="button" :disabled="!props.alarm" @click="emit('ask-ai')">
        <AppIcon name="ai" :size="14" />问 AI
      </button>
      <button class="btn btn--ghost btn--sm" type="button" @click="open = false">关闭</button>
    </template>
  </BaseDrawer>
</template>

<style scoped>
.sk { display: flex; flex-direction: column; gap: 12px; padding-top: 2px; }
.chips { display: flex; align-items: center; gap: 8px; }
.notice {
  display: flex; align-items: flex-start; gap: 8px;
  padding: 10px 12px; border-radius: var(--r-md);
  background: rgba(255, 159, 10, 0.12); border: 1px solid rgba(255, 159, 10, 0.28);
  color: #ffc978; font-size: 12.5px; line-height: 1.55;
}
.err-card {
  display: flex; align-items: flex-start; gap: 10px;
  padding: 14px; border-radius: var(--r-md);
  background: rgba(255, 69, 58, 0.12); border: 1px solid rgba(255, 69, 58, 0.3);
  color: #ffb3ad;
}
.sec-head { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.sec-head .num { margin-left: auto; font-size: 13px; }
.sec-title { font-size: 11.5px; font-weight: 600; letter-spacing: 0.06em; color: var(--ink3); }
section > .sec-title { display: block; margin-bottom: 8px; }
.conf-track {
  height: 6px; border-radius: 999px; overflow: hidden;
  background: rgba(255, 255, 255, 0.08); border: 1px solid rgba(255, 255, 255, 0.06);
}
.conf-track i {
  display: block; height: 100%; border-radius: 999px; background: var(--blue);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.35);
}
.conf-track.is-off { background: rgba(255, 255, 255, 0.04); }
.block { padding: 12px 14px; flex: 0 0 auto; }
.rc-no { margin-top: 2px; font-size: 16px; font-weight: 650; color: var(--ink); letter-spacing: 0.01em; }
.rc-dev { margin-top: 3px; font-size: 12.5px; color: var(--ink3); }
.body-text { font-size: 13.5px; line-height: 1.72; color: var(--ink2); white-space: pre-wrap; word-break: break-word; }
.evi { padding: 10px 12px; flex: 0 0 auto; }
.evi-in { display: flex; align-items: flex-start; gap: 10px; }
.evi-n { flex: 0 0 18px; font-size: 11px; line-height: 1.7; color: var(--blue-ink); letter-spacing: 0.04em; }
.evi-t { font-size: 13px; line-height: 1.65; color: var(--ink2); word-break: break-word; }
.imp-block { margin-top: 10px; padding: 10px 12px; border-radius: var(--r-md); border: 1px solid var(--edge-soft); background: rgba(255, 255, 255, .03); display: flex; flex-direction: column; gap: 7px; }
.imp-h { font-size: 12px; font-weight: 600; color: var(--ink2); }
.imp-row { display: flex; align-items: center; gap: 8px; font-size: 12.5px; min-width: 0; }
.imp-row .ink3 { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.imp-row .tag { white-space: nowrap; flex: 0 0 auto; }
.imp-none { font-size: 12px; }
</style>
