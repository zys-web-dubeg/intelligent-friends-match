<template>
  <div class="team-detail-page">
    <PageNavigation back-to="/teams" back-label="返回队伍列表" />
    <!-- 页面头部 -->
    <div class="page-header glass-effect">
      <div class="header-info">
        <h2>{{ team?.name || '队伍详情' }}</h2>
        <p>成员数：{{ members.length }} 位真人 · 1 位 AI助手（共 {{ visibleMembers.length }} 位）</p>
      </div>
      <el-tag v-if="team" :type="accessLevelTag(team.accessLevel)" class="access-tag">
        {{ accessLevelText(team.accessLevel) }}
      </el-tag>
    </div>

    <el-row :gutter="24">
      <!-- 左侧：队伍信息和成员 -->
      <el-col :xs="24" :md="8">
        <!-- 队伍信息卡片 -->
        <div class="info-card glass-effect team-info-card">
          <div class="card-header info-header">
            <div class="header-icon info-icon">
              <i class="fa-solid fa-info-circle"></i>
            </div>
            <h3>队伍信息</h3>
          </div>
          <el-skeleton v-if="teamLoading" :rows="3" animated />
          <div v-else-if="teamError" class="section-notice" role="alert">
            <p>{{ teamError }}</p>
            <el-button class="detail-action" size="small" @click="loadTeamInfo">重新加载队伍</el-button>
          </div>
          <div v-else-if="team" class="info-content">
            <div class="info-item">
              <span class="info-label">名称</span>
              <span class="info-value">{{ team.name }}</span>
            </div>
            <div class="info-item">
              <span class="info-label">访问级别</span>
              <el-tag :type="accessLevelTag(team.accessLevel)" size="small">
                {{ accessLevelText(team.accessLevel) }}
              </el-tag>
            </div>
            <div v-if="team.personalityConstraint" class="info-item">
              <span class="info-label">个性约束</span>
              <span class="info-value">{{ team.personalityConstraint }}</span>
            </div>
          </div>
        </div>

        <!-- 成员列表卡片 -->
        <div class="member-card glass-effect members-list-card">
          <div class="card-header members-header">
            <div class="header-icon members-icon">
              <i class="fa-solid fa-users"></i>
            </div>
            <h3>成员列表</h3>
            <span class="member-count">{{ visibleMembers.length }}</span>
          </div>
          <el-skeleton v-if="membersLoading" :rows="5" animated />
          <div v-else-if="membersError" class="section-notice" role="alert">
            <p>{{ membersError }}</p>
            <el-button class="detail-action" size="small" @click="loadMembers">重新加载成员</el-button>
          </div>
          <div v-else-if="visibleMembers.length === 0" class="empty-state">
            <i class="fa-solid fa-user-slash"></i>
            <p>暂无成员</p>
          </div>
          <ul v-else class="member-list">
            <li v-for="member in visibleMembers" :key="member.id" class="member-item">
              <div class="member-avatar">
                <i v-if="member.senderType === 'AI'" class="fa-solid fa-robot"></i>
                <img v-else-if="member.avatar && !failedAvatars[member.avatar]" :src="member.avatar" :alt="`${member.nickname || '成员'}的头像`" @error="markAvatarFailed(member.avatar)" />
                <i v-else class="fa-solid fa-user"></i>
              </div>
              <div class="member-info">
                <span class="member-name">{{ member.nickname || `用户${member.userId}` }}</span>
                <OnlineStatus v-if="member.senderType !== 'AI'" :user="presenceUsers[member.userId]" />
                <span class="member-role" :class="{ admin: isManagerRole(member.role), ai: member.senderType === 'AI' }">
                  {{ member.senderType === 'AI' ? 'AI助手' : memberRoleLabel(member.role) }}
                </span>
                <template v-if="member.senderType !== 'AI'">
                  <span v-if="presenceUsers[member.userId]?.lastActiveTime" class="member-last-active">最后活跃：{{ memberLastActive(member.userId) }}</span>
                  <RouterLink class="member-profile-link" :to="{ name: 'UserProfileDetail', params: { userId: member.userId }, query: { from: 'team', teamId: String(teamId) } }">查看资料 →</RouterLink>
                  <UserSafetyActions :target-user-id="member.userId" :target-name="member.nickname || `用户${member.userId}`" />
                </template>
              </div>
            </li>
          </ul>
        </div>
      </el-col>

      <!-- 右侧：聊天区域 -->
      <el-col :xs="24" :md="16">
        <section class="collaboration-card glass-effect" aria-labelledby="team-collaboration-title">
          <div class="card-header">
            <div class="header-icon"><i class="fa-solid fa-list-check" aria-hidden="true"></i></div>
            <h3 id="team-collaboration-title">队伍协作</h3>
            <span v-if="currentMember" class="collaboration-role">{{ memberRoleLabel(currentMember.role) }}</span>
          </div>
          <el-skeleton v-if="membersLoading" :rows="4" animated />
          <div v-else-if="membersError" class="section-notice" role="alert">
            <p>请先加载成员信息，再使用队伍协作功能。</p>
            <el-button class="detail-action" size="small" @click="loadMembers">重试</el-button>
          </div>
          <el-tabs v-else-if="currentMember" v-model="collaborationTab" class="collaboration-tabs">
            <el-tab-pane label="队伍公告" name="announcements">
              <TeamAnnouncement :team-id="teamId" :current-user-id="user?.id" :members="members" :can-manage="canManage" />
            </el-tab-pane>
            <el-tab-pane label="任务清单" name="tasks" lazy>
              <TeamTaskList :team-id="teamId" :current-user-id="user?.id" :members="members" :can-manage="canManage" />
            </el-tab-pane>
            <el-tab-pane label="团队活动" name="activities" lazy>
              <TeamActivityList :team-id="teamId" :current-user-id="user?.id" :members="members" :can-manage="canManage" />
            </el-tab-pane>
            <el-tab-pane label="AI协作助手" name="ai-assist" lazy>
              <div class="team-ai-panel">
                <p class="team-ai-notice">AI 内容仅供参考，只在弹窗中预览和复制，不会自动发送群聊，也不会创建任务。生成失败不影响聊天。</p>
                <section class="team-ai-tool" aria-labelledby="team-ai-summary-title">
                  <h4 id="team-ai-summary-title">总结最近聊天</h4>
                  <p>仅读取队伍最近50条聊天记录（不足50条则使用现有记录），生成讨论摘要；不会修改聊天记录，也不代表完整历史。</p>
                  <el-button class="detail-action" :disabled="!teamAiAvailable" @click="openChatSummary">
                    总结最近聊天
                  </el-button>
                </section>
                <section class="team-ai-tool" aria-labelledby="team-ai-plan-title">
                  <h4 id="team-ai-plan-title">生成团队计划</h4>
                  <p id="team-ai-plan-hint">填写本次协作目标，点击按钮后再生成可供讨论的计划草案。</p>
                  <label class="team-ai-goal-label" for="team-ai-goal">计划目标（最多500字）</label>
                  <el-input
                    id="team-ai-goal"
                    v-model="teamPlanGoal"
                    class="team-ai-goal"
                    type="textarea"
                    :rows="4"
                    :maxlength="500"
                    show-word-limit
                    aria-describedby="team-ai-plan-hint"
                    placeholder="例如：两周内完成项目原型，明确分工、里程碑和风险"
                  />
                  <el-button class="detail-action" :disabled="!teamAiAvailable || !teamPlanGoal.trim() || teamPlanGoal.length > 500" @click="openTeamPlan">
                    生成团队计划
                  </el-button>
                </section>
              </div>
            </el-tab-pane>
          </el-tabs>
          <div v-else class="section-notice">
            <p>加入队伍后，即可查看公告、协作任务和报名活动。</p>
            <RouterLink class="member-profile-link" to="/teams">前往队伍列表</RouterLink>
          </div>
        </section>
        <div class="chat-card glass-effect">
          <div class="card-header">
            <div class="header-icon chat">
              <i class="fa-solid fa-comments"></i>
            </div>
            <h3>队伍聊天</h3>
            <div class="connection-status">
              <span :class="['status-dot', wsConnected ? 'online' : 'offline']"></span>
              <span class="status-text">{{ wsConnected ? '已连接' : '未连接' }}</span>
            </div>
          </div>
          <div class="chat-messages" ref="messageContainer">
            <div v-if="historyError" class="history-notice" role="alert">
              {{ historyError }}
              <el-button size="small" @click="loadHistory">重试历史记录</el-button>
            </div>
            <div 
              v-for="(msg, index) in messages"
              :key="index" 
              :class="['message-item', (msg.type || 'MESSAGE').toLowerCase(), { 'ai-message': msg.senderType === 'AI', 'my-message': msg.isMine }]"
            >
              <div v-if="msg.type === 'SYSTEM'" class="system-message">
                <span>{{ msg.message || msg.content }}</span>
              </div>
              <div v-else class="chat-message">
                <div class="message-avatar">
                  <i v-if="msg.senderType === 'AI'" class="fa-solid fa-robot"></i>
                  <img v-else-if="messageAvatar(msg)" :src="messageAvatar(msg)" :alt="`${msg.senderName || '成员'}的头像`" @error="markAvatarFailed(messageAvatar(msg))" />
                  <i v-else class="fa-solid fa-user"></i>
                </div>
                <div class="message-content">
                  <div class="message-header">
                    <span class="sender-name">{{ msg.senderType === 'AI' ? '🤖 AI助手' : (msg.senderName || `未知伙伴`) }}</span>
                    <span class="message-time">{{ formatTime(msg.timestamp) }}</span>
                  </div>
                  <div class="message-body" :class="{ 'ai-body': msg.senderType === 'AI', 'my-body': msg.isMine }">
                    {{ msg.content }}
                  </div>
                </div>
              </div>
            </div>
            <div v-if="aiThinking" class="ai-thinking" role="status" aria-live="polite">
              <i class="fa-solid fa-circle-notch fa-spin" aria-hidden="true"></i>
              AI助手正在思考，请稍候…
            </div>
          </div>
          <div class="chat-input">
            <div class="ai-toolbar">
              <el-button v-if="!aiConversationActive" class="conversation-button" size="small" plain :loading="aiConversationPending" :disabled="!wsConnected || !aiConversationReady" @click="setAiConversation(true)">
                @ AI助手
              </el-button>
              <template v-else>
                <el-tag class="conversation-status" type="success" size="small">连续对话中</el-tag>
                <el-button class="conversation-button" size="small" plain :loading="aiConversationPending" :disabled="!wsConnected || !aiConversationReady" @click="setAiConversation(false)">结束对话</el-button>
              </template>
              <span role="status" aria-live="polite">
                {{ !wsConnected ? '连接恢复后可继续对话' : !aiConversationReady ? '正在同步助手对话状态…' : aiConversationActive ? '直接发送即可继续提问，无需前缀；群成员均可看到对话' : '点击开启连续对话，或发送 @AI助手 唤醒' }}
              </span>
              <span v-if="aiConversationActive && aiThinking" class="ai-conversation-hint">请等本次回复完成后再追问；结束对话后，本次回复仍会送达。</span>
            </div>
            <div v-if="aiError" class="ai-error" role="alert">
              <span>{{ aiError }}</span>
              <el-button size="small" :disabled="!wsConnected || !aiConversationReady || aiThinking || aiConversationPending" @click="prepareAiRetry">{{ aiConversationActive ? '继续提问' : '开启助手对话' }}</el-button>
            </div>
            <div class="input-wrapper">
              <EmojiPicker :disabled="!wsConnected" @select="insertEmoji" />
              <el-input
                ref="messageInputRef"
                v-model="inputMessage"
                :placeholder="aiConversationActive ? '直接输入问题，无需添加前缀' : '输入群聊消息，或点击 AI助手 开启对话'"
                aria-label="输入队伍消息"
                :disabled="!wsConnected"
                @keydown.enter.exact="handleEnter"
                @blur="rememberSelection"
                @select="rememberSelection"
                clearable
                class="message-input"
              >
              </el-input>
              <el-button class="send-btn" @click="sendMessage" :disabled="!wsConnected || !inputMessage.trim() || isMessageTooLong(inputMessage)">
                <i class="fa-solid fa-paper-plane"></i>
                <span>发送</span>
              </el-button>
            </div>
            <p class="composer-hint" :class="{ 'is-too-long': isMessageTooLong(inputMessage) }">
              {{ messageLength(inputMessage) }} / {{ MAX_MESSAGE_LENGTH }} 字符 · {{ wsConnected ? 'Enter 发送' : '连接恢复后可发送，已输入内容会保留' }}
            </p>
          </div>
        </div>
      </el-col>
    </el-row>
    <AiAssistDialog
      v-if="teamAiAvailable"
      v-model="teamAiVisible"
      :title="teamAiTitle"
      :generate="teamAiGenerate"
    />
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { useRoute } from 'vue-router'
import { getTeamMembers } from '@/api/teamService'
import wsService from '@/api/websocket'
import { getUser } from '@/api/authService'
import apiClient from '@/api/httpClient'
import { ElMessage } from 'element-plus'
import { getUserProfilesBatch, getUserProfile } from '@/api/userProfileService'
import { getUsersBatch, getUserById } from '@/api/userService'
import { getTeamChatHistory } from '@/api/chatHistoryService'
import PageNavigation from '@/components/PageNavigation.vue'
import EmojiPicker from '@/components/EmojiPicker.vue'
import OnlineStatus from '@/components/OnlineStatus.vue'
import UserSafetyActions from '@/components/UserSafetyActions.vue'
import TeamAnnouncement from '@/components/TeamAnnouncement.vue'
import TeamTaskList from '@/components/TeamTaskList.vue'
import TeamActivityList from '@/components/TeamActivityList.vue'
import AiAssistDialog from '@/components/AiAssistDialog.vue'
import { summarizeTeamChat, generateTeamPlan } from '@/api/aiAssistService'
import { useUserPresence } from '@/composables/useUserPresence'
import { useEmojiInput, MAX_MESSAGE_LENGTH, messageLength, isMessageTooLong } from '@/composables/useEmojiInput'

