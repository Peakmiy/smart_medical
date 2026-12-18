<template>
  <div class="appointments-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>我的预约</h1>
        <p>管理您的门诊挂号记录，支持按医生、科室与就诊时间快速查询</p>
      </div>
      <el-button type="primary" size="large" :icon="Plus" @click="router.push('/patient/departments')">
        新增预约挂号
      </el-button>
    </div>

    <!-- 统一状态切换 + 多条件查询工具栏 -->
    <div class="toolbar-card sm-surface-card">
      <div class="toolbar-tabs-row">
        <el-tabs v-model="activeTab" class="appoint-tabs" @tab-change="onTabChange">
          <el-tab-pane label="全部" name="all" />
          <el-tab-pane label="待支付" name="UNPAID" />
          <el-tab-pane label="已支付" name="PAID" />
          <el-tab-pane label="就诊中" name="IN_PROGRESS" />
          <el-tab-pane label="已完成" name="COMPLETED" />
          <el-tab-pane label="已取消" name="CANCELLED" />
        </el-tabs>

        <div class="toolbar-summary">
          <span v-if="hasActiveFilters" class="filter-active-pill">
            已启用 {{ activeFilterCount }} 项筛选
          </span>
          <span class="total-badge">共 <strong>{{ total }}</strong> 条预约</span>
        </div>
      </div>

      <div class="toolbar-filter-row">
        <el-input
          v-model="filters.doctorName"
          placeholder="搜索医生姓名"
          clearable
          :prefix-icon="Search"
          class="filter-item filter-doctor"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />

        <el-select
          v-model="filters.deptId"
          placeholder="全部科室"
          filterable
          clearable
          class="filter-item filter-dept"
          @change="handleSearch"
        >
          <el-option
            v-for="dept in departments"
            :key="dept.id"
            :label="dept.name"
            :value="dept.id"
          />
        </el-select>

        <el-date-picker
          v-model="filters.dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          range-separator="至"
          start-placeholder="就诊开始日期"
          end-placeholder="就诊结束日期"
          :shortcuts="dateShortcuts"
          clearable
          class="filter-item filter-date"
          @change="handleSearch"
        />

        <div class="filter-actions">
          <el-button type="primary" :icon="Search" @click="handleSearch">
            查询
          </el-button>
          <el-button
            plain
            :icon="RefreshRight"
            :disabled="!hasActiveFilters"
            @click="handleReset"
          >
            重置
          </el-button>
        </div>
      </div>
    </div>

    <!-- 骨架屏 -->
    <div v-if="loading" class="skeleton-list">
      <div v-for="idx in 3" :key="idx" class="skeleton-card sm-surface-card">
        <el-skeleton :rows="2" animated />
      </div>
    </div>

    <!-- 横向通栏就医票据列表 -->
    <div v-else-if="list.length" class="appoint-list">
      <article
        v-for="a in list"
        :key="a.id"
        class="ticket-card sm-surface-card"
        :class="ticketStatusClass(a.status)"
      >
        <!-- 左侧：就诊日期与时段票根 -->
        <div class="ticket-date-stub">
          <div class="stub-year-row">
            <span>{{ formatYear(a.appointmentDate) }}</span>
            <span v-if="isTodayDate(a.appointmentDate)" class="today-pill">今天</span>
            <span v-else class="stub-weekday">{{ formatWeekday(a.appointmentDate) }}</span>
          </div>
          <div class="stub-month-day">{{ formatMonthDay(a.appointmentDate) }}</div>
          <div class="stub-period-wrap">
            <span class="stub-period">{{ formatPeriodLabel(a.period) }}</span>
            <span class="stub-period-range">{{ getPeriodTimeRange(a.period) }}</span>
          </div>
        </div>

        <!-- 中间：医生、科室、单号与紧凑财务摘要 -->
        <div class="ticket-main">
          <div class="ticket-header">
            <div class="doc-block">
              <UserAvatar
                :src="a.doctorAvatar"
                :text="(a.doctorName || '医').charAt(0)"
                :size="44"
                shape="rounded"
                :radius="12"
                class="doc-avatar"
              />
              <div class="doc-info">
                <div class="doc-name-line">
                  <span class="doc-name">{{ formatDoctorName(a.doctorName) }}</span>
                  <span v-if="a.doctorTitle" class="doc-title-tag">{{ a.doctorTitle }}</span>
                  <span v-if="a.departmentName" class="dept-chip">{{ a.departmentName }}</span>
                </div>
                <div class="order-sub-line">
                  <span class="order-no">预约单 #{{ a.id }}</span>
                  <span class="sub-dot">·</span>
                  <span class="fee-tag" :class="{ free: isFreeFee(a.fee) }">
                    {{ formatFeeLabel(a.fee) }}
                  </span>
                </div>
              </div>
            </div>

            <div class="ticket-status-wrap">
              <span class="sm-badge" :class="statusClass(a.status)">
                {{ statusText(a.status) }}
              </span>
            </div>
          </div>

          <!-- 待支付倒计时 -->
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

          <!-- 取消/停诊原因提示 -->
          <div
            v-if="a.status === 'CANCELLED' && a.cancelReason"
            class="cancel-reason-banner"
          >
            <el-icon><WarningFilled /></el-icon>
            <span>{{ a.cancelReason }}</span>
          </div>

          <!-- 紧凑单行凭证/时间摘要条 -->
          <div class="ticket-meta-strip">
            <template v-if="a.payTime || a.refundStatus === 'REFUNDED'">
              <span v-if="a.payMethod || a.payMethodLabel" class="meta-chip">
                <span class="meta-label">支付方式</span>
                <span class="meta-val">{{ formatPayMethodLabel(a.payMethod, a.payMethodLabel) }}</span>
              </span>
              <span v-if="a.payTradeNo" class="meta-chip">
                <span class="meta-label">流水号</span>
                <span class="meta-val mono">{{ a.payTradeNo }}</span>
              </span>
              <span v-if="a.refundStatus === 'REFUNDED'" class="meta-refund-pill">
                已原路退款 {{ formatMoney(a.fee) }}
                <span v-if="a.refundTime" class="meta-refund-time">（{{ formatDateTime(a.refundTime) }}）</span>
              </span>
            </template>
            <template v-else>
              <span class="meta-chip">
                <span class="meta-label">下单时间</span>
                <span class="meta-val">{{ formatDateTime(a.createTime) || '-' }}</span>
              </span>
              <span class="meta-chip">
                <span class="meta-label">就诊日期</span>
                <span class="meta-val">{{ a.appointmentDate }} {{ formatPeriodLabel(a.period) }}</span>
              </span>
            </template>
          </div>
        </div>

        <!-- 右侧：固定操作区 -->
        <div class="ticket-actions">
          <template v-if="a.status === 'UNPAID'">
            <el-button
              type="primary"
              size="small"
              class="action-btn-primary"
              :disabled="isOrderExpired(a)"
              @click="openCashier(a)"
            >
              {{ isOrderExpired(a) ? '已超时' : `立即支付 ${formatMoney(a.fee)}` }}
            </el-button>
            <el-button
              plain
              type="danger"
              size="small"
              class="action-btn-secondary"
              @click="doCancel(a)"
            >
              取消预约
            </el-button>
          </template>

          <template v-else-if="a.status === 'PAID'">
            <div class="action-status-hint is-waiting">
              <span class="status-dot" />
              <span>等待医生接诊</span>
            </div>
            <el-button
              plain
              type="danger"
              size="small"
              class="action-btn-secondary"
              @click="doCancel(a)"
            >
              {{ isFreeFee(a.fee) ? '取消预约' : '取消并退款' }}
            </el-button>
          </template>

          <template v-else-if="a.status === 'IN_PROGRESS'">
            <el-button
              type="primary"
              size="small"
              class="action-btn-primary"
              :icon="ChatDotRound"
              @click="router.push('/patient/consultation/' + a.id)"
            >
              进入在线问诊
            </el-button>
          </template>

          <template v-else-if="a.status === 'COMPLETED'">
            <el-button
              type="primary"
              plain
              size="small"
              class="action-btn-primary"
              :icon="Document"
              @click="router.push('/patient/record/' + a.id)"
            >
              查看病历与处方
            </el-button>
          </template>

          <template v-else-if="a.status === 'CANCELLED'">
            <div class="cancelled-note">
              <span
                class="cancelled-title"
                :class="{ refunded: a.refundStatus === 'REFUNDED' }"
              >
                <el-icon v-if="a.refundStatus === 'REFUNDED'"><CircleCheck /></el-icon>
                {{ a.refundStatus === 'REFUNDED' ? '已取消 · 已退款' : '预约已取消' }}
              </span>
              <span class="cancelled-sub">
                {{ a.refundTime ? formatDateTime(a.refundTime) : '号源已释放' }}
              </span>
            </div>
          </template>
        </div>
      </article>
    </div>

    <!-- 空状态 -->
    <div v-else class="empty-box sm-surface-card">
      <el-empty :description="emptyDescription">
        <div class="empty-actions">
          <el-button v-if="hasActiveFilters" plain @click="handleReset">
            清空筛选条件
          </el-button>
          <el-button v-else-if="activeTab !== 'all'" plain @click="resetToAll">
            查看全部预约
          </el-button>
          <el-button type="primary" @click="router.push('/patient/departments')">
            去预约挂号
          </el-button>
        </div>
      </el-empty>
    </div>

    <!-- 分页 -->
    <div v-if="total > 0" class="pagination-wrap">
      <el-pagination
        v-model:current-page="currentPage"
        v-model:page-size="pageSize"
        :page-sizes="[8, 12, 20]"
        :total="total"
        background
        layout="total, sizes, prev, pager, next, jumper"
        @size-change="handlePageSizeChange"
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
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Plus,
  Search,
  RefreshRight,
  ChatDotRound,
  Document,
  Clock,
  CircleCheck,
  WarningFilled
} from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi, type PatientAppointmentQueryParams } from '@/api/patient'
import UserAvatar from '@/components/UserAvatar.vue'
import PaymentCashierDialog from '@/components/PaymentCashierDialog.vue'
import { subscribeNotifications } from '@/utils/notificationSocket'
import { formatFeeLabel, formatMoney, formatPayMethodLabel, isFreeFee } from '@/utils/payment'
import {
  formatMonthDay,
  formatPeriodLabel,
  formatWeekday,
  getLocalTodayStr,
  getPeriodTimeRange
} from '@/utils/scheduleCalendar'

