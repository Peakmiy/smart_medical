<template>
  <div class="avatar-uploader" :class="`is-${variant}`">
    <div
      class="uploader-preview"
      :class="{ 'is-disabled': disabled || uploading }"
      :style="{ borderRadius: shape === 'circle' ? '50%' : `${radius}px` }"
      @click="triggerSelect"
      :title="disabled ? '' : '点击更换头像'"
    >
      <UserAvatar
        :src="modelValue"
        :text="fallbackText"
        :size="size"
        :shape="shape"
        :radius="radius"
        class="preview-avatar"
      />
      <div v-if="!disabled" class="preview-mask" :class="{ 'is-visible': uploading }">
        <el-icon v-if="uploading" class="is-loading" :size="20"><Loading /></el-icon>
        <template v-else>
          <el-icon :size="18"><Camera /></el-icon>
          <span v-if="size >= 64">{{ hasAvatar ? '更换' : '上传' }}</span>
        </template>
      </div>
    </div>

    <div v-if="variant === 'form'" class="uploader-meta">
      <div class="uploader-actions">
        <el-button
          size="small"
          type="primary"
          plain
          :loading="uploading"
          :disabled="disabled"
          @click="triggerSelect"
        >
          {{ hasAvatar ? '更换头像' : '上传头像' }}
        </el-button>
        <el-button
          v-if="hasAvatar && allowRemove"
          size="small"
          text
          type="danger"
          :disabled="disabled || uploading"
          @click="handleRemove"
        >
          恢复默认
        </el-button>
      </div>
      <div class="uploader-hint">{{ hint }}</div>
    </div>

    <input
      ref="inputRef"
      type="file"
      accept="image/jpeg,image/png,image/webp"
      class="hidden-file-input"
      @change="handleFileChange"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Camera, Loading } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { fileApi } from '@/api/file'
import UserAvatar from '@/components/UserAvatar.vue'

const ALLOWED_TYPES = new Set(['image/jpeg', 'image/jpg', 'image/png', 'image/webp'])
const ALLOWED_EXTS = new Set(['jpg', 'jpeg', 'png', 'webp'])
const MAX_SIZE_BYTES = 2 * 1024 * 1024

const props = withDefaults(
  defineProps<{
    modelValue?: string | null
    fallbackText?: string
    size?: number
    shape?: 'circle' | 'rounded'
    radius?: number
    variant?: 'form' | 'banner'
    hint?: string
    allowRemove?: boolean
    disabled?: boolean
  }>(),
  {
    modelValue: '',
    fallbackText: '用',
    size: 72,
    shape: 'circle',
    radius: 18,
    variant: 'form',
    hint: '支持 JPG、PNG、WEBP 格式，图片不超过 2MB',
    allowRemove: true,
    disabled: false
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'uploaded', url: string): void
  (e: 'removed'): void
}>()

const inputRef = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const hasAvatar = computed(() => Boolean(String(props.modelValue || '').trim()))

function triggerSelect() {
  if (props.disabled || uploading.value) return
  inputRef.value?.click()
}

function validateFile(file: File): boolean {
  const ext = file.name.includes('.') ? file.name.split('.').pop()?.toLowerCase() || '' : ''
  const typeValid = !file.type || ALLOWED_TYPES.has(file.type.toLowerCase())
  if (!ALLOWED_EXTS.has(ext) || !typeValid) {
    ElMessage.warning('仅支持 JPG、PNG、WEBP 格式的图片')
    return false
  }
  if (file.size > MAX_SIZE_BYTES) {
    ElMessage.warning('头像图片不能超过 2MB')
    return false
  }
  return true
}

async function handleFileChange(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  target.value = ''
  if (!file) return
  if (!validateFile(file)) return

  uploading.value = true
  try {
    const res = await fileApi.uploadAvatar(file)
    const url = res.data?.url
    if (!url) {
      ElMessage.error('头像上传失败，未返回有效地址')
      return
    }
    emit('update:modelValue', url)
    emit('uploaded', url)
  } catch (e: any) {
    showApiError(e, '头像上传失败，请重试')
  } finally {
    uploading.value = false
  }
}

function handleRemove() {
  if (props.disabled || uploading.value) return
  emit('update:modelValue', '')
  emit('removed')
}
</script>

<style scoped>
.avatar-uploader {
  display: inline-flex;
  align-items: center;
  gap: 16px;
}

.avatar-uploader.is-banner {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 0;
}

.uploader-preview {
  position: relative;
  display: inline-flex;
  cursor: pointer;
  flex-shrink: 0;
}

.uploader-preview.is-disabled {
  cursor: default;
}

.is-banner .preview-avatar {
  background: rgba(255, 255, 255, 0.2);
  border: 2px solid rgba(255, 255, 255, 0.5);
}

.preview-mask {
  position: absolute;
  inset: 0;
  border-radius: inherit;
  background: rgba(15, 23, 42, 0.52);
  color: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  font-size: 11px;
  font-weight: 600;
  opacity: 0;
  transition: opacity 0.2s ease;
  pointer-events: none;
}

.uploader-preview:hover .preview-mask,
.preview-mask.is-visible {
  opacity: 1;
}

.uploader-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.uploader-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.uploader-hint {
  font-size: 12px;
  color: var(--sm-text-muted);
  line-height: 1.4;
}

.hidden-file-input {
  display: none;
}
</style>
