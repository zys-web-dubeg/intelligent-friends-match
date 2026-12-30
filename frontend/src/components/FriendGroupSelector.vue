<template>
  <el-dialog
    v-model="dialogVisible"
    class="friend-group-selector-dialog"
    title="设置伙伴分组"
    width="min(520px, 92vw)"
    append-to-body
    :close-on-click-modal="!saving"
    :close-on-press-escape="!saving"
    :show-close="!saving"
  >
    <p class="selector-description">
      为 <strong>{{ username || '伙伴' }}</strong> 选择分组，可以同时加入多个分组。
    </p>
    <div v-if="loading" class="selector-state" role="status">正在加载分组…</div>
    <div v-else-if="loadError" class="selector-state" role="alert">
      <p>{{ loadError }}</p>
      <el-button @click="loadGroups">重新加载</el-button>
    </div>
    <template v-else>
      <el-checkbox-group v-if="groups.length" v-model="selectedIds" class="selector-options" :disabled="saving">
        <el-checkbox
          v-for="group in groups"
          :key="String(group.id)"
          :label="String(group.id)"
          :value="String(group.id)"
          class="selector-option"
          border
        >
          <span class="option-name">{{ group.name }}</span>
          <span v-if="group.isDefault" class="default-label">默认</span>
        </el-checkbox>
      </el-checkbox-group>
      <p v-else class="selector-state">暂无可用分组，请先在好友分组页面创建。</p>
      <p class="selector-hint">已选 {{ selectedIds.length }} 个分组；取消全部勾选可移出所有分组，伙伴关系会保留。</p>
      <p v-if="saveError" class="selector-error" role="alert">{{ saveError }}</p>
    </template>
    <template #footer>
      <el-button :disabled="saving" @click="dialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="loading || !!loadError" @click="saveGroups">
        保存分组
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getFriendGroups, getRelationGroupIds, setRelationGroups } from '@/api/friendGroupService'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  relationId: { type: [Number, String], default: null },
  username: { type: String, default: '' },
})

const emit = defineEmits(['update:modelValue', 'saved'])
const groups = ref([])
const selectedIds = ref([])
const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const saveError = ref('')
let requestVersion = 0

const dialogVisible = computed({
  get: () => props.modelValue,
  set: (visible) => {
    if (!saving.value) emit('update:modelValue', visible)
  },
})

const loadGroups = async () => {
  const currentVersion = ++requestVersion
  const currentRelationId = props.relationId
  groups.value = []
  selectedIds.value = []
  loadError.value = ''
  saveError.value = ''
  saving.value = false
  if (!props.modelValue) {
    loading.value = false
    return
  }
  if (!/^[1-9][0-9]*$/.test(String(currentRelationId ?? ''))) {
    loading.value = false
    loadError.value = '尚未选择有效的伙伴关系，请关闭后重试。'
    return
  }
  loading.value = true
  try {
    const [groupResponse, selectionResponse] = await Promise.all([
      getFriendGroups(),
      getRelationGroupIds(currentRelationId),
    ])
    if (currentVersion !== requestVersion) return
    if (!Array.isArray(groupResponse?.data) || !Array.isArray(selectionResponse?.data)) {
      throw new Error('分组数据格式异常，请重新加载。')
    }
    groups.value = groupResponse.data
    const availableIds = new Set(groups.value.map((group) => String(group.id)))
    selectedIds.value = [...new Set(selectionResponse.data.map(String))].filter((groupId) => availableIds.has(groupId))
  } catch (error) {
    if (currentVersion === requestVersion) loadError.value = error.message || '加载分组失败，请重试。'
  } finally {
    if (currentVersion === requestVersion) loading.value = false
  }
}

const saveGroups = async () => {
  if (!props.modelValue || loading.value || saving.value || loadError.value) return
  const currentVersion = requestVersion
  const currentRelationId = props.relationId
  const selectedKeys = new Set(selectedIds.value)
  const groupIds = groups.value.filter((group) => selectedKeys.has(String(group.id))).map((group) => group.id)
  saving.value = true
  saveError.value = ''
  try {
    await setRelationGroups(currentRelationId, groupIds)
    if (currentVersion !== requestVersion) return
    ElMessage.success('伙伴分组已保存')
    saving.value = false
    emit('saved', { relationId: currentRelationId, groupIds })
    emit('update:modelValue', false)
  } catch (error) {
    if (currentVersion === requestVersion) saveError.value = error.message || '保存失败，请重试。'
  } finally {
    if (currentVersion === requestVersion) saving.value = false
  }
}

watch(() => [props.modelValue, props.relationId], loadGroups, { immediate: true, flush: 'sync' })
onBeforeUnmount(() => { requestVersion += 1 })
</script>

<style scoped>
.selector-description {
  margin: 0 0 20px;
  color: #a9bad0;
  line-height: 1.7;
  overflow-wrap: anywhere;
}
.selector-description strong { color: #e2e8f0; }
.selector-options { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.selector-option.el-checkbox {
  display: flex;
  margin: 0;
  height: auto;
  min-height: 52px;
  padding: 12px;
  border-color: #33455f;
  border-radius: 10px;
  background: #142238;
}
.selector-option :deep(.el-checkbox__label) { display: flex; align-items: center; gap: 8px; min-width: 0; white-space: normal; }
.option-name { overflow-wrap: anywhere; }
.default-label { flex-shrink: 0; color: #79dcca; font-size: 11px; }
.selector-state { padding: 24px 0; text-align: center; color: #a9bad0; }
.selector-hint { margin: 18px 0 0; color: #91a5bf; font-size: 12px; line-height: 1.8; }
.selector-error { color: #fca5a5; line-height: 1.6; }
:global(.friend-group-selector-dialog) {
  --el-dialog-bg-color: #1a2940;
  --el-text-color-primary: #e2e8f0;
  --el-text-color-regular: #cbd5e1;
  --el-border-color: #33455f;
  --el-fill-color-blank: #142238;
  --el-color-primary: #38bdf8;
  border: 1px solid #33455f;
  border-radius: 18px;
}
@media (max-width: 480px) { .selector-options { grid-template-columns: 1fr; } }
</style>
