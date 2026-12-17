<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { kbApi } from '@/api/endpoints'
import { toast } from '@/composables/useToast'
import PageHead from '@/components/PageHead.vue'
import AppIcon from '@/components/AppIcon.vue'
import BaseModal from '@/components/BaseModal.vue'
import EmptyState from '@/components/EmptyState.vue'

const loading = ref(true)
const docs = ref([])
const selectedName = ref('')
const detail = ref(null)
const isNew = ref(false)
const saving = ref(false)
const deleting = ref(false)
const draftName = ref('')
const draftContent = ref('')
const baseline = ref('')
const updatedAt = ref('')
const nameError = ref('')

const newOpen = ref(false)
const newName = ref('')
const deleteOpen = ref(false)
const leaveOpen = ref(false)
const pendingDoc = ref(null)

const NAME_RE = /^[A-Za-z0-9\u4e00-\u9fff_\-（）()]{1,60}\.md$/
const CLAUSE_RE = /^第[一二三四五六七八九十百零0-9]+条/m

const totalClauses = computed(() => docs.value.reduce((s, d) => s + (d.clauses || 0), 0))
const dirty = computed(() => {
  if (isNew.value) return draftContent.value.trim().length > 0
  return draftName.value !== (detail.value?.name || '') || draftContent.value !== baseline.value
})
const draftClauses = computed(() => (draftContent.value.match(/^第[一二三四五六七八九十百零0-9]+条/gm) || []).length)
const canSave = computed(() => {
  if (saving.value || !draftName.value.trim() || !draftContent.value.trim()) return false
  if (!CLAUSE_RE.test(draftContent.value)) return false
  if (isNew.value && !NAME_RE.test(draftName.value.trim())) return false
  return dirty.value
})

function applyDetail(d) {
  detail.value = d
  draftName.value = d.name
  draftContent.value = d.content || ''
  baseline.value = d.content || ''
  isNew.value = false
  nameError.value = ''
}

async function load(keepName) {
  loading.value = true
  try {
    const list = await kbApi.list()
    docs.value = Array.isArray(list) ? list : []
    const target = keepName || (docs.value.some((d) => d.name === selectedName.value) ? selectedName.value : docs.value[0]?.name)
    if (target) {
      const d = await kbApi.detail(target)
      selectedName.value = d.name
      applyDetail(d)
    } else {
      selectedName.value = ''
      detail.value = null
      draftName.value = ''
      draftContent.value = ''
      baseline.value = ''
      isNew.value = false
    }
    updatedAt.value = new Date().toTimeString().slice(0, 5)
  } catch (e) {
    toast.err(e)
  } finally {
    loading.value = false
  }
}

async function selectDoc(d) {
  if (d.name === selectedName.value && !isNew.value) return
  if (dirty.value) {
    pendingDoc.value = d
    leaveOpen.value = true
    return
  }
  await openDoc(d.name)
}

async function openDoc(name) {
  try {
    const d = await kbApi.detail(name)
    selectedName.value = d.name
    applyDetail(d)
  } catch (e) {
    toast.err(e)
  }
}

function confirmLeave() {
  const target = pendingDoc.value
  leaveOpen.value = false
  pendingDoc.value = null
  if (target) openDoc(target.name)
}

function openNew() {
  newName.value = ''
  nameError.value = ''
  newOpen.value = true
}

function startNew() {
  const name = newName.value.trim()
  if (!NAME_RE.test(name)) {
    nameError.value = '文件名需以 .md 结尾，只允许中英文、数字、括号、下划线、短横线，最长 60 个字符'
    return
  }
  if (docs.value.some((d) => d.name === name)) {
    nameError.value = '已存在同名文档，请直接打开编辑或换一个文件名'
    return
  }
  const title = name.replace(/\.md$/i, '')
  selectedName.value = ''
  detail.value = null
  isNew.value = true
  draftName.value = name
  draftContent.value = `# ${title}\n\n第一条 条款标题\n在这里填写条款正文内容。\n`
  baseline.value = ''
  nameError.value = ''
  newOpen.value = false
}

async function save() {
  const name = draftName.value.trim()
  if (!CLAUSE_RE.test(draftContent.value)) {
    toast.err('文档至少要有一条以「第X条」开头的条款，否则问答检索无法切分')
    return
  }
  if (isNew.value && !NAME_RE.test(name)) {
    toast.err(nameError.value || '文件名不合法')
    return
  }
  if (saving.value) return
  saving.value = true
  try {
    const saved = await kbApi.save(name, draftContent.value)
    toast.ok(isNew.value ? '文档已创建并生效' : '文档已保存，知识库已热重载')
    selectedName.value = saved.name
    applyDetail(saved)
    const list = await kbApi.list()
    docs.value = Array.isArray(list) ? list : docs.value
    updatedAt.value = new Date().toTimeString().slice(0, 5)
  } catch (e) {
    toast.err(e)
  } finally {
    saving.value = false
  }
}

