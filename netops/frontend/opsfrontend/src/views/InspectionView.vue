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
const records = ref([])
const sites = ref([])
const loading = ref(true)
const recordsLoading = ref(true)
const updatedAt = ref('')

const execOpen = ref(false)
const execPlan = ref(null)
const execBusy = ref(false)
const execForm = reactive({ executorName: '', result: 'NORMAL', summary: '', issueDesc: '' })
const execValid = computed(() => {
  if (!execForm.executorName.trim() || !execForm.summary.trim()) return false
  if (execForm.result === 'ABNORMAL' && !execForm.issueDesc.trim()) return false
  return true
})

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
  recordsLoading.value = true
  try {
    const [res, recs] = await Promise.all([inspectionApi.list(), inspectionApi.records()])
    rows.value = Array.isArray(res) ? res : []
    records.value = Array.isArray(recs) ? recs : []
    updatedAt.value = new Date().toTimeString().slice(0, 5)
  } catch (e) {
    toast.err(e)
  } finally {
    loading.value = false
    recordsLoading.value = false
  }
}

function openExecute(row) {
  execPlan.value = row
  execForm.executorName = auth.displayName || row.ownerName || ''
  execForm.result = 'NORMAL'
  execForm.summary = ''
  execForm.issueDesc = ''
  execOpen.value = true
}

async function doExecute() {
  if (!execPlan.value || !execValid.value || execBusy.value) return
  execBusy.value = true
  try {
    await inspectionApi.execute(execPlan.value.id, {
      executorName: execForm.executorName.trim(),
      result: execForm.result,
      summary: execForm.summary.trim(),
      issueDesc: execForm.result === 'ABNORMAL' ? execForm.issueDesc.trim() : '',
    })
    toast.ok('巡检已执行，下次巡检日期已顺延')
    execOpen.value = false
    await load()
  } catch (e) {
    toast.err(e)
  } finally {
    execBusy.value = false
  }
}

function fmtDateTime(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 16)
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
                <th>最近巡检</th>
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
                <td class="tnum">
                  <template v-if="r.lastExecuteTime">
                    {{ fmtDateTime(r.lastExecuteTime) }}
                    <span class="tag" :class="r.lastResult === 'ABNORMAL' ? 'crit' : 'done'" style="margin-left: 4px">
                      {{ r.lastResult === 'ABNORMAL' ? '异常' : '正常' }}
                    </span>
                  </template>
                  <span v-else class="ink3">未执行</span>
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
                    <button class="btn btn--ghost btn--sm" type="button" :disabled="r.status !== 'ENABLED'" @click="openExecute(r)">执行</button>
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

    <section class="lg insp-card">
      <div class="lg-in insp-in">
        <div class="panel-head">
          <div class="h2">巡检执行记录</div>
          <span class="ink3" style="font-size: 12px">最近 {{ records.length }} 条 · 执行后自动按周期顺延下次巡检日期</span>
        </div>
        <div class="insp-body">
          <table class="tbl">
            <thead>
              <tr>
                <th>执行时间</th>
                <th>计划</th>
                <th>执行人</th>
                <th>结果</th>
                <th>巡检摘要</th>
                <th>异常描述</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="r in records" :key="r.id">
                <td class="tnum">{{ fmtDateTime(r.executeTime) }}</td>
                <td><span class="strong">{{ r.planNo }}</span> <span class="ink3">{{ r.planName }}</span></td>
                <td>{{ r.executorName }}</td>
                <td>
                  <span class="tag" :class="r.result === 'ABNORMAL' ? 'crit' : 'done'">
                    {{ r.result === 'ABNORMAL' ? '异常' : '正常' }}
                  </span>
                </td>
                <td class="wrap">{{ r.summary }}</td>
                <td class="wrap">{{ r.issueDesc || '—' }}</td>
              </tr>
            </tbody>
          </table>
          <EmptyState v-if="!recordsLoading && !records.length" text="暂无巡检执行记录，点击计划行的「执行」登记巡检结果" icon="check" />
        </div>
      </div>
    </section>

    <BaseModal v-model:open="execOpen" title="执行巡检">
      <div class="form-grid">
        <div class="form-item full">
          <div class="exec-plan">计划：<span class="strong">{{ execPlan?.planNo }} · {{ execPlan?.planName }}</span></div>
        </div>
        <div class="form-item">
          <label for="ex-executor">执行人 <span class="req">*</span></label>
          <input id="ex-executor" v-model="execForm.executorName" class="field" maxlength="32" placeholder="如 张工" />
        </div>
        <div class="form-item">
          <label for="ex-result">巡检结果 <span class="req">*</span></label>
          <select id="ex-result" v-model="execForm.result" class="field">
            <option value="NORMAL">正常</option>
            <option value="ABNORMAL">发现异常</option>
          </select>
        </div>
        <div class="form-item full">
          <label for="ex-summary">巡检摘要 <span class="req">*</span></label>
          <textarea id="ex-summary" v-model="execForm.summary" class="field" maxlength="500" placeholder="如 设备运行正常，收光功率 -18dBm，机柜温度 38℃" />
        </div>
        <div v-if="execForm.result === 'ABNORMAL'" class="form-item full">
          <label for="ex-issue">异常描述 <span class="req">*</span></label>
          <textarea id="ex-issue" v-model="execForm.issueDesc" class="field" maxlength="500" placeholder="描述发现的缺陷或异常现象，便于后续处置" />
        </div>
      </div>
      <template #foot>
        <button class="btn" type="button" @click="execOpen = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!execValid || execBusy" @click="doExecute">
          {{ execBusy ? '提交中…' : '提交巡检结果' }}
        </button>
      </template>
    </BaseModal>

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
.insp-card .panel-head { flex-wrap: wrap; row-gap: 4px; }
.insp-card .panel-head .h2 { white-space: nowrap; }
.insp-body { padding: 0 14px 14px; overflow-x: auto }
.insp-body table { min-width: 920px; white-space: nowrap }
.insp-body .empty { padding: 30px 10px }
.remark { max-width: 220px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap }
.wrap { white-space: normal; min-width: 180px; max-width: 320px; line-height: 1.5 }
.exec-plan { padding: 9px 12px; border-radius: 9px; background: rgba(255, 255, 255, .04); border: 1px solid var(--edge-soft); font-size: 12.5px }
.acts { display: flex; gap: 6px; flex-wrap: nowrap }
</style>