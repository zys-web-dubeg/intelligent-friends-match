<template>
  <section aria-labelledby="account-title" class="account-panel">
    <div class="section-heading"><div><h2 id="account-title">账号与登录安全</h2><p>维护登录凭据，管理账号状态。</p></div><el-button :disabled="loading || busy" @click="loadAccount">刷新账号信息</el-button></div>
    <el-skeleton v-if="loading" :rows="4" animated />
    <div v-else-if="loadError" class="panel-state" role="alert"><p>{{ loadError }}</p><el-button @click="loadAccount">重新加载</el-button></div>
    <template v-else-if="account">
      <dl class="account-details">
        <div><dt>用户名</dt><dd>{{ account.username || '未设置' }}</dd></div>
        <div><dt>最近活跃</dt><dd>{{ safetyTime(account.lastActiveTime) }}</dd></div>
        <div><dt>账号状态</dt><dd>{{ accountStatusLabel }}</dd></div>
      </dl>
      <div class="password-section">
        <h3>修改密码</h3><p class="section-note">新密码为6–72个字符，且不能与当前密码相同。修改成功后会清理本地登录状态，请重新登录。</p>
        <el-form label-position="top" :disabled="busy" class="password-form" @submit.prevent="submitPassword">
          <el-form-item label="当前密码" required><el-input v-model="passwordForm.currentPassword" type="password" show-password autocomplete="current-password" aria-label="修改密码：当前密码" /></el-form-item>
          <el-form-item label="新密码" required :error="newPasswordError"><el-input v-model="passwordForm.newPassword" type="password" show-password autocomplete="new-password" :minlength="6" :maxlength="72" aria-label="新密码（6至72个字符）" /></el-form-item>
          <el-form-item label="确认新密码" required :error="confirmPasswordError"><el-input v-model="passwordForm.confirmPassword" type="password" show-password autocomplete="new-password" :maxlength="72" aria-label="再次输入新密码" /></el-form-item>
          <p v-if="passwordError" class="form-error" role="alert">{{ passwordError }}</p>
          <el-button type="primary" native-type="submit" :loading="passwordSaving" :disabled="!passwordReady || busy">修改密码并退出登录</el-button>
        </el-form>
      </div>
      <div class="danger-zone">
        <div><h3>注销账号</h3><p>注销会停用账号并保留历史内容；成功后将立即退出并清理本地登录状态。若你创建的队伍仍有其他成员，请先转移创建者身份或解散队伍。</p></div>
        <el-button type="danger" plain :disabled="busy" @click="deactivateVisible = true">申请注销账号</el-button>
      </div>
    </template>
    <el-dialog v-model="deactivateVisible" title="注销账号 · 身份与意愿确认" width="min(500px, 92vw)" append-to-body destroy-on-close
      :close-on-click-modal="!deactivating" :close-on-press-escape="!deactivating" :show-close="!deactivating" @closed="clearDeactivation">
      <el-alert title="这是高风险账号操作。请核对账号并输入当前密码，之后还需进行最终确认。" type="error" :closable="false" show-icon />
      <p class="deactivate-identity">将注销账号：{{ account?.username }}</p>
      <el-form label-position="top" :disabled="deactivating" @submit.prevent="submitDeactivation">
        <el-form-item label="当前密码" required><el-input v-model="deactivation.currentPassword" type="password" show-password autocomplete="current-password" aria-label="注销账号：当前密码" /></el-form-item>
        <el-form-item label="请输入“注销账号”" required><el-input v-model="deactivation.confirmation" autocomplete="off" :maxlength="4" aria-label="输入注销账号四个字以确认" placeholder="注销账号" /></el-form-item>
        <el-checkbox v-model="deactivation.acknowledged" class="deactivate-checkbox">我已确认要注销当前账号，并知悉将立即退出登录。</el-checkbox>
        <p v-if="deactivateError" class="form-error" role="alert">{{ deactivateError }}</p>
      </el-form>
      <template #footer><el-button :disabled="deactivating" @click="deactivateVisible = false">保留账号</el-button><el-button type="danger" :loading="deactivating" :disabled="!deactivationReady" @click="submitDeactivation">继续，进行最终确认</el-button></template>
    </el-dialog>
  </section>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getToken, logout } from '@/api/authService'
import { changeAccountPassword, deactivateAccount, getAccountInfo } from '@/api/safetyService'
import { safetyTime } from '@/utils/safety'

const router = useRouter()
const account = ref(null)
const loading = ref(false)
const loadError = ref('')
const passwordForm = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const passwordSaving = ref(false)
const passwordError = ref('')
const deactivateVisible = ref(false)
const deactivation = reactive({ currentPassword: '', confirmation: '', acknowledged: false })
const deactivating = ref(false)
const deactivateError = ref('')
const busy = computed(() => passwordSaving.value || deactivating.value)
const newPasswordError = computed(() => {
  if (!passwordForm.newPassword) return ''
  if (passwordForm.newPassword.length < 6 || passwordForm.newPassword.length > 72 || !passwordForm.newPassword.trim()) return '新密码须为6–72个字符，且不能全为空白'
  return passwordForm.newPassword === passwordForm.currentPassword ? '新密码不能与当前密码相同' : ''
})
const confirmPasswordError = computed(() => passwordForm.confirmPassword && passwordForm.newPassword !== passwordForm.confirmPassword ? '两次输入的新密码不一致' : '')
const passwordReady = computed(() => Boolean(passwordForm.currentPassword.trim() && passwordForm.newPassword && passwordForm.confirmPassword) && !newPasswordError.value && !confirmPasswordError.value)
const deactivationReady = computed(() => Boolean(deactivation.currentPassword.trim()) && deactivation.confirmation === '注销账号' && deactivation.acknowledged)
const accountStatusLabel = computed(() => {
  const status = String(account.value?.accountStatus ?? '')
  return ({ active: '正常', inactive: '已停用', deactivated: '已注销', disabled: '已停用' })[status.toLowerCase()] || status || '未知'
})
let disposed = false

