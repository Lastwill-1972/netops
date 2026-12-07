<script setup>
defineProps({
  title: { type: String, required: true },
  sub: { type: String, default: '' },
  meta: { type: String, default: '' },
})
</script>

<template>
  <div class="page-head">
    <div>
      <h1 class="h1">{{ title }}</h1>
      <p v-if="sub" class="sub" style="margin-top: 6px">{{ sub }}</p>
    </div>
    <div class="meta">
      <slot name="meta">{{ meta }}</slot>
    </div>
    <div class="row" style="gap: 8px"><slot name="actions" /></div>
  </div>
</template>
