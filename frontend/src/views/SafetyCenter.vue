<template>
  <main class="safety-page">
    <PageNavigation />
    <header class="page-heading">
      <div><p class="eyebrow">账号与互动保护</p><h1>安全中心</h1><p>管理互动边界、隐私偏好和账号安全。</p></div>
      <span class="safety-mark"><i class="fa-solid fa-shield-halved" aria-hidden="true"></i> 我的安全设置</span>
    </header>
    <el-tabs v-model="activeTab" class="safety-panel">
      <el-tab-pane label="隐私设置" name="privacy">
        <section aria-labelledby="privacy-title">
          <div class="section-heading"><div><h2 id="privacy-title">决定你希望被如何发现</h2><p>在线状态与最近活跃时间独立控制，关闭在线状态不会被显示为离线。</p></div><el-button :disabled="privacyLoading || privacySaving" @click="loadPrivacy">重新加载</el-button></div>
          <el-skeleton v-if="privacyLoading" :rows="7" animated />
          <div v-else-if="privacyError" class="panel-state" role="alert"><p>{{ privacyError }}</p><el-button @click="loadPrivacy">重新加载隐私设置</el-button></div>
          <template v-else>
            <div v-for="option in privacyOptions" :key="option.key" class="privacy-row">
              <div><h3>{{ option.label }}<span v-if="option.reserved" class="reserved-tag">未开放</span></h3><p>{{ option.description }}</p></div>
              <el-switch v-model="privacy[option.key]" :aria-label="option.label" :disabled="privacySaving || option.reserved" />
            </div>
            <div class="privacy-footer"><p v-if="privacySaveError" class="form-error" role="alert">{{ privacySaveError }}</p><p v-else class="section-note">{{ privacyDirty ? '有未保存的更改。' : '设置已与服务端同步。' }} 陌生人私聊尚未开放，对应开关仅为预留策略，不表示已有私聊功能。</p><el-button type="primary" :loading="privacySaving" :disabled="!privacyDirty" @click="savePrivacy">保存隐私设置</el-button></div>
          </template>
        </section>
      </el-tab-pane>
      <el-tab-pane label="拉黑管理" name="blocks">
        <section aria-labelledby="blocks-title">
          <div class="section-heading"><div><h2 id="blocks-title">已拉黑的用户</h2><p>拉黑限制后续互动，不会删除历史消息或既有内容；解除后仍遵循双方隐私设置。</p></div><el-button :loading="blocksLoading" :disabled="Boolean(unblockingId)" @click="loadBlocks">刷新列表</el-button></div>
          <el-skeleton v-if="blocksLoading" :rows="6" animated />
          <div v-else-if="blocksError" class="panel-state" role="alert"><p>{{ blocksError }}</p><el-button @click="loadBlocks">重新加载拉黑列表</el-button></div>
          <div v-else-if="!blocks.length" class="panel-state"><i class="fa-solid fa-user-shield" aria-hidden="true"></i><h3>暂无拉黑用户</h3><p>在伙伴卡片或资料页中，可以使用安全操作管理互动边界。</p><RouterLink to="/partners">返回伙伴列表 →</RouterLink></div>
          <ul v-else class="blocked-list">
            <li v-for="blocked in blocks" :key="blocked.id" class="blocked-item">
              <div class="blocked-info"><h3>{{ blocked.username || `用户 ${blocked.blockedUserId}` }}<span>ID {{ blocked.blockedUserId }}</span></h3><p class="block-reason">{{ blocked.reason || '未填写拉黑原因' }}</p><time>拉黑时间：{{ safetyTime(blocked.createTime) }}</time></div>
              <el-button :loading="unblockingId === blocked.blockedUserId" :disabled="Boolean(unblockingId)" @click="confirmUnblock(blocked)">解除拉黑</el-button>
            </li>
          </ul>
        </section>
      </el-tab-pane>
      <el-tab-pane label="提交举报" name="report">
        <section aria-labelledby="report-title" class="report-section">
          <h2 id="report-title">遇到不当行为？告诉我们</h2><p class="section-note">支持举报资料不当、骚扰消息、虚假信息、广告营销或其他问题。请填写明确的情况说明，最多1000字。</p>
          <el-alert title="举报不会自动拉黑对方，也不会删除历史内容。请如实提供线索，避免填写与举报无关的敏感信息。" type="info" :closable="false" show-icon />
          <el-form label-position="top" class="report-target-form" @submit.prevent="openReport">
            <el-form-item label="被举报用户 ID" required><el-input v-model="reportTargetInput" inputmode="numeric" :maxlength="19" :disabled="reportChecking || reportVisible" aria-label="被举报用户 ID" placeholder="输入对方的用户 ID" /></el-form-item>
            <p v-if="reportTargetInput && !reportTargetValid" class="form-error" role="status">请输入有效的对方用户 ID，不能举报自己。</p>
            <el-button type="primary" native-type="submit" :loading="reportChecking" :disabled="!reportTargetValid || reportVisible">下一步，填写举报</el-button>
          </el-form>
          <p class="section-note">也可直接在伙伴卡片或资料详情中使用举报入口，无需手动填写 ID。</p>
        </section>
      </el-tab-pane>
      <el-tab-pane label="账号安全" name="account"><SafetyAccountPanel v-if="activeTab === 'account'" /></el-tab-pane>
    </el-tabs>
    <ReportUserDialog v-if="reportVisible" v-model="reportVisible" :target-user-id="reportTargetId" :target-name="`用户 ${reportTargetId}`" @changed="reportTargetInput = ''" />
  </main>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getUser } from '@/api/authService'
