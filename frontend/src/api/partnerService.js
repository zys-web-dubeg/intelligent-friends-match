import apiClient from './httpClient'
import { getUser, getToken } from './authService'
import { registerSessionCleanup } from '@/utils/session'

const getUserId = () => {
  const user = getUser()
  return user?.id
}

/**
 * 获取伙伴推荐
 */
export const getRecommendations = async (matchType = 'friend', limit = 5) => {
  const userId = getUserId()
  const response = await apiClient.get(`/api/v1/partners/recommend/${userId}?matchType=${matchType}&limit=${limit}`)
  return response
}

/**
 * 发送匹配请求
 * body: { toUserId, message }
 */
export const sendMatchRequest = async (toUserId, message = '') => {
  const response = await apiClient.post('/api/v1/partners/request', { toUserId, message })
  return response
}

/**
 * 接受匹配请求
 */
export const acceptMatchRequest = async (requestId) => {
  const response = await apiClient.post(`/api/v1/partners/accept/${requestId}`)
  return response
}

/**
 * 拒绝匹配请求
 */
export const rejectMatchRequest = async (requestId) => {
  const response = await apiClient.post(`/api/v1/partners/reject/${requestId}`)
  return response
}

/**
 * 获取我的伙伴列表
 * 返回: [{ relationId, partnerUserId, matchType, message }]
 */
export const getMyPartners = async () => {
  const userId = getUserId()
  const response = await apiClient.get(`/api/v1/partners/matches/${userId}`)
  return response
}

/**
 * 获取收到的待处理请求
 * 返回: [{ id, fromUserId, toUserId, status, matchType, message }]
 */
export const getPendingRequests = async () => {
  const userId = getUserId()
  const response = await apiClient.get(`/api/v1/partners/pending/${userId}`)
  return response
}

/**
 * 获取发出的待处理请求
 */
export const getSentRequests = async () => {
  const userId = getUserId()
  const response = await apiClient.get(`/api/v1/partners/sent/${userId}`)
  return response
}

/**
 * 取消发出的请求
 * POST /api/v1/partners/cancel/{requestId}?userId=xxx
 */
export const cancelMatchRequest = async (requestId) => {
  const userId = getUserId()
  const response = await apiClient.post(`/api/v1/partners/cancel/${requestId}?userId=${userId}`)
  return response
}

/**
 * 解除匹配关系
 * POST /api/v1/partners/unmatch/{relationId}?userId=xxx
 */
export const unmatchPartner = async (relationId) => {
  const userId = getUserId()
  const response = await apiClient.post(`/api/v1/partners/unmatch/${relationId}?userId=${userId}`)
  return response
}

/**
 * 与智能伙伴匹配助手对话（流式响应）
 * 使用原生 XHR 消费服务端事件
 * 返回进度、完成、失败回调的注册函数与中断方法
 */
export const chatWithPartnerAgent = (memoryId, message) => {
  const userId = getUserId()
  const token = getToken()

  const xhr = new XMLHttpRequest()
  const unregisterCleanup = registerSessionCleanup(() => {
    finished = true
    xhr.abort()
    unregisterCleanup()
  })
  let lastIndex = 0
  let eventBuffer = ''
  let finished = false
  const callbacks = { onProgress: null, onComplete: null, onError: null }
  const fallbackError = 'AI匹配服务暂时不可用，请稍后重试'

  const fail = (message) => {
    if (finished) return
    finished = true
    callbacks.onError?.(new Error(message))
  }

  const isEventStream = () => xhr.status >= 200 && xhr.status < 300
    && (xhr.getResponseHeader('Content-Type') || '').toLowerCase().includes('text/event-stream')

  const consumeEvents = () => {
    eventBuffer += xhr.responseText.substring(lastIndex)
    lastIndex = xhr.responseText.length
    let boundary
    while (!finished && (boundary = /\r?\n\r?\n/.exec(eventBuffer))) {
      const frame = eventBuffer.slice(0, boundary.index)
      eventBuffer = eventBuffer.slice(boundary.index + boundary[0].length)
      let eventType = 'message'
      const dataLines = []
      for (const line of frame.split(/\r?\n/)) {
        if (line.startsWith('event:')) eventType = line.slice(6).trim()
        if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, ''))
      }
      if (eventType === 'done') {
        finished = true
        callbacks.onComplete?.()
        return
      }
      if (!dataLines.length || !['message', 'error'].includes(eventType)) continue
      let content
      try {
        const payload = JSON.parse(dataLines.join('\n'))
        if (typeof payload?.content !== 'string') throw new Error()
        content = payload.content
      } catch {
        fail('AI回复格式异常，请刷新页面后重试')
        xhr.abort()
        return
      }
      if (eventType === 'error') {
        fail(content || fallbackError)
        xhr.abort()
      } else {
        callbacks.onProgress?.(content)
      }
    }
  }

  const responseError = () => {
    if (xhr.status === 401) return '登录已过期，请重新登录后再试'
    if (xhr.status === 403) return '当前账号无权使用此功能'
    if (xhr.status === 429) return '请求过于频繁，请稍后再试'
    try {
      const response = JSON.parse(xhr.responseText)
      if ([40100, 40102].includes(response.code)) return '登录已过期，请重新登录后再试'
      if ([40101, 40301].includes(response.code)) return '当前账号无权使用此功能'
      if ([40000, 40001].includes(response.code)) return '消息或会话参数无效，请新建会话后重试'
    } catch {}
    return fallbackError
  }

  xhr.open('POST', '/api/v1/partners/chat')
  xhr.setRequestHeader('Content-Type', 'application/json')
  xhr.setRequestHeader('Accept', 'text/event-stream, application/json')
  if (token) {
    xhr.setRequestHeader('Authorization', `Bearer ${token}`)
  }
  xhr.responseType = ''
  xhr.timeout = 120000

  xhr.onprogress = () => {
    if (!finished && isEventStream()) consumeEvents()
  }

  xhr.onload = () => {
    if (finished) return
    if (!isEventStream()) {
      fail(responseError())
      return
    }
    consumeEvents()
    if (!finished) fail('AI回复意外中断，请稍后重试')
  }

  xhr.onerror = () => fail('网络连接失败，请检查网络后重试')
  xhr.ontimeout = () => fail('AI回复超时，请稍后重试')
  xhr.onloadend = unregisterCleanup

  xhr.send(JSON.stringify({ memoryId, message, userId }))

  return {
    onProgress: (fn) => { callbacks.onProgress = fn },
    onComplete: (fn) => { callbacks.onComplete = fn },
    onError: (fn) => { callbacks.onError = fn },
    abort: () => {
      finished = true
      xhr.abort()
    },
  }
}
