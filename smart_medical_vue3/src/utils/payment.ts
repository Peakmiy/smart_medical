export type SelectablePayMethod = 'WECHAT' | 'ALIPAY' | 'MEDICAL_INSURANCE'
export type PayMethodCode = SelectablePayMethod | 'FREE'

export interface PayMethodOption {
  code: SelectablePayMethod
  label: string
  desc: string
  badge: string
  accent: string
}

export const PAY_METHOD_OPTIONS: PayMethodOption[] = [
  {
    code: 'WECHAT',
    label: '微信支付',
    desc: '推荐使用，实时确认号源',
    badge: '微',
    accent: '#07C160'
  },
  {
    code: 'ALIPAY',
    label: '支付宝',
    desc: '安全快捷，支持退号原路退回',
    badge: '支',
    accent: '#1677FF'
  },
  {
    code: 'MEDICAL_INSURANCE',
    label: '医保个人账户',
    desc: '模拟门诊统筹 / 个人账户结算',
    badge: '保',
    accent: '#0A8A7B'
  }
]

export const DEFAULT_TITLE_FEES: Record<string, number> = {
  主治医师: 15,
  副主任医师: 30,
  主任医师: 50
}

export const DEFAULT_FALLBACK_FEE = 15

export function toNumericFee(value: unknown, fallback = 0): number {
  if (value === null || value === undefined || value === '') return fallback
  const n = Number(value)
  if (!Number.isFinite(n) || n < 0) return fallback
  return Number(n.toFixed(2))
}

export function resolveTitleDefaultFee(
  title?: string | null,
  titleFees: Record<string, number> = DEFAULT_TITLE_FEES,
  fallbackFee = DEFAULT_FALLBACK_FEE
): number {
  const key = String(title || '').trim()
  if (key && titleFees[key] !== undefined && Number.isFinite(Number(titleFees[key]))) {
    return toNumericFee(titleFees[key], fallbackFee)
  }
  return toNumericFee(fallbackFee, DEFAULT_FALLBACK_FEE)
}

export function resolveDoctorFee(
  doctor?: { consultationFee?: number | string | null; title?: string | null } | null,
  titleFees: Record<string, number> = DEFAULT_TITLE_FEES,
  fallbackFee = DEFAULT_FALLBACK_FEE
): number {
  if (doctor && doctor.consultationFee !== null && doctor.consultationFee !== undefined && doctor.consultationFee !== '') {
    return toNumericFee(doctor.consultationFee, fallbackFee)
  }
  return resolveTitleDefaultFee(doctor?.title, titleFees, fallbackFee)
}

export function isFreeFee(fee: unknown): boolean {
  return toNumericFee(fee, -1) === 0
}

export function formatMoney(amount: unknown): string {
  const n = toNumericFee(amount, 0)
  return `¥${n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

export function formatFeeLabel(fee: unknown): string {
  if (fee === null || fee === undefined || fee === '') return '-'
  const n = toNumericFee(fee, 0)
  if (n === 0) return '免费义诊'
  return `¥${n.toFixed(2)}`
}

export function formatPayMethodLabel(code?: string | null, label?: string | null): string {
  if (label) return label
  const map: Record<string, string> = {
    WECHAT: '微信支付',
    ALIPAY: '支付宝',
    MEDICAL_INSURANCE: '医保个人账户',
    FREE: '免费义诊'
  }
  const key = String(code || '').toUpperCase()
  return map[key] || code || '-'
}
