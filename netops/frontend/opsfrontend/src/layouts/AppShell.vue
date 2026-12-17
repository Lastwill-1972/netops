<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { openAi } from '@/composables/useAiDrawer'
import { toast } from '@/composables/useToast'
import AppIcon from '@/components/AppIcon.vue'
import AiDrawer from '@/components/AiDrawer.vue'
import BaseModal from '@/components/BaseModal.vue'
import { alarmApi, deviceApi, siteApi, ticketApi } from '@/api/endpoints'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const railCollapsed = ref(true)
const profileOpen = ref(false)
const searchTerm = ref('')
const searchOpen = ref(false)
const searchLoading = ref(false)
const searchResults = ref([])
const searchError = ref('')
const searchAnchor = ref(null)
const searchMenuStyle = ref({})
let searchTimer = null
let searchSeq = 0

const NAV = [
  { name: 'dashboard', label: '用户主页', icon: 'dashboard' },
  { name: 'alarms', label: '告警监控', icon: 'alarm', perm: 'alarm:view' },
  { name: 'monitor', label: '监测中心', icon: 'monitor', perm: 'alarm:view' },
  { name: 'topology', label: '网络拓扑', icon: 'topology', perm: 'device:view' },
  { name: 'inspections', label: '巡检计划', icon: 'check', perm: 'alarm:view' },
  { name: 'knowledge', label: '知识库', icon: 'book', perm: 'dict:manage' },
  { name: 'tickets', label: '工单管理', icon: 'ticket', perm: 'ticket:view' },
  { name: 'assets', label: '站点与设备', icon: 'site', perm: 'site:view' },
  { name: 'reports', label: '统计报表', icon: 'chart', perm: 'stat:view' },
  { name: 'logs', label: '操作日志', icon: 'log', perm: 'user:manage' },
  { name: 'system', label: '系统管理', icon: 'settings', perm: 'user:manage' },
]
const navItems = computed(() => NAV.filter((n) => auth.hasPerm(n.perm)))

const now = ref('')
let timer = null
function tick() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  now.value = `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}
onMounted(() => {
  tick()
  timer = setInterval(tick, 20000)
  window.addEventListener('resize', syncSearchMenuPosition)
})
onBeforeUnmount(() => {
  clearInterval(timer)
  clearTimeout(searchTimer)
  window.removeEventListener('resize', syncSearchMenuPosition)
})

const initial = computed(() => (auth.displayName || '值').slice(0, 1))

function logout() {
  auth.logout()
  router.replace({ name: 'login' })
}

function askAI() {
  openAi('')
}

function syncSearchMenuPosition() {
  if (!searchAnchor.value) return
  const rect = searchAnchor.value.getBoundingClientRect()
  searchMenuStyle.value = {
    top: `${rect.bottom + 8}px`,
    left: `${rect.left}px`,
    width: `${rect.width}px`,
  }
}

function showGlobalSearch() {
  searchOpen.value = true
  syncSearchMenuPosition()
}

function onGlobalSearch() {
  clearTimeout(searchTimer)
  const requestSeq = ++searchSeq
  showGlobalSearch()
  searchError.value = ''
  const keyword = searchTerm.value.trim()
  if (keyword.length < 2) {
    searchResults.value = []
    searchLoading.value = false
    return
  }
  searchLoading.value = true
  searchTimer = setTimeout(async () => {
    const jobs = [
      auth.hasPerm('alarm:view') ? alarmApi.page({ alarmNo: keyword, page: 1, size: 3 }) : Promise.resolve(null),
      auth.hasPerm('ticket:view') ? ticketApi.page({ kw: keyword, page: 1, size: 3 }) : Promise.resolve(null),
      auth.hasPerm('site:view') ? siteApi.page({ kw: keyword, page: 1, size: 3 }) : Promise.resolve(null),
      auth.hasPerm('device:view') ? deviceApi.page({ kw: keyword, page: 1, size: 3 }) : Promise.resolve(null),
    ]
    const [alarms, tickets, sites, devices] = await Promise.allSettled(jobs)
    if (requestSeq !== searchSeq) return
    const valueOf = (result) => result.status === 'fulfilled' ? result.value?.list || [] : []
    searchResults.value = [
      ...valueOf(alarms).map((row) => ({ type: '告警', title: row.alarmNo, detail: row.content || `设备 #${row.deviceId}`, to: { name: 'alarms', query: { alarmNo: row.alarmNo } } })),
      ...valueOf(tickets).map((row) => ({ type: '工单', title: row.ticketNo, detail: row.title, to: { name: 'tickets', query: { kw: row.ticketNo } } })),
      ...valueOf(sites).map((row) => ({ type: '站点', title: row.siteName, detail: row.siteCode, to: { name: 'assets', query: { tab: 'site', kw: row.siteCode } } })),
      ...valueOf(devices).map((row) => ({ type: '设备', title: row.deviceName, detail: row.deviceCode, to: { name: 'assets', query: { tab: 'device', kw: row.deviceCode } } })),
    ]
    if (!searchResults.value.length && [alarms, tickets, sites, devices].every((result) => result.status === 'rejected')) {
      searchError.value = '暂时无法搜索，请稍后重试。'
    }
    searchLoading.value = false
  }, 260)
}

