<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import PageHead from '@/components/PageHead.vue'
import AppIcon from '@/components/AppIcon.vue'
import BaseModal from '@/components/BaseModal.vue'
import EmptyState from '@/components/EmptyState.vue'
import { inspectionApi, siteApi } from '@/api/endpoints'
import { toast } from '@/composables/useToast'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canEdit = computed(() => auth.hasPerm('alarm:confirm'))

const rows = ref([])
const sites = ref([])
const loading = ref(true)
const updatedAt = ref('')

const CYCLES = [
  { code: 'DAILY', label: '每日' },
  { code: 'WEEKLY', label: '每周' },
  { code: 'MONTHLY', label: '每月' },
]
const cycleLabel = (c) => CYCLES.find((x) => x.code === c)?.label || c || '—'

const formOpen = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  planName: '',
  siteId: '',
  cycleType: 'WEEKLY',
  nextRunDate: '',
  ownerName: '',
  status: 'ENABLED',
  remark: '',
})
const formValid = computed(() => !!form.planName.trim() && !!form.cycleType)

const confirm = reactive({ open: false, row: null, busy: false })

async function load() {
  loading.value = true
  try {
    const res = await inspectionApi.list()
    rows.value = Array.isArray(res) ? res : []
    updatedAt.value = new Date().toTimeString().slice(0, 5)
  } catch (e) {
    toast.err(e)
  } finally {
    loading.value = false
  }
}

async function loadSites() {
  try {
    const res = await siteApi.all()
    sites.value = Array.isArray(res) ? res : []
  } catch (e) {
    toast.err(e)
  }
}

function openCreate() {
  editingId.value = null
  form.planName = ''
  form.siteId = ''
  form.cycleType = 'WEEKLY'
  const d = new Date(Date.now() + 7 * 86400000)
  form.nextRunDate = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  form.ownerName = ''
  form.status = 'ENABLED'
  form.remark = ''
  formOpen.value = true
}

function openEdit(row) {
  editingId.value = row.id
  form.planName = row.planName || ''
  form.siteId = row.siteId ?? ''
  form.cycleType = row.cycleType || 'WEEKLY'
  form.nextRunDate = row.nextRunDate || ''
  form.ownerName = row.ownerName || ''
  form.status = row.status || 'ENABLED'
  form.remark = row.remark || ''
  formOpen.value = true
}

async function save() {
  if (!formValid.value || saving.value) return
  saving.value = true
  const body = {
    planName: form.planName.trim(),
    siteId: form.siteId === '' ? null : form.siteId,
    cycleType: form.cycleType,
    nextRunDate: form.nextRunDate || null,
    ownerName: form.ownerName.trim(),
    status: form.status,
    remark: form.remark.trim(),
  }
  try {
    if (editingId.value) {
      await inspectionApi.update(editingId.value, body)
      toast.ok('巡检计划已更新')
    } else {
      await inspectionApi.create(body)
      toast.ok('巡检计划已新增')
    }
    formOpen.value = false
    await load()
  } catch (e) {
    toast.err(e)
  } finally {
    saving.value = false
  }
}

function askDelete(row) {
  confirm.row = row
  confirm.open = true
}

async function doDelete() {
  if (!confirm.row || confirm.busy) return
  confirm.busy = true
  try {
    await inspectionApi.remove(confirm.row.id)
    toast.ok('巡检计划已删除')
    confirm.open = false
    await load()
  } catch (e) {
    toast.err(e)
  } finally {
    confirm.busy = false
  }
}

