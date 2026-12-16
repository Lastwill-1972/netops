<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import PageHead from '@/components/PageHead.vue'
import AppIcon from '@/components/AppIcon.vue'
import BaseModal from '@/components/BaseModal.vue'
import PagerBar from '@/components/PagerBar.vue'
import EmptyState from '@/components/EmptyState.vue'
import { siteApi, deviceApi } from '@/api/endpoints'
import { usePager } from '@/composables/usePager'
import { useDict } from '@/composables/useDict'
import { toast } from '@/composables/useToast'
import { useAuthStore } from '@/stores/auth'
import ExpandableStatsChart from '@/components/ExpandableStatsChart.vue'

const auth = useAuthStore()
const route = useRoute()
const canSiteEdit = computed(() => auth.hasPerm('site:edit'))
const canDeviceEdit = computed(() => auth.hasPerm('device:edit'))
const canImport = computed(() => auth.hasPerm('device:import'))

const { list: siteTypes, load: loadSiteTypes, labelOf: siteTypeLabel } = useDict('site_type')
const { list: deviceTypes, load: loadDeviceTypes, labelOf: deviceTypeLabel } = useDict('device_type')

const RUN_STATE = {
  IN_USE: { text: '在运', cls: 'done' },
  MAINTENANCE: { text: '检修', cls: 'warn' },
  DISABLED: { text: '停用', cls: '' },
}
const runState = (code) => RUN_STATE[code] || { text: code || '—', cls: '' }

/* ---------- 列表 ---------- */
const tab = ref(route.query.tab === 'device' ? 'device' : 'site')
const siteKw = ref(typeof route.query.kw === 'string' && tab.value === 'site' ? route.query.kw : '')

const sitePager = usePager((q) => siteApi.page({ ...q, kw: siteKw.value || undefined }), { size: 10 })
const { page: sitePage, size: siteSize, total: siteTotal, rows: siteRows, loading: siteLoading, pages: sitePages, load: loadSitePage, go: goSitePage } = sitePager

const filters = reactive({ kw: tab.value === 'device' && typeof route.query.kw === 'string' ? route.query.kw : '', siteId: '', deviceType: '' })
const devicePager = usePager((q) => deviceApi.page({ ...q, ...filters }), { size: 10 })
const { page: devicePage, size: deviceSize, total: deviceTotal, rows: deviceRows, loading: deviceLoading, pages: devicePages, load: loadDevicePage, reset: resetDevicePage, go: goDevicePage } = devicePager

const siteOptions = ref([])
const siteNameOf = (id) => siteOptions.value.find((s) => s.id === id)?.siteName || '—'
const chartItems = computed(() => {
  const rows = tab.value === 'site' ? siteRows.value : deviceRows.value
  const key = tab.value === 'site' ? 'siteType' : 'deviceType'
  const labels = tab.value === 'site' ? siteTypes.value : deviceTypes.value
  const counts = new Map()
  for (const row of rows) {
    const code = row[key] || 'UNKNOWN'
    counts.set(code, (counts.get(code) || 0) + 1)
  }
  return [...counts.entries()].map(([code, value], i) => ({
    label: labels.find((item) => item.dictCode === code)?.dictName || (code === 'UNKNOWN' ? '未分类' : code),
    value,
    color: i === 0 ? 'var(--blue)' : 'var(--info)',
  }))
})

async function loadSiteOptions() {
  try { siteOptions.value = await siteApi.all() } catch (e) { toast.err(e) }
}
async function refreshSites() {
  try { await loadSitePage() } catch (e) { toast.err(e) }
}
async function refreshDevices() {
  try { await loadDevicePage() } catch (e) { toast.err(e) }
}
function refreshCurrent() {
  if (tab.value === 'site') refreshSites()
  else refreshDevices()
}
function searchDevices() {
  resetDevicePage().catch((e) => toast.err(e))
}
function searchSites() {
  sitePager.reset().catch((e) => toast.err(e))
}
function resetFilters() {
  filters.kw = ''
  filters.siteId = ''
  filters.deviceType = ''
  searchDevices()
}

/* ---------- 站点表单 ---------- */
const siteOpen = ref(false)
const siteEditing = ref(null)
const siteSaving = ref(false)
const siteForm = reactive({ siteCode: '', siteName: '', siteType: '', address: '', remark: '' })
const siteValid = computed(() => !!siteForm.siteCode.trim() && !!siteForm.siteName.trim() && !!siteForm.siteType)

