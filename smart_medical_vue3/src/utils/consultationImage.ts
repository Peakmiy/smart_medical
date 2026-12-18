export const CONSULTATION_IMAGE_ACCEPT = 'image/jpeg,image/png,image/webp'
export const CONSULTATION_IMAGE_MAX_BYTES = 5 * 1024 * 1024

const MIME_TO_EXT: Record<string, string> = {
  'image/jpeg': 'jpg',
  'image/jpg': 'jpg',
  'image/png': 'png',
  'image/webp': 'webp'
}

const ALLOWED_EXTS = new Set(['jpg', 'jpeg', 'png', 'webp'])

export type ConsultationImageValidationResult =
  | { ok: true; file: File }
  | { ok: false; message: string }

/**
 * 校验问诊图片格式与体积，并在剪贴板粘贴缺少合法扩展名时补齐文件名，确保与后端校验一致。
 */
export function validateConsultationImage(file: File): ConsultationImageValidationResult {
  if (!file || file.size <= 0) {
    return { ok: false, message: '请选择有效的图片文件' }
  }
  if (file.size > CONSULTATION_IMAGE_MAX_BYTES) {
    return { ok: false, message: '问诊图片不能超过 5MB' }
  }

  const normalizedType = (file.type || '').split(';')[0].trim().toLowerCase()
  const mimeExt = MIME_TO_EXT[normalizedType] || ''
  if (normalizedType && !mimeExt) {
    return { ok: false, message: '仅支持 JPG、PNG、WEBP 格式的图片' }
  }

  const rawExt = file.name.includes('.') ? file.name.split('.').pop()?.trim().toLowerCase() || '' : ''
  const hasValidExt = ALLOWED_EXTS.has(rawExt)

  if (!hasValidExt && !mimeExt) {
    return { ok: false, message: '仅支持 JPG、PNG、WEBP 格式的图片' }
  }

  if (!hasValidExt && mimeExt) {
    const baseName = file.name && !file.name.includes('.') ? file.name : `consultation-image-${Date.now()}`
    const normalizedFile = new File([file], `${baseName}.${mimeExt}`, {
      type: normalizedType,
      lastModified: file.lastModified || Date.now()
    })
    return { ok: true, file: normalizedFile }
  }

  return { ok: true, file }
}

/**
 * 从粘贴事件中提取首个图片文件（无图片时返回 null）。
 */
export function extractPastedImage(event: ClipboardEvent): File | null {
  const items = event.clipboardData?.items
  if (!items || items.length === 0) return null
  for (let i = 0; i < items.length; i++) {
    const item = items[i]
    if (item && item.kind === 'file' && item.type.startsWith('image/')) {
      const file = item.getAsFile()
      if (file) return file
    }
  }
  return null
}

export function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}
