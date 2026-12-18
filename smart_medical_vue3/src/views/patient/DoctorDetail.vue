<template>
  <div class="doctor-detail-page sm-fade-up">
    <div v-if="loading" class="skeleton-box sm-surface-card">
      <el-skeleton :rows="7" animated />
    </div>

    <div v-else-if="doctor" class="detail-stack">
      <!-- 顶部：紧凑医生档案横卡 -->
      <section class="doctor-hero-card sm-surface-card">
        <div class="hero-main">
          <div class="hero-identity">
            <UserAvatar
              :src="doctor.avatar"
              :text="(doctor.name || '医').charAt(0)"
              :size="64"
              shape="rounded"
              :radius="18"
              class="hero-avatar"
            />
            <div class="hero-meta">
              <div class="hero-name-row">
                <h1 class="hero-name">{{ doctor.name }}</h1>
                <span v-if="doctor.title" class="sm-badge sm-badge-primary">{{ doctor.title }}</span>
                <span class="dept-pill">{{ departmentName }}</span>
                <span class="hero-fee-pill" :class="{ free: isFreeFee(doctorFee) }">
                  {{ isFreeFee(doctorFee) ? '免费义诊' : `挂号费 ${formatMoney(doctorFee)}` }}
                </span>
              </div>
              <p class="hero-sub">
                支持查看未来 4 个月出诊安排，点击日历日期选择上午或下午时段预约挂号
              </p>
            </div>
          </div>

          <div class="hero-stats">
            <div class="stat-pill">
              <span class="stat-val" :class="{ accent: monthSummary.availableDays > 0 }">
                {{ monthSummary.availableDays }}
              </span>
              <span class="stat-lbl">{{ formatMonthShort(activeMonth) }}可约天数</span>
            </div>
            <div class="stat-divider" />
            <div class="stat-pill">
              <span class="stat-val" :class="{ accent: monthSummary.totalRemaining > 0 }">
                {{ monthSummary.totalRemaining }}
              </span>
              <span class="stat-lbl">当前月余号</span>
            </div>
            <template v-if="doctorActiveAppointments.length > 0">
              <div class="stat-divider" />
              <button
                type="button"
                class="stat-pill is-clickable"
                @click="router.push('/patient/appointments')"
              >
                <span class="stat-val booked">{{ doctorActiveAppointments.length }}</span>
                <span class="stat-lbl">已预约时段 →</span>
              </button>
            </template>
          </div>
        </div>

        <div class="hero-bio" :class="{ expanded: bioExpanded }">
          <div class="bio-grid">
            <div class="bio-item">
              <span class="bio-label">擅长领域</span>
              <p class="bio-text" :class="{ clamped: !bioExpanded }">
                {{ doctor.specialty || '暂无擅长领域说明' }}
              </p>
            </div>
            <div class="bio-item">
              <span class="bio-label">个人简介</span>
              <p class="bio-text" :class="{ clamped: !bioExpanded }">
                {{ doctor.intro || '暂无个人简介' }}
              </p>
            </div>
          </div>
          <button
            v-if="hasLongBio"
            type="button"
            class="bio-toggle"
            @click="bioExpanded = !bioExpanded"
          >
            <span>{{ bioExpanded ? '收起简介' : '展开完整简介' }}</span>
            <el-icon><ArrowUp v-if="bioExpanded" /><ArrowDown v-else /></el-icon>
          </button>
        </div>
      </section>

      <!-- 主工作台：左月历 + 右选中日时段面板 -->
      <div class="booking-workspace">
        <!-- 左栏：月历视图 -->
        <section class="calendar-panel sm-surface-card">
          <div class="calendar-toolbar">
            <div class="month-nav">
              <el-button
                class="month-arrow"
                circle
                size="small"
                :disabled="!canPrevMonth || schedulesLoading"
                aria-label="上个月"
                @click="stepMonth(-1)"
              >
                <el-icon><ArrowLeft /></el-icon>
              </el-button>
              <div class="month-title-wrap">
                <h2 class="month-title">{{ formatMonthTitle(activeMonth) }}</h2>
                <span class="month-window-hint">可查至 {{ formatMonthTitle(maxMonth) }}</span>
              </div>
              <el-button
                class="month-arrow"
                circle
                size="small"
                :disabled="!canNextMonth || schedulesLoading"
                aria-label="下个月"
                @click="stepMonth(1)"
              >
                <el-icon><ArrowRight /></el-icon>
              </el-button>
            </div>

            <div class="toolbar-controls">
              <label class="filter-toggle">
                <el-switch v-model="onlyAvailable" size="small" />
                <span>仅看有号</span>
              </label>
              <el-button
                size="small"
                plain
                type="primary"
                :loading="locatingNearest"
                @click="locateNearestAvailable(false)"
              >
                <el-icon><Aim /></el-icon>
                <span>定位最近可约</span>
              </el-button>
            </div>
          </div>

          <div class="calendar-legend">
            <div class="legend-items">
              <span class="legend-item"><i class="dot dot-available" />有号</span>
              <span class="legend-item"><i class="dot dot-full" />约满</span>
              <span class="legend-item"><i class="dot dot-stopped" />停诊</span>
              <span class="legend-item"><span class="legend-booked-tag">已约</span>本人已预约</span>
            </div>
            <span class="legend-summary">
              共 {{ monthSummary.scheduledDays }} 天出诊
            </span>
          </div>

          <div v-loading="schedulesLoading" class="calendar-body">
            <div class="weekday-row">
              <div
                v-for="(w, idx) in WEEKDAY_HEADERS"
                :key="w"
                class="weekday-cell"
                :class="{ weekend: idx >= 5 }"
              >
                周{{ w }}
              </div>
            </div>

            <div class="days-grid">
              <button
                v-for="cell in calendarCells"
                :key="cell.dateStr"
                type="button"
                class="day-cell"
                :class="getCellClasses(cell)"
                :disabled="!isCellClickable(cell)"
                @click="selectDay(cell)"
              >
                <div class="cell-top">
                  <span class="day-num">
                    {{ cell.dayNumber }}
                    <em v-if="cell.inCurrentMonth && cell.isToday" class="today-tag">今</em>
                  </span>
                  <span
                    v-if="cell.inCurrentMonth && !cell.isPast && cell.bookedAppointments.length > 0"
                    class="cell-booked-pill"
                  >
                    已约
                  </span>
                </div>

                <div class="cell-bottom">
                  <template v-if="!cell.inCurrentMonth" />
                  <template v-else-if="cell.isPast">
                    <span v-if="cell.schedules.length > 0" class="cell-status is-past">已过</span>
                  </template>
                  <template v-else-if="cell.status === 'available'">
                    <span
                      class="cell-status is-available"
                      :class="{ scarce: cell.totalRemaining <= 5 }"
                    >
                      余 {{ cell.totalRemaining }}
                    </span>
                  </template>
                  <template v-else-if="cell.status === 'full'">
                    <span class="cell-status is-full">约满</span>
                  </template>
                  <template v-else-if="cell.status === 'stopped'">
                    <span class="cell-status is-stopped">停诊</span>
                  </template>
                </div>
              </button>
            </div>
          </div>

          <div v-if="!schedulesLoading && monthSummary.availableDays === 0" class="month-empty-bar">
            <div class="empty-bar-text">
              <el-icon><InfoFilled /></el-icon>
              <span>{{ formatMonthTitle(activeMonth) }}暂无剩余可约号源</span>
            </div>
            <div class="empty-bar-actions">
              <el-button
                v-if="canNextMonth"
                size="small"
                type="primary"
                plain
                @click="stepMonth(1)"
              >
                查看下月排班
              </el-button>
              <el-button
                size="small"
                link
                type="primary"
                :loading="locatingNearest"
                @click="locateNearestAvailable(false)"
              >
                查找最近可约
              </el-button>
            </div>
          </div>
        </section>

        <!-- 右栏：选中日期时段面板 -->
        <aside class="slots-panel sm-surface-card">
          <div class="slots-header">
            <div v-if="selectedCell" class="selected-date-head">
              <div class="selected-date-line">
                <h3>{{ formatMonthDay(selectedCell.dateStr) }}</h3>
                <span class="selected-week">{{ formatWeekday(selectedCell.dateStr) }}</span>
                <span v-if="selectedCell.isToday" class="relative-tag today">今天</span>
                <span v-else-if="selectedCell.isTomorrow" class="relative-tag tomorrow">明天</span>
              </div>
              <p class="selected-date-full">{{ selectedCell.dateStr }}</p>
            </div>
            <div v-else class="selected-date-head">
              <h3>出诊时段</h3>
              <p class="selected-date-full">请在左侧选择有排班的日期</p>
            </div>

            <span
              v-if="selectedCell && selectedCell.status === 'available'"
              class="sm-badge sm-badge-success"
            >
              余号 {{ selectedCell.totalRemaining }}
            </span>
            <span
              v-else-if="selectedCell && selectedCell.status === 'full'"
              class="sm-badge sm-badge-warning"
            >
              当日已满
            </span>
            <span
              v-else-if="selectedCell && selectedCell.status === 'stopped'"
              class="sm-badge sm-badge-danger"
            >
              当日停诊
            </span>
          </div>

          <div v-loading="schedulesLoading" class="slots-content">
            <template v-if="selectedCell && visibleSelectedSlots.length > 0">
              <div class="slot-list">
                <div
                  v-for="slot in visibleSelectedSlots"
                  :key="slot.id"
                  class="slot-card"
                  :class="getSlotCardClass(slot)"
                >
                  <div class="slot-head">
                    <div class="slot-period-info">
                      <div class="period-icon-box" :class="getPeriodKey(slot.period)">
                        <el-icon>
                          <Sunny v-if="getPeriodKey(slot.period) === 'am'" />
                          <Clock v-else />
                        </el-icon>
                      </div>
                      <div>
                        <div class="period-title">{{ formatPeriodLabel(slot.period) }}门诊</div>
                        <div class="period-range">{{ getPeriodTimeRange(slot.period) }}</div>
                      </div>
                    </div>

                    <span
                      v-if="getBookedAppointment(slot)"
                      class="sm-badge"
                      :class="appointmentStatusBadge(getBookedAppointment(slot)!.status)"
                    >
                      已约 · {{ appointmentStatusText(getBookedAppointment(slot)!.status) }}
                    </span>
                    <span
                      v-else-if="isSlotBookable(slot)"
                      class="slot-remain-pill"
                      :class="{ scarce: getRemainingSlots(slot) <= 3 }"
                    >
                      {{ getRemainingSlots(slot) <= 3 ? `仅剩 ${getRemainingSlots(slot)} 号` : `余号 ${getRemainingSlots(slot)}` }}
                    </span>
                    <span v-else class="sm-badge sm-badge-muted">
                      {{ getUnavailableReason(slot, todayStr) }}
                    </span>
                  </div>

                  <div v-if="Number(slot.status) !== 0" class="slot-capacity">
                    <div class="capacity-meta">
                      <span>已预约 {{ slot.reservedCount }} / {{ slot.maxPatients }}</span>
                      <span>{{ slotPercent(slot) }}%</span>
                    </div>
                    <el-progress
                      :percentage="slotPercent(slot)"
                      :show-text="false"
                      :stroke-width="5"
                      :color="getProgressColor(slot)"
                    />
                  </div>
                  <div v-else class="slot-stopped-note">
                    该时段医生临时停诊，暂不开放挂号
                  </div>

                  <div class="slot-actions">
                    <template v-if="getBookedAppointment(slot)">
                      <span class="booked-order-hint">
                        预约单 #{{ getBookedAppointment(slot)!.id }}
                      </span>
                      <div class="booked-btn-group">
                        <el-button
                          v-if="getBookedAppointment(slot)!.status === 'UNPAID'"
                          type="primary"
                          size="small"
                          @click="openPayForExisting(slot, getBookedAppointment(slot)!)"
                        >
                          立即支付
                        </el-button>
                        <el-button
                          v-else-if="getBookedAppointment(slot)!.status === 'IN_PROGRESS'"
                          type="primary"
                          size="small"
                          @click="router.push(`/patient/consultation/${getBookedAppointment(slot)!.id}`)"
                        >
                          进入问诊
                        </el-button>
                        <el-button
                          v-else-if="getBookedAppointment(slot)!.status === 'COMPLETED'"
                          type="primary"
                          plain
                          size="small"
                          @click="router.push(`/patient/record/${getBookedAppointment(slot)!.id}`)"
                        >
                          查看病历
                        </el-button>
                        <el-button
                          size="small"
                          plain
                          @click="router.push('/patient/appointments')"
                        >
                          查看预约
                        </el-button>
                      </div>
                    </template>

                    <template v-else-if="isSlotBookable(slot)">
                      <span class="book-hint">点击确认后锁定号源</span>
                      <el-button type="primary" size="small" @click="openConfirm(slot)">
                        预约该时段
                      </el-button>
                    </template>

                    <template v-else>
                      <span class="unavail-hint">当前不可预约</span>
                      <el-button size="small" disabled>
                        {{ getUnavailableReason(slot, todayStr) }}
                      </el-button>
                    </template>
                  </div>
                </div>
              </div>

              <div v-if="hiddenUnavailableCount > 0" class="hidden-slots-bar">
                <span>已隐藏 {{ hiddenUnavailableCount }} 个不可约时段</span>
                <el-button link type="primary" size="small" @click="onlyAvailable = false">
                  显示全部
                </el-button>
              </div>
            </template>

            <div v-else class="slots-empty">
              <el-empty
                :image-size="72"
                :description="emptySlotsDescription"
              >
                <div class="slots-empty-actions">
                  <el-button
                    v-if="onlyAvailable && selectedCell && selectedCell.schedules.length > 0"
                    size="small"
                    plain
                    @click="onlyAvailable = false"
                  >
                    显示不可约时段
                  </el-button>
                  <el-button
                    type="primary"
                    size="small"
                    :loading="locatingNearest"
                    @click="locateNearestAvailable(false)"
                  >
                    定位最近可约
                  </el-button>
                </div>
              </el-empty>
            </div>
          </div>

          <div class="slots-notice">
            <el-icon><InfoFilled /></el-icon>
            <span>
              提交预约后将为您锁定号源 <strong>{{ unpaidTimeoutMinutes }} 分钟</strong>，超时未支付将自动释放；完成支付且医生接诊后即可进入在线问诊。
            </span>
          </div>
        </aside>
      </div>
    </div>

    <el-empty v-else description="未找到该医生信息" />

    <!-- 两步衔接弹窗：确认预约 -> 预约成功 / 立即支付 -> 支付成功 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="460px"
      append-to-body
      :close-on-click-modal="false"
      @closed="onDialogClosed"
    >
      <!-- Step 1: 确认预约 -->
      <div v-if="dialogStep === 'confirm' && selectedSchedule && doctor" class="confirm-summary">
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
          <span class="c-value highlight">
            {{ selectedSchedule.scheduleDate }} {{ formatWeekday(selectedSchedule.scheduleDate) }}
          </span>
        </div>
        <div class="confirm-row">
          <span class="c-label">就诊时段</span>
          <span class="c-value highlight">
            {{ formatPeriodLabel(selectedSchedule.period) }}（{{ getPeriodTimeRange(selectedSchedule.period) }}）
          </span>
        </div>
        <div class="confirm-row">
          <span class="c-label">当前余号</span>
          <span class="c-value remain">
            余 {{ getRemainingSlots(selectedSchedule) }} / {{ selectedSchedule.maxPatients }}
          </span>
        </div>
        <div class="confirm-row">
          <span class="c-label">挂号费用</span>
          <span class="c-value" :class="isFreeFee(doctorFee) ? 'fee-free-text' : 'fee-amount-text'">
            {{ isFreeFee(doctorFee) ? '免费义诊（¥0.00）' : formatMoney(doctorFee) }}
          </span>
        </div>
        <div class="confirm-note">
          <el-icon><Clock /></el-icon>
          <span v-if="isFreeFee(doctorFee)">
            当前为免费义诊号，确认后将直接预约成功并等待医生接诊，无需额外支付。
          </span>
          <span v-else>
            提交后将为您锁定号源，请在 <strong>{{ unpaidTimeoutMinutes }} 分钟</strong> 内完成支付，超时将自动取消并释放号源。
          </span>
        </div>
      </div>

      <!-- Step 2: 预约成功，引导立即支付（模拟收银台） -->
      <div v-else-if="dialogStep === 'created' && activeAppointment && doctor" class="step-result">
        <div class="result-hero is-created">
          <div class="result-icon">
            <el-icon :size="28"><CircleCheckFilled /></el-icon>
          </div>
          <h4>{{ isPayingExisting ? '待支付预约单' : '预约成功，号源已锁定' }}</h4>
          <p>预约单号 #{{ activeAppointment.id }} · 请在 {{ unpaidTimeoutMinutes }} 分钟内完成在线支付</p>
          <div class="cashier-amount">{{ formatMoney(activeAppointment.fee ?? doctorFee) }}</div>
        </div>

        <div class="result-mini-summary">
          <div>
            <span>医生</span>
            <strong>{{ doctor.name }}（{{ departmentName }}）</strong>
          </div>
          <div>
            <span>就诊时间</span>
            <strong>
              {{ activeAppointment.appointmentDate }}
              {{ formatWeekday(activeAppointment.appointmentDate) }}
              {{ formatPeriodLabel(activeAppointment.period) }}
            </strong>
          </div>
        </div>

        <div class="pay-method-box">
          <div class="pay-method-title">选择支付方式（模拟结算）</div>
          <div class="pay-method-list">
            <button
              v-for="opt in PAY_METHOD_OPTIONS"
              :key="opt.code"
              type="button"
              class="pay-method-item"
              :class="{ active: selectedPayMethod === opt.code }"
              @click="selectedPayMethod = opt.code"
            >
              <span class="pm-badge" :style="{ background: opt.accent }">{{ opt.badge }}</span>
              <div class="pm-meta">
                <div class="pm-name">{{ opt.label }}</div>
                <div class="pm-desc">{{ opt.desc }}</div>
              </div>
              <span class="pm-radio" :class="{ checked: selectedPayMethod === opt.code }" />
            </button>
          </div>
        </div>
      </div>

      <!-- Step 3: 支付成功 -->
      <div v-else-if="dialogStep === 'paid' && activeAppointment && doctor" class="step-result">
        <div class="result-hero is-paid">
          <div class="result-icon">
            <el-icon :size="28"><SuccessFilled /></el-icon>
          </div>
          <h4>{{ isFreeFee(activeAppointment.fee ?? doctorFee) ? '预约成功，等待医生接诊' : '支付成功，等待医生接诊' }}</h4>
          <p>
            预约单号 #{{ activeAppointment.id }}
            {{ isFreeFee(activeAppointment.fee ?? doctorFee) ? '（免费义诊已确认）' : '已完成支付' }}，医生确认接诊后将实时通知您
          </p>
        </div>

        <div class="result-mini-summary">
          <div>
            <span>就诊医生</span>
            <strong>{{ doctor.name }}（{{ departmentName }}）</strong>
          </div>
          <div>
            <span>就诊时段</span>
            <strong>
              {{ activeAppointment.appointmentDate }}
              {{ formatWeekday(activeAppointment.appointmentDate) }}
              {{ formatPeriodLabel(activeAppointment.period) }}
            </strong>
          </div>
          <div>
            <span>挂号费用</span>
            <strong>{{ formatMoney(activeAppointment.fee ?? doctorFee) }}</strong>
          </div>
          <div v-if="activeAppointment.payMethod">
            <span>支付方式</span>
            <strong>{{ formatPayMethodLabel(activeAppointment.payMethod, activeAppointment.payMethodLabel) }}</strong>
          </div>
          <div v-if="activeAppointment.payTradeNo">
            <span>交易流水号</span>
            <strong class="trade-no-mono">{{ activeAppointment.payTradeNo }}</strong>
          </div>
        </div>
      </div>

      <template #footer>
        <template v-if="dialogStep === 'confirm'">
          <el-button @click="dialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="submitAppointment">
            {{ isFreeFee(doctorFee) ? '确认预约（免费）' : '确认预约' }}
          </el-button>
        </template>

        <template v-else-if="dialogStep === 'created'">
          <el-button @click="goMyAppointments">前往我的预约</el-button>
          <el-button type="primary" :loading="paying" @click="payNow">
            确认支付 {{ formatMoney(activeAppointment?.fee ?? doctorFee) }}
          </el-button>
        </template>

        <template v-else-if="dialogStep === 'paid'">
          <el-button @click="dialogVisible = false">留在当前页</el-button>
          <el-button type="primary" @click="goMyAppointments">前往我的预约</el-button>
        </template>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  InfoFilled,
  ArrowLeft,
  ArrowRight,
  ArrowDown,
  ArrowUp,
  Aim,
  Sunny,
  Clock,
  CircleCheckFilled,
  SuccessFilled
} from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import UserAvatar from '@/components/UserAvatar.vue'
import {
  PAY_METHOD_OPTIONS,
  type SelectablePayMethod,
  resolveDoctorFee,
  isFreeFee,
  formatMoney,
  formatPayMethodLabel
} from '@/utils/payment'
import {
  WEEKDAY_HEADERS,
  type DoctorScheduleItem,
  type PatientAppointmentSummary,
  type CalendarDayCell,
  getLocalTodayStr,
  getLocalTomorrowStr,
  formatYearMonth,
  addMonths,
  formatMonthTitle,
  formatMonthShort,
  formatWeekday,
  formatMonthDay,
  formatPeriodLabel,
  getPeriodKey,
  getPeriodTimeRange,
  getRemainingSlots,
  isScheduleAvailable,
  getUnavailableReason,
  buildMonthCalendarCells,
  findNearestAvailableDate,
  findFirstFutureScheduledDate
} from '@/utils/scheduleCalendar'