const route = useRoute()
const teamId = route.params.id
const user = getUser()

const team = ref(null)
const members = ref([])
const teamLoading = ref(false)
const teamError = ref('')
const membersLoading = ref(true)
const membersError = ref('')
const collaborationTab = ref('announcements')
const isManagerRole = role => ['admin', 'owner', 'creator'].includes(role)
const memberRoleLabel = role => ['owner', 'creator'].includes(role) ? '创建者' : role === 'admin' ? '管理员' : '成员'
const currentMember = computed(() => members.value.find(member => String(member.userId) === String(user?.id)))
const canManage = computed(() => isManagerRole(currentMember.value?.role))
const { presenceUsers, refreshPresence } = useUserPresence(() => members.value.map(member => member.userId))
const memberLastActive = userId => {
  const time = presenceUsers.value[userId]?.lastActiveTime
  if (!time) return '暂无记录'
  const date = new Date(time)
  return Number.isNaN(date.getTime()) ? '暂无记录' : date.toLocaleString('zh-CN', { hour12: false })
}
let disposed = false
const teamAiAvailable = computed(() => !!currentMember.value && !membersLoading.value && !membersError.value)
const teamAiVisible = ref(false)
const teamAiTitle = ref('')
const teamAiGenerate = ref(signal => summarizeTeamChat(teamId, signal))
const teamPlanGoal = ref('')

