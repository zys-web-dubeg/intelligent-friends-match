<template>
  <span class="online-status" :class="{ 'is-online': online }" :title="lastActiveTitle" role="status">
    <span class="presence-dot" aria-hidden="true"></span>{{ label }}
  </span>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'

const props = defineProps({ user: { type: Object, default: null } })
const now = ref(Date.now())
let timer
onMounted(() => { timer = window.setInterval(() => { now.value = Date.now() }, 30000) })
onUnmounted(() => window.clearInterval(timer))
const online = computed(() => props.user?.onlineStatus === 'online')
const activeDate = computed(() => {
  if (!props.user?.lastActiveTime) return null
  const date = new Date(props.user.lastActiveTime)
  return Number.isNaN(date.getTime()) ? null : date
})
const label = computed(() => {
  if (!props.user) return '状态暂不可用'
  if (online.value) return '在线'
  if (!activeDate.value) return '离线'
  const elapsed = Math.max(0, now.value - activeDate.value.getTime())
  if (elapsed < 5 * 60000) return '刚刚活跃'
  if (new Date(now.value).toDateString() === activeDate.value.toDateString()) return '今天活跃'
  if (elapsed < 7 * 86400000) return '最近活跃'
  return '离线'
})
const lastActiveTitle = computed(() => activeDate.value
  ? `最后活跃：${activeDate.value.toLocaleString('zh-CN')}` : label.value)
</script>

<style scoped>
.online-status { display: inline-flex; align-items: center; gap: 6px; color: #a8b5c9; font-size: 12px; line-height: 1.6; white-space: nowrap; }
.presence-dot { width: 7px; height: 7px; border-radius: 50%; background: #8290a6; flex-shrink: 0; }
.is-online { color: #6ee7b7; }
.is-online .presence-dot { background: #34d399; box-shadow: 0 0 0 3px rgb(52 211 153 / 12%); }
</style>
