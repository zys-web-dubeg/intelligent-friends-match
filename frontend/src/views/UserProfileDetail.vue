<template>
  <AppLayout>
    <div class="profile-detail">
      <RouterLink class="back-link" :to="returnRoute">← {{ route.query.from === 'home' ? '返回工作台' : '返回伙伴列表' }}</RouterLink>
      <el-skeleton v-if="loading" class="detail-panel" :rows="8" animated />
      <section v-else-if="pageError" class="detail-panel error-panel" role="alert">
        <i class="fa-regular fa-user" aria-hidden="true"></i>
        <h1>{{ pageError }}</h1>
        <p>{{ userNotFound ? '可以返回伙伴列表，继续认识其他伙伴。' : '请检查网络连接后重试。' }}</p>
        <el-button v-if="!userNotFound" type="primary" @click="loadDetail">重新加载</el-button>
      </section>
      <template v-else>
        <header class="detail-panel profile-header">
          <el-avatar :size="88" :src="profile?.avatar || undefined">{{ username.slice(0, 1) }}</el-avatar>
          <div class="identity">
            <p class="eyebrow">伙伴资料 <span v-if="isSelf">· 我自己</span></p>
            <h1>{{ username }}</h1>
            <OnlineStatus :user="presenceUsers[route.params.userId]" />
            <p>{{ profile?.mbtiType?.trim() || 'MBTI 暂未填写' }}</p>
          </div>
          <RouterLink v-if="isSelf" class="primary-link" to="/user-profile?edit=true">编辑我的画像</RouterLink>
          <el-button v-else type="primary" :disabled="relationship === 'matched' || relationship === 'sent' || relationshipLoading"
            @click="handleInvite">
            {{ relationshipLoading ? '正在读取关系…' : relationship === 'matched' ? '已是伙伴' : relationship === 'sent' ? '邀请已发送' : relationship === 'received' ? '查看收到的邀请' : '发送匹配请求' }}
          </el-button>
        </header>

        <div class="detail-grid">
          <section class="detail-panel" aria-labelledby="profile-fields-title">
            <div class="section-heading"><h2 id="profile-fields-title">关于 {{ username }}</h2><span>个人画像</span></div>
            <div v-if="profileError" class="profile-notice" role="alert">
              <p>{{ profileError }}</p><el-button size="small" @click="loadDetail">重试画像</el-button>
            </div>
            <p v-else-if="!profile" class="profile-notice">对方尚未完善画像，可以通过匹配邀请开始了解彼此。</p>
            <dl class="profile-fields">
              <div><dt>MBTI 类型</dt><dd>{{ fieldText(profile?.mbtiType) }}</dd></div>
              <div><dt>个人标签</dt><dd class="tags">
                <span v-for="tag in tags" :key="tag" class="profile-tag">{{ tag }}</span>
                <span v-if="!tags.length">{{ fieldText('') }}</span>
              </dd></div>
              <div v-for="field in detailFields" :key="field.key"><dt>{{ field.label }}</dt><dd>{{ fieldText(profile?.[field.key]) }}</dd></div>
            </dl>
          </section>

          <aside class="side-column">
            <section class="detail-panel interaction-panel" aria-labelledby="interaction-title">
              <h2 id="interaction-title">建立新的连接</h2>
              <p>选择你希望一起做的事，给对方留一句真诚的招呼。</p>
              <label for="detail-match-type">匹配类型</label>
              <select id="detail-match-type" v-model="matchType" :disabled="isSelf || sending">
                <option v-for="type in matchTypes" :key="type.value" :value="type.value">{{ type.label }}</option>
              </select>
              <p v-if="relationshipError" class="relationship-note" role="status">{{ relationshipError }}</p>
              <p v-if="relationship === 'matched'" class="relationship-note">你们已在当前类型下成为伙伴。</p>
              <p v-else-if="relationship === 'sent'" class="relationship-note">当前类型的邀请已发出，请耐心等待对方回应。</p>
              <RouterLink v-if="!isSelf" to="/partners?tab=sent">查看我的邀请 →</RouterLink>
              <p v-else class="relationship-note">这是你自己的资料，可以返回画像中心编辑。</p>
            </section>

            <section class="detail-panel future-actions" aria-labelledby="more-actions-title">
              <h2 id="more-actions-title">更多伙伴操作</h2>
              <p>分组、举报和拉黑可查看交互预览。</p>
              <PartnerActions v-if="!isSelf" :user-id="route.params.userId" :username="username" />
              <div v-for="action in futureActions" :key="action.label" class="future-action">
                <el-button disabled :title="action.note">{{ action.label }}</el-button>
                <small>{{ action.note }}</small>
              </div>
            </section>
          </aside>
        </div>
      </template>

      <el-dialog v-model="showInvite" title="发送匹配请求" width="min(480px, 92vw)" :close-on-click-modal="!sending" :close-on-press-escape="!sending" :show-close="!sending">
        <p class="invite-description">向 {{ username }} 发送{{ matchTypeLabel }}邀请</p>
        <el-input v-model="inviteMessage" type="textarea" :rows="4" maxlength="200" show-word-limit
          aria-label="邀请留言" placeholder="介绍一下自己，聊聊想一起做的事（选填）" :disabled="sending" />
        <p v-if="inviteError" class="invite-error" role="alert">{{ inviteError }}</p>
        <template #footer>
          <el-button :disabled="sending" @click="showInvite = false">取消</el-button>
          <el-button type="primary" :loading="sending" @click="submitInvite">确认发送</el-button>
        </template>
      </el-dialog>
    </div>
  </AppLayout>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppLayout from '@/layouts/AppLayout.vue'
