// utils/format.js — 时间、级别、状态的口径都在这一处，页面别再各写一份

/** 后端 LocalDateTime 序列化成 2026-12-07T18:15:56 或 2026-12-07 18:15:56，统一显示成 12-07 18:15 */
export function fmtTime(value, withYear = false) {
  if (!value) return '—'
  const s = String(value).replace('T', ' ')
  const [d, t = ''] = s.split(' ')
  const [y, m, day] = d.split('-')
  const hm = t.slice(0, 5)
  return withYear ? `${y}-${m}-${day} ${hm}` : `${m}-${day} ${hm}`
}

export function fmtDate(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 10)
}

/** 距现在多久：列表里的「3 分钟前 / 2 小时前 / 3 天前」 */
export function fromNow(value) {
  if (!value) return '—'
  const ts = new Date(String(value).replace(' ', 'T')).getTime()
  if (Number.isNaN(ts)) return '—'
  const diff = Date.now() - ts
  if (diff < 0) return '待发生'
  const min = Math.floor(diff / 60000)
  if (min < 1) return '刚刚'
  if (min < 60) return min + ' 分钟前'
  const h = Math.floor(min / 60)
  if (h < 24) return h + ' 小时前'
  return Math.floor(h / 24) + ' 天前'
}

export const ALARM_STATUS = { NEW: '待处理', TICKETED: '已建单', IGNORED: '已忽略' }
export const TICKET_STATUS = { PENDING_DISPATCH: '待派单', PROCESSING: '处理中', PENDING_ACCEPT: '待验收', CLOSED: '已关闭' }
export const LEVEL_LABEL = { CRITICAL: '紧急', MAJOR: '重要', MINOR: '次要', WARNING: '提示', INFO: '提示' }
export const LEVEL_ORDER = ['CRITICAL', 'MAJOR', 'MINOR', 'WARNING']

export const statusText = (s, kind = 'ticket') => (kind === 'alarm' ? ALARM_STATUS : TICKET_STATUS)[s] || s || '—'
export const levelText = (l) => LEVEL_LABEL[l] || l || '—'

/** 截止时间是否已经越过（工单列表里的「剩余 1.2 小时 / 超时 41 分」） */
export function deadlineText(value) {
  if (!value) return '—'
  const ts = new Date(String(value).replace(' ', 'T')).getTime()
  if (Number.isNaN(ts)) return '—'
  const diff = ts - Date.now()
  const abs = Math.abs(diff)
  const min = Math.round(abs / 60000)
  const text = min < 60 ? min + ' 分钟' : (min / 60).toFixed(1) + ' 小时'
  return diff >= 0 ? '剩余 ' + text : '超时 ' + text
}

export const isOverdue = (value) => !!value && new Date(String(value).replace(' ', 'T')).getTime() < Date.now()
