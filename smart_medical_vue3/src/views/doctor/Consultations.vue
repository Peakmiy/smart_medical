<template>
  <div class="doc-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>问诊管理</h1>
        <p>进入进行中的在线问诊，填写病历处方并完结诊疗</p>
      </div>
      <el-button plain :icon="Refresh" @click="load()">刷新列表</el-button>
    </div>

    <div class="table-card sm-surface-card">
      <div class="card-toolbar">
        <div class="date-filter-group">
          <span class="filter-label">预约就诊日期</span>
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
        </div>

        <span class="total-badge">共 {{ total }} 条记录</span>
      </div>

      <el-table :data="list" v-loading="loading" stripe style="width: 100%">
        <el-table-column prop="id" label="问诊编号" width="100">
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

        <el-table-column label="预约就诊时间" min-width="175">
          <template #default="{ row }">
            <div v-if="row.appointmentDate" class="appt-date-cell">
              <span>{{ row.appointmentDate }}</span>
              <el-tag v-if="row.appointmentPeriod" effect="plain" size="small">
                {{ formatPeriod(row.appointmentPeriod) }}
              </el-tag>
            </div>
            <span v-else class="muted-text">-</span>
          </template>
        </el-table-column>

        <el-table-column prop="appointmentId" label="关联预约" width="110">
          <template #default="{ row }">
            预约 #{{ row.appointmentId }}
          </template>
        </el-table-column>

        <el-table-column label="问诊状态" width="110">
          <template #default="{ row }">
            <span class="sm-badge" :class="row.status === 'COMPLETED' ? 'sm-badge-success' : 'sm-badge-warning'">
              {{ row.status === 'COMPLETED' ? '已完成' : '进行中' }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="病历与处方" min-width="165">
          <template #default="{ row }">
            <div class="clinical-status-cell">
              <el-tag :type="row.hasMedicalRecord ? 'success' : 'danger'" size="small" effect="light">
                {{ row.hasMedicalRecord ? '已填病历' : '未填病历' }}
              </el-tag>
              <el-tag
                v-if="(row.prescriptionCount ?? 0) > 0"
                :type="rxStatusTagType(row.prescriptionOrderStatus)"
                size="small"
                effect="plain"
              >
                {{ row.prescriptionCount }} 项处方 · {{ rxStatusLabel(row.prescriptionOrderStatus) }}
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="创建时间" min-width="170">
          <template #default="{ row }">
            {{ formatTime(row.createTime) }}
          </template>
        </el-table-column>

        <el-table-column label="操作" width="245" align="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'IN_PROGRESS'"
              type="primary"
              size="small"
              @click="router.push('/doctor/consultation/' + row.appointmentId)"
            >
              {{ row.hasMedicalRecord ? '进入问诊工作台' : '去填写病历' }}
            </el-button>
            <el-tooltip
              v-if="row.status === 'IN_PROGRESS'"
              :disabled="Boolean(row.hasMedicalRecord)"
              content="请先进入工作台填写并保存电子病历后再完成问诊"
              placement="top"
            >
              <span style="display: inline-block; margin-left: 8px">
                <el-button
                  type="success"
                  plain
                  size="small"
                  :disabled="!row.hasMedicalRecord"
                  @click="finish(row)"
                >
                  完成问诊
                </el-button>
              </span>
            </el-tooltip>
            <el-button
              v-else
              plain
              size="small"
              @click="router.push('/doctor/consultation/' + row.appointmentId)"
            >
              查看记录
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { doctorApi } from '@/api/doctor'
import UserAvatar from '@/components/UserAvatar.vue'
import { getLocalTodayStr } from '@/utils/scheduleCalendar'

const router = useRouter()
const todayStr = getLocalTodayStr()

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
  if (!period) return ''
  const p = String(period).toUpperCase()
  if (p === 'AM' || p === 'MORNING') return '上午'
  if (p === 'PM' || p === 'AFTERNOON') return '下午'
  return period
}

function formatTime(t: any) {
  if (!t) return '-'
  if (typeof t === 'string') return t.replace('T', ' ').substring(0, 19)
  return new Date(t).toLocaleString('zh-CN')
}

function setDateFilter(dateVal: string | null) {
  selectedDate.value = dateVal
}

async function load() {
  const requestId = ++latestRequestId
  loading.value = true
  try {
    const params: Record<string, any> = { page: 1, size: 100 }
    if (selectedDate.value) params.appointmentDate = selectedDate.value
    const r = await doctorApi.getConsultations(params)
    if (requestId !== latestRequestId) return
    list.value = r.data?.records || []
    total.value = r.data?.total ?? list.value.length
  } catch (e: any) {
    if (requestId !== latestRequestId) return
    showApiError(e, '问诊列表加载失败')
  } finally {
    if (requestId === latestRequestId) loading.value = false
  }
}

function rxStatusLabel(status?: string) {
  if (status === 'DISPENSED') return '已发药'
  if (status === 'PAID') return '待取药'
  return '待缴费'
}

function rxStatusTagType(status?: string) {
  if (status === 'DISPENSED') return 'success'
  if (status === 'PAID') return 'warning'
  return 'info'
}

async function finish(row: any) {
  if (!row?.hasMedicalRecord) {
    ElMessage.warning('请先进入问诊工作台填写并保存电子病历，再完成问诊')
    router.push('/doctor/consultation/' + row.appointmentId)
    return
  }
  try {
    await ElMessageBox.confirm('确定将本次问诊标记为已完成吗？请确认病历与处方均已核对保存。', '完成问诊', {
      confirmButtonText: '确认完成',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await doctorApi.finishConsultation(row.id)
    ElMessage.success('问诊已完成')
    load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '完成问诊失败')
    }
  }
}

watch(selectedDate, () => load())

onMounted(load)
</script>

<style scoped>
.table-card {
  padding: 18px 24px 24px;
}

.card-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px 16px;
  margin-bottom: 16px;
}

.date-filter-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.filter-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text-secondary);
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

.appt-date-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.muted-text {
  color: var(--sm-text-muted);
}

.clinical-status-cell {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
</style>
