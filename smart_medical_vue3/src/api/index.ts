import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import { type Role, getAuth, clearAuth, getRoleByPath } from '@/utils/auth'

let lastAuthNoticeAt = 0
let lastForbiddenNoticeAt = 0

const PUBLIC_AUTH_PATHS = new Set([
  '/patient/login',
  '/patient/login-by-code',
  '/patient/register',
  '/patient/send-code',
  '/doctor/login',
  '/admin/login'
])

export function isHandledApiError(err: any): boolean {
  return Boolean(err?.isAuthError || err?.isHandled)
}

export function showApiError(err: any, fallback = '操作失败'): void {
  if (isHandledApiError(err)) return
  ElMessage.error(err?.response?.data?.message || fallback)
}

export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api'
export const WS_BASE_URL = import.meta.env.VITE_WS_BASE_URL || 'ws://localhost:8080'

const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' }
})

/**
 * 从 axios config 中提取请求 path（去掉 origin 和 baseURL 前缀）。
 */
function getRequestPath(config: any): string {
  let url = (config.url || '') as string
  try {
    if (url.startsWith('http://') || url.startsWith('https://')) {
      url = new URL(url).pathname
    }
  } catch (e) { /* ignore */ }

  const baseURL = (config.baseURL || '') as string
  if (baseURL && url.startsWith(baseURL)) {
    url = url.slice(baseURL.length)
  }

  if (!url.startsWith('/')) url = '/' + url
  return url
}

/**
 * 根据请求 URL 或当前页面路径判断应该使用哪个角色的 token。
 * 不依赖 router.currentRoute，避免登录跳转后路由状态未同步导致 403。
 */
function getRoleForRequest(config: any): Role {
  const url = getRequestPath(config)
  if (url.startsWith('/doctor')) return 'DOCTOR'
  if (url.startsWith('/admin')) return 'ADMIN'
  if (url.startsWith('/patient') || url.startsWith('/ai')) return 'PATIENT'

  // 共享接口（如 /consultations、/appointments）根据当前浏览器路径判断
  const path = typeof window !== 'undefined' ? window.location.pathname : ''
  return getRoleByPath(path)
}

api.interceptors.request.use(config => {
  const role = getRoleForRequest(config)
  const token = getAuth(role).token
  if (token) config.headers.Authorization = `Bearer ${token}`
  if (config.data instanceof FormData) {
    delete config.headers['Content-Type']
  }
  return config
})

api.interceptors.response.use(
  res => {
    let body = res.data
    if (typeof body === 'string') {
      try {
        body = JSON.parse(body)
      } catch (e) {
        console.error('Failed to parse response:', body)
        return res
      }
    }
    if (body && body.code === 200) {
      res.data = body.data
      return res
    }
    // 业务失败统一走错误处理
    const err: any = new Error(body?.message || '请求失败')
    err.response = { data: body, status: res.status }
    return Promise.reject(err)
  },
  err => {
    const status = err.response?.status
    const reqUrl = err.config ? getRequestPath(err.config) : ''
    const isPublicAuthRequest = PUBLIC_AUTH_PATHS.has(reqUrl)
    console.error(`[API] response error: ${status} | ${reqUrl}`)
    if (!isPublicAuthRequest && status === 401) {
      const path = typeof window !== 'undefined' ? window.location.pathname : router.currentRoute.value.path
      const role = err.config ? getRoleForRequest(err.config) : getRoleByPath(path)
      clearAuth(role)
      err.isAuthError = true
      err.isHandled = true
      const now = Date.now()
      if (now - lastAuthNoticeAt > 2000) {
        lastAuthNoticeAt = now
        const msg = err.response?.data?.message || '登录已过期，请重新登录'
        ElMessage.warning(msg)
      }
      const targetLogin = role === 'DOCTOR'
        ? '/doctor/login'
        : role === 'ADMIN'
          ? '/admin/login'
          : '/patient/login'
      if (router.currentRoute.value.path !== targetLogin) {
        router.push(targetLogin)
      }
    } else if (!isPublicAuthRequest && status === 403) {
      err.isAuthError = true
      err.isHandled = true
      const now = Date.now()
      if (now - lastForbiddenNoticeAt > 2000) {
        lastForbiddenNoticeAt = now
        const msg = err.response?.data?.message || '无权限访问该资源'
        ElMessage.error(msg)
      }
    }
    return Promise.reject(err)
  }
)

export default api