function openSiteForm(row = null) {
  siteEditing.value = row
  Object.assign(siteForm, {
    siteCode: row?.siteCode || '',
    siteName: row?.siteName || '',
    siteType: row?.siteType || siteTypes.value[0]?.dictCode || '',
    address: row?.address || '',
    remark: row?.remark || '',
  })
  siteOpen.value = true
}

async function saveSite() {
  if (!siteValid.value || siteSaving.value) return
  siteSaving.value = true
  const body = {
    siteCode: siteForm.siteCode.trim(),
    siteName: siteForm.siteName.trim(),
    siteType: siteForm.siteType,
    address: siteForm.address.trim(),
    remark: siteForm.remark.trim(),
  }
  try {
    if (siteEditing.value) await siteApi.update(siteEditing.value.id, body)
    else await siteApi.create(body)
    siteOpen.value = false
    toast.ok(siteEditing.value ? '站点已更新' : '站点已新增')
    await Promise.all([refreshSites(), loadSiteOptions()])
  } catch (e) {
    toast.err(e)
  } finally {
    siteSaving.value = false
  }
}

/* ---------- 设备表单 ---------- */
const deviceOpen = ref(false)
const deviceEditing = ref(null)
const deviceSaving = ref(false)
const deviceForm = reactive({ deviceCode: '', deviceName: '', siteId: '', deviceType: '', vendor: '', model: '', ip: '', runState: 'IN_USE', remark: '' })
const deviceValid = computed(() => !!deviceForm.deviceCode.trim() && !!deviceForm.deviceName.trim() && !!deviceForm.siteId && !!deviceForm.deviceType)

function openDeviceForm(row = null) {
  deviceEditing.value = row
  Object.assign(deviceForm, {
    deviceCode: row?.deviceCode || '',
    deviceName: row?.deviceName || '',
    siteId: row?.siteId ?? (siteOptions.value[0]?.id ?? ''),
    deviceType: row?.deviceType || deviceTypes.value[0]?.dictCode || '',
    vendor: row?.vendor || '',
    model: row?.model || '',
    ip: row?.ip || '',
    runState: row?.runState || 'IN_USE',
    remark: row?.remark || '',
  })
  deviceOpen.value = true
}

async function saveDevice() {
  if (!deviceValid.value || deviceSaving.value) return
  deviceSaving.value = true
  const body = {
    deviceCode: deviceForm.deviceCode.trim(),
    deviceName: deviceForm.deviceName.trim(),
    siteId: Number(deviceForm.siteId),
    deviceType: deviceForm.deviceType,
    vendor: deviceForm.vendor.trim(),
    model: deviceForm.model.trim(),
    ip: deviceForm.ip.trim(),
    runState: deviceForm.runState,
    remark: deviceForm.remark.trim(),
  }
  try {
    if (deviceEditing.value) await deviceApi.update(deviceEditing.value.id, body)
    else await deviceApi.create(body)
    deviceOpen.value = false
    toast.ok(deviceEditing.value ? '设备已更新' : '设备已新增')
    await refreshDevices()
  } catch (e) {
    toast.err(e)
  } finally {
    deviceSaving.value = false
  }
}

/* ---------- 删除确认 ---------- */
const confirm = reactive({ open: false, kind: 'site', row: null, busy: false })
function askDelete(kind, row) {
  confirm.kind = kind
  confirm.row = row
  confirm.open = true
}
async function doDelete() {
  if (confirm.busy) return
  confirm.busy = true
  try {
    if (confirm.kind === 'site') {
      await siteApi.remove(confirm.row.id)
      confirm.open = false
      toast.ok('站点已删除')
      if (siteRows.value.length === 1 && sitePage.value > 1) await goSitePage(sitePage.value - 1)
      else await refreshSites()
      await loadSiteOptions()
    } else {
      await deviceApi.remove(confirm.row.id)
      confirm.open = false
      toast.ok('设备已删除')
      if (deviceRows.value.length === 1 && devicePage.value > 1) await goDevicePage(devicePage.value - 1)
      else await refreshDevices()
    }
  } catch (e) {
    toast.err(e)
  } finally {
    confirm.busy = false
  }
}

