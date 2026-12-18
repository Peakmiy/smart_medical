<template>
  <div class="records-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>就诊记录</h1>
        <p>查阅您的历史在线问诊、临床诊断、电子病历与处方单</p>
      </div>
      <el-button plain :icon="Calendar" @click="router.push('/patient/appointments')">
        查看我的预约
      </el-button>
    </div>

    <!-- 统一状态切换 + 多条件查询工具栏 -->
    <div class="toolbar-card sm-surface-card">
      <div class="toolbar-tabs-row">
        <el-tabs v-model="activeTab" class="record-tabs" @tab-change="onTabChange">
          <el-tab-pane label="全部" name="all" />
          <el-tab-pane label="问诊中" name="IN_PROGRESS" />
          <el-tab-pane label="已完成" name="COMPLETED" />
        </el-tabs>

        <div class="toolbar-summary">
          <span v-if="hasActiveFilters" class="filter-active-pill">
            已启用 {{ activeFilterCount }} 项筛选
          </span>
          <span class="total-badge">共 <strong>{{ total }}</strong> 条记录</span>
        </div>
      </div>

      <div class="toolbar-filter-row">
        <el-input
          v-model="filters.keyword"
          placeholder="搜索医生姓名、临床诊断或主诉"
          clearable
          :prefix-icon="Search"
          class="filter-item filter-keyword"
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

    <!-- 横向通栏就医档案列表 -->
    <div v-else-if="records.length" class="records-list">
      <article
        v-for="r in records"
        :key="r.id"
        class="dossier-card sm-surface-card"
        :class="recordStatusClass(r.status)"
      >
        <!-- 左侧：就诊日期与时段票根 -->
        <div class="record-date-stub">
          <div class="stub-year-row">
            <span>{{ formatYear(resolveVisitDate(r)) }}</span>
            <span v-if="isTodayDate(resolveVisitDate(r))" class="today-pill">今天</span>
            <span v-else class="stub-weekday">{{ formatWeekday(resolveVisitDate(r)) }}</span>
          </div>
          <div class="stub-month-day">{{ formatMonthDay(resolveVisitDate(r)) }}</div>
          <div class="stub-period-wrap">
            <template v-if="r.appointmentPeriod">
              <span class="stub-period">{{ formatPeriodLabel(r.appointmentPeriod) }}</span>
              <span class="stub-period-range">{{ getPeriodTimeRange(r.appointmentPeriod) }}</span>
            </template>
            <span v-else class="stub-time-fallback">
              <el-icon><Clock /></el-icon>
              <span>{{ formatClockTime(r.startTime || r.createTime) }}</span>
            </span>
          </div>
        </div>

        <!-- 中间：医生、科室、问诊元信息与临床病历摘要 -->
        <div class="record-main">
          <div class="record-header">
            <div class="doc-block">
              <UserAvatar
                :src="r.doctorAvatar"
                :text="(r.doctorName || '医').charAt(0)"
                :size="44"
                shape="rounded"
                :radius="12"
                class="doc-avatar"
              />
              <div class="doc-info">
                <div class="doc-name-line">
                  <span class="doc-name">{{ formatDoctorName(r.doctorName) }}</span>
                  <span v-if="r.doctorTitle" class="doc-title-tag">{{ r.doctorTitle }}</span>
                  <span v-if="r.departmentName" class="dept-chip">{{ r.departmentName }}</span>
                </div>
                <div class="record-sub-line">
                  <span class="order-no">在线问诊 #{{ r.id }}</span>
                  <span class="sub-dot">·</span>
                  <span class="order-no">预约 #{{ r.appointmentId }}</span>
                  <span class="sub-dot">·</span>
                  <span class="visit-time-text">接诊 {{ formatTime(r.startTime || r.createTime) }}</span>
                </div>
              </div>
            </div>

            <div class="record-badges">
              <span v-if="r.hasMedicalRecord" class="dossier-pill is-ready">已建病历</span>
              <span v-else class="dossier-pill is-pending">待开具病历</span>
              <span v-if="(r.prescriptionCount ?? 0) > 0" class="rx-pill">
                含 {{ r.prescriptionCount }} 项处方
              </span>
              <span
                v-if="(r.prescriptionCount ?? 0) > 0 && r.prescriptionOrderStatus"
                class="rx-order-pill"
                :class="`is-${String(r.prescriptionOrderStatus).toLowerCase()}`"
              >
                {{ rxOrderStatusLabel(r.prescriptionOrderStatus) }}
              </span>
              <span class="sm-badge" :class="statusClass(r.status)">
                {{ statusLabel(r.status) }}
              </span>
            </div>
          </div>

          <!-- 临床诊断与主诉摘要条 -->
          <div class="clinical-summary-strip" :class="{ 'is-empty': !r.hasMedicalRecord }">
            <template v-if="r.hasMedicalRecord">
              <div class="summary-item is-diagnosis" :title="r.diagnosis || '待明确'">
                <span class="summary-label">临床诊断</span>
                <span class="summary-val">{{ r.diagnosis || '待明确' }}</span>
              </div>
              <div v-if="r.chiefComplaint" class="summary-item is-complaint" :title="r.chiefComplaint">
                <span class="summary-label">主诉</span>
                <span class="summary-val">{{ r.chiefComplaint }}</span>
              </div>
            </template>
            <template v-else>
              <el-icon class="summary-empty-icon"><Document /></el-icon>
              <span class="summary-empty-text">
                {{ r.status === 'IN_PROGRESS' ? '问诊进行中，医生提交病历与处方后将自动同步至此' : '本次问诊暂未归档电子病历记录' }}
              </span>
            </template>
          </div>
        </div>

        <!-- 右侧：固定操作区（仅按钮操作，避免误触） -->
        <div class="record-actions">
          <template v-if="r.status === 'IN_PROGRESS'">
            <el-button
              type="primary"
              size="small"
              class="action-btn"
              :icon="ChatDotRound"
              @click="router.push('/patient/consultation/' + r.appointmentId)"
            >
              继续问诊
            </el-button>
            <el-button
              v-if="r.hasMedicalRecord"
              type="primary"
              plain
              size="small"
              class="action-btn"
              :icon="Document"
              @click="router.push('/patient/record/' + r.appointmentId)"
            >
              查看病历与处方
            </el-button>
            <div v-else class="action-status-hint">
              <span class="status-dot" />
              <span>待医生开具病历</span>
            </div>
          </template>

          <template v-else>
            <el-button
              type="primary"
              size="small"
              class="action-btn"
              :icon="Document"
              @click="router.push('/patient/record/' + r.appointmentId)"
            >
              {{ r.hasMedicalRecord ? '查看病历与处方' : '查看病历详情' }}
            </el-button>
            <el-button
              plain
              size="small"
              class="action-btn"
              :icon="ChatLineRound"
              @click="router.push('/patient/consultation/' + r.appointmentId)"
            >
              回看问诊对话
            </el-button>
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
            查看全部记录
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
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import {
  Calendar,
  Search,
  RefreshRight,
  Document,
  Clock,
  ChatDotRound,
  ChatLineRound
} from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi, type PatientConsultationQueryParams } from '@/api/patient'
import UserAvatar from '@/components/UserAvatar.vue'
import { subscribeNotifications } from '@/utils/notificationSocket'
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
  keyword: string
  deptId: number | undefined
  dateRange: [string, string] | null
}>({
  keyword: '',
  deptId: undefined,
  dateRange: null
})

