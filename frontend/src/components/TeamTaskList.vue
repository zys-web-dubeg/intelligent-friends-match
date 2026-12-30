<template>
  <section class="team-collaboration tc-tasks" aria-label="团队任务" :aria-busy="loading">
    <header class="tc-header">
      <div class="tc-heading">
        <span class="tc-heading-icon" aria-hidden="true"><i class="fa-solid fa-list-check"></i></span>
        <div>
          <h3>团队任务 <span class="tc-count">{{ tasks.length }}</span></h3>
          <p>分配负责人，一起推进队伍计划</p>
        </div>
      </div>
      <div class="tc-actions">
        <el-button :disabled="loading || busy" @click="loadTasks">刷新</el-button>
        <el-button type="primary" :disabled="loading || busy || !!loadError" @click="openEditor()">新建任务</el-button>
      </div>
    </header>

    <div class="tc-filters" role="group" aria-label="按任务状态筛选">
      <button v-for="option in filters" :key="option.value" type="button" class="tc-filter" :class="{ 'is-active': statusFilter === option.value }" :aria-pressed="statusFilter === option.value" @click="statusFilter = option.value">
        {{ option.label }} <span>{{ taskCounts[option.value] }}</span>
      </button>
    </div>
    <p v-if="actionError" class="tc-error" role="alert">{{ actionError }}</p>
    <div v-if="loading" class="tc-state" role="status">正在加载任务…</div>
    <div v-else-if="loadError" class="tc-state tc-state-error" role="alert">
      <p>{{ loadError }}</p>
      <el-button @click="loadTasks">重新加载</el-button>
    </div>
    <div v-else-if="!filteredTasks.length" class="tc-state">
      <i class="fa-regular fa-square-check" aria-hidden="true"></i>
      <p>{{ tasks.length ? '该状态下暂无任务' : '还没有团队任务' }}</p>
      <span>{{ tasks.length ? '切换状态查看其他任务。' : '创建一个任务，记录接下来要做的事。' }}</span>
    </div>
    <div v-else class="tc-list">
      <article v-for="task in filteredTasks" :key="task.id" class="tc-item" :class="{ 'is-overdue': isOverdue(task) }">
        <div class="tc-item-heading">
          <h4 class="tc-text">{{ task.title }}</h4>
          <span class="tc-badge" :class="`is-${task.status}`">{{ statusText(task.status) }}</span>
          <span v-if="isOverdue(task)" class="tc-badge is-danger">已逾期</span>
        </div>
        <p v-if="task.description" class="tc-text tc-content">{{ task.description }}</p>
        <div class="tc-meta">
          <span>负责人：{{ task.assigneeId == null ? '未指派' : memberName(task.assigneeId) }}</span>
          <span :class="{ 'tc-overdue': isOverdue(task) }">截止：{{ task.dueTime ? formatTime(task.dueTime) : '未设置' }}</span>
          <span>创建人：{{ memberName(task.creatorId) }}</span>
          <span>创建于 {{ formatTime(task.createTime) }}</span>
        </div>
        <div v-if="canEditTask(task) || canAdvanceTask(task)" class="tc-item-actions">
          <el-button v-if="canAdvanceTask(task)" size="small" type="primary" :loading="pendingAction === `status:${task.id}`" :disabled="busy || loading" @click="advanceTask(task)">
            {{ task.status === 'todo' ? '开始任务' : '标记完成' }}
          </el-button>
          <template v-if="canEditTask(task)">
            <el-button size="small" :disabled="busy || loading" @click="openEditor(task)">编辑</el-button>
            <el-button size="small" type="danger" plain :loading="pendingAction === `delete:${task.id}`" :disabled="busy || loading" @click="removeTask(task)">删除</el-button>
          </template>
        </div>
      </article>
    </div>

    <el-dialog
      v-model="editorVisible"
      class="team-collaboration-dialog"
      :title="editingId === null ? '新建任务' : '编辑任务'"
      width="min(620px, 92vw)"
      append-to-body
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
    >
      <el-form :model="form" label-position="top" :disabled="saving" @submit.prevent="saveTask">
        <el-form-item :label="`任务标题（${characterCount(form.title)} / 100）`" required>
          <el-input :model-value="form.title" placeholder="1–100 个字符" aria-label="任务标题" @update:model-value="updateFormText('title', $event, 100)" />
        </el-form-item>
        <el-form-item :label="`任务描述（${characterCount(form.description)} / 10000）`">
          <el-input :model-value="form.description" type="textarea" :rows="5" placeholder="补充任务内容或完成要求" aria-label="任务描述" @update:model-value="updateFormText('description', $event, 10000)" />
        </el-form-item>
        <div class="tc-form-grid">
          <el-form-item label="负责人">
            <el-select v-model="form.assigneeId" clearable filterable placeholder="暂不指派" popper-class="team-collaboration-popper" aria-label="任务负责人">
              <el-option v-for="member in members" :key="String(member.userId)" :value="String(member.userId)" :label="`${member.nickname || '用户'}（${member.userId}）`" />
            </el-select>
          </el-form-item>
          <el-form-item label="截止时间">
            <el-date-picker v-model="form.dueTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm" placeholder="可不设置" popper-class="team-collaboration-popper" aria-label="任务截止时间" />
          </el-form-item>
        </div>
      </el-form>
      <p v-if="formError" class="tc-error" role="alert">{{ formError }}</p>
      <template #footer>
        <el-button :disabled="saving" @click="editorVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveTask">{{ editingId === null ? '创建任务' : '保存' }}</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { createTeamTask, deleteTeamTask, getTeamTasks, updateTeamTask, updateTeamTaskStatus } from '@/api/teamCollaborationService'
