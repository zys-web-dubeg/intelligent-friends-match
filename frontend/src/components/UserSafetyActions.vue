<template>
  <div v-if="canDisplay" class="user-safety-actions" @click.stop>
    <el-dropdown trigger="click" @command="handleAction" @visible-change="refreshOnOpen">
      <el-button size="small" :loading="loading || unblocking" :aria-label="`${targetName || '该用户'}的安全操作`">安全操作 <span aria-hidden="true">⌄</span></el-button>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item v-if="error" command="retry">关系加载失败，点击重试</el-dropdown-item>
          <el-dropdown-item :command="relationship?.blockedByMe ? 'unblock' : 'block'" :disabled="busy || !relationship || Boolean(error) || (!relationship.blockedByMe && !relationship.targetActive)">{{ relationship?.blockedByMe ? '解除拉黑' : '拉黑用户' }}</el-dropdown-item>
          <el-dropdown-item command="report" :disabled="busy || !relationship || Boolean(error)">举报用户</el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
    <span v-if="relationship?.blockedByMe" class="blocked-label">已拉黑</span>
    <BlockUserDialog v-if="blockVisible" v-model="blockVisible" :target-user-id="targetId" :target-name="targetName" @changed="handleChanged" />
    <ReportUserDialog v-if="reportVisible" v-model="reportVisible" :target-user-id="targetId" :target-name="targetName" @changed="handleChanged" />
  </div>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getUser } from '@/api/authService'
import { getUserRelationship, unblockUser } from '@/api/safetyService'
import BlockUserDialog from '@/components/BlockUserDialog.vue'
import ReportUserDialog from '@/components/ReportUserDialog.vue'
import { isSafetyRelationship, normalizeSafetyUserId } from '@/utils/safety'

const props = defineProps({
  targetUserId: { type: [Number, String], default: null },
  targetName: { type: String, default: '这位用户' },
})
const emit = defineEmits(['changed', 'loaded'])
const targetId = computed(() => normalizeSafetyUserId(props.targetUserId))
const currentUserId = normalizeSafetyUserId(getUser()?.id)
const validTarget = computed(() => Boolean(currentUserId && targetId.value && targetId.value !== currentUserId))
const relationship = ref(null)
const loading = ref(false)
const error = ref('')
const blockVisible = ref(false)
const reportVisible = ref(false)
const unblocking = ref(false)
const busy = computed(() => loading.value || unblocking.value || blockVisible.value || reportVisible.value)
const canDisplay = computed(() => validTarget.value)
let loadVersion = 0
let disposed = false

const loadRelationship = async () => {
  const version = ++loadVersion
  if (!validTarget.value) { relationship.value = null; loading.value = false; return null }
  loading.value = true
  error.value = ''
  try {
    const response = await getUserRelationship(targetId.value)
    if (version !== loadVersion || disposed) return null
    if (!isSafetyRelationship(response.data)) throw new Error('关系信息暂不可用')
    relationship.value = { ...response.data }
    emit('loaded', { targetUserId: targetId.value, relationship: { ...relationship.value } })
    return { ...relationship.value }
  } catch (failure) {
    if (version === loadVersion && !disposed) {
      relationship.value = null
      error.value = failure.message || '关系加载失败'
      emit('loaded', { targetUserId: targetId.value, relationship: null })
    }
    return null
  } finally {
    if (version === loadVersion && !disposed) loading.value = false
  }
}
const refreshOnOpen = (visible) => { if (visible && !busy.value) loadRelationship() }
const handleChanged = async (change) => {
  if (change.targetUserId !== targetId.value) return
  if (change.action === 'block') {
    relationship.value = { ...relationship.value, blockedByMe: true, interactionAllowed: false, canMatch: false, canTeamInvite: false }
    emit('changed', { ...change, relationship: { ...relationship.value } })
    await loadRelationship()
    return
  }
  const refreshedRelationship = await loadRelationship()
  if (!disposed && change.targetUserId === targetId.value) emit('changed', { ...change, relationship: refreshedRelationship })
}
const handleAction = async (action) => {
  if (action === 'retry') { if (!busy.value) loadRelationship(); return }
  if (busy.value || !validTarget.value || !relationship.value || error.value) return
  if (action === 'block') { if (relationship.value.targetActive) blockVisible.value = true; return }
  if (action === 'report') { reportVisible.value = true; return }
  if (action !== 'unblock') return
  const submittedTargetId = targetId.value
  unblocking.value = true
  try {
    await ElMessageBox.confirm(`确定解除对 ${props.targetName || '这位用户'} 的拉黑吗？解除后互动仍受双方隐私设置限制，历史内容不会改变。`, '解除拉黑', { type: 'warning', confirmButtonText: '确认解除', cancelButtonText: '取消' })
    if (disposed || submittedTargetId !== targetId.value) return
    await unblockUser(submittedTargetId)
    if (disposed || submittedTargetId !== targetId.value) return
    relationship.value = null
    ElMessage.success('已解除拉黑')
    const refreshedRelationship = await loadRelationship()
    if (!disposed && submittedTargetId === targetId.value) emit('changed', { action: 'unblock', targetUserId: submittedTargetId, relationship: refreshedRelationship })
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close' && !disposed) ElMessage.error(failure.message || '解除拉黑失败')
  } finally { unblocking.value = false }
}
watch(targetId, () => { relationship.value = null; blockVisible.value = false; reportVisible.value = false; loadRelationship() }, { immediate: true })
onUnmounted(() => { disposed = true; loadVersion += 1 })
</script>

<style scoped>
.user-safety-actions { display: inline-flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.blocked-label { color: #fda4af; font-size: 12px; }
</style>
