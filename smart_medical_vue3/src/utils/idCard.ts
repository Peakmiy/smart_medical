const ID_CARD_18_REGEX = /^[1-9]\d{5}(19|20)\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])\d{3}[0-9X]$/
const WEIGHTS = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
const CHECK_CODES = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2']

/**
 * 校验中国大陆 18 位居民身份证号（格式、合法出生日期、GB 11643-1999 校验码）。
 */
export function isValidIdCard(raw?: string | null): boolean {
  const normalized = String(raw || '').trim().toUpperCase()
  if (!ID_CARD_18_REGEX.test(normalized)) {
    return false
  }
  const year = Number(normalized.slice(6, 10))
  const month = Number(normalized.slice(10, 12))
  const day = Number(normalized.slice(12, 14))
  const date = new Date(year, month - 1, day)
  if (
    date.getFullYear() !== year ||
    date.getMonth() !== month - 1 ||
    date.getDate() !== day
  ) {
    return false
  }
  const today = new Date()
  today.setHours(23, 59, 59, 999)
  if (date > today) {
    return false
  }

  let sum = 0
  for (let i = 0; i < 17; i++) {
    sum += Number(normalized[i]) * WEIGHTS[i]
  }
  return normalized[17] === CHECK_CODES[sum % 11]
}
