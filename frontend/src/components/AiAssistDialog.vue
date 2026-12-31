<template>
  <el-dialog :model-value="modelValue" :title="title" width="min(720px, 94vw)"
    class="ai-assist-dialog" @update:model-value="closeDialog">
    <p class="ai-result-notice">AI 内容仅供参考。生成和复制不会发送消息、创建任务或修改画像。</p>
    <div v-if="loading" class="ai-result-loading" role="status" aria-live="polite">
      <i class="fa-solid fa-circle-notch fa-spin" aria-hidden="true"></i> 正在结合已有资料生成，请稍候…
    </div>
    <div v-else-if="error" class="ai-result-error" role="alert">{{ error }}</div>
    <template v-else-if="result">
      <div v-if="hasScore || result.messageCount !== null" class="ai-result-meta">
        <span v-if="hasScore">原有匹配评分 {{ (result.matchScore * 100).toFixed(0) }}% · 仅解释，不调整评分</span>
        <span v-if="result.messageCount !== null">依据当前队伍最近 {{ result.messageCount }} 条消息</span>
      </div>
      <el-input v-if="editable" v-model="draft" type="textarea" :rows="8" :maxlength="maxLength"
        show-word-limit aria-label="编辑AI生成内容" />
      <div v-else class="ai-result-content" tabindex="0">{{ result.content }}</div>
      <p v-if="editable" class="ai-result-notice">可以先编辑。确认采用后仅填入表单，仍需点击保存才会更新画像。</p>
      <p v-else-if="result.opening && applyLabel" class="ai-result-notice">填入时只使用开场白；发送前仍需你确认。</p>
    </template>
    <template #footer>
      <div class="ai-result-actions">
        <el-button @click="closeDialog(false)">{{ loading ? '取消生成' : '关闭' }}</el-button>
        <el-button :loading="loading" @click="runGeneration">{{ result ? '换一批' : error ? '重试' : '生成' }}</el-button>
        <el-button :disabled="!canUseResult" @click="copyResult">复制</el-button>
        <el-button v-if="applyLabel" type="primary" :disabled="!canUseResult" @click="applyResult">{{ applyLabel }}</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  modelValue: Boolean,
  title: { type: String, default: 'AI 实用助手' },
  generate: { type: Function, required: true },
  applyLabel: { type: String, default: '' },
  editable: { type: Boolean, default: false },
  maxLength: { type: Number, default: 8000 },
})
const emit = defineEmits(['update:modelValue', 'apply'])
const loading = ref(false)
const error = ref('')
const result = ref(null)
const draft = ref('')
let requestController = null
let requestVersion = 0

const hasScore = computed(() => Number.isFinite(result.value?.matchScore))
const resultText = computed(() => props.editable ? draft.value.trim() : result.value?.content || '')
const canUseResult = computed(() => !loading.value && !error.value && !!resultText.value
  && Array.from(resultText.value).length <= props.maxLength)

const cancelGeneration = () => {
  requestVersion += 1
  requestController?.abort()
  requestController = null
  loading.value = false
}

const closeDialog = visible => {
  if (visible) return
  cancelGeneration()
  emit('update:modelValue', false)
}

const runGeneration = async () => {
  cancelGeneration()
  const version = requestVersion
  requestController = new AbortController()
  loading.value = true
  error.value = ''
  result.value = null
  draft.value = ''
  try {
    const response = await props.generate(requestController.signal)
    if (version !== requestVersion || !props.modelValue) return
    const data = response?.data
    if (response?.code !== 200 || !data || typeof data.content !== 'string' || !data.content.trim()) {
      throw new Error('AI 暂未返回有效内容，请重试')
    }
    const content = Array.from(data.content.trim()).slice(0, props.maxLength).join('')
    result.value = {
      content,
      opening: typeof data.opening === 'string' ? Array.from(data.opening.trim()).slice(0, 500).join('') : '',
      matchScore: Number.isFinite(data.matchScore) ? data.matchScore : null,
      messageCount: Number.isInteger(data.messageCount) && data.messageCount >= 0 ? data.messageCount : null,
    }
    draft.value = content
  } catch (failure) {
    if (version !== requestVersion || !props.modelValue) return
    const businessCode = failure.response?.data?.code
    const businessMessage = failure.response?.data?.description || failure.response?.data?.message
    const isValidationFailure = [40000, 40001, 40100, 40101, 40301].includes(businessCode)
      && typeof businessMessage === 'string' && businessMessage.length <= 160
    error.value = failure.code === 'ECONNABORTED'
      ? '生成超时，请稍后重试，其他功能仍可正常使用。'
      : isValidationFailure ? businessMessage : 'AI 生成暂时不可用，请稍后重试，其他功能仍可正常使用。'
  } finally {
    if (version === requestVersion) {
      loading.value = false
      requestController = null
    }
  }
}

const copyResult = async () => {
  if (!canUseResult.value) return
  try {
    if (!navigator.clipboard?.writeText) {
      ElMessage.info('浏览器不支持自动复制，请选中文本后手动复制')
      return
    }
    await navigator.clipboard.writeText(resultText.value)
    ElMessage.success('已复制')
  } catch {
    ElMessage.warning('复制失败，请选中文本后手动复制')
  }
}

const applyResult = () => {
  if (!canUseResult.value) return
  emit('apply', props.editable ? resultText.value : result.value.opening || resultText.value)
}

watch(() => props.modelValue, visible => {
  if (visible) runGeneration()
  else cancelGeneration()
}, { immediate: true })
onBeforeUnmount(cancelGeneration)
</script>

<style scoped>
.ai-result-notice { margin: 0 0 16px; color: var(--el-text-color-secondary, #94a3b8); line-height: 1.8; font-size: 13px; }
.ai-result-loading, .ai-result-error { padding: 32px 20px; border: 1px solid var(--el-border-color, #334155); border-radius: 12px; line-height: 1.8; }
.ai-result-loading { color: #7dd3fc; background: rgba(14, 165, 233, .06); }
.ai-result-error { color: #f5c78c; background: rgba(234, 179, 8, .06); }
.ai-result-meta { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 16px; font-size: 13px; color: #7dd3fc; }
.ai-result-content { max-height: 52vh; overflow-y: auto; padding: 20px; border: 1px solid var(--el-border-color, #334155); border-radius: 12px; background: var(--el-fill-color-blank, #111d30); color: var(--el-text-color-primary, #e2e8f0); white-space: pre-wrap; overflow-wrap: anywhere; line-height: 1.9; }
.ai-result-content:focus-visible { outline: 2px solid #7dd3fc; outline-offset: 3px; }
.ai-result-actions { display: flex; justify-content: flex-end; flex-wrap: wrap; gap: 10px; }
.ai-result-actions :deep(.el-button + .el-button) { margin-left: 0; }
</style>
