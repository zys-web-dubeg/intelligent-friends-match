<template>
  <AppLayout>
    <div class="dashboard">
      <header class="dashboard-header">
        <div>
          <p class="eyebrow">我的工作台 <span>· {{ today }}</span></p>
          <h1>你好，{{ currentUser?.username || '新伙伴' }}</h1>
          <p class="welcome-copy">从一次交流开始，找到同频的伙伴。</p>
        </div>
        <el-button class="refresh-button" :loading="refreshing" @click="refreshDashboard">
          <i class="fa-solid fa-rotate-right" aria-hidden="true"></i>刷新工作台
        </el-button>
      </header>

      <nav class="shortcuts" aria-label="快捷操作">
        <RouterLink v-for="shortcut in shortcuts" :key="shortcut.title" :to="shortcut.to" class="shortcut">
          <span class="shortcut-icon" :class="shortcut.color"><i :class="shortcut.icon" aria-hidden="true"></i></span>
          <span><strong>{{ shortcut.title }}</strong><small>{{ shortcut.description }}</small></span>
          <i class="fa-solid fa-arrow-up-right-from-square shortcut-arrow" aria-hidden="true"></i>
        </RouterLink>
      </nav>

      <div class="dashboard-grid">
        <section class="dashboard-panel recommendations" aria-labelledby="recommendations-title">
          <div class="panel-heading">
            <div><p class="eyebrow">发现同频的人</p><h2 id="recommendations-title">今日推荐伙伴</h2></div>
            <RouterLink to="/partners">查看全部 <span aria-hidden="true">↗</span></RouterLink>
          </div>
          <p class="panel-description">根据现有画像，为你推荐适合交友的伙伴。</p>
          <el-skeleton v-if="states.recommendations.loading" :rows="5" animated />
          <div v-else-if="states.recommendations.error" class="section-state" role="alert">
            <p>{{ states.recommendations.error }}</p>
            <el-button size="small" @click="loadRecommendations">重试推荐</el-button>
          </div>
          <div v-else-if="!recommendations.length" class="section-state">
            <i class="fa-regular fa-compass" aria-hidden="true"></i>
            <h3>新伙伴正在路上</h3>
            <p>先完善画像，或到伙伴匹配页探索更多可能。</p>
            <RouterLink to="/user-profile?edit=true">完善画像 →</RouterLink>
          </div>
          <div v-else class="partner-preview-list">
            <RouterLink v-for="item in recommendations" :key="item.userProfile.userId" class="partner-preview"
              :to="{ name: 'UserProfileDetail', params: { userId: item.userProfile.userId }, query: { from: 'home', matchType: 'friend' } }">
              <el-avatar :size="48" :src="item.userProfile.avatar || undefined">
                {{ (item.userProfile.username || '伙').slice(0, 1) }}
              </el-avatar>
              <div class="partner-copy">
                <h3>{{ item.userProfile.username || '伙伴 ' + item.userProfile.userId }} <small v-if="item.userProfile.mbtiType">{{ item.userProfile.mbtiType }}</small></h3>
                <p>{{ parseProfileTags(item.userProfile.tags).slice(0, 3).join(' · ') || '还未填写个人标签' }}</p>
                <p class="partner-interest">{{ item.userProfile.interests?.trim() || '兴趣爱好待补充' }}</p>
                <OnlineStatus :user="presenceUsers[item.userProfile.userId]" />
              </div>
              <span class="profile-arrow" aria-label="查看资料">→</span>
            </RouterLink>
          </div>
        </section>

        <div class="profile-column">
          <ProfileCompleteness :profile="profile" :user="currentUser" :loading="states.profile.loading"
            :error="states.profile.error" @edit="router.push('/user-profile?edit=true')" @retry="loadProfile" />
        </div>

        <section class="dashboard-panel pending-panel" aria-labelledby="pending-title">
          <div class="panel-heading">
            <div><p class="eyebrow">别错过新的连接</p><h2 id="pending-title">待处理请求</h2></div>
            <span class="inbox-icon"><i class="fa-regular fa-envelope" aria-hidden="true"></i></span>
          </div>
          <p v-if="states.pending.loading" class="muted" role="status">正在读取匹配请求…</p>
          <div v-else-if="states.pending.error" class="section-state compact" role="alert">
            <p>{{ states.pending.error }}</p><el-button size="small" @click="loadPending">重试请求</el-button>
          </div>
          <template v-else>
            <div class="pending-summary"><strong>{{ pendingCount }}</strong><p>{{ pendingCount ? '位伙伴向你发来匹配邀请' : '暂时没有需要处理的邀请' }}</p></div>
            <RouterLink class="action-link" to="/partners?tab=received">查看收到的请求 →</RouterLink>
          </template>
        </section>

        <section class="dashboard-panel teams-panel" aria-labelledby="teams-title">
          <div class="panel-heading">
            <div><p class="eyebrow">一起把想法变成行动</p><h2 id="teams-title">我的队伍 <small v-if="!states.teams.loading && !states.teams.error">{{ teams.length }}</small></h2></div>
            <RouterLink to="/teams">全部队伍 ↗</RouterLink>
          </div>
          <el-skeleton v-if="states.teams.loading" :rows="2" animated />
          <div v-else-if="states.teams.error" class="section-state compact" role="alert">
            <p>{{ states.teams.error }}</p><el-button size="small" @click="loadTeams">重试队伍</el-button>
          </div>
          <div v-else-if="!teams.length" class="section-state compact">
            <p>还没有加入队伍，和伙伴一起开启协作吧。</p><RouterLink to="/teams">寻找队伍 →</RouterLink>
          </div>
          <div v-else class="team-list">
            <RouterLink v-for="team in teams.slice(0, 3)" :key="team.id" :to="'/teams/' + team.id" class="team-preview">
              <span class="team-icon"><i class="fa-solid fa-users" aria-hidden="true"></i></span>
              <div><strong>{{ team.name || '未命名队伍' }}</strong><small>{{ accessLabels[team.accessLevel] || '查看队伍详情' }}</small></div>
              <span aria-hidden="true">→</span>
            </RouterLink>
          </div>
        </section>

        <section class="dashboard-panel ai-panel" aria-labelledby="ai-title">
          <div class="panel-heading">
            <div><p class="eyebrow">随时聊聊你的想法</p><h2 id="ai-title">AI 助手</h2></div>
            <RouterLink to="/chat-history">聊天历史 ↗</RouterLink>
          </div>
          <div v-if="recentAgents.length" class="recent-agents">
            <span>最近打开</span>
            <RouterLink v-for="agent in recentAgents" :key="agent.id" :to="{ path: '/chat', query: { agent: agent.id } }">{{ agent.name }}</RouterLink>
          </div>
          <p v-else class="panel-description">还没有最近使用记录。选择一位助手，开始交流。</p>
          <div class="ai-list">
            <RouterLink v-for="agent in agents" :key="agent.id" :to="{ path: '/chat', query: { agent: agent.id } }" class="ai-shortcut">
              <img :src="agent.image" :alt="agent.name" />
              <div><strong>{{ agent.name }}</strong><small>{{ agent.title }}</small></div>
              <span aria-hidden="true">↗</span>
            </RouterLink>
          </div>
          <RouterLink class="ai-suggestion" to="/partners?tab=ai-match">
            <i class="fa-regular fa-lightbulb" aria-hidden="true"></i>
            <span><strong>不知道从哪里开始？</strong><small>让匹配助手帮你寻找伙伴和队伍</small></span><span aria-hidden="true">→</span>
          </RouterLink>
          <p class="local-note">最近打开记录保存在当前浏览器，按登录账号区分。</p>
        </section>
      </div>
    </div>
  </AppLayout>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppLayout from '@/layouts/AppLayout.vue'
