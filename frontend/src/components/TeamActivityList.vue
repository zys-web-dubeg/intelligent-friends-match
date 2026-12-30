<template>
  <section class="team-collaboration tc-activities" aria-label="团队活动" :aria-busy="loading">
    <header class="tc-header">
      <div class="tc-heading">
        <span class="tc-heading-icon" aria-hidden="true"><i class="fa-regular fa-calendar-check"></i></span>
        <div>
          <h3>团队活动 <span class="tc-count">{{ activities.length }}</span></h3>
          <p>约定时间地点，和队友一起参与</p>
        </div>
      </div>
      <div class="tc-actions">
        <el-button :disabled="loading || busy" @click="loadActivities">刷新</el-button>
        <el-button type="primary" :disabled="loading || busy || !!loadError" @click="openCreator">创建活动</el-button>
      </div>
    </header>

    <p v-if="actionError" class="tc-error" role="alert">{{ actionError }}</p>
    <div v-if="loading" class="tc-state" role="status">正在加载活动…</div>
    <div v-else-if="loadError" class="tc-state tc-state-error" role="alert">
      <p>{{ loadError }}</p>
      <el-button @click="loadActivities">重新加载</el-button>
    </div>
    <div v-else-if="!activities.length" class="tc-state">
      <i class="fa-regular fa-calendar" aria-hidden="true"></i>
      <p>还没有团队活动</p>
      <span>发起一次活动，让大家的计划有个共同时间。</span>
    </div>
    <div v-else class="tc-list">
      <article v-for="activity in activities" :key="activity.id" class="tc-item">
        <div class="tc-item-heading">
          <h4 class="tc-text">{{ activity.title }}</h4>
          <span class="tc-badge" :class="`is-${activityState(activity)}`">{{ activityStatusText(activity) }}</span>
          <span v-if="hasJoined(activity)" class="tc-badge is-joined">已报名</span>
        </div>
        <p v-if="activity.description" class="tc-text tc-content">{{ activity.description }}</p>
        <div class="tc-activity-info">
          <span><i class="fa-regular fa-clock" aria-hidden="true"></i>{{ formatTime(activity.startTime) }}</span>
          <span class="tc-text"><i class="fa-solid fa-location-dot" aria-hidden="true"></i>{{ activity.location }}</span>
        </div>
        <div class="tc-capacity">
          <strong>{{ participantCount(activity) }} / {{ activity.maxParticipants }} 人</strong>
          <span :class="{ 'tc-overdue': remainingSlots(activity) === 0 }">{{ remainingSlots(activity) === 0 ? '已满员' : `剩余 ${remainingSlots(activity)} 位` }}</span>
        </div>
        <div class="tc-meta">
          <span>发起人：{{ memberName(activity.creatorId) }}</span>
          <span>{{ enrollmentHint(activity) }}</span>
        </div>
        <div class="tc-item-actions">
          <el-button size="small" :disabled="busy || loading || detailLoading" @click="openDetail(activity)">查看详情</el-button>
          <el-button size="small" :type="hasJoined(activity) ? 'default' : 'primary'" :loading="pendingAction === `join:${activity.id}` || pendingAction === `leave:${activity.id}`" :disabled="busy || loading || detailLoading || !canChangeEnrollment(activity)" @click="changeEnrollment(activity)">
            {{ hasJoined(activity) ? '取消报名' : '报名参加' }}
          </el-button>
          <el-button v-if="canCancelActivity(activity)" size="small" type="danger" plain :loading="pendingAction === `cancel:${activity.id}`" :disabled="busy || loading || detailLoading" @click="performActivityAction(activity, 'cancel')">取消活动</el-button>
        </div>
      </article>
    </div>

    <el-dialog
      v-model="creatorVisible"
      class="team-collaboration-dialog"
      title="创建团队活动"
      width="min(620px, 92vw)"
      append-to-body
      :close-on-click-modal="!saving"
      :close-on-press-escape="!saving"
      :show-close="!saving"
    >
      <p class="tc-hint">创建活动后不会自动报名；如需参加，请再点击“报名参加”。</p>
      <el-form :model="form" label-position="top" :disabled="saving" @submit.prevent="saveActivity">
        <el-form-item :label="`活动标题（${characterCount(form.title)} / 100）`" required>
          <el-input :model-value="form.title" placeholder="1–100 个字符" aria-label="活动标题" @update:model-value="updateFormText('title', $event, 100)" />
        </el-form-item>
        <el-form-item :label="`活动描述（${characterCount(form.description)} / 10000）`">
          <el-input :model-value="form.description" type="textarea" :rows="4" placeholder="介绍活动安排、参与要求等" aria-label="活动描述" @update:model-value="updateFormText('description', $event, 10000)" />
        </el-form-item>
        <div class="tc-form-grid">
          <el-form-item label="开始时间" required>
            <el-date-picker v-model="form.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm" :disabled-date="disablePastDate" placeholder="选择未来的时间" popper-class="team-collaboration-popper" aria-label="活动开始时间" />
          </el-form-item>
          <el-form-item label="最大参与人数" required>
            <el-input-number v-model="form.maxParticipants" :min="1" :max="10000" :precision="0" :step="1" controls-position="right" aria-label="最大参与人数" />
          </el-form-item>
        </div>
        <el-form-item :label="`地点或线上链接（${characterCount(form.location)} / 500）`" required>
          <el-input :model-value="form.location" placeholder="1–500 个字符" aria-label="地点或线上链接" @update:model-value="updateFormText('location', $event, 500)" />
        </el-form-item>
      </el-form>
      <p v-if="formError" class="tc-error" role="alert">{{ formError }}</p>
      <template #footer>
        <el-button :disabled="saving" @click="creatorVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveActivity">创建活动</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="detailVisible"
      class="team-collaboration-dialog"
      title="活动详情"
      width="min(660px, 92vw)"
      append-to-body
      :close-on-click-modal="!busy"
      :close-on-press-escape="!busy"
      :show-close="!busy"
    >
      <div v-if="detailLoading" class="tc-state" role="status">正在加载活动详情…</div>
      <div v-else-if="detailError" class="tc-state tc-state-error" role="alert">
        <p>{{ detailError }}</p>
        <el-button :disabled="busy" @click="loadActivityDetail">重新加载详情</el-button>
      </div>
      <div v-else-if="selectedActivity" class="tc-detail">
        <div class="tc-item-heading">
          <h4 class="tc-text">{{ selectedActivity.title }}</h4>
          <span class="tc-badge" :class="`is-${activityState(selectedActivity)}`">{{ activityStatusText(selectedActivity) }}</span>
          <span v-if="hasJoined(selectedActivity)" class="tc-badge is-joined">已报名</span>
        </div>
        <p v-if="selectedActivity.description" class="tc-text tc-content">{{ selectedActivity.description }}</p>
        <dl class="tc-detail-fields">
          <div><dt>开始时间</dt><dd>{{ formatTime(selectedActivity.startTime) }}</dd></div>
          <div><dt>地点 / 链接</dt><dd class="tc-text">{{ selectedActivity.location }}</dd></div>
          <div><dt>发起人</dt><dd>{{ memberName(selectedActivity.creatorId) }}</dd></div>
          <div><dt>创建时间</dt><dd>{{ formatTime(selectedActivity.createTime) }}</dd></div>
          <div><dt>报名情况</dt><dd>{{ participantCount(selectedActivity) }} / {{ selectedActivity.maxParticipants }} 人 · {{ remainingSlots(selectedActivity) === 0 ? '已满员' : `剩余 ${remainingSlots(selectedActivity)} 位` }}</dd></div>
        </dl>
        <h5 class="tc-participants-title">报名成员</h5>
        <ul v-if="participantIds(selectedActivity).length" class="tc-participants">
          <li v-for="participantUserId in participantIds(selectedActivity)" :key="String(participantUserId)">{{ memberName(participantUserId) }}</li>
        </ul>
        <p v-else class="tc-hint">暂无成员报名</p>
        <p class="tc-hint">{{ enrollmentHint(selectedActivity) }}</p>
      </div>
      <p v-if="actionError" class="tc-error" role="alert">{{ actionError }}</p>
      <template #footer>
        <el-button :disabled="busy" @click="detailVisible = false">关闭</el-button>
        <template v-if="selectedActivity && !detailError && !detailLoading">
          <el-button v-if="canCancelActivity(selectedActivity)" type="danger" plain :loading="pendingAction === `cancel:${selectedActivity.id}`" :disabled="busy || loading" @click="performActivityAction(selectedActivity, 'cancel')">取消活动</el-button>
          <el-button :type="hasJoined(selectedActivity) ? 'default' : 'primary'" :loading="pendingAction === `join:${selectedActivity.id}` || pendingAction === `leave:${selectedActivity.id}`" :disabled="busy || loading || !canChangeEnrollment(selectedActivity)" @click="changeEnrollment(selectedActivity)">
            {{ hasJoined(selectedActivity) ? '取消报名' : '报名参加' }}
          </el-button>
        </template>
      </template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { cancelTeamActivity, createTeamActivity, getTeamActivities, getTeamActivityDetail, joinTeamActivity, leaveTeamActivity } from '@/api/teamCollaborationService'