interface DepartmentOption {
  id: number
  name: string
}

const router = useRouter()
const todayStr = getLocalTodayStr()

const activeTab = ref('all')
const departments = ref<DepartmentOption[]>([])
const filters = reactive<{
  doctorName: string
  deptId: number | undefined
  dateRange: [string, string] | null
}>({
  doctorName: '',
  deptId: undefined,
  dateRange: null
})

const list = ref<any[]>([])
const currentPage = ref(1)
const pageSize = ref(8)
const total = ref(0)
const loading = ref(false)
const nowMs = ref(Date.now())
const unpaidTimeoutMinutes = ref(15)
const cashierVisible = ref(false)
const cashierAppointment = ref<any | null>(null)

let latestRequestId = 0
let countdownTimer: number | null = null
let expiredRefreshTimer: number | null = null
const refreshedExpiredIds = new Set<number>()

function makeOffsetDate(offsetDays: number): Date {
  const d = new Date()
  d.setHours(0, 0, 0, 0)
  d.setDate(d.getDate() + offsetDays)
  return d
}

const dateShortcuts = [
  {
    text: '今天',
    value: () => {
      const today = makeOffsetDate(0)
      return [today, today]
    }
  },
  {
    text: '未来 7 天',
    value: () => [makeOffsetDate(0), makeOffsetDate(6)]
  },
  {
    text: '近 30 天',
    value: () => [makeOffsetDate(-29), makeOffsetDate(0)]
  }
]