function overdue(row) {
  if (!row.nextRunDate || row.status !== 'ENABLED') return false
  const today = new Date()
  const s = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`
  return String(row.nextRunDate).slice(0, 10) < s
}

onMounted(() => {
  load()
  loadSites()
})
</script>

<template>
  <div class="insp">
    <PageHead title="巡检计划">
      <template #meta>
        <span v-if="updatedAt">更新 {{ updatedAt }}</span>
      </template>
      <template #actions>
        <button class="btn btn--ghost" type="button" @click="load">
          <AppIcon name="refresh" :size="15" />刷新
        </button>
        <button v-if="canEdit" class="btn btn--primary" type="button" @click="openCreate">
          <AppIcon name="plus" :size="15" />新增计划
        </button>
      </template>
    </PageHead>

    <section class="lg insp-card">
      <div class="lg-in insp-in">
        <div class="panel-head">
          <div class="h2">巡检计划列表</div>
          <span class="ink3" style="font-size: 12px">共 {{ rows.length }} 条 · 周期说明：每日 / 每周 / 每月</span>
        </div>
        <div class="insp-body">
          <table class="tbl">
            <thead>
              <tr>
                <th>计划编号</th>
                <th>计划名称</th>
                <th>站点</th>
                <th>周期</th>
                <th>下次巡检</th>
                <th>负责人</th>
                <th>状态</th>
                <th>备注</th>
                <th v-if="canEdit">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in rows" :key="r.id">
                <td class="strong">{{ r.planNo }}</td>
                <td class="strong">{{ r.planName }}</td>
                <td>{{ r.siteName || '—' }}</td>
                <td><span class="tag">{{ cycleLabel(r.cycleType) }}</span></td>
                <td class="tnum" :title="overdue(r) ? '已超过计划日期' : ''">
                  {{ r.nextRunDate || '—' }}
                  <span v-if="overdue(r)" class="tag crit" style="margin-left: 4px">逾期</span>
                </td>
                <td>{{ r.ownerName || '—' }}</td>
                <td>
                  <span class="tag" :class="r.status === 'ENABLED' ? 'done' : 'warn'">
                    {{ r.status === 'ENABLED' ? '启用' : '暂停' }}
                  </span>
                </td>
                <td class="remark" :title="r.remark || ''">{{ r.remark || '—' }}</td>
                <td v-if="canEdit">
                  <div class="acts">
                    <button class="btn btn--ghost btn--sm" type="button" @click="openEdit(r)">编辑</button>
                    <button class="btn btn--ghost btn--sm danger" type="button" @click="askDelete(r)">删除</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
          <EmptyState v-if="!loading && !rows.length" text="还没有巡检计划，点击右上角新增" icon="check" />
        </div>
      </div>
    </section>

    <BaseModal v-model:open="formOpen" :title="editingId ? '编辑巡检计划' : '新增巡检计划'">
      <div class="form-grid">
        <div class="form-item full">
          <label for="ip-name">计划名称 <span class="req">*</span></label>
          <input id="ip-name" v-model="form.planName" class="field" maxlength="100" placeholder="如 龙泉站周巡检" />
        </div>
        <div class="form-item">
          <label for="ip-site">站点</label>
          <select id="ip-site" v-model="form.siteId" class="field">
            <option value="">不限站点</option>
            <option v-for="s in sites" :key="s.id" :value="s.id">{{ s.siteName }}（{{ s.siteCode }}）</option>
          </select>
        </div>
        <div class="form-item">
          <label for="ip-cycle">巡检周期 <span class="req">*</span></label>
          <select id="ip-cycle" v-model="form.cycleType" class="field">
            <option v-for="c in CYCLES" :key="c.code" :value="c.code">{{ c.label }}</option>
          </select>
        </div>
        <div class="form-item">
          <label for="ip-date">下次巡检日期</label>
          <input id="ip-date" v-model="form.nextRunDate" class="field" type="date" />
        </div>
        <div class="form-item">
          <label for="ip-owner">负责人</label>
          <input id="ip-owner" v-model="form.ownerName" class="field" maxlength="32" placeholder="如 张工" />
        </div>
        <div class="form-item">
          <label for="ip-status">状态</label>
          <select id="ip-status" v-model="form.status" class="field">
            <option value="ENABLED">启用</option>
            <option value="PAUSED">暂停</option>
          </select>
        </div>
        <div class="form-item full">
          <label for="ip-remark">备注</label>
          <textarea id="ip-remark" v-model="form.remark" class="field" maxlength="255" placeholder="选填，如重点检查电源与光功率" />
        </div>
      </div>
      <template #foot>
        <button class="btn" type="button" @click="formOpen = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!formValid || saving" @click="save">
          {{ saving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal v-model:open="confirm.open" title="删除巡检计划">
      <p class="sub">
        确认删除巡检计划「<span class="strong">{{ confirm.row?.planName }}</span>」？
      </p>
      <p class="ink3" style="margin-top: 8px">删除后该计划从列表移除，本页无法撤销。</p>
      <template #foot>
        <button class="btn" type="button" @click="confirm.open = false">取消</button>
        <button class="btn btn--danger" type="button" :disabled="confirm.busy" @click="doDelete">
          {{ confirm.busy ? '删除中…' : '删除' }}
        </button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.insp { display: flex; flex-direction: column; gap: 14px; flex: 0 0 auto; min-width: 0 }
.insp-card { display: flex; flex-direction: column; min-width: 0 }
.insp-in { display: flex; flex-direction: column; min-height: 0 }
.insp-body { padding: 0 14px 14px; overflow-x: auto }
.insp-body table { min-width: 920px; white-space: nowrap }
.insp-body .empty { padding: 30px 10px }
.remark { max-width: 220px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap }
.acts { display: flex; gap: 6px; flex-wrap: nowrap }
</style>