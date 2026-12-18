export interface DoctorScheduleItem {
  id: number
  doctorId: number
  scheduleDate: string
  period: string
  maxPatients: number
  reservedCount: number
  status: number
}

export interface PatientAppointmentSummary {
  id: number
  doctorId: number
  scheduleId: number
  appointmentDate: string
  period: string
  status: string
  fee?: number
  payMethod?: string
  payMethodLabel?: string
  payTradeNo?: string
  refundStatus?: string
  refundTime?: string
  createTime?: string
  payTime?: string
  payExpireTime?: string
}

export type DayScheduleStatus = 'past' | 'empty' | 'available' | 'full' | 'stopped'

export interface CalendarDayCell {
  dateStr: string
  dayNumber: number
  inCurrentMonth: boolean
  isPast: boolean
  isToday: boolean
  isTomorrow: boolean
  schedules: DoctorScheduleItem[]
  availableSlotCount: number
  totalRemaining: number
  status: DayScheduleStatus
  bookedAppointments: PatientAppointmentSummary[]
}

export const WEEKDAY_HEADERS = ['一', '二', '三', '四', '五', '六', '日'] as const

const WEEKDAY_LABELS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'] as const

export function formatDateStr(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

export function getLocalTodayStr(baseDate = new Date()): string {
  return formatDateStr(baseDate)
}

export function getLocalTomorrowStr(baseDate = new Date()): string {
  const next = new Date(baseDate.getFullYear(), baseDate.getMonth(), baseDate.getDate() + 1)
  return formatDateStr(next)
}

export function formatYearMonth(year: number, monthIndex: number): string {
  const d = new Date(year, monthIndex, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

export function parseYearMonth(ym: string): { year: number; monthIndex: number } {
  const [y, m] = ym.split('-').map(Number)
  return { year: y, monthIndex: (m || 1) - 1 }
}

export function addMonths(ym: string, offset: number): string {
  const { year, monthIndex } = parseYearMonth(ym)
  return formatYearMonth(year, monthIndex + offset)
}

export function formatMonthTitle(ym: string): string {
  const { year, monthIndex } = parseYearMonth(ym)
  return `${year}年${monthIndex + 1}月`
}

export function formatMonthShort(ym: string): string {
  const { monthIndex } = parseYearMonth(ym)
  return `${monthIndex + 1}月`
}

export function formatWeekday(dateStr: string): string {
  if (!dateStr) return ''
  const parts = String(dateStr).split('-').map(Number)
  const d = parts.length === 3 ? new Date(parts[0], parts[1] - 1, parts[2]) : new Date(dateStr)
  if (Number.isNaN(d.getTime())) return ''
  return WEEKDAY_LABELS[d.getDay()]
}

export function formatMonthDay(dateStr: string): string {
  if (!dateStr) return '-'
  const parts = String(dateStr).split('-').map(Number)
  if (parts.length !== 3) return dateStr
  return `${parts[1]}月${parts[2]}日`
}

export function formatPeriodLabel(period?: string): string {
  if (!period) return '-'
  const p = String(period).toUpperCase()
  if (p === 'AM' || p === 'MORNING' || p.includes('上午')) return '上午'
  if (p === 'PM' || p === 'AFTERNOON' || p.includes('下午')) return '下午'
  if (p === 'EVENING' || p === 'NIGHT' || p.includes('晚')) return '晚间'
  return period
}

export function getPeriodKey(period?: string): 'am' | 'pm' {
  const p = String(period || '').toUpperCase()
  if (p === 'AM' || p === 'MORNING' || p.includes('上午')) return 'am'
  return 'pm'
}

export function getPeriodTimeRange(period?: string): string {
  const key = getPeriodKey(period)
  return key === 'am' ? '08:00 - 12:00' : '14:00 - 17:30'
}

export function getRemainingSlots(s: DoctorScheduleItem): number {
  const max = Number(s.maxPatients || 0)
  const reserved = Number(s.reservedCount || 0)
  return Math.max(0, max - reserved)
}

export function isScheduleAvailable(s: DoctorScheduleItem, todayStr: string): boolean {
  if (!s.scheduleDate || s.scheduleDate < todayStr) return false
  if (Number(s.status) === 0) return false
  return getRemainingSlots(s) > 0
}

export function getUnavailableReason(s: DoctorScheduleItem, todayStr: string): string {
  if (Number(s.status) === 0) return '已停诊'
  if (s.scheduleDate && s.scheduleDate < todayStr) return '已过期'
  return '号源已满'
}

export function sortDaySchedules(list: DoctorScheduleItem[]): DoctorScheduleItem[] {
  const rank = (period?: string) => {
    const p = String(period || '').toUpperCase()
    if (p === 'AM' || p === 'MORNING' || p.includes('上午')) return 0
    if (p === 'PM' || p === 'AFTERNOON' || p.includes('下午')) return 1
    return 2
  }
  return [...list].sort((a, b) => rank(a.period) - rank(b.period) || a.id - b.id)
}

export function buildMonthCalendarCells(
  ym: string,
  schedules: DoctorScheduleItem[],
  appointmentsByScheduleId: Map<number, PatientAppointmentSummary>,
  appointmentsByDate: Map<string, PatientAppointmentSummary[]>,
  todayStr: string,
  tomorrowStr: string
): CalendarDayCell[] {
  const { year, monthIndex } = parseYearMonth(ym)
  const firstDay = new Date(year, monthIndex, 1)
  const daysInMonth = new Date(year, monthIndex + 1, 0).getDate()
  // 周一为一周第一天: Mon=0 ... Sun=6
  const leadingEmpty = (firstDay.getDay() + 6) % 7

  const grouped = new Map<string, DoctorScheduleItem[]>()
  for (const s of schedules) {
    if (!s?.scheduleDate) continue
    const bucket = grouped.get(s.scheduleDate)
    if (bucket) {
      bucket.push(s)
    } else {
      grouped.set(s.scheduleDate, [s])
    }
  }

  const totalCells = Math.ceil((leadingEmpty + daysInMonth) / 7) * 7
  const cells: CalendarDayCell[] = []

  for (let i = 0; i < totalCells; i++) {
    const dayOffset = i - leadingEmpty + 1
    const cellDate = new Date(year, monthIndex, dayOffset)
    const dateStr = formatDateStr(cellDate)
    const inCurrentMonth = cellDate.getMonth() === monthIndex
    const isPast = dateStr < todayStr
    const isToday = dateStr === todayStr
    const isTomorrow = dateStr === tomorrowStr

    const daySchedules = inCurrentMonth ? sortDaySchedules(grouped.get(dateStr) || []) : []

    let availableSlotCount = 0
    let totalRemaining = 0
    let allStopped = daySchedules.length > 0

    for (const s of daySchedules) {
      const stopped = Number(s.status) === 0
      if (!stopped) allStopped = false
      if (!isPast && !stopped) {
        const rem = getRemainingSlots(s)
        if (rem > 0) {
          availableSlotCount += 1
          totalRemaining += rem
        }
      }
    }

    let status: DayScheduleStatus = 'empty'
    if (isPast) {
      status = 'past'
    } else if (daySchedules.length > 0) {
      if (availableSlotCount > 0) {
        status = 'available'
      } else if (allStopped) {
        status = 'stopped'
      } else {
        status = 'full'
      }
    }

    // 合并该日患者已约记录（优先按排班匹配，并兜底按日期匹配）
    const bookedMap = new Map<number, PatientAppointmentSummary>()
    if (inCurrentMonth && !isPast) {
      for (const s of daySchedules) {
        const matched = appointmentsByScheduleId.get(Number(s.id))
        if (matched) bookedMap.set(matched.id, matched)
      }
      const byDate = appointmentsByDate.get(dateStr) || []
      for (const a of byDate) {
        bookedMap.set(a.id, a)
      }
    }

    cells.push({
      dateStr,
      dayNumber: cellDate.getDate(),
      inCurrentMonth,
      isPast,
      isToday,
      isTomorrow,
      schedules: daySchedules,
      availableSlotCount,
      totalRemaining,
      status,
      bookedAppointments: Array.from(bookedMap.values())
    })
  }

  return cells
}

export function findNearestAvailableDate(
  schedules: DoctorScheduleItem[],
  todayStr: string
): string | null {
  const candidates = schedules
    .filter((s) => isScheduleAvailable(s, todayStr))
    .map((s) => s.scheduleDate)
    .sort()
  return candidates.length > 0 ? candidates[0] : null
}

export function findFirstFutureScheduledDate(
  schedules: DoctorScheduleItem[],
  todayStr: string
): string | null {
  const candidates = schedules
    .filter((s) => s.scheduleDate && s.scheduleDate >= todayStr)
    .map((s) => s.scheduleDate)
    .sort()
  return candidates.length > 0 ? candidates[0] : null
}
