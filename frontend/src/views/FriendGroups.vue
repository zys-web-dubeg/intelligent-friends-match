<template>
  <AppLayout>
    <main class="friend-groups-page">
      <header class="groups-header">
        <div class="header-copy">
          <span class="eyebrow">我的伙伴空间</span>
          <h1>好友分组</h1>
          <p>把伙伴放进合适的分组，让每一次相约更轻松。</p>
        </div>
        <div class="header-actions">
          <el-button :loading="loading" :disabled="mutationBusy || editDialogVisible" @click="loadGroups">刷新</el-button>
          <el-button type="primary" :disabled="loading || mutationBusy || !loaded || groups.length >= 30" @click="openCreate">
            <i class="fa-solid fa-plus" aria-hidden="true"></i><span>新建分组</span>
          </el-button>
        </div>
      </header>

      <RouterLink class="all-partners" :to="{ path: '/partners', query: { tab: 'my-partners' } }">
        <span class="all-icon"><i class="fa-solid fa-users" aria-hidden="true"></i></span>
        <span><strong>全部伙伴</strong><small>查看所有已建立关系的伙伴</small></span>
        <i class="fa-solid fa-arrow-right" aria-hidden="true"></i>
      </RouterLink>

      <div v-if="loadError" class="error-panel" role="alert">
        <span>{{ loadError }}</span>
        <el-button :disabled="loading || mutationBusy" @click="loadGroups">重新加载</el-button>
      </div>
      <div v-if="loading && !loaded" class="loading-panel" role="status">正在整理你的分组…</div>

      <template v-if="loaded">
        <section v-for="section in sections" :key="section.key" class="group-section" :aria-labelledby="section.key">
          <div class="section-heading">
            <div>
              <h2 :id="section.key">{{ section.title }} <span>{{ section.groups.length }}</span></h2>
              <p>{{ section.description }}</p>
            </div>
            <span v-if="section.key === 'custom-groups'" class="group-quota">共 {{ groups.length }} / 30 个分组</span>
          </div>
          <div v-if="section.groups.length" class="group-grid">
            <article v-for="group in section.groups" :key="String(group.id)" class="group-card">
              <RouterLink class="group-link" :to="{ path: '/partners', query: { tab: 'my-partners', group: String(group.id) } }">
                <div class="card-top">
                  <span class="folder-icon"><i class="fa-solid fa-folder-open" aria-hidden="true"></i></span>
                  <span v-if="group.isDefault" class="default-badge">固定分组</span>
                  <i v-else class="fa-solid fa-arrow-up-right-from-square card-arrow" aria-hidden="true"></i>
                </div>
                <h3>{{ group.name }}</h3>
                <p><strong>{{ group.memberCount ?? 0 }}</strong> 位伙伴</p>
              </RouterLink>
              <div v-if="!group.isDefault" class="card-actions">
                <el-button text :disabled="loading || mutationBusy" @click="openRename(group)">重命名</el-button>
                <el-button text type="danger" :loading="deletingId === group.id" :disabled="loading || mutationBusy" @click="removeGroup(group)">删除</el-button>
              </div>
              <div v-else class="fixed-note">默认分组名称固定，不可删除</div>
            </article>
          </div>
          <div v-else class="empty-panel">
            <i class="fa-regular fa-folder-open" aria-hidden="true"></i>
            <p>还没有自定义分组</p>
            <span>为一起成长的伙伴，创建一个专属空间。</span>
            <el-button :disabled="loading || mutationBusy" @click="openCreate">创建第一个分组</el-button>
          </div>
        </section>
        <p class="page-note">每位伙伴可以加入多个分组。5 个默认分组计入 30 个分组上限；删除自定义分组会保留伙伴关系。</p>
      </template>
    </main>

    <el-dialog
      v-model="editDialogVisible"
      class="friend-group-editor-dialog"
      :title="editingGroup ? '重命名分组' : '新建分组'"
      width="min(460px, 92vw)"
      append-to-body
      :show-close="!savingGroup"
      :close-on-click-modal="!savingGroup"
      :close-on-press-escape="!savingGroup"
      @opened="nameInput?.focus()"
    >
      <form @submit.prevent="saveGroup">
        <label class="name-label" for="friend-group-name">分组名称</label>
        <el-input
          id="friend-group-name"
          ref="nameInput"
          v-model="groupName"
          :disabled="savingGroup"
          placeholder="输入 1–20 个字符"
          autocomplete="off"
        />
        <p class="name-hint">名称不可重复 <span :class="{ invalid: nameLength > 20 }">{{ nameLength }} / 20</span></p>
        <p v-if="editError" class="edit-error" role="alert">{{ editError }}</p>
      </form>
      <template #footer>
        <el-button :disabled="savingGroup" @click="editDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingGroup" :disabled="nameLength < 1 || nameLength > 20" @click="saveGroup">保存</el-button>
      </template>
    </el-dialog>
  </AppLayout>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppLayout from '@/layouts/AppLayout.vue'