import OnlineStatus from '@/components/OnlineStatus.vue'
import PartnerActions from '@/components/PartnerActions.vue'
import { useUserPresence } from '@/composables/useUserPresence'
import { getUser } from '@/api/authService'
import { getUserById } from '@/api/userService'
import { getUserProfile } from '@/api/userProfileService'
import { getMyPartners, getPendingRequests, getSentRequests, sendMatchRequest } from '@/api/partnerService'
import { parseProfileTags } from '@/utils/profile'

const route = useRoute()
const router = useRouter()
const currentUser = getUser()
const user = ref(null)
const { presenceUsers } = useUserPresence(() => user.value ? [user.value.id] : [])
const profile = ref(null)
const loading = ref(true)
const pageError = ref('')
const userNotFound = ref(false)
const profileError = ref('')
const relationshipError = ref('')
const relationshipLoading = ref(false)
const partners = ref([])
const sentRequests = ref([])
const pendingRequests = ref([])
const sending = ref(false)
const showInvite = ref(false)
const inviteMessage = ref('')
const inviteError = ref('')
const matchTypes = [
  { value: 'friend', label: '交友' }, { value: 'study', label: '学习' }, { value: 'hobby', label: '兴趣' },
  { value: 'sports', label: '运动' }, { value: 'game', label: '游戏' }, { value: 'date', label: '恋爱' },
]
const matchType = ref(matchTypes.some(type => type.value === route.query.matchType) ? route.query.matchType : 'friend')
const matchTypeLabel = computed(() => matchTypes.find(type => type.value === matchType.value)?.label || '交友')
const detailFields = [
  { key: 'interests', label: '兴趣爱好' }, { key: 'personalityTraits', label: '性格特征' },
  { key: 'communicationStyle', label: '沟通风格' }, { key: 'preferences', label: '交友偏好' },
]
const futureActions = [
  { label: 'AI 破冰话题', note: '阶段 5 开放话题生成' },
]
const username = computed(() => user.value?.username?.trim() || '伙伴 ' + route.params.userId)
const tags = computed(() => parseProfileTags(profile.value?.tags))
const isSelf = computed(() => String(currentUser?.id) === String(route.params.userId))
const returnRoute = computed(() => route.query.from === 'home' ? '/home' : {
  path: '/partners',
  query: { tab: ['recommend', 'my-partners', 'received', 'sent', 'ai-match'].includes(route.query.tab) ? route.query.tab : 'recommend',
    matchType: matchTypes.some(type => type.value === route.query.matchType) ? route.query.matchType : 'friend' },
})
const relationship = computed(() => {
  const sameType = item => item.matchType === matchType.value
  const targetId = String(route.params.userId)
  if (partners.value.some(item => String(item.partnerUserId) === targetId && sameType(item))) return 'matched'
  if (sentRequests.value.some(item => String(item.toUserId) === targetId && sameType(item))) return 'sent'
  if (pendingRequests.value.some(item => String(item.fromUserId) === targetId && sameType(item))) return 'received'
  return 'none'
})
const fieldText = value => profileError.value ? '暂未获取' : value?.trim() || '暂未填写'
let loadVersion = 0

const loadRelationships = async (version) => {
  relationshipLoading.value = true
  const results = await Promise.allSettled([getMyPartners(), getSentRequests(), getPendingRequests()])
  if (version !== loadVersion) return
  const targets = [partners, sentRequests, pendingRequests]
  results.forEach((result, index) => {
    targets[index].value = result.status === 'fulfilled' && Array.isArray(result.value.data) ? result.value.data : []
  })
  relationshipError.value = results.some(result => result.status === 'rejected') ? '部分邀请状态暂未获取，发送时将由服务端校验。' : ''
  relationshipLoading.value = false
}

const loadDetail = async () => {
  const version = ++loadVersion
  const targetId = String(route.params.userId)
  loading.value = true
  pageError.value = ''
  profileError.value = ''
  relationshipError.value = ''
  userNotFound.value = false
  user.value = null
  profile.value = null
  partners.value = []
  sentRequests.value = []
  pendingRequests.value = []
  showInvite.value = false
  relationshipLoading.value = false
  matchType.value = matchTypes.some(type => type.value === route.query.matchType) ? route.query.matchType : 'friend'
  if (!/^[1-9]\d*$/.test(targetId) || !Number.isSafeInteger(Number(targetId))) {
    userNotFound.value = true
    pageError.value = '用户资料地址无效'
    loading.value = false
    return
  }
  const [identityResult, profileResult] = await Promise.allSettled([getUserById(targetId), getUserProfile(targetId)])
  if (version !== loadVersion) return
  if (identityResult.status === 'rejected' || !identityResult.value.data) {
    const error = identityResult.reason
    userNotFound.value = identityResult.status === 'fulfilled' || Number(error?.code || error?.response?.status) === 404
    pageError.value = userNotFound.value ? '这位用户不存在或已离开' : '用户资料加载失败'
  } else {
    user.value = identityResult.value.data
    if (profileResult.status === 'fulfilled') {
      profile.value = profileResult.value.data || null
    } else if (Number(profileResult.reason.code || profileResult.reason.response?.status) !== 404) {
      profileError.value = '伙伴画像暂时加载失败，已保留公开用户信息。'
    }
    if (!isSelf.value) loadRelationships(version)
  }
  loading.value = false
}

const handleInvite = () => {
  if (relationship.value === 'received') {
    router.push('/partners?tab=received')
    return
  }
  inviteError.value = ''
  inviteMessage.value = ''
  showInvite.value = true
}

const submitInvite = async () => {
  if (sending.value || isSelf.value || !user.value || relationship.value !== 'none') return
  sending.value = true
  inviteError.value = ''
  const targetId = user.value.id
  const selectedType = matchType.value
  try {
    await sendMatchRequest(targetId, selectedType, inviteMessage.value.trim())
    sentRequests.value.push({ toUserId: targetId, matchType: selectedType })
    showInvite.value = false
    ElMessage.success('匹配邀请已发送')
  } catch (error) {
    inviteError.value = error.message || '发送失败，请稍后重试'
  } finally {
    sending.value = false
  }
}

watch(() => route.params.userId, loadDetail, { immediate: true })
</script>

<style scoped>
.profile-detail { max-width: 1140px; margin: 0 auto; color: #e2e8f0; padding: 12px 0 32px; }
.profile-detail a { color: #7dd3fc; text-decoration: none; }
.back-link { display: inline-block; font-size: 14px; margin-bottom: 24px; }
.detail-panel { padding: 28px; border: 1px solid #2b3b54; border-radius: 18px; background: #162238; min-width: 0; }
.profile-header { display: flex; gap: 24px; align-items: center; margin-bottom: 24px; }
.identity { flex: 1; min-width: 0; }
.eyebrow { color: #79dcca; font-size: 12px; margin: 0 0 10px; letter-spacing: .08em; }
.identity h1 { margin: 0 0 12px; font-size: 30px; overflow-wrap: anywhere; }
.identity > p:last-child { margin: 0; font-size: 13px; color: #a9bad1; }
.primary-link { border: 1px solid #3d6b86; border-radius: 8px; padding: 10px 16px; font-size: 14px; }
.detail-grid { display: grid; grid-template-columns: minmax(0, 1.6fr) minmax(0, 1fr); gap: 24px; align-items: start; }
.section-heading { display: flex; justify-content: space-between; align-items: center; gap: 16px; margin-bottom: 24px; }
h2 { margin: 0; font-size: 18px; overflow-wrap: anywhere; }
.section-heading > span { color: #91a5bf; font-size: 12px; flex-shrink: 0; }
.profile-fields { margin: 0; }
.profile-fields > div { display: grid; grid-template-columns: 100px minmax(0, 1fr); gap: 16px; padding: 22px 0; border-top: 1px solid #293a52; }
dt { font-size: 13px; color: #96abc5; line-height: 1.8; }
dd { margin: 0; color: #e2e8f0; white-space: pre-wrap; overflow-wrap: anywhere; font-size: 14px; line-height: 1.8; }
.tags { display: flex; gap: 8px; flex-wrap: wrap; }
.profile-tag { color: #a5e4da; background: #1c403f; border-radius: 6px; padding: 2px 10px; font-size: 12px; }
.side-column { display: grid; gap: 24px; }
.interaction-panel p, .future-actions > p { color: #a9bad1; font-size: 13px; line-height: 1.8; }
.interaction-panel label { display: block; font-size: 12px; margin: 24px 0 10px; color: #a9bad1; }
.interaction-panel select { width: 100%; border: 1px solid #405570; border-radius: 8px; background: #1c2d43; color: #e2e8f0; padding: 12px; font: inherit; font-size: 14px; }
.interaction-panel a { display: inline-block; font-size: 13px; margin-top: 20px; }
.interaction-panel .relationship-note { font-size: 12px; color: #d4bf99; margin-bottom: 0; }
.future-action { display: flex; align-items: center; gap: 14px; padding: 10px 0; }
.future-action .el-button { min-width: 105px; background: #243249; color: #b0bfd3; border-color: #33445f; }
.future-action small { color: #91a5bf; font-size: 11px; line-height: 1.6; }
.profile-notice { padding: 14px; border: 1px solid #455064; border-radius: 8px; color: #dac69e; background: #2c3038; font-size: 13px; line-height: 1.8; }
.profile-notice p { margin-top: 0; }
.error-panel { text-align: center; padding: 60px 24px; }
.error-panel > i { font-size: 40px; color: #7dd3fc; }
.error-panel h1 { font-size: 24px; }
.error-panel p { color: #a9bad1; margin-bottom: 24px; font-size: 14px; }
.invite-description { margin-top: 0; line-height: 1.8; }
.invite-error { color: #d64646; font-size: 13px; line-height: 1.8; }
.profile-detail a:focus-visible { outline: 2px solid #7dd3fc; outline-offset: 4px; }
@media (max-width: 1000px) { .detail-grid { grid-template-columns: minmax(0, 1fr); } }
@media (max-width: 600px) {
  .profile-header { flex-wrap: wrap; gap: 18px; }
  .profile-header > .el-button, .profile-header > .primary-link { width: 100%; text-align: center; box-sizing: border-box; }
  .detail-panel { padding: 20px; }
  .identity h1 { font-size: 25px; }
  .profile-fields > div { grid-template-columns: 1fr; gap: 8px; padding: 18px 0; }
}
</style>
