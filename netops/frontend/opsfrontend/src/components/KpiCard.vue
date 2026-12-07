<script setup>
defineProps({
  label: { type: String, required: true },
  value: { type: [String, Number], default: '—' },
  unit: { type: String, default: '' },
  desc: { type: String, default: '' },
  dot: { type: String, default: '' },
})
</script>

<template>
  <div class="lg lg--float kpi">
    <div class="lg-in kpi">
      <div class="k">
        {{ label }}
        <i v-if="dot" class="dot" :style="{ background: dot }" />
      </div>
      <div class="v">{{ value }}<span v-if="unit" class="unit">{{ unit }}</span></div>
      <div class="d">{{ desc }}</div>
    </div>
  </div>
</template>

<style scoped>
.kpi .lg-in { gap: 6px; display: flex; flex-direction: column; }
.unit { font-size: 13px; font-weight: 500; color: var(--ink2); margin-left: 4px; }
</style>
