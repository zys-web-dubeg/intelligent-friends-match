<template>
  <el-dialog :model-value="modelValue" title="确认拉黑用户" width="min(480px, 92vw)" append-to-body destroy-on-close
    :close-on-click-modal="!submitting" :close-on-press-escape="!submitting" :show-close="!submitting"
    @update:model-value="closeDialog">
    <p class="target-description">确定拉黑 {{ targetName || '这位用户' }} 吗？</p>
    <el-alert title="拉黑会限制双方后续互动，但不会删除历史消息、聊天记录或既有内容。可在安全中心解除拉黑。" type="warning" :closable="false" show-icon />
    <el-form label-position="top" class="block-form" :disabled="submitting" @submit.prevent="submitBlock">
      <el-form-item label="拉黑原因（选填）">
        <el-input v-model="reason" type="textarea" :rows="3" maxlength="200" show-word-limit aria-label="拉黑原因（选填）" placeholder="记录原因，方便日后管理" />
      </el-form-item>
    </el-form>
    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <template #footer>
      <el-button :disabled="submitting" @click="closeDialog(false)">取消</el-button>
      <el-button type="danger" :loading="submitting" :disabled="!validTarget" @click="submitBlock">确认拉黑</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getUser } from '@/api/authService'
import { blockUser } from '@/api/safetyService'
import { normalizeSafetyUserId } from '@/utils/safety'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  targetUserId: { type: [Number, String], default: null },
  targetName: { type: String, default: '这位用户' },
})
const emit = defineEmits(['update:modelValue', 'changed'])
const reason = ref('')
const error = ref('')
const submitting = ref(false)
const targetId = computed(() => normalizeSafetyUserId(props.targetUserId))
const validTarget = computed(() => Boolean(targetId.value && normalizeSafetyUserId(getUser()?.id) && targetId.value !== normalizeSafetyUserId(getUser()?.id)))
let disposed = false

const closeDialog = (visible) => {
  if (!submitting.value) emit('update:modelValue', visible)
}
const submitBlock = async () => {
  if (submitting.value || !props.modelValue || !validTarget.value) return
  const submittedTargetId = targetId.value
  submitting.value = true
  error.value = ''
  try {
    await blockUser({ targetUserId: submittedTargetId, reason: reason.value.trim() })
    if (disposed || submittedTargetId !== targetId.value) return
    ElMessage.success('已拉黑该用户，历史内容不会被删除')
    emit('changed', { action: 'block', targetUserId: submittedTargetId })
    emit('update:modelValue', false)
  } catch (failure) {
    if (!disposed && submittedTargetId === targetId.value) error.value = failure.message || '拉黑失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
watch(() => [props.modelValue, props.targetUserId], () => { reason.value = ''; error.value = '' })
onUnmounted(() => { disposed = true })
</script>

<style scoped>
.target-description { color: #e2e8f0; line-height: 1.8; overflow-wrap: anywhere; margin: 0 0 16px; }
.block-form { margin-top: 20px; }
.form-error { color: #fda4af; line-height: 1.7; overflow-wrap: anywhere; }
</style>