const MONTH_WINDOW_COUNT = 4 // 本月 + 未来 3 个月

const route = useRoute()
const router = useRouter()

const todayDate = new Date()
const todayStr = getLocalTodayStr(todayDate)
const tomorrowStr = getLocalTomorrowStr(todayDate)
const baseMonth = formatYearMonth(todayDate.getFullYear(), todayDate.getMonth())
const monthOptions = Array.from({ length: MONTH_WINDOW_COUNT }, (_, idx) => addMonths(baseMonth, idx))
const maxMonth = monthOptions[monthOptions.length - 1]

const doctor = ref<any>(null)
const departmentName = ref('门诊科室')
const loading = ref(true)
const schedulesLoading = ref(false)
const locatingNearest = ref(false)
const bioExpanded = ref(false)

const activeMonth = ref<string>(baseMonth)
const selectedDate = ref<string | null>(null)
const onlyAvailable = ref(false)

// 按月份缓存当前医生的排班数据
const monthScheduleCache = ref<Record<string, DoctorScheduleItem[]>>({})
// 当前患者在该医生的有效预约（非 CANCELLED）
const doctorActiveAppointments = ref<PatientAppointmentSummary[]>([])

// 预约/支付弹窗状态
const dialogVisible = ref(false)
const dialogStep = ref<'confirm' | 'created' | 'paid'>('confirm')
const isPayingExisting = ref(false)
const selectedSchedule = ref<DoctorScheduleItem | null>(null)
const activeAppointment = ref<PatientAppointmentSummary | null>(null)
const submitting = ref(false)
const paying = ref(false)
const unpaidTimeoutMinutes = ref(15)
const selectedPayMethod = ref<SelectablePayMethod>('WECHAT')

