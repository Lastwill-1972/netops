// router/index.js — 路由与两道守卫：先登录、再权限
import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const routes = [
  { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue'), meta: { public: true, title: '登录' } },
  {
    path: '/',
    component: () => import('@/layouts/AppShell.vue'),
    children: [
      { path: '', redirect: '/dashboard' },
      { path: 'dashboard', name: 'dashboard', component: () => import('@/views/DashboardView.vue'), meta: { title: '用户主页' } },
      { path: 'alarms', name: 'alarms', component: () => import('@/views/AlarmsView.vue'), meta: { title: '告警监控', perm: 'alarm:view' } },
      { path: 'monitor', name: 'monitor', component: () => import('@/views/MonitorView.vue'), meta: { title: '监测中心', perm: 'alarm:view' } },
      { path: 'topology', name: 'topology', component: () => import('@/views/TopologyView.vue'), meta: { title: '网络拓扑', perm: 'device:view' } },
      { path: 'inspections', name: 'inspections', component: () => import('@/views/InspectionView.vue'), meta: { title: '巡检计划', perm: 'alarm:view' } },
      { path: 'knowledge', name: 'knowledge', component: () => import('@/views/KnowledgeView.vue'), meta: { title: '知识库', perm: 'dict:manage' } },
      { path: 'tickets', name: 'tickets', component: () => import('@/views/TicketsView.vue'), meta: { title: '工单管理', perm: 'ticket:view' } },
      { path: 'assets', name: 'assets', component: () => import('@/views/AssetsView.vue'), meta: { title: '站点与设备', perm: 'site:view' } },
      { path: 'reports', name: 'reports', component: () => import('@/views/ReportsView.vue'), meta: { title: '统计报表', perm: 'stat:view' } },
      { path: 'logs', name: 'logs', component: () => import('@/views/LogsView.vue'), meta: { title: '操作日志', perm: 'user:manage' } },
      { path: 'system', name: 'system', component: () => import('@/views/SystemView.vue'), meta: { title: '系统管理', perm: 'user:manage' } },
    ],
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.meta.public) {
    return auth.isLogged && to.name === 'login' ? { name: 'dashboard' } : true
  }
  if (!auth.isLogged) return { name: 'login', query: { redirect: to.fullPath } }
  if (!auth.user) {
    try { await auth.fetchMe() } catch { auth.logout(); return { name: 'login' } }
  }
  if (to.meta.perm && !auth.hasPerm(to.meta.perm)) {
    return { name: 'dashboard', query: { denied: to.meta.title } }
  }
  return true
})

router.afterEach((to) => {
  document.title = (to.meta.title ? to.meta.title + ' · ' : '') + '电力通信网运维'
})

export default router