const openChatSummary = () => {
  if (disposed || !teamAiAvailable.value) return
  teamAiTitle.value = '最近50条聊天总结（只读）'
  teamAiGenerate.value = signal => summarizeTeamChat(teamId, signal)
  teamAiVisible.value = true
}

const openTeamPlan = () => {
  if (disposed || !teamAiAvailable.value) return
  const goal = teamPlanGoal.value.trim()
  if (!goal || goal.length > 500) {
    ElMessage.warning('请填写1至500字的计划目标')
    return
  }
  teamAiTitle.value = '团队计划草案（只读）'
  teamAiGenerate.value = signal => generateTeamPlan(teamId, goal, signal)
  teamAiVisible.value = true
}

watch(teamAiAvailable, available => {
  if (!available) teamAiVisible.value = false
})

const visibleMembers = computed(() => [
  {
    id: 'ai_assistant',
    userId: 'ai_assistant',
    nickname: 'AI助手',
    role: 'assistant',
    senderType: 'AI'
  },
  ...members.value
])
const messages = ref([])
const inputMessage = ref('')
const messageInputRef = ref(null)
const historyError = ref('')
const { rememberSelection, insertEmoji } = useEmojiInput(inputMessage, messageInputRef)
const wsConnected = ref(false)
const messageContainer = ref(null)

const senderCache = ref({})
const failedAvatars = ref({})
const senderRequests = new Map()

const senderDetails = (senderId) => {
  const member = members.value.find(item => String(item.userId) === String(senderId))
  const cached = senderCache.value[String(senderId)]
  const currentUser = String(senderId) === String(user?.id) ? user : null
  return {
    senderName: member?.nickname || cached?.username || currentUser?.nickname || currentUser?.username || `用户${senderId}`,
    senderAvatar: member?.avatar || cached?.avatar || currentUser?.avatar || null
  }
}

