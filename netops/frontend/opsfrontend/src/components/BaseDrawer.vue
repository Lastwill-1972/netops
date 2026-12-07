<script setup>
import AppIcon from './AppIcon.vue'

defineProps({
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' },
  wide: { type: Boolean, default: false },
})
const open = defineModel('open', { type: Boolean, default: false })
const emit = defineEmits(['close'])
function close() { open.value = false; emit('close') }
</script>

<template>
  <Teleport to="body">
    <Transition name="fade">
      <div v-if="open">
        <div class="drawer-mask" @click="close" />
        <aside class="lg drawer" :class="{ wide }" role="dialog" aria-modal="true" :aria-label="title">
          <div class="lg-in" style="display: flex; flex-direction: column; height: 100%; min-height: 0">
            <header class="drawer-head">
              <div>
                <div class="h2">{{ title }}</div>
                <div v-if="subtitle" class="ink3 mt6">{{ subtitle }}</div>
              </div>
              <span class="spacer" />
              <button class="btn btn--ghost btn--sm" type="button" aria-label="关闭" @click="close"><AppIcon name="close" :size="16" /></button>
            </header>
            <div class="drawer-body app-scroll"><slot /></div>
            <div v-if="$slots.foot" class="panel-foot"><slot name="foot" /></div>
          </div>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>
