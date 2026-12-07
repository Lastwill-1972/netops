<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { openAi } from '@/composables/useAiDrawer'
import { toast } from '@/composables/useToast'
import AppIcon from '@/components/AppIcon.vue'
import AiDrawer from '@/components/AiDrawer.vue'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const NAV = [
  { name: 'dashboard', label: '工作台', icon: 'dashboard' },
  { name: 'alarms', label: '告警监控', icon: 'alarm', perm: 'alarm:view' },
  { name: 'tickets', label: '工单管理', icon: 'ticket', perm: 'ticket:view' },
  { name: 'assets', label: '站点与设备', icon: 'site', perm: 'site:view' },
  { name: 'reports', label: '统计报表', icon: 'chart', perm: 'stat:view' },
  { name: 'logs', label: '操作日志', icon: 'log', perm: 'user:manage' },
]
const navItems = computed(() => NAV.filter((n) => auth.hasPerm(n.perm)))

const now = ref('')
let timer = null
function tick() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  now.value = `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}
onMounted(() => { tick(); timer = setInterval(tick, 20000) })
onBeforeUnmount(() => clearInterval(timer))

const initial = computed(() => (auth.displayName || '值').slice(0, 1))

function logout() {
  auth.logout()
  router.replace({ name: 'login' })
}

function askAI() {
  openAi('')
}

const deniedHint = ref('')
if (route.query.denied) {
  deniedHint.value = '当前角色没有「' + route.query.denied + '」的查看权限'
  toast.err(deniedHint.value)
}
</script>

<template>
  <div class="shell">
    <aside class="lg rail">
      <div class="lg-in" style="display: flex; flex-direction: column; height: 100%; min-height: 0">
        <div class="brand">
          <i />
          电力通信网运维
        </div>

        <nav>
          <RouterLink v-for="n in navItems" :key="n.name" :to="{ name: n.name }" active-class="on">
            <AppIcon :name="n.icon" />
            {{ n.label }}
          </RouterLink>
        </nav>

        <div class="sec">账号</div>
        <div class="foot">
          <div class="strong" style="color: var(--ink)">{{ auth.user?.realName || auth.user?.username }}</div>
          <div style="margin-top: 3px">{{ auth.user?.roleName }} · v0.2</div>
        </div>
      </div>
    </aside>

    <div class="main">
      <header class="lg topbar">
        <div class="lg-in row" style="gap: 12px; width: 100%">
          <span class="dim" style="font-size: 12.5px">{{ now }}</span>
          <span class="spacer" />
          <button class="btn btn--sm" type="button" @click="askAI">
            <AppIcon name="ai" :size="15" />智能问答
          </button>
          <div class="who">
            <div class="avatar">{{ initial }}</div>
            <div style="line-height: 1.25">
              <div style="color: var(--ink); font-size: 13px">{{ auth.displayName }}</div>
              <div class="ink3" style="font-size: 11px">{{ auth.user?.roleName }} · 班组 {{ auth.user?.teamId ?? '—' }}</div>
            </div>
          </div>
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
</template>

<style scoped>
.content { padding-bottom: 4px; }
</style>
