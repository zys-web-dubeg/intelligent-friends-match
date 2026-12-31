import axios from 'axios'
import { getToken, logout } from './authService'
import { registerSessionCleanup } from '@/utils/session'

const activeRequests = new Set()
registerSessionCleanup(() => {
  for (const controller of activeRequests) controller.abort()
  activeRequests.clear()
})

const expireSession = (config) => {
  if (!config?.sessionToken || config.sessionToken !== getToken()) return
  logout()
  window.location.replace('/login')
}

// 创建统一的 axios 实例
const apiClient = axios.create({
  baseURL: '',
  timeout: 60000,
})

// 请求拦截器 - 自动添加 JWT token
apiClient.interceptors.request.use(
  config => {
    const token = getToken()
    if (!token && !['/api/user/login', '/api/user/register', '/api/user/captcha'].includes(config.url?.split('?')[0])) throw new axios.CanceledError('登录状态已清理', config)
    const controller = new AbortController()
    const externalSignal = config.signal
    const abortRequest = () => controller.abort()
    if (externalSignal?.aborted) abortRequest()
    else externalSignal?.addEventListener('abort', abortRequest, { once: true })
    activeRequests.add(controller)
    config.signal = controller.signal
    config.sessionToken = token
    config.sessionRequestCleanup = () => {
      activeRequests.delete(controller)
      externalSignal?.removeEventListener('abort', abortRequest)
    }
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
      console.log('Request with token:', config.url)
    } else {
      console.warn('No token found for request:', config.url)
    }
    return config
  },
  error => {
    console.error('Request interceptor error:', error)
    return Promise.reject(error)
  }
)

// 响应拦截器 - 统一处理响应和错误
apiClient.interceptors.response.use(
  response => {
    response.config.sessionRequestCleanup?.()
    if (response.config.sessionToken && response.config.sessionToken !== getToken()) return Promise.reject(new axios.CanceledError('登录状态已变更', response.config))
    const data = response.data
    // 检查业务 code，非200 视为错误
    if (data && data.code !== undefined && data.code !== 200) {
      if ([401, 40100].includes(data.code)) expireSession(response.config)
      const err = new Error(data.description || data.message || '请求失败')
      err.response = { data, status: response.status }
      err.code = data.code
      return Promise.reject(err)
    }
    return data
  },
  error => {
    error.config?.sessionRequestCleanup?.()
    if (axios.isCancel(error)) return Promise.reject(error)
    console.error('Response error:', error)

    // 处理 401 未授权错误
    if (error.response?.status === 401) {
      console.warn('Token expired or invalid, redirecting to login...')
      expireSession(error.config)
    }

    // 处理 403 禁止访问错误
    if (error.response?.status === 403) {
      console.error('Access forbidden:', error.response.data)
    }

    return Promise.reject(error)
  }
)

export default apiClient