import '@/styles/team-collaboration.css'

const props = defineProps({
  teamId: { type: [String, Number], required: true },
  currentUserId: { type: [String, Number], required: true },
  members: { type: Array, default: () => [] },
  canManage: { type: Boolean, default: false },
})

const activities = ref([])
const loading = ref(false)
const loadError = ref('')
const actionError = ref('')
const pendingAction = ref('')
const creatorVisible = ref(false)
const saving = ref(false)
const formError = ref('')
const form = reactive({ title: '', description: '', startTime: '', location: '', maxParticipants: 10 })
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const selectedActivityId = ref(null)
const selectedActivity = ref(null)
const now = ref(Date.now())
const busy = computed(() => saving.value || !!pendingAction.value)
let contextVersion = 0
let loadVersion = 0
let detailVersion = 0
let clockTimer

const sameId = (firstId, secondId) => firstId != null && secondId != null && String(firstId) === String(secondId)
const memberName = (userId) => props.members.find((member) => sameId(member.userId, userId))?.nickname || `用户 ${userId ?? '未知'}`
const errorMessage = (error, fallback) => error.response?.data?.description || error.response?.data?.message || error.message || fallback
const characterCount = (value) => Array.from(value).length
const updateFormText = (field, value, maxLength) => {
  form[field] = Array.from(value).slice(0, maxLength).join('')
}
const participantIds = (activity) => Array.isArray(activity.participantUserIds) ? activity.participantUserIds : []
const hasJoined = (activity) => activity.joined === true || participantIds(activity).some((userId) => sameId(userId, props.currentUserId))
const participantCount = (activity) => Math.max(0, Number(activity.participantCount) || participantIds(activity).length)
const remainingSlots = (activity) => Math.max(0, Number(activity.maxParticipants) - participantCount(activity))
const isUpcoming = (activity) => new Date(activity.startTime).getTime() > now.value
const activityState = (activity) => {
  if (activity.status !== 'open') return activity.status
  return isUpcoming(activity) ? 'open' : 'ended'
}
const activityStatusText = (activity) => ({ open: '报名中', ended: '已开始', cancelled: '已取消' })[activityState(activity)] || '状态未知'
const canCancelActivity = (activity) => activity.status === 'open' && isUpcoming(activity) && (props.canManage || sameId(activity.creatorId, props.currentUserId))
const canChangeEnrollment = (activity) => activity.status === 'open' && isUpcoming(activity) && (hasJoined(activity) || remainingSlots(activity) > 0)
const enrollmentHint = (activity) => {
  if (activity.status === 'cancelled') return '活动已取消，无法报名或取消报名。'
  if (activity.status === 'ended') return '活动已开始，无法报名或取消报名。'
  if (activity.status !== 'open') return '当前活动不可报名。'
  if (!isUpcoming(activity)) return '活动已开始，无法报名或取消报名。'
  if (hasJoined(activity)) return '你已报名，可在活动开始前取消报名。'
  return remainingSlots(activity) > 0 ? '活动开始前可报名；名额以提交时的结果为准。' : '活动已满员，请关注后续空位。'
}
const formatTime = (value) => {
  if (!value) return '时间未知'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '时间未知' : date.toLocaleString('zh-CN', { hour12: false })
}
const disablePastDate = (date) => {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() < today.getTime()
}

