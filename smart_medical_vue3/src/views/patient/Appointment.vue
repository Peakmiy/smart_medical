<template>
  <div class="appointment-confirm-page sm-fade-up">
    <div class="confirm-card sm-surface-card">
      <div class="card-banner">
        <div class="banner-icon">
          <el-icon :size="26"><Calendar /></el-icon>
        </div>
        <div>
          <h1>确认预约挂号</h1>
          <p>请核对您的就诊医生、日期与时段信息</p>
        </div>
      </div>

      <div class="card-body">
        <el-descriptions :column="1" border size="large" class="info-desc">
          <el-descriptions-item label="预约医生">
            <strong>{{ doctorDisplay }}</strong>
          </el-descriptions-item>
          <el-descriptions-item label="所属科室">
            {{ departmentName }}
          </el-descriptions-item>
          <el-descriptions-item label="就诊日期">
            <span class="highlight-val">{{ query.date || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="就诊时段">
            <el-tag type="primary" effect="light">{{ formatPeriod(query.period) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="挂号费用">
            <span v-if="isFreeFee(doctorFee)" class="fee-free-tag">免费义诊（¥0.00）</span>
            <strong v-else class="fee-val">{{ formatMoney(doctorFee) }}</strong>
          </el-descriptions-item>
        </el-descriptions>

        <div class="notice-box">
          <el-icon><InfoFilled /></el-icon>
          <span v-if="isFreeFee(doctorFee)">
            当前为免费义诊号，提交后将直接预约成功并等待医生接诊，无需额外支付。
          </span>
          <span v-else>
            提交预约后请在「我的预约」完成在线支付（挂号费 {{ formatMoney(doctorFee) }}），医生确认接诊后即可进入在线问诊。
          </span>
        </div>

        <div class="action-row">
          <el-button size="large" @click="router.back()">返回修改</el-button>
          <el-button type="primary" size="large" :loading="loading" @click="submit">
            确认提交预约
          </el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Calendar, InfoFilled } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { resolveDoctorFee, isFreeFee, formatMoney } from '@/utils/payment'

const route = useRoute()
const router = useRouter()
const query = route.query as Record<string, any>

const loading = ref(false)
const doctor = ref<any>(null)
const departmentName = ref('门诊科室')

const doctorDisplay = computed(() => {
  if (doctor.value?.name) {
    return doctor.value.title ? `${doctor.value.name}（${doctor.value.title}）` : doctor.value.name
  }
  return query.doctorId ? `医生 #${query.doctorId}` : '-'
})

const doctorFee = computed(() => resolveDoctorFee(doctor.value))

function formatPeriod(period: string) {
  if (!period) return '-'
  const p = String(period).toUpperCase()
  if (p === 'AM' || p === 'MORNING') return '上午'
  if (p === 'PM' || p === 'AFTERNOON') return '下午'
  return period
}

onMounted(async () => {
  if (!query.doctorId) return
  try {
    const [docRes, deptRes] = await Promise.all([
      patientApi.getDoctorDetail(Number(query.doctorId)),
      patientApi.getDepartments().catch(() => null)
    ])
    doctor.value = docRes.data
    if (doctor.value?.deptId && Array.isArray(deptRes?.data)) {
      const found = deptRes.data.find((d: any) => Number(d.id) === Number(doctor.value.deptId))
      if (found?.name) departmentName.value = found.name
    }
  } catch {
    // keep fallback
  }
})

async function submit() {
  loading.value = true
  try {
    const res = await patientApi.createAppointment({
      doctorId: Number(query.doctorId),
      scheduleId: Number(query.scheduleId),
      appointmentDate: query.date,
      period: query.period
    })
    if (res.data?.status === 'PAID') {
      ElMessage.success('预约成功（免费义诊），请等待医生接诊')
    } else {
      ElMessage.success('预约成功，请及时支付')
    }
    router.push('/patient/appointments')
  } catch (e: any) {
    showApiError(e, '预约失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.appointment-confirm-page {
  display: flex;
  justify-content: center;
  padding: 16px 0;
}

.confirm-card {
  width: 100%;
  max-width: 640px;
  overflow: hidden;
}

.card-banner {
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  padding: 26px 30px;
  display: flex;
  align-items: center;
  gap: 16px;
}

.banner-icon {
  width: 52px;
  height: 52px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.16);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.card-banner h1 {
  color: #fff;
  font-size: 20px;
  margin-bottom: 4px;
}

.card-banner p {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.8);
}

.card-body {
  padding: 28px 30px;
}

.highlight-val {
  color: var(--sm-primary);
  font-weight: 700;
}

.fee-val {
  color: #d97706;
  font-size: 16px;
  font-weight: 800;
}

.fee-free-tag {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 999px;
  background: #ecfdf5;
  color: #047857;
  font-size: 12.5px;
  font-weight: 700;
}

.notice-box {
  margin-top: 20px;
  padding: 12px 16px;
  border-radius: var(--sm-radius);
  background: var(--sm-sky);
  color: var(--sm-primary);
  font-size: 13px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.action-row {
  margin-top: 26px;
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}
</style>
