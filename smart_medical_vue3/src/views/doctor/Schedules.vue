<template>
  <div class="doc-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>我的排班</h1>
        <p>配置出诊日期、时段与号源数量，支持编辑调号、停诊联动与按周批量排班</p>
      </div>
      <div class="head-actions">
        <el-button type="primary" :icon="Plus" @click="showAdd = true">添加排班</el-button>
        <el-button plain :icon="Calendar" @click="showBatch = true">批量排班</el-button>
      </div>
    </div>

    <div class="table-card sm-surface-card">
      <div class="filter-bar">
        <el-date-picker
          v-model="filterDate"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="按出诊日期筛选"
          clearable
          style="width: 180px"
          @change="handleFilterChange"
        />
        <el-select
          v-model="filterStatus"
          placeholder="排班状态"
          clearable
          style="width: 140px"
          @change="handleFilterChange"
        >
          <el-option label="正常出诊" :value="1" />
          <el-option label="已停诊" :value="0" />
        </el-select>
        <el-button plain @click="resetFilters" :disabled="!filterDate && filterStatus === undefined">
          重置筛选
        </el-button>
      </div>

      <el-table :data="schedules" v-loading="loading" stripe style="width: 100%">
        <el-table-column prop="scheduleDate" label="出诊日期" min-width="130">
          <template #default="{ row }">
            <strong>{{ row.scheduleDate }}</strong>
          </template>
        </el-table-column>
        <el-table-column prop="period" label="出诊时段" width="110">
          <template #default="{ row }">
            <el-tag :type="isMorning(row.period) ? 'primary' : 'warning'" effect="light">
              {{ formatPeriod(row.period) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="maxPatients" label="总号源数" width="100" align="center" />
        <el-table-column prop="reservedCount" label="已预约数" width="100" align="center" />
        <el-table-column label="号源使用率" min-width="170">
          <template #default="{ row }">
            <div class="usage-cell">
              <el-progress
                :percentage="calcPercent(row)"
                :stroke-width="7"
                :color="row.status === 0 ? '#CBD5E1' : (calcPercent(row) >= 100 ? '#94A3B8' : '#00B08D')"
                style="flex: 1"
              />
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" effect="light" size="small">
              {{ row.status === 1 ? '正常出诊' : '已停诊' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button
                size="small"
                type="primary"
                plain
                :disabled="isPastDate(row.scheduleDate)"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="row.status === 1"
                size="small"
                type="warning"
                plain
                :disabled="isPastDate(row.scheduleDate)"
                @click="openSuspend(row)"
              >
                停诊
              </el-button>
              <el-button
                v-else
                size="small"
                type="success"
                plain
                :disabled="isPastDate(row.scheduleDate)"
                @click="resumeSchedule(row)"
              >
                恢复
              </el-button>
              <el-button
                size="small"
                type="danger"
                plain
                @click="deleteOne(row)"
              >
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next, jumper"
          background
          @size-change="load"
          @current-change="load"
        />
      </div>
    </div>

    <!-- 单次添加排班弹窗 -->
    <el-dialog v-model="showAdd" title="添加单次排班" width="440px" append-to-body>
      <el-form :model="form" label-width="92px">
        <el-form-item label="出诊日期">
          <el-date-picker
            v-model="form.scheduleDate"
            type="date"
            value-format="YYYY-MM-DD"
            :disabled-date="disablePastDates"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="出诊时段">
          <el-select v-model="form.period" style="width: 100%">
            <el-option label="上午" value="AM" />
            <el-option label="下午" value="PM" />
          </el-select>
        </el-form-item>
        <el-form-item label="最大号源数">
          <el-input-number v-model="form.maxPatients" :min="1" :max="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showAdd = false">取消</el-button>
        <el-button type="primary" @click="addSchedule">保存排班</el-button>
      </template>
    </el-dialog>

    <!-- 编辑排班弹窗 -->
    <el-dialog v-model="showEdit" title="编辑我的排班" width="460px" append-to-body>
      <el-alert
        v-if="editLocked"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 16px"
        title="该排班存在有效预约，出诊日期与时段已锁定，仅支持调整最大号源数。"
      />
      <el-form :model="editForm" label-width="92px">
        <el-form-item label="出诊日期">
          <el-date-picker
            v-model="editForm.scheduleDate"
            type="date"
            value-format="YYYY-MM-DD"
            :disabled-date="disablePastDates"
            :disabled="editLocked"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="出诊时段">
          <el-select v-model="editForm.period" style="width: 100%" :disabled="editLocked">
            <el-option label="上午" value="AM" />
            <el-option label="下午" value="PM" />
          </el-select>
        </el-form-item>
        <el-form-item label="最大号源数">
          <el-input-number
            v-model="editForm.maxPatients"
            :min="Math.max(1, editReservedCount)"
            :max="500"
          />
          <span v-if="editReservedCount > 0" class="field-hint">
            当前已预约 {{ editReservedCount }} 人
          </span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showEdit = false">取消</el-button>
        <el-button type="primary" :loading="savingEdit" @click="submitEdit">保存修改</el-button>
      </template>
    </el-dialog>

    <!-- 停诊确认弹窗 -->
    <el-dialog v-model="showSuspend" title="停诊确认" width="480px" append-to-body>
      <div v-if="suspendTarget" v-loading="impactLoading">
        <p class="suspend-summary">
          即将停诊：<strong>{{ suspendTarget.scheduleDate }} {{ formatPeriod(suspendTarget.period) }}</strong>
        </p>

        <el-alert
          v-if="suspendImpact && !suspendImpact.canSuspend"
          type="error"
          :closable="false"
          show-icon
          :title="suspendImpact.blockReason || '当前排班暂不可停诊'"
          style="margin-bottom: 14px"
        />

        <el-alert
          v-else-if="suspendImpact"
          :type="totalCancellableImpact > 0 ? 'warning' : 'info'"
          :closable="false"
          show-icon
          style="margin-bottom: 14px"
        >
          <template #title>
            <span v-if="totalCancellableImpact > 0">
              停诊将自动取消 {{ totalCancellableImpact }} 条未开诊预约（待支付 {{ suspendImpact.unpaidCount }} 条、已支付 {{ suspendImpact.paidCount }} 条，其中 {{ suspendImpact.refundableCount }} 条将自动原路退款），并实时通知受影响患者。
            </span>
            <span v-else>
              该排班当前无未开诊预约，停诊后将立即停止患者挂号。
            </span>
          </template>
        </el-alert>

        <p v-if="suspendImpact && suspendImpact.completedCount > 0" class="completed-hint">
          注：已有 {{ suspendImpact.completedCount }} 条已完成就诊记录不受影响。
        </p>

        <el-form label-position="top">
          <el-form-item label="停诊原因（可选，将展示给患者并写入取消记录）">
            <el-input
              v-model="suspendReason"
              type="textarea"
              :rows="3"
              maxlength="180"
              show-word-limit
              placeholder="例如：临时外出学术会议 / 门诊调休（留空将使用默认停诊文案）"
              :disabled="Boolean(suspendImpact && !suspendImpact.canSuspend)"
            />
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="showSuspend = false">取消</el-button>
        <el-button
          type="warning"
          :loading="suspending"
          :disabled="impactLoading || Boolean(suspendImpact && !suspendImpact.canSuspend)"
          @click="confirmSuspend"
        >
          确认停诊
        </el-button>
      </template>
    </el-dialog>

    <!-- 批量添加排班弹窗 -->
    <el-dialog v-model="showBatch" title="按周批量添加排班" width="500px" append-to-body>
      <el-form :model="batch" label-width="92px">
        <el-form-item label="开始日期">
          <el-date-picker
            v-model="batch.startDate"
            type="date"
            value-format="YYYY-MM-DD"
            :disabled-date="disablePastDates"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="结束日期">
          <el-date-picker
            v-model="batch.endDate"
            type="date"
            value-format="YYYY-MM-DD"
            :disabled-date="disablePastDates"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="每周重复">
          <el-checkbox-group v-model="batch.weekDays">
            <el-checkbox :value="1">周一</el-checkbox>
            <el-checkbox :value="2">周二</el-checkbox>
            <el-checkbox :value="3">周三</el-checkbox>
            <el-checkbox :value="4">周四</el-checkbox>
            <el-checkbox :value="5">周五</el-checkbox>
            <el-checkbox :value="6">周六</el-checkbox>
            <el-checkbox :value="7">周日</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item label="出诊时段">
          <el-select v-model="batch.period" style="width: 100%">
            <el-option label="上午" value="AM" />
            <el-option label="下午" value="PM" />
          </el-select>
        </el-form-item>
        <el-form-item label="最大号源数">
          <el-input-number v-model="batch.maxPatients" :min="1" :max="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showBatch = false">取消</el-button>
        <el-button type="primary" @click="doBatch">确认生成</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Calendar } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { doctorApi } from '@/api/doctor'
import { subscribeNotifications } from '@/utils/notificationSocket'
import { getLocalTodayStr } from '@/utils/scheduleCalendar'

interface ScheduleImpact {
  scheduleId: number
  unpaidCount: number
  paidCount: number
  refundableCount: number
  inProgressCount: number
  completedCount: number
  canSuspend: boolean
  blockReason?: string | null
}

const todayStr = getLocalTodayStr()
const schedules = ref<any[]>([])
const loading = ref(false)
const filterDate = ref<string | null>(null)
const filterStatus = ref<number | undefined>(undefined)

const showAdd = ref(false)
const showBatch = ref(false)
const form = ref({ scheduleDate: '', period: 'AM', maxPatients: 20 })
const batch = ref({ startDate: '', endDate: '', weekDays: [1, 2, 3, 4, 5], period: 'AM', maxPatients: 20 })
const page = ref(1)
const size = ref(10)
const total = ref(0)

// 编辑排班弹窗
const showEdit = ref(false)
const editId = ref<number | null>(null)
const editReservedCount = ref(0)
const savingEdit = ref(false)
const editForm = ref({ scheduleDate: '', period: 'AM', maxPatients: 20 })
const editLocked = computed(() => editReservedCount.value > 0)

// 停诊弹窗
const showSuspend = ref(false)
const suspendTarget = ref<any | null>(null)
const suspendImpact = ref<ScheduleImpact | null>(null)
const impactLoading = ref(false)
const suspendReason = ref('')
const suspending = ref(false)

const totalCancellableImpact = computed(() => {
  if (!suspendImpact.value) return 0
  return (suspendImpact.value.unpaidCount || 0) + (suspendImpact.value.paidCount || 0)
})

function isMorning(period?: string) {
  const p = String(period || '').toUpperCase()
  return p === 'AM' || p === 'MORNING' || p.includes('上午')
}

function isPastDate(dateStr?: string) {
  return Boolean(dateStr && dateStr < todayStr)
}

function disablePastDates(time: Date) {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return time.getTime() < today.getTime()
}

function formatPeriod(period?: string) {
  if (!period) return '-'
  const p = String(period).toUpperCase()
  if (p === 'AM' || p === 'MORNING') return '上午'
  if (p === 'PM' || p === 'AFTERNOON') return '下午'
  return period
}

function calcPercent(row: any) {
  const max = Number(row.maxPatients || 0)
  if (max <= 0) return 0
  return Math.min(100, Math.round((Number(row.reservedCount || 0) / max) * 100))
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    const params: Record<string, any> = { page: page.value, size: size.value }
    if (filterDate.value) params.scheduleDate = filterDate.value
    if (filterStatus.value === 0 || filterStatus.value === 1) params.status = filterStatus.value
    const r = await doctorApi.getSchedules(params)
    schedules.value = r.data?.records || []
    total.value = r.data?.total || 0
  } catch (e: any) {
    if (!silent) showApiError(e, '加载排班列表失败')
  } finally {
    if (!silent) loading.value = false
  }
}

function handleFilterChange() {
  page.value = 1
  load()
}

function resetFilters() {
  filterDate.value = null
  filterStatus.value = undefined
  page.value = 1
  load()
}

async function addSchedule() {
  if (!form.value.scheduleDate) {
    ElMessage.warning('请选择排班日期')
    return
  }
  try {
    await doctorApi.addSchedule(form.value)
    ElMessage.success('添加成功')
    showAdd.value = false
    page.value = 1
    load()
  } catch (e: any) {
    showApiError(e, '添加排班失败')
  }
}

function openEdit(row: any) {
  editId.value = row.id
  editReservedCount.value = Number(row.reservedCount || 0)
  editForm.value = {
    scheduleDate: row.scheduleDate,
    period: String(row.period || 'AM').toUpperCase(),
    maxPatients: Number(row.maxPatients || 20)
  }
  showEdit.value = true
}

async function submitEdit() {
  if (editId.value === null) return
  if (!editForm.value.scheduleDate) {
    ElMessage.warning('请选择出诊日期')
    return
  }
  savingEdit.value = true
  try {
    const payload: Record<string, any> = {
      maxPatients: editForm.value.maxPatients
    }
    if (!editLocked.value) {
      payload.scheduleDate = editForm.value.scheduleDate
      payload.period = editForm.value.period
    }
    await doctorApi.updateSchedule(editId.value, payload)
    ElMessage.success('排班修改成功')
    showEdit.value = false
    load()
  } catch (e: any) {
    showApiError(e, '修改排班失败')
  } finally {
    savingEdit.value = false
  }
}

async function openSuspend(row: any) {
  suspendTarget.value = row
  suspendImpact.value = null
  suspendReason.value = ''
  showSuspend.value = true
  impactLoading.value = true
  try {
    const r = await doctorApi.getScheduleImpact(row.id)
    suspendImpact.value = r.data || null
  } catch (e: any) {
    showSuspend.value = false
    showApiError(e, '获取停诊影响失败')
  } finally {
    impactLoading.value = false
  }
}

async function confirmSuspend() {
  if (!suspendTarget.value) return
  suspending.value = true
  try {
    const r = await doctorApi.updateSchedule(suspendTarget.value.id, {
      status: 0,
      suspendReason: suspendReason.value.trim() || undefined
    })
    const cancelledCount = Number(r.data?.cancelledCount || 0)
    const refundedCount = Number(r.data?.refundedCount || 0)
    if (cancelledCount > 0) {
      ElMessage.success(
        `排班已停诊，已自动取消 ${cancelledCount} 条预约（含自动退款 ${refundedCount} 条）并通知患者`
      )
    } else {
      ElMessage.success('排班已设为停诊')
    }
    showSuspend.value = false
    load()
  } catch (e: any) {
    showApiError(e, '停诊失败')
  } finally {
    suspending.value = false
  }
}

async function resumeSchedule(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定恢复 ${row.scheduleDate} ${formatPeriod(row.period)} 的出诊排班吗？恢复后患者可重新预约该时段。`,
      '恢复出诊确认',
      {
        confirmButtonText: '确认恢复',
        cancelButtonText: '取消',
        type: 'info'
      }
    )
    await doctorApi.updateSchedule(row.id, { status: 1 })
    ElMessage.success('排班已恢复出诊')
    load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '恢复出诊失败')
    }
  }
}

async function deleteOne(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定要删除 ${row.scheduleDate} ${formatPeriod(row.period)} 的排班吗？存在有效预约的排班无法删除。`,
      '删除排班确认',
      {
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    await doctorApi.deleteSchedule(row.id)
    ElMessage.success('删除成功')
    if (schedules.value.length <= 1 && page.value > 1) {
      page.value -= 1
    }
    load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '删除排班失败')
    }
  }
}