/* ---------- 模板与导入 ---------- */
const tplOpen = ref(false)
const tplHeaders = ref([])
async function showTemplate() {
  try {
    tplHeaders.value = await deviceApi.importTemplate()
    tplOpen.value = true
  } catch (e) {
    toast.err(e)
  }
}

const fileInput = ref(null)
const importing = ref(false)
const importOpen = ref(false)
const importResult = ref(null)
function pickFile() {
  if (importing.value) return
  fileInput.value?.click()
}
async function onImportFile(evt) {
  const file = evt.target.files && evt.target.files[0]
  evt.target.value = ''
  if (!file) return
  if (!/\.xlsx$/i.test(file.name)) {
    toast.err('只支持 .xlsx 文件')
    return
  }
  importing.value = true
  try {
    importResult.value = await deviceApi.importFile(file)
    importOpen.value = true
    await refreshDevices()
    if (importResult.value.fail > 0) toast.err(`导入完成，${importResult.value.fail} 条失败`)
    else toast.ok(`导入完成，共 ${importResult.value.success} 条`)
  } catch (e) {
    toast.err(e)
  } finally {
    importing.value = false
  }
}

onMounted(async () => {
  loadSiteTypes().catch((e) => toast.err(e))
  loadDeviceTypes().catch((e) => toast.err(e))
  await Promise.all([refreshSites(), refreshDevices(), loadSiteOptions()])
})

watch(() => [route.query.tab, route.query.kw], ([nextTab, nextKw]) => {
  if (nextTab === 'device') {
    tab.value = 'device'
    filters.kw = typeof nextKw === 'string' ? nextKw : ''
    searchDevices()
  } else if (nextTab === 'site' || typeof nextKw === 'string') {
    tab.value = 'site'
    siteKw.value = typeof nextKw === 'string' ? nextKw : ''
    searchSites()
  }
})
</script>

