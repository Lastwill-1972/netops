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
  <div class="lg kpi-card">
    <div class="lg-in kpi-content">
      <div class="kpi-label">
        {{ label }}
        <i v-if="dot" class="kpi-dot" :style="{ background: dot }" />
      </div>
      <div class="kpi-value">{{ value }}<span v-if="unit" class="unit">{{ unit }}</span></div>
      <div class="kpi-desc">{{ desc }}</div>
    </div>
  </div>
</template>

<style scoped>
.kpi-content { display: flex; flex: 1; min-width: 0; flex-direction: column; justify-content: space-between; gap: 12px; padding: 22px 24px; }
.unit { font-size: 13px; font-weight: 500; color: var(--ink2); margin-left: 4px; }
@media (max-width: 600px) {
  .kpi-content { padding: 16px 15px; gap: 9px; }
}
</style>
