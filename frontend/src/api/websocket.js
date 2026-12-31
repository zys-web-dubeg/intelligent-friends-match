import { getToken } from './authService'
import { registerSessionCleanup } from '@/utils/session'

class WebSocketService {
  constructor() {
    this.ws = null
    this.teamId = null
    this.userId = null
    this.listeners = {
      message: [],
      system: [],
      connect: [],
      error: [],
      close: [],
      ai_conversation: [],
      ai_thinking: [],
      ai_trigger: []
    }
    this.reconnectTimer = null
    this.reconnectAttempts = 0
    this.maxReconnectAttempts = 5
    this.shouldReconnect = false
  }

  connect(teamId, userId) {
    if (this.ws && [WebSocket.OPEN, WebSocket.CONNECTING].includes(this.ws.readyState)) {
      if (this.teamId === teamId && this.userId === userId) return
    }
    this.disconnect()
    this.shouldReconnect = true

    this.teamId = teamId
    this.userId = userId
    const token = getToken()
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
    const wsUrl = `${protocol}//${window.location.host}/websocket/team/${teamId}/${userId}?token=${encodeURIComponent(token || '')}`

    const socket = new WebSocket(wsUrl)
    this.ws = socket

    socket.onopen = () => {
      if (this.ws !== socket) return
      this.reconnectAttempts = 0
      this.notify('connect', { userId, teamId })
    }

    socket.onmessage = (event) => {
      if (this.ws !== socket) return
      try {
        const data = JSON.parse(event.data)
        const msgType = data.type || ''

        // 系统消息
        if (msgType === 'SYSTEM' || msgType === 'CONNECT') {
          this.notify('system', { ...data, type: 'SYSTEM' })
          // 注意：不再在这里重复触发 connect 事件，避免重复显示连接消息
          // connect 事件只在 ws.onopen 时触发一次
        }
        // 错误消息
        else if (msgType === 'ERROR') {
          this.notify('error', data)
        }
        else if (msgType === 'AI_CONVERSATION') {
          this.notify('ai_conversation', data)
        }
        // AI思考状态
        else if (msgType === 'AI_THINKING') {
          this.notify('ai_thinking', data)
        }
        // AI触发状态
        else if (msgType === 'AI_TRIGGER') {
          this.notify('ai_trigger', data)
        }
        // AI消息或普通消息
        else if (data.message || data.content) {
          this.notify('message', data)
        }
      } catch (e) {
        console.error('WebSocket message parse error:', e)
      }
    }

    socket.onerror = () => {
      if (this.ws !== socket) return
      this.notify('error', { type: 'ERROR', message: 'WebSocket连接错误' })
    }

    socket.onclose = (event) => {
      if (this.ws !== socket) return
      this.ws = null
      this.notify('close', {})
      if (this.shouldReconnect && event.code !== 1008 && this.reconnectAttempts < this.maxReconnectAttempts) {
        this.reconnectTimer = setTimeout(() => {
          this.reconnectTimer = null
          this.reconnectAttempts++
          this.connect(this.teamId, this.userId)
        }, 3000)
      }
    }
  }

  send(content, type = 'MESSAGE') {
    if (typeof content !== 'string' || !content.trim() || Array.from(content.trim()).length > 2000) return false
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      const message = { content, type };
      if (type === 'AI_TRIGGER') {
        message.teamId = this.teamId;
      }
      try {
        this.ws.send(JSON.stringify(message))
        return true
      } catch {
        this.notify('error', { type: 'ERROR', message: '消息发送失败，请检查连接' })
        return false
      }
    }
    return false
  }

  setAiConversation(active) {
    if (!this.isConnected()) return false
    try {
      this.ws.send(JSON.stringify({ type: active ? 'AI_CONVERSATION_START' : 'AI_CONVERSATION_END' }))
      return true
    } catch {
      this.notify('error', { type: 'ERROR', message: '助手对话状态更新失败，请检查连接' })
      return false
    }
  }

  disconnect() {
    this.shouldReconnect = false
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer)
      this.reconnectTimer = null
    }
    if (this.ws) {
      const socket = this.ws
      this.ws = null
      socket.close()
    }
  }

  isConnected() {
    return this.ws?.readyState === WebSocket.OPEN
  }

  on(event, callback) {
    if (this.listeners[event]) {
      this.listeners[event].push(callback)
    }
    return () => this.off(event, callback)
  }

  off(event, callback) {
    if (this.listeners[event]) {
      this.listeners[event] = this.listeners[event].filter(cb => cb !== callback)
    }
  }

  notify(event, data) {
    if (this.listeners[event]) {
      this.listeners[event].forEach(cb => cb(data))
    }
  }
}

const wsService = new WebSocketService()
registerSessionCleanup(() => {
  wsService.disconnect()
  wsService.teamId = null
  wsService.userId = null
  wsService.reconnectAttempts = 0
  Object.keys(wsService.listeners).forEach(event => { wsService.listeners[event] = [] })
})

export default wsService