import { getBlockedUsers, getPrivacySettings, getUserRelationship, unblockUser, updatePrivacySettings } from '@/api/safetyService'
import PageNavigation from '@/components/PageNavigation.vue'
import ReportUserDialog from '@/components/ReportUserDialog.vue'
import SafetyAccountPanel from '@/components/SafetyAccountPanel.vue'
import { isSafetyRelationship, normalizeSafetyUserId, safetyTime } from '@/utils/safety'

const activeTab = ref('privacy')
const privacyOptions = [
  { key: 'showOnlineStatus', label: '展示在线状态', description: '允许其他用户查看你当前的在线或离线状态。' },
  { key: 'showLastActiveTime', label: '展示最近活跃时间', description: '独立决定是否展示最近活跃时间，不受在线状态开关影响。' },
  { key: 'allowStrangerMatch', label: '允许陌生人匹配与推荐', description: '控制你在陌生人推荐列表中的可见性，以及陌生人能否向你发送新的匹配请求。' },
  { key: 'allowStrangerMessage', label: '允许陌生人私聊', description: '陌生人私聊尚未开放；此项仅为预留策略，当前固定关闭，不表示已有私聊功能。', reserved: true },
  { key: 'allowTeamInvite', label: '队伍邀请策略（预留）', description: '此项仅为预留策略；当前没有定向邀请流程，开关不表示已开放队伍邀请功能。' },
]
const privacy = reactive(Object.fromEntries(privacyOptions.map(option => [option.key, false])))
const savedPrivacy = ref(null)
const privacyLoading = ref(false)
const privacySaving = ref(false)
const privacyError = ref('')
const privacySaveError = ref('')
const privacyDirty = computed(() => Boolean(savedPrivacy.value) && privacyOptions.some(option => privacy[option.key] !== savedPrivacy.value[option.key]))
const blocks = ref([])
const blocksLoading = ref(false)
const blocksError = ref('')
const unblockingId = ref(null)
const reportTargetInput = ref('')
const reportChecking = ref(false)
const reportVisible = ref(false)
const reportTargetId = ref(null)
const currentUserId = normalizeSafetyUserId(getUser()?.id)
const reportTargetValid = computed(() => {
  const targetId = normalizeSafetyUserId(reportTargetInput.value)
  return Boolean(currentUserId && targetId && targetId !== currentUserId)
})
let disposed = false