const records = ref<any[]>([])
const currentPage = ref(1)
const pageSize = ref(8)
const total = ref(0)
const loading = ref(false)
let latestRequestId = 0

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
    text: '近 7 天',
    value: () => [makeOffsetDate(-6), makeOffsetDate(0)]
  },
  {
    text: '近 30 天',
    value: () => [makeOffsetDate(-29), makeOffsetDate(0)]
  }
]

const activeFilterCount = computed(() => {
  let count = 0
  if (filters.keyword.trim()) count += 1
  if (filters.deptId !== undefined && filters.deptId !== null) count += 1
  if (Array.isArray(filters.dateRange) && filters.dateRange.length === 2) count += 1
  return count
})

const hasActiveFilters = computed(() => activeFilterCount.value > 0)

const emptyDescription = computed(() => {
  if (hasActiveFilters.value) return '未找到符合查询条件的就诊记录'
  if (activeTab.value !== 'all') return `暂无“${statusLabel(activeTab.value)}”状态的就诊记录`
  return '暂无就诊与病历记录'
})

function statusLabel(status?: string) {
  if (status === 'COMPLETED') return '已完成'
  if (status === 'IN_PROGRESS') return '问诊中'
  return status || '已归档'
}

function statusClass(status?: string) {
  if (status === 'COMPLETED') return 'sm-badge-success'
  if (status === 'IN_PROGRESS') return 'sm-badge-primary'
  return 'sm-badge-muted'
}

