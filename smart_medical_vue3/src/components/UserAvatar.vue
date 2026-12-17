<template>
  <span
    class="sm-user-avatar"
    :class="[
      shape === 'circle' ? 'is-circle' : 'is-rounded',
      { 'has-image': showImage, 'is-multi': !showImage && displayText.length > 1 }
    ]"
    :style="rootStyle"
  >
    <img
      v-if="showImage"
      :src="resolvedSrc"
      :alt="alt || displayText || '头像'"
      class="sm-user-avatar-img"
      @error="handleError"
    />
    <span v-else class="sm-user-avatar-text">
      <slot>{{ displayText }}</slot>
    </span>
  </span>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { resolveAssetUrl } from '@/utils/assetUrl'

const props = withDefaults(
  defineProps<{
    src?: string | null
    text?: string
    alt?: string
    size?: number
    shape?: 'circle' | 'rounded'
    radius?: number
    fontSize?: number
  }>(),
  {
    src: '',
    text: '用',
    alt: '',
    size: 40,
    shape: 'circle',
    radius: 14,
    fontSize: undefined
  }
)

const loadFailed = ref(false)
const resolvedSrc = computed(() => resolveAssetUrl(props.src))
const displayText = computed(() => String(props.text || '').trim() || '用')
const showImage = computed(() => Boolean(resolvedSrc.value) && !loadFailed.value)

watch(resolvedSrc, () => {
  loadFailed.value = false
})

function handleError() {
  loadFailed.value = true
}

const rootStyle = computed(() => {
  const px = `${props.size}px`
  const computedFontSize = props.fontSize
    ? `${props.fontSize}px`
    : `${Math.max(11, Math.round(props.size * (displayText.value.length > 1 ? 0.32 : 0.42)))}px`
  return {
    width: px,
    height: px,
    borderRadius: props.shape === 'circle' ? '50%' : `${props.radius}px`,
    fontSize: computedFontSize
  }
})
</script>

<style scoped>
.sm-user-avatar {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  flex-shrink: 0;
  font-weight: 700;
  line-height: 1;
  user-select: none;
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
}

.sm-user-avatar.has-image {
  background: #f1f5f9;
}

.sm-user-avatar-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.sm-user-avatar-text {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
}
</style>
