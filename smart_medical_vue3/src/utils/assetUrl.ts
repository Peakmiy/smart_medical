import { API_BASE_URL } from '@/api'

function resolveBackendOrigin(): string {
  try {
    if (/^https?:\/\//i.test(API_BASE_URL)) {
      return new URL(API_BASE_URL).origin
    }
  } catch {
    // fallback to same-origin relative path
  }
  return ''
}

const BACKEND_ORIGIN = resolveBackendOrigin()

/**
 * 将后端返回的静态资源路径（如 /uploads/avatars/xxx.png）解析为浏览器可直接加载的 URL。
 */
export function resolveAssetUrl(raw?: string | null): string {
  const trimmed = String(raw || '').trim()
  if (!trimmed) return ''
  if (/^(https?:\/\/|data:|blob:)/i.test(trimmed)) {
    return trimmed
  }
  if (trimmed.startsWith('/')) {
    return BACKEND_ORIGIN ? `${BACKEND_ORIGIN}${trimmed}` : trimmed
  }
  return trimmed
}
