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
  asking.value = true
  history.value.push({ role: 'user', text: q })
  question.value = ''
  await scrollDown()
  try {
    const resp = await aiApi.ask(q)
    history.value.push({ role: 'ai', ...resp })
  } catch (e) {
    history.value.push({ role: 'ai', answer: e.message, sources: [], hit: false, degraded: true })
  } finally {
    asking.value = false
    await scrollDown()
  }
}

async function scrollDown() {
  await nextTick()
  if (bodyRef.value) bodyRef.value.scrollTop = bodyRef.value.scrollHeight
}

const SUGGESTIONS = ['链路中断一般先查哪几段？', '交流失电的处置顺序', '同一条告警反复上送怎么判重']

function reset() {
  history.value = []
}
</script>

<template>
  <BaseDrawer v-model:open="open" title="智能问答" subtitle="基于规程库检索，命中会给出条款出处" wide>
    <div ref="bodyRef" class="col" style="gap: 12px">
      <div v-if="!history.length" class="lg lg--thin" style="padding: 14px">
        <div class="ink3" style="font-size: 12px; margin-bottom: 8px">可以这样问</div>
        <div class="col" style="gap: 8px">
          <button v-for="s in SUGGESTIONS" :key="s" class="chip" type="button" style="justify-content: flex-start" @click="ask(s)">{{ s }}</button>
        </div>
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
          <div class="row" style="gap: 6px; margin-top: 10px">
            <span class="tag" :class="m.hit ? 'done' : 'warn'">{{ m.hit ? '命中知识库' : '未命中' }}</span>
            <span v-if="m.mode" class="tag">{{ m.mode }}</span>
            <span v-if="m.degraded" class="tag crit">降级回答</span>
          </div>
        </div>
      </div>

      <div v-if="asking" class="ink3" style="font-size: 12.5px">正在检索规程库…</div>
    </div>

    <template #foot>
      <input v-model="question" class="field" placeholder="问点什么，回车发送（≤500 字）" @keyup.enter="ask()" />
      <button class="btn btn--primary" type="button" :disabled="asking" @click="ask()">
        <AppIcon name="ai" :size="16" />提问
      </button>
    </template>
  </BaseDrawer>
</template>