const loadPrivacy = async () => {
  if (privacyLoading.value || privacySaving.value) return
  privacyLoading.value = true
  privacyError.value = ''
  privacySaveError.value = ''
  try {
    const response = await getPrivacySettings()
    if (disposed) return
    if (!response.data || privacyOptions.some(option => typeof response.data[option.key] !== 'boolean')) throw new Error('隐私设置数据不完整，请重新加载')
    savedPrivacy.value = Object.fromEntries(privacyOptions.map(option => [option.key, response.data[option.key]]))
    Object.assign(privacy, savedPrivacy.value, { allowStrangerMessage: false })
  } catch (failure) {
    if (!disposed) privacyError.value = failure.message || '隐私设置加载失败，请稍后重试'
  } finally { if (!disposed) privacyLoading.value = false }
}
const savePrivacy = async () => {
  if (privacyLoading.value || privacySaving.value || privacyError.value || !privacyDirty.value) return
  const settings = { ...privacy, allowStrangerMessage: false }
  privacySaving.value = true
  privacySaveError.value = ''
  try {
    await updatePrivacySettings(settings)
    if (disposed) return
    savedPrivacy.value = settings
    ElMessage.success('隐私设置已保存')
  } catch (failure) {
    if (!disposed) privacySaveError.value = failure.message || '隐私设置保存失败，请稍后重试'
  } finally { if (!disposed) privacySaving.value = false }
}
const loadBlocks = async () => {
  if (blocksLoading.value || unblockingId.value) return
  blocksLoading.value = true
  blocksError.value = ''
  try {
    const response = await getBlockedUsers()
    if (disposed) return
    if (!Array.isArray(response.data)) throw new Error('拉黑列表数据格式异常，请重新加载')
    blocks.value = response.data
  } catch (failure) {
    if (!disposed) blocksError.value = failure.message || '拉黑列表加载失败，请稍后重试'
  } finally { if (!disposed) blocksLoading.value = false }
}
const confirmUnblock = async (blocked) => {
  if (unblockingId.value || blocksLoading.value || !normalizeSafetyUserId(blocked.blockedUserId)) return
  unblockingId.value = blocked.blockedUserId
  try {
    await ElMessageBox.confirm(`确定解除对“${blocked.username || `用户 ${blocked.blockedUserId}`}”的拉黑吗？历史内容不会改变，后续互动仍遵循双方隐私设置。`, '确认解除拉黑', { type: 'warning', confirmButtonText: '解除拉黑', cancelButtonText: '取消' })
    if (disposed) return
    await unblockUser(blocked.blockedUserId)
    if (disposed) return
    blocks.value = blocks.value.filter(item => item.blockedUserId !== blocked.blockedUserId)
    ElMessage.success('已解除拉黑')
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close' && !disposed) ElMessage.error(failure.message || '解除拉黑失败，请稍后重试')
  } finally { unblockingId.value = null }
}
const openReport = async () => {
  if (reportChecking.value || reportVisible.value || !reportTargetValid.value) return
  const targetId = normalizeSafetyUserId(reportTargetInput.value)
  reportChecking.value = true
  try {
    const response = await getUserRelationship(targetId)
    if (disposed) return
    if (!isSafetyRelationship(response.data)) throw new Error('对方关系信息暂不可用，请稍后重试')
    reportTargetId.value = targetId
    reportVisible.value = true
  } catch (failure) {
    if (!disposed) ElMessage.error(failure.message || '无法读取对方用户，请稍后重试')
  } finally { if (!disposed) reportChecking.value = false }
}
onMounted(() => { loadPrivacy(); loadBlocks() })
onUnmounted(() => { disposed = true })
</script>

