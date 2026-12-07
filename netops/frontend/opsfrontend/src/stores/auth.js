// stores/auth.js — token、当前用户、权限判断都在这里
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { authApi } from '@/api/endpoints'
import { getToken, setToken } from '@/api/http'

const USER_KEY = 'ops.user'

function readUser() {
  try { return JSON.parse(localStorage.getItem(USER_KEY) || 'null') } catch { return null }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref(getToken())
  const user = ref(readUser())
  const perms = computed(() => user.value?.perms || [])
  const isLogged = computed(() => !!token.value)
  const displayName = computed(() => user.value?.realName || user.value?.username || '')

  function persist(u) {
    user.value = u
    if (u) localStorage.setItem(USER_KEY, JSON.stringify(u))
    else localStorage.removeItem(USER_KEY)
  }

  async function login({ username, password, captchaKey, captchaCode }) {
    const resp = await authApi.login({ username, password, captchaKey, captchaCode })
    setToken(resp.token)
    token.value = resp.token
    persist({ ...resp, ...(await authApi.me()) })
    return resp
  }

  async function register(payload) {
    return authApi.register(payload)
  }

  async function fetchMe() {
    const me = await authApi.me()
    persist({ ...(user.value || {}), ...me })
    return me
  }

  function logout() {
    setToken('')
    token.value = ''
    persist(null)
  }

  function hasPerm(code) {
    if (!code) return true
    return perms.value.includes(code)
  }
  function hasAny(codes) {
    if (!codes || !codes.length) return true
    return codes.some((c) => perms.value.includes(c))
  }

  return { token, user, perms, isLogged, displayName, login, register, fetchMe, logout, hasPerm, hasAny, persist }
})
