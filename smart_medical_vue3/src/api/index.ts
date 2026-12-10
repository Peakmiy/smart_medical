import axios from 'axios'
import router from '@/router'
import { type Role, getAuth, clearAuth, getRoleByPath } from '@/utils/auth'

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
  if (url.startsWith('/patient')) return 'PATIENT'

  // 共享接口（如 /consultations、/appointments）根据当前浏览器路径判断
  const path = typeof window !== 'undefined' ? window.location.pathname : ''
  return getRoleByPath(path)
}

/**
 * 判断请求是否为共享接口（不限制特定角色，任意登录用户可访问）。
 */
function isSharedRequest(config: any): boolean {
  const url = getRequestPath(config)
  return !url.startsWith('/doctor') && !url.startsWith('/admin') && !url.startsWith('/patient')
}

api.interceptors.request.use(config => {
  const role = getRoleForRequest(config)
  let token = getAuth(role).token

  // 共享接口兜底：如果按路径判断的角色没有 token，尝试其他角色。
  // 避免路径判断异常导致共享接口（如 /consultations/**）没带 token 而 403。
  if (!token && isSharedRequest(config)) {
    for (const r of ['PATIENT', 'DOCTOR', 'ADMIN'] as Role[]) {
      if (r === role) continue
      const t = getAuth(r).token
      if (t) {
        token = t
        break
      }
    }
  }

  console.log(`[API] ${config.method?.toUpperCase()} ${config.url} | path=${getRequestPath(config)} | role=${role} | token=${token ? token.slice(0, 20) + '...' : 'none'}`)
  if (token) config.headers.Authorization = `Bearer ${token}`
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
    console.error(`[API] response error: ${status} | ${reqUrl}`)
    if (status === 401 || status === 403) {
      const path = typeof window !== 'undefined' ? window.location.pathname : router.currentRoute.value.path
      const role = getRoleByPath(path)
      clearAuth(role)
      if (role === 'DOCTOR') router.push('/doctor/login')
      else if (role === 'ADMIN') router.push('/admin/login')
      else router.push('/patient/login')
    }
    return Promise.reject(err)
  }
)

export default api
