<template>
  <div class="appointments-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>我的预约</h1>
        <p>管理您的门诊挂号记录，在线支付并进入实时问诊</p>
      </div>
      <el-button type="primary" size="large" :icon="Plus" @click="router.push('/patient/departments')">
        新增预约挂号
      </el-button>
    </div>

    <div class="tabs-bar sm-surface-card">
      <el-tabs v-model="activeTab" class="appoint-tabs" @tab-change="onTabChange">
        <el-tab-pane label="全部预约" name="all" />
        <el-tab-pane label="待支付" name="unpaid" />
        <el-tab-pane label="已支付 / 就诊" name="paid" />
      </el-tabs>
    </div>

    <div v-if="loading" class="skeleton-box">
      <el-skeleton :rows="4" animated />
    </div>

    <div v-else-if="list.length" class="appoint-grid">
      <div v-for="a in list" :key="a.id" class="appoint-card sm-surface-card">
          <div class="card-top">
            <div class="card-id">
              <span class="id-label">预约单</span>
              <strong>#{{ a.id }}</strong>
            </div>
            <div class="card-top-right">
              <span class="fee-tag" :class="{ free: isFreeFee(a.fee) }">
                {{ formatFeeLabel(a.fee) }}
              </span>
              <span class="sm-badge" :class="statusClass(a.status)">
                {{ statusText(a.status) }}
              </span>
            </div>
          </div>

        <div class="card-body">
          <div class="doc-row">
            <UserAvatar
              :src="a.doctorAvatar"
              :text="(a.doctorName || '医').charAt(0)"
              :size="46"
              shape="rounded"
              :radius="13"
              class="doc-avatar"
            />
            <div class="doc-info">
              <div class="doc-name">
                {{ formatDoctorName(a.doctorName) }}
                <span v-if="a.departmentName" class="dept-chip">{{ a.departmentName }}</span>
              </div>
              <div class="time-row">
                <el-icon><Calendar /></el-icon>
                <span>{{ a.appointmentDate }}</span>
                <span class="period-text">{{ formatPeriod(a.period) }}</span>
              </div>
            </div>
          </div>

          <div
            v-if="a.status === 'UNPAID' && getRemainingSeconds(a) !== null"
            class="countdown-banner"
            :class="countdownClass(a)"
          >
            <el-icon><Clock /></el-icon>
            <span v-if="(getRemainingSeconds(a) ?? 0) > 0">
              请在 <strong>{{ formatCountdown(getRemainingSeconds(a) ?? 0) }}</strong> 内完成支付，超时将自动取消并释放号源
            </span>
            <span v-else>
              支付已超时，系统正在自动取消并释放号源...
            </span>
          </div>

          <div v-if="a.payTime || a.refundStatus === 'REFUNDED'" class="payment-meta">
            <div v-if="a.payMethod || a.payMethodLabel" class="payment-meta-row">
              <span class="meta-label">支付方式</span>
              <span class="meta-val">{{ formatPayMethodLabel(a.payMethod, a.payMethodLabel) }}</span>
            </div>
            <div v-if="a.payTradeNo" class="payment-meta-row">
              <span class="meta-label">交易流水</span>
              <span class="meta-val mono">{{ a.payTradeNo }}</span>
            </div>
            <div v-if="a.refundStatus === 'REFUNDED'" class="refund-banner">
              <span>已原路退款 {{ formatMoney(a.fee) }}</span>
              <span v-if="a.refundTime" class="refund-time">{{ formatDateTime(a.refundTime) }}</span>
            </div>
          </div>
        </div>

        <div class="card-actions">
          <el-button
            v-if="a.status === 'UNPAID'"
            plain
            type="danger"
            size="small"
            @click="doCancel(a)"
          >
            取消预约
          </el-button>
          <el-button
            v-if="a.status === 'UNPAID'"
            type="primary"
            size="small"
            :disabled="isOrderExpired(a)"
            @click="openCashier(a)"
          >
            {{ isOrderExpired(a) ? '已超时' : `立即支付 ${formatMoney(a.fee)}` }}
          </el-button>
          <el-button
            v-if="a.status === 'PAID'"
            plain
            type="danger"
            size="small"
            @click="doCancel(a)"
          >
            {{ isFreeFee(a.fee) ? '取消预约' : '取消并退款' }}
          </el-button>
          <el-button
            v-if="a.status === 'PAID'"
            size="small"
            disabled
          >
            等待医生接诊
          </el-button>
          <el-button
            v-if="a.status === 'IN_PROGRESS'"
            type="primary"
            size="small"
            :icon="ChatDotRound"
            @click="router.push('/patient/consultation/' + a.id)"
          >
            进入在线问诊
          </el-button>
          <el-button
            v-if="a.status === 'COMPLETED'"
            type="primary"
            plain
            size="small"
            :icon="Document"
            @click="router.push('/patient/record/' + a.id)"
          >
            查看病历与处方
          </el-button>
        </div>
      </div>
    </div>

    <div v-else class="empty-box sm-surface-card">
      <el-empty description="暂无符合条件的预约记录">
        <el-button type="primary" @click="router.push('/patient/departments')">去预约挂号</el-button>
      </el-empty>
    </div>

    <div v-if="total > 0" class="pagination-wrap">
      <el-pagination
        v-model:current-page="currentPage"
        v-model:page-size="pageSize"
        :page-sizes="[6, 12, 20]"
        :total="total"
        background
        layout="total, sizes, prev, pager, next, jumper"
        @size-change="load()"
        @current-change="load()"
      />
    </div>

    <PaymentCashierDialog
      v-model="cashierVisible"
      :appointment="cashierAppointment"
      :remaining-seconds="cashierAppointment ? getRemainingSeconds(cashierAppointment) : null"
      @paid="onCashierPaid"
      @expired="load()"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Calendar, ChatDotRound, Document, Clock } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import UserAvatar from '@/components/UserAvatar.vue'
