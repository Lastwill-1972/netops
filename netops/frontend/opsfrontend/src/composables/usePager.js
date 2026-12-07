// composables/usePager.js — 分页三件套，页面只关心 loader
import { computed, ref } from 'vue'

export function usePager(loader, options = {}) {
  const page = ref(1)
  const size = ref(options.size || 10)
  const total = ref(0)
  const rows = ref([])
  const loading = ref(false)

  const pages = computed(() => Math.max(1, Math.ceil(total.value / size.value)))

  async function load(params = {}) {
    loading.value = true
    try {
      const data = await loader({ page: page.value, size: size.value, ...params })
      rows.value = data?.list || []
      total.value = data?.total || 0
      return data
    } finally {
      loading.value = false
    }
  }

  function go(next) {
    page.value = Math.min(Math.max(1, next), pages.value)
    return load()
  }

  function reset(params) {
    page.value = 1
    return load(params)
  }

  return { page, size, total, rows, loading, pages, load, go, reset }
}
