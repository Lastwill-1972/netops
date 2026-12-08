<script setup>
defineProps({
  title: { type: String, required: true },
  meta: { type: String, default: '' },
})
</script>

<template>
  <div class="page-head">
    <div>
      <h1 class="h1">{{ title }}</h1>
    </div>
    <div class="meta">
      <slot name="meta">{{ meta }}</slot>
    </div>
    <div class="row" style="gap: 8px"><slot name="actions" /></div>
  </div>
</template>
