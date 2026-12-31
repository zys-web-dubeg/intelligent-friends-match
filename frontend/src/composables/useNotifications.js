import { onMounted, onUnmounted, readonly, ref } from 'vue'
import { getToken } from '@/api/authService'
import { getUnreadCount, markAllNotificationsRead, markNotificationRead } from '@/api/notificationService'
import { registerSessionCleanup } from '@/utils/session'

const unreadCount = ref(0)
const notificationVersion = ref(0)
let currentToken = null
let refreshVersion = 0
const pollingTimers = new Set()

registerSessionCleanup(() => {
  pollingTimers.forEach(timer => window.clearInterval(timer))
  pollingTimers.clear()
  currentToken = null
  refreshVersion += 1
  unreadCount.value = 0
  notificationVersion.value += 1
})

const syncIdentity = () => {
  const token = getToken()
  if (token !== currentToken) {
    currentToken = token
    unreadCount.value = 0
    refreshVersion += 1
  }
  return token
}

export const refreshNotifications = async () => {
  const token = syncIdentity()
  if (!token) return
  const version = ++refreshVersion
  try {
    const response = await getUnreadCount()
    if (version === refreshVersion && token === getToken()) {
      unreadCount.value = Number(response.data) || 0
    }
  } catch {
    return
  }
}

export const useNotifications = (poll = false) => {
  let timer = null
  if (poll) {
    onMounted(() => {
      refreshNotifications()
      timer = window.setInterval(() => {
        if (document.visibilityState === 'visible') refreshNotifications()
      }, 30000)
      pollingTimers.add(timer)
    })
    onUnmounted(() => { window.clearInterval(timer); pollingTimers.delete(timer) })
  }

  const markRead = async (notification) => {
    if (notification.isRead) return
    await markNotificationRead(notification.id)
    notification.isRead = true
    notificationVersion.value += 1
    await refreshNotifications()
  }

  const markAllRead = async () => {
    await markAllNotificationsRead()
    unreadCount.value = 0
    notificationVersion.value += 1
    await refreshNotifications()
  }

  return { unreadCount: readonly(unreadCount), notificationVersion: readonly(notificationVersion), markRead, markAllRead }
}
