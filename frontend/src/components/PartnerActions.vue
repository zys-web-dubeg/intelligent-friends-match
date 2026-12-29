<template>
  <el-dropdown trigger="click" @command="openAction">
    <el-button size="small" :aria-label="`${username}的更多操作`">更多操作 <span aria-hidden="true">⌄</span></el-button>
    <template #dropdown>
      <el-dropdown-menu>
        <el-dropdown-item command="group">加入分组</el-dropdown-item>
        <el-dropdown-item command="report">举报用户</el-dropdown-item>
        <el-dropdown-item command="block">拉黑用户</el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
  <el-dialog v-model="visible" :title="actionTitle" width="min(460px, 92vw)" append-to-body>
    <p class="action-target">操作对象：{{ username }}（ID：{{ userId }}）</p>
    <el-alert :closable="false" type="info" show-icon :title="availabilityNote" />
    <template v-if="action === 'group'">
      <label class="field-label" :for="`group-${userId}`">分组名称预览</label>
      <el-input :id="`group-${userId}`" v-model="groupName" maxlength="20" placeholder="例如：学习伙伴" />
    </template>
    <template v-if="action === 'report'">
      <label class="field-label" :for="`report-${userId}`">举报原因预览</label>
      <el-select :id="`report-${userId}`" v-model="reason" placeholder="请选择原因" class="reason-select">
        <el-option v-for="option in reasons" :key="option" :value="option" :label="option" />
      </el-select>
      <label class="field-label" :for="`details-${userId}`">补充说明预览</label>
      <el-input :id="`details-${userId}`" v-model="details" type="textarea" :rows="3" maxlength="300" show-word-limit placeholder="描述具体情况（选填）" />
    </template>
    <p v-if="action === 'block'" class="action-target">屏蔽功能将在阶段 6 开放。当前关闭此窗口不会改变伙伴关系或推荐结果。</p>
    <p class="preview-note">当前仅供预览，填写内容在关闭后清空。</p>
    <template #footer><el-button type="primary" @click="visible = false">我知道了</el-button></template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
defineProps({ userId: { type: [Number, String], required: true }, username: { type: String, default: '伙伴' } })
const visible = ref(false)
const action = ref('group')
const groupName = ref('')
const reason = ref('')
const details = ref('')
const reasons = ['骚扰或不友善行为', '垃圾广告', '虚假资料', '其他']
const actionTitle = computed(() => ({ group: '加入分组 · 功能预览', report: '举报用户 · 功能预览', block: '拉黑用户 · 功能预览' })[action.value])
const availabilityNote = computed(() => action.value === 'group'
  ? '伙伴分组将在阶段 3 开放，当前不会保存或修改分组。'
  : '举报与屏蔽将在阶段 6 开放，当前不会提交举报或屏蔽用户。')
const openAction = (command) => {
  action.value = command
  groupName.value = ''
  reason.value = ''
  details.value = ''
  visible.value = true
}
</script>

<style scoped>
.action-target { line-height: 1.7; overflow-wrap: anywhere; }
.field-label { display: block; margin: 18px 0 8px; }
.reason-select { width: 100%; }
.preview-note { color: #64748b; font-size: 13px; margin-top: 18px; }
</style>