<template>
  <div class="assets">
    <PageHead title="站点与设备">
      <template #actions>
        <button class="chip" :class="{ on: tab === 'site' }" type="button" @click="tab = 'site'">
          <AppIcon name="site" :size="15" />站点<span class="n">{{ siteTotal }}</span>
        </button>
        <button class="chip" :class="{ on: tab === 'device' }" type="button" @click="tab = 'device'">
          <AppIcon name="dashboard" :size="15" />设备<span class="n">{{ deviceTotal }}</span>
        </button>
      </template>
    </PageHead>

    <ExpandableStatsChart
      v-if="tab === 'site'"
      title="站点类型统计"
      :items="chartItems"
      note="当前页站点 · 点击展开"
    />
    <ExpandableStatsChart
      v-else
      title="设备类型统计"
      :items="chartItems"
      note="当前页设备 · 点击展开"
    />

    <div class="lg">
      <div class="lg-in">
        <!-- 站点 -->
        <template v-if="tab === 'site'">
          <div class="panel-head">
            <div class="row" style="gap: 10px">
              <div class="h2">站点台账</div>
              <span class="ink3">共 {{ siteTotal }} 个站点</span>
            </div>
            <span class="spacer" />
            <button class="btn btn--sm btn--ghost" type="button" @click="refreshSites">
              <AppIcon name="refresh" :size="14" />刷新
            </button>
            <button v-if="canSiteEdit" class="btn btn--sm btn--primary" type="button" @click="openSiteForm()">
              <AppIcon name="plus" :size="14" />新增站点
            </button>
          </div>

          <div class="filters asset-search">
            <label class="kwbox">
              <AppIcon name="search" :size="15" />
              <input v-model="siteKw" class="field" type="search" placeholder="站点编号 / 名称" aria-label="搜索站点" @keyup.enter="searchSites" />
            </label>
            <button class="btn btn--sm btn--primary" type="button" @click="searchSites">查询</button>
            <button v-if="siteKw" class="btn btn--sm btn--ghost" type="button" @click="siteKw = ''; searchSites()">重置</button>
          </div>
          <div class="tblwrap" :class="{ busy: siteLoading }" :aria-busy="siteLoading">
            <table class="tbl">
              <colgroup>
                <col style="width: 14%" /><col style="width: 21%" /><col style="width: 13%" />
                <col style="width: 22%" /><col style="width: 18%" /><col style="width: 12%" />
              </colgroup>
              <thead>
                <tr>
                  <th>站点编号</th><th>名称</th><th>类型</th><th>地址</th><th>备注</th><th class="right">操作</th>
                </tr>
              </thead>
              <tbody>
                <template v-if="siteLoading && !siteRows.length">
                  <tr v-for="n in 4" :key="'sk' + n">
                    <td colspan="6"><div class="skeleton" /></td>
                  </tr>
                </template>
                <tr v-else-if="!siteRows.length">
                  <td colspan="6" class="empty-cell">
                    <EmptyState icon="site" text="还没有站点，先新增一个站点">
                      <button v-if="canSiteEdit" class="btn btn--sm" type="button" @click="openSiteForm()">新增站点</button>
                    </EmptyState>
                  </td>
                </tr>
                <template v-else>
                  <tr v-for="row in siteRows" :key="row.id">
                    <td class="strong">{{ row.siteCode }}</td>
                  <td class="strong" :title="row.siteName">{{ row.siteName }}</td>
                  <td><span class="tag" :class="row.siteType === 'STATION' ? 'work' : ''">{{ siteTypeLabel(row.siteType) }}</span></td>
                  <td :title="row.address || ''">{{ row.address || '—' }}</td>
                  <td class="dim" :title="row.remark || ''">{{ row.remark || '—' }}</td>
                  <td>
                    <div v-if="canSiteEdit" class="acts">
                      <button class="btn btn--ghost btn--sm" type="button" @click="openSiteForm(row)">编辑</button>
                        <button class="btn btn--ghost btn--sm danger" type="button" @click="askDelete('site', row)">删除</button>
                      </div>
                      <span v-else class="dim">—</span>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
          </div>

          <div class="panel-foot">
            <span>站点编号与名称在新增后不可重复；删除前请确认站点下已无设备。</span>
            <PagerBar :page="sitePage" :pages="sitePages" :total="siteTotal" :size="siteSize" @go="goSitePage" />
          </div>
        </template>

        <!-- 设备 -->
        <template v-else>
          <div class="panel-head">
            <div class="row" style="gap: 10px">
              <div class="h2">设备清单</div>
              <span class="ink3">共 {{ deviceTotal }} 台设备</span>
            </div>
            <span class="spacer" />
            <button class="btn btn--sm btn--ghost" type="button" @click="refreshDevices">
              <AppIcon name="refresh" :size="14" />刷新
            </button>
            <button v-if="canImport" class="btn btn--sm" type="button" @click="showTemplate">
              <AppIcon name="download" :size="14" />下载模板
            </button>
            <button v-if="canImport" class="btn btn--sm" type="button" :disabled="importing" @click="pickFile">
              <AppIcon name="upload" :size="14" />{{ importing ? '导入中…' : '导入 xlsx' }}
            </button>
            <button v-if="canDeviceEdit" class="btn btn--sm btn--primary" type="button" @click="openDeviceForm()">
              <AppIcon name="plus" :size="14" />新增设备
            </button>
          </div>

          <div class="filters">
            <div class="kwbox">
              <AppIcon name="search" :size="15" />
              <input v-model="filters.kw" class="field" type="text" placeholder="设备编号 / 名称 / IP" aria-label="关键字" @keyup.enter="searchDevices" />
            </div>
            <select v-model="filters.siteId" class="field sel" aria-label="所属站点">
              <option value="">全部站点</option>
              <option v-for="s in siteOptions" :key="s.id" :value="s.id">{{ s.siteName }}</option>
            </select>
            <select v-model="filters.deviceType" class="field sel" aria-label="设备类型">
              <option value="">全部类型</option>
              <option v-for="d in deviceTypes" :key="d.dictCode" :value="d.dictCode">{{ d.dictName }}</option>
            </select>
            <button class="btn btn--sm" type="button" @click="searchDevices">查询</button>
            <button class="btn btn--sm btn--ghost" type="button" @click="resetFilters">重置</button>
          </div>

          <div class="tblwrap" :class="{ busy: deviceLoading }" :aria-busy="deviceLoading">
            <table class="tbl tbl--dev">
              <colgroup>
                <col style="width: 11%" /><col style="width: 14%" /><col style="width: 12%" />
                <col style="width: 14%" /><col style="width: 9%" /><col style="width: 10%" />
                <col style="width: 11%" /><col style="width: 9%" /><col style="width: 10%" />
              </colgroup>
              <thead>
                <tr>
                  <th>设备编号</th><th>名称</th><th>类型</th><th>所属站点</th><th>厂商</th><th>型号</th><th>IP</th><th>运行状态</th><th class="right">操作</th>
                </tr>
              </thead>
              <tbody>
                <template v-if="deviceLoading && !deviceRows.length">
                  <tr v-for="n in 4" :key="'dsk' + n">
                    <td colspan="9"><div class="skeleton" /></td>
                  </tr>
                </template>
                <tr v-else-if="!deviceRows.length">
                  <td colspan="9" class="empty-cell">
                    <EmptyState icon="dashboard" :text="filters.kw || filters.siteId || filters.deviceType ? '没有符合条件的设备' : '还没有设备，新增第一台设备'">
                      <button v-if="canDeviceEdit && !filters.kw && !filters.siteId && !filters.deviceType" class="btn btn--sm" type="button" @click="openDeviceForm()">新增设备</button>
                    </EmptyState>
                  </td>
                </tr>
                <template v-else>
                  <tr v-for="row in deviceRows" :key="row.id">
                    <td class="strong">{{ row.deviceCode }}</td>
                  <td class="strong" :title="row.deviceName">{{ row.deviceName }}</td>
                  <td><span class="tag">{{ deviceTypeLabel(row.deviceType) }}</span></td>
                  <td :title="siteNameOf(row.siteId)">{{ siteNameOf(row.siteId) }}</td>
                  <td :title="row.vendor || ''">{{ row.vendor || '—' }}</td>
                  <td :title="row.model || ''">{{ row.model || '—' }}</td>
                  <td class="ip">{{ row.ip || '—' }}</td>
                  <td><span class="tag" :class="runState(row.runState).cls">{{ runState(row.runState).text }}</span></td>
                  <td>
                    <div v-if="canDeviceEdit" class="acts">
                      <button class="btn btn--ghost btn--sm" type="button" @click="openDeviceForm(row)">编辑</button>
                        <button class="btn btn--ghost btn--sm danger" type="button" @click="askDelete('device', row)">删除</button>
                      </div>
                      <span v-else class="dim">—</span>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
          </div>

          <div class="panel-foot">
            <span>导入按设备编码写入；失败行会在结果里逐条列出。</span>
            <PagerBar :page="devicePage" :pages="devicePages" :total="deviceTotal" :size="deviceSize" @go="goDevicePage" />
          </div>
        </template>
      </div>
    </div>

    <input ref="fileInput" type="file" accept=".xlsx" class="hidden-file" @change="onImportFile" />

    <!-- 站点表单 -->
    <BaseModal v-model:open="siteOpen" :title="siteEditing ? '编辑站点' : '新增站点'">
      <div class="form-grid">
        <div class="form-item">
          <label for="site-code">站点编号 <span class="req">*</span></label>
          <input id="site-code" v-model="siteForm.siteCode" class="field" maxlength="32" placeholder="如 SD-001" />
        </div>
        <div class="form-item">
          <label for="site-name">站点名称 <span class="req">*</span></label>
          <input id="site-name" v-model="siteForm.siteName" class="field" maxlength="64" placeholder="如 龙泉变电站" />
        </div>
        <div class="form-item">
          <label for="site-type">站点类型 <span class="req">*</span></label>
          <select id="site-type" v-model="siteForm.siteType" class="field">
            <option v-for="d in siteTypes" :key="d.dictCode" :value="d.dictCode">{{ d.dictName }}</option>
          </select>
        </div>
        <div class="form-item">
          <label for="site-address">地址</label>
          <input id="site-address" v-model="siteForm.address" class="field" maxlength="255" placeholder="选填" />
        </div>
        <div class="form-item full">
          <label for="site-remark">备注</label>
          <textarea id="site-remark" v-model="siteForm.remark" class="field" maxlength="255" placeholder="选填，最多 255 字" />
        </div>
      </div>
      <template #foot>
        <button class="btn" type="button" @click="siteOpen = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!siteValid || siteSaving" @click="saveSite">
          {{ siteSaving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <!-- 设备表单 -->
    <BaseModal v-model:open="deviceOpen" :title="deviceEditing ? '编辑设备' : '新增设备'" wide>
      <div class="form-grid">
        <div class="form-item">
          <label for="dev-code">设备编号 <span class="req">*</span></label>
          <input id="dev-code" v-model="deviceForm.deviceCode" class="field" maxlength="64" placeholder="如 SDH-001" />
        </div>
        <div class="form-item">
          <label for="dev-name">设备名称 <span class="req">*</span></label>
          <input id="dev-name" v-model="deviceForm.deviceName" class="field" maxlength="64" placeholder="如 龙泉传输设备" />
        </div>
        <div class="form-item">
          <label for="dev-site">所属站点 <span class="req">*</span></label>
          <select id="dev-site" v-model="deviceForm.siteId" class="field">
            <option v-if="!siteOptions.length" value="">暂无站点，请先新增站点</option>
            <option v-for="s in siteOptions" :key="s.id" :value="s.id">{{ s.siteName }}（{{ s.siteCode }}）</option>
          </select>
        </div>
        <div class="form-item">
          <label for="dev-type">设备类型 <span class="req">*</span></label>
          <select id="dev-type" v-model="deviceForm.deviceType" class="field">
            <option v-for="d in deviceTypes" :key="d.dictCode" :value="d.dictCode">{{ d.dictName }}</option>
          </select>
        </div>
        <div class="form-item">
          <label for="dev-vendor">厂商</label>
          <input id="dev-vendor" v-model="deviceForm.vendor" class="field" maxlength="64" placeholder="如 华为" />
        </div>
        <div class="form-item">
          <label for="dev-model">型号</label>
          <input id="dev-model" v-model="deviceForm.model" class="field" maxlength="64" placeholder="如 OSN3500" />
        </div>
        <div class="form-item">
          <label for="dev-ip">IP 地址</label>
          <input id="dev-ip" v-model="deviceForm.ip" class="field" maxlength="64" placeholder="如 10.1.1.11" />
        </div>
        <div class="form-item">
          <label for="dev-state">运行状态</label>
          <select id="dev-state" v-model="deviceForm.runState" class="field">
            <option value="IN_USE">在运</option>
            <option value="MAINTENANCE">检修</option>
            <option value="DISABLED">停用</option>
          </select>
        </div>
        <div class="form-item full">
          <label for="dev-remark">备注</label>
          <textarea id="dev-remark" v-model="deviceForm.remark" class="field" maxlength="255" placeholder="选填，最多 255 字" />
        </div>
      </div>
      <template #foot>
        <button class="btn" type="button" @click="deviceOpen = false">取消</button>
        <button class="btn btn--primary" type="button" :disabled="!deviceValid || deviceSaving" @click="saveDevice">
          {{ deviceSaving ? '保存中…' : '保存' }}
        </button>
      </template>
    </BaseModal>

    <!-- 删除确认 -->
    <BaseModal v-model:open="confirm.open" :title="confirm.kind === 'site' ? '删除站点' : '删除设备'">
      <p class="sub">
        确认删除{{ confirm.kind === 'site' ? '站点' : '设备' }}「<span class="strong">{{ confirm.kind === 'site' ? confirm.row?.siteName : confirm.row?.deviceName }}</span>」？
      </p>
      <p class="ink3" style="margin-top: 8px">删除后该记录从台账移除，本页无法撤销。</p>
      <template #foot>
        <button class="btn" type="button" @click="confirm.open = false">取消</button>
        <button class="btn btn--danger" type="button" :disabled="confirm.busy" @click="doDelete">
          {{ confirm.busy ? '删除中…' : '删除' }}
        </button>
      </template>
    </BaseModal>

    <!-- 导入模板 -->
    <BaseModal v-model:open="tplOpen" title="设备导入模板">
      <p class="sub">新建 xlsx，第一行按下面顺序填写表头，从第二行开始填数据；站点编码必须是已有站点的编码。</p>
      <ol class="tpl-list">
        <li v-for="(h, i) in tplHeaders" :key="h">
          <span class="idx">{{ i + 1 }}</span>
          <span class="hd">{{ h }}</span>
          <span class="dim">第 {{ String.fromCharCode(65 + i) }} 列</span>
        </li>
      </ol>
      <template #foot>
        <button class="btn btn--primary" type="button" @click="tplOpen = false">知道了</button>
      </template>
    </BaseModal>

    <!-- 导入结果 -->
    <BaseModal v-model:open="importOpen" title="导入结果">
      <div v-if="importResult" class="col" style="gap: 14px">
        <div class="imp-stats">
          <div class="box">
            <div class="k">总行数</div>
            <div class="v">{{ importResult.total }}</div>
          </div>
          <div class="box ok">
            <div class="k">成功</div>
            <div class="v">{{ importResult.success }}</div>
          </div>
          <div class="box" :class="{ bad: importResult.fail > 0 }">
            <div class="k">失败</div>
            <div class="v">{{ importResult.fail }}</div>
          </div>
        </div>
        <div v-if="importResult.errors && importResult.errors.length" class="err-list app-scroll">
          <div v-for="(e, i) in importResult.errors" :key="i" class="err-row">
            <span class="tag crit">第 {{ e.row }} 行</span>
            <span class="msg">{{ e.message }}</span>
          </div>
        </div>
        <p v-else class="sub">所有行都已导入成功。</p>
      </div>
      <template #foot>
        <button class="btn btn--primary" type="button" @click="importOpen = false">关闭</button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.assets { display: flex; flex-direction: column; gap: 14px; min-height: 0; }
.chip .n { font-size: 11.5px; opacity: .72; font-variant-numeric: tabular-nums; }
.spacer { margin-left: auto; }
.panel-head { flex-wrap: wrap; row-gap: 8px; }
.panel-head .row .h2 { margin-right: 0; }
.assets > .lg > .lg-in { display:flex; flex-direction:column; gap:10px; }

.tblwrap { overflow: hidden; }
.tblwrap.busy { opacity: .55; transition: opacity .2s var(--ease); }
.tbl .right { text-align: right; }
.tbl--dev th, .tbl--dev td { padding: 0 10px; }
.empty-cell { height: auto !important; white-space: normal; overflow: visible; padding: 0 !important; }

.acts { display: flex; justify-content: flex-end; gap: 2px; }
.acts .btn { height: 26px; padding: 0 7px; font-size: 12px; }
.acts .btn.danger { color: #ffb3ad; }
.acts .btn.danger:hover { background: rgba(255, 69, 58, .16); }

.filters { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; padding: 0 18px 12px; }
.kwbox { position: relative; flex: 0 1 260px; min-width: 190px; }
.kwbox svg { position: absolute; left: 13px; top: 50%; transform: translateY(-50%); color: var(--ink3); pointer-events: none; }
.kwbox .field { padding-left: 36px; }
.sel { width: auto; min-width: 148px; flex: 0 0 auto; }
.hidden-file { display: none; }
.req { color: #ff9d95; }

.tpl-list { list-style: none; display: flex; flex-direction: column; gap: 8px; margin-top: 14px; }
.tpl-list li { display: flex; align-items: center; gap: 10px; padding: 9px 12px; border-radius: var(--r-md); background: rgba(255, 255, 255, .05); border: 1px solid var(--edge-soft); font-size: 13px; }
.tpl-list .idx { display: grid; place-items: center; width: 20px; height: 20px; border-radius: 6px; background: rgba(10, 132, 255, .22); color: #9ccbff; font-size: 11.5px; font-weight: 600; }
.tpl-list .hd { font-weight: 600; color: var(--ink); }
.tpl-list li .dim { margin-left: auto; font-size: 11.5px; }

.imp-stats { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; }
.imp-stats .box { padding: 12px 14px; border-radius: var(--r-md); background: rgba(255, 255, 255, .05); border: 1px solid var(--edge-soft); }
.imp-stats .k { font-size: 12px; color: var(--ink3); }
.imp-stats .v { font-size: 24px; font-weight: 650; font-variant-numeric: tabular-nums; line-height: 1.3; }
.imp-stats .ok .v { color: #8ee3a8; }
.imp-stats .bad .v { color: #ff9d95; }

.err-list { display: flex; flex-direction: column; gap: 6px; max-height: 240px; padding-right: 4px; }
.err-row { display: flex; align-items: flex-start; gap: 10px; font-size: 12.5px; color: var(--ink2); }
.err-row .msg { line-height: 1.6; padding-top: 2px; word-break: break-all; }
.ip { font-variant-numeric: tabular-nums; }
</style>
