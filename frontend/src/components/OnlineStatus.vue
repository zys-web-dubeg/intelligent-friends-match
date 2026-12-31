<template>
  <span v-if="statusVisible || activeDate" class="online-status" :class="{ 'is-online': statusVisible && online }" :title="lastActiveTitle" role="status">
    <span v-if="statusVisible" class="presence-label"><span class="presence-dot" aria-hidden="true"></span>{{ online ? '在线' : '离线' }}</span>
    <span v-if="activeDate" class="last-active">{{ activeLabel }}</span>
  </span>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { registerSessionCleanup } from '@/utils/session'

const props = defineProps({ user: { type: Object, default: null } })
const now = ref(Date.now())
let timer
const unregisterCleanup = registerSessionCleanup(() => window.clearInterval(timer))
onMounted(() => { timer = window.setInterval(() => { now.value = Date.now() }, 30000) })
onUnmounted(() => { window.clearInterval(timer); unregisterCleanup() })
const online = computed(() => props.user?.onlineStatus === 'online')
const statusVisible = computed(() => props.user?.showOnlineStatus !== false && ['online', 'offline'].includes(props.user?.onlineStatus))
const activeDate = computed(() => {
  if (props.user?.showLastActiveTime === false || !props.user?.lastActiveTime) return null
  const date = new Date(props.user.lastActiveTime)
  return Number.isNaN(date.getTime()) ? null : date
})
const activeLabel = computed(() => {
  if (!activeDate.value) return ''
  const elapsed = Math.max(0, now.value - activeDate.value.getTime())
  if (elapsed < 5 * 60000) return '刚刚活跃'
  if (new Date(now.value).toDateString() === activeDate.value.toDateString()) return '今天活跃'
  if (elapsed < 7 * 86400000) return '最近活跃'
  return `最后活跃：${activeDate.value.toLocaleDateString('zh-CN')}`
})
const lastActiveTitle = computed(() => activeDate.value
  ? `最后活跃：${activeDate.value.toLocaleString('zh-CN')}` : statusVisible.value ? online.value ? '在线' : '离线' : '')
</script>

<style scoped>
.online-status { display: inline-flex; align-items: center; gap: 6px; color: #a8b5c9; font-size: 12px; line-height: 1.6; white-space: nowrap; }
.presence-label { display: inline-flex; align-items: center; gap: 6px; }
.last-active { color: #a8b5c9; }
.presence-label + .last-active::before { content: '·'; margin-right: 6px; }
.presence-dot { width: 7px; height: 7px; border-radius: 50%; background: #8290a6; flex-shrink: 0; }
.is-online { color: #6ee7b7; }
.is-online .presence-dot { background: #34d399; box-shadow: 0 0 0 3px rgb(52 211 153 / 12%); }
</style>