const loadActivities = async () => {
  const currentContext = contextVersion
  const currentLoad = ++loadVersion
  loading.value = true
  loadError.value = ''
  actionError.value = ''
  try {
    if (props.teamId == null || String(props.teamId) === '') throw new Error('缺少队伍信息，请重新进入队伍。')
    const response = await getTeamActivities(props.teamId)
    if (currentContext !== contextVersion || currentLoad !== loadVersion) return
    if (!Array.isArray(response?.data)) throw new Error('活动数据格式异常，请重试。')
    activities.value = response.data
    now.value = Date.now()
  } catch (error) {
    if (currentContext !== contextVersion || currentLoad !== loadVersion) return
    activities.value = []
    loadError.value = errorMessage(error, '加载活动失败，请重试。')
  } finally {
    if (currentContext === contextVersion && currentLoad === loadVersion) loading.value = false
  }
}

const loadActivityDetail = async () => {
  if (!detailVisible.value || selectedActivityId.value == null) return
  const currentContext = contextVersion
  const currentDetail = ++detailVersion
  const activityId = selectedActivityId.value
  detailLoading.value = true
  detailError.value = ''
  actionError.value = ''
  selectedActivity.value = null
  try {
    const response = await getTeamActivityDetail(props.teamId, activityId)
    if (currentContext !== contextVersion || currentDetail !== detailVersion) return
    if (!response?.data || !sameId(response.data.id, activityId)) throw new Error('活动详情格式异常，请重试。')
    selectedActivity.value = response.data
    activities.value = activities.value.map((activity) => sameId(activity.id, activityId) ? response.data : activity)
    now.value = Date.now()
  } catch (error) {
    if (currentContext === contextVersion && currentDetail === detailVersion) detailError.value = errorMessage(error, '加载活动详情失败，请重试。')
  } finally {
    if (currentContext === contextVersion && currentDetail === detailVersion) detailLoading.value = false
  }
}

