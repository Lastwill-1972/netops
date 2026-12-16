<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { authApi } from '@/api/endpoints'
import { useAuthStore } from '@/stores/auth'
import { toast } from '@/composables/useToast'
import AppIcon from '@/components/AppIcon.vue'
import BaseModal from '@/components/BaseModal.vue'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const form = reactive({ username: '', password: '', captchaCode: '' })
const captcha = reactive({ key: '', image: '' })
const captchaLoading = ref(false)
const loading = ref(false)
const error = ref('')

const demoAccounts = [
  { username: 'duty', role: '值班员' },
  { username: 'leader', role: '班组长' },
  { username: 'engineer', role: '检修工' },
  { username: 'manager', role: '部门负责人' },
  { username: 'admin', role: '系统管理员' },
]
const demoAccountUsername = ref('')

function chooseDemo() {
  const account = demoAccounts.find((item) => item.username === demoAccountUsername.value)
  if (!account) return
  form.username = account.username
  form.password = '123456'
  form.captchaCode = ''
  error.value = ''
}

async function loadCaptcha() {
  captchaLoading.value = true
  try {
    const c = await authApi.captcha()
    captcha.key = c.captchaKey
    captcha.image = c.image
    form.captchaCode = ''
  } catch (e) {
    captcha.image = ''
    error.value = `验证码加载失败：${e.message}`
  } finally {
    captchaLoading.value = false
  }
}

async function submit() {
  error.value = ''
  if (!form.username || !form.password) return (error.value = '请填写账号和密码')
  if (!form.captchaCode) return (error.value = '请填写验证码')
  loading.value = true
  try {
    await auth.login({ ...form, captchaKey: captcha.key })
    toast.ok('登录成功')
    router.replace(route.query.redirect || { name: 'dashboard' })
  } catch (e) {
    error.value = e.message
    await loadCaptcha()
  } finally {
    loading.value = false
  }
}

// 注册：后端注册接口强制 DUTY 角色，这里只补一个能自助开号的入口
const regOpen = ref(false)
const reg = reactive({ username: '', password: '', realName: '', captchaCode: '' })
const regCaptcha = reactive({ key: '', image: '' })
const regError = ref('')
const regLoading = ref(false)

async function loadRegCaptcha() {
  const c = await authApi.captcha()
  regCaptcha.key = c.captchaKey
  regCaptcha.image = c.image
  reg.captchaCode = ''
}

async function openRegister() {
  regOpen.value = true
  regError.value = ''
  await loadRegCaptcha()
}

async function submitRegister() {
  regError.value = ''
  regLoading.value = true
  try {
    await auth.register({ ...reg, captchaKey: regCaptcha.key })
    toast.ok('注册成功，用新账号登录')
    regOpen.value = false
    form.username = reg.username
    await loadCaptcha()
  } catch (e) {
    regError.value = e.message
    await loadRegCaptcha()
  } finally {
    regLoading.value = false
  }
}

const canSubmit = computed(() => !loading.value)
onMounted(loadCaptcha)
</script>

<template>
  <div class="login-page">
    <div class="lg login-card">
      <div class="lg-in col" style="gap: 16px">
        <div class="brand-line"><i />电力通信网运维</div>
        <div class="h1" style="font-size: 26px">账号登录</div>

        <form class="col" style="gap: 14px" @submit.prevent="submit">
          <div class="form-item">
            <label for="demo-account">演示岗位（可选）</label>
            <select id="demo-account" v-model="demoAccountUsername" class="field" @change="chooseDemo">
              <option value="">选择演示账号</option>
              <option v-for="account in demoAccounts" :key="account.username" :value="account.username">
                {{ account.role }} · {{ account.username }}
              </option>
            </select>
            <div class="hint">选择后自动填写账号和演示密码，密码均为 123456。</div>
          </div>
          <div class="form-item">
            <label for="u">账号</label>
            <input id="u" v-model.trim="form.username" class="field" autocomplete="username" placeholder="工号或统一账号" @input="demoAccountUsername = ''" />
          </div>
          <div class="form-item">
            <label for="p">密码</label>
            <input id="p" v-model="form.password" class="field" type="password" autocomplete="current-password" placeholder="密码" />
          </div>
          <div class="form-item">
            <label for="c">验证码</label>
            <div class="captcha-box">
              <input id="c" v-model.trim="form.captchaCode" class="field" maxlength="6" placeholder="右侧 4 位字符" />
              <img v-if="captcha.image" class="captcha-img" :src="captcha.image" alt="验证码，点击刷新" @click="loadCaptcha" />
              <button v-else class="captcha-reload" type="button" :disabled="captchaLoading" @click="loadCaptcha">
                {{ captchaLoading ? '加载中…' : '加载验证码' }}
              </button>
            </div>
            <div class="hint">看不清就点图片换一张，有效期 120 秒</div>
          </div>

          <p v-if="error" class="err" style="font-size: 12.5px; color: #ff9d95">{{ error }}</p>

          <button class="btn btn--primary" type="submit" :disabled="!canSubmit" style="height: 42px">
            <AppIcon v-if="loading" name="refresh" :size="16" />{{ loading ? '登录中…' : '登录' }}
          </button>
        </form>

        <div class="row" style="justify-content: space-between">
          <button class="btn btn--ghost btn--sm" type="button" @click="openRegister">注册账号</button>
          <a class="ink3" href="javascript:void 0" style="font-size: 12px; text-decoration: none">忘记密码请联系管理员</a>
        </div>
      </div>
    </div>

    <BaseModal v-model:open="regOpen" title="注册账号（默认值班员角色）">
      <div class="form-grid">
        <div class="form-item">
          <label for="ru">用户名</label>
          <input id="ru" v-model.trim="reg.username" class="field" placeholder="字母数字，6-20 位" />
        </div>
        <div class="form-item">
          <label for="rn">姓名</label>
          <input id="rn" v-model.trim="reg.realName" class="field" placeholder="真实姓名" />
        </div>
        <div class="form-item full">
          <label for="rp">密码</label>
          <input id="rp" v-model="reg.password" class="field" type="password" placeholder="至少 6 位" />
        </div>
        <div class="form-item full">
          <label for="rc">验证码</label>
          <div class="captcha-box">
            <input id="rc" v-model.trim="reg.captchaCode" class="field" maxlength="6" />
            <img v-if="regCaptcha.image" class="captcha-img" :src="regCaptcha.image" alt="验证码，点击刷新" @click="loadRegCaptcha" />
          </div>
        </div>
        <p v-if="regError" class="err full" style="color: #ff9d95">{{ regError }}</p>
      </div>
      <template #foot>
        <button class="btn" type="button" @click="regOpen = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="regLoading" @click="submitRegister">{{ regLoading ? '提交中…' : '注册' }}</button>
      </template>
    </BaseModal>
  </div>
</template>
