import { onMounted, onUnmounted, ref, toValue, watch } from 'vue'
import { getUsersBatch } from '@/api/userService'
import { getToken } from '@/api/authService'
import { registerSessionCleanup } from '@/utils/session'

export const useUserPresence = (userIds) => {
  const users = ref({})
  let timer
  let disposed = false
  let requestVersion = 0
  const idsKey = () => [...new Set((toValue(userIds) || []).map(Number).filter(id => Number.isSafeInteger(id) && id > 0))].sort((left, right) => left - right).join(',')

  const refresh = async () => {
    const key = idsKey()
    const version = ++requestVersion
    const token = getToken()
    if (disposed || !token || !key) {
      users.value = {}
      return
    }
    try {
      const response = await getUsersBatch(key.split(',').map(Number))
      if (!disposed && version === requestVersion && token === getToken()) {
        users.value = Object.fromEntries((response.data || []).map(user => [user.id, user]))
      }
    } catch {
      if (!disposed && version === requestVersion) users.value = {}
    }
  }

  watch(idsKey, refresh, { immediate: true })
  const unregisterCleanup = registerSessionCleanup(() => {
    disposed = true
    requestVersion += 1
    window.clearInterval(timer)
    users.value = {}
  })
  onMounted(() => {
    timer = window.setInterval(() => {
      if (document.visibilityState === 'visible') refresh()
    }, 30000)
  })
  onUnmounted(() => {
    disposed = true
    requestVersion++
    window.clearInterval(timer)
    unregisterCleanup()
  })
  return { presenceUsers: users, refreshPresence: refresh }
}
