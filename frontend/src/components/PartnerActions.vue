<template>
  <el-button size="small" :aria-label="`设置${username}的好友分组`" @click="openGroup">设置分组</el-button>
  <FriendGroupSelector v-model="groupVisible" :relation-id="relationId" :username="username" @saved="emit('groups-updated')" />
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import FriendGroupSelector from '@/components/FriendGroupSelector.vue'
const props = defineProps({ userId: { type: [Number, String], required: true }, username: { type: String, default: '伙伴' }, relationId: { type: [Number, String], default: null } })
const emit = defineEmits(['groups-updated'])
const groupVisible = ref(false)
const openGroup = () => {
  if (!props.relationId) { ElMessage.info('请先与对方匹配成功，再加入好友分组'); return }
  groupVisible.value = true
}
</script>