const loadAccount = async () => {
  if (loading.value || busy.value) return
  loading.value = true
  loadError.value = ''
  try {
    const response = await getAccountInfo()
    if (disposed) return
    if (!response.data || typeof response.data.username !== 'string' || response.data.accountStatus == null) throw new Error('账号信息暂不可用')
    account.value = response.data
  } catch (failure) {
    if (!disposed) loadError.value = failure.message || '账号信息加载失败，请稍后重试'
  } finally { if (!disposed) loading.value = false }
}
const clearPasswords = () => {
  passwordForm.currentPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
}
const clearDeactivation = () => {
  deactivation.currentPassword = ''
  deactivation.confirmation = ''
  deactivation.acknowledged = false
  deactivateError.value = ''
}
const finishSession = async (message, submittedToken) => {
  clearPasswords()
  clearDeactivation()
  if (submittedToken !== getToken()) return
  logout()
  ElMessage.success(message)
  await router.replace('/login')
}
const submitPassword = async () => {
  if (busy.value || loading.value || loadError.value || !account.value) return
  passwordError.value = ''
  if (!passwordReady.value) { passwordError.value = '请填写当前密码，以及两次一致的6–72位新密码'; return }
  const submittedToken = getToken()
  passwordSaving.value = true
  try {
    await changeAccountPassword({ currentPassword: passwordForm.currentPassword, newPassword: passwordForm.newPassword })
    await finishSession('密码已修改，请重新登录', submittedToken)
  } catch (failure) {
    if (!disposed) passwordError.value = failure.message || '修改密码失败，请稍后重试'
  } finally { passwordSaving.value = false }
}
const submitDeactivation = async () => {
  if (busy.value || !deactivateVisible.value || !deactivationReady.value) return
  const submittedToken = getToken()
  deactivating.value = true
  deactivateError.value = ''
  try {
    await ElMessageBox.confirm(`最终确认：注销账号“${account.value?.username || ''}”并退出登录？只有点击“确认注销账号”才会提交。`, '最后一步：确认注销', { type: 'error', confirmButtonText: '确认注销账号', cancelButtonText: '取消，保留账号', confirmButtonClass: 'el-button--danger', closeOnClickModal: false, closeOnPressEscape: false, distinguishCancelAndClose: true })
    if (disposed || submittedToken !== getToken()) return
    await deactivateAccount({ currentPassword: deactivation.currentPassword, confirmation: deactivation.confirmation })
    deactivateVisible.value = false
    await finishSession('账号已注销，已退出登录', submittedToken)
  } catch (failure) {
    if (failure !== 'cancel' && failure !== 'close' && !disposed) deactivateError.value = failure.message || '注销账号失败，请稍后重试'
  } finally { deactivating.value = false }
}
onMounted(loadAccount)
onUnmounted(() => { disposed = true; clearPasswords(); clearDeactivation() })
</script>

<style scoped>
.account-panel { color: #e2e8f0; }
.section-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 16px; margin-bottom: 24px; }
h2 { font-size: 20px; margin: 0; }
h3 { font-size: 16px; margin: 0 0 10px; }
.section-heading p, .section-note, .danger-zone p { color: #94a3b8; font-size: 13px; line-height: 1.8; margin: 8px 0 0; }
.account-details { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; background: #101e32; border: 1px solid #2b3b54; border-radius: 12px; padding: 20px; margin: 0 0 28px; }
.account-details dt { color: #94a3b8; font-size: 12px; margin-bottom: 8px; }
.account-details dd { margin: 0; font-size: 14px; line-height: 1.7; overflow-wrap: anywhere; }
.password-section { padding: 4px 0 28px; }
.password-form { max-width: 440px; margin-top: 22px; }
.panel-state { padding: 36px 12px; text-align: center; color: #94a3b8; }
.panel-state p { margin-bottom: 18px; overflow-wrap: anywhere; }
.danger-zone { display: flex; align-items: center; gap: 24px; justify-content: space-between; padding: 22px; border: 1px solid #724051; background: #2a2236; border-radius: 12px; }
.danger-zone h3 { color: #fda4af; }
.danger-zone > div { max-width: 620px; }
.form-error { color: #fda4af; line-height: 1.8; overflow-wrap: anywhere; }
.deactivate-identity { color: #e2e8f0; margin: 20px 0; overflow-wrap: anywhere; }
.deactivate-checkbox { height: auto; align-items: flex-start; }
.deactivate-checkbox :deep(.el-checkbox__label) { white-space: normal; line-height: 1.7; }
.deactivate-checkbox :deep(.el-checkbox__input) { margin-top: 4px; }
@media (max-width: 680px) { .section-heading, .danger-zone { flex-direction: column; } .account-details { grid-template-columns: 1fr; } }
</style>