function rxOrderStatusLabel(status?: string) {
  if (status === 'DISPENSED') return '已发药'
  if (status === 'PAID') return '待取药'
  return '处方待缴费'
}

function recordStatusClass(status?: string) {
  if (!status) return ''
  return `is-${String(status).toLowerCase()}`
}

function formatDoctorName(name?: string | null) {
  if (!name) return '接诊医生'
  const trimmed = String(name).trim()
  return trimmed.endsWith('医生') ? trimmed : `${trimmed} 医生`
}

function resolveVisitDate(r: any): string {
  if (r?.appointmentDate) return String(r.appointmentDate).slice(0, 10)
  const raw = r?.startTime || r?.createTime
  if (!raw) return ''
  return String(raw).replace('T', ' ').slice(0, 10)
}

function formatYear(dateStr?: string | null) {
  if (!dateStr) return ''
  return String(dateStr).slice(0, 4)
}

function isTodayDate(dateStr?: string | null) {
  return Boolean(dateStr && String(dateStr) === todayStr)
}

function formatTime(t: any) {
  if (!t) return '-'
  if (typeof t === 'string') return t.replace('T', ' ').substring(0, 16)
  return new Date(t).toLocaleString('zh-CN')
}

function formatClockTime(t: any) {
  if (!t) return '--:--'
  if (typeof t === 'string') {
    const normalized = t.replace('T', ' ')
    return normalized.length >= 16 ? normalized.slice(11, 16) : normalized
  }
  return new Date(t).toTimeString().slice(0, 5)
}

function buildQueryParams(): PatientConsultationQueryParams {
  const params: PatientConsultationQueryParams = {
    page: currentPage.value,
    size: pageSize.value
  }
  if (activeTab.value !== 'all') {
    params.status = activeTab.value
  }
  const keyword = filters.keyword.trim()
  if (keyword) {
    params.keyword = keyword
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
    const r = await patientApi.getConsultations(buildQueryParams())
    if (requestId !== latestRequestId) return
    records.value = r.data?.records || []
    total.value = r.data?.total || 0
  } catch (e: any) {
    if (requestId !== latestRequestId) return
    if (!silent) showApiError(e, '就诊记录加载失败')
  } finally {
    if (!silent && requestId === latestRequestId) loading.value = false
  }
}

function handleSearch() {
  currentPage.value = 1
  load()
}

function handleReset() {
  filters.keyword = ''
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

async function loadDepartments() {
  try {
    const res = await patientApi.getDepartments()
    departments.value = Array.isArray(res?.data) ? res.data : []
  } catch {
    departments.value = []
  }
}

let unsubscribe: (() => void) | null = null
const handleVisibilityChange = () => {
  if (!document.hidden) load(true)
}

onMounted(() => {
  loadDepartments()
  load()
  unsubscribe = subscribeNotifications('PATIENT', evt => {
    if (
      evt.event === 'APPOINTMENT_CONFIRMED' ||
      evt.event === 'APPOINTMENT_COMPLETED' ||
      evt.event === 'PRESCRIPTION_DISPENSED'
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

.record-tabs {
  flex: 1;
  min-width: 0;
}

.record-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.record-tabs :deep(.el-tabs__nav-wrap::after) {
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

.filter-keyword {
  width: 248px;
}

.filter-dept {
  width: 184px;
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

/* ---------- 横向通栏就医档案列表 ---------- */
.records-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.dossier-card {
  position: relative;
  display: flex;
  align-items: stretch;
  overflow: hidden;
  padding: 0;
}

.dossier-card::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  background: var(--sm-primary);
}

.dossier-card.is-in_progress::before {
  background: var(--sm-accent);
}

.dossier-card.is-completed::before {
  background: var(--sm-success);
}

.dossier-card:hover {
  box-shadow: var(--sm-shadow);
  border-color: rgba(10, 79, 92, 0.24);
}

/* 左侧就诊日期票根 */
.record-date-stub {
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

.dossier-card.is-in_progress .record-date-stub {
  background: linear-gradient(180deg, #edfcf8 0%, #f5fdfb 100%);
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

.stub-period-range {
  font-size: 11px;
  color: var(--sm-text-muted);
  font-family: var(--sm-font-mono);
  white-space: nowrap;
}

.stub-time-fallback {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--sm-text-secondary);
  font-family: var(--sm-font-mono);
}

/* 中间主体信息区 */
.record-main {
  flex: 1;
  min-width: 0;
  padding: 18px 22px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 11px;
}

.record-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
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

.record-sub-line {
  display: flex;
  align-items: center;
  gap: 7px;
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

.visit-time-text {
  color: var(--sm-text-muted);
}

.record-badges {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
  flex-shrink: 0;
}

.dossier-pill {
  font-size: 12px;
  font-weight: 500;
  padding: 3px 9px;
  border-radius: 999px;
  line-height: 1.2;
}

.dossier-pill.is-ready {
  color: var(--sm-primary);
  background: var(--sm-sky);
  border: 1px solid rgba(10, 79, 92, 0.16);
}

.dossier-pill.is-pending {
  color: var(--sm-text-muted);
  background: #f8fafc;
  border: 1px solid var(--sm-border);
}

.rx-pill {
  font-size: 12px;
  font-weight: 600;
  padding: 3px 9px;
  border-radius: 999px;
  line-height: 1.2;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid rgba(245, 158, 11, 0.28);
}

.rx-order-pill {
  font-size: 12px;
  font-weight: 600;
  padding: 3px 9px;
  border-radius: 999px;
  line-height: 1.2;
}

.rx-order-pill.is-unpaid {
  color: #c2410c;
  background: #fff7ed;
  border: 1px solid rgba(234, 88, 12, 0.25);
}

.rx-order-pill.is-paid {
  color: #0f766e;
  background: #f0fdfa;
  border: 1px solid rgba(13, 148, 136, 0.28);
}

.rx-order-pill.is-dispensed {
  color: #047857;
  background: #ecfdf5;
  border: 1px solid rgba(16, 185, 129, 0.28);
}

/* 临床摘要条 */
.clinical-summary-strip {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 18px;
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  font-size: 12.5px;
  line-height: 1.45;
}

.clinical-summary-strip.is-empty {
  gap: 7px;
  color: var(--sm-text-muted);
}

.summary-item {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  min-width: 0;
  max-width: 100%;
}

.summary-label {
  font-size: 12px;
  color: var(--sm-text-muted);
  white-space: nowrap;
  flex-shrink: 0;
}

.summary-val {
  color: var(--sm-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 340px;
}

.summary-item.is-diagnosis .summary-label {
  color: var(--sm-primary);
  font-weight: 600;
}

.summary-item.is-diagnosis .summary-val {
  color: var(--sm-text);
  font-weight: 600;
}

.summary-empty-icon {
  color: var(--sm-slate-light);
  font-size: 14px;
  flex-shrink: 0;
}

.summary-empty-text {
  font-size: 12px;
  color: var(--sm-text-muted);
}

/* 右侧固定操作区 */
.record-actions {
  width: 188px;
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

.record-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.action-btn {
  width: 100%;
}

.action-status-hint {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--sm-text-secondary);
  padding: 5px 8px;
  border-radius: 8px;
  background: #f1f5f9;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--sm-accent-deep);
}

/* ---------- 分页 ---------- */
.pagination-wrap {
  display: flex;
  justify-content: center;
  margin-top: 26px;
}

/* ---------- 响应式适配 ---------- */
@media (max-width: 960px) {
  .filter-keyword,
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
  .dossier-card {
    flex-direction: column;
  }

  .dossier-card::before {
    width: auto;
    height: 4px;
    right: 0;
    bottom: auto;
  }

  .record-date-stub {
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

  .record-main {
    padding: 16px 18px;
  }

  .summary-val {
    max-width: 240px;
  }

  .record-actions {
    width: 100%;
    border-left: none;
    border-top: 1px solid var(--sm-border-light);
    flex-direction: row;
    flex-wrap: wrap;
    justify-content: flex-end;
    align-items: center;
    padding: 12px 18px;
  }

  .action-btn {
    width: auto;
  }
}
</style>