function openSearchResult(result) {
  clearTimeout(searchTimer)
  searchSeq += 1
  searchOpen.value = false
  searchTerm.value = ''
  router.push(result.to)
}

const deniedHint = ref('')
if (route.query.denied) {
  deniedHint.value = '当前角色没有「' + route.query.denied + '」的查看权限'
  toast.err(deniedHint.value)
}
</script>

<template>
  <div class="shell" @click="searchOpen = false">
    <aside class="lg rail" :class="{ 'rail--collapsed': railCollapsed }">
      <div class="lg-in" style="display: flex; flex-direction: column; height: 100%; min-height: 0">
        <div class="brand">
          <i />
          <span class="brand-name">电力通信网运维</span>
          <button
            class="rail-toggle"
            type="button"
            :aria-label="railCollapsed ? '展开导航栏' : '收起导航栏'"
            :aria-expanded="!railCollapsed"
            :title="railCollapsed ? '展开导航栏' : '收起导航栏'"
            @click="railCollapsed = !railCollapsed"
          >
            <AppIcon :name="railCollapsed ? 'right' : 'left'" :size="16" />
          </button>
        </div>

        <nav>
          <RouterLink
            v-for="n in navItems"
            :key="n.name"
            :to="{ name: n.name }"
            active-class="on"
            :title="railCollapsed ? n.label : ''"
          >
            <AppIcon :name="n.icon" />
            <span class="nav-label">{{ n.label }}</span>
          </RouterLink>
        </nav>

        <button
          class="rail-account"
          type="button"
          :title="railCollapsed ? '查看个人信息' : ''"
          aria-label="查看个人信息"
          @click="profileOpen = true"
        >
          <div class="avatar rail-avatar">{{ initial }}</div>
          <div v-if="!railCollapsed" class="account-copy">
            <div class="strong account-name">{{ auth.user?.realName || auth.user?.username }}</div>
            <div class="account-role">{{ auth.user?.roleName }} · v0.2</div>
          </div>
        </button>
      </div>
    </aside>

    <div class="main">
      <header class="lg topbar">
        <div class="lg-in row" style="gap: 12px; width: 100%">
          <span class="dim" style="font-size: 12.5px">{{ now }}</span>
          <div ref="searchAnchor" class="global-search" @click.stop>
            <div class="search global-search-input">
              <AppIcon name="search" :size="15" />
              <input
                v-model="searchTerm"
                type="search"
                placeholder="搜索告警、工单、站点、设备"
                aria-label="全局搜索"
                @input="onGlobalSearch"
                @focus="showGlobalSearch"
                @keydown.esc="searchOpen = false"
                @keydown.enter.prevent="searchResults[0] && openSearchResult(searchResults[0])"
              />
              <span v-if="searchLoading" class="search-spinner">…</span>
            </div>
          </div>
          <span class="spacer" />
          <button class="btn btn--sm" type="button" @click="askAI">
            <AppIcon name="ai" :size="15" />智能问答
          </button>
          <button class="user-trigger" type="button" aria-label="查看个人信息" title="查看个人信息" @click="profileOpen = true">
            <div class="avatar">{{ initial }}</div>
            <div class="user-copy">
              <div class="user-name">{{ auth.displayName }}</div>
              <div class="user-id">ID {{ auth.user?.userId ?? '—' }}</div>
            </div>
          </button>
          <button class="btn btn--ghost btn--sm" type="button" aria-label="退出登录" @click="logout">
            <AppIcon name="logout" :size="15" />退出
          </button>
        </div>
      </header>

      <main class="content app-scroll">
        <RouterView v-slot="{ Component }">
          <Transition name="fade" mode="out-in">
            <component :is="Component" />
          </Transition>
        </RouterView>
      </main>
    </div>
  </div>

  <AiDrawer />

  <Teleport to="body">
    <div v-if="searchOpen" class="lg search-results" :style="searchMenuStyle" @click.stop>
      <div class="lg-in">
        <div v-if="searchTerm.trim().length < 2" class="search-hint">输入至少 2 个字符开始搜索</div>
        <div v-else-if="searchLoading" class="search-hint">正在查找…</div>
        <div v-else-if="searchError" class="search-hint">{{ searchError }}</div>
        <div v-else-if="!searchResults.length" class="search-hint">没有找到匹配的告警、工单、站点或设备</div>
        <button v-for="(result, i) in searchResults" :key="result.type + result.title + i" class="search-result" type="button" @click="openSearchResult(result)">
          <span class="search-type">{{ result.type }}</span>
          <span class="search-result-copy">
            <span class="search-result-title">{{ result.title }}</span>
            <span class="search-result-detail">{{ result.detail }}</span>
          </span>
          <AppIcon name="right" :size="14" />
        </button>
      </div>
    </div>
  </Teleport>

  <BaseModal v-model:open="profileOpen" title="个人信息" variant="profile">
    <div class="profile-summary">
      <div class="avatar profile-avatar">{{ initial }}</div>
      <div class="profile-name-wrap">
        <div class="profile-name">{{ auth.user?.realName || '未填写姓名' }}</div>
        <div class="profile-role">{{ auth.user?.roleName || '未知岗位' }}</div>
      </div>
    </div>
    <dl class="profile-details">
      <div><dt>用户 ID</dt><dd>{{ auth.user?.userId ?? '—' }}</dd></div>
      <div><dt>登录账号</dt><dd>{{ auth.user?.username || '—' }}</dd></div>
      <div><dt>姓名</dt><dd>{{ auth.user?.realName || '—' }}</dd></div>
      <div><dt>角色</dt><dd>{{ auth.user?.roleName || '—' }}</dd></div>
      <div><dt>所属班组</dt><dd>{{ auth.user?.teamId != null ? '班组 #' + auth.user.teamId : '未分配' }}</dd></div>
    </dl>
    <template #foot>
      <button class="btn btn--primary" type="button" @click="profileOpen = false">完成</button>
    </template>
  </BaseModal>
