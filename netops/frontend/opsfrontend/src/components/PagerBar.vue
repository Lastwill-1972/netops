<script setup>
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  page: { type: Number, required: true },
  pages: { type: Number, required: true },
  total: { type: Number, default: 0 },
  size: { type: Number, default: 10 },
})
const emit = defineEmits(['go'])

const nums = computed(() => {
  const list = []
  const { page, pages } = props
  const push = (n) => { if (n >= 1 && n <= pages && !list.includes(n)) list.push(n) }
  push(1)
  for (let n = page - 1; n <= page + 1; n++) push(n)
  push(pages)
  return list.sort((a, b) => a - b)
})
</script>

<template>
  <div class="pager">
    <span class="dim" style="margin-right: 8px">共 {{ total }} 条</span>
    <a href="javascript:void 0" :aria-disabled="page <= 1" @click="page > 1 && emit('go', page - 1)"><AppIcon name="left" :size="14" /></a>
    <template v-for="(n, i) in nums" :key="n">
      <span v-if="i > 0 && n - nums[i - 1] > 1" class="dim" style="padding: 0 2px">…</span>
      <a href="javascript:void 0" :class="{ on: n === page }" @click="emit('go', n)">{{ n }}</a>
    </template>
    <a href="javascript:void 0" :aria-disabled="page >= pages" @click="page < pages && emit('go', page + 1)"><AppIcon name="right" :size="14" /></a>
  </div>
</template>

<style scoped>
.pager a[aria-disabled='true'] { opacity: .35; pointer-events: none; }
</style>
