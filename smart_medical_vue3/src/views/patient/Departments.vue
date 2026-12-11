<template>
  <div class="departments-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>科室挂号</h1>
        <p>共 {{ depts.length }} 个门诊科室，选择科室即可浏览坐诊医生与号源</p>
      </div>
      <div class="head-tools">
        <el-input
          v-model="keyword"
          placeholder="搜索科室名称或简介..."
          clearable
          size="large"
          :prefix-icon="Search"
          class="search-input"
        />
        <el-button type="primary" plain size="large" @click="router.push('/patient/ai-triage')">
          <el-icon><ChatDotRound /></el-icon>
          <span>不确定挂哪科？AI 导诊</span>
        </el-button>
      </div>
    </div>

    <div v-if="loading" class="skeleton-box">
      <el-skeleton :rows="4" animated />
    </div>

    <div v-else-if="filteredDepts.length" class="dept-grid">
      <div
        v-for="d in filteredDepts"
        :key="d.id"
        class="dept-card sm-surface-card is-interactive"
        @click="router.push('/patient/doctors/' + d.id)"
      >
        <div class="dept-card-header">
          <div class="dept-avatar" :style="getDeptIconStyle(d.name)">
            <DepartmentIcon :name="d.name" :size="24" />
          </div>
          <div class="dept-title-wrap">
            <h3>{{ d.name }}</h3>
            <span class="dept-id-tag">门诊科室</span>
          </div>
        </div>
        <p class="dept-desc">{{ d.description || '提供规范化专业门诊诊疗服务，点击查看科室医生及排班情况。' }}</p>
        <div class="dept-footer">
          <span class="dept-action">查看医生与排班</span>
          <el-icon class="dept-arrow"><ArrowRight /></el-icon>
        </div>
      </div>
    </div>

    <el-empty v-else :description="keyword ? '未找到匹配的科室' : '暂无可用科室'" />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Search, ChatDotRound, ArrowRight } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import DepartmentIcon from '@/components/DepartmentIcon.vue'
import { getDepartmentIconMeta } from '@/utils/departmentIcon'

const router = useRouter()
const depts = ref<any[]>([])
const keyword = ref('')
const loading = ref(true)

function getDeptIconStyle(name?: string) {
  const meta = getDepartmentIconMeta(name)
  return {
    '--dept-bg': meta.bg,
    '--dept-color': meta.color,
    '--dept-shadow': meta.hoverShadow
  }
}

const filteredDepts = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return depts.value
  return depts.value.filter(
    (d) =>
      String(d.name || '').toLowerCase().includes(q) ||
      String(d.description || '').toLowerCase().includes(q)
  )
})

onMounted(async () => {
  try {
    const r = await patientApi.getDepartments()
    depts.value = Array.isArray(r.data) ? r.data : []
  } catch (e: any) {
    showApiError(e, '科室加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.head-tools {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.search-input {
  width: 280px;
}

.skeleton-box {
  background: #fff;
  padding: 28px;
  border-radius: var(--sm-radius-lg);
  border: 1px solid var(--sm-border);
}

.dept-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;
}

.dept-card {
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.dept-card-header {
  display: flex;
  align-items: center;
  gap: 14px;
}

.dept-avatar {
  width: 48px;
  height: 48px;
  border-radius: 14px;
  background: var(--dept-bg, var(--sm-sky));
  color: var(--dept-color, var(--sm-primary));
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  transition: all 0.22s ease;
}

.dept-card:hover .dept-avatar {
  background: var(--dept-color, var(--sm-primary));
  color: #fff;
  box-shadow: 0 6px 16px var(--dept-shadow, rgba(10, 79, 92, 0.24));
}

.dept-title-wrap h3 {
  font-size: 17px;
  font-weight: 700;
  color: var(--sm-text);
  margin-bottom: 3px;
}

.dept-id-tag {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.dept-desc {
  flex: 1;
  font-size: 13.5px;
  color: var(--sm-text-secondary);
  line-height: 1.65;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.dept-footer {
  padding-top: 12px;
  border-top: 1px solid var(--sm-border-light);
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-primary);
}

.dept-arrow {
  transition: transform 0.2s ease;
}

.dept-card:hover .dept-arrow {
  transform: translateX(4px);
}

@media (max-width: 960px) {
  .dept-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 640px) {
  .dept-grid {
    grid-template-columns: 1fr;
  }
  .search-input {
    width: 100%;
  }
}
</style>