import PaymentCashierDialog from '@/components/PaymentCashierDialog.vue'
import { subscribeNotifications } from '@/utils/notificationSocket'
import { formatFeeLabel, formatMoney, formatPayMethodLabel, isFreeFee } from '@/utils/payment'

const router = useRouter()
const activeTab = ref('all')
const list = ref<any[]>([])
const currentPage = ref(1)
const pageSize = ref(6)
const total = ref(0)
const loading = ref(false)
const nowMs = ref(Date.now())
const unpaidTimeoutMinutes = ref(15)
const cashierVisible = ref(false)
const cashierAppointment = ref<any | null>(null)
let countdownTimer: number | null = null
let expiredRefreshTimer: number | null = null
const refreshedExpiredIds = new Set<number>()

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

function formatDoctorName(name?: string | null) {
  if (!name) return '接诊医生'
  const trimmed = String(name).trim()
  return trimmed.endsWith('医生') ? trimmed : `${trimmed} 医生`
}

function formatPeriod(period?: string) {
  if (!period) return ''
  const p = String(period).toUpperCase()
  if (p === 'AM' || p === 'MORNING') return '上午'
  if (p === 'PM' || p === 'AFTERNOON') return '下午'
  return period
}

function parseExpireMs(a: any): number | null {
  if (a?.payExpireTime) {
    const ms = new Date(a.payExpireTime).getTime()
    if (!Number.isNaN(ms)) return ms
  }
  if (a?.createTime) {
    const created = new Date(a.createTime).getTime()
    if (!Number.isNaN(created)) return created + unpaidTimeoutMinutes.value * 60 * 1000
  }
  return null
}

function getRemainingSeconds(a: any): number | null {
  if (a?.status !== 'UNPAID') return null
  const expireMs = parseExpireMs(a)
  if (expireMs === null) return null
  return Math.max(0, Math.ceil((expireMs - nowMs.value) / 1000))
}

function isOrderExpired(a: any): boolean {
  const rem = getRemainingSeconds(a)
  return rem !== null && rem <= 0
}

function formatCountdown(seconds: number): string {
  const mins = Math.floor(seconds / 60)
  const secs = seconds % 60
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
}

