<template>
  <section class="profile-completeness" :aria-busy="loading" aria-label="画像完成度">
    <div class="completeness-heading">
      <div>
        <h3>{{ preview ? '完成度预览' : '画像完成度' }}</h3>
        <p>{{ preview ? '保存后同步到首页与画像中心' : '让新伙伴更快了解你' }}</p>
      </div>
      <strong v-if="!loading && !error">{{ completeness.percentage }}<small>%</small></strong>
    </div>
    <p v-if="loading" class="state-text" role="status">正在读取画像…</p>
    <div v-else-if="error" role="alert" class="state-text">
      <p>{{ error }}</p>
      <el-button size="small" @click="emit('retry')">重新加载</el-button>
    </div>
    <template v-else>
      <el-progress :percentage="completeness.percentage" :show-text="false" :stroke-width="8" color="#38bdf8" />
      <div class="dimension-list">
        <span v-for="group in completeness.groups" :key="group.label" :class="{ complete: group.completed === group.fields.length }">
          {{ group.label }} <small>{{ group.completed }}/{{ group.fields.length }}</small>
        </span>
      </div>
      <p class="missing-fields" v-if="completeness.missing.length">待补充：{{ completeness.missing.join('、') }}</p>
      <p class="missing-fields" v-else>画像已完善，去认识志同道合的伙伴吧。</p>
      <p class="calculation-note">五个维度各占 20%，维度内按已填字段计分。</p>
    </template>
    <el-button v-if="editable" type="primary" class="edit-profile" @click="emit('edit')">
      {{ completeness.percentage === 100 ? '编辑画像' : '完善我的画像' }}
    </el-button>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { getProfileCompleteness } from '@/utils/profile'

const props = defineProps({
  profile: { type: Object, default: null },
  user: { type: Object, default: null },
  loading: Boolean,
  error: { type: String, default: '' },
  editable: { type: Boolean, default: true },
  preview: Boolean,
})
const emit = defineEmits(['edit', 'retry'])
const completeness = computed(() => getProfileCompleteness(props.profile, props.user))
</script>

<style scoped>
.profile-completeness { padding: 24px; border: 1px solid #2b3b54; border-radius: 18px; background: #162238; color: #e2e8f0; }
.completeness-heading { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 18px; }
h3 { margin: 0 0 6px; font-size: 18px; }
p { margin: 0; line-height: 1.7; }
.completeness-heading p, .state-text, .missing-fields { font-size: 13px; color: #a9bad1; }
strong { font-size: 34px; font-variant-numeric: tabular-nums; color: #7dd3fc; }
strong small { font-size: 16px; margin-left: 3px; }
.dimension-list { display: flex; flex-wrap: wrap; gap: 8px; margin: 18px 0 14px; }
.dimension-list span { padding: 5px 9px; border-radius: 6px; background: #202f46; color: #a9bad1; font-size: 12px; }
.dimension-list .complete { background: #143c3d; color: #7de0c3; }
.dimension-list small { margin-left: 5px; }
.calculation-note { color: #90a4bf; font-size: 11px; margin-top: 8px; }
.edit-profile { margin-top: 18px; }
.state-text .el-button { margin-top: 10px; }
:deep(.el-progress-bar__outer) { background: #2b3b54; }
</style>