const activeFilterCount = computed(() => {
  let count = 0
  if (filters.doctorName.trim()) count += 1
  if (filters.deptId !== undefined && filters.deptId !== null) count += 1
  if (Array.isArray(filters.dateRange) && filters.dateRange.length === 2) count += 1
  return count
})

const hasActiveFilters = computed(() => activeFilterCount.value > 0)

const emptyDescription = computed(() => {
  if (hasActiveFilters.value) return '未找到符合查询条件的预约单'
  if (activeTab.value !== 'all') return `暂无“${statusText(activeTab.value)}”状态的预约记录`
  return '暂无预约记录'
})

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

function ticketStatusClass(status?: string) {
  if (!status) return ''
  return `is-${String(status).toLowerCase()}`
}

function formatYear(dateStr?: string | null) {
  if (!dateStr) return ''
  return String(dateStr).slice(0, 4)
}

function isTodayDate(dateStr?: string | null) {
  return Boolean(dateStr && String(dateStr) === todayStr)
}

function formatDoctorName(name?: string | null) {
  if (!name) return '接诊医生'
  const trimmed = String(name).trim()
  return trimmed.endsWith('医生') ? trimmed : `${trimmed} 医生`
}

function formatDateTime(raw?: string | null) {
  if (!raw) return ''
  return String(raw).replace('T', ' ').slice(0, 16)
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

function buildQueryParams(): PatientAppointmentQueryParams {
  const params: PatientAppointmentQueryParams = {
    page: currentPage.value,
    size: pageSize.value
  }
  if (activeTab.value !== 'all') {
    params.status = activeTab.value
  }
  const doctorName = filters.doctorName.trim()
  if (doctorName) {
    params.doctorName = doctorName
  }
  if (filters.deptId !== undefined && filters.deptId !== null) {
    params.deptId = filters.deptId
  }
  if (Array.isArray(filters.dateRange) && filters.dateRange.length === 2) {
    params.startDate = filters.dateRange[0]
    params.endDate = filters.dateRange[1]
  }
  return params
}

async function load(silent = false) {
  const requestId = ++latestRequestId
  if (!silent) loading.value = true
  try {
    const r = await patientApi.getAppointments(buildQueryParams())
    if (requestId !== latestRequestId) return
    list.value = r.data?.records || []
    total.value = r.data?.total || 0
    nowMs.value = Date.now()
    syncCountdownTimer()
  } catch (e: any) {
    if (requestId !== latestRequestId) return
    if (!silent) showApiError(e, '预约列表加载失败')
  } finally {
    if (!silent && requestId === latestRequestId) loading.value = false
  }
}

function handleSearch() {
  currentPage.value = 1
  load()
}

function handleReset() {
  filters.doctorName = ''
  filters.deptId = undefined
  filters.dateRange = null
  currentPage.value = 1
  load()
}

function resetToAll() {
  activeTab.value = 'all'
  currentPage.value = 1
  load()
}

function onTabChange() {
  currentPage.value = 1
  load()
}

function handlePageSizeChange() {
  currentPage.value = 1
  load()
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

async function loadDepartments() {
  try {
    const res = await patientApi.getDepartments()
    departments.value = Array.isArray(res?.data) ? res.data : []
  } catch {
    departments.value = []
  }
}

onMounted(() => {
  loadAppointmentConfig()
  loadDepartments()
  load()
  unsubscribe = subscribeNotifications('PATIENT', evt => {
    if (
      evt.event === 'APPOINTMENT_CONFIRMED' ||
      evt.event === 'APPOINTMENT_COMPLETED' ||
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
  stopCountdownTimer()
  if (expiredRefreshTimer !== null) {
    clearTimeout(expiredRefreshTimer)
    expiredRefreshTimer = null
  }
})
</script>

<style scoped>
/* ---------- 顶部统一工具栏 ---------- */
.toolbar-card {
  padding: 6px 22px 18px;
  margin-bottom: 20px;
}

.toolbar-tabs-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  border-bottom: 1px solid var(--sm-border-light);
}

.appoint-tabs {
  flex: 1;
  min-width: 0;
}

.appoint-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.appoint-tabs :deep(.el-tabs__nav-wrap::after) {
  display: none;
}

.toolbar-summary {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  padding: 6px 0;
}

.filter-active-pill {
  font-size: 12px;
  font-weight: 600;
  color: var(--sm-primary);
  background: var(--sm-sky);
  border: 1px solid rgba(10, 79, 92, 0.16);
  padding: 2px 10px;
  border-radius: 999px;
}

.total-badge {
  font-size: 13px;
  color: var(--sm-text-muted);
  white-space: nowrap;
}

.total-badge strong {
  color: var(--sm-text);
  font-weight: 700;
  margin: 0 2px;
}

.toolbar-filter-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  padding-top: 16px;
}

.filter-doctor {
  width: 210px;
}

.filter-dept {
  width: 190px;
}

.filter-date {
  width: 286px !important;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

/* ---------- 骨架屏与空状态 ---------- */
.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.skeleton-card {
  padding: 22px 24px;
}

.empty-box {
  padding: 40px 24px;
}

.empty-actions {
  display: flex;
  justify-content: center;
  gap: 10px;
  flex-wrap: wrap;
}

/* ---------- 横向通栏就医票据列表 ---------- */
.appoint-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.ticket-card {
  position: relative;
  display: flex;
  align-items: stretch;
  overflow: hidden;
  padding: 0;
}

.ticket-card::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  background: var(--sm-primary);
}

.ticket-card.is-unpaid::before {
  background: var(--sm-warning);
}

.ticket-card.is-in_progress::before {
  background: var(--sm-accent);
}

.ticket-card.is-completed::before {
  background: var(--sm-success);
}

.ticket-card.is-cancelled::before {
  background: #cbd5e1;
}

.ticket-card:hover {
  box-shadow: var(--sm-shadow);
  border-color: rgba(10, 79, 92, 0.24);
}

.ticket-card.is-cancelled {
  background: #fcfdfe;
}

/* 左侧票根区 */
.ticket-date-stub {
  width: 158px;
  flex-shrink: 0;
  padding: 18px 18px 18px 22px;
  background: linear-gradient(180deg, #f3fafc 0%, #f8fbfc 100%);
  border-right: 1px dashed var(--sm-border);
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 6px;
}

.ticket-card.is-unpaid .ticket-date-stub {
  background: linear-gradient(180deg, #fffdf5 0%, #fffbeb 100%);
}

.ticket-card.is-cancelled .ticket-date-stub {
  background: #f8fafc;
}

.stub-year-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: var(--sm-text-muted);
  font-family: var(--sm-font-mono);
}

.stub-weekday {
  font-family: var(--sm-font-body);
  color: var(--sm-text-secondary);
  font-weight: 500;
}

.today-pill {
  font-family: var(--sm-font-body);
  font-size: 11px;
  font-weight: 600;
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--sm-primary);
  color: #fff;
}

.stub-month-day {
  font-size: 20px;
  font-weight: 700;
  color: var(--sm-text);
  line-height: 1.2;
  letter-spacing: -0.3px;
}

.ticket-card.is-cancelled .stub-month-day {
  color: var(--sm-text-secondary);
}

.stub-period-wrap {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 2px;
}

.stub-period {
  font-size: 12px;
  font-weight: 600;
  padding: 1px 8px;
  border-radius: 6px;
  background: #fff;
  color: var(--sm-primary);
  border: 1px solid rgba(10, 79, 92, 0.16);
}

.ticket-card.is-cancelled .stub-period {
  color: var(--sm-text-muted);
  border-color: var(--sm-border);
}

.stub-period-range {
  font-size: 11px;
  color: var(--sm-text-muted);
  font-family: var(--sm-font-mono);
  white-space: nowrap;
}

/* 中间主体信息区 */
.ticket-main {
  flex: 1;
  min-width: 0;
  padding: 18px 22px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 11px;
}

.ticket-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
}

.doc-block {
  display: flex;
  align-items: center;
  gap: 13px;
  min-width: 0;
}

.doc-avatar {
  background: var(--sm-sky);
  color: var(--sm-primary);
  font-size: 17px;
  font-weight: 700;
  flex-shrink: 0;
}

.doc-info {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.doc-name-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.doc-name {
  font-size: 16px;
  font-weight: 700;
  color: var(--sm-text);
  line-height: 1.25;
}

.doc-title-tag {
  font-size: 12px;
  font-weight: 500;
  padding: 1px 8px;
  border-radius: 6px;
  color: var(--sm-text-secondary);
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
}

.dept-chip {
  font-size: 12px;
  font-weight: 500;
  padding: 2px 10px;
  border-radius: 999px;
  background: var(--sm-sky);
  color: var(--sm-primary);
}

.order-sub-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12.5px;
  color: var(--sm-text-muted);
}

.order-no {
  font-family: var(--sm-font-mono);
  color: var(--sm-text-secondary);
  font-weight: 500;
}

.sub-dot {
  color: var(--sm-border);
}

.fee-tag {
  font-size: 12.5px;
  font-weight: 700;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid rgba(245, 158, 11, 0.28);
  padding: 1px 8px;
  border-radius: 999px;
  font-family: var(--sm-font-mono, monospace);
}

.fee-tag.free {
  color: #047857;
  background: #ecfdf5;
  border-color: rgba(16, 185, 129, 0.28);
}

.ticket-status-wrap {
  flex-shrink: 0;
}

/* 倒计时横条 */
.countdown-banner {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 7px 11px;
  border-radius: 8px;
  font-size: 12.5px;
  line-height: 1.4;
}

.countdown-banner strong {
  font-family: var(--sm-font-mono);
  font-weight: 700;
}

.countdown-banner.is-normal {
  background: #fffbeb;
  color: #b45309;
  border: 1px solid rgba(245, 158, 11, 0.25);
}

.countdown-banner.is-urgent {
  background: #fef2f2;
  color: #dc2626;
  border: 1px solid rgba(239, 68, 68, 0.25);
}

.countdown-banner.is-expired {
  background: #f1f5f9;
  color: #64748b;
  border: 1px solid #e2e8f0;
}

/* 紧凑单行财务与时间摘要条 */
.ticket-meta-strip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 18px;
  padding: 7px 12px;
  border-radius: 8px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  font-size: 12px;
  line-height: 1.45;
}

.meta-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.meta-label {
  color: var(--sm-text-muted);
  white-space: nowrap;
}

.meta-val {
  color: var(--sm-text-secondary);
  font-weight: 500;
}

.meta-val.mono {
  font-family: var(--sm-font-mono, monospace);
  font-size: 11.5px;
  color: var(--sm-text);
  word-break: break-all;
}

.meta-refund-pill {
  display: inline-flex;
  align-items: center;
  color: #047857;
  font-weight: 600;
}

.meta-refund-time {
  font-weight: 400;
  color: var(--sm-text-muted);
  margin-left: 2px;
}

/* 右侧固定操作区 */
.ticket-actions {
  width: 184px;
  flex-shrink: 0;
  padding: 18px 20px;
  border-left: 1px solid var(--sm-border-light);
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: stretch;
  gap: 9px;
  background: rgba(248, 251, 252, 0.5);
}

.ticket-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.action-btn-primary,
.action-btn-secondary {
  width: 100%;
}

.action-status-hint {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--sm-primary);
  padding: 4px 8px;
  border-radius: 8px;
  background: var(--sm-sky);
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--sm-accent-deep);
}