function countdownClass(a: any): string {
  const rem = getRemainingSeconds(a) ?? 0
  if (rem <= 0) return 'is-expired'
  if (rem <= 120) return 'is-urgent'
  return 'is-normal'
}

function stopCountdownTimer() {
  if (countdownTimer !== null) {
    clearInterval(countdownTimer)
    countdownTimer = null
  }
}

function syncCountdownTimer() {
  const hasUnpaid = list.value.some(a => a.status === 'UNPAID')
  if (!hasUnpaid) {
    stopCountdownTimer()
    return
  }
  if (countdownTimer === null) {
    countdownTimer = window.setInterval(() => {
      nowMs.value = Date.now()
      const newlyExpired = list.value.filter(
        a => a.status === 'UNPAID' && isOrderExpired(a) && !refreshedExpiredIds.has(a.id)
      )
      if (newlyExpired.length > 0) {
        newlyExpired.forEach(a => refreshedExpiredIds.add(a.id))
        if (expiredRefreshTimer !== null) clearTimeout(expiredRefreshTimer)
        // 等待后端 ZSet 轮询完成释放后再刷新列表
        expiredRefreshTimer = window.setTimeout(() => {
          load()
        }, 5500)
      }
    }, 1000)
  }
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    let s = ''
    if (activeTab.value === 'unpaid') s = 'UNPAID'
    else if (activeTab.value === 'paid') s = 'PAID,IN_PROGRESS,COMPLETED'
    const r = await patientApi.getAppointments({
      status: s,
      page: currentPage.value,
      size: pageSize.value
    })
    list.value = r.data?.records || []
    total.value = r.data?.total || 0
    nowMs.value = Date.now()
    syncCountdownTimer()
  } catch (e: any) {
    if (!silent) showApiError(e, '预约列表加载失败')
  } finally {
    if (!silent) loading.value = false
  }
}

function onTabChange() {
  currentPage.value = 1
  load()
}

function formatDateTime(raw?: string | null) {
  if (!raw) return ''
  return String(raw).replace('T', ' ').slice(0, 16)
}

function openCashier(appt: any) {
  cashierAppointment.value = appt
  cashierVisible.value = true
}

function onCashierPaid() {
  load()
}

async function doCancel(appt: any) {
  const isPaidRefund = appt?.status === 'PAID' && !isFreeFee(appt?.fee)
  const confirmMessage = isPaidRefund
    ? `确定要取消该预约吗？取消后号源将立即释放，已支付挂号费 ${formatMoney(appt.fee)} 将自动原路退回（${formatPayMethodLabel(appt.payMethod, appt.payMethodLabel)}）。`
    : '确定要取消该预约吗？取消后号源将释放。'
  const confirmTitle = isPaidRefund ? '取消预约并退款' : '取消预约'
  try {
    await ElMessageBox.confirm(confirmMessage, confirmTitle, {
      confirmButtonText: isPaidRefund ? '确认取消并退款' : '确认取消',
      cancelButtonText: '暂不取消',
      type: 'warning'
    })
    await patientApi.cancelAppointment(appt.id)
    ElMessage.success(isPaidRefund ? `预约已取消，挂号费 ${formatMoney(appt.fee)} 已原路退回` : '预约已取消')
    load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '取消失败')
    }
  }
}

let unsubscribe: (() => void) | null = null
const handleVisibilityChange = () => {
  if (!document.hidden) load(true)
}

async function loadAppointmentConfig() {
  try {
    const res = await patientApi.getAppointmentConfig()
    const mins = Number(res?.data?.unpaidTimeoutMinutes)
    if (Number.isFinite(mins) && mins >= 1) {
      unpaidTimeoutMinutes.value = mins
    }
  } catch {
    // 忽略配置拉取失败，保留默认值 15
  }
}

onMounted(() => {
  loadAppointmentConfig()
  load()
  unsubscribe = subscribeNotifications('PATIENT', evt => {
    if (
      evt.event === 'APPOINTMENT_CONFIRMED' ||
      evt.event === 'APPOINTMENT_COMPLETED' ||
      evt.event === 'APPOINTMENT_CANCELLED'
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
  stopCountdownTimer()
  if (expiredRefreshTimer !== null) {
    clearTimeout(expiredRefreshTimer)
    expiredRefreshTimer = null
  }
})
</script>

<style scoped>
.tabs-bar {
  padding: 6px 22px 0;
  margin-bottom: 20px;
}

.appoint-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.skeleton-box,
.empty-box {
  background: #fff;
  padding: 36px 24px;
  border-radius: var(--sm-radius-lg);
}

.appoint-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 18px;
}

.appoint-card {
  padding: 20px 22px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.appoint-card:hover {
  box-shadow: var(--sm-shadow);
  border-color: rgba(10, 79, 92, 0.25);
}

.card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--sm-border-light);
}

.card-top-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.fee-tag {
  font-size: 13px;
  font-weight: 700;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid rgba(245, 158, 11, 0.28);
  padding: 2px 9px;
  border-radius: 999px;
  font-family: var(--sm-font-mono, monospace);
}

.fee-tag.free {
  color: #047857;
  background: #ecfdf5;
  border-color: rgba(16, 185, 129, 0.28);
}

.payment-meta {
  margin-top: 12px;
  padding: 9px 12px;
  border-radius: 8px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  display: flex;
  flex-direction: column;
  gap: 5px;
  font-size: 12.5px;
}

.payment-meta-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
}

.meta-label {
  color: var(--sm-text-muted);
}

.meta-val {
  color: var(--sm-text);
  font-weight: 500;
}

.meta-val.mono {
  font-family: var(--sm-font-mono, monospace);
  font-size: 12px;
}

.refund-banner {
  margin-top: 2px;
  padding-top: 5px;
  border-top: 1px dashed var(--sm-border);
  display: flex;
  justify-content: space-between;
  align-items: center;
  color: #047857;
  font-weight: 600;
}

.refund-time {
  font-size: 11.5px;
  font-weight: 400;
  color: var(--sm-text-muted);
}

.card-id {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: var(--sm-text);
}

.id-label {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.doc-row {
  display: flex;
  align-items: center;
  gap: 14px;
}

.doc-avatar {
  width: 48px;
  height: 48px;
  border-radius: 14px;
  background: var(--sm-sky);
  color: var(--sm-primary);
  font-size: 18px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.doc-info {
  flex: 1;
  min-width: 0;
}

.doc-name {
  font-size: 16px;
  font-weight: 700;
  color: var(--sm-text);
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 6px;
}

.dept-chip {
  font-size: 12px;
  font-weight: 500;
  padding: 2px 10px;
  border-radius: 999px;
  background: var(--sm-sky);
  color: var(--sm-primary);
}

.time-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13.5px;
  color: var(--sm-text-secondary);
}

.period-text {
  padding: 1px 8px;
  border-radius: 6px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  font-size: 12px;
  color: var(--sm-primary);
  font-weight: 500;
}

.countdown-banner {
  margin-top: 12px;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
  border-radius: 8px;
  font-size: 12.5px;
  line-height: 1.4;
}

.countdown-banner strong {
  font-family: var(--sm-font-mono);
  font-weight: 700;
}

.countdown-banner.is-normal {
  background: #FFFBEB;
  color: #B45309;
  border: 1px solid rgba(245, 158, 11, 0.25);
}

.countdown-banner.is-urgent {
  background: #FEF2F2;
  color: #DC2626;
  border: 1px solid rgba(239, 68, 68, 0.25);
}

.countdown-banner.is-expired {
  background: #F1F5F9;
  color: #64748B;
  border: 1px solid #E2E8F0;
}

.card-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding-top: 12px;
  border-top: 1px solid var(--sm-border-light);
}

.pagination-wrap {
  display: flex;
  justify-content: center;
  margin-top: 28px;
}

@media (max-width: 820px) {
  .appoint-grid {
    grid-template-columns: 1fr;
  }
}
</style>