import { createFriendGroup, deleteFriendGroup, getFriendGroups, renameFriendGroup } from '@/api/friendGroupService'

const groups = ref([])
const loading = ref(false)
const loaded = ref(false)
const loadError = ref('')
const editingGroup = ref(null)
const editorOpen = ref(false)
const groupName = ref('')
const nameInput = ref(null)
const editError = ref('')
const savingGroup = ref(false)
const deletingId = ref(null)
let requestVersion = 0
let active = true

const mutationBusy = computed(() => savingGroup.value || deletingId.value !== null)
const nameLength = computed(() => Array.from(groupName.value.trim()).length)
const editDialogVisible = computed({
  get: () => editorOpen.value,
  set: (visible) => { if (!savingGroup.value) editorOpen.value = visible },
})
const sections = computed(() => [
  { key: 'default-groups', title: '默认分组', description: '五个固定空间，选择伙伴后即可加入。', groups: groups.value.filter((group) => group.isDefault) },
  { key: 'custom-groups', title: '自定义分组', description: '按你的习惯，整理每一段伙伴关系。', groups: groups.value.filter((group) => !group.isDefault) },
])

const loadGroups = async () => {
  const currentVersion = ++requestVersion
  loading.value = true
  loadError.value = ''
  try {
    const response = await getFriendGroups()
    if (!active || currentVersion !== requestVersion) return
    if (!Array.isArray(response?.data)) throw new Error('分组数据格式异常，请重新加载。')
    groups.value = [...response.data].sort((firstGroup, secondGroup) => firstGroup.sortOrder - secondGroup.sortOrder)
    loaded.value = true
  } catch (error) {
    if (active && currentVersion === requestVersion) loadError.value = error.message || '加载分组失败，请重试。'
  } finally {
    if (active && currentVersion === requestVersion) loading.value = false
  }
}

const openCreate = () => {
  if (loading.value || mutationBusy.value || !loaded.value) return
  if (groups.value.length >= 30) {
    ElMessage.warning('最多可拥有 30 个分组，包含 5 个默认分组')
    return
  }
  editingGroup.value = null
  groupName.value = ''
  editError.value = ''
  editorOpen.value = true
}

const openRename = (group) => {
  if (group.isDefault || loading.value || mutationBusy.value) return
  editingGroup.value = group
  groupName.value = group.name
  editError.value = ''
  editorOpen.value = true
}

const saveGroup = async () => {
  if (!editorOpen.value || mutationBusy.value) return
  const trimmedName = groupName.value.trim()
  if (nameLength.value < 1 || nameLength.value > 20) {
    editError.value = '分组名称需为 1–20 个字符。'
    return
  }
  if (trimmedName === '全部伙伴') {
    editError.value = '“全部伙伴”是系统筛选项，请换一个名称。'
    return
  }
  if (groups.value.some((group) => group.name === trimmedName && group.id !== editingGroup.value?.id)) {
    editError.value = '已存在同名分组，请换一个名称。'
    return
  }
  if (editingGroup.value?.isDefault) return
  savingGroup.value = true
  editError.value = ''
  try {
    if (editingGroup.value) await renameFriendGroup(editingGroup.value.id, trimmedName)
    else await createFriendGroup(trimmedName)
    if (!active) return
    editorOpen.value = false
    ElMessage.success(editingGroup.value ? '分组名称已更新' : '分组已创建')
    await loadGroups()
  } catch (error) {
    if (active) editError.value = error.message || '保存分组失败，请重试。'
  } finally {
    savingGroup.value = false
  }
}

const removeGroup = async (group) => {
  if (group.isDefault || loading.value || mutationBusy.value) return
  deletingId.value = group.id
  try {
    await ElMessageBox.confirm('删除“' + group.name + '”后，仅移除该分组和分组内的归类记录，伙伴关系会保留。', '删除分组', {
      confirmButtonText: '删除分组',
      cancelButtonText: '取消',
      type: 'warning',
      customClass: 'friend-group-delete-confirm',
    })
    if (!active) return
    await deleteFriendGroup(group.id)
    if (!active) return
    groups.value = groups.value.filter((existingGroup) => String(existingGroup.id) !== String(group.id))
    ElMessage.success('分组已删除，伙伴关系已保留')
    await loadGroups()
  } catch (error) {
    if (active && error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '删除分组失败，请重试。')
  } finally {
    deletingId.value = null
  }
}

onMounted(loadGroups)
onBeforeUnmount(() => { active = false; requestVersion += 1 })
</script>