let activeLoadToken = 0

const currentDoctorId = computed(() => Number(route.params.id))
const doctorFee = computed(() => resolveDoctorFee(doctor.value))

const activeMonthIndex = computed(() => monthOptions.indexOf(activeMonth.value))
const canPrevMonth = computed(() => activeMonthIndex.value > 0)
const canNextMonth = computed(() => activeMonthIndex.value >= 0 && activeMonthIndex.value < monthOptions.length - 1)

const activeMonthSchedules = computed<DoctorScheduleItem[]>(() => {
  return monthScheduleCache.value[activeMonth.value] || []
})

const appointmentsByScheduleId = computed(() => {
  const map = new Map<number, PatientAppointmentSummary>()
  for (const appt of doctorActiveAppointments.value) {
    if (appt.scheduleId != null) {
      map.set(Number(appt.scheduleId), appt)
    }
  }
  return map
})

const appointmentsByDate = computed(() => {
  const map = new Map<string, PatientAppointmentSummary[]>()
  for (const appt of doctorActiveAppointments.value) {
    if (!appt.appointmentDate) continue
    const list = map.get(appt.appointmentDate)
    if (list) list.push(appt)
    else map.set(appt.appointmentDate, [appt])
  }
  return map
})

const calendarCells = computed<CalendarDayCell[]>(() =>
  buildMonthCalendarCells(
    activeMonth.value,
    activeMonthSchedules.value,
    appointmentsByScheduleId.value,
    appointmentsByDate.value,
    todayStr,
    tomorrowStr
  )
)

