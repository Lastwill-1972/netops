<script setup>
import AppIcon from './AppIcon.vue'
defineProps({ text: { type: String, default: '暂无数据' }, icon: { type: String, default: 'log' } })
</script>

<template>
  <div class="empty">
    <div class="ico"><AppIcon :name="icon" :size="20" /></div>
    <div>{{ text }}</div>
    <slot />
  </div>
</template>