const messageAvatar = (message) => {
  const avatar = senderDetails(message.senderId).senderAvatar || message.senderAvatar
  return avatar && !failedAvatars.value[avatar] ? avatar : null
}

const markAvatarFailed = (avatar) => {
  if (avatar) failedAvatars.value[avatar] = true
}

const loadSenderDetails = (senderId) => {
  if (senderRequests.has(String(senderId))) return senderRequests.get(String(senderId))
  const request = Promise.allSettled([getUserById(senderId), getUserProfile(senderId)]).then(([userResult, profileResult]) => {
    if (disposed) return
    const userInfo = userResult.status === 'fulfilled' && userResult.value.code === 200 ? userResult.value.data : null
    const profile = profileResult.status === 'fulfilled' && profileResult.value.code === 200 ? profileResult.value.data : null
    senderCache.value[String(senderId)] = { username: userInfo?.username, avatar: profile?.avatar }
    messages.value.forEach(message => {
      if (String(message.senderId) === String(senderId)) Object.assign(message, senderDetails(senderId))
    })
  }).finally(() => senderRequests.delete(String(senderId)))
  senderRequests.set(String(senderId), request)
  return request
}

const scrollToBottom = () => {
  nextTick(() => {
    const container = messageContainer.value
    if (container) container.scrollTop = container.scrollHeight
  })
}

const aiThinking = ref(false)
const aiError = ref('')
const aiConversationActive = ref(false)
const aiConversationReady = ref(false)
const aiConversationPending = ref(false)
const aiOnline = ref(false) // AI助手在线状态

const showInitialAIMessage = () => {
  if (messages.value.some(msg => msg.senderType === 'AI' && msg.isInitialAI)) return

  aiOnline.value = true
  messages.value.unshift({
    type: 'AI_MESSAGE',
    senderType: 'AI',
    senderId: 'ai_assistant',
    senderName: 'AI助手',
    content: '大家好，我是队伍聊天助手。点击「@ AI助手」或发送「AI助手，帮我总结讨论」即可开启连续对话，之后直接提问就行。聊完点击「结束对话」恢复普通群聊，其他成员的聊天不会自动触发我。',
    timestamp: Date.now(),
    isMine: false,
    isInitialAI: true
  })
  scrollToBottom()
}

// 从路由状态获取队伍信息（从列表页传过来）
if (route.state?.team) {
  team.value = route.state.team
} else {
  // 如果没有传入，使用默认值，等待onMounted中获取真实数据
  team.value = { id: teamId, name: '队伍' + teamId, accessLevel: 0 }
}

const accessLevelText = (level) => {
  const map = { 0: '公开', 1: '审核', 2: '私有' }
  return map[level] || '未知'
}

const accessLevelTag = (level) => {
  const map = { 0: 'success', 1: 'warning', 2: 'danger' }
  return map[level] || 'info'
}

const formatTime = (timestamp) => {
  if (!timestamp) return ''
  const date = new Date(timestamp)
  return date.toLocaleTimeString('zh-CN', {hour: '2-digit', minute: '2-digit'})
}

const setAiConversation = (active) => {
  if (!wsConnected.value || !aiConversationReady.value || aiConversationPending.value) return
  aiError.value = ''
  aiConversationPending.value = true
  if (!wsService.setAiConversation(active)) {
    aiConversationPending.value = false
    ElMessage.error('助手对话状态更新失败，请检查连接')
    return
  }
  if (active) messageInputRef.value?.focus()
}

const prepareAiRetry = () => {
  if (!aiConversationActive.value) setAiConversation(true)
  messageInputRef.value?.focus()
}

const sendMessage = () => {
  const content = inputMessage.value.trim()
  if (!content || !wsConnected.value) return
  if (isMessageTooLong(content)) {
    ElMessage.warning(`消息最多 ${MAX_MESSAGE_LENGTH} 个字符`)
    return
  }

  // 立即在界面上显示用户发送的消息
  const userMessage = {
    content: content,
    senderId: user?.id,
    ...senderDetails(user?.id),
    senderType: 'USER',
    timestamp: Date.now(),
    type: 'MESSAGE',
    isMine: true
  }
  
  messages.value.push(userMessage)
  scrollToBottom()
  
  const sent = wsService.send(content, 'MESSAGE')
  if (!sent) {
    // 如果发送失败，移除刚添加的消息并显示错误
    messages.value.pop()
    ElMessage.error('消息发送失败，请检查连接')
  } else {
    inputMessage.value = ''
  }
}

const handleEnter = (event) => {
  if (event.isComposing || event.keyCode === 229) return
  event.preventDefault()
  sendMessage()
}

const loadHistory = async () => {
  historyError.value = ''
  try {
    const response = await getTeamChatHistory(teamId)
    if (disposed) return
    const history = (Array.isArray(response.data) ? response.data : []).map(message => {
      return { ...message, type: message.senderType === 'AI' ? 'AI_MESSAGE' : 'MESSAGE',
        isMine: String(message.senderId) === String(user?.id),
        ...senderDetails(message.senderId) }
    })
    const pendingMessages = messages.value.filter(message => !message.isInitialAI)
    const messageKey = message => `${message.senderId}:${new Date(message.timestamp).getTime()}:${message.content}`
    const historyKeys = new Set(history.map(messageKey))
    messages.value = [...history, ...pendingMessages.filter(message => !historyKeys.has(messageKey(message)))]
    const unknownSenders = new Set(history.filter(message => message.senderType !== 'AI'
      && !members.value.some(member => String(member.userId) === String(message.senderId))).map(message => message.senderId))
    unknownSenders.forEach(senderId => loadSenderDetails(senderId))
    if (!messages.value.some(message => message.senderType === 'AI')) showInitialAIMessage()
    scrollToBottom()
  } catch {
    if (!disposed) historyError.value = '历史记录加载失败，仍可接收新消息。'
  }
}

