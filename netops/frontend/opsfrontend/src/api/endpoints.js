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
  impact: (id) => get('/api/alarms/' + id + '/impact'),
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

// 账号维护（需 user:manage）；options 是人员目录，凡能看工单的账号都可取
export const userApi = {
  page: (q) => get('/api/users', q),
  options: (q) => get('/api/users/options', q),
  create: (body) => post('/api/users', body),
  update: (id, body) => put('/api/users/' + id, body),
  resetPassword: (id, body) => post('/api/users/' + id + '/password', body),
  remove: (id) => del('/api/users/' + id),
}

// 班组维护（需 user:manage）；options 是班组下拉目录
export const teamApi = {
  list: () => get('/api/teams'),
  options: () => get('/api/teams/options'),
  create: (body) => post('/api/teams', body),
  update: (id, body) => put('/api/teams/' + id, body),
  remove: (id) => del('/api/teams/' + id),
}

// 字典后台维护（读写 /api/dicts 需 dict:manage；业务读字典仍走 metaApi.dicts）
export const dictApi = {
  list: (q) => get('/api/dicts', q),
  types: () => get('/api/dicts/types'),
  create: (body) => post('/api/dicts', body),
  update: (id, body) => put('/api/dicts/' + id, body),
  remove: (id) => del('/api/dicts/' + id),
}

export const aiApi = {
  ask: (question, history = []) => post('/api/ai/ask', { question, history }),
  feedback: (question, verdict, mode) => post('/api/ai/feedback', { question, verdict, mode }),
  inspectionSummary: (hours = 24) => post('/api/ai/inspection-summary?hours=' + hours),
}

// 巡检计划：读取需 alarm:view，新增/修改/删除需 alarm:confirm
export const inspectionApi = {
  list: () => get('/api/inspections'),
  create: (body) => post('/api/inspections', body),
  update: (id, body) => put('/api/inspections/' + id, body),
  remove: (id) => del('/api/inspections/' + id),
  records: (planId) => get('/api/inspections/records', planId ? { planId } : undefined),
  execute: (id, body) => post('/api/inspections/' + id + '/execute', body),
}

// 业务通道台账：读取需 device:view，维护需 device:edit
export const channelApi = {
  list: () => get('/api/channels'),
  create: (body) => post('/api/channels', body),
  update: (id, body) => put('/api/channels/' + id, body),
  remove: (id) => del('/api/channels/' + id),
}

// 知识库管理：全部需 dict:manage（管理员）
export const kbApi = {
  list: () => get('/api/kb/documents'),
  detail: (name) => get('/api/kb/documents/' + encodeURIComponent(name)),
  save: (name, content) => put('/api/kb/documents/' + encodeURIComponent(name), { content }),
  remove: (name) => del('/api/kb/documents/' + encodeURIComponent(name)),
}

// 监测中心与拓扑：指标时序、阈值规则、链路质量、拓扑节点
export const metricApi = {
  overview: (hours = 24) => get('/api/metrics/overview', { hours }),
  latest: (hours = 24) => get('/api/metrics/latest', { hours }),
  series: (deviceId, metricCode, hours = 24) => get('/api/metrics/series', { deviceId, metricCode, hours }),
  rules: () => get('/api/metrics/rules'),
  linkQuality: () => get('/api/metrics/link-quality'),
  topology: () => get('/api/topology'),
}
