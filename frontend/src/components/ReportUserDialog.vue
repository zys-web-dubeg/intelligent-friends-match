<template>
  <el-dialog :model-value="modelValue" title="举报用户" width="min(500px, 92vw)" append-to-body destroy-on-close
    :close-on-click-modal="!submitting" :close-on-press-escape="!submitting" :show-close="!submitting"
    @update:model-value="closeDialog">
    <p class="target-description">举报对象：{{ targetName || '这位用户' }}（ID：{{ targetUserId }}）</p>
    <p class="report-note">请如实描述具体情况。举报不会自动拉黑对方，也不会删除历史内容。</p>
    <el-form label-position="top" :disabled="submitting" @submit.prevent="submitReport">
      <el-form-item label="举报类型" required>
        <el-select v-model="reportType" aria-label="举报类型" placeholder="请选择举报类型" class="report-select">
          <el-option v-for="option in reportTypes" :key="option.value" :value="option.value" :label="option.label" />
        </el-select>
      </el-form-item>
      <el-form-item label="情况说明" required>
        <el-input v-model="description" type="textarea" :rows="5" maxlength="1000" show-word-limit aria-label="情况说明（必填，最多1000字）" placeholder="请说明发生了什么、发生时间及相关线索（必填，最多1000字）" />
      </el-form-item>
    </el-form>
    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <template #footer>
      <el-button :disabled="submitting" @click="closeDialog(false)">取消</el-button>
      <el-button type="primary" :loading="submitting" :disabled="!canSubmit" @click="submitReport">提交举报</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getUser } from '@/api/authService'
import { reportUser } from '@/api/safetyService'
import { normalizeSafetyUserId, reportTypes } from '@/utils/safety'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  targetUserId: { type: [Number, String], default: null },
  targetName: { type: String, default: '这位用户' },
})
const emit = defineEmits(['update:modelValue', 'changed'])
const reportType = ref('')
const description = ref('')
const error = ref('')
const submitting = ref(false)
const targetId = computed(() => normalizeSafetyUserId(props.targetUserId))
const validTarget = computed(() => Boolean(targetId.value && normalizeSafetyUserId(getUser()?.id) && targetId.value !== normalizeSafetyUserId(getUser()?.id)))
const canSubmit = computed(() => validTarget.value && reportTypes.some(option => option.value === reportType.value) && description.value.trim().length > 0 && description.value.length <= 1000)
let disposed = false

const closeDialog = (visible) => {
  if (!submitting.value) emit('update:modelValue', visible)
}
const submitReport = async () => {
  if (submitting.value || !props.modelValue) return
  if (!canSubmit.value) { error.value = '请选择举报类型，并填写不超过1000字的情况说明'; return }
  const submittedTargetId = targetId.value
  submitting.value = true
  error.value = ''
  try {
    await reportUser({ reportedUserId: submittedTargetId, reportType: reportType.value, description: description.value.trim() })
    if (disposed || submittedTargetId !== targetId.value) return
    ElMessage.success('举报已提交')
    emit('changed', { action: 'report', targetUserId: submittedTargetId })
    emit('update:modelValue', false)
  } catch (failure) {
    if (!disposed && submittedTargetId === targetId.value) error.value = failure.message || '举报提交失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
watch(() => [props.modelValue, props.targetUserId], () => { reportType.value = ''; description.value = ''; error.value = '' })
onUnmounted(() => { disposed = true })
</script>

<style scoped>
.target-description { color: #e2e8f0; line-height: 1.8; overflow-wrap: anywhere; margin: 0 0 10px; }
.report-note { color: #94a3b8; font-size: 13px; line-height: 1.8; margin-bottom: 20px; }
.report-select { width: 100%; }
.form-error { color: #fda4af; line-height: 1.7; overflow-wrap: anywhere; }
</style>