// WebSocket 事件处理
let unbindConnect, unbindMessage, unbindSystem, unbindError, unbindClose, unbindAIThinking, unbindAITrigger, unbindAIConversation

const loadTeamInfo = async () => {
  teamLoading.value = true
  teamError.value = ''
  try {
    const response = await apiClient.get(`/api/v1/teams/${teamId}`)
    if (disposed) return
    team.value = response.data
  } catch (error) {
    if (!disposed) teamError.value = error.message || '队伍信息加载失败'
  } finally {
    if (!disposed) teamLoading.value = false
  }
}

const loadMembers = async () => {
  membersLoading.value = true
  membersError.value = ''
  try {
    const res = await getTeamMembers(teamId)
    if (disposed) return
    const teamMembers = res.data || []
    
    // 获取所有成员的用户资料以获取头像信息
    const userIds = teamMembers.map(member => member.userId)
    if (userIds.length > 0) {
      try {
        const [profilesResult, usersResult] = await Promise.allSettled([getUserProfilesBatch(userIds), getUsersBatch(userIds)])
        if (disposed) return
        const profilesRes = profilesResult.status === 'fulfilled' ? profilesResult.value : null
        const profilesMap = {}
        if (profilesRes?.code === 200 && Array.isArray(profilesRes.data)) {
          profilesRes.data.forEach(profile => {
            profilesMap[profile.userId] = profile
          })
        }
        
        // 同时获取用户基本信息（包括username）
        const usersRes = usersResult.status === 'fulfilled' ? usersResult.value : null
        const usersMap = {}
        if (usersRes?.code === 200 && Array.isArray(usersRes.data)) {
          usersRes.data.forEach(user => {
            usersMap[user.id] = user
          })
        }
        
        // 将头像和用户名信息合并到成员列表中
        members.value = teamMembers.map(member => {
          const profile = profilesMap[member.userId]
          const userInfo = usersMap[member.userId]
          senderCache.value[String(member.userId)] = { username: userInfo?.username, avatar: profile?.avatar }
          return {
            ...member,
            avatar: profile?.avatar || null,
            nickname: userInfo?.username || `用户${member.userId}`
          }
        })
      } catch (profileErr) {
        console.error('获取成员信息失败:', profileErr)
        // 如果获取信息失败，仍然显示基本信息
        members.value = teamMembers
      }
    } else {
      members.value = teamMembers
    }
  } catch (error) {
    if (!disposed) {
      members.value = []
      membersError.value = error.message || '成员列表加载失败'
    }
  } finally {
    if (!disposed) membersLoading.value = false
  }
}

onMounted(async () => {
  showInitialAIMessage()
  await Promise.all([loadTeamInfo(), loadMembers()])
  if (disposed) return

  await loadHistory()
  if (disposed) return

  // 注册WebSocket事件
  unbindConnect = wsService.on('connect', (data) => {
    wsConnected.value = true
    aiConversationReady.value = false
    aiConversationPending.value = false
    refreshPresence()
    console.log('已连接到聊天服务器')
    // 可选：如果需要显示连接成功的系统消息，取消下面的注释
    // messages.value.push({type: 'SYSTEM', message: '已连接到聊天服务器', timestamp: Date.now()})
    // scrollToBottom()
  })

  unbindMessage = wsService.on('message', (data) => {
    const senderId = data.senderId ?? data.senderUserId ?? data.sender_user_id ?? data.sender_id
    const isMine = String(senderId) === String(user?.id)
    
    // 检查是否是刚刚发送的消息（避免重复显示）
    const lastMessage = messages.value[messages.value.length - 1]
    if (lastMessage && lastMessage.content === data.content && isMine) {
      // 如果是重复消息，只更新时间戳和类型，不添加新条目
      lastMessage.timestamp = data.timestamp || Date.now()
      lastMessage.type = data.type || 'MESSAGE'
      Object.assign(lastMessage, senderDetails(senderId))
      return
    }
    
    // 构建消息对象
    const processedMessage = {
      ...data,
      senderId,
      isMine,
      senderType: data.senderType || 'HUMAN',
      ...senderDetails(senderId)
    }

    // 更新AI在线状态
    if (data.senderType === 'AI') {
      aiOnline.value = true
      aiThinking.value = false
      aiError.value = ''
    }

    messages.value.push(processedMessage)
    if (data.senderType !== 'AI' && senderId != null && !senderCache.value[String(senderId)]) loadSenderDetails(senderId)
    scrollToBottom()
  })

  unbindSystem = wsService.on('system', (data) => {
    messages.value.push(data)

    // 处理AI相关系统消息
    if (data.message?.includes('AI') || data.message?.includes('助手')) {
      aiOnline.value = true
    }

    scrollToBottom()
  })

  unbindError = wsService.on('error', (data) => {
    if (!wsService.isConnected()) wsConnected.value = false
    if (data.code === 'AI_BUSY') {
      ElMessage.warning(data.message)
      return
    }
    if (data.code === 'AI_REPLY_FAILED') {
      aiThinking.value = false
      aiError.value = data.message || 'AI助手暂时未能回复，请稍后重新发送问题重试。'
      scrollToBottom()
      return
    }
    ElMessage.error(data.message || '连接出错')
  })

  unbindClose = wsService.on('close', () => {
    wsConnected.value = false
    aiThinking.value = false
    aiConversationReady.value = false
    aiConversationPending.value = false
    refreshPresence()
    messages.value.push({type: 'SYSTEM', message: '连接已断开', timestamp: Date.now()})
    scrollToBottom()
  })

  unbindAIConversation = wsService.on('ai_conversation', (data) => {
    if (String(data.teamId) !== String(teamId) || String(data.userId) !== String(user?.id)) return
    aiConversationActive.value = data.active === true
    aiConversationReady.value = true
    aiConversationPending.value = false
    aiError.value = ''
  })

  // AI思考状态
  unbindAIThinking = wsService.on('ai_thinking', (data) => {
    aiThinking.value = data.thinking || false
    if (data.thinking) {
      aiError.value = ''
      aiOnline.value = true // AI开始思考表示在线
    }
    scrollToBottom()
  })

  // AI触发状态
  unbindAITrigger = wsService.on('ai_trigger', (data) => {
    if (data.type === 'AI_TRIGGER') {
      messages.value.push({
        type: 'SYSTEM',
        message: 'AI助手已收到触发信号，正在准备参与对话...',
        timestamp: Date.now()
      })
      scrollToBottom()
    }
  })

  // 建立WebSocket连接
  if (user?.id) {
    wsService.connect(teamId, user.id)
  }
})

