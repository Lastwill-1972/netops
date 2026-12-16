// composables/useDict.js — 字典按类型缓存，页面里 useDict('alarm_level')
import { ref } from 'vue'
import { metaApi } from '@/api/endpoints'

const cache = new Map()

/** 后台改了字典后调用：清空内存缓存，各页面下次读字典会重新请求 /api/meta/dicts */
export function clearDictCache() {
  cache.clear()
}

export function useDict(type) {
  const list = ref(cache.get(type) || [])
  const loading = ref(false)

  async function load(force = false) {
    if (!force && cache.has(type)) {
      list.value = cache.get(type)
      return list.value
    }
    loading.value = true
    try {
      const data = await metaApi.dicts(type)
      const sorted = (data || []).slice().sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0))
      cache.set(type, sorted)
      list.value = sorted
      return sorted
    } finally {
      loading.value = false
    }
  }

  const labelOf = (code) => list.value.find((d) => d.dictCode === code)?.dictName || code

  return { list, loading, load, labelOf }
}

/** 字典码转中文的一次性取值（列表里用，避免每行都建一个 useDict） */
export async function dictLabels(type) {
  if (!cache.has(type)) {
    const data = await metaApi.dicts(type)
    cache.set(type, (data || []).slice().sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0)))
  }
  return (code) => cache.get(type).find((d) => d.dictCode === code)?.dictName || code
}