import '@/styles/team-collaboration.css'

const props = defineProps({
  teamId: { type: [String, Number], required: true },
  currentUserId: { type: [String, Number], required: true },
  members: { type: Array, default: () => [] },
  canManage: { type: Boolean, default: false },
})

const filters = [
  { value: 'all', label: '全部' },
  { value: 'todo', label: '待办' },
  { value: 'doing', label: '进行中' },
  { value: 'done', label: '已完成' },
]
const tasks = ref([])
const statusFilter = ref('all')
const loading = ref(false)
const loadError = ref('')
const actionError = ref('')
const pendingAction = ref('')
const editorVisible = ref(false)
const editingId = ref(null)
const saving = ref(false)
const formError = ref('')
const form = reactive({ title: '', description: '', assigneeId: '', dueTime: '' })
const now = ref(Date.now())
const busy = computed(() => saving.value || !!pendingAction.value)
const filteredTasks = computed(() => statusFilter.value === 'all' ? tasks.value : tasks.value.filter((task) => task.status === statusFilter.value))
const taskCounts = computed(() => ({
  all: tasks.value.length,
  todo: tasks.value.filter((task) => task.status === 'todo').length,
  doing: tasks.value.filter((task) => task.status === 'doing').length,
  done: tasks.value.filter((task) => task.status === 'done').length,
}))
let contextVersion = 0
let loadVersion = 0
let clockTimer

const sameId = (firstId, secondId) => firstId != null && secondId != null && String(firstId) === String(secondId)
const memberName = (userId) => props.members.find((member) => sameId(member.userId, userId))?.nickname || `用户 ${userId ?? '未知'}`
const errorMessage = (error, fallback) => error.response?.data?.description || error.response?.data?.message || error.message || fallback
const characterCount = (value) => Array.from(value).length
const updateFormText = (field, value, maxLength) => {
  form[field] = Array.from(value).slice(0, maxLength).join('')
}
const canEditTask = (task) => props.canManage || sameId(task.creatorId, props.currentUserId)
const nextStatus = (status) => ({ todo: 'doing', doing: 'done' })[status]
const canAdvanceTask = (task) => !!nextStatus(task.status) && (canEditTask(task) || sameId(task.assigneeId, props.currentUserId))
const statusText = (status) => ({ todo: '待办', doing: '进行中', done: '已完成' })[status] || '未知状态'
const isOverdue = (task) => !!task.dueTime && task.status !== 'done' && new Date(task.dueTime).getTime() < now.value
const dueTimeInput = (value) => value ? String(value).replace(' ', 'T').slice(0, 19) : ''
const formatTime = (value) => {
  if (!value) return '时间未知'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '时间未知' : date.toLocaleString('zh-CN', { hour12: false })
}

const loadTasks = async () => {
  const currentContext = contextVersion
  const currentLoad = ++loadVersion
  loading.value = true
  loadError.value = ''
  actionError.value = ''
  try {
    if (props.teamId == null || String(props.teamId) === '') throw new Error('缺少队伍信息，请重新进入队伍。')
    const response = await getTeamTasks(props.teamId)
    if (currentContext !== contextVersion || currentLoad !== loadVersion) return
    if (!Array.isArray(response?.data)) throw new Error('任务数据格式异常，请重试。')
    tasks.value = response.data
    now.value = Date.now()
  } catch (error) {
    if (currentContext !== contextVersion || currentLoad !== loadVersion) return
    tasks.value = []
    loadError.value = errorMessage(error, '加载任务失败，请重试。')
  } finally {
    if (currentContext === contextVersion && currentLoad === loadVersion) loading.value = false
  }
}