import ProfileCompleteness from '@/components/ProfileCompleteness.vue'
import OnlineStatus from '@/components/OnlineStatus.vue'
import { useUserPresence } from '@/composables/useUserPresence'
import { getUser } from '@/api/authService'
import { getUserProfile } from '@/api/userProfileService'
import { getUserById } from '@/api/userService'
import { getRecommendations, getPendingRequests } from '@/api/partnerService'
import { getUserTeams } from '@/api/teamService'
import { agents } from '@/config/agents'
import { parseProfileTags } from '@/utils/profile'
import { getRecentAgents } from '@/utils/recentAgents'

const router = useRouter()
const currentUser = getUser()
const today = new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(new Date())
const profile = ref(null)
const recommendations = ref([])
const { presenceUsers } = useUserPresence(() => recommendations.value.map(item => item.userProfile.userId))
const teams = ref([])
const pendingCount = ref(0)
const recentAgents = ref(getRecentAgents(currentUser?.id))
const accessLabels = ['公开队伍', '申请审核后加入', '私密队伍']
const states = reactive(Object.fromEntries(['profile', 'recommendations', 'pending', 'teams'].map(key => [key, { loading: true, error: '' }])))
const refreshing = computed(() => Object.values(states).some(state => state.loading))
const shortcuts = [
  { title: '完善画像', description: '让伙伴了解你', to: '/user-profile?edit=true', icon: 'fa-regular fa-id-card', color: 'mint' },
  { title: '发现伙伴', description: '找到同频的人', to: '/partners', icon: 'fa-solid fa-user-group', color: 'blue' },
  { title: '我的队伍', description: '和伙伴一起协作', to: '/teams', icon: 'fa-solid fa-people-group', color: 'amber' },
  { title: '打开 AI 助手', description: '聊聊今天的新想法', to: '/chat', icon: 'fa-solid fa-robot', color: 'violet' },
]

const loadSection = async (key, request, assign, message) => {
  states[key].loading = true
  states[key].error = ''
  try {
    assign((await request()).data)
  } catch (error) {
    if (key === 'profile' && Number(error.code || error.response?.status) === 404) {
      profile.value = null
    } else {
      states[key].error = message
    }
  } finally {
    states[key].loading = false
  }
}

const loadProfile = () => loadSection('profile', () => getUserProfile(currentUser?.id), data => { profile.value = data || null }, '画像加载失败，请稍后重试。')
const loadPending = () => loadSection('pending', getPendingRequests, data => { pendingCount.value = Array.isArray(data) ? data.length : 0 }, '匹配请求加载失败，请稍后重试。')
const loadTeams = () => loadSection('teams', getUserTeams, data => { teams.value = Array.isArray(data) ? data : [] }, '队伍加载失败，请稍后重试。')
const loadRecommendations = () => loadSection('recommendations', async () => {
  const response = await getRecommendations('friend', 3)
  const candidates = (Array.isArray(response.data) ? response.data : []).filter(item => item.userProfile?.userId).slice(0, 3)
  const identities = await Promise.allSettled(candidates.map(item => getUserById(item.userProfile.userId)))
  return { data: candidates.map((item, index) => ({
    ...item,
    userProfile: { ...item.userProfile, username: identities[index].status === 'fulfilled' ? identities[index].value.data?.username : item.userProfile.username },
  })) }
}, data => { recommendations.value = data }, '推荐加载失败，请确认已完善画像后重试。')

const refreshDashboard = () => {
  recentAgents.value = getRecentAgents(currentUser?.id)
  return Promise.allSettled([loadProfile(), loadRecommendations(), loadPending(), loadTeams()])
}

onMounted(refreshDashboard)
</script>

<style scoped>
.dashboard { max-width: 1320px; margin: 0 auto; color: #e2e8f0; padding: 12px 8px 36px; }
.dashboard a { text-decoration: none; color: #7dd3fc; }
.dashboard-header { display: flex; justify-content: space-between; align-items: center; gap: 20px; margin-bottom: 30px; }
.eyebrow { margin: 0 0 9px; color: #67d8ce; font-size: 12px; letter-spacing: .07em; }
.eyebrow span { color: #94a3b8; margin-left: 8px; letter-spacing: 0; }
h1 { font-size: clamp(26px, 3vw, 36px); letter-spacing: -.03em; margin: 0 0 10px; overflow-wrap: anywhere; }
.welcome-copy { color: #a9bad1; margin: 0; font-size: 14px; }
.refresh-button { color: #cbd5e1; border-color: #33465e; background: #1a293e; flex-shrink: 0; }
.refresh-button i { margin-right: 8px; }
.shortcuts { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; margin-bottom: 26px; }
.dashboard .shortcut { display: flex; align-items: center; gap: 13px; border: 1px solid #2b3b54; border-radius: 12px; padding: 18px; background: #162238; color: #e2e8f0; transition: border-color .2s, background .2s; }
.shortcut:hover { border-color: #5785a5; background: #1c2c43; }
.shortcut-icon { width: 40px; height: 40px; display: grid; place-items: center; border-radius: 10px; font-size: 18px; flex-shrink: 0; }
.mint { background: #163c3d; color: #78dfc6; }
.blue { background: #183b56; color: #7dd3fc; }
.amber { background: #403526; color: #efc789; }
.violet { background: #343052; color: #c4b5fd; }
.shortcut strong { font-size: 14px; display: block; }
.shortcut small { display: block; margin-top: 5px; color: #a0b2ca; font-size: 11px; }
.shortcut-arrow { margin-left: auto; color: #7b94af; font-size: 11px; }
.dashboard-grid { display: grid; grid-template-columns: minmax(0, 1.4fr) minmax(0, 1fr); gap: 22px; align-items: start; }
.dashboard-panel { padding: 24px; border: 1px solid #2b3b54; border-radius: 18px; background: #162238; min-width: 0; }
.panel-heading { display: flex; align-items: center; justify-content: space-between; gap: 14px; margin-bottom: 16px; }
.panel-heading h2 { margin: 0; font-size: 20px; font-weight: 600; letter-spacing: -.02em; }
.panel-heading h2 small { font-size: 13px; color: #94a3b8; margin-left: 6px; }
.panel-heading .eyebrow { color: #90a4bf; font-size: 11px; margin-bottom: 7px; }
.panel-heading a { font-size: 12px; flex-shrink: 0; }
.panel-description, .muted { font-size: 13px; color: #a9bad1; line-height: 1.7; margin: 0 0 20px; }
.partner-preview-list { margin: 0 -8px; }
.dashboard .partner-preview { display: flex; align-items: center; gap: 14px; padding: 18px 8px; border-top: 1px solid #29384f; color: #e2e8f0; border-radius: 8px; }
.partner-preview:hover { background: #1d2c43; }
.partner-copy { flex: 1; min-width: 0; }
.partner-copy h3 { margin: 0 0 8px; font-size: 15px; overflow-wrap: anywhere; }
.partner-copy h3 small { font-size: 10px; color: #9bdaca; background: #23423f; border-radius: 4px; padding: 3px 6px; margin-left: 7px; }
.partner-copy p { color: #a9bad1; font-size: 12px; line-height: 1.6; margin: 0; overflow-wrap: anywhere; }
.partner-copy .partner-interest { color: #91a5bf; margin-top: 3px; }
.profile-arrow { color: #7dd3fc; }
.section-state { color: #a9bad1; text-align: center; padding: 28px 12px; font-size: 13px; line-height: 1.8; }
.section-state > i { color: #67d8ce; font-size: 30px; }
.section-state h3 { font-size: 16px; color: #e2e8f0; margin-bottom: 8px; }
.section-state p { margin: 8px 0 16px; }
.section-state.compact { padding: 8px 0; text-align: left; }
.inbox-icon { width: 42px; height: 42px; display: grid; place-items: center; border-radius: 50%; background: #183b56; color: #7dd3fc; font-size: 20px; }
.pending-summary { display: flex; align-items: baseline; gap: 18px; }
.pending-summary strong { font-size: 48px; font-weight: 600; color: #f1f5f9; }
.pending-summary p { color: #a9bad1; font-size: 13px; }
.action-link { display: inline-block; font-size: 13px; margin-top: 10px; }
.team-list { display: grid; gap: 8px; }
.dashboard .team-preview { color: #e2e8f0; display: flex; align-items: center; gap: 12px; padding: 10px 0; }
.team-icon { width: 38px; height: 38px; display: grid; place-items: center; border-radius: 10px; background: #29394b; color: #e2c79c; flex-shrink: 0; }
.team-preview div { flex: 1; min-width: 0; }
.team-preview strong { font-size: 14px; overflow-wrap: anywhere; }
.team-preview small { display: block; color: #a0b2ca; font-size: 11px; margin-top: 5px; }
.team-preview > span:last-child { color: #90a4bf; }
.ai-panel { grid-column: 1 / -1; }
.ai-list { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin: 18px 0; }
.dashboard .ai-shortcut { color: #e2e8f0; display: flex; align-items: center; gap: 12px; background: #1d2c43; padding: 16px; border-radius: 10px; }
.ai-shortcut img { width: 42px; height: 42px; object-fit: cover; border-radius: 12px; }
.ai-shortcut strong { font-size: 14px; }
.ai-shortcut small { display: block; margin-top: 5px; color: #a0b2ca; font-size: 11px; }
.ai-shortcut > span { margin-left: auto; color: #90a4bf; }
.recent-agents { display: flex; align-items: center; flex-wrap: wrap; gap: 12px; font-size: 12px; color: #a9bad1; }
.recent-agents a { padding: 5px 10px; border: 1px solid #31475c; border-radius: 6px; }
.ai-suggestion { display: flex; align-items: center; gap: 14px; padding: 16px; background: #15363c; border: 1px solid #27565a; border-radius: 10px; }
.ai-suggestion > i { color: #79dcca; font-size: 22px; }
.ai-suggestion strong { display: block; font-size: 13px; color: #c1f0e7; }
.ai-suggestion small { display: block; color: #a4c8c6; font-size: 12px; margin-top: 5px; }
.ai-suggestion > span:last-child { margin-left: auto; }
.local-note { font-size: 11px; color: #90a4bf; margin: 14px 0 0; }
.dashboard a:focus-visible { outline: 2px solid #7dd3fc; outline-offset: 4px; }
@media (max-width: 1200px) { .shortcuts, .ai-list { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 960px) { .dashboard-grid { grid-template-columns: minmax(0, 1fr); } .profile-column { grid-row: 2; } }
@media (max-width: 520px) {
  .dashboard { padding: 4px 0 20px; }
  .dashboard-header { align-items: flex-start; gap: 12px; }
  .refresh-button { font-size: 11px; padding: 8px; }
  .refresh-button i { display: none; }
  .eyebrow span { display: block; margin: 8px 0 0; }
  .dashboard-panel { padding: 20px; }
  .shortcut { padding: 13px !important; gap: 8px !important; }
  .shortcut-arrow { display: none; }
  .shortcut-icon { width: 32px; height: 32px; font-size: 14px; }
  .shortcut strong { font-size: 12px; }
  .shortcut small { font-size: 10px; }
  .ai-list { grid-template-columns: minmax(0, 1fr); }
  .panel-heading h2 { font-size: 18px; }
}
</style>