</template>

<style scoped>
.content { padding-bottom: 4px; }
.global-search { position:relative; flex:0 1 380px; min-width:200px; z-index:30; }
.global-search-input { width:100%; max-width:none !important; flex:1; }
.global-search-input input { width:100%; min-width:0; border:0; outline:0; background:transparent; color:var(--ink); font:13px var(--font); }
.global-search-input input::placeholder { color:var(--ink3); }
.search-spinner { color:var(--blue-ink); font-size:12px; }
.search-results { position:fixed; max-height:min(440px,65vh); overflow:auto; z-index:1000; box-shadow:var(--glass-shadow-raised), inset 0 1px 0 var(--glass-inset); }
.search-hint { padding:14px 16px; color:var(--ink3); font-size:12.5px; }
.search-result { width:100%; display:flex; align-items:center; gap:10px; padding:10px 14px; color:var(--ink); border:0; border-bottom:1px solid rgba(255,255,255,.06); background:transparent; text-align:left; font:inherit; cursor:pointer; }
.search-result:hover, .search-result:focus-visible { background:rgba(255,255,255,.08); outline:0; }
.search-type { flex:0 0 42px; color:var(--blue-ink); font-size:11px; }
.search-result-copy { display:flex; flex-direction:column; gap:2px; min-width:0; flex:1; }
.search-result-title, .search-result-detail { overflow:hidden; text-overflow:ellipsis; white-space:nowrap; }
.search-result-title { font-size:12.5px; font-weight:600; }
.search-result-detail { color:var(--ink3); font-size:11.5px; }
.rail { transition: flex-basis .28s var(--ease), padding .28s var(--ease); }
.rail .brand { min-width: 0; padding-right: 4px; }
.brand-name { min-width: 0; white-space: nowrap; overflow: hidden; }
.rail-toggle { flex: 0 0 30px; width: 30px; height: 30px; margin-left: auto; display: grid; place-items: center; border: 1px solid transparent; border-radius: 9px; color: var(--ink2); background: transparent; cursor: pointer; transition: background .2s var(--ease), color .2s var(--ease); }
.rail-toggle:hover { color: var(--ink); background: rgba(255,255,255,.09); border-color: var(--edge-soft); }
.rail nav a { min-width: 0; }
.nav-label { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.rail-account { margin-top: auto; min-height: 54px; display: flex; align-items: center; gap: 10px; padding: 10px 8px; border-top: 1px solid rgba(255,255,255,.08); }
.rail-account { width: 100%; border-right: 0; border-bottom: 0; border-left: 0; color: inherit; background: transparent; text-align: left; cursor: pointer; border-radius: 10px; }
.rail-account:hover { background: rgba(255,255,255,.06); }
.rail-avatar { flex: 0 0 32px; }
.account-copy { min-width: 0; overflow: hidden; }
.account-name, .account-role { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.account-role { margin-top: 3px; font-size: 11px; color: var(--ink3); }
.rail--collapsed { flex-basis: 72px; padding: 14px 8px; }
.rail--collapsed .brand { justify-content: center; padding: 4px 0 14px; }
.rail--collapsed .brand > i, .rail--collapsed .brand-name { display: none; }
.rail--collapsed .rail-toggle { margin: 0; }
.rail--collapsed nav { align-items: center; }
.rail--collapsed nav a { width: 44px; height: 44px; justify-content: center; padding: 0; }
.rail--collapsed .nav-label { display: none; }
.rail--collapsed .rail-account { justify-content: center; padding: 12px 0 4px; }
.user-trigger { display: flex; align-items: center; gap: 10px; padding: 3px 8px; color: inherit; background: transparent; border: 1px solid transparent; border-radius: 12px; font: inherit; text-align: left; cursor: pointer; }
.user-trigger:hover { background: rgba(255,255,255,.07); border-color: var(--edge-soft); }
.user-copy { min-width: 0; line-height: 1.25; }
.user-name { color: var(--ink); font-size: 13px; white-space: nowrap; }
.user-id { margin-top: 3px; color: var(--ink3); font-size: 11px; font-variant-numeric: tabular-nums; }
.profile-summary { display:flex; align-items:center; gap:14px; padding:4px 0 18px; border-bottom:1px solid rgba(255,255,255,.08); }
.profile-avatar { width:48px; height:48px; font-size:16px; }
.profile-name-wrap { min-width:0; }
.profile-name { color:var(--ink); font-size:18px; font-weight:650; }
.profile-role { margin-top:4px; color:var(--ink3); font-size:12px; }
.profile-details { display:flex; flex-direction:column; gap:0; padding-top:8px; }
.profile-details > div { display:flex; align-items:center; justify-content:space-between; gap:20px; min-height:44px; border-bottom:1px solid rgba(255,255,255,.06); }
.profile-details > div:last-child { border-bottom:0; }
.profile-details dt { color:var(--ink3); font-size:12.5px; }
.profile-details dd { margin:0; color:var(--ink); font-size:13px; text-align:right; overflow-wrap:anywhere; }

@media (max-width: 760px) {
  .rail:not(.rail--collapsed) { flex-basis: 196px; }
}
@media (max-width: 900px) {
  .topbar { height:auto; min-height:66px; flex-basis:auto; padding:10px 12px; }
  .topbar .lg-in.row { flex-wrap:wrap; }
  .global-search { order:1; flex:1 1 100%; max-width:none; }
}
@media (max-width: 560px) {
  .topbar .user-copy { display:none; }
  .topbar .lg-in.row { gap:6px !important; }
}
</style>