const openEditor = (task) => {
  if (busy.value || loading.value || loadError.value || (task && !canEditTask(task))) return
  editingId.value = task?.id ?? null
  Object.assign(form, {
    title: task?.title || '',
    description: task?.description || '',
    assigneeId: task?.assigneeId == null ? '' : String(task.assigneeId),
    dueTime: dueTimeInput(task?.dueTime),
  })
  formError.value = ''
  actionError.value = ''
  editorVisible.value = true
}

const saveTask = async () => {
  if (!editorVisible.value || busy.value) return
  formError.value = ''
  actionError.value = ''
  const title = form.title.trim()
  if (!title || characterCount(title) > 100) {
    formError.value = '任务标题应为 1–100 个字符。'
    return
  }
  if (characterCount(form.description) > 10000) {
    formError.value = '任务描述不能超过 10000 个字符。'
    return
  }
  const assignee = props.members.find((member) => sameId(member.userId, form.assigneeId))
  if (form.assigneeId && !assignee) {
    formError.value = '负责人已不在队伍中，请重新选择或清空负责人。'
    return
  }
  if (form.dueTime && !Number.isFinite(new Date(form.dueTime).getTime())) {
    formError.value = '请选择有效的截止时间。'
    return
  }
  const existingTask = editingId.value === null ? null : tasks.value.find((item) => sameId(item.id, editingId.value))
  if (editingId.value !== null && (!existingTask || !canEditTask(existingTask))) {
    formError.value = '你已无法编辑此任务，请关闭后刷新列表。'
    return
  }
  const dueTimeUnchanged = existingTask && form.dueTime === dueTimeInput(existingTask.dueTime)
  if (form.dueTime && !dueTimeUnchanged && new Date(form.dueTime).getTime() < Math.floor(Date.now() / 1000) * 1000) {
    formError.value = '新设置的截止时间不能早于当前时间；编辑时可保留原有逾期时间。'
    return
  }
  const payload = { title, description: form.description, assigneeId: assignee?.userId ?? null, dueTime: dueTimeUnchanged ? existingTask.dueTime : form.dueTime || null }
  const currentContext = contextVersion
  saving.value = true
  try {
    if (editingId.value === null) await createTeamTask(props.teamId, payload)
    else await updateTeamTask(props.teamId, editingId.value, payload)
    if (currentContext !== contextVersion) return
    editorVisible.value = false
    await loadTasks()
  } catch (error) {
    if (currentContext === contextVersion) formError.value = errorMessage(error, '保存任务失败，请重试。')
  } finally {
    if (currentContext === contextVersion) saving.value = false
  }
}

const advanceTask = async (task) => {
  if (busy.value || loading.value || !canAdvanceTask(task)) return
  const currentContext = contextVersion
  pendingAction.value = `status:${task.id}`
  actionError.value = ''
  try {
    await updateTeamTaskStatus(props.teamId, task.id, nextStatus(task.status))
    if (currentContext === contextVersion) await loadTasks()
  } catch (error) {
    if (currentContext === contextVersion) actionError.value = errorMessage(error, '更新任务状态失败，请重试。')
  } finally {
    if (currentContext === contextVersion) pendingAction.value = ''
  }
}

const removeTask = async (task) => {
  if (busy.value || loading.value || !canEditTask(task)) return
  const currentContext = contextVersion
  pendingAction.value = `delete:${task.id}`
  actionError.value = ''
  try {
    await ElMessageBox.confirm(`确定删除任务“${task.title}”吗？删除后无法恢复。`, '删除任务', {
      customClass: 'team-collaboration-confirm',
      confirmButtonText: '删除',
      cancelButtonText: '保留',
      confirmButtonClass: 'tc-confirm-danger',
      type: 'warning',
    })
    if (currentContext !== contextVersion) return
    if (!canEditTask(task)) throw new Error('你已没有删除此任务的权限，请刷新后重试。')
    await deleteTeamTask(props.teamId, task.id)
    if (currentContext === contextVersion) await loadTasks()
  } catch (error) {
    if (currentContext === contextVersion && error !== 'cancel' && error !== 'close') actionError.value = errorMessage(error, '删除任务失败，请重试。')
  } finally {
    if (currentContext === contextVersion) pendingAction.value = ''
  }
}

watch(() => [props.teamId, props.currentUserId], () => {
  contextVersion += 1
  tasks.value = []
  statusFilter.value = 'all'
  editorVisible.value = false
  saving.value = false
  pendingAction.value = ''
  formError.value = ''
  loadTasks()
}, { immediate: true, flush: 'sync' })

onMounted(() => { clockTimer = window.setInterval(() => { now.value = Date.now() }, 30000) })
onBeforeUnmount(() => {
  contextVersion += 1
  window.clearInterval(clockTimer)
})
defineExpose({ refresh: loadTasks })
</script>
