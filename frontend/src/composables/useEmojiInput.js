import { nextTick } from 'vue'
import { ElMessage } from 'element-plus'

export const MAX_MESSAGE_LENGTH = 2000
export const messageLength = (message) => Array.from(message || '').length
export const isMessageTooLong = (message) => messageLength(message.trim()) > MAX_MESSAGE_LENGTH

export const useEmojiInput = (message, inputRef) => {
  let selection = null
  const rememberSelection = () => {
    const input = inputRef.value?.textarea || inputRef.value?.input
    if (input) selection = { start: input.selectionStart, end: input.selectionEnd, value: message.value }
  }
  const insertEmoji = async (emoji) => {
    const input = inputRef.value?.textarea || inputRef.value?.input
    const current = message.value
    const saved = selection?.value === current ? selection : { start: current.length, end: current.length }
    const updated = current.slice(0, saved.start) + emoji + current.slice(saved.end)
    if (messageLength(updated) > MAX_MESSAGE_LENGTH) {
      ElMessage.warning(`消息最多 ${MAX_MESSAGE_LENGTH} 个字符`)
      return
    }
    message.value = updated
    const cursor = saved.start + emoji.length
    selection = { start: cursor, end: cursor, value: updated }
    await nextTick()
    input?.focus()
    input?.setSelectionRange(cursor, cursor)
  }
  return { rememberSelection, insertEmoji }
}
