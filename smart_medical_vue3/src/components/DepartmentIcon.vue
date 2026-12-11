<template>
  <svg
    class="dept-svg-icon"
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.8"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <!-- 呼吸内科：双肺与气管 -->
    <template v-if="iconKey === 'respiratory'">
      <path d="M12 3v6.8" />
      <path d="M12 9.5L8.8 11.8" />
      <path d="M12 9.5l3.2 2.3" />
      <path d="M9.5 7.5C6.8 7.5 4 9.7 3.5 14c-.4 3.4 1.2 5.8 3.5 5.8 1.5 0 2.5-1 2.5-2.6V7.5z" />
      <path d="M14.5 7.5c2.7 0 5.5 2.2 6 6.5.4 3.4-1.2 5.8-3.5 5.8-1.5 0-2.5-1-2.5-2.6V7.5z" />
    </template>

    <!-- 消化内科：胃部轮廓 -->
    <template v-else-if="iconKey === 'digestive'">
      <path d="M11.5 3v3.2c2-1.4 5.3-1 6.9 1.6 1.9 3.1 1.2 8-1.9 10.6-2.4 2-5.8 2.2-8.2.7-1-.6-1.5.1-1.7 1.4" />
      <path d="M8.5 3v4.8c0 2.2 1.1 3.6 0 5-1.2 1.5-4 2.4-4.3 5.7" />
      <path d="M15 9.8c.7 1.4.6 3.3-.4 4.6" />
    </template>

    <!-- 心血管内科：心脏与心电波 -->
    <template v-else-if="iconKey === 'cardiology'">
      <path d="M19.5 12.6L12 20l-7.5-7.4a5 5 0 0 1 7.5-6.6 5 5 0 0 1 7.5 6.6z" />
      <path d="M7 12h2.5l1.3-2.6 2 4.8 1.4-2.2H17" />
    </template>

    <!-- 神经内科：大脑 -->
    <template v-else-if="iconKey === 'neurology'">
      <path d="M12 5v14" />
      <path d="M12 5.5a3.4 3.4 0 0 0-6 1.8A3.1 3.1 0 0 0 4.2 10c0 1.2.6 2.2 1.5 2.8a3.1 3.1 0 0 0 .3 4.7A3.2 3.2 0 0 0 12 18.5" />
      <path d="M12 5.5a3.4 3.4 0 0 1 6 1.8A3.1 3.1 0 0 1 19.8 10c0 1.2-.6 2.2-1.5 2.8a3.1 3.1 0 0 1-.3 4.7A3.2 3.2 0 0 1 12 18.5" />
      <path d="M8.8 9.2c-.8.4-1.3 1.1-1.3 2" />
      <path d="M15.2 9.2c.8.4 1.3 1.1 1.3 2" />
      <path d="M9.4 14.8c-.8-.3-1.4-.9-1.6-1.7" />
      <path d="M14.6 14.8c.8-.3 1.4-.9 1.6-1.7" />
    </template>

    <!-- 内分泌科：甲状腺蝴蝶与腺体 -->
    <template v-else-if="iconKey === 'endocrinology'">
      <path d="M12 3v5.8" />
      <path d="M12 15.2V21" />
      <path d="M12 11.4c-1.5-2.4-4.2-3.9-6-2.9-1.8 1-2.2 4-1.2 6.7.8 2.2 2.8 3.4 4.7 2.3 1-.6 1.8-1.5 2.5-2.6.7 1.1 1.5 2 2.5 2.6 1.9 1.1 3.9-.1 4.7-2.3 1-2.7.6-5.7-1.2-6.7-1.8-1-4.5.5-6 2.9z" />
    </template>

    <!-- 肾内科：双肾脏 -->
    <template v-else-if="iconKey === 'nephrology'">
      <path d="M8.8 6.2C6.4 5.2 4 7.1 4 10.6c0 3.5 2.4 5.4 4.8 4.4 1.1-.5 1.5-1.6 1.2-2.7-.2-.8-.2-2.6 0-3.4.3-1.1-.1-2.2-1.2-2.7z" />
      <path d="M15.2 6.2c2.4-1 4.8.9 4.8 4.4 0 3.5-2.4 5.4-4.8 4.4-1.1-.5-1.5-1.6-1.2-2.7.2-.8.2-2.6 0-3.4-.3-1.1.1-2.2 1.2-2.7z" />
      <path d="M9.8 11.2c1.1.4 1.5 1.5 1.5 3.3V20" />
      <path d="M14.2 11.2c-1.1.4-1.5 1.5-1.5 3.3V20" />
    </template>

    <!-- 普通外科：手术刀与医疗十字 -->
    <template v-else-if="iconKey === 'general-surgery'">
      <path d="M11.2 9.8l6.2-6.2a1.8 1.8 0 0 1 2.5 2.5l-6.2 6.2-2.5-2.5z" />
      <path d="M11.2 9.8l2.5 2.5-4.3 4.3c-1.3 1.3-3 2-5.2 2.3.7-2.2 1.6-3.7 3-5.1l4-4z" />
      <path d="M4.5 6.5h4" />
      <path d="M6.5 4.5v4" />
    </template>

    <!-- 骨科：骨骼 -->
    <template v-else-if="iconKey === 'orthopedics'">
      <path d="M17 10c.7-.7 1.69 0 2.5 0a2.5 2.5 0 1 0 0-5 .5.5 0 0 1-.5-.5 2.5 2.5 0 1 0-5 0c0 .81.7 1.8 0 2.5l-7 7c-.7.7-1.69 0-2.5 0a2.5 2.5 0 0 0 0 5c.28 0 .5.22.5.5a2.5 2.5 0 1 0 5 0c0-.81-.7-1.8 0-2.5z" />
    </template>

    <!-- 泌尿外科：洁净水滴与十字 -->
    <template v-else-if="iconKey === 'urology'">
      <path d="M12 3c-3 4.2-6 7.5-6 11a6 6 0 0 0 12 0c0-3.5-3-6.8-6-11z" />
      <path d="M12 11.6v4.8" />
      <path d="M9.6 14h4.8" />
    </template>

    <!-- 儿科：宝宝笑脸 -->
    <template v-else-if="iconKey === 'pediatrics'">
      <circle cx="12" cy="12.6" r="7.6" />
      <path d="M10.4 5.2c.5-1.5 2.5-1.8 3.2-.6.5.9-.2 2.1-1.2 2.1" />
      <path d="M4.4 11.6a1.3 1.3 0 0 0 0 2.4" />
      <path d="M19.6 11.6a1.3 1.3 0 0 1 0 2.4" />
      <circle cx="9.4" cy="11.8" r="0.85" fill="currentColor" stroke="none" />
      <circle cx="14.6" cy="11.8" r="0.85" fill="currentColor" stroke="none" />
      <path d="M9.3 15c.7 1.1 1.7 1.7 2.7 1.7s2-.6 2.7-1.7" />
    </template>

    <!-- 妇产科：女性与母婴心形符号 -->
    <template v-else-if="iconKey === 'obgyn'">
      <circle cx="12" cy="9.2" r="5.5" />
      <path d="M12 14.7V21" />
      <path d="M9.2 18.2h5.6" />
      <path d="M12 11.3l-2-1.9a1.45 1.45 0 0 1 2-2.1 1.45 1.45 0 0 1 2 2.1l-2 1.9z" />
    </template>

    <!-- 眼科：眼睛 -->
    <template v-else-if="iconKey === 'ophthalmology'">
      <path d="M2.5 12s3.5-6 9.5-6 9.5 6 9.5 6-3.5 6-9.5 6-9.5-6-9.5-6z" />
      <circle cx="12" cy="12" r="3" />
      <circle cx="12" cy="12" r="0.9" fill="currentColor" stroke="none" />
    </template>

    <!-- 耳鼻咽喉科：耳朵与声波 -->
    <template v-else-if="iconKey === 'ent'">
      <path d="M6.2 9.5a5.4 5.4 0 0 1 10.8 0c0 3.1-2.1 4.5-3.1 6.1-.7 1.1-.8 2.4-2.1 3.3-1.4.9-3.2.5-4-.8" />
      <path d="M9.2 9.5a2.4 2.4 0 0 1 4.8 0c0 1.4-1 2.1-1.7 3-.5.6-.7 1.3-.8 2" />
      <path d="M19.5 7.5a4.8 4.8 0 0 1 0 5" />
    </template>

    <!-- 口腔科：牙齿 -->
    <template v-else-if="iconKey === 'dental'">
      <path d="M7.3 4.2C5.3 4.2 4 6 4 8.3c0 2.1.8 4 1.4 6 .7 2.2 1.2 5.4 2.6 5.4 1.1 0 1.5-2.2 2.1-4 .3-.9.9-1.4 1.9-1.4s1.6.5 1.9 1.4c.6 1.8 1 4 2.1 4 1.4 0 1.9-3.2 2.6-5.4.6-2 1.4-3.9 1.4-6 0-2.3-1.3-4.1-3.3-4.1-1.5 0-2.6.8-3.4 1.2-.8.3-1.8.3-2.6 0-.8-.4-1.9-1.2-3.4-1.2z" />
      <path d="M7.2 7.6c.3-.6.9-1 1.6-1" />
    </template>

    <!-- 皮肤科：肌理层次与洁净星光 -->
    <template v-else-if="iconKey === 'dermatology'">
      <path d="M11.5 3.6l.9 2.3 2.3.9-2.3.9-.9 2.3-.9-2.3-2.3-.9 2.3-.9.9-2.3z" />
      <path d="M17.8 6.8l.4 1 1 .4-1 .4-.4 1-.4-1-1-.4 1-.4.4-1z" />
      <path d="M3.5 14.2c2.2-1.4 4.4-1.4 6.6 0s4.4 1.4 6.6 0c1.3-.8 2.5-1.2 3.8-1" />
      <path d="M3.5 18.6c2.2-1.4 4.4-1.4 6.6 0s4.4 1.4 6.6 0c1.3-.8 2.5-1.2 3.8-1" />
    </template>

    <!-- 精神心理科：舒缓心灵 -->
    <template v-else-if="iconKey === 'psychiatry'">
      <path d="M9 20v-2.4c-2.6-1-4.5-3.6-4.5-6.6a7 7 0 0 1 13.7-2l1.3 2.8c.3.6-.1 1.3-.8 1.4l-1 .2v2.1a2.5 2.5 0 0 1-2.5 2.5H14V20" />
      <path d="M11 12.6l-2-1.9a1.45 1.45 0 0 1 2-2.1 1.45 1.45 0 0 1 2 2.1l-2 1.9z" />
    </template>

    <!-- 中医科：本草双叶 -->
    <template v-else-if="iconKey === 'tcm'">
      <path d="M12 20.5v-10" />
      <path d="M12 14.5c0-4.5 3.2-8.5 8-9-.5 4.8-3.5 9-8 9z" />
      <path d="M12 16.5c0-3.8-2.6-7-7-7.5.5 4.2 3 7.5 7 7.5z" />
      <path d="M12 14.5l4.2-4.2" />
    </template>

    <!-- 全科医学科：听诊器 -->
    <template v-else-if="iconKey === 'general-practice'">
      <path d="M4.2 4h2.3" />
      <path d="M13.5 4h2.3" />
      <path d="M5.5 4v5.5a4.5 4.5 0 0 0 9 0V4" />
      <path d="M10 14v2a4.5 4.5 0 0 0 9 0v-2.5" />
      <circle cx="19" cy="11.5" r="2" />
    </template>

    <!-- 默认兜底：医疗十字盾牌 -->
    <template v-else>
      <path d="M12 3l7 3v5.5c0 4.6-3 8.1-7 9.5-4-1.4-7-4.9-7-9.5V6l7-3z" />
      <path d="M12 8.5v6" />
      <path d="M9 11.5h6" />
    </template>
  </svg>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { getDepartmentIconMeta, type DeptIconKey } from '@/utils/departmentIcon'

const props = withDefaults(
  defineProps<{
    name?: string
    iconKey?: DeptIconKey
    size?: number
  }>(),
  {
    name: '',
    size: 22
  }
)

const iconKey = computed<DeptIconKey>(() => {
  if (props.iconKey) return props.iconKey
  return getDepartmentIconMeta(props.name).key
})
</script>

<style scoped>
.dept-svg-icon {
  display: block;
  flex-shrink: 0;
}
</style>
