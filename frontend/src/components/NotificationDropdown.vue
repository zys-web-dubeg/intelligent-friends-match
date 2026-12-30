<template>
  <div class="notification-entry">
    <el-popover v-model:visible="visible" trigger="click" placement="right-start" :width="360" popper-class="notification-popover" @show="loadRecent">
      <template #reference>
        <button type="button" class="notification-trigger" :class="{ active: route.name === 'NotificationCenter' }" :aria-label="`通知中心，${unreadCount}条未读`" title="通知中心">
          <i class="fa-regular fa-bell" aria-hidden="true"></i>
          <span class="entry-label">通知中心</span>
          <span v-if="unreadCount" class="unread-badge">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
        </button>
      </template>
      <div class="recent-notifications">
        <header><strong>最近通知</strong><button type="button" :disabled="!unreadCount || markingAll" @click="readAll">全部已读</button></header>
        <div v-if="loading" class="recent-state" role="status">正在加载通知…</div>
        <div v-else-if="error" class="recent-state" role="alert">{{ error }}<button type="button" @click="loadRecent">重试</button></div>
        <p v-else-if="!notifications.length" class="recent-state">暂时没有通知，新的互动会出现在这里。</p>
        <ul v-else class="recent-list">
          <li v-for="notification in notifications" :key="notification.id">
            <button type="button" class="recent-item" :class="{ unread: !notification.isRead }" :disabled="openingId === notification.id" @click="openNotification(notification)">
              <span class="recent-title">{{ notification.title }}<span v-if="!notification.isRead" class="unread-dot" aria-label="未读"></span></span>
              <span class="recent-content">{{ notification.content }}</span>
              <time>{{ notificationTime(notification.createTime) }}</time>
            </button>
          </li>
        </ul>
        <RouterLink class="center-link" to="/notifications" @click="visible = false">查看全部通知 <span aria-hidden="true">→</span></RouterLink>
      </div>
    </el-popover>
  </div>
</template>

<script setup>
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getNotifications } from '@/api/notificationService'
import { refreshNotifications, useNotifications } from '@/composables/useNotifications'
import { notificationRoute, notificationTime } from '@/utils/notifications'

const route = useRoute()
const router = useRouter()
const { unreadCount, notificationVersion, markRead, markAllRead } = useNotifications(true)
const visible = ref(false)
const loading = ref(false)
const error = ref('')
const notifications = ref([])
const markingAll = ref(false)
const openingId = ref(null)
let loadVersion = 0

const loadRecent = async () => {
  const version = ++loadVersion
  loading.value = true
  error.value = ''
  try {
    const response = await getNotifications({ page: 1, size: 5 })
    if (version === loadVersion) notifications.value = response.data?.records || []
  } catch (failure) {
    if (version === loadVersion) error.value = failure.message || '通知加载失败'
  } finally {
    if (version === loadVersion) loading.value = false
  }
}

const openNotification = async (notification) => {
  if (openingId.value) return
  openingId.value = notification.id
  try {
    await markRead(notification)
    visible.value = false
    await router.push(notificationRoute(notification))
  } catch (failure) {
    ElMessage.error(failure.message || '通知打开失败，请重试')
  } finally {
    openingId.value = null
  }
}

const readAll = async () => {
  if (markingAll.value) return
  markingAll.value = true
  try {
    await markAllRead()
    notifications.value.forEach(notification => { notification.isRead = true })
  } catch (failure) {
    ElMessage.error(failure.message || '标记已读失败')
  } finally {
    markingAll.value = false
  }
}

watch([unreadCount, notificationVersion], () => { if (visible.value) loadRecent() })
watch(() => route.fullPath, () => { visible.value = false; refreshNotifications() })
</script>

<style scoped>
.notification-entry { width: 100%; }
.notification-trigger { display: flex; align-items: center; gap: 14px; width: 100%; height: 52px; border: 1px solid transparent; border-radius: 14px; padding: 0 20px; background: transparent; color: #94a3b8; font-size: 14px; font-weight: 500; text-align: left; }
.notification-trigger > i { width: 20px; font-size: 18px; text-align: center; }
.notification-trigger:hover, .notification-trigger.active { color: #7dd3fc; background: rgba(14, 165, 233, .12); border-color: rgba(14, 165, 233, .22); }
.unread-badge { margin-left: auto; padding: 1px 7px; border-radius: 10px; color: #fff; background: #c2414c; font-size: 11px; }
.recent-notifications { color: #e2e8f0; }
.recent-notifications header { display: flex; justify-content: space-between; align-items: center; gap: 12px; padding: 5px 4px 12px; border-bottom: 1px solid #334155; }
.recent-notifications header button, .recent-state button { padding: 4px 6px; border-radius: 6px; background: transparent; color: #7dd3fc; font-size: 12px; }
.recent-notifications button:disabled { cursor: default; opacity: .55; }
.recent-state { padding: 28px 8px; color: #a9bad1; font-size: 13px; line-height: 1.8; text-align: center; }
.recent-list { list-style: none; padding: 0; margin: 6px 0; max-height: 390px; overflow-y: auto; }
.recent-item { display: grid; gap: 6px; width: 100%; padding: 14px 10px; border-radius: 8px; background: transparent; color: #cbd5e1; font-weight: 400; text-align: left; }
.recent-item:hover, .recent-item.unread { background: #1d3045; }
.recent-title { display: flex; align-items: center; gap: 8px; color: #e2e8f0; font-weight: 600; font-size: 13px; overflow-wrap: anywhere; }
.unread-dot { flex-shrink: 0; width: 6px; height: 6px; border-radius: 50%; background: #38bdf8; }
.recent-content { font-size: 12px; line-height: 1.7; overflow-wrap: anywhere; display: -webkit-box; -webkit-box-orient: vertical; -webkit-line-clamp: 2; overflow: hidden; }
.recent-item time { color: #94a3b8; font-size: 11px; }
.center-link { display: flex; justify-content: center; gap: 12px; padding: 12px 4px 0; border-top: 1px solid #334155; color: #7dd3fc; font-size: 13px; }
.notification-trigger:focus-visible, .recent-notifications button:focus-visible { outline: 2px solid #7dd3fc; outline-offset: 2px; }
@media (max-width: 768px) {
  .notification-entry { width: 44px; flex-shrink: 0; }
  .notification-trigger { width: 44px; height: 44px; padding: 0; justify-content: center; position: relative; }
  .entry-label { display: none; }
  .unread-badge { position: absolute; top: -2px; right: -3px; margin: 0; padding: 0 4px; font-size: 10px; }
}
</style>

<style>
.el-popover.el-popper.notification-popover { max-width: calc(100vw - 24px); background: #162238; border: 1px solid #334155; box-shadow: 0 16px 44px #02061766; }
.notification-popover.el-popper .el-popper__arrow::before { background: #162238; border-color: #334155; }
</style>
