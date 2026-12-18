<template>
  <div class="statistics-page sm-fade-up">
    <!-- 页头与操作栏 -->
    <div class="sm-page-head">
      <div>
        <h1>运营数据统计看板</h1>
        <p class="page-sub">
          {{ todayLabel }} · 预约、问诊、号源负载与 AI 导诊实时汇总
          <span v-if="lastUpdated" class="refresh-time">（更新于 {{ lastUpdated }}）</span>
        </p>
      </div>
      <div class="head-controls">
        <el-radio-group v-model="range" size="default" @change="onRangeChange">
          <el-radio-button value="recent">近14天全景</el-radio-button>
          <el-radio-button value="past7">近7天</el-radio-button>
          <el-radio-button value="week">本周</el-radio-button>
        </el-radio-group>
        <el-button type="primary" :icon="Refresh" :loading="loading" @click="loadData">
          刷新数据
        </el-button>
      </div>
    </div>

    <!-- 第一行：6 个核心 KPI 指标卡片 -->
    <el-row :gutter="16" class="kpi-row" v-loading="loading">
      <el-col :xs="24" :sm="12" :lg="8" :xl="4">
        <div class="sm-stat-card kpi-card">
          <div class="label">累计预约单</div>
          <div class="value" style="color: var(--sm-primary)">
            {{ overview.summary.totalAppointments }}
          </div>
          <div class="kpi-sub">
            今日预约 <strong>{{ overview.summary.todayAppointments }}</strong> 单
          </div>
          <div class="icon" style="background: #E8F7FA; color: var(--sm-primary)">
            <el-icon><Document /></el-icon>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="8" :xl="4">
        <div class="sm-stat-card kpi-card kpi-success">
          <div class="label">支付转化率</div>
          <div class="value" style="color: var(--sm-success)">
            {{ overview.summary.paymentRate }}<span class="unit">%</span>
          </div>
          <div class="kpi-sub">
            已付 <strong>{{ overview.summary.paidAppointments }}</strong> · 完诊
            <strong>{{ overview.summary.completedAppointments }}</strong>
          </div>
          <div class="icon" style="background: #ECFDF5; color: var(--sm-success)">
            <el-icon><CircleCheck /></el-icon>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="8" :xl="4">
        <div class="sm-stat-card kpi-card kpi-info">
          <div class="label">在线问诊量</div>
          <div class="value" style="color: var(--sm-info)">
            {{ overview.summary.consultationCount }}
          </div>
          <div class="kpi-sub">
            已完结 <strong>{{ overview.summary.completedConsultationCount }}</strong> 次问诊
          </div>
          <div class="icon" style="background: #F0F9FF; color: var(--sm-info)">
            <el-icon><ChatDotRound /></el-icon>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="8" :xl="4">
        <div class="sm-stat-card kpi-card kpi-accent">
          <div class="label">AI 智能导诊</div>
          <div class="value" style="color: var(--sm-accent-deep)">
            {{ overview.summary.aiDiagnosisCount }}
          </div>
          <div class="kpi-sub">
            智能症状分析累计服务次数
          </div>
          <div class="icon" style="background: var(--sm-accent-soft); color: var(--sm-accent-deep)">
            <el-icon><Cpu /></el-icon>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="8" :xl="4">
        <div class="sm-stat-card kpi-card kpi-warning">
          <div class="label">未来7天号源负载</div>
          <div class="value" style="color: #D97706">
            {{ overview.summary.upcomingUtilizationRate }}<span class="unit">%</span>
          </div>
          <div class="kpi-sub">
            已约 <strong>{{ overview.summary.upcomingReserved }}</strong> / 总
            <strong>{{ overview.summary.upcomingCapacity }}</strong>
          </div>
          <div class="icon" style="background: #FFFBEB; color: #D97706">
            <el-icon><Calendar /></el-icon>
          </div>
        </div>
      </el-col>

      <el-col :xs="24" :sm="12" :lg="8" :xl="4">
        <div class="sm-stat-card kpi-card kpi-purple">
          <div class="label">在职医生 / 科室</div>
          <div class="value" style="color: #7C3AED">
            {{ overview.summary.activeDoctorCount }}<span class="unit"> / {{ overview.summary.departmentCount }}</span>
          </div>
          <div class="kpi-sub">
            患者 <strong>{{ overview.summary.patientCount }}</strong> · 药品
            <strong>{{ overview.summary.medicineCount }}</strong>
          </div>
          <div class="icon" style="background: #F3E8FF; color: #7C3AED">
            <el-icon><OfficeBuilding /></el-icon>
          </div>
        </div>
      </el-col>
    </el-row>

    <!-- 挂号营收概览条 -->
    <el-row :gutter="16" class="revenue-row" v-loading="loading">
      <el-col :xs="24" :md="14">
        <div class="revenue-banner sm-surface-card">
          <div class="rev-item">
            <span class="rev-label">累计挂号净营收（排除已退款）</span>
            <strong class="rev-val is-primary">{{ formatMoney(overview.summary.totalRevenue) }}</strong>
          </div>
          <div class="rev-divider" />
          <div class="rev-item">
            <span class="rev-label">今日挂号营收</span>
            <strong class="rev-val is-today">{{ formatMoney(overview.summary.todayRevenue) }}</strong>
          </div>
          <div class="rev-divider" />
          <div class="rev-item">
            <span class="rev-label">有效均单挂号费</span>
            <strong class="rev-val">{{ formatMoney(averageFeePerPaid) }}</strong>
          </div>
        </div>
      </el-col>
      <el-col :xs="24" :md="10">
        <div class="revenue-banner sm-surface-card is-refund">
          <div class="rev-item">
            <span class="rev-label">累计退号退款总额</span>
            <strong class="rev-val is-refund-val">{{ formatMoney(overview.summary.refundedAmount) }}</strong>
          </div>
          <div class="rev-divider" />
          <div class="rev-item">
            <span class="rev-label">已退款预约单数</span>
            <strong class="rev-val">{{ overview.summary.refundedAppointments }} 单</strong>
          </div>
        </div>
      </el-col>
    </el-row>

    <!-- 第二行：预约趋势组合图 + 预约状态分布环形图 -->
    <el-row :gutter="20" class="chart-row">
      <el-col :xs="24" :lg="16">
        <el-card class="panel-card" v-loading="loading">
          <template #header>
            <div class="card-header">
              <div class="card-title-group">
                <span class="card-title">预约趋势多维分析</span>
                <span class="card-desc">{{ rangeDesc }}</span>
              </div>
              <el-tag type="info" effect="plain" size="small">总预约 / 已支付 / 已完成 / 挂号营收</el-tag>
            </div>
          </template>
          <div ref="trendChartRef" class="chart-canvas chart-lg"></div>
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="8">
        <el-card class="panel-card" v-loading="loading">
          <template #header>
            <div class="card-header">
              <span class="card-title">预约状态分布</span>
              <span class="card-meta">共 {{ overview.summary.totalAppointments }} 单</span>
            </div>
          </template>
          <div v-show="overview.summary.totalAppointments > 0" ref="statusChartRef" class="chart-canvas chart-lg"></div>
          <div v-if="overview.summary.totalAppointments === 0 && !loading" class="chart-empty">
            <el-empty description="暂无预约数据" :image-size="72" />
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 第三行：热门科室预约排行 + 就诊时段 & 医师职称结构 -->
    <el-row :gutter="20" class="chart-row">
      <el-col :xs="24" :lg="14">
        <el-card class="panel-card" v-loading="loading">
          <template #header>
            <div class="card-header">
              <div class="card-title-group">
                <span class="card-title">科室预约量排行</span>
                <span class="card-desc">Top 10 热门科室累计预约与支付对比</span>
              </div>
              <el-tag type="success" effect="plain" size="small">按预约量降序</el-tag>
            </div>
          </template>
          <div v-show="topDepartments.length > 0" ref="deptChartRef" class="chart-canvas chart-md"></div>
          <div v-if="topDepartments.length === 0 && !loading" class="chart-empty">
            <el-empty description="暂无科室统计数据" :image-size="72" />
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="10">
        <el-card class="panel-card structure-card" v-loading="loading">
          <template #header>
            <div class="card-header">
              <span class="card-title">时段偏好与医师职称结构</span>
              <span class="card-meta">门诊资源画像</span>
            </div>
          </template>

          <!-- 就诊时段对比 -->
          <div class="period-section">
            <div class="sub-heading">
              <span>门诊时段预约分布（AM / PM）</span>
              <span class="sub-total">合计 {{ periodTotal }} 单</span>
            </div>
            <div class="period-bars">
              <div v-for="item in periodItemsWithPct" :key="item.period" class="period-item">
                <div class="period-item-head">
                  <span class="period-name">
                    <span class="period-dot" :class="item.period === 'AM' ? 'is-am' : 'is-pm'"></span>
                    {{ item.label }}
                  </span>
                  <span class="period-val">
                    <strong>{{ item.count }}</strong> 单（{{ item.pct }}%）
                  </span>
                </div>
                <div class="period-track">
                  <div
                    class="period-fill"
                    :class="item.period === 'AM' ? 'is-am' : 'is-pm'"
                    :style="{ width: `${item.pct}%` }"
                  ></div>
                </div>
              </div>
            </div>
          </div>

          <div class="section-divider"></div>

          <!-- 医师职称分布 -->
          <div class="title-section">
            <div class="sub-heading">
              <span>在职医师职称结构</span>
              <span class="sub-total">在职 {{ overview.summary.activeDoctorCount }} 人</span>
            </div>
            <div v-show="overview.titleDistribution.length > 0" ref="titleChartRef" class="chart-canvas chart-sm"></div>
            <div v-if="overview.titleDistribution.length === 0 && !loading" class="chart-empty-sm">
              <el-empty description="暂无在职医生数据" :image-size="52" />
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 第四行：各科室运营明细与号源利用率表 -->
    <el-card class="panel-card table-card" v-loading="loading">
      <template #header>
        <div class="card-header table-header">
          <div class="card-title-group">
            <span class="card-title">全院各科室运营与未来 7 天号源负载</span>
            <el-tag type="info" effect="plain" size="small">共 {{ filteredDepartments.length }} 个科室</el-tag>
          </div>
          <el-input
            v-model="deptKeyword"
            placeholder="筛选科室名称..."
            clearable
            :prefix-icon="Search"
            style="width: 220px"
          />
        </div>
      </template>

      <el-table :data="filteredDepartments" stripe style="width: 100%">
        <el-table-column label="排名" width="76" align="center">
          <template #default="{ $index }">
            <span class="rank-badge" :class="rankClass($index)">{{ $index + 1 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="deptName" label="科室名称" min-width="140">
          <template #default="{ row }">
            <span class="dept-name-cell">{{ row.deptName }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="doctorCount" label="在职医生" width="110" align="center" sortable>
          <template #default="{ row }">{{ row.doctorCount }} 人</template>
        </el-table-column>
        <el-table-column prop="appointmentCount" label="累计预约" width="115" align="center" sortable>
          <template #default="{ row }">
            <strong class="num-primary">{{ row.appointmentCount }}</strong>
          </template>
        </el-table-column>
        <el-table-column prop="paidCount" label="已支付" width="105" align="center" sortable>
          <template #default="{ row }">
            <span class="num-success">{{ row.paidCount }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="revenue" label="挂号营收" width="130" align="right" sortable>
          <template #default="{ row }">
            <span class="num-revenue">{{ formatMoney(row.revenue) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="未来7天号源（已约 / 总数）" min-width="180" align="center">
          <template #default="{ row }">
            <span class="slot-text">
              <strong>{{ row.upcomingReserved }}</strong> / {{ row.upcomingCapacity }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="utilizationRate" label="号源利用率" min-width="190" sortable>
          <template #default="{ row }">
            <el-progress
              :percentage="Math.min(100, Number(row.utilizationRate) || 0)"
              :color="utilizationColor(row.utilizationRate)"
              :stroke-width="10"
              :format="() => `${row.utilizationRate}%`"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" align="center">
          <template #default>
            <el-button type="primary" link size="small" @click="router.push('/admin/schedules')">
              查看排班
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import {
  Refresh,
  Document,
  CircleCheck,
  ChatDotRound,
  Cpu,
  Calendar,
  OfficeBuilding,
  Search
} from '@element-plus/icons-vue'
import { adminApi } from '@/api/admin'
import { showApiError } from '@/api'
import { formatMoney } from '@/utils/payment'

type RangeKey = 'recent' | 'past7' | 'week'

interface SummaryStats {
  totalAppointments: number
  paidAppointments: number
  completedAppointments: number
  inProgressAppointments: number
  unpaidAppointments: number
  cancelledAppointments: number
  todayAppointments: number
  paymentRate: number
  completionRate: number
  departmentCount: number
  activeDoctorCount: number
  totalDoctorCount: number
  patientCount: number
  medicineCount: number
  consultationCount: number
  completedConsultationCount: number
  aiDiagnosisCount: number
  upcomingCapacity: number
  upcomingReserved: number
  upcomingUtilizationRate: number
  totalRevenue: number
  todayRevenue: number
  refundedAmount: number
  refundedAppointments: number
}

interface TrendPoint {
  date: string
  label: string
  total: number
  paid: number
  completed: number
  revenue: number
}

interface StatusItem {
  status: string
  label: string
  count: number
}

interface DepartmentStatItem {
  deptId: number
  deptName: string
  doctorCount: number
  appointmentCount: number
  paidCount: number
  revenue: number
  upcomingCapacity: number
  upcomingReserved: number
  utilizationRate: number
}

interface PeriodItem {
  period: string
  label: string
  count: number
}

interface TitleItem {
  title: string
  count: number
}

interface StatisticsOverview {
  range: RangeKey
  summary: SummaryStats
  trend: TrendPoint[]
  statusDistribution: StatusItem[]
  departmentStats: DepartmentStatItem[]
  periodDistribution: PeriodItem[]
  titleDistribution: TitleItem[]
}

const createEmptyOverview = (): StatisticsOverview => ({
  range: 'recent',
  summary: {
    totalAppointments: 0,
    paidAppointments: 0,
    completedAppointments: 0,
    inProgressAppointments: 0,
    unpaidAppointments: 0,
    cancelledAppointments: 0,
    todayAppointments: 0,
    paymentRate: 0,
    completionRate: 0,
    departmentCount: 0,
    activeDoctorCount: 0,
    totalDoctorCount: 0,
    patientCount: 0,
    medicineCount: 0,
    consultationCount: 0,
    completedConsultationCount: 0,
    aiDiagnosisCount: 0,
    upcomingCapacity: 0,
    upcomingReserved: 0,
    upcomingUtilizationRate: 0,
    totalRevenue: 0,
    todayRevenue: 0,
    refundedAmount: 0,
    refundedAppointments: 0
  },
  trend: [],
  statusDistribution: [],
  departmentStats: [],
  periodDistribution: [
    { period: 'AM', label: '上午门诊', count: 0 },
    { period: 'PM', label: '下午门诊', count: 0 }
  ],
  titleDistribution: []
})

const router = useRouter()
const range = ref<RangeKey>('recent')
const loading = ref(false)
const lastUpdated = ref('')
const deptKeyword = ref('')
const overview = ref<StatisticsOverview>(createEmptyOverview())

const trendChartRef = ref<HTMLElement | null>(null)
const statusChartRef = ref<HTMLElement | null>(null)
const deptChartRef = ref<HTMLElement | null>(null)
const titleChartRef = ref<HTMLElement | null>(null)

let trendChart: echarts.ECharts | null = null
let statusChart: echarts.ECharts | null = null
let deptChart: echarts.ECharts | null = null
let titleChart: echarts.ECharts | null = null

const todayLabel = computed(() =>
  new Date().toLocaleDateString('zh-CN', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long'
  })
)

const rangeDesc = computed(() => {
  if (range.value === 'past7') return '过去 7 天（含今日）每日预约与支付趋势'
  if (range.value === 'week') return '本周一至周日每日预约与支付趋势'
  return '过去 6 天至未来 7 天（共 14 天）历史就诊与预约热度全景'
})

const topDepartments = computed(() => overview.value.departmentStats.slice(0, 10))

const averageFeePerPaid = computed(() => {
  const paid = Number(overview.value.summary.paidAppointments || 0)
  const rev = Number(overview.value.summary.totalRevenue || 0)
  if (paid <= 0) return 0
  return rev / paid
})

const filteredDepartments = computed(() => {
  const kw = deptKeyword.value.trim().toLowerCase()
  if (!kw) return overview.value.departmentStats
  return overview.value.departmentStats.filter(d => d.deptName.toLowerCase().includes(kw))
})

const periodTotal = computed(() =>
  overview.value.periodDistribution.reduce((sum, item) => sum + (item.count || 0), 0)
)

const periodItemsWithPct = computed(() => {
  const total = periodTotal.value
  return overview.value.periodDistribution.map(item => ({
    ...item,
    pct: total > 0 ? Number(((item.count / total) * 100).toFixed(1)) : 0
  }))
})

function rankClass(index: number) {
  if (index === 0) return 'is-gold'
  if (index === 1) return 'is-silver'
  if (index === 2) return 'is-bronze'
  return ''
}

function utilizationColor(rate: number) {
  if (rate >= 80) return '#EF4444'
  if (rate >= 50) return '#F59E0B'
  if (rate >= 20) return '#0EA5E9'
  return '#10B981'
}

function formatNowTime() {
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`
}

function handleResize() {
  trendChart?.resize()
  statusChart?.resize()
  deptChart?.resize()
  titleChart?.resize()
}

function renderTrendChart() {
  if (!trendChartRef.value) return
  if (!trendChart) {
    trendChart = echarts.init(trendChartRef.value)
  }
  const points = overview.value.trend
  const labels = points.map(p => p.label)
  const totals = points.map(p => p.total)
  const paids = points.map(p => p.paid)
  const completeds = points.map(p => p.completed)
  const revenues = points.map(p => Number(p.revenue || 0))

  trendChart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      borderWidth: 0,
      textStyle: { color: '#F8FAFC', fontSize: 13 },
      axisPointer: { type: 'shadow' }
    },
    legend: {
      top: 0,
      right: 8,
      icon: 'roundRect',
      itemWidth: 12,
      itemHeight: 8,
      textStyle: { color: '#64748B', fontSize: 12 }
    },
    grid: { top: 36, right: 56, bottom: 28, left: 40 },
    xAxis: {
      type: 'category',
      data: labels,
      axisLine: { lineStyle: { color: '#E2E8F0' } },
      axisTick: { show: false },
      axisLabel: { color: '#64748B', fontSize: 12 }
    },
    yAxis: [
      {
        type: 'value',
        name: '单数',
        minInterval: 1,
        nameTextStyle: { color: '#94A3B8', fontSize: 11 },
        splitLine: { lineStyle: { color: '#F1F5F9', type: 'dashed' } },
        axisLabel: { color: '#64748B', fontSize: 12 }
      },
      {
        type: 'value',
        name: '营收(元)',
        nameTextStyle: { color: '#D97706', fontSize: 11 },
        splitLine: { show: false },
        axisLabel: { color: '#D97706', fontSize: 11, formatter: '¥{value}' }
      }
    ],
    series: [
      {
        name: '总预约',
        type: 'bar',
        yAxisIndex: 0,
        barMaxWidth: 26,
        data: totals,
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: '#00D4AA' },
            { offset: 1, color: '#0A4F5C' }
          ])
        }
      },
      {
        name: '已支付',
        type: 'line',
        yAxisIndex: 0,
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        data: paids,
        lineStyle: { width: 2.5, color: '#0EA5E9' },
        itemStyle: { color: '#0EA5E9' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(14, 165, 233, 0.2)' },
            { offset: 1, color: 'rgba(14, 165, 233, 0.01)' }
          ])
        }
      },
      {
        name: '已完成',
        type: 'line',
        yAxisIndex: 0,
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        data: completeds,
        lineStyle: { width: 2.5, color: '#10B981' },
        itemStyle: { color: '#10B981' }
      },
      {
        name: '挂号营收(元)',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        symbol: 'diamond',
        symbolSize: 7,
        data: revenues,
        lineStyle: { width: 2.5, type: 'dashed', color: '#F59E0B' },
        itemStyle: { color: '#F59E0B' }
      }
    ]
  }, true)
}

function renderStatusChart() {
  if (!statusChartRef.value || overview.value.summary.totalAppointments === 0) return
  if (!statusChart) {
    statusChart = echarts.init(statusChartRef.value)
  }
  const colorMap: Record<string, string> = {
    COMPLETED: '#10B981',
    PAID: '#0EA5E9',
    IN_PROGRESS: '#00D4AA',
    UNPAID: '#F59E0B',
    CANCELLED: '#94A3B8'
  }
  const pieData = overview.value.statusDistribution.map(item => ({
    name: item.label,
    value: item.count,
    itemStyle: { color: colorMap[item.status] || '#64748B' }
  }))

  statusChart.setOption({
    tooltip: {
      trigger: 'item',
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      borderWidth: 0,
      textStyle: { color: '#F8FAFC', fontSize: 13 },
      formatter: '{b}：{c} 单（{d}%）'
    },
    legend: {
      bottom: 0,
      left: 'center',
      icon: 'circle',
      itemWidth: 9,
      itemHeight: 9,
      itemGap: 12,
      textStyle: { color: '#475569', fontSize: 12 }
    },
    title: {
      text: String(overview.value.summary.totalAppointments),
      subtext: '总预约单',
      left: 'center',
      top: '36%',
      textStyle: { fontSize: 28, fontWeight: 700, color: '#0F172A' },
      subtextStyle: { fontSize: 12, color: '#64748B' }
    },
    series: [
      {
        name: '预约状态',
        type: 'pie',
        radius: ['52%', '74%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: true,
        itemStyle: { borderRadius: 6, borderColor: '#FFFFFF', borderWidth: 2 },
        label: { show: false },
        emphasis: {
          scale: true,
          scaleSize: 6
        },
        data: pieData
      }
    ]
  }, true)
}

function renderDeptChart() {
  if (!deptChartRef.value || topDepartments.value.length === 0) return
  if (!deptChart) {
    deptChart = echarts.init(deptChartRef.value)
  }
  const reversed = [...topDepartments.value].reverse()
  const names = reversed.map(d => d.deptName)
  const totals = reversed.map(d => d.appointmentCount)
  const paids = reversed.map(d => d.paidCount)

  deptChart.setOption({
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      borderWidth: 0,
      textStyle: { color: '#F8FAFC', fontSize: 13 }
    },
    legend: {
      top: 0,
      right: 8,
      icon: 'roundRect',
      itemWidth: 12,
      itemHeight: 8,
      textStyle: { color: '#64748B', fontSize: 12 }
    },
    grid: { top: 30, right: 24, bottom: 20, left: 100 },
    xAxis: {
      type: 'value',
      minInterval: 1,
      splitLine: { lineStyle: { color: '#F1F5F9', type: 'dashed' } },
      axisLabel: { color: '#64748B', fontSize: 12 }
    },
    yAxis: {
      type: 'category',
      data: names,
      axisLine: { lineStyle: { color: '#E2E8F0' } },
      axisTick: { show: false },
      axisLabel: { color: '#334155', fontSize: 12, fontWeight: 500 }
    },
    series: [
      {
        name: '累计预约',
        type: 'bar',
        barMaxWidth: 14,
        data: totals,
        itemStyle: {
          borderRadius: [0, 6, 6, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
            { offset: 0, color: '#0A4F5C' },
            { offset: 1, color: '#00D4AA' }
          ])
        }
      },
      {
        name: '已支付',
        type: 'bar',
        barMaxWidth: 14,
        data: paids,
        itemStyle: {
          borderRadius: [0, 6, 6, 0],
          color: '#38BDF8'
        }
      }
    ]
  }, true)
}

function renderTitleChart() {
  if (!titleChartRef.value || overview.value.titleDistribution.length === 0) return
  if (!titleChart) {
    titleChart = echarts.init(titleChartRef.value)
  }
  const palette = ['#0A4F5C', '#00B08D', '#0EA5E9', '#8B5CF6', '#F59E0B']
  const data = overview.value.titleDistribution.map((t, i) => ({
    name: t.title,
    value: t.count,
    itemStyle: { color: palette[i % palette.length] }
  }))

  titleChart.setOption({
    tooltip: {
      trigger: 'item',
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      borderWidth: 0,
      textStyle: { color: '#F8FAFC', fontSize: 13 },
      formatter: '{b}：{c} 人（{d}%）'
    },
    legend: {
      orient: 'vertical',
      right: 6,
      top: 'middle',
      icon: 'circle',
      itemWidth: 8,
      itemHeight: 8,
      textStyle: { color: '#475569', fontSize: 12 }
    },
    series: [
      {
        name: '医师职称',
        type: 'pie',
        radius: ['48%', '76%'],
        center: ['34%', '50%'],
        itemStyle: { borderRadius: 5, borderColor: '#FFFFFF', borderWidth: 2 },
        label: { show: false },
        data
      }
    ]
  }, true)
}

async function renderAllCharts() {
  await nextTick()
  renderTrendChart()
  renderStatusChart()
  renderDeptChart()
  renderTitleChart()
  handleResize()
}

async function loadData() {
  loading.value = true
  try {
    const res = await adminApi.getStatisticsOverview({ range: range.value })
    if (res?.data) {
      overview.value = res.data
    }
    lastUpdated.value = formatNowTime()
  } catch (e) {
    showApiError(e, '加载统计看板数据失败')
  } finally {
    loading.value = false
    await renderAllCharts()
  }
}

function onRangeChange() {
  loadData()
}

onMounted(() => {
  window.addEventListener('resize', handleResize)
  loadData()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  trendChart?.dispose()
  statusChart?.dispose()
  deptChart?.dispose()
  titleChart?.dispose()
  trendChart = null
  statusChart = null
  deptChart = null
  titleChart = null
})
</script>

<style scoped>
.statistics-page {
  padding-bottom: 24px;
}

.page-sub {
  margin-top: 4px;
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.refresh-time {
  color: var(--sm-text-muted);
  font-family: var(--sm-font-mono);
  font-size: 12px;
}

.head-controls {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

/* ---------- KPI Row ---------- */
.kpi-row {
  margin-bottom: 4px;
}

.kpi-card {
  margin-bottom: 16px;
  padding: 20px 18px 16px;
  min-height: 126px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.kpi-card .label {
  font-size: 13px;
  margin-bottom: 8px;
  padding-right: 44px;
}

.kpi-card .value {
  font-size: 28px;
  font-weight: 700;
  line-height: 1.15;
  margin-bottom: 10px;
}

.kpi-card .unit {
  font-size: 15px;
  font-weight: 600;
  opacity: 0.78;
}

.kpi-card .icon {
  width: 40px;
  height: 40px;
  font-size: 20px;
  right: 16px;
  top: 16px;
}

.kpi-sub {
  font-size: 12px;
  color: var(--sm-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.kpi-sub strong {
  color: var(--sm-text-secondary);
  font-weight: 600;
}

.kpi-success::before {
  background: linear-gradient(90deg, #10B981, #34D399);
}

.kpi-info::before {
  background: linear-gradient(90deg, #0EA5E9, #38BDF8);
}

.kpi-accent::before {
  background: linear-gradient(90deg, #00D4AA, #0A4F5C);
}

.kpi-warning::before {
  background: linear-gradient(90deg, #F59E0B, #FBBF24);
}

.kpi-purple::before {
  background: linear-gradient(90deg, #7C3AED, #A78BFA);
}

/* ---------- Chart Cards ---------- */
.chart-row {
  margin-bottom: 20px;
}

.panel-card {
  height: 100%;
  margin-bottom: 16px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.card-title-group {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--sm-text);
}

.card-desc {
  font-size: 12px;
  font-weight: 400;
  color: var(--sm-text-muted);
}

.card-meta {
  font-size: 12px;
  font-weight: 500;
  color: var(--sm-text-muted);
}

.chart-canvas {
  width: 100%;
}

.chart-lg {
  height: 310px;
}

.chart-md {
  height: 340px;
}

.chart-sm {
  height: 165px;
}

.chart-empty {
  height: 310px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.chart-empty-sm {
  height: 165px;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* ---------- Period & Title Structure Card ---------- */
.sub-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text-secondary);
  margin-bottom: 12px;
}

.sub-total {
  font-size: 12px;
  font-weight: 500;
  color: var(--sm-text-muted);
}

.period-bars {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.period-item-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
  margin-bottom: 6px;
}

.period-name {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: var(--sm-text);
  font-weight: 500;
}

.period-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.period-dot.is-am {
  background: #0EA5E9;
}

.period-dot.is-pm {
  background: #00B08D;
}

.period-val {
  font-size: 12px;
  color: var(--sm-text-secondary);
}

.period-track {
  width: 100%;
  height: 10px;
  background: #F1F5F9;
  border-radius: 999px;
  overflow: hidden;
}

.period-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.45s ease;
}

.period-fill.is-am {
  background: linear-gradient(90deg, #0284C7, #38BDF8);
}

.period-fill.is-pm {
  background: linear-gradient(90deg, #0A4F5C, #00D4AA);
}

.section-divider {
  height: 1px;
  background: var(--sm-border-light);
  margin: 18px 0 14px;
}

/* ---------- Department Table ---------- */
.table-card {
  margin-bottom: 0;
}

.rank-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  font-size: 12px;
  font-weight: 700;
  background: #F1F5F9;
  color: #64748B;
}

.rank-badge.is-gold {
  background: #FEF3C7;
  color: #B45309;
}

.rank-badge.is-silver {
  background: #E2E8F0;
  color: #334155;
}

.rank-badge.is-bronze {
  background: #FFEDD5;
  color: #C2410C;
}

.dept-name-cell {
  font-weight: 600;
  color: var(--sm-text);
}

.num-primary {
  color: var(--sm-primary);
}

.num-success {
  color: var(--sm-success);
  font-weight: 600;
}

.num-revenue {
  color: #b45309;
  font-weight: 700;
  font-family: var(--sm-font-mono, monospace);
}

.revenue-row {
  margin-bottom: 20px;
}

.revenue-banner {
  padding: 16px 22px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  border-left: 4px solid #f59e0b;
}

.revenue-banner.is-refund {
  border-left-color: #64748b;
}

.rev-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.rev-label {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.rev-val {
  font-size: 20px;
  font-weight: 800;
  color: var(--sm-text);
  font-family: var(--sm-font-mono, monospace);
}

.rev-val.is-primary {
  color: #b45309;
}

.rev-val.is-today {
  color: var(--sm-primary);
}

.rev-val.is-refund-val {
  color: #64748b;
}

.rev-divider {
  width: 1px;
  height: 32px;
  background: var(--sm-border-light);
}

.slot-text {
  font-family: var(--sm-font-mono);
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.slot-text strong {
  color: var(--sm-text);
}

@media (min-width: 1200px) {
  .panel-card {
    margin-bottom: 0;
  }
}
</style>
