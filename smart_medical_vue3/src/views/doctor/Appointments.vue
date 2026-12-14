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
        </el-tabs>
        <span class="total-badge">共 {{ list.length }} 条记录</span>
      </div>

      <el-table :data="list" v-loading="loading" stripe style="width: 100%">
        <el-table-column prop="id" label="预约编号" width="110">
          <template #default="{ row }">
            <strong>#{{ row.id }}</strong>
          </template>
        </el-table-column>
        <el-table-column prop="appointmentDate" label="就诊日期" min-width="140" />
        <el-table-column prop="period" label="就诊时段" width="120">
          <template #default="{ row }">
            <el-tag effect="plain" size="small">{{ formatPeriod(row.period) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="130">
          <template #default="{ row }">
            <span class="sm-badge" :class="statusClass(row.status)">
              {{ statusText(row.status) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" align="right">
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
import { subscribeNotifications } from '@/utils/notificationSocket'

const router = useRouter()
const tab = ref('')
const list = ref<any[]>([])
const loading = ref(false)

function formatPeriod(period?: string) {
  if (!period) return '-'
  const p = String(period).toUpperCase()
  if (p === 'AM') return '上午'
  if (p === 'PM') return '下午'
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

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const status = tab.value || undefined
    const r = await doctorApi.getAppointments({ status, page: 1, size: 100 })
    list.value = r.data?.records || []
  } catch (e) {
    console.error('[DoctorAppointments] load failed:', e)
  } finally {
    if (!silent) loading.value = false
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
})

watch(tab, () => load())
</script>

<style scoped>
.table-card {
  padding: 12px 24px 24px;
}

.card-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.filter-tabs :deep(.el-tabs__header) {
  margin-bottom: 0;
}

.total-badge {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.no-action {
  color: var(--sm-text-muted);
}
</style>
