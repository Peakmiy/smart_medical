<template>
<div class="dashboard-page sm-fade-up">
  <div class="dashboard-header">
    <div>
      <h1 class="dashboard-title">医生工作台</h1>
      <p class="dashboard-subtitle">{{ today }} · 祝您工作顺利</p>
    </div>
    <div class="header-actions">
      <el-button type="primary" :icon="Calendar" @click="$router.push('/doctor/schedules')">管理排班</el-button>
    </div>
  </div>

  <el-row :gutter="20" class="stat-row">
    <el-col :xs="24" :sm="8">
      <div class="sm-stat-card">
        <div class="label">今日预约</div>
        <div class="value" style="color: var(--sm-primary)">{{stats.today}}</div>
        <div class="icon" style="background: #E8F7FA; color: var(--sm-primary)">
          <el-icon><Calendar /></el-icon>
        </div>
      </div>
    </el-col>
    <el-col :xs="24" :sm="8">
      <div class="sm-stat-card">
        <div class="label">已完成</div>
        <div class="value" style="color: var(--sm-success)">{{stats.completed}}</div>
        <div class="icon" style="background: #ECFDF5; color: var(--sm-success)">
          <el-icon><CircleCheck /></el-icon>
        </div>
      </div>
    </el-col>
    <el-col :xs="24" :sm="8">
      <div class="sm-stat-card">
        <div class="label">待就诊</div>
        <div class="value" style="color: var(--sm-warning)">{{stats.pending}}</div>
        <div class="icon" style="background: #FFFBEB; color: #D97706">
          <el-icon><Timer /></el-icon>
        </div>
      </div>
    </el-col>
  </el-row>

  <el-row :gutter="20" class="content-row">
    <el-col :xs="24" :lg="16">
      <el-card class="chart-card">
        <template #header>
          <div class="card-header">
            <span>近7天预约趋势</span>
            <el-tag type="info" effect="plain" size="small">实时</el-tag>
          </div>
        </template>
        <div ref="trendChart" class="chart-area"></div>
      </el-card>
    </el-col>
    <el-col :xs="24" :lg="8">
      <el-card class="quick-card">
        <template #header>
          <span>快捷入口</span>
        </template>
        <div class="quick-list">
          <div class="quick-item" @click="$router.push('/doctor/appointments')">
            <div class="quick-icon" style="background: #E8F7FA; color: var(--sm-primary)"><el-icon><List /></el-icon></div>
            <span>预约管理</span>
            <el-icon class="quick-arrow"><ArrowRight /></el-icon>
          </div>
          <div class="quick-item" @click="$router.push('/doctor/consultations')">
            <div class="quick-icon" style="background: #ECFDF5; color: var(--sm-success)"><el-icon><ChatDotRound /></el-icon></div>
            <span>问诊管理</span>
            <el-icon class="quick-arrow"><ArrowRight /></el-icon>
          </div>
          <div class="quick-item" @click="$router.push('/doctor/profile')">
            <div class="quick-icon" style="background: #EFF6FF; color: var(--sm-info)"><el-icon><User /></el-icon></div>
            <span>个人信息</span>
            <el-icon class="quick-arrow"><ArrowRight /></el-icon>
          </div>
        </div>
      </el-card>
    </el-col>
  </el-row>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted,onBeforeUnmount,computed} from 'vue'
import {doctorApi} from '@/api/doctor'
import { subscribeNotifications } from '@/utils/notificationSocket'
import * as echarts from 'echarts'
import { Calendar, CircleCheck, Timer, List, ChatDotRound, User, ArrowRight } from '@element-plus/icons-vue'

const stats=ref({today:0,completed:0,pending:0})
const trendChart = ref<HTMLElement | null>(null)
let chartInstance: echarts.ECharts | null = null
const handleResize = () => chartInstance?.resize()

const today = computed(() => {
  return new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric', weekday: 'long' })
})

