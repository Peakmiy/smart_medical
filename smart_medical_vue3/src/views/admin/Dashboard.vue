<template>
<div class="dashboard-page sm-fade-up">
  <div class="dashboard-header">
    <div>
      <h1 class="dashboard-title">管理仪表盘</h1>
      <p class="dashboard-subtitle">{{ today }} · 智慧医疗运营概览</p>
    </div>
    <div class="header-actions">
      <el-button type="primary" :icon="TrendCharts" @click="$router.push('/admin/statistics')">查看统计</el-button>
    </div>
  </div>

  <el-row :gutter="20" class="stat-row">
    <el-col :xs="24" :sm="8">
      <div class="sm-stat-card">
        <div class="label">总预约数</div>
        <div class="value" style="color: var(--sm-primary)">{{stats.total||0}}</div>
        <div class="icon" style="background: #E8F7FA; color: var(--sm-primary)">
          <el-icon><Document /></el-icon>
        </div>
      </div>
    </el-col>
    <el-col :xs="24" :sm="8">
      <div class="sm-stat-card">
        <div class="label">已支付预约</div>
        <div class="value" style="color: var(--sm-success)">{{stats.paid||0}}</div>
        <div class="icon" style="background: #ECFDF5; color: var(--sm-success)">
          <el-icon><CircleCheck /></el-icon>
        </div>
      </div>
    </el-col>
    <el-col :xs="24" :sm="8">
      <div class="sm-stat-card">
        <div class="label">转化率</div>
        <div class="value" style="color: var(--sm-info)">{{conversionRate}}%</div>
        <div class="icon" style="background: #EFF6FF; color: var(--sm-info)">
          <el-icon><TrendCharts /></el-icon>
        </div>
      </div>
    </el-col>
  </el-row>

  <el-row :gutter="20" class="content-row">
    <el-col :xs="24" :lg="16">
      <el-card class="chart-card">
        <template #header>
          <div class="card-header">
            <span>预约趋势分析</span>
            <el-tag type="info" effect="plain" size="small">本周</el-tag>
          </div>
        </template>
        <div ref="trendChart" class="chart-area"></div>
      </el-card>
    </el-col>
    <el-col :xs="24" :lg="8">
      <el-card class="quick-card">
        <template #header>
          <span>快捷管理</span>
        </template>
        <div class="quick-list">
          <div class="quick-item" @click="$router.push('/admin/departments')">
            <div class="quick-icon" style="background: #E8F7FA; color: var(--sm-primary)"><el-icon><OfficeBuilding /></el-icon></div>
            <span>科室管理</span>
            <el-icon class="quick-arrow"><ArrowRight /></el-icon>
          </div>
          <div class="quick-item" @click="$router.push('/admin/doctors')">
            <div class="quick-icon" style="background: #ECFDF5; color: var(--sm-success)"><el-icon><UserFilled /></el-icon></div>
            <span>医生管理</span>
            <el-icon class="quick-arrow"><ArrowRight /></el-icon>
          </div>
          <div class="quick-item" @click="$router.push('/admin/patients')">
            <div class="quick-icon" style="background: #F3E8FF; color: #9333EA"><el-icon><Avatar /></el-icon></div>
            <span>患者管理</span>
            <el-icon class="quick-arrow"><ArrowRight /></el-icon>
          </div>
          <div class="quick-item" @click="$router.push('/admin/medicines')">
            <div class="quick-icon" style="background: #FFFBEB; color: #D97706"><el-icon><FirstAidKit /></el-icon></div>
            <span>药品管理</span>
            <el-icon class="quick-arrow"><ArrowRight /></el-icon>
          </div>
        </div>
      </el-card>
    </el-col>
  </el-row>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted,onBeforeUnmount,computed} from "vue";
import {adminApi} from "@/api/admin";
import * as echarts from 'echarts'
import { Document, CircleCheck, TrendCharts, OfficeBuilding, UserFilled, Avatar, FirstAidKit, ArrowRight } from '@element-plus/icons-vue'

const stats=ref({total:0,paid:0});
const trendChart = ref<HTMLElement | null>(null)
let chartInstance: echarts.ECharts | null = null
const handleResize = () => chartInstance?.resize()

const today = computed(() => {
  return new Date().toLocaleDateString('zh-CN', { year: 'numeric', month: 'long', day: 'numeric', weekday: 'long' })
})

const conversionRate = computed(() => {
  if(!stats.value.total) return 0
  return ((stats.value.paid / stats.value.total) * 100).toFixed(1)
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
      type: 'bar',
      barWidth: '40%',
      itemStyle: {
        borderRadius: [6, 6, 0, 0],
        color: new (echarts as any).graphic.LinearGradient(0,0,0,1,[
          { offset: 0, color: '#00D4AA' },
          { offset: 1, color: '#0A4F5C' }
        ])
      }
    }]
  }
  chartInstance.setOption(option)
  window.removeEventListener('resize', handleResize)
  window.addEventListener('resize', handleResize)
}

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  chartInstance?.dispose()
  chartInstance = null
})

onMounted(
    async()=>{
        try{
            const r=await adminApi.getAppointmentStats();
            console.log('[AdminDashboard] stats res:', r)
            console.log('[AdminDashboard] stats data:', r.data)
            stats.value=r.data
            const trendRes = await adminApi.getAppointmentTrend();
            console.log('[AdminDashboard] trend data:', trendRes.data)
            initChart(trendRes.data || [0,0,0,0,0,0,0])
        }catch(e){
          console.error('[AdminDashboard] load failed:', e)
          initChart([0,0,0,0,0,0,0])
        }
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