const monthSummary = computed(() => {
  let scheduledDays = 0
  let availableDays = 0
  let totalRemaining = 0
  for (const cell of calendarCells.value) {
    if (!cell.inCurrentMonth || cell.isPast) continue
    if (cell.schedules.length > 0) {
      scheduledDays += 1
      if (cell.status === 'available') {
        availableDays += 1
        totalRemaining += cell.totalRemaining
      }
    }
  }
  return { scheduledDays, availableDays, totalRemaining }
})

const selectedCell = computed<CalendarDayCell | null>(() => {
  if (!selectedDate.value) return null
  return calendarCells.value.find((c) => c.inCurrentMonth && c.dateStr === selectedDate.value) || null
})

const visibleSelectedSlots = computed<DoctorScheduleItem[]>(() => {
  if (!selectedCell.value) return []
  if (!onlyAvailable.value) return selectedCell.value.schedules
  return selectedCell.value.schedules.filter(
    (s) => isSlotBookable(s) || Boolean(getBookedAppointment(s))
  )
})

const hiddenUnavailableCount = computed(() => {
  if (!selectedCell.value || !onlyAvailable.value) return 0
  return Math.max(0, selectedCell.value.schedules.length - visibleSelectedSlots.value.length)
})

const hasLongBio = computed(() => {
  const specLen = String(doctor.value?.specialty || '').length
  const introLen = String(doctor.value?.intro || '').length
  return specLen > 60 || introLen > 60
})

const emptySlotsDescription = computed(() => {
  if (!selectedCell.value) {
    return `${formatMonthTitle(activeMonth.value)}暂无未来排班记录`
  }
  if (onlyAvailable.value && selectedCell.value.schedules.length > 0) {
    return '该日暂无剩余可约号源'
  }
  return '该日期暂无出诊安排'
})

const dialogTitle = computed(() => {
  if (dialogStep.value === 'confirm') return '确认预约挂号'
  if (dialogStep.value === 'created') return isPayingExisting.value ? '完成预约支付' : '预约成功'
  return '支付成功'
})

function isSlotBookable(slot: DoctorScheduleItem): boolean {
  return isScheduleAvailable(slot, todayStr)
}

function getBookedAppointment(slot: DoctorScheduleItem): PatientAppointmentSummary | null {
  return appointmentsByScheduleId.value.get(Number(slot.id)) || null
}

function isCellClickable(cell: CalendarDayCell): boolean {
  if (!cell.inCurrentMonth || cell.isPast) return false
  if (cell.schedules.length === 0) return false
  if (onlyAvailable.value) {
    return cell.status === 'available' || cell.bookedAppointments.length > 0
  }
  return true
}

function getCellClasses(cell: CalendarDayCell) {
  const filteredOut =
    onlyAvailable.value &&
    cell.inCurrentMonth &&
    !cell.isPast &&
    cell.schedules.length > 0 &&
    cell.status !== 'available' &&
    cell.bookedAppointments.length === 0

  return {
    'is-outside': !cell.inCurrentMonth,
    'is-past': cell.inCurrentMonth && cell.isPast,
    'is-today': cell.inCurrentMonth && cell.isToday,
    'is-available': cell.inCurrentMonth && !cell.isPast && cell.status === 'available',
    'is-full': cell.inCurrentMonth && !cell.isPast && cell.status === 'full',
    'is-stopped': cell.inCurrentMonth && !cell.isPast && cell.status === 'stopped',
    'is-empty': cell.inCurrentMonth && !cell.isPast && cell.status === 'empty',
    'is-booked': cell.inCurrentMonth && !cell.isPast && cell.bookedAppointments.length > 0,
    'is-filtered-out': filteredOut,
    'is-selected': cell.inCurrentMonth && cell.dateStr === selectedDate.value
  }
}