function initChart(data: number[]) {
  if(!trendChart.value) return
  if(chartInstance) {
    chartInstance.dispose()
  }
  chartInstance = echarts.init(trendChart.value)
  const option = {
    grid: { top: 20, right: 20, bottom: 24, left: 36 },
    tooltip: { trigger: 'axis' },
    xAxis: {
      type: 'category',
      data: ['周一','周二','周三','周四','周五','周六','周日'],
      axisLine: { lineStyle: { color: '#E2E8F0' } },
      axisLabel: { color: '#64748B' }
    },
    yAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: '#F1F5F9' } },
      axisLabel: { color: '#64748B' }
    },
    series: [{
      data,
      type: 'line',
      smooth: true,
      symbolSize: 8,
      lineStyle: { color: '#0A4F5C', width: 3 },
      itemStyle: { color: '#0A4F5C', borderWidth: 2, borderColor: '#fff' },
      areaStyle: {
        color: new (echarts as any).graphic.LinearGradient(0,0,0,1,[
          { offset: 0, color: 'rgba(10,79,92,0.2)' },
          { offset: 1, color: 'rgba(10,79,92,0)' }
        ])
      }
    }]
  }
  chartInstance.setOption(option)
  window.removeEventListener('resize', handleResize)
  window.addEventListener('resize', handleResize)
}

async function loadDashboard() {
  try{
    const r=await doctorApi.getAppointments({page:1,size:1000})
    const records=r.data.records || []
    const now = new Date()
    const todayStr = `${now.getFullYear()}-${String(now.getMonth()+1).padStart(2,'0')}-${String(now.getDate()).padStart(2,'0')}`
    stats.value.today=records.filter((r:any)=>r.appointmentDate===todayStr).length
    stats.value.completed=records.filter((r:any)=>r.status==='COMPLETED').length
    stats.value.pending=records.filter((r:any)=>r.status==='PAID').length
    const trendRes = await doctorApi.getAppointmentTrend()
    initChart(trendRes.data || [0,0,0,0,0,0,0])
  }catch(e){
    console.error('[DoctorDashboard] load failed:', e)
    initChart([0,0,0,0,0,0,0])
  }
}

let unsubscribe: (() => void) | null = null
const handleVisibilityChange = () => {
  if (!document.hidden) loadDashboard()
}

onMounted(() => {
  loadDashboard()
  unsubscribe = subscribeNotifications('DOCTOR', evt => {
    if (
      evt.event === 'APPOINTMENT_CREATED' ||
      evt.event === 'APPOINTMENT_PAID' ||
      evt.event === 'APPOINTMENT_CANCELLED'
    ) {
      loadDashboard()
    }
  })
  document.addEventListener('visibilitychange', handleVisibilityChange)
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribe = null
  document.removeEventListener('visibilitychange', handleVisibilityChange)
  window.removeEventListener('resize', handleResize)
  chartInstance?.dispose()
  chartInstance = null
})
</script>

<style scoped>
.dashboard-page {
  padding-bottom: 24px;
}

.dashboard-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;
}

.dashboard-title {
  font-size: 24px;
  font-weight: 700;
  color: var(--sm-text);
  margin-bottom: 4px;
}

.dashboard-subtitle {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.stat-row {
  margin-bottom: 24px;
}

.content-row {
  margin-bottom: 24px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.chart-card {
  margin-bottom: 20px;
}

.chart-area {
  width: 100%;
  height: 280px;
}

.quick-card {
  margin-bottom: 20px;
}

.quick-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.quick-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border-radius: var(--sm-radius);
  cursor: pointer;
  transition: all 0.2s;
  border: 1px solid transparent;
}

.quick-item:hover {
  background: var(--sm-bg);
  border-color: var(--sm-border);
}

.quick-icon {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
}

.quick-item span {
  flex: 1;
  font-size: 14px;
  color: var(--sm-text);
  font-weight: 500;
}

.quick-arrow {
  color: var(--sm-text-muted);
}

@media (min-width: 992px) {
  .chart-card, .quick-card {
    margin-bottom: 0;
    height: 100%;
  }
}
</style>
