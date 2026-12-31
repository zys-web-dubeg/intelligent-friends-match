<template>
  <el-popover v-model:visible="visible" placement="top-start" :width="280" trigger="click" :disabled="disabled">
    <template #reference>
      <el-button class="emoji-trigger" :disabled="disabled" aria-label="选择表情" :aria-expanded="visible">
        <span aria-hidden="true">☺</span>
      </el-button>
    </template>
    <div class="emoji-heading">常用表情</div>
    <div class="emoji-grid" role="group" aria-label="常用表情">
      <button v-for="emoji in emojis" :key="emoji.label" type="button" class="emoji-option"
        :aria-label="emoji.label" :title="emoji.label" @click="selectEmoji(emoji.value)">{{ emoji.value }}</button>
    </div>
  </el-popover>
</template>

<script setup>
import { ref } from 'vue'
defineProps({ disabled: Boolean })
const emit = defineEmits(['select'])
const visible = ref(false)
const emojis = [
  { value: '😀', label: '开心' }, { value: '😊', label: '微笑' }, { value: '😂', label: '笑哭' },
  { value: '🥰', label: '喜欢' }, { value: '🤔', label: '思考' }, { value: '😎', label: '酷' },
  { value: '🥳', label: '庆祝' }, { value: '😭', label: '大哭' }, { value: '😅', label: '汗颜' },
  { value: '👍', label: '赞' }, { value: '👏', label: '鼓掌' }, { value: '🙌', label: '欢呼' },
  { value: '🤝', label: '握手' }, { value: '💪', label: '加油' }, { value: '🙏', label: '感谢' },
  { value: '❤️', label: '爱心' }, { value: '🎉', label: '礼花' }, { value: '✨', label: '闪耀' },
  { value: '🔥', label: '火热' }, { value: '🌟', label: '星星' }, { value: '☕', label: '咖啡' },
  { value: '📚', label: '学习' }, { value: '🎮', label: '游戏' }, { value: '🏃', label: '运动' },
]
const selectEmoji = (emoji) => {
  emit('select', emoji)
  visible.value = false
}
</script>

<style scoped>
.emoji-trigger { width: 44px; height: 44px; padding: 0; margin: 0; flex-shrink: 0; background: #1e293b; border-color: #475569; color: #e2e8f0; border-radius: 10px; font-size: 26px; }
.emoji-trigger:focus-visible, .emoji-option:focus-visible { outline: 2px solid #38bdf8; outline-offset: 2px; }
.emoji-heading { font-size: 13px; margin-bottom: 10px; color: var(--el-text-color-secondary); }
.emoji-grid { display: grid; grid-template-columns: repeat(6, 1fr); gap: 2px; }
.emoji-option { min-width: 36px; min-height: 38px; padding: 4px; font-size: 23px; background: transparent; border: 0; border-radius: 6px; cursor: pointer; }
.emoji-option:hover { background: var(--el-color-primary-light-9); }
</style>
