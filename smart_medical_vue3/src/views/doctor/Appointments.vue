<template>
  <div class="doc-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>预约管理</h1>
        <p>查看患者挂号记录，及时确认接诊或进入在线问诊</p>
      </div>
      <el-button plain :icon="Refresh" @click="load()">刷新列表</el-button>
    </div>

    <div class="table-card sm-surface-card">
      <div class="card-toolbar">
        <el-tabs v-model="tab" class="filter-tabs">
          <el-tab-pane label="全部" name="" />
          <el-tab-pane label="已支付" name="PAID" />
          <el-tab-pane label="就诊中" name="IN_PROGRESS" />
          <el-tab-pane label="已完成" name="COMPLETED" />
          <el-tab-pane label="已取消" name="CANCELLED" />
        </el-tabs>

        <div class="date-filter-group">
          <el-button-group size="small" class="quick-date-btns">
            <el-button :type="!selectedDate ? 'primary' : 'default'" @click="setDateFilter(null)">
              全部日期
            </el-button>
            <el-button :type="selectedDate === todayStr ? 'primary' : 'default'" @click="setDateFilter(todayStr)">
              今天
            </el-button>
          </el-button-group>

          <el-date-picker
            v-model="selectedDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="按预约就诊日期筛选"
            clearable
            size="small"
            class="date-picker"
          />

          <span class="total-badge">共 {{ total }} 条记录</span>
        </div>
      </div>

      <el-table :data="list" v-loading="loading" stripe style="width: 100%">
        <el-table-column prop="id" label="预约编号" width="100">
          <template #default="{ row }">
            <strong>#{{ row.id }}</strong>
          </template>
        </el-table-column>

        <el-table-column label="患者" min-width="200">
          <template #default="{ row }">
            <div class="patient-cell">
              <UserAvatar
                :src="row.patientAvatar"
                :text="patientAvatarChar(row)"
                :size="36"
                shape="rounded"
                :radius="10"
                class="patient-avatar"
              />
              <div class="patient-info">
                <span class="patient-name">{{ formatPatientName(row) }}</span>
                <span v-if="formatPatientMeta(row)" class="patient-meta">
                  {{ formatPatientMeta(row) }}
                </span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column prop="appointmentDate" label="就诊日期" min-width="130" />
        <el-table-column prop="period" label="就诊时段" width="110">
          <template #default="{ row }">
            <el-tag effect="plain" size="small">{{ formatPeriod(row.period) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="挂号费" width="140">
          <template #default="{ row }">
            <div class="fee-cell">
              <span class="fee-num" :class="{ free: isFreeFee(row.fee) }">
                {{ formatFeeLabel(row.fee) }}
              </span>
              <span v-if="row.refundStatus === 'REFUNDED'" class="refund-chip">已退款</span>
              <span v-else-if="row.payMethod" class="pay-method-sub">
                {{ formatPayMethodLabel(row.payMethod) }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" min-width="150">
          <template #default="{ row }">
            <div class="status-cell">
              <span class="sm-badge" :class="statusClass(row.status)">
                {{ statusText(row.status) }}
              </span>
              <span
                v-if="row.status === 'CANCELLED' && row.cancelReason"
                class="cancel-reason-sub"
                :title="row.cancelReason"
              >
                {{ row.cancelReason }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" align="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'PAID'"
              type="primary"
              size="small"
              @click="confirm(row.id)"
            >
              确认接诊
            </el-button>
            <el-button
              v-if="row.status === 'IN_PROGRESS'"
              type="primary"
              plain
              size="small"
              @click="router.push('/doctor/consultation/' + row.id)"
            >
              进入问诊
            </el-button>
            <span v-if="row.status !== 'PAID' && row.status !== 'IN_PROGRESS'" class="no-action">-</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { doctorApi } from '@/api/doctor'
import UserAvatar from '@/components/UserAvatar.vue'
import { subscribeNotifications } from '@/utils/notificationSocket'
import { getLocalTodayStr } from '@/utils/scheduleCalendar'
import { formatFeeLabel, formatPayMethodLabel, isFreeFee } from '@/utils/payment'

const router = useRouter()
const todayStr = getLocalTodayStr()

const tab = ref('')
const selectedDate = ref<string | null>(null)
const list = ref<any[]>([])
const total = ref(0)
const loading = ref(false)
let latestRequestId = 0

function formatPatientName(row: any) {
  const name = String(row?.patientName || '').trim()
  if (name) return name
  return row?.patientId ? `患者 #${row.patientId}` : '未知患者'
}

function patientAvatarChar(row: any) {
  const name = String(row?.patientName || '').trim()
  if (!name || name.startsWith('用户') || name.startsWith('患者')) return '患'
  return name.charAt(0)
}

function formatPatientMeta(row: any) {
  const parts: string[] = []
  if (row?.patientGender === 1) parts.push('男')
  else if (row?.patientGender === 2) parts.push('女')
  if (row?.patientAge !== null && row?.patientAge !== undefined && row?.patientAge !== '') {
    parts.push(`${row.patientAge}岁`)
  }
  return parts.join(' · ')
}

function formatPeriod(period?: string) {
  if (!period) return '-'
  const p = String(period).toUpperCase()
  if (p === 'AM' || p === 'MORNING') return '上午'
  if (p === 'PM' || p === 'AFTERNOON') return '下午'
  return period
}

function statusText(status: string) {
  const map: Record<string, string> = {
    UNPAID: '待支付',
    PAID: '已支付',
    IN_PROGRESS: '就诊中',
    COMPLETED: '已完成',
    CANCELLED: '已取消'
  }
  return map[status] || status
}

function statusClass(status: string) {
  if (status === 'UNPAID') return 'sm-badge-warning'
  if (status === 'PAID' || status === 'IN_PROGRESS') return 'sm-badge-primary'
  if (status === 'COMPLETED') return 'sm-badge-success'
  return 'sm-badge-muted'
}

function setDateFilter(dateVal: string | null) {
  selectedDate.value = dateVal
}

async function load(silent = false) {
  const requestId = ++latestRequestId
  if (!silent) loading.value = true
  try {
    const params: Record<string, any> = {
      page: 1,
      size: 100
    }
    if (tab.value) params.status = tab.value
    if (selectedDate.value) params.appointmentDate = selectedDate.value
    const r = await doctorApi.getAppointments(params)
    if (requestId !== latestRequestId) return
    list.value = r.data?.records || []
    total.value = r.data?.total ?? list.value.length
  } catch (e) {
    if (requestId !== latestRequestId) return
    console.error('[DoctorAppointments] load failed:', e)
  } finally {
    if (!silent && requestId === latestRequestId) loading.value = false
  }
}

async function confirm(id: number) {
  try {
    await doctorApi.confirmAppointment(id)
    ElMessage.success('已确认接诊')
    load()
  } catch (e: any) {
    showApiError(e, '确认接诊失败')
  }
}

let unsubscribe: (() => void) | null = null
const handleVisibilityChange = () => {
  if (!document.hidden) load(true)
}

onMounted(() => {
  load()
  unsubscribe = subscribeNotifications('DOCTOR', evt => {
    if (
      evt.event === 'APPOINTMENT_CREATED' ||
      evt.event === 'APPOINTMENT_PAID' ||
      evt.event === 'APPOINTMENT_CANCELLED' ||
      evt.event === 'SCHEDULE_SUSPENDED'
    ) {
      load(true)
    }
  })
  document.addEventListener('visibilitychange', handleVisibilityChange)
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribe = null
  document.removeEventListener('visibilitychange', handleVisibilityChange)
})

watch([tab, selectedDate], () => load())
</script>

<style scoped>
.table-card {
  padding: 12px 24px 24px;
}

.card-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 16px;
  margin-bottom: 16px;
}

.filter-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.date-filter-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.date-picker {
  width: 176px;
}

.total-badge {
  font-size: 13px;
  color: var(--sm-text-muted);
  white-space: nowrap;
}

.patient-cell {
  display: flex;
  align-items: center;
  gap: 10px;
}

.patient-avatar {
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: var(--sm-sky);
  color: var(--sm-primary);
  font-size: 13px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.patient-info {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.patient-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-text);
}

.patient-meta {
  font-size: 12px;
  color: var(--sm-text-muted);
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  padding: 1px 7px;
  border-radius: 999px;
}

.no-action {
  color: var(--sm-text-muted);
}

.fee-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.fee-num {
  font-size: 13.5px;
  font-weight: 700;
  color: #b45309;
  font-family: var(--sm-font-mono, monospace);
}

.fee-num.free {
  color: #047857;
}

.pay-method-sub {
  font-size: 11.5px;
  color: var(--sm-text-muted);
}

.refund-chip {
  display: inline-block;
  width: fit-content;
  font-size: 11px;
  padding: 0 6px;
  border-radius: 999px;
  background: #ecfdf5;
  color: #047857;
  border: 1px solid rgba(16, 185, 129, 0.28);
}

.status-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
  align-items: flex-start;
}

.cancel-reason-sub {
  font-size: 11.5px;
  color: #b45309;
  line-height: 1.35;
  max-width: 200px;
  word-break: break-word;
}
</style>