const openDetail = (activity) => {
  if (busy.value || loading.value || detailLoading.value) return
  selectedActivityId.value = activity.id
  detailVisible.value = true
  loadActivityDetail()
}

const openCreator = () => {
  if (busy.value || loading.value || loadError.value) return
  Object.assign(form, { title: '', description: '', startTime: '', location: '', maxParticipants: 10 })
  formError.value = ''
  actionError.value = ''
  creatorVisible.value = true
}

const saveActivity = async () => {
  if (!creatorVisible.value || busy.value) return
  formError.value = ''
  actionError.value = ''
  const payload = { title: form.title.trim(), description: form.description, startTime: form.startTime, location: form.location.trim(), maxParticipants: form.maxParticipants }
  if (!payload.title || characterCount(payload.title) > 100) {
    formError.value = '活动标题应为 1–100 个字符。'
    return
  }
  if (characterCount(payload.description) > 10000) {
    formError.value = '活动描述不能超过 10000 个字符。'
    return
  }
  if (!payload.startTime || !(new Date(payload.startTime).getTime() > Date.now())) {
    formError.value = '活动开始时间必须晚于当前时间。'
    return
  }
  if (!Number.isInteger(payload.maxParticipants) || payload.maxParticipants < 1 || payload.maxParticipants > 10000) {
    formError.value = '最大参与人数应为 1–10000 的整数。'
    return
  }
  if (!payload.location || characterCount(payload.location) > 500) {
    formError.value = '请填写 1–500 个字符的地点或线上链接。'
    return
  }
  const currentContext = contextVersion
  saving.value = true
  try {
    await createTeamActivity(props.teamId, payload)
    if (currentContext !== contextVersion) return
    creatorVisible.value = false
    await loadActivities()
  } catch (error) {
    if (currentContext === contextVersion) formError.value = errorMessage(error, '创建活动失败，请重试。')
  } finally {
    if (currentContext === contextVersion) saving.value = false
  }
}

const performActivityAction = async (activity, action) => {
  if (busy.value || loading.value || detailLoading.value) return
  actionError.value = ''
  now.value = Date.now()
  if (action === 'cancel' ? !canCancelActivity(activity) : !canChangeEnrollment(activity)) {
    actionError.value = action === 'cancel' ? '当前无法取消此活动，请刷新后重试。' : enrollmentHint(activity)
    return
  }
  const currentContext = contextVersion
  pendingAction.value = `${action}:${activity.id}`
  try {
    if (action === 'cancel') {
      await ElMessageBox.confirm(`确定取消活动“${activity.title}”吗？取消后成员将无法继续报名。`, '取消活动', {
        customClass: 'team-collaboration-confirm',
        confirmButtonText: '取消活动',
        cancelButtonText: '保留活动',
        confirmButtonClass: 'tc-confirm-danger',
        type: 'warning',
      })
      if (currentContext !== contextVersion) return
      if (!canCancelActivity(activity)) throw new Error('你已无法取消此活动，请刷新后重试。')
      await cancelTeamActivity(props.teamId, activity.id)
    } else if (action === 'leave') {
      await leaveTeamActivity(props.teamId, activity.id)
    } else {
      await joinTeamActivity(props.teamId, activity.id)
    }
    if (currentContext !== contextVersion) return
    await loadActivities()
    if (currentContext === contextVersion && detailVisible.value && sameId(selectedActivityId.value, activity.id)) await loadActivityDetail()
  } catch (error) {
    if (currentContext === contextVersion && error !== 'cancel' && error !== 'close') {
      actionError.value = errorMessage(error, action === 'cancel' ? '取消活动失败，请重试。' : action === 'leave' ? '取消报名失败，请重试。' : '报名失败，请重试。')
    }
  } finally {
    if (currentContext === contextVersion) pendingAction.value = ''
  }
}

const changeEnrollment = (activity) => performActivityAction(activity, hasJoined(activity) ? 'leave' : 'join')

watch(detailVisible, (visible) => {
  if (visible) return
  detailVersion += 1
  selectedActivityId.value = null
  selectedActivity.value = null
  detailLoading.value = false
  detailError.value = ''
}, { flush: 'sync' })

watch(() => [props.teamId, props.currentUserId], () => {
  contextVersion += 1
  activities.value = []
  creatorVisible.value = false
  detailVisible.value = false
  saving.value = false
  pendingAction.value = ''
  formError.value = ''
  loadActivities()
}, { immediate: true, flush: 'sync' })

onMounted(() => { clockTimer = window.setInterval(() => { now.value = Date.now() }, 1000) })
onBeforeUnmount(() => {
  contextVersion += 1
  detailVersion += 1
  window.clearInterval(clockTimer)
})
defineExpose({ refresh: loadActivities })
</script>
