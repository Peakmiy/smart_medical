/**
 * 手机号脱敏：如 13800001001 -> 138****1001
 */
export function maskPhone(phone?: string | null): string {
  const trimmed = String(phone || '').trim()
  if (!trimmed) return ''
  if (trimmed.length >= 7) {
    return `${trimmed.slice(0, 3)}****${trimmed.slice(-4)}`
  }
  return trimmed
}

/**
 * 患者未设置真实姓名时的默认展示名：用户 + 脱敏手机号
 */
export function formatDefaultPatientName(phone?: string | null): string {
  const masked = maskPhone(phone)
  return masked ? `用户${masked}` : '用户'
}

/**
 * 判断展示名是否为系统默认占位名（未设置真实姓名，或旧缓存中的裸手机号）
 */
export function isDefaultPatientDisplayName(displayName?: string | null): boolean {
  const trimmed = String(displayName || '').trim()
  if (!trimmed) return true
  if (trimmed === '用户' || trimmed === '患者用户' || trimmed === '患者朋友') return true
  if (/^1\d{10}$/.test(trimmed)) return true
  if (/^用户\d{3}\*{4}\d{4}$/.test(trimmed)) return true
  if (/^用户\d+$/.test(trimmed)) return true
  return false
}

/**
 * 格式化用户端展示名（兼容旧 localStorage 中缓存的未脱敏手机号及旧默认称谓）
 */
export function formatPatientDisplayName(rawName?: string | null, phone?: string | null): string {
  const trimmed = String(rawName || '').trim()
  if (trimmed) {
    if (/^1\d{10}$/.test(trimmed)) {
      return formatDefaultPatientName(trimmed)
    }
    if (trimmed === '患者用户' || trimmed === '患者朋友') {
      return formatDefaultPatientName(phone)
    }
    return trimmed
  }
  return formatDefaultPatientName(phone)
}

/**
 * 获取患者头像文字：未设置姓名时显示“用户”，设置姓名后显示姓名首字
 */
export function getPatientAvatarText(displayName?: string | null, hasRealName?: boolean | null): string {
  const trimmed = String(displayName || '').trim()
  if (hasRealName === false) {
    return '用户'
  }
  if (hasRealName === true) {
    return trimmed ? trimmed.charAt(0) : '用户'
  }
  if (isDefaultPatientDisplayName(trimmed)) {
    return '用户'
  }
  return trimmed.charAt(0)
}
