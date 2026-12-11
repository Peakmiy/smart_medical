<template>
  <div class="doc-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>我的排班</h1>
        <p>配置出诊日期、时段与号源数量，支持单次或按周批量排班</p>
      </div>
      <div class="head-actions">
        <el-button type="primary" :icon="Plus" @click="showAdd = true">添加排班</el-button>
        <el-button plain :icon="Calendar" @click="showBatch = true">批量排班</el-button>
      </div>
    </div>

    <div class="table-card sm-surface-card">
      <el-table :data="schedules" v-loading="loading" stripe style="width: 100%">
        <el-table-column prop="scheduleDate" label="出诊日期" min-width="150">
          <template #default="{ row }">
            <strong>{{ row.scheduleDate }}</strong>
          </template>
        </el-table-column>
        <el-table-column prop="period" label="出诊时段" width="130">
          <template #default="{ row }">
            <el-tag :type="isMorning(row.period) ? 'primary' : 'warning'" effect="light">
              {{ formatPeriod(row.period) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="maxPatients" label="总号源数" width="120" align="center" />
        <el-table-column prop="reservedCount" label="已预约数" width="120" align="center" />
        <el-table-column label="号源使用率" min-width="200">
          <template #default="{ row }">
            <div class="usage-cell">
              <el-progress
                :percentage="calcPercent(row)"
                :stroke-width="7"
                :color="calcPercent(row) >= 100 ? '#94A3B8' : '#00B08D'"
                style="flex: 1"
              />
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
          <el-date-picker v-model="form.scheduleDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="出诊时段">
          <el-select v-model="form.period" style="width: 100%">
            <el-option label="上午" value="AM" />
            <el-option label="下午" value="PM" />
          </el-select>
        </el-form-item>
        <el-form-item label="最大号源数">
          <el-input-number v-model="form.maxPatients" :min="1" :max="100" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showAdd = false">取消</el-button>
        <el-button type="primary" @click="addSchedule">保存排班</el-button>
      </template>
    </el-dialog>

    <!-- 批量添加排班弹窗 -->
    <el-dialog v-model="showBatch" title="按周批量添加排班" width="500px" append-to-body>
      <el-form :model="batch" label-width="92px">
        <el-form-item label="开始日期">
          <el-date-picker v-model="batch.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="结束日期">
          <el-date-picker v-model="batch.endDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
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
          <el-input-number v-model="batch.maxPatients" :min="1" :max="100" />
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
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Calendar } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { doctorApi } from '@/api/doctor'

const schedules = ref<any[]>([])
const loading = ref(false)
const showAdd = ref(false)
const showBatch = ref(false)
const form = ref({ scheduleDate: '', period: 'AM', maxPatients: 20 })
const batch = ref({ startDate: '', endDate: '', weekDays: [1, 2, 3, 4, 5], period: 'AM', maxPatients: 20 })
const page = ref(1)
const size = ref(10)
const total = ref(0)

function isMorning(period?: string) {
  const p = String(period || '').toUpperCase()
  return p === 'AM' || p === 'MORNING' || p.includes('上午')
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

async function load() {
  loading.value = true
  try {
    const r = await doctorApi.getSchedules({ page: page.value, size: size.value })
    schedules.value = r.data?.records || []
    total.value = r.data?.total || 0
  } finally {
    loading.value = false
  }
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

onMounted(load)
</script>

<style scoped>
.head-actions {
  display: flex;
  gap: 10px;
}

.table-card {
  padding: 20px 24px 24px;
}

.usage-cell {
  display: flex;
  align-items: center;
  padding-right: 12px;
}

.pagination-bar {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}
</style>
