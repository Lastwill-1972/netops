<script setup>
import { computed } from 'vue'

const props = defineProps({ level: { type: String, default: '' }, text: { type: String, default: '' } })

const MAP = {
  CRITICAL: { label: '紧急', cls: 'l-crit' },
  MAJOR: { label: '重要', cls: 'l-major' },
  MINOR: { label: '次要', cls: 'l-minor' },
  WARNING: { label: '提示', cls: 'l-info' },
  INFO: { label: '提示', cls: 'l-info' },
}
const meta = computed(() => MAP[props.level] || { label: props.level || '—', cls: 'l-info' })
</script>

<template>
  <span class="lvl" :class="meta.cls"><i />{{ text || meta.label }}</span>
</template>
