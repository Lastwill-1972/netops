<script setup>
import { nextTick, ref, watch } from 'vue'
import { aiApi } from '@/api/endpoints'
import { aiDrawer } from '@/composables/useAiDrawer'
import { toast } from '@/composables/useToast'
import AppIcon from './AppIcon.vue'
import BaseDrawer from './BaseDrawer.vue'

const open = ref(false)
const question = ref('')
const asking = ref(false)
const history = ref([])
const bodyRef = ref(null)

watch(() => aiDrawer.open, (v) => {
  open.value = v
  if (v && aiDrawer.question) question.value = aiDrawer.question
})
watch(open, (v) => { aiDrawer.open = v })

async function ask(text) {
  const q = (text ?? question.value).trim()
  if (!q) return
  if (q.length > 500) return toast.err('问题最多 500 字')
  // 先把最近 8 条旧消息整理成 history 带给后端：规程检索不到转通用对话时，模型能接上上下文
  const prior = history.value
    .slice(-8)
    .map((m) => ({
      role: m.role === 'user' ? 'user' : 'assistant',
      content: m.role === 'user' ? m.text : (m.answer || ''),
    }))
    .filter((m) => m.content)
  asking.value = true
  history.value.push({ role: 'user', text: q })
  question.value = ''
  await scrollDown()
  try {
    const resp = await aiApi.ask(q, prior)
    history.value.push({ role: 'ai', q, review: '', ...resp })
  } catch (e) {
    history.value.push({ role: 'ai', q, review: '', answer: e.message, sources: [], hit: false, mode: 'offline', degraded: true, confidence: 0 })
  } finally {
    asking.value = false
    await scrollDown()
  }
}

async function scrollDown() {
  await nextTick()
  if (bodyRef.value) bodyRef.value.scrollTop = bodyRef.value.scrollHeight
}

const SUGGESTIONS = [
  '链路中断一般先查哪几段？',
  '交流失电的处置顺序',
  '同一条告警反复上送怎么判重',
  '用大白话解释一下什么是 SDH',
]

const MODE_LABEL = {
  llm: '规程问答',
  chat: '通用对话',
  mock: '原文摘录',
  rule: '未命中',
  offline: '离线',
  guard: '安全拦截',
}
function modeLabel(mode) {
  return MODE_LABEL[mode] || mode || ''
}
function badgeText(m) {
  if (m.mode === 'guard') return '安全拦截'
  if (m.mode === 'chat') return '通用对话'
  if (m.hit) return '命中知识库'
  return m.degraded ? '降级回答' : '未命中'
}
function confLabel(c) {
  const n = Number(c || 0)
  if (n >= 0.75) return '高'
  if (n >= 0.5) return '中'
  return '低'
}
function confClass(c) {
  const n = Number(c || 0)
  if (n >= 0.75) return 'done'
  if (n >= 0.5) return 'work'
  return 'warn'
}
async function review(m, verdict) {
  if (m.review) return
  try {
    await aiApi.feedback(m.q || '', verdict, m.mode || '')
    m.review = verdict
    toast.ok('已记录人工审核意见')
  } catch (e) {
    toast.err(e)
  }
}

function reset() {
  history.value = []
}
</script>

<template>
  <BaseDrawer v-model:open="open" title="智能问答" subtitle="规程问答（带出处与置信提示）· 通用助手对话 · 人工审核" wide>
    <div ref="bodyRef" class="col" style="gap: 12px">
      <div v-if="!history.length" class="lg lg--thin" style="padding: 14px">
        <div class="ink3" style="font-size: 12px; margin-bottom: 8px">可以这样问（规程问题会标出处，其他问题直接聊）</div>
        <div class="col" style="gap: 8px">
          <button v-for="s in SUGGESTIONS" :key="s" class="chip" type="button" style="justify-content: flex-start" @click="ask(s)">{{ s }}</button>
        </div>
      </div>

      <div v-if="history.length" class="row" style="justify-content: flex-end">
        <button class="btn btn--ghost btn--sm" type="button" :disabled="asking" @click="reset">清空对话</button>
      </div>

      <div v-for="(m, i) in history" :key="i" class="col" style="gap: 8px">
        <div v-if="m.role === 'user'" class="lg lg--thin" style="padding: 10px 14px; align-self: flex-end; max-width: 86%">
          <span style="font-size: 13.5px">{{ m.text }}</span>
        </div>
        <div v-else class="lg" style="padding: 12px 14px">
          <div style="font-size: 13.5px; line-height: 1.7; white-space: pre-wrap">{{ m.answer }}</div>
          <div v-if="m.sources && m.sources.length" class="col" style="gap: 6px; margin-top: 10px">
            <div class="ink3" style="font-size: 11.5px">出处</div>
            <div v-for="s in m.sources" :key="s.id" class="lg lg--thin" style="padding: 8px 10px; font-size: 12.5px">
              <div class="strong">{{ s.doc }} · {{ s.clause }}</div>
              <div class="ink3" style="margin-top: 3px">{{ s.text }}</div>
            </div>
          </div>
          <div class="row" style="gap: 6px; margin-top: 10px; flex-wrap: wrap">
            <span class="tag" :class="m.mode === 'guard' ? 'crit' : (m.hit || m.mode === 'chat' ? 'done' : 'warn')">{{ badgeText(m) }}</span>
            <span v-if="m.mode && m.mode !== 'chat' && m.mode !== 'guard'" class="tag">{{ modeLabel(m.mode) }}</span>
            <span v-if="m.degraded && m.mode !== 'offline'" class="tag crit">降级回答</span>
            <span v-if="m.confidence != null && m.mode !== 'offline'" class="tag" :class="confClass(m.confidence)" title="按检索得分/回答模式估算，仅供参考">
              置信 {{ confLabel(m.confidence) }} · {{ Math.round(Number(m.confidence || 0) * 100) }}%
            </span>
          </div>
          <div v-if="m.mode !== 'offline'" class="row" style="gap: 8px; margin-top: 8px; flex-wrap: wrap">
            <span class="ink3" style="font-size: 11.5px">人工审核：</span>
            <button class="btn btn--ghost btn--sm" type="button" :disabled="!!m.review" @click="review(m, 'adopt')">采纳</button>
            <button class="btn btn--ghost btn--sm" type="button" :disabled="!!m.review" @click="review(m, 'doubt')">存疑</button>
            <span v-if="m.review" class="ink3" style="font-size: 11.5px">已记录：{{ m.review === 'adopt' ? '采纳' : '存疑' }}</span>
            <span class="ink3" style="font-size: 11.5px; margin-left: auto">模型输出仅作辅助决策</span>
          </div>
        </div>
      </div>

      <div v-if="asking" class="ink3" style="font-size: 12.5px">正在思考…</div>
    </div>

    <template #foot>
      <input v-model="question" class="field" placeholder="问规程或随意聊聊，回车发送（≤500 字）" @keyup.enter="ask()" />
      <button class="btn btn--primary" type="button" :disabled="asking" @click="ask()">
        <AppIcon name="ai" :size="16" />提问
      </button>
    </template>
  </BaseDrawer>
</template>