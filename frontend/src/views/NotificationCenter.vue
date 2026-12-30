<template>
  <AppLayout>
    <main class="notification-page">
      <header class="page-heading">
        <div><p class="eyebrow">互动动态</p><h1>通知中心 <span v-if="unreadCount">{{ unreadCount }} 条未读</span></h1><p>匹配邀请、伙伴关系和队伍动态，都在这里。</p></div>
        <div class="heading-actions"><el-button :disabled="loading" @click="loadPage">刷新</el-button><el-button type="primary" :loading="markingAll" :disabled="!unreadCount" @click="readAll">全部标为已读</el-button></div>
      </header>
      <section class="notification-panel" aria-label="通知列表">
        <div class="filter-bar">
          <div class="filter-buttons" role="group" aria-label="通知筛选"><button type="button" :class="{ selected: !unreadOnly }" :aria-pressed="!unreadOnly" @click="setFilter(false)">全部通知</button><button type="button" :class="{ selected: unreadOnly }" :aria-pressed="unreadOnly" @click="setFilter(true)">仅看未读</button></div>
          <span>共 {{ total }} 条</span>
        </div>
        <el-skeleton v-if="loading" :rows="7" animated class="list-state" />
        <div v-else-if="error" class="list-state" role="alert"><p>{{ error }}</p><el-button @click="loadPage">重新加载</el-button></div>
        <div v-else-if="!notifications.length" class="list-state"><i class="fa-regular fa-bell" aria-hidden="true"></i><h2>{{ unreadOnly ? '未读通知已清空' : '暂时没有通知' }}</h2><p>{{ unreadOnly ? '新的互动发生时，会在这里提醒你。' : '去认识新的伙伴，或加入一个感兴趣的队伍吧。' }}</p><RouterLink to="/partners">发现伙伴 →</RouterLink></div>
        <ul v-else class="notification-list">
          <li v-for="notification in notifications" :key="notification.id" class="notification-item" :class="{ unread: !notification.isRead }">
            <div class="item-icon" aria-hidden="true"><i :class="notification.targetType === 'team' ? 'fa-solid fa-users' : 'fa-regular fa-envelope'"></i></div>
            <div class="item-body"><div class="item-meta"><span>{{ notificationTypeLabel(notification.type) }}</span><time>{{ notificationTime(notification.createTime) }}</time><span v-if="!notification.isRead" class="unread-label">未读</span></div><button type="button" class="notification-title" :disabled="Boolean(busyId)" @click="openNotification(notification)">{{ notification.title }}</button><p>{{ notification.content }}</p><div class="item-actions"><el-button size="small" :disabled="Boolean(busyId)" @click="openNotification(notification)">{{ notification.targetType === 'team' ? '查看队伍' : notification.type === 'MATCH_REQUEST' ? '处理邀请' : '查看详情' }}</el-button><el-button v-if="!notification.isRead" size="small" :loading="busyId === notification.id" :disabled="Boolean(busyId)" @click="readOne(notification)">标为已读</el-button></div></div>
          </li>
        </ul>
        <el-pagination v-if="total > pageSize" v-model:current-page="page" :page-size="pageSize" :total="total" :pager-count="5" layout="prev, pager, next" :disabled="loading" class="notification-pagination" />
      </section>
    </main>
  </AppLayout>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AppLayout from '@/layouts/AppLayout.vue'
import { getNotifications } from '@/api/notificationService'
import { refreshNotifications, useNotifications } from '@/composables/useNotifications'
import { notificationRoute, notificationTime, notificationTypeLabel } from '@/utils/notifications'

const router = useRouter()
const { unreadCount, notificationVersion, markRead, markAllRead } = useNotifications()
const notifications = ref([])
const page = ref(1)
const pageSize = 20
const total = ref(0)
const unreadOnly = ref(false)
const loading = ref(false)
const error = ref('')
const busyId = ref(null)
const markingAll = ref(false)
let loadVersion = 0

const loadPage = async () => {
  const version = ++loadVersion
  loading.value = true
  error.value = ''
  try {
    const response = await getNotifications({ page: page.value, size: pageSize, unreadOnly: unreadOnly.value })
    if (version !== loadVersion) return
    total.value = Number(response.data?.total) || 0
    const lastPage = Math.max(1, Math.ceil(total.value / pageSize))
    if (page.value > lastPage) { page.value = lastPage; return }
    notifications.value = response.data?.records || []
  } catch (failure) {
    if (version === loadVersion) error.value = failure.message || '通知加载失败，请稍后重试'
  } finally {
    if (version === loadVersion) loading.value = false
  }
}

const setFilter = (value) => {
  if (unreadOnly.value === value) return
  unreadOnly.value = value
  if (page.value !== 1) page.value = 1
  else loadPage()
}

const readOne = async (notification) => {
  if (busyId.value) return
  busyId.value = notification.id
  try { await markRead(notification) }
  catch (failure) { ElMessage.error(failure.message || '标记已读失败') }
  finally { busyId.value = null }
}

const openNotification = async (notification) => {
  if (busyId.value) return
  busyId.value = notification.id
  try {
    await markRead(notification)
    await router.push(notificationRoute(notification))
  } catch (failure) { ElMessage.error(failure.message || '通知打开失败') }
  finally { busyId.value = null }
}

const readAll = async () => {
  if (markingAll.value) return
  markingAll.value = true
  try { await markAllRead(); ElMessage.success('通知已全部标为已读') }
  catch (failure) { ElMessage.error(failure.message || '标记已读失败') }
  finally { markingAll.value = false }
}

watch(page, loadPage)
watch([notificationVersion, unreadCount], loadPage)
onMounted(() => { loadPage(); refreshNotifications() })
</script>

<style scoped>
.notification-page { max-width: 1100px; margin: 0 auto; color: #e2e8f0; padding: 8px 0 32px; }
.page-heading { display: flex; align-items: center; justify-content: space-between; gap: 24px; margin-bottom: 28px; }
.eyebrow { color: #79dcca; font-size: 12px; letter-spacing: .1em; margin-bottom: 8px; }
h1 { font-size: 28px; line-height: 1.5; }
h1 span { display: inline-block; vertical-align: middle; margin-left: 10px; padding: 3px 10px; color: #7dd3fc; background: #1d3a51; border-radius: 8px; font-size: 12px; font-weight: 500; }
.page-heading > div > p:last-child { color: #94a3b8; font-size: 13px; margin-top: 8px; }
.heading-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.heading-actions .el-button + .el-button { margin-left: 0; }
.notification-panel { background: #162238; border: 1px solid #2b3b54; border-radius: 16px; overflow: hidden; }
.filter-bar { display: flex; justify-content: space-between; align-items: center; gap: 16px; padding: 18px 24px; border-bottom: 1px solid #2b3b54; font-size: 12px; color: #94a3b8; }
.filter-buttons { display: flex; gap: 8px; }
.filter-buttons button { padding: 8px 14px; border: 1px solid transparent; border-radius: 8px; background: transparent; color: #a9bad1; font-size: 13px; font-weight: 500; }
.filter-buttons button.selected { color: #7dd3fc; border-color: #28516c; background: #1d3a51; }
.list-state { padding: 64px 24px; text-align: center; color: #94a3b8; }
.list-state > i { color: #7dd3fc; font-size: 34px; }
.list-state h2 { color: #e2e8f0; font-size: 18px; margin: 18px 0 10px; }
.list-state p { font-size: 13px; margin-bottom: 18px; line-height: 1.8; }
.notification-list { list-style: none; margin: 0; padding: 0; }
.notification-item { display: flex; gap: 18px; padding: 24px; border-bottom: 1px solid #2b3b54; }
.notification-item:last-child { border-bottom: none; }
.notification-item.unread { background: #172b41; }
.item-icon { display: grid; place-items: center; flex-shrink: 0; width: 40px; height: 40px; color: #7dd3fc; background: #1e3b52; border-radius: 12px; }
.item-body { flex: 1; min-width: 0; }
.item-meta { display: flex; align-items: center; flex-wrap: wrap; gap: 10px; font-size: 11px; color: #94a3b8; margin-bottom: 8px; }
.item-meta time { margin-left: auto; }
.unread-label { color: #7dd3fc; }
.notification-title { display: inline-block; padding: 0; background: transparent; color: #e2e8f0; font-size: 15px; line-height: 1.7; text-align: left; overflow-wrap: anywhere; }
.notification-title:hover { color: #7dd3fc; }
.item-body > p { color: #a9bad1; font-size: 13px; line-height: 1.8; white-space: pre-wrap; overflow-wrap: anywhere; margin: 8px 0 16px; }
.item-actions { display: flex; flex-wrap: wrap; gap: 10px; }
.item-actions .el-button + .el-button { margin-left: 0; }
.notification-pagination { justify-content: center; padding: 22px 12px; border-top: 1px solid #2b3b54; --el-pagination-button-bg-color: #21334a; --el-pagination-bg-color: #21334a; --el-pagination-text-color: #cbd5e1; }
.notification-page :deep(.el-button:not(.el-button--primary)) { --el-button-bg-color: #21334a; --el-button-border-color: #3b506b; --el-button-text-color: #cbd5e1; --el-button-hover-bg-color: #2b4360; --el-button-hover-border-color: #5780a0; --el-button-hover-text-color: #e0f2fe; --el-button-disabled-bg-color: #1c293d; --el-button-disabled-border-color: #334155; --el-button-disabled-text-color: #64748b; }
.filter-buttons button:focus-visible, .notification-title:focus-visible { outline: 2px solid #7dd3fc; outline-offset: 3px; }
@media (max-width: 650px) { .page-heading { align-items: flex-start; flex-direction: column; gap: 18px; } .notification-item { gap: 12px; padding: 20px 16px; } .filter-bar { padding: 16px 12px; } .item-icon { width: 32px; height: 32px; } h1 { font-size: 24px; } }
</style>
