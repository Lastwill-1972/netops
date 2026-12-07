<script setup>
import { computed } from 'vue'

const props = defineProps({ status: { type: String, default: '' }, kind: { type: String, default: 'ticket' } })

const TICKET = {
  PENDING_DISPATCH: { label: '待派单', cls: 'warn' },
  PROCESSING: { label: '处理中', cls: 'work' },
  PENDING_ACCEPT: { label: '待验收', cls: 'work' },
  CLOSED: { label: '已关闭', cls: 'done' },
  CANCELED: { label: '已取消', cls: '' },
}
const ALARM = {
  NEW: { label: '待处理', cls: 'warn' },
  TICKETED: { label: '已建单', cls: 'work' },
  IGNORED: { label: '已忽略', cls: '' },
}
const meta = computed(() => {
  const map = props.kind === 'alarm' ? ALARM : TICKET
  return map[props.status] || { label: props.status || '—', cls: '' }
})
</script>

<template>
  <span class="tag" :class="meta.cls">{{ meta.label }}</span>
</template>
