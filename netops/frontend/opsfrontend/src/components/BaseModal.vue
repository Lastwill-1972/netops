<script setup>
import AppIcon from './AppIcon.vue'

defineProps({
  title: { type: String, default: '' },
  wide: { type: Boolean, default: false },
  variant: { type: String, default: '' },
})
const open = defineModel('open', { type: Boolean, default: false })
const emit = defineEmits(['close'])
function close() { open.value = false; emit('close') }
</script>

<template>
  <Teleport to="body">
    <Transition name="fade">
      <div v-if="open" class="mask" @click.self="close" @keydown.esc="close">
        <div class="lg modal" :class="[{ wide }, variant && `modal--${variant}`]" role="dialog" aria-modal="true" :aria-label="title">
          <div class="lg-in" style="display: flex; flex-direction: column; max-height: inherit">
            <div class="modal-head">
              <div class="h2">{{ title }}</div>
              <button class="btn btn--ghost btn--sm" type="button" aria-label="关闭" @click="close"><AppIcon name="close" :size="16" /></button>
            </div>
            <div class="modal-body app-scroll"><slot /></div>
            <div class="modal-foot"><slot name="foot" /></div>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>
