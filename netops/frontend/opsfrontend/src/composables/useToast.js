// composables/useToast.js — 全局轻提示，挂在 App.vue 的 ToastHost 上
import { reactive } from 'vue'

export const toasts = reactive([])
let seq = 0

function push(type, msg, ms = 2600) {
  const id = ++seq
  toasts.push({ id, type, msg })
  setTimeout(() => {
    const i = toasts.findIndex((t) => t.id === id)
    if (i > -1) toasts.splice(i, 1)
  }, ms)
}

export const toast = {
  ok: (m) => push('ok', m),
  err: (e) => push('err', typeof e === 'string' ? e : e?.message || '操作失败'),
  info: (m) => push('', m, 2000),
}
