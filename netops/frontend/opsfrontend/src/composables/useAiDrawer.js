// composables/useAiDrawer.js — AI 助手抽屉的全局开关，页面里 openAi('AL2026…') 就能带着问题打开
import { reactive } from 'vue'

export const aiDrawer = reactive({ open: false, question: '', context: null })

export function openAi(question = '', context = null) {
  aiDrawer.question = question
  aiDrawer.context = context
  aiDrawer.open = true
}