<style scoped>
.safety-page { max-width: 1100px; margin: 0 auto; padding: 8px 0 32px; color: #e2e8f0; }
.page-heading { display: flex; justify-content: space-between; align-items: center; gap: 24px; margin-bottom: 28px; }
.eyebrow { color: #79dcca; font-size: 12px; letter-spacing: .1em; margin: 0 0 8px; }
h1 { font-size: 28px; line-height: 1.5; margin: 0; }
.page-heading > div > p:last-child { color: #94a3b8; font-size: 13px; margin: 8px 0 0; }
.safety-mark { display: inline-flex; align-items: center; gap: 9px; color: #7dd3fc; font-size: 13px; }
.safety-panel { background: #162238; border: 1px solid #2b3b54; border-radius: 16px; padding: 12px 26px 28px; }
.safety-panel :deep(.el-tabs__header) { margin-bottom: 28px; }
.safety-panel :deep(.el-tabs__nav-wrap::after) { background-color: #2b3b54; }
.safety-panel :deep(.el-tabs__item) { color: #a9bad1; height: 52px; }
.safety-panel :deep(.el-tabs__item.is-active) { color: #7dd3fc; }
.section-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 20px; }
h2 { font-size: 20px; margin: 0; line-height: 1.6; }
h3 { font-size: 15px; margin: 0; line-height: 1.7; }
.section-heading p, .section-note { font-size: 13px; color: #94a3b8; line-height: 1.8; margin: 8px 0 0; }
.privacy-row { display: flex; align-items: center; gap: 28px; justify-content: space-between; padding: 22px 0; border-bottom: 1px solid #2b3b54; }
.privacy-row > div { min-width: 0; }
.privacy-row p { color: #94a3b8; font-size: 13px; line-height: 1.8; margin: 6px 0 0; }
.privacy-row :deep(.el-switch) { flex-shrink: 0; }
.reserved-tag { display: inline-block; font-size: 11px; font-weight: 400; color: #c7b587; border: 1px solid #65573b; background: #383329; border-radius: 5px; padding: 1px 6px; margin-left: 10px; vertical-align: middle; }
.privacy-footer { display: flex; align-items: center; justify-content: space-between; gap: 24px; padding-top: 24px; }
.privacy-footer p { margin: 0; }
.privacy-footer .el-button { flex-shrink: 0; }
.panel-state { padding: 52px 16px; color: #94a3b8; text-align: center; }
.panel-state > i { color: #7dd3fc; font-size: 32px; margin-bottom: 18px; }
.panel-state h3 { color: #e2e8f0; font-size: 18px; }
.panel-state p { font-size: 13px; line-height: 1.8; margin: 12px 0 20px; overflow-wrap: anywhere; }
.panel-state a { color: #7dd3fc; font-size: 13px; }
.blocked-list { list-style: none; margin: 0; padding: 0; }
.blocked-item { display: flex; align-items: center; gap: 22px; justify-content: space-between; padding: 22px 0; border-bottom: 1px solid #2b3b54; }
.blocked-item:last-child { border-bottom: none; }
.blocked-info { min-width: 0; }
.blocked-info h3 { overflow-wrap: anywhere; }
.blocked-info h3 span { display: inline-block; margin-left: 10px; font-size: 12px; font-weight: 400; color: #94a3b8; }
.block-reason { color: #b5c4d8; font-size: 13px; white-space: pre-wrap; overflow-wrap: anywhere; line-height: 1.8; margin: 8px 0; }
.blocked-info time { color: #94a3b8; font-size: 12px; }
.report-section > .el-alert { margin-top: 24px; }
.report-target-form { max-width: 440px; margin: 26px 0; }
.form-error { color: #fda4af; font-size: 13px; line-height: 1.8; overflow-wrap: anywhere; }
@media (max-width: 680px) { .page-heading, .section-heading, .privacy-footer { flex-direction: column; align-items: flex-start; } .safety-mark { display: none; } .safety-panel { padding: 8px 16px 22px; } .blocked-item { align-items: flex-start; flex-direction: column; gap: 14px; } h1 { font-size: 24px; } }
</style>
