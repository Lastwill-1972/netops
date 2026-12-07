// endpoints.js — 后端契约的唯一镜像。改接口只动这一份。
import { get, post, put, del, download } from './http'

export const authApi = {
  captcha: () => get('/api/captcha'),
  login: (body) => post('/api/auth/login', body),
  register: (body) => post('/api/auth/register', body),
  me: () => get('/api/auth/me'),
}

export const alarmApi = {
  page: (q) => get('/api/alarms', q),
  detail: (id) => get('/api/alarms/' + id),
  confirm: (id) => post('/api/alarms/' + id + '/confirm'),
  rca: (id) => post('/api/alarms/' + id + '/rca'),
}

export const ticketApi = {
  page: (q) => get('/api/tickets', q),
  detail: (id) => get('/api/tickets/' + id),
  dispatch: (id, body) => post('/api/tickets/' + id + '/dispatch', body),
  submit: (id, body) => post('/api/tickets/' + id + '/submit', body),
  accept: (id, body) => post('/api/tickets/' + id + '/accept', body),
  reject: (id, body) => post('/api/tickets/' + id + '/reject', body),
}

export const siteApi = {
  page: (q) => get('/api/sites', q),
  all: () => get('/api/sites/all'),
  create: (body) => post('/api/sites', body),
  update: (id, body) => put('/api/sites/' + id, body),
  remove: (id) => del('/api/sites/' + id),
}

export const deviceApi = {
  page: (q) => get('/api/devices', q),
  create: (body) => post('/api/devices', body),
  update: (id, body) => put('/api/devices/' + id, body),
  remove: (id) => del('/api/devices/' + id),
  importTemplate: () => get('/api/devices/import-template'),
  importFile: async (file) => {
    const { getToken } = await import('./http')
    const fd = new FormData()
    fd.append('file', file)
    const res = await fetch((import.meta.env.VITE_API_BASE || '') + '/api/devices/import', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + getToken() },
      body: fd,
    })
    const json = await res.json()
    if (!res.ok || json.code !== 0) throw new Error(json.msg || '导入失败')
    return json.data
  },
}

export const statsApi = {
  overview: (days = 30) => get('/api/stats/overview', { days }),
  faultCauses: (days = 30) => get('/api/stats/fault-causes', { days }),
  teams: (days = 30) => get('/api/stats/teams', { days }),
  trend: (days = 14) => get('/api/stats/trend', { days }),
  exportExcel: (days = 30) => download('/api/stats/export', { days }, 'ops-stats-' + days + 'd.xlsx'),
}

export const metaApi = {
  dicts: (type) => get('/api/meta/dicts/' + type),
  transitions: (fromStatus) => get('/api/meta/ticket-transitions/' + fromStatus),
  stats: () => get('/api/meta/stats'),
}

export const logApi = {
  page: (q) => get('/api/op-logs', q),
}

export const aiApi = {
  ask: (question) => post('/api/ai/ask', { question }),
}
