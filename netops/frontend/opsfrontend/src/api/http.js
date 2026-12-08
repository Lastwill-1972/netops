// http.js — 唯一出口：拼 URL、带 token、拆 Result、统一错误
const BASE = import.meta.env.VITE_API_BASE || ''
const TOKEN_KEY = 'ops.token'

export class ApiError extends Error {
  constructor(code, message) {
    super(message || '请求失败')
    this.name = 'ApiError'
    this.code = code
  }
}

let unauthorizedHandler = null
/** 401 时由 auth store 注册的登出回调，避免 http ← store 循环依赖 */
export function setUnauthorizedHandler(fn) { unauthorizedHandler = fn }

export function getToken() { return localStorage.getItem(TOKEN_KEY) || '' }
export function setToken(t) {
  if (t) localStorage.setItem(TOKEN_KEY, t)
  else localStorage.removeItem(TOKEN_KEY)
}

function friendlyHttpMessage(status, serverMessage = '') {
  const message = String(serverMessage || '').trim()
  const looksTechnical = /\b(exception|stack trace|sqlstate|invalid cors request|http\s*\d{3}|internal server error)\b|\bat\s+[\w.$]+\(/i.test(message)
  if (message && !looksTechnical) return message
  const fallback = {
    400: '提交内容有误，请检查后重试。',
    403: '当前账号没有执行此操作的权限。',
    404: '没有找到相关内容，可能已被删除或更新。',
    409: '数据已发生变化，请刷新页面后重试。',
    413: '提交内容过大，请精简后重试。',
    429: '操作太频繁，请稍后再试。',
  }
  if (fallback[status]) return fallback[status]
  if (status >= 500) return '服务暂时开了小差，请稍后重试。'
  return '操作未能完成，请检查后重试。'
}

function withQuery(path, query) {
  if (!query) return path
  const qs = Object.entries(query)
    .filter(([, v]) => v !== undefined && v !== null && v !== '')
    .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`)
    .join('&')
  return qs ? `${path}${path.includes('?') ? '&' : '?'}${qs}` : path
}

export async function request(path, { method = 'GET', body, query } = {}) {
  const token = getToken()
  let res
  try {
    res = await fetch(BASE + withQuery(path, query), {
      method,
      headers: {
        ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: 'Bearer ' + token } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    })
  } catch (e) {
    throw new ApiError(-1, '暂时无法连接服务，请检查网络后重试。')
  }

  const text = await res.text()
  let json = null
  try { json = text ? JSON.parse(text) : null } catch { /* 非 JSON，下面按状态码报错 */ }

  if (res.status === 401 || (json && json.code === 401)) {
    unauthorizedHandler?.()
    throw new ApiError(401, (json && json.msg) || '登录已过期，请重新登录')
  }
  if (!res.ok || !json || json.code !== 0) {
    const status = (json && json.code) || res.status
    throw new ApiError(status, friendlyHttpMessage(res.status, json && json.msg))
  }
  return json.data
}

export const get = (path, query) => request(path, { query })
export const post = (path, body) => request(path, { method: 'POST', body: body ?? {} })
export const put = (path, body) => request(path, { method: 'PUT', body: body ?? {} })
export const del = (path) => request(path, { method: 'DELETE' })

/** 导出 xlsx：拿 blob 存盘 */
export async function download(path, query, fallbackName) {
  const token = getToken()
  const res = await fetch(BASE + withQuery(path, query), { headers: token ? { Authorization: 'Bearer ' + token } : {} })
  if (!res.ok) throw new ApiError(res.status, friendlyHttpMessage(res.status))
  const blob = await res.blob()
  const cd = res.headers.get('Content-Disposition') || ''
  // RFC 5987：filename*=UTF-8''%E8%BF%90... 优先，filename="ascii" 兜底（后端两个都给）
  const star = /filename\*\s*=\s*UTF-8''([^;]+)/i.exec(cd)
  const plain = /filename\s*=\s*"?([^";]+)"?/i.exec(cd)
  let raw = (star && star[1]) || (plain && plain[1]) || fallbackName || 'export.xlsx'
  let name = raw.trim()
  try { name = decodeURIComponent(name) } catch (e) { /* 原样使用 */ }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  setTimeout(() => URL.revokeObjectURL(url), 2000)
  return name
}