.cancelled-note {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 4px;
}

.cancelled-title {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text-muted);
}

.cancelled-title.refunded {
  color: #047857;
}

.cancelled-sub {
  font-size: 11.5px;
  color: var(--sm-text-muted);
  font-family: var(--sm-font-mono);
}

.cancel-reason-banner {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 11px;
  border-radius: 8px;
  background: #fffbeb;
  border: 1px solid rgba(217, 119, 6, 0.25);
  color: #b45309;
  font-size: 12.5px;
  line-height: 1.4;
}

/* ---------- 分页 ---------- */
.pagination-wrap {
  display: flex;
  justify-content: center;
  margin-top: 26px;
}

/* ---------- 响应式适配 ---------- */
@media (max-width: 960px) {
  .filter-doctor,
  .filter-dept,
  .filter-date {
    flex: 1 1 200px;
    width: auto !important;
  }

  .filter-actions {
    margin-left: 0;
  }
}

@media (max-width: 820px) {
  .ticket-card {
    flex-direction: column;
  }

  .ticket-card::before {
    width: auto;
    height: 4px;
    right: 0;
    bottom: auto;
  }

  .ticket-date-stub {
    width: 100%;
    padding: 14px 18px 12px;
    border-right: none;
    border-bottom: 1px dashed var(--sm-border);
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 8px;
  }

  .stub-year-row {
    gap: 8px;
  }

  .stub-month-day {
    font-size: 17px;
  }

  .ticket-main {
    padding: 16px 18px;
  }

  .ticket-actions {
    width: 100%;
    border-left: none;
    border-top: 1px solid var(--sm-border-light);
    flex-direction: row;
    flex-wrap: wrap;
    justify-content: flex-end;
    align-items: center;
    padding: 12px 18px;
  }

  .action-btn-primary,
  .action-btn-secondary {
    width: auto;
  }

  .cancelled-note {
    flex-direction: row;
    width: 100%;
    justify-content: space-between;
  }
}
</style>