onUnmounted(() => {
  disposed = true
  unbindConnect?.()
  unbindMessage?.()
  unbindSystem?.()
  unbindError?.()
  unbindClose?.()
  unbindAIThinking?.()
  unbindAITrigger?.()
  unbindAIConversation?.()
  wsService.disconnect()
})
</script>

<style scoped>
.team-detail-page {
  padding: 24px;
  min-height: 100vh;
  background: #0f172a;
}

.team-detail-content {
  max-width: 1400px;
  margin: 0 auto;
}

.collaboration-card {
  padding: 24px;
  margin-bottom: 20px;
  border: 1px solid rgba(14, 165, 233, 0.2);
  border-radius: 16px;
  background: rgba(15, 23, 42, 0.8);
}

.collaboration-role {
  margin-left: auto;
  color: #94a3b8;
  font-size: 13px;
}

.section-notice {
  padding: 16px;
  color: #a8b5c9;
  line-height: 1.7;
}

.member-last-active {
  display: block;
  margin-top: 6px;
  color: #94a3b8;
  font-size: 12px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}

.member-profile-link {
  display: inline-block;
  margin-top: 6px;
  color: #7dd3fc;
  font-size: 13px;
  text-decoration: none;
}

.member-profile-link:hover {
  color: #bae6fd;
  text-decoration: underline;
}

:deep(.detail-action.el-button) {
  --el-button-bg-color: #1e293b;
  --el-button-border-color: #475569;
  --el-button-text-color: #cbd5e1;
  --el-button-hover-bg-color: #26364c;
  --el-button-hover-border-color: #38bdf8;
  --el-button-hover-text-color: #e0f2fe;
}

.collaboration-tabs {
  --el-color-primary: #38bdf8;
  --el-text-color-primary: #e2e8f0;
  --el-border-color-light: #334155;
}

.collaboration-tabs :deep(.el-tabs__item) {
  color: #94a3b8;
}

.collaboration-tabs :deep(.el-tabs__item.is-active) {
  color: #38bdf8;
}

.collaboration-tabs :deep(.el-tabs__nav-wrap::after) {
  background: #334155;
}

.team-ai-panel {
  display: grid;
  gap: 16px;
}

.team-ai-notice {
  margin: 0;
  color: #94a3b8;
  font-size: 13px;
  line-height: 1.7;
}

.team-ai-tool {
  padding: 18px;
  border: 1px solid #334155;
  border-radius: 12px;
  background: rgba(30, 41, 59, 0.5);
}

.team-ai-tool h4 {
  margin: 0 0 8px;
  color: #e2e8f0;
  font-size: 15px;
}

.team-ai-tool p {
  margin: 0 0 14px;
  color: #94a3b8;
  font-size: 13px;
  line-height: 1.7;
}

.team-ai-goal-label {
  display: block;
  margin-bottom: 8px;
  color: #cbd5e1;
  font-size: 13px;
}

.team-ai-goal {
  --el-input-text-color: #e2e8f0;
  --el-input-bg-color: #0f172a;
  --el-input-border-color: #475569;
  --el-input-hover-border-color: #64748b;
  --el-input-focus-border-color: #38bdf8;
  --el-input-placeholder-color: #94a3b8;
  margin-bottom: 14px;
}

.team-ai-goal :deep(.el-input__count) {
  color: #94a3b8;
  background: #0f172a;
}

/* 页面头部 */
.page-header {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 24px;
  border-radius: 16px;
  margin-bottom: 24px;
}

.header-info h2 {
  margin: 0 0 6px 0;
  font-size: 24px;
  font-weight: 700;
  color: #f1f5f9;
}

.header-info p {
  margin: 0;
  color: #64748b;
  font-size: 14px;
}

.access-tag {
  padding: 6px 14px;
  border-radius: 20px;
  font-size: 12px;
  font-weight: 500;
}

:deep(.access-tag.el-tag--success) {
  background: rgba(34, 197, 94, 0.15);
  border-color: rgba(34, 197, 94, 0.3);
  color: #4ade80;
}

:deep(.access-tag.el-tag--warning) {
  background: rgba(245, 158, 11, 0.15);
  border-color: rgba(245, 158, 11, 0.3);
  color: #fbbf24;
}

:deep(.access-tag.el-tag--danger) {
  background: rgba(239, 68, 68, 0.15);
  border-color: rgba(239, 68, 68, 0.3);
  color: #f87171;
}

/* 卡片通用样式 */
.info-card,
.member-card,
.chat-card {
  padding: 24px;
  border-radius: 16px;
  margin-bottom: 20px;
}

.card-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.1);
}

.header-icon {
  width: 36px;
  height: 36px;
  background: linear-gradient(135deg, rgba(14, 165, 233, 0.2) 0%, rgba(139, 92, 246, 0.2) 100%);
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #0ea5e9;
  font-size: 16px;
}

.header-icon.chat {
  background: linear-gradient(135deg, rgba(236, 72, 153, 0.2) 0%, rgba(139, 92, 246, 0.2) 100%);
  color: #ec4899;
}

.card-header h3 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #f1f5f9;
}

.member-count {
  margin-left: auto;
  padding: 4px 12px;
  background: rgba(14, 165, 233, 0.15);
  border-radius: 20px;
  font-size: 12px;
  color: #0ea5e9;
}

/* 队伍信息卡片 */
.team-info-card {
  background: linear-gradient(135deg, rgba(14, 165, 233, 0.08) 0%, rgba(59, 130, 246, 0.05) 100%);
  border: 1px solid rgba(14, 165, 233, 0.25);
  box-shadow: 0 8px 32px rgba(14, 165, 233, 0.15), inset 0 1px 0 rgba(255, 255, 255, 0.1);
  margin-bottom: 24px;
}

.info-header {
  background: linear-gradient(135deg, rgba(14, 165, 233, 0.15) 0%, rgba(59, 130, 246, 0.1) 100%);
  border-bottom: 2px solid rgba(14, 165, 233, 0.3);
  padding: 18px 20px;
}

.info-icon {
  background: linear-gradient(135deg, #0ea5e9 0%, #3b82f6 100%);
  color: #ffffff;
  box-shadow: 0 4px 12px rgba(14, 165, 233, 0.4);
}

.info-content {
  padding: 8px 0;
}

.info-content .info-item {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  padding: 14px 20px;
  border-bottom: 1px solid rgba(14, 165, 233, 0.1);
  transition: background 0.2s ease;
}

.info-content .info-item:hover {
  background: rgba(14, 165, 233, 0.05);
}

.info-content .info-item:last-child {
  border-bottom: none;
}

.info-content .info-label {
  color: #94a3b8;
  font-size: 13px;
  font-weight: 500;
}

.info-content .info-value {
  color: #f1f5f9;
  font-size: 14px;
  font-weight: 500;
}

/* 成员列表卡片 */
.members-list-card {
  background: linear-gradient(135deg, rgba(139, 92, 246, 0.08) 0%, rgba(168, 85, 247, 0.05) 100%);
  border: 1px solid rgba(139, 92, 246, 0.25);
  box-shadow: 0 8px 32px rgba(139, 92, 246, 0.15), inset 0 1px 0 rgba(255, 255, 255, 0.1);
}

.members-header {
  background: linear-gradient(135deg, rgba(139, 92, 246, 0.15) 0%, rgba(168, 85, 247, 0.1) 100%);
  border-bottom: 2px solid rgba(139, 92, 246, 0.3);
  padding: 18px 20px;
}

.members-icon {
  background: linear-gradient(135deg, #8b5cf6 0%, #a855f7 100%);
  color: #ffffff;
  box-shadow: 0 4px 12px rgba(139, 92, 246, 0.4);
}

/* 成员列表 */
.empty-state {
  text-align: center;
  padding: 40px 20px;
  color: #94a3b8;
  background: rgba(139, 92, 246, 0.05);
  border-radius: 12px;
  margin: 16px 0;
}

.empty-state i {
  font-size: 40px;
  margin-bottom: 16px;
  color: #8b5cf6;
  opacity: 0.6;
}

.empty-state p {
  margin: 0;
  font-size: 14px;
  color: #94a3b8;
}

.member-list {
  list-style: none;
  padding: 0;
  margin: 0;
}

.member-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  border-radius: 10px;
  margin-bottom: 8px;
  transition: all 0.3s ease;
  background: rgba(139, 92, 246, 0.05);
  border: 1px solid rgba(139, 92, 246, 0.1);
}

.member-item:hover {
  background: rgba(139, 92, 246, 0.12);
  border-color: rgba(139, 92, 246, 0.25);
  transform: translateX(4px);
  box-shadow: 0 4px 12px rgba(139, 92, 246, 0.15);
}

.member-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: linear-gradient(135deg, #8b5cf6 0%, #a855f7 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #ffffff;
  font-size: 16px;
  box-shadow: 0 4px 12px rgba(139, 92, 246, 0.3);
  overflow: hidden;
}

.member-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.member-info {
  flex: 1;
}

.member-name {
  display: block;
  color: #f1f5f9;
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 2px;
}

.member-role {
  display: inline-block;
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 10px;
  background: rgba(139, 92, 246, 0.15);
  color: #a78bfa;
  font-weight: 500;
}

.member-role.admin {
  background: linear-gradient(135deg, rgba(248, 113, 113, 0.2) 0%, rgba(239, 68, 68, 0.15) 100%);
  color: #f87171;
  border: 1px solid rgba(248, 113, 113, 0.3);
}

.member-role.ai {
  background: rgba(14, 165, 233, 0.18);
  color: #38bdf8;
  border: 1px solid rgba(14, 165, 233, 0.35);
}

/* 聊天卡片 */
.chat-card {
  height: calc(100vh - 200px);
  display: flex;
  flex-direction: column;
}

.connection-status {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #ef4444;
}

.status-dot.online {
  background: #22c55e;
}

.status-text {
  font-size: 12px;
  color: #64748b;
}

/* 聊天消息区域 */
.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 12px;
}

.chat-messages::-webkit-scrollbar {
  width: 6px;
}

.chat-messages::-webkit-scrollbar-track {
  background: rgba(255, 255, 255, 0.05);
  border-radius: 3px;
}

.chat-messages::-webkit-scrollbar-thumb {
  background: rgba(148, 163, 184, 0.3);
  border-radius: 3px;
}

/* 消息项 */
.message-item {
  margin-bottom: 16px;
}

/* 系统消息 */
.system-message {
  text-align: center;
  padding: 8px 16px;
  background: rgba(255, 255, 255, 0.05);
  border-radius: 20px;
  font-size: 12px;
  color: #64748b;
}