function resetDraft() {
  if (isNew.value) {
    isNew.value = false
    draftName.value = ''
    draftContent.value = ''
    const first = docs.value[0]
    if (first) openDoc(first.name)
  } else if (detail.value) {
    draftContent.value = baseline.value
  }
}

async function doDelete() {
  if (!detail.value || deleting.value) return
  deleting.value = true
  try {
    await kbApi.remove(detail.value.name)
    toast.ok('文档已删除，知识库已热重载')
    deleteOpen.value = false
    selectedName.value = ''
    await load()
  } catch (e) {
    toast.err(e)
  } finally {
    deleting.value = false
  }
}

onMounted(() => load())
</script>

<template>
  <div class="kb">
    <PageHead title="知识库管理">
      <template #meta>
        <span>共 {{ docs.length }} 份文档 · {{ totalClauses }} 条条款</span>
        <span v-if="updatedAt"> · 更新 {{ updatedAt }}</span>
      </template>
      <template #actions>
        <button class="btn btn--ghost" type="button" @click="load(selectedName)">
          <AppIcon name="refresh" :size="15" />刷新
        </button>
        <button class="btn btn--primary" type="button" @click="openNew">
          <AppIcon name="plus" :size="15" />新建文档
        </button>
      </template>
    </PageHead>

    <div v-if="loading" class="lg kb-card">
      <div class="lg-in" style="padding: 22px">
        <div class="skeleton" style="width: 32%; height: 14px; margin-bottom: 14px" />
        <div class="skeleton" style="width: 100%; height: 300px; border-radius: 12px" />
      </div>
    </div>

    <div v-else class="kb-grid">
      <section class="lg kb-card">
        <div class="lg-in kb-side">
          <div class="panel-head">
            <div class="h2">语料文档</div>
            <span class="ink3" style="font-size: 12px">regulations/*.md</span>
          </div>
          <div class="kb-list">
            <button
              v-for="d in docs"
              :key="d.name"
              type="button"
              class="kb-item"
              :class="{ on: !isNew && d.name === selectedName }"
              @click="selectDoc(d)"
            >
              <div class="kb-item-top">
                <span class="kb-item-title">{{ d.title || d.name }}</span>
                <span class="tag">{{ d.clauses }} 条</span>
              </div>
              <div class="kb-item-sub">{{ d.name }}</div>
              <div class="kb-item-sub">{{ d.size }} 字节 · {{ d.updatedAt }}</div>
            </button>
            <EmptyState v-if="!docs.length && !isNew" text="还没有语料文档，点击右上角新建" icon="book" />
          </div>
        </div>
      </section>

      <section class="lg kb-card">
        <div class="lg-in kb-editor">
          <div class="panel-head kb-ed-head">
            <div class="h2">{{ isNew ? '新建知识库文档' : (detail?.title || '文档编辑') }}</div>
            <span v-if="!isNew && detail" class="ink3" style="font-size: 12px">{{ detail.name }} · {{ detail.clauses }} 条 · {{ detail.size }} 字节</span>
            <span v-if="isNew" class="tag warn">未保存</span>
            <span v-else-if="dirty" class="tag warn">有未保存修改</span>
            <span class="spacer" />
            <span class="ink3" style="font-size: 12px">当前草稿 {{ draftClauses }} 条</span>
          </div>

          <div v-if="isNew || detail" class="kb-body">
            <div class="kb-info">
              <span class="ink3">文件名</span>
              <span class="strong">{{ draftName }}</span>
              <span class="ink3" style="margin-left: 10px">以「第X条」作为条款切分标记；保存后自动热重载检索器并清空问答缓存。</span>
            </div>
            <textarea
              v-model="draftContent"
              class="field kb-textarea"
              spellcheck="false"
              placeholder="在这里编辑 Markdown 语料，每条以「第一条 …」开头"
            />
            <div v-if="!CLAUSE_RE.test(draftContent)" class="kb-warn">
              <AppIcon name="warning" :size="14" />至少需要一条以「第X条」开头的条款才能保存
            </div>
            <div class="kb-actions">
              <button v-if="dirty" class="btn btn--ghost" type="button" @click="resetDraft">放弃修改</button>
              <span class="spacer" />
              <button v-if="!isNew && detail" class="btn btn--ghost danger" type="button" @click="deleteOpen = true">删除文档</button>
              <button class="btn btn--primary" type="button" :disabled="!canSave" @click="save">
                {{ saving ? '保存中…' : (isNew ? '创建文档' : '保存并生效') }}
              </button>
            </div>
          </div>
          <EmptyState v-else text="从左侧选择一份语料文档，或点击右上角新建" icon="book" />
        </div>
      </section>
    </div>

    <BaseModal v-model:open="newOpen" title="新建知识库文档">
      <div class="form-grid">
        <div class="form-item full">
          <label for="kb-name">文件名 <span class="req">*</span></label>
          <input id="kb-name" v-model="newName" class="field" maxlength="63" placeholder="如 设备手册-视频会议终端.md" @keyup.enter="startNew" />
        </div>
        <div class="form-item full">
          <span class="ink3" style="font-size: 12px">将使用标准模板创建，可在编辑器中继续修改；文件名需以 .md 结尾，不能包含路径分隔符。</span>
          <span v-if="nameError" class="tag crit" style="margin-top: 6px">{{ nameError }}</span>
        </div>
      </div>
      <template #foot>
        <button class="btn" type="button" @click="newOpen = false">取消</button>
        <button class="btn btn--primary" type="button" @click="startNew">创建草稿</button>
      </template>
    </BaseModal>

    <BaseModal v-model:open="deleteOpen" title="删除知识库文档">
      <p class="sub">确认删除文档「<span class="strong">{{ detail?.name }}</span>」？</p>
      <p class="ink3" style="margin-top: 8px">删除后该文档中的 {{ detail?.clauses || 0 }} 条条款将立即退出检索，问答缓存也会被清空，无法在本页撤销。</p>
      <template #foot>
        <button class="btn" type="button" @click="deleteOpen = false">取消</button>
        <button class="btn btn--danger" type="button" :disabled="deleting" @click="doDelete">
          {{ deleting ? '删除中…' : '删除' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal v-model:open="leaveOpen" title="放弃未保存的修改？">
      <p class="sub">当前文档有未保存的修改，切换后这些修改将丢失。</p>
      <template #foot>
        <button class="btn" type="button" @click="leaveOpen = false">继续编辑</button>
        <button class="btn btn--danger" type="button" @click="confirmLeave">放弃并切换</button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.kb { display: flex; flex-direction: column; gap: 14px; flex: 0 0 auto; min-width: 0 }
.kb-card { min-width: 0 }
.kb-grid { display: grid; grid-template-columns: minmax(250px, 320px) minmax(0, 1fr); gap: 14px; align-items: start }
.kb-side { display: flex; flex-direction: column; min-height: 0 }
.kb-list { padding: 0 10px 12px; display: flex; flex-direction: column; gap: 8px; max-height: 640px; overflow-y: auto }
.kb-item {
  width: 100%; text-align: left; border: 1px solid var(--edge-soft); background: rgba(255, 255, 255, .03);
  border-radius: 11px; padding: 10px 12px; color: var(--ink); cursor: pointer;
  transition: border-color .18s var(--ease), background .18s var(--ease);
  display: flex; flex-direction: column; gap: 4px;
}
.kb-item:hover { border-color: rgba(255, 255, 255, .28); background: rgba(255, 255, 255, .055) }
.kb-item.on { border-color: rgba(10, 132, 255, .75); background: rgba(10, 132, 255, .12) }
.kb-item-top { display: flex; align-items: center; gap: 8px }
.kb-item-title { font-size: 13px; font-weight: 600; line-height: 1.4; flex: 1; min-width: 0 }
.kb-item-sub { font-size: 11.5px; color: var(--ink3); overflow: hidden; text-overflow: ellipsis; white-space: nowrap }
.kb-editor { display: flex; flex-direction: column; min-height: 0 }
.kb-ed-head { flex-wrap: wrap; row-gap: 6px }
.kb-body { padding: 0 16px 16px; display: flex; flex-direction: column; gap: 10px }
.kb-info { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; font-size: 12px; line-height: 1.6 }
.kb-textarea {
  width: 100%; min-height: 430px; resize: vertical; line-height: 1.75; font-size: 13px;
  font-family: Consolas, "Microsoft YaHei", ui-monospace, monospace;
  padding: 12px 14px; white-space: pre-wrap;
}
.kb-warn { display: inline-flex; align-items: center; gap: 6px; color: #ffc978; font-size: 12px }
.kb-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap }
.kb-actions .danger { color: #ff9d95 }
@media (max-width: 900px) {
  .kb-grid { grid-template-columns: 1fr }
  .kb-list { max-height: 260px }
}
</style>