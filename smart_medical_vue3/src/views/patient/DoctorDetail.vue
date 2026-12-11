<template>
  <div class="doctor-detail-page sm-fade-up">
    <div v-if="loading" class="skeleton-box">
      <el-skeleton :rows="6" animated />
    </div>

    <div v-else-if="doctor" class="detail-grid">
      <!-- 左侧：医生档案卡片 -->
      <aside class="profile-column">
        <div class="doctor-profile-card sm-surface-card">
          <div class="profile-banner">
            <div class="avatar-lg">{{ (doctor.name || '医').charAt(0) }}</div>
            <h1 class="doc-name">{{ doctor.name }}</h1>
            <div class="doc-badges">
              <span v-if="doctor.title" class="banner-pill">{{ doctor.title }}</span>
              <span class="banner-pill subtle">{{ departmentName }}</span>
            </div>
          </div>

          <div class="profile-body">
            <div class="info-block">
              <div class="info-label">擅长领域</div>
              <p class="info-text">{{ doctor.specialty || '暂无擅长领域说明' }}</p>
            </div>
            <div class="info-block">
              <div class="info-label">个人简介</div>
              <p class="info-text">{{ doctor.intro || '暂无个人简介' }}</p>
            </div>
            <div class="info-tips">
              <el-icon><InfoFilled /></el-icon>
              <span>预约提交后请及时在「我的预约」完成支付，支付后即可进入在线图文问诊。</span>
            </div>
          </div>
        </div>
      </aside>

      <!-- 右侧：本月出诊排班 -->
      <section class="schedule-column">
        <div class="schedule-panel sm-surface-card">
          <div class="panel-header">
            <div>
              <h2>本月出诊排班</h2>
              <p>选择合适日期与时段即可一键确认预约</p>
            </div>
            <span class="sm-badge sm-badge-primary">共 {{ schedules.length }} 个排班时段</span>
          </div>

          <div v-if="schedules.length" class="schedule-grid">
            <div
              v-for="s in schedules"
              :key="s.id"
              class="schedule-card"
              :class="{ full: isUnavailable(s) }"
              @click="!isUnavailable(s) && openConfirm(s)"
            >
              <div class="sch-top">
                <div class="sch-date-wrap">
                  <span class="sch-date">{{ s.scheduleDate }}</span>
                  <span class="sch-week">{{ formatWeekday(s.scheduleDate) }}</span>
                </div>
                <span class="period-chip" :class="periodKey(s.period)">
                  {{ formatPeriod(s.period) }}
                </span>
              </div>

              <div class="sch-progress">
                <div class="sch-count-row">
                  <span class="sch-count-label">已约 {{ s.reservedCount }} / {{ s.maxPatients }}</span>
                  <span class="sch-remain" :class="{ zero: isUnavailable(s) }">
                    {{ isUnavailable(s) ? unavailableLabel(s) : `余号 ${Math.max(0, s.maxPatients - s.reservedCount)}` }}
                  </span>
                </div>
                <el-progress
                  :percentage="percent(s)"
                  :show-text="false"
                  :stroke-width="6"
                  :color="isUnavailable(s) ? '#94A3B8' : '#00B08D'"
                />
              </div>

              <div class="sch-action">
                <el-button
                  :type="isUnavailable(s) ? 'info' : 'primary'"
                  :disabled="isUnavailable(s)"
                  size="small"
                  style="width: 100%"
                  @click.stop="openConfirm(s)"
                >
                  {{ isUnavailable(s) ? unavailableLabel(s) : '预约该时段' }}
                </el-button>
              </div>
            </div>
          </div>

          <el-empty v-else description="该医生本月暂无可预约排班" />
        </div>
      </section>
    </div>

    <el-empty v-else description="未找到该医生信息" />

    <!-- 预约确认弹窗 -->
    <el-dialog
      v-model="confirmVisible"
      title="确认预约挂号"
      width="480px"
      append-to-body
      :close-on-click-modal="false"
    >
      <div v-if="selectedSchedule && doctor" class="confirm-summary">
        <div class="confirm-row">
          <span class="c-label">预约医生</span>
          <span class="c-value">{{ doctor.name }}（{{ doctor.title || '医师' }}）</span>
        </div>
        <div class="confirm-row">
          <span class="c-label">所属科室</span>
          <span class="c-value">{{ departmentName }}</span>
        </div>
        <div class="confirm-row">
          <span class="c-label">就诊日期</span>
          <span class="c-value highlight">{{ selectedSchedule.scheduleDate }} {{ formatWeekday(selectedSchedule.scheduleDate) }}</span>
        </div>
        <div class="confirm-row">
          <span class="c-label">就诊时段</span>
          <span class="c-value highlight">{{ formatPeriod(selectedSchedule.period) }}</span>
        </div>
        <div class="confirm-note">
          <el-icon><InfoFilled /></el-icon>
          <span>提交后将生成待支付预约单，请在「我的预约」中完成支付。</span>
        </div>
      </div>

      <template #footer>
        <el-button @click="confirmVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitAppointment">
          确认预约
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { InfoFilled } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'

const route = useRoute()
const router = useRouter()

const doctor = ref<any>(null)
const departmentName = ref('门诊科室')
const schedules = ref<any[]>([])
const loading = ref(true)

const confirmVisible = ref(false)
const selectedSchedule = ref<any>(null)
const submitting = ref(false)

function formatPeriod(period: string) {
  if (!period) return '-'
  const p = String(period).toUpperCase()
  if (p === 'AM' || p === 'MORNING') return '上午'
  if (p === 'PM' || p === 'AFTERNOON') return '下午'
  if (p === 'EVENING' || p === 'NIGHT') return '晚间'
  return period
}

function periodKey(period: string) {
  const p = String(period || '').toUpperCase()
  if (p === 'AM' || p === 'MORNING' || p.includes('上午')) return 'am'
  return 'pm'
}

function getLocalTodayStr() {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function formatWeekday(dateStr: string) {
  if (!dateStr) return ''
  const parts = String(dateStr).split('-').map(Number)
  const d = parts.length === 3 ? new Date(parts[0], parts[1] - 1, parts[2]) : new Date(dateStr)
  if (isNaN(d.getTime())) return ''
  const days = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  return days[d.getDay()]
}

function isPastDate(dateStr: string) {
  return Boolean(dateStr && dateStr < getLocalTodayStr())
}

function isFull(s: any) {
  return Number(s.reservedCount || 0) >= Number(s.maxPatients || 0)
}

function isUnavailable(s: any) {
  return s.status === 0 || isPastDate(s.scheduleDate) || isFull(s)
}

function unavailableLabel(s: any) {
  if (s.status === 0) return '已停诊'
  if (isPastDate(s.scheduleDate)) return '已过期'
  return '号源已满'
}

function percent(s: any) {
  const max = Number(s.maxPatients || 0)
  if (max <= 0) return 100
  return Math.min(100, Math.round((Number(s.reservedCount || 0) / max) * 100))
}

function openConfirm(s: any) {
  selectedSchedule.value = s
  confirmVisible.value = true
}

async function submitAppointment() {
  if (!doctor.value || !selectedSchedule.value) return
  submitting.value = true
  try {
    await patientApi.createAppointment({
      doctorId: Number(doctor.value.id),
      scheduleId: Number(selectedSchedule.value.id),
      appointmentDate: selectedSchedule.value.scheduleDate,
      period: selectedSchedule.value.period
    })
    ElMessage.success('预约成功，请及时支付')
    confirmVisible.value = false
    router.push('/patient/appointments')
  } catch (e: any) {
    showApiError(e, '预约失败')
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  const id = Number(route.params.id)
  try {
    const [r1, r2, rDepts] = await Promise.all([
      patientApi.getDoctorDetail(id),
      patientApi.getDoctorSchedules(id),
      patientApi.getDepartments().catch(() => null)
    ])
    doctor.value = r1.data
    schedules.value = Array.isArray(r2.data) ? r2.data : []

    if (doctor.value?.deptName || doctor.value?.departmentName) {
      departmentName.value = doctor.value.deptName || doctor.value.departmentName
    } else if (doctor.value?.deptId && Array.isArray(rDepts?.data)) {
      const found = rDepts.data.find((d: any) => Number(d.id) === Number(doctor.value.deptId))
      departmentName.value = found?.name || `科室 #${doctor.value.deptId}`
    }
  } catch (e: any) {
    showApiError(e, '医生详情加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.skeleton-box {
  background: #fff;
  padding: 28px;
  border-radius: var(--sm-radius-lg);
  border: 1px solid var(--sm-border);
}

.detail-grid {
  display: grid;
  grid-template-columns: 340px 1fr;
  gap: 24px;
  align-items: start;
}

.doctor-profile-card {
  overflow: hidden;
  position: sticky;
  top: calc(var(--sm-header-height) + 20px);
}

.profile-banner {
  background: linear-gradient(145deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  padding: 32px 24px 26px;
  text-align: center;
  color: #fff;
}

.avatar-lg {
  width: 78px;
  height: 78px;
  border-radius: 22px;
  margin: 0 auto 14px;
  background: rgba(255, 255, 255, 0.18);
  border: 2px solid rgba(255, 255, 255, 0.4);
  font-size: 32px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.doc-name {
  color: #fff;
  font-size: 22px;
  font-weight: 700;
  margin-bottom: 10px;
}

.doc-badges {
  display: flex;
  justify-content: center;
  gap: 8px;
  flex-wrap: wrap;
}

.banner-pill {
  font-size: 12px;
  padding: 3px 12px;
  border-radius: 999px;
  background: rgba(0, 212, 170, 0.24);
  border: 1px solid rgba(0, 212, 170, 0.45);
  color: #fff;
  font-weight: 500;
}

.banner-pill.subtle {
  background: rgba(255, 255, 255, 0.14);
  border-color: rgba(255, 255, 255, 0.25);
}

.profile-body {
  padding: 22px 24px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.info-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--sm-primary);
  margin-bottom: 6px;
  letter-spacing: 0.5px;
}

.info-text {
  font-size: 13.5px;
  color: var(--sm-text-secondary);
  line-height: 1.7;
}

.info-tips {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding: 12px 14px;
  border-radius: var(--sm-radius);
  background: var(--sm-sky);
  color: var(--sm-primary);
  font-size: 12.5px;
  line-height: 1.55;
}

/* ---------- Schedules ---------- */
.schedule-panel {
  padding: 26px 28px;
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 22px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--sm-border-light);
}

.panel-header h2 {
  font-size: 19px;
  margin-bottom: 4px;
}

.panel-header p {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.schedule-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

.schedule-card {
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius);
  padding: 18px;
  background: var(--sm-surface-muted);
  display: flex;
  flex-direction: column;
  gap: 14px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.schedule-card:hover:not(.full) {
  background: #fff;
  border-color: var(--sm-accent);
  box-shadow: var(--sm-shadow);
  transform: translateY(-2px);
}

.schedule-card.full {
  opacity: 0.65;
  cursor: not-allowed;
}

.sch-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
}

.sch-date-wrap {
  display: flex;
  flex-direction: column;
}

.sch-date {
  font-size: 15px;
  font-weight: 700;
  color: var(--sm-text);
  font-family: var(--sm-font-mono);
}

.sch-week {
  font-size: 12px;
  color: var(--sm-text-muted);
  margin-top: 2px;
}

.period-chip {
  font-size: 12px;
  font-weight: 600;
  padding: 3px 10px;
  border-radius: 999px;
}

.period-chip.am {
  background: #E8F7FA;
  color: var(--sm-primary);
}

.period-chip.pm {
  background: #FFFBEB;
  color: #D97706;
}

.sch-count-row {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  margin-bottom: 6px;
}

.sch-count-label {
  color: var(--sm-text-secondary);
}

.sch-remain {
  font-weight: 600;
  color: #059669;
}

.sch-remain.zero {
  color: var(--sm-text-muted);
}

/* ---------- Confirm Dialog ---------- */
.confirm-summary {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.confirm-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
}

.c-label {
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.c-value {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-text);
}

.c-value.highlight {
  color: var(--sm-primary);
}

.confirm-note {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 6px;
  padding: 10px 14px;
  border-radius: 10px;
  background: #FFFBEB;
  color: #B45309;
  font-size: 12.5px;
}

@media (max-width: 1024px) {
  .detail-grid {
    grid-template-columns: 1fr;
  }
  .doctor-profile-card {
    position: static;
  }
  .schedule-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 640px) {
  .schedule-grid {
    grid-template-columns: 1fr;
  }
}
</style>