/* 聊天消息 */
.chat-message {
  display: flex;
  gap: 12px;
}

.my-message .chat-message {
  flex-direction: row-reverse;
  justify-content: flex-start;
}

.my-message .message-avatar {
  background: linear-gradient(135deg, rgba(14, 165, 233, 0.3) 0%, rgba(139, 92, 246, 0.3) 100%);
  color: #0ea5e9;
}

.my-message .message-content {
  text-align: right;
}

.my-message .message-header {
  flex-direction: row-reverse;
}

.message-avatar {
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #64748b;
  font-size: 14px;
  flex-shrink: 0;
}

.message-avatar img {
  width: 100%;
  height: 100%;
  border-radius: 50%;
  object-fit: cover;
}

.ai-message .message-avatar {
  background: linear-gradient(135deg, rgba(14, 165, 233, 0.3) 0%, rgba(139, 92, 246, 0.3) 100%);
  color: #0ea5e9;
}

.message-content {
  max-width: 70%;
  min-width: 0;
}

.my-message .message-content {
  text-align: right;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}

.message-header {
  display: flex;
  gap: 8px;
  margin-bottom: 6px;
}

.my-message .message-header {
  flex-direction: row-reverse;
}

.sender-name {
  font-size: 13px;
  font-weight: 500;
  color: #94a3b8;
}

.ai-message .sender-name {
  color: #0ea5e9;
}

.message-time {
  font-size: 12px;
  color: #475569;
}

.message-body {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  padding: 12px 16px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid rgba(255, 255, 255, 0.08);
  word-break: break-all;
  font-size: 14px;
  color: #f1f5f9;
}

.ai-body {
  background: rgba(14, 165, 233, 0.1);
  border-color: rgba(14, 165, 233, 0.2);
}

.my-body {
  background: linear-gradient(135deg, #0ea5e9 0%, #8b5cf6 100%);
  border-color: transparent;
}

/* 聊天输入区域 */
.chat-input {
  padding-top: 16px;
  border-top: 1px solid rgba(255, 255, 255, 0.1);
}

.chat-card :deep(.el-button) {
  --el-button-bg-color: #1b293f;
  --el-button-border-color: #3a4b65;
  --el-button-text-color: #d7e3f4;
  --el-button-hover-bg-color: #223b55;
  --el-button-hover-border-color: #38bdf8;
  --el-button-hover-text-color: #e0f2fe;
  --el-button-active-bg-color: #183047;
  --el-button-active-border-color: #0ea5e9;
  --el-button-active-text-color: #e0f2fe;
  --el-button-disabled-bg-color: #172235;
  --el-button-disabled-border-color: #2c3b52;
  --el-button-disabled-text-color: #7d8ea6;
}

.chat-card :deep(.el-button:focus-visible) {
  outline: 2px solid #38bdf8;
  outline-offset: 3px;
}

.conversation-button {
  border-radius: 8px;
}

.conversation-status.el-tag {
  --el-tag-bg-color: rgba(16, 185, 129, 0.12);
  --el-tag-border-color: rgba(52, 211, 153, 0.35);
  --el-tag-text-color: #6ee7b7;
  border-radius: 6px;
}

.input-wrapper {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
}

.message-input { min-width: 0; }
.ai-toolbar { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 10px; color: #a8b5c9; font-size: 12px; }
.ai-conversation-hint { width: 100%; color: #a8b5c9; line-height: 1.6; }
.ai-thinking { display: flex; align-items: center; gap: 8px; padding: 10px; color: #7dd3fc; font-size: 13px; }
.ai-error { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 10px; color: #fda4af; font-size: 13px; line-height: 1.6; }
.composer-hint { margin: 8px 0 0; color: #a8b5c9; font-size: 12px; }
.composer-hint.is-too-long { color: #fda4af; }
.history-notice { color: #fcd34d; line-height: 1.7; margin-bottom: 12px; }

@media (max-width: 767px) {
  .team-detail-page { padding: 16px; }
  .chat-card { margin-top: 20px; }
  .chat-messages { padding: 8px; }
  .message-content { max-width: 82%; }
}

.input-icon {
  position: absolute;
  left: 14px;
  top: 50%;
  transform: translateY(-50%);
  color: #64748b;
  z-index: 1;
}

:deep(.message-input .el-input__wrapper) {
  min-height: 44px;
  box-sizing: border-box;
  padding-left: 12px;
  border-radius: 12px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  background: #182338;
  box-shadow: none;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

:deep(.message-input .el-input__wrapper.is-focus) {
  border-color: #0ea5e9;
  box-shadow: 0 0 0 3px rgba(14, 165, 233, 0.2);
}

:deep(.message-input .el-input__inner) {
  color: #f1f5f9;
  background: transparent;
}

:deep(.message-input .el-input__inner::placeholder) {
  color: #8394ad;
}

:deep(.message-input.is-disabled .el-input__wrapper) {
  background: #172235;
  border-color: #2c3b52;
  box-shadow: none;
}

:deep(.message-input.is-disabled .el-input__inner) {
  -webkit-text-fill-color: #7d8ea6;
}

.chat-card .send-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  gap: 6px;
  height: 44px;
  margin: 0;
  padding: 10px 20px;
  background: #087ba8;
  color: #f0f9ff;
  border: 1px solid #1599c8;
  border-radius: 10px;
  font-weight: 500;
  transition: background-color 0.2s ease, border-color 0.2s ease;
}

.chat-card .send-btn:hover:not(:disabled) {
  background: #0a91c1;
  border-color: #38bdf8;
}

.chat-card .send-btn:active:not(:disabled) {
  background: #06678e;
}

.chat-card .send-btn:disabled {
  background: #1b293f;
  border-color: #2c3b52;
  color: #7d8ea6;
  cursor: not-allowed;
}
</style>
