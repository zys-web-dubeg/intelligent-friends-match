<template>
  <section class="team-collaboration tc-announcements" aria-label="队伍公告" :aria-busy="loading">
    <header class="tc-header">
      <div class="tc-heading">
        <span class="tc-heading-icon" aria-hidden="true"><i class="fa-solid fa-bullhorn"></i></span>
        <div>
          <h3>队伍公告 <span class="tc-count">{{ announcements.length }}</span></h3>
          <p>集中查看队伍的重要消息</p>
        </div>
      </div>
      <div class="tc-actions">
        <el-button :disabled="loading || busy" @click="loadAnnouncements">刷新</el-button>
        <el-button v-if="canManage" type="primary" :disabled="loading || busy || !!loadError" @click="openEditor()">发布公告</el-button>
      </div>
    </header>

    <p v-if="actionError" class="tc-error" role="alert">{{ actionError }}</p>
    <div v-if="loading" class="tc-state" role="status">正在加载公告…</div>
    <div v-else-if="loadError" class="tc-state tc-state-error" role="alert">
      <p>{{ loadError }}</p>
      <el-button @click="loadAnnouncements">重新加载</el-button>
    </div>
    <div v-else-if="!announcements.length" class="tc-state">
      <i class="fa-regular fa-clipboard" aria-hidden="true"></i>
      <p>暂无队伍公告</p>
      <span>{{ canManage ? '发布第一条公告，让成员及时了解安排。' : '队伍的重要消息会显示在这里。' }}</span>
    </div>
    <div v-else class="tc-list">
      <article v-for="announcement in announcements" :key="announcement.id" class="tc-item" :class="{ 'is-pinned': announcement.pinned }">
        <div class="tc-item-heading">
          <h4 class="tc-text">{{ announcement.title }}</h4>
          <span v-if="announcement.pinned" class="tc-badge is-pinned">置顶</span>
        </div>
        <p class="tc-text tc-content">{{ announcement.content }}</p>
        <div class="tc-meta">
          <span>发布人：{{ memberName(announcement.authorId) }}</span>
          <span>发布于 {{ formatTime(announcement.createTime) }}</span>
          <span v-if="announcement.updateTime && announcement.updateTime !== announcement.createTime">更新于 {{ formatTime(announcement.updateTime) }}</span>
        </div>
        <div v-if="canManage" class="tc-item-actions">
          <el-button size="small" :loading="pendingAction === `pin:${announcement.id}`" :disabled="busy" @click="togglePinned(announcement)">
            {{ announcement.pinned ? '取消置顶' : '置顶' }}
          </el-button>
          <el-button size="small" :disabled="busy" @click="openEditor(announcement)">编辑</el-button>
          <el-button size="small" type="danger" plain :loading="pendingAction === `delete:${announcement.id}`" :disabled="busy" @click="removeAnnouncement(announcement)">删除</el-button>
        </div>
      </article>
    </div>

    <el-dialog
      v-model="editorVisible"
      class="team-collaboration-dialog"
      :title="editingId === null ? '发布公告' : '编辑公告'"
      width="min(600px, 92vw)"
      append-to-body
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
    >
      <el-form :model="form" label-position="top" :disabled="saving || !canManage" @submit.prevent="saveAnnouncement">
        <el-form-item :label="`公告标题（${characterCount(form.title)} / 100）`" required>
          <el-input :model-value="form.title" placeholder="1–100 个字符" aria-label="公告标题" @update:model-value="updateFormText('title', $event, 100)" />
        </el-form-item>
        <el-form-item :label="`公告内容（${characterCount(form.content)} / 10000）`" required>
          <el-input :model-value="form.content" type="textarea" :rows="7" placeholder="写下需要同步给成员的消息" aria-label="公告内容" @update:model-value="updateFormText('content', $event, 10000)" />
        </el-form-item>
        <el-form-item label="置顶设置">
          <el-switch v-model="form.pinned" active-text="置顶此公告" />
        </el-form-item>
      </el-form>
      <p v-if="formError" class="tc-error" role="alert">{{ formError }}</p>
      <template #footer>
        <el-button :disabled="saving" @click="editorVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!canManage" @click="saveAnnouncement">{{ editingId === null ? '发布' : '保存' }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { createTeamAnnouncement, deleteTeamAnnouncement, getTeamAnnouncements, updateTeamAnnouncement } from '@/api/teamCollaborationService'
import '@/styles/team-collaboration.css'

const props = defineProps({
  teamId: { type: [String, Number], required: true },
  currentUserId: { type: [String, Number], required: true },
  members: { type: Array, default: () => [] },
  canManage: { type: Boolean, default: false },
})

const announcements = ref([])
const loading = ref(false)
const loadError = ref('')
const actionError = ref('')
const pendingAction = ref('')
const saving = ref(false)
const editorVisible = ref(false)
const editingId = ref(null)
const formError = ref('')
const form = reactive({ title: '', content: '', pinned: false })
const busy = computed(() => saving.value || !!pendingAction.value)
let contextVersion = 0
let loadVersion = 0

const sameId = (firstId, secondId) => firstId != null && secondId != null && String(firstId) === String(secondId)
const memberName = (userId) => props.members.find((member) => sameId(member.userId, userId))?.nickname || `用户 ${userId ?? '未知'}`
const errorMessage = (error, fallback) => error.response?.data?.description || error.response?.data?.message || error.message || fallback
const characterCount = (value) => Array.from(value).length
const updateFormText = (field, value, maxLength) => {
  form[field] = Array.from(value).slice(0, maxLength).join('')
}
const formatTime = (value) => {
  if (!value) return '时间未知'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '时间未知' : date.toLocaleString('zh-CN', { hour12: false })
}

const loadAnnouncements = async () => {
  const currentContext = contextVersion
  const currentLoad = ++loadVersion
  loading.value = true
  loadError.value = ''
  actionError.value = ''
  try {
    if (props.teamId == null || String(props.teamId) === '') throw new Error('缺少队伍信息，请重新进入队伍。')
    const response = await getTeamAnnouncements(props.teamId)
    if (currentContext !== contextVersion || currentLoad !== loadVersion) return
    if (!Array.isArray(response?.data)) throw new Error('公告数据格式异常，请重试。')
    announcements.value = response.data
  } catch (error) {
    if (currentContext !== contextVersion || currentLoad !== loadVersion) return
    announcements.value = []
    loadError.value = errorMessage(error, '加载公告失败，请重试。')
  } finally {
    if (currentContext === contextVersion && currentLoad === loadVersion) loading.value = false
  }
}

const openEditor = (announcement) => {
  if (!props.canManage || busy.value || loading.value || loadError.value) return
  editingId.value = announcement?.id ?? null
  Object.assign(form, { title: announcement?.title || '', content: announcement?.content || '', pinned: !!announcement?.pinned })
  formError.value = ''
  actionError.value = ''
  editorVisible.value = true
}

const saveAnnouncement = async () => {
  if (!editorVisible.value || busy.value) return
  formError.value = ''
  actionError.value = ''
  if (!props.canManage) {
    formError.value = '你没有管理公告的权限。'
    return
  }
  const payload = { title: form.title.trim(), content: form.content, pinned: form.pinned }
  if (!payload.title || characterCount(payload.title) > 100) {
    formError.value = '公告标题应为 1–100 个字符。'
    return
  }
  if (!payload.content.trim() || characterCount(payload.content) > 10000) {
    formError.value = '公告内容不能为空且不能超过 10000 个字符。'
    return
  }
  const currentContext = contextVersion
  saving.value = true
  try {
    if (editingId.value === null) await createTeamAnnouncement(props.teamId, payload)
    else await updateTeamAnnouncement(props.teamId, editingId.value, payload)
    if (currentContext !== contextVersion) return
    editorVisible.value = false
    await loadAnnouncements()
  } catch (error) {
    if (currentContext === contextVersion) formError.value = errorMessage(error, '保存公告失败，请重试。')
  } finally {
    if (currentContext === contextVersion) saving.value = false
  }
}

const togglePinned = async (announcement) => {
  if (!props.canManage || busy.value || loading.value) return
  const currentContext = contextVersion
  pendingAction.value = `pin:${announcement.id}`
  actionError.value = ''
  try {
    await updateTeamAnnouncement(props.teamId, announcement.id, { title: announcement.title, content: announcement.content, pinned: !announcement.pinned })
    if (currentContext === contextVersion) await loadAnnouncements()
  } catch (error) {
    if (currentContext === contextVersion) actionError.value = errorMessage(error, '更新置顶状态失败，请重试。')
  } finally {
    if (currentContext === contextVersion) pendingAction.value = ''
  }
}

const removeAnnouncement = async (announcement) => {
  if (!props.canManage || busy.value || loading.value) return
  const currentContext = contextVersion
  pendingAction.value = `delete:${announcement.id}`
  actionError.value = ''
  try {
    await ElMessageBox.confirm(`确定删除公告“${announcement.title}”吗？删除后无法恢复。`, '删除公告', {
      customClass: 'team-collaboration-confirm',
      confirmButtonText: '删除',
      cancelButtonText: '保留',
      confirmButtonClass: 'tc-confirm-danger',
      type: 'warning',
    })
    if (currentContext !== contextVersion) return
    if (!props.canManage) throw new Error('你已没有管理公告的权限，请刷新后重试。')
    await deleteTeamAnnouncement(props.teamId, announcement.id)
    if (currentContext === contextVersion) await loadAnnouncements()
  } catch (error) {
    if (currentContext === contextVersion && error !== 'cancel' && error !== 'close') actionError.value = errorMessage(error, '删除公告失败，请重试。')
  } finally {
    if (currentContext === contextVersion) pendingAction.value = ''
  }
}

watch(() => [props.teamId, props.currentUserId], () => {
  contextVersion += 1
  announcements.value = []
  editorVisible.value = false
  saving.value = false
  pendingAction.value = ''
  formError.value = ''
  loadAnnouncements()
}, { immediate: true, flush: 'sync' })

onBeforeUnmount(() => { contextVersion += 1 })
defineExpose({ refresh: loadAnnouncements })
</script>