<style scoped>
.friend-groups-page { max-width: 1180px; margin: 0 auto; padding: 36px 32px 48px; color: #e2e8f0; }
.groups-header { display: flex; justify-content: space-between; align-items: center; gap: 24px; margin-bottom: 28px; }
.eyebrow { color: #79dcca; font-size: 12px; letter-spacing: 2px; }
.header-copy h1 { margin: 8px 0 10px; font-size: 30px; }
.header-copy p, .section-heading p { margin: 0; color: #91a5bf; font-size: 14px; line-height: 1.7; }
.header-actions { display: flex; flex-shrink: 0; align-items: center; }
.header-actions .fa-plus { margin-right: 8px; }
.all-partners { display: flex; align-items: center; gap: 18px; padding: 24px; border: 1px solid #335370; border-radius: 18px; background: linear-gradient(120deg, #1c344e, #16253c); color: #e2e8f0; text-decoration: none; transition: border-color .2s; }
.all-partners:hover { border-color: #7dd3fc; }
.all-icon, .folder-icon { display: inline-flex; align-items: center; justify-content: center; width: 44px; height: 44px; border-radius: 12px; background: #233f58; color: #7dd3fc; font-size: 20px; }
.all-partners strong, .all-partners small { display: block; }
.all-partners strong { margin-bottom: 6px; font-size: 18px; }
.all-partners small { color: #a9bad0; font-size: 13px; }
.all-partners > .fa-arrow-right { margin-left: auto; color: #7dd3fc; }
.group-section { margin-top: 32px; }
.section-heading { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 16px; }
.section-heading h2 { margin: 0 0 7px; font-size: 18px; }
.section-heading h2 span { margin-left: 8px; color: #91a5bf; font-size: 13px; font-weight: 400; }
.group-quota { flex-shrink: 0; color: #91a5bf; font-size: 12px; }
.group-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(215px, 1fr)); gap: 16px; }
.group-card { min-width: 0; overflow: hidden; border: 1px solid #2b3b54; border-radius: 16px; background: #162238; transition: border-color .2s, transform .2s; }
.group-card:hover { border-color: #426c8e; transform: translateY(-2px); }
.group-link { display: block; padding: 20px; color: inherit; text-decoration: none; }
.card-top { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.folder-icon { width: 38px; height: 38px; font-size: 17px; }
.default-badge { padding: 4px 8px; border: 1px solid #31574f; border-radius: 6px; background: #193b39; color: #79dcca; font-size: 11px; }
.card-arrow { color: #7690ad; font-size: 12px; }
.group-link h3 { margin: 18px 0 12px; font-size: 17px; overflow-wrap: anywhere; }
.group-link p { margin: 0; color: #91a5bf; font-size: 13px; }
.group-link p strong { margin-right: 4px; color: #e2e8f0; font-size: 22px; font-weight: 500; }
.card-actions, .fixed-note { display: flex; align-items: center; justify-content: flex-end; min-height: 43px; padding: 0 12px; border-top: 1px solid #26374e; }
.fixed-note { justify-content: flex-start; padding: 0 20px; color: #8196b0; font-size: 11px; }
.empty-panel, .loading-panel { display: flex; flex-direction: column; align-items: center; gap: 14px; padding: 36px 20px; border: 1px dashed #33455f; border-radius: 16px; color: #91a5bf; text-align: center; }
.empty-panel > i { color: #7dd3fc; font-size: 30px; }
.empty-panel p { margin: 0; color: #cbd5e1; }
.empty-panel span { font-size: 13px; }
.loading-panel { margin-top: 24px; }
.error-panel { display: flex; justify-content: space-between; align-items: center; gap: 16px; margin-top: 20px; padding: 16px; border: 1px solid #795254; border-radius: 12px; background: #362832; color: #fecaca; }
.page-note { margin: 28px 0 0; color: #91a5bf; font-size: 12px; line-height: 1.8; }
.name-label { display: block; margin-bottom: 10px; color: #cbd5e1; }
.name-hint { display: flex; justify-content: space-between; color: #91a5bf; font-size: 12px; }
.name-hint .invalid, .edit-error { color: #fca5a5; }
.edit-error { line-height: 1.6; }
.friend-groups-page { --el-color-primary: #38bdf8; --el-fill-color-blank: #162238; --el-text-color-regular: #cbd5e1; --el-border-color: #33455f; }
:global(.friend-group-editor-dialog), :global(.friend-group-delete-confirm) {
  --el-bg-color: #1a2940;
  --el-dialog-bg-color: #1a2940;
  --el-messagebox-bg-color: #1a2940;
  --el-text-color-primary: #e2e8f0;
  --el-text-color-regular: #cbd5e1;
  --el-border-color: #33455f;
  --el-fill-color-blank: #142238;
  --el-color-primary: #38bdf8;
  border: 1px solid #33455f;
  border-radius: 18px;
}
@media (max-width: 720px) {
  .friend-groups-page { padding: 24px 18px 36px; }
  .groups-header { align-items: flex-start; flex-direction: column; gap: 18px; }
  .group-grid { grid-template-columns: repeat(auto-fill, minmax(190px, 1fr)); }
  .section-heading { align-items: flex-start; }
  .all-partners { padding: 20px 16px; gap: 12px; }
}
@media (prefers-reduced-motion: reduce) { .group-card { transition: none; } .group-card:hover { transform: none; } }
</style>
