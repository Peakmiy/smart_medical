<template>
  <div class="doctors-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>{{ deptName ? `${deptName} · 出诊医生` : '科室医生列表' }}</h1>
        <p>{{ deptDesc || '选择医生查看详细简介与近期可预约排班' }}</p>
      </div>
      <div class="head-tools">
        <el-input
          v-model="keyword"
          placeholder="搜索医生姓名、职称或擅长..."
          clearable
          size="large"
          :prefix-icon="Search"
          class="search-input"
        />
      </div>
    </div>

    <div v-if="loading" class="skeleton-box">
      <el-skeleton :rows="4" animated />
    </div>

    <div v-else-if="filteredDoctors.length" class="doctor-grid">
      <div
        v-for="d in filteredDoctors"
        :key="d.id"
        class="doctor-card sm-surface-card is-interactive"
        @click="router.push('/patient/doctor/' + d.id)"
      >
        <div class="doctor-top">
          <UserAvatar
            :src="d.avatar"
            :text="(d.name || '医').charAt(0)"
            :size="54"
            shape="rounded"
            :radius="16"
            class="doctor-avatar"
          />
          <div class="doctor-meta">
            <div class="doctor-name-row">
              <h3>{{ d.name }}</h3>
              <span v-if="d.title" class="sm-badge sm-badge-primary">{{ d.title }}</span>
            </div>
            <div class="doctor-sub-row">
              <span class="doctor-dept">{{ deptName || '门诊科室' }}</span>
              <span class="fee-pill" :class="{ free: isFreeFee(resolveDoctorFee(d)) }">
                {{ isFreeFee(resolveDoctorFee(d)) ? '免费义诊' : `挂号费 ${formatMoney(resolveDoctorFee(d))}` }}
              </span>
            </div>
          </div>
        </div>

        <div class="doctor-specialty">
          <span class="spec-label">擅长领域</span>
          <p class="spec-text">{{ d.specialty || '临床常见病与多发病规范诊疗' }}</p>
        </div>

        <p v-if="d.intro" class="doctor-intro">{{ d.intro }}</p>

        <div class="doctor-footer">
          <span class="schedule-hint">
            <el-icon><Calendar /></el-icon>
            查看本月排班
          </span>
          <el-button type="primary" size="small" plain @click.stop="router.push('/patient/doctor/' + d.id)">
            预约挂号
          </el-button>
        </div>
      </div>
    </div>

    <el-empty v-else :description="keyword ? '未找到匹配的医生' : '该科室暂无出诊医生'" />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Search, Calendar } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import UserAvatar from '@/components/UserAvatar.vue'
import { resolveDoctorFee, isFreeFee, formatMoney } from '@/utils/payment'

const route = useRoute()
const router = useRouter()

const doctors = ref<any[]>([])
const deptName = ref('')
const deptDesc = ref('')
const keyword = ref('')
const loading = ref(true)

const filteredDoctors = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return doctors.value
  return doctors.value.filter(
    (d) =>
      String(d.name || '').toLowerCase().includes(q) ||
      String(d.title || '').toLowerCase().includes(q) ||
      String(d.specialty || '').toLowerCase().includes(q)
  )
})

onMounted(async () => {
  const deptId = Number(route.params.deptId)
  try {
    const [docRes, deptRes] = await Promise.all([
      patientApi.getDoctorsByDept(deptId),
      patientApi.getDepartments().catch(() => null)
    ])
    doctors.value = Array.isArray(docRes.data) ? docRes.data : []
    const depts = Array.isArray(deptRes?.data) ? deptRes.data : []
    const currentDept = depts.find((item: any) => Number(item.id) === deptId)
    if (currentDept) {
      deptName.value = currentDept.name || ''
      deptDesc.value = currentDept.description || ''
    }
  } catch (e: any) {
    showApiError(e, '医生列表加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.search-input {
  width: 280px;
}

.skeleton-box {
  background: #fff;
  padding: 28px;
  border-radius: var(--sm-radius-lg);
  border: 1px solid var(--sm-border);
}

.doctor-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;
}

.doctor-card {
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.doctor-top {
  display: flex;
  align-items: center;
  gap: 14px;
}

.doctor-avatar {
  width: 54px;
  height: 54px;
  border-radius: 16px;
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  font-size: 22px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-shadow: 0 6px 16px rgba(10, 79, 92, 0.18);
}

.doctor-meta {
  flex: 1;
  min-width: 0;
}

.doctor-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 4px;
}

.doctor-name-row h3 {
  font-size: 18px;
  font-weight: 700;
  color: var(--sm-text);
}

.doctor-sub-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.doctor-dept {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.fee-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid rgba(245, 158, 11, 0.28);
}

.fee-pill.free {
  color: #047857;
  background: #ecfdf5;
  border-color: rgba(16, 185, 129, 0.28);
}

.doctor-specialty {
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  border-radius: var(--sm-radius);
  padding: 12px 14px;
}

.spec-label {
  display: inline-block;
  font-size: 11px;
  font-weight: 600;
  color: var(--sm-primary);
  margin-bottom: 4px;
  letter-spacing: 0.5px;
}

.spec-text {
  font-size: 13px;
  color: var(--sm-text-secondary);
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.doctor-intro {
  font-size: 13px;
  color: var(--sm-text-muted);
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.doctor-footer {
  margin-top: auto;
  padding-top: 14px;
  border-top: 1px solid var(--sm-border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.schedule-hint {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 13px;
  color: var(--sm-text-secondary);
}

@media (max-width: 980px) {
  .doctor-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 640px) {
  .doctor-grid {
    grid-template-columns: 1fr;
  }
  .search-input {
    width: 100%;
  }
}
</style>