async function doBatch() {
  if (!batch.value.startDate || !batch.value.endDate) {
    ElMessage.warning('请选择开始日期和结束日期')
    return
  }
  if (batch.value.endDate < batch.value.startDate) {
    ElMessage.warning('结束日期不能早于开始日期')
    return
  }
  if (!batch.value.weekDays || batch.value.weekDays.length === 0) {
    ElMessage.warning('请至少选择一个每周重复日期')
    return
  }
  try {
    await doctorApi.batchSchedule(batch.value)
    ElMessage.success('批量添加成功')
    showBatch.value = false
    page.value = 1
    load()
  } catch (e: any) {
    showApiError(e, '批量排班失败')
  }
}

let unsubscribe: (() => void) | null = null

onMounted(() => {
  load()
  unsubscribe = subscribeNotifications('DOCTOR', evt => {
    if (
      evt.event === 'SCHEDULE_SUSPENDED' ||
      evt.event === 'SCHEDULE_UPDATED' ||
      evt.event === 'APPOINTMENT_CREATED' ||
      evt.event === 'APPOINTMENT_CANCELLED'
    ) {
      load(true)
    }
  })
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribe = null
})
</script>

<style scoped>
.head-actions {
  display: flex;
  gap: 10px;
}

.table-card {
  padding: 20px 24px 24px;
}

.filter-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.usage-cell {
  display: flex;
  align-items: center;
  padding-right: 12px;
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.field-hint {
  margin-left: 10px;
  font-size: 12px;
  color: #64748b;
}

.suspend-summary {
  margin: 0 0 12px;
  font-size: 14px;
  color: #1e293b;
}

.completed-hint {
  margin: 0 0 12px;
  font-size: 12.5px;
  color: #64748b;
}

.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}
</style>