function getSlotCardClass(slot: DoctorScheduleItem) {
  if (getBookedAppointment(slot)) return 'is-booked'
  if (isSlotBookable(slot)) return 'is-bookable'
  return 'is-unavailable'
}

function slotPercent(slot: DoctorScheduleItem): number {
  const max = Number(slot.maxPatients || 0)
  if (max <= 0) return 100
  return Math.min(100, Math.round((Number(slot.reservedCount || 0) / max) * 100))
}

function getProgressColor(slot: DoctorScheduleItem): string {
  if (!isSlotBookable(slot)) return '#94A3B8'
  if (getRemainingSlots(slot) <= 3) return '#F59E0B'
  return '#00B08D'
}

function appointmentStatusText(status: string): string {
  const map: Record<string, string> = {
    UNPAID: '待支付',
    PAID: '已支付',
    IN_PROGRESS: '就诊中',
    COMPLETED: '已完成',
    CANCELLED: '已取消'
  }
  return map[status] || status
}

function appointmentStatusBadge(status: string): string {
  if (status === 'UNPAID') return 'sm-badge-warning'
  if (status === 'PAID' || status === 'IN_PROGRESS') return 'sm-badge-primary'
  if (status === 'COMPLETED') return 'sm-badge-success'
  return 'sm-badge-muted'
}

function selectDay(cell: CalendarDayCell) {
  if (!isCellClickable(cell)) return
  selectedDate.value = cell.dateStr
}

function pickDefaultDateForMonth(schedules: DoctorScheduleItem[]): string | null {
  const nearestAvail = findNearestAvailableDate(schedules, todayStr)
  if (nearestAvail) return nearestAvail
  if (!onlyAvailable.value) {
    return findFirstFutureScheduledDate(schedules, todayStr)
  }
  // 仅看有号模式下，若当月有患者自己已约的未来日期也优先展示
  const bookedDates = doctorActiveAppointments.value
    .map((a) => a.appointmentDate)
    .filter((d) => d && d >= todayStr && d.startsWith(activeMonth.value))
    .sort()
  return bookedDates[0] || null
}

async function fetchMonthSchedules(
  doctorId: number,
  ym: string,
  options: { force?: boolean } = {}
): Promise<DoctorScheduleItem[]> {
  if (!options.force && monthScheduleCache.value[ym]) {
    return monthScheduleCache.value[ym]
  }
  const res = await patientApi.getDoctorSchedules(doctorId, ym)
  const list: DoctorScheduleItem[] = Array.isArray(res.data) ? res.data : []
  monthScheduleCache.value = {
    ...monthScheduleCache.value,
    [ym]: list
  }
  return list
}

async function loadPatientDoctorAppointments(doctorId: number) {
  try {
    const res = await patientApi.getAppointments({
      status: 'UNPAID,PAID,IN_PROGRESS,COMPLETED',
      page: 1,
      size: 100
    })
    const records: PatientAppointmentSummary[] = Array.isArray(res.data?.records)
      ? res.data.records
      : []
    doctorActiveAppointments.value = records.filter(
      (a) => Number(a.doctorId) === doctorId && a.status !== 'CANCELLED'
    )
  } catch {
    // 非阻塞：个人预约读取失败时不阻断排班展示
  }
}

async function switchMonth(ym: string, preferredDate?: string | null) {
  if (!monthOptions.includes(ym)) return
  const token = ++activeLoadToken
  activeMonth.value = ym
  schedulesLoading.value = true
  try {
    const list = await fetchMonthSchedules(currentDoctorId.value, ym)
    if (token !== activeLoadToken) return
    if (preferredDate && preferredDate.startsWith(ym)) {
      selectedDate.value = preferredDate
    } else {
      selectedDate.value = pickDefaultDateForMonth(list)
    }
  } catch (e: any) {
    if (token !== activeLoadToken) return
    showApiError(e, '排班加载失败')
  } finally {
    if (token === activeLoadToken) {
      schedulesLoading.value = false
    }
  }
}

function stepMonth(delta: number) {
  const nextIdx = activeMonthIndex.value + delta
  if (nextIdx < 0 || nextIdx >= monthOptions.length) return
  switchMonth(monthOptions[nextIdx])
}

async function locateNearestAvailable(silent = false) {
  const doctorId = currentDoctorId.value
  if (!doctorId) return
  locatingNearest.value = true
  try {
    for (const ym of monthOptions) {
      const list = await fetchMonthSchedules(doctorId, ym)
      const nearest = findNearestAvailableDate(list, todayStr)
      if (nearest) {
        const switchedFromOtherMonth = ym !== activeMonth.value
        activeMonth.value = ym
        selectedDate.value = nearest
        if (!silent) {
          ElMessage.success(
            switchedFromOtherMonth
              ? `已为您定位到 ${formatMonthTitle(ym)} ${formatMonthDay(nearest)}`
              : `已定位到最近可约日期 ${formatMonthDay(nearest)}`
          )
        }
        return true
      }
    }
    if (!silent) {
      ElMessage.info('未来 4 个月内暂无剩余可约号源')
    }
    return false
  } catch (e: any) {
    if (!silent) showApiError(e, '查找最近可约日期失败')
    return false
  } finally {
    locatingNearest.value = false
  }
}

watch(onlyAvailable, (enabled) => {
  if (!enabled) return
  const current = selectedCell.value
  if (!current || (current.status !== 'available' && current.bookedAppointments.length === 0)) {
    selectedDate.value = pickDefaultDateForMonth(activeMonthSchedules.value)
  }
})

function openConfirm(slot: DoctorScheduleItem) {
  selectedSchedule.value = slot
  activeAppointment.value = null
  isPayingExisting.value = false
  selectedPayMethod.value = 'WECHAT'
  dialogStep.value = 'confirm'
  dialogVisible.value = true
}

function openPayForExisting(slot: DoctorScheduleItem, appt: PatientAppointmentSummary) {
  selectedSchedule.value = slot
  activeAppointment.value = appt
  isPayingExisting.value = true
  selectedPayMethod.value = 'WECHAT'
  dialogStep.value = 'created'
  dialogVisible.value = true
}

async function refreshCurrentViewAfterMutation(targetDate?: string) {
  const doctorId = currentDoctorId.value
  const targetMonth = targetDate ? targetDate.slice(0, 7) : activeMonth.value
  await Promise.all([
    fetchMonthSchedules(doctorId, targetMonth, { force: true }).catch(() => null),
    loadPatientDoctorAppointments(doctorId)
  ])
}

async function submitAppointment() {
  if (!doctor.value || !selectedSchedule.value) return
  submitting.value = true
  try {
    const res = await patientApi.createAppointment({
      doctorId: Number(doctor.value.id),
      scheduleId: Number(selectedSchedule.value.id),
      appointmentDate: selectedSchedule.value.scheduleDate,
      period: selectedSchedule.value.period
    })
    const created = res.data || {}
    activeAppointment.value = {
      id: Number(created.id),
      doctorId: Number(created.doctorId || doctor.value.id),
      scheduleId: Number(created.scheduleId || selectedSchedule.value.id),
      appointmentDate: created.appointmentDate || selectedSchedule.value.scheduleDate,
      period: created.period || selectedSchedule.value.period,
      status: created.status || 'UNPAID',
      fee: created.fee ?? doctorFee.value,
      payMethod: created.payMethod,
      payTradeNo: created.payTradeNo,
      refundStatus: created.refundStatus,
      createTime: created.createTime,
      payTime: created.payTime,
      payExpireTime: created.payExpireTime
    }
    isPayingExisting.value = false
    if (activeAppointment.value.status === 'PAID') {
      dialogStep.value = 'paid'
      ElMessage.success('预约成功（免费义诊），请等待医生接诊')
    } else {
      selectedPayMethod.value = 'WECHAT'
      dialogStep.value = 'created'
      ElMessage.success(`预约成功，请在 ${unpaidTimeoutMinutes.value} 分钟内完成支付`)
    }
    await refreshCurrentViewAfterMutation(selectedSchedule.value.scheduleDate)
  } catch (e: any) {
    showApiError(e, '预约失败')
    await refreshCurrentViewAfterMutation(selectedSchedule.value.scheduleDate)
  } finally {
    submitting.value = false
  }
}

async function payNow() {
  if (!activeAppointment.value?.id) return
  paying.value = true
  try {
    const res = await patientApi.payAppointment(activeAppointment.value.id, {
      payMethod: selectedPayMethod.value
    })
    const paidData = res.data || {}
    activeAppointment.value = {
      ...activeAppointment.value,
      status: paidData.status || 'PAID',
      fee: paidData.fee ?? activeAppointment.value.fee,
      payMethod: paidData.payMethod || selectedPayMethod.value,
      payTradeNo: paidData.payTradeNo,
      payTime: paidData.payTime
    }
    dialogStep.value = 'paid'
    ElMessage.success('支付成功，请等待医生接诊')
    await refreshCurrentViewAfterMutation(activeAppointment.value.appointmentDate)
  } catch (e: any) {
    showApiError(e, '支付失败')
    await refreshCurrentViewAfterMutation(activeAppointment.value.appointmentDate)
  } finally {
    paying.value = false
  }
}

function goMyAppointments() {
  dialogVisible.value = false
  router.push('/patient/appointments')
}

function onDialogClosed() {
  dialogStep.value = 'confirm'
  isPayingExisting.value = false
  selectedSchedule.value = null
  activeAppointment.value = null
}

async function initPage() {
  const id = currentDoctorId.value
  if (!id || Number.isNaN(id)) {
    doctor.value = null
    loading.value = false
    return
  }

  loading.value = true
  bioExpanded.value = false
  onlyAvailable.value = false
  activeMonth.value = baseMonth
  selectedDate.value = null
  monthScheduleCache.value = {}
  doctorActiveAppointments.value = []

  try {
    const [docRes, schedRes, deptsRes, configRes] = await Promise.all([
      patientApi.getDoctorDetail(id),
      patientApi.getDoctorSchedules(id, baseMonth),
      patientApi.getDepartments().catch(() => null),
      patientApi.getAppointmentConfig().catch(() => null),
      loadPatientDoctorAppointments(id)
    ])

    const timeoutMinutes = Number(configRes?.data?.unpaidTimeoutMinutes)
    if (Number.isFinite(timeoutMinutes) && timeoutMinutes >= 1) {
      unpaidTimeoutMinutes.value = timeoutMinutes
    }

    doctor.value = docRes.data
    const firstMonthList: DoctorScheduleItem[] = Array.isArray(schedRes.data) ? schedRes.data : []
    monthScheduleCache.value = { [baseMonth]: firstMonthList }

    if (doctor.value?.deptName || doctor.value?.departmentName) {
      departmentName.value = doctor.value.deptName || doctor.value.departmentName
    } else if (doctor.value?.deptId && Array.isArray(deptsRes?.data)) {
      const found = deptsRes.data.find((d: any) => Number(d.id) === Number(doctor.value.deptId))
      departmentName.value = found?.name || `科室 #${doctor.value.deptId}`
    } else {
      departmentName.value = '门诊科室'
    }

    const nearestInBase = findNearestAvailableDate(firstMonthList, todayStr)
    if (nearestInBase) {
      selectedDate.value = nearestInBase
    } else {
      // 本月无剩余可约号源时，静默向后探测最近可约月份，月底无缝衔接下月
      const foundLater = await locateNearestAvailable(true)
      if (!foundLater) {
        selectedDate.value = findFirstFutureScheduledDate(firstMonthList, todayStr)
      }
    }
  } catch (e: any) {
    showApiError(e, '医生详情加载失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => route.params.id,
  (newId, oldId) => {
    if (newId !== oldId) {
      initPage()
    }
  }
)

onMounted(initPage)
</script>

<style scoped>
.skeleton-box {
  padding: 28px;
}

.detail-stack {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* ---------- 顶部紧凑医生信息横卡 ---------- */
.doctor-hero-card {
  overflow: hidden;
  position: relative;
}

.doctor-hero-card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 4px;
  background: linear-gradient(90deg, var(--sm-primary) 0%, var(--sm-accent) 100%);
}

.hero-main {
  padding: 22px 26px 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  flex-wrap: wrap;
}

.hero-identity {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
  flex: 1;
}

.hero-avatar {
  width: 62px;
  height: 62px;
  border-radius: 18px;
  background: linear-gradient(145deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  font-size: 26px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-shadow: 0 8px 18px rgba(10, 79, 92, 0.2);
}

.hero-meta {
  min-width: 0;
}

.hero-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 4px;
}

.hero-name {
  font-size: 22px;
  font-weight: 700;
  color: var(--sm-text);
  line-height: 1.2;
}

.dept-pill {
  font-size: 12px;
  font-weight: 500;
  padding: 3px 10px;
  border-radius: 999px;
  background: var(--sm-sky);
  color: var(--sm-primary);
}

.hero-sub {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.hero-stats {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 10px 18px;
  border-radius: var(--sm-radius);
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  flex-shrink: 0;
}

.stat-pill {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 68px;
  background: transparent;
  border: none;
  padding: 0;
  font-family: inherit;
}

.stat-pill.is-clickable {
  cursor: pointer;
}

.stat-pill.is-clickable:hover .stat-lbl {
  color: var(--sm-primary);
}

.stat-val {
  font-size: 20px;
  font-weight: 700;
  color: var(--sm-text);
  font-family: var(--sm-font-mono);
  line-height: 1.2;
}

.stat-val.accent {
  color: var(--sm-primary);
}

.stat-val.booked {
  color: #0284C7;
}

.stat-lbl {
  font-size: 11.5px;
  color: var(--sm-text-muted);
  margin-top: 2px;
  white-space: nowrap;
}

.stat-divider {
  width: 1px;
  height: 28px;
  background: var(--sm-border);
}

.hero-bio {
  padding: 14px 26px 16px;
  border-top: 1px solid var(--sm-border-light);
  background: linear-gradient(180deg, rgba(248, 251, 252, 0.7) 0%, #ffffff 100%);
}

.bio-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
}

.bio-item {
  display: flex;
  align-items: baseline;
  gap: 10px;
  min-width: 0;
}

.bio-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--sm-primary);
  background: var(--sm-sky);
  padding: 2px 8px;
  border-radius: 6px;
  flex-shrink: 0;
}

.bio-text {
  font-size: 13px;
  color: var(--sm-text-secondary);
  line-height: 1.6;
}

.bio-text.clamped {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.bio-toggle {
  margin-top: 8px;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: none;
  background: transparent;
  color: var(--sm-primary-light);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  padding: 0;
}

.bio-toggle:hover {
  color: var(--sm-primary);
}

/* ---------- 下方双栏排班工作台 ---------- */
.booking-workspace {
  display: grid;
  grid-template-columns: minmax(0, 1.38fr) minmax(340px, 0.92fr);
  gap: 20px;
  align-items: start;
}

/* ---------- 左栏：月历 ---------- */
.calendar-panel {
  padding: 22px 24px 24px;
}

.calendar-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.month-nav {
  display: flex;
  align-items: center;
  gap: 12px;
}

.month-arrow {
  border-color: var(--sm-border);
  color: var(--sm-primary);
}

.month-title-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 112px;
}

.month-title {
  font-size: 18px;
  font-weight: 700;
  color: var(--sm-text);
  line-height: 1.25;
}

.month-window-hint {
  font-size: 11px;
  color: var(--sm-text-muted);
}

.toolbar-controls {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.filter-toggle {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  color: var(--sm-text-secondary);
  cursor: pointer;
  user-select: none;
}

.calendar-legend {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 14px;
  border-radius: var(--sm-radius-sm);
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  margin-bottom: 14px;
  font-size: 12px;
  color: var(--sm-text-secondary);
}

.legend-items {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

.dot-available {
  background: #059669;
}

.dot-full {
  background: #D97706;
}

.dot-stopped {
  background: #DC2626;
}

.legend-booked-tag {
  font-size: 10px;
  font-weight: 600;
  padding: 1px 5px;
  border-radius: 4px;
  background: #E0F2FE;
  color: #0284C7;
}

.legend-summary {
  color: var(--sm-text-muted);
  font-weight: 500;
}

.weekday-row {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 8px;
  margin-bottom: 8px;
}

.weekday-cell {
  text-align: center;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--sm-text-secondary);
  padding: 4px 0;
}

.weekday-cell.weekend {
  color: var(--sm-text-muted);
}

.days-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 8px;
}

.day-cell {
  min-height: 68px;
  padding: 8px 8px 7px;
  border-radius: 12px;
  border: 1px solid var(--sm-border-light);
  background: #fff;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  align-items: stretch;
  text-align: left;
  font-family: inherit;
  transition: all 0.18s ease;
  position: relative;
}

.day-cell:not(:disabled) {
  cursor: pointer;
}

.day-cell.is-outside {
  background: transparent;
  border-color: transparent;
  opacity: 0.28;
  cursor: default;
}

.day-cell.is-past {
  background: #F8FAFC;
  border-color: #F1F5F9;
  color: var(--sm-text-muted);
  opacity: 0.62;
  cursor: not-allowed;
}

.day-cell.is-empty {
  background: #FCFDFE;
  border-color: #F1F5F9;
  cursor: default;
}

.day-cell.is-empty .day-num {
  color: var(--sm-text-muted);
  font-weight: 500;
}

.day-cell.is-available {
  background: #F2FBF8;
  border-color: rgba(0, 176, 141, 0.28);
}

.day-cell.is-available:hover:not(:disabled) {
  background: #E6F8F2;
  border-color: var(--sm-accent-deep);
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(0, 176, 141, 0.12);
}

.day-cell.is-full {
  background: #FFFDF7;
  border-color: rgba(245, 158, 11, 0.26);
}

.day-cell.is-full:hover:not(:disabled) {
  border-color: #D97706;
}

.day-cell.is-stopped {
  background: #FEF8F8;
  border-color: rgba(239, 68, 68, 0.2);
}

.day-cell.is-stopped:hover:not(:disabled) {
  border-color: #EF4444;
}

.day-cell.is-filtered-out {
  opacity: 0.36;
  cursor: not-allowed;
}

.day-cell.is-selected {
  border: 2px solid var(--sm-primary) !important;
  background: linear-gradient(160deg, #E8F7FA 0%, #E8FAF5 100%) !important;
  box-shadow: 0 6px 18px rgba(10, 79, 92, 0.16);
  transform: translateY(-1px);
}

.cell-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
}

.day-num {
  font-size: 14px;
  font-weight: 700;
  color: var(--sm-text);
  font-family: var(--sm-font-mono);
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.today-tag {
  font-style: normal;
  font-family: var(--sm-font-body);
  font-size: 10px;
  font-weight: 700;
  color: #fff;
  background: var(--sm-primary);
  padding: 0 4px;
  border-radius: 4px;
  line-height: 1.5;
}

.cell-booked-pill {
  font-size: 10px;
  font-weight: 700;
  padding: 1px 5px;
  border-radius: 5px;
  background: #E0F2FE;
  color: #0284C7;
  border: 1px solid rgba(2, 132, 199, 0.22);
  line-height: 1.3;
  flex-shrink: 0;
}

.cell-bottom {
  min-height: 18px;
  display: flex;
  align-items: center;
}

.cell-status {
  font-size: 11px;
  font-weight: 600;
  line-height: 1.2;
  white-space: nowrap;
}

.cell-status.is-available {
  color: #047857;
}

.cell-status.is-available.scarce {
  color: #B45309;
}

.cell-status.is-full {
  color: #B45309;
}

.cell-status.is-stopped {
  color: #DC2626;
}

.cell-status.is-past {
  color: #94A3B8;
  font-weight: 500;
}

.month-empty-bar {
  margin-top: 16px;
  padding: 12px 16px;
  border-radius: var(--sm-radius);
  background: var(--sm-sky);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.empty-bar-text {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--sm-primary);
  font-weight: 500;
}

.empty-bar-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* ---------- 右栏：选中日期时段面板 ---------- */
.slots-panel {
  padding: 22px 22px 20px;
  position: sticky;
  top: calc(var(--sm-header-height) + 20px);
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.slots-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  padding-bottom: 14px;
  border-bottom: 1px solid var(--sm-border-light);
}

.selected-date-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.selected-date-line h3 {
  font-size: 19px;
  font-weight: 700;
  color: var(--sm-text);
}

.selected-week {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-primary);
}

.relative-tag {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 7px;
  border-radius: 999px;
}

.relative-tag.today {
  background: var(--sm-primary);
  color: #fff;
}

.relative-tag.tomorrow {
  background: var(--sm-accent-soft);
  color: var(--sm-primary);
}

.selected-date-full {
  margin-top: 3px;
  font-size: 12.5px;
  color: var(--sm-text-muted);
  font-family: var(--sm-font-mono);
}

.slot-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.slot-card {
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius);
  padding: 15px 16px;
  background: var(--sm-surface-muted);
  display: flex;
  flex-direction: column;
  gap: 12px;
  transition: all 0.2s ease;
}

.slot-card.is-bookable {
  background: #fff;
  border-color: rgba(0, 176, 141, 0.35);
}

.slot-card.is-bookable:hover {
  border-color: var(--sm-primary);
  box-shadow: var(--sm-shadow-sm);
}

.slot-card.is-booked {
  background: #F5FAFF;
  border-color: rgba(14, 165, 233, 0.35);
}

.slot-card.is-unavailable {
  opacity: 0.72;
  background: #F8FAFC;
}

.slot-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
}

.slot-period-info {
  display: flex;
  align-items: center;
  gap: 10px;
}

.period-icon-box {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 17px;
  flex-shrink: 0;
}

.period-icon-box.am {
  background: #E8F7FA;
  color: var(--sm-primary);
}

.period-icon-box.pm {
  background: #FFFBEB;
  color: #D97706;
}

.period-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--sm-text);
  line-height: 1.25;
}

.period-range {
  font-size: 12px;
  color: var(--sm-text-muted);
  font-family: var(--sm-font-mono);
  margin-top: 2px;
}

.slot-remain-pill {
  font-size: 12px;
  font-weight: 700;
  padding: 3px 10px;
  border-radius: 999px;
  background: #ECFDF5;
  color: #059669;
  border: 1px solid rgba(16, 185, 129, 0.22);
  white-space: nowrap;
}

.slot-remain-pill.scarce {
  background: #FFFBEB;
  color: #D97706;
  border-color: rgba(245, 158, 11, 0.28);
}

.slot-capacity {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.capacity-meta {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--sm-text-secondary);
}

.slot-stopped-note {
  font-size: 12.5px;
  color: #DC2626;
  background: #FEF2F2;
  padding: 7px 10px;
  border-radius: 8px;
}

.slot-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--sm-border);
}

.book-hint,
.unavail-hint {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.booked-order-hint {
  font-size: 12px;
  font-weight: 600;
  color: #0284C7;
  font-family: var(--sm-font-mono);
}

.booked-btn-group {
  display: flex;
  align-items: center;
  gap: 6px;
}

.hidden-slots-bar {
  margin-top: 10px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: var(--sm-text-muted);
  padding: 6px 10px;
  border-radius: 8px;
  background: var(--sm-surface-muted);
}

.slots-empty {
  padding: 8px 0;
}

.slots-empty-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.slots-notice {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding: 11px 13px;
  border-radius: var(--sm-radius-sm);
  background: var(--sm-sky);
  color: var(--sm-primary);
  font-size: 12px;
  line-height: 1.55;
}

.slots-notice .el-icon {
  margin-top: 2px;
  flex-shrink: 0;
}

/* ---------- 预约确认 & 两步支付弹窗 ---------- */
.confirm-summary {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.confirm-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
}

.c-label {
  font-size: 13px;
  color: var(--sm-text-secondary);
  flex-shrink: 0;
}

.c-value {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-text);
  text-align: right;
}

.c-value.highlight {
  color: var(--sm-primary);
}

.c-value.remain {
  color: #059669;
  font-family: var(--sm-font-mono);
}

.confirm-note {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 4px;
  padding: 11px 14px;
  border-radius: 10px;
  background: #FFFBEB;
  border: 1px solid rgba(245, 158, 11, 0.25);
  color: #B45309;
  font-size: 12.5px;
  line-height: 1.5;
}

.confirm-note .el-icon {
  margin-top: 2px;
  flex-shrink: 0;
}

.step-result {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.result-hero {
  text-align: center;
  padding: 18px 16px;
  border-radius: var(--sm-radius);
}

.result-hero.is-created {
  background: #ECFDF5;
  border: 1px solid rgba(16, 185, 129, 0.22);
}

.result-hero.is-paid {
  background: var(--sm-sky);
  border: 1px solid rgba(10, 79, 92, 0.16);
}

.result-icon {
  width: 52px;
  height: 52px;
  border-radius: 50%;
  margin: 0 auto 10px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.result-hero.is-created .result-icon {
  background: rgba(16, 185, 129, 0.15);
  color: #059669;
}

.result-hero.is-paid .result-icon {
  background: rgba(10, 79, 92, 0.12);
  color: var(--sm-primary);
}

.result-hero h4 {
  font-size: 17px;
  font-weight: 700;
  color: var(--sm-text);
  margin-bottom: 4px;
}

.result-hero p {
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.result-mini-summary {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
}

.result-mini-summary > div {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-size: 13px;
}

.result-mini-summary span {
  color: var(--sm-text-secondary);
}

.result-mini-summary strong {
  color: var(--sm-text);
  text-align: right;
}

/* ---------- 响应式适配 ---------- */
@media (max-width: 1024px) {
  .booking-workspace {
    grid-template-columns: 1fr;
  }

  .slots-panel {
    position: static;
  }

  .bio-grid {
    grid-template-columns: 1fr;
    gap: 10px;
  }
}

@media (max-width: 640px) {
  .hero-main {
    padding: 18px 16px 14px;
  }

  .hero-stats {
    width: 100%;
    justify-content: space-around;
    padding: 10px 12px;
  }

  .hero-bio {
    padding: 12px 16px 14px;
  }

  .calendar-panel,
  .slots-panel {
    padding: 16px;
  }

  .days-grid,
  .weekday-row {
    gap: 5px;
  }

  .day-cell {
    min-height: 58px;
    padding: 6px 5px;
    border-radius: 9px;
  }

  .day-num {
    font-size: 13px;
  }

  .cell-status {
    font-size: 10px;
  }

  .cell-booked-pill {
    font-size: 9px;
    padding: 0 3px;
  }

  .slot-actions {
    flex-wrap: wrap;
  }
}

.hero-fee-pill {
  display: inline-flex;
  align-items: center;
  padding: 3px 11px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 700;
  color: #b45309;
  background: #fffbeb;
  border: 1px solid rgba(245, 158, 11, 0.3);
}

.hero-fee-pill.free {
  color: #047857;
  background: #ecfdf5;
  border-color: rgba(16, 185, 129, 0.3);
}

.fee-amount-text {
  color: #d97706 !important;
  font-size: 16px !important;
  font-weight: 800 !important;
}

.fee-free-text {
  color: #047857 !important;
  font-weight: 700 !important;
}

.cashier-amount {
  margin-top: 10px;
  font-size: 28px;
  font-weight: 800;
  color: var(--sm-primary);
  font-family: var(--sm-font-mono, monospace);
}

.pay-method-box {
  margin-top: 14px;
}

.pay-method-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text);
  margin-bottom: 8px;
}

.pay-method-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pay-method-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1.5px solid var(--sm-border);
  background: #fff;
  cursor: pointer;
  text-align: left;
  transition: all 0.16s ease;
}

.pay-method-item:hover {
  border-color: var(--sm-primary-light);
}

.pay-method-item.active {
  border-color: var(--sm-primary);
  background: #f0fdfa;
}

.pm-badge {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  color: #fff;
  font-size: 14px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.pm-meta {
  flex: 1;
  min-width: 0;
}

.pm-name {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--sm-text);
}

.pm-desc {
  font-size: 11.5px;
  color: var(--sm-text-muted);
}

.pm-radio {
  width: 17px;
  height: 17px;
  border-radius: 50%;
  border: 2px solid #cbd5e1;
  position: relative;
  flex-shrink: 0;
}

.pm-radio.checked {
  border-color: var(--sm-primary);
}

.pm-radio.checked::after {
  content: '';
  position: absolute;
  inset: 3px;
  border-radius: 50%;
  background: var(--sm-primary);
}

.trade-no-mono {
  font-family: var(--sm-font-mono, monospace);
  font-size: 12px;
}
</style>
