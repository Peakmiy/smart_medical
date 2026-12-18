<template>
  <div class="admin-pharmacy-page">
    <div class="page-head">
      <div>
        <h2>药房发药与处方核销</h2>
        <p class="page-sub">核验患者缴费后的取药码，核对处方药品明细并完成药房发药核销</p>
      </div>
      <el-button plain @click="load">刷新列表</el-button>
    </div>

    <div class="toolbar">
      <el-radio-group v-model="statusFilter" @change="search">
        <el-radio-button value="PAID">待发药</el-radio-button>
        <el-radio-button value="DISPENSED">已发药</el-radio-button>
        <el-radio-button value="UNPAID">待缴费</el-radio-button>
        <el-radio-button value="">全部</el-radio-button>
      </el-radio-group>

      <el-input
        v-model="keyword"
        placeholder="输入取药码、患者姓名/手机号或医生姓名..."
        clearable
        style="width: 320px"
        @keyup.enter="search"
        @clear="search"
      />
      <el-button type="primary" @click="search">查询</el-button>
    </div>

    <el-table :data="tableData" v-loading="loading" border stripe>
      <el-table-column prop="id" label="处方单号" width="96">
        <template #default="{ row }">
          <strong>#{{ row.id }}</strong>
        </template>
      </el-table-column>

      <el-table-column label="取药核销码" width="145">
        <template #default="{ row }">
          <span v-if="row.pickupCode" class="pickup-code-pill">{{ row.pickupCode }}</span>
          <span v-else class="muted-text">-</span>
        </template>
      </el-table-column>

      <el-table-column label="患者信息" min-width="150">
        <template #default="{ row }">
          <div class="cell-main">{{ row.patientName || `患者 #${row.patientId}` }}</div>
          <div v-if="row.patientPhone" class="cell-sub">{{ row.patientPhone }}</div>
        </template>
      </el-table-column>

      <el-table-column label="开方医生" min-width="140">
        <template #default="{ row }">
          <div class="cell-main">{{ row.doctorName || `医生 #${row.doctorId}` }}</div>
          <div v-if="row.departmentName" class="cell-sub">{{ row.departmentName }}</div>
        </template>
      </el-table-column>

      <el-table-column label="处方药品" min-width="210">
        <template #default="{ row }">
          <div v-if="row.items?.length" class="med-preview-list">
            <span v-for="item in row.items.slice(0, 2)" :key="item.id" class="med-preview-chip">
              {{ item.medicineName }} × {{ item.quantity ?? 1 }}
            </span>
            <span v-if="row.items.length > 2" class="more-chip">等 {{ row.items.length }} 项</span>
          </div>
          <span v-else class="muted-text">-</span>
        </template>
      </el-table-column>

      <el-table-column label="处方金额" width="115" align="right">
        <template #default="{ row }">
          <span class="amount-text">{{ formatMoney(row.totalAmount) }}</span>
        </template>
      </el-table-column>

      <el-table-column label="履约状态" width="125" align="center">
        <template #default="{ row }">
          <el-tag :type="statusTagType(row.status)" size="small">
            {{ statusLabel(row.status) }}
          </el-tag>
        </template>
      </el-table-column>

      <el-table-column label="缴费 / 发药时间" min-width="175">
        <template #default="{ row }">
          <div v-if="row.dispenseTime" class="time-line">发药：{{ formatTime(row.dispenseTime) }}</div>
          <div v-if="row.payTime" class="time-line">缴费：{{ formatTime(row.payTime) }}</div>
          <div v-if="!row.payTime && !row.dispenseTime" class="time-line">开单：{{ formatTime(row.createTime) }}</div>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="180" fixed="right">
        <template #default="{ row }">
          <el-button size="small" plain @click="openDetail(row)">明细</el-button>
          <el-button
            v-if="row.status === 'PAID'"
            size="small"
            type="success"
            :loading="dispensingId === row.id"
            @click="confirmDispense(row)"
          >
            核销发药
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pagination-wrap">
      <el-pagination
        v-model:current-page="currentPage"
        v-model:page-size="pageSize"
        :page-sizes="[10, 20, 50]"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        @size-change="load"
        @current-change="load"
      />
    </div>

    <el-dialog v-model="detailVisible" title="处方单核销明细" width="680px" append-to-body>
      <div v-if="activeOrder" class="detail-wrap">
        <div class="detail-summary">
          <div class="summary-grid">
            <div><span class="k">处方单号</span><strong>#{{ activeOrder.id }}</strong></div>
            <div>
              <span class="k">状态</span>
              <el-tag :type="statusTagType(activeOrder.status)" size="small">
                {{ statusLabel(activeOrder.status) }}
              </el-tag>
            </div>
            <div>
              <span class="k">取药码</span>
              <strong class="pickup-code-inline">{{ activeOrder.pickupCode || '-' }}</strong>
            </div>
            <div>
              <span class="k">总金额</span>
              <strong class="amount-text">{{ formatMoney(activeOrder.totalAmount) }}</strong>
            </div>
            <div><span class="k">患者</span><strong>{{ activeOrder.patientName || '-' }} {{ activeOrder.patientPhone ? `(${activeOrder.patientPhone})` : '' }}</strong></div>
            <div><span class="k">开方医生</span><strong>{{ activeOrder.doctorName || '-' }} {{ activeOrder.departmentName ? `· ${activeOrder.departmentName}` : '' }}</strong></div>
            <div><span class="k">支付方式</span><strong>{{ formatPayMethodLabel(activeOrder.payMethod, activeOrder.payMethodLabel) }}</strong></div>
            <div><span class="k">交易流水号</span><strong class="mono-sm">{{ activeOrder.payTradeNo || '-' }}</strong></div>
          </div>
          <div v-if="activeOrder.diagnosis" class="diag-row">
            <span class="k">临床诊断</span>
            <span>{{ activeOrder.diagnosis }}</span>
          </div>
        </div>

        <el-table :data="activeOrder.items || []" border size="small" style="margin-top: 14px">
          <el-table-column prop="medicineName" label="药品名称" min-width="140" />
          <el-table-column prop="specification" label="规格" min-width="110" />
          <el-table-column label="数量" width="70" align="center">
            <template #default="{ row }">{{ row.quantity ?? 1 }}</template>
          </el-table-column>
          <el-table-column label="单价" width="90" align="right">
            <template #default="{ row }">{{ formatMoney(row.unitPrice) }}</template>
          </el-table-column>
          <el-table-column label="小计" width="95" align="right">
            <template #default="{ row }">
              <strong>{{ formatMoney(row.subtotal) }}</strong>
            </template>
          </el-table-column>
          <el-table-column label="用法用量" min-width="160">
            <template #default="{ row }">
              <div>{{ [row.dosage, row.usageMethod].filter(Boolean).join(' · ') || '-' }}</div>
              <div v-if="row.days" class="cell-sub">{{ row.days }} 天{{ row.notes ? ` · ${row.notes}` : '' }}</div>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button
          v-if="activeOrder && activeOrder.status === 'PAID'"
          type="success"
          :loading="dispensingId === activeOrder.id"
          @click="confirmDispense(activeOrder)"
        >
          确认核销发药
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { showApiError } from '@/api'
import { adminApi } from '@/api/admin'
import { formatMoney, formatPayMethodLabel } from '@/utils/payment'

const tableData = ref<any[]>([])
const loading = ref(false)
const statusFilter = ref<string>('PAID')
const keyword = ref('')
const currentPage = ref(1)
const pageSize = ref(10)
const total = ref(0)

const detailVisible = ref(false)
const activeOrder = ref<any | null>(null)
const dispensingId = ref<number | null>(null)

function statusLabel(status?: string) {
  if (status === 'PAID') return '已缴费待取药'
  if (status === 'DISPENSED') return '已发药'
  if (status === 'UNPAID') return '待缴费'
  return status || '-'
}

function statusTagType(status?: string) {
  if (status === 'PAID') return 'warning'
  if (status === 'DISPENSED') return 'success'
  return 'info'
}

function formatTime(t: any) {
  if (!t) return '-'
  if (typeof t === 'string') return t.replace('T', ' ').substring(0, 19)
  return new Date(t).toLocaleString('zh-CN')
}

async function load() {
  loading.value = true
  try {
    const res = await adminApi.getPrescriptionOrders({
      status: statusFilter.value || undefined,
      keyword: keyword.value.trim() || undefined,
      page: currentPage.value,
      size: pageSize.value
    })
    tableData.value = res.data?.records || []
    total.value = res.data?.total || 0
  } catch (e: any) {
    showApiError(e, '加载处方单列表失败')
  } finally {
    loading.value = false
  }
}

function search() {
  currentPage.value = 1
  load()
}

function openDetail(row: any) {
  activeOrder.value = row
  detailVisible.value = true
}

async function confirmDispense(row: any) {
  if (!row?.id) return
  try {
    await ElMessageBox.confirm(
      `确认核销取药码【${row.pickupCode || '#' + row.id}】并向患者「${row.patientName || '患者'}」发药吗？发药后处方单将彻底锁定且不可退费。`,
      '药房发药核销',
      {
        confirmButtonText: '确认发药',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    dispensingId.value = row.id
    const res = await adminApi.dispensePrescriptionOrder(row.id)
    ElMessage.success('核销发药成功，已通知患者')
    if (activeOrder.value?.id === row.id) {
      activeOrder.value = res.data || { ...activeOrder.value, status: 'DISPENSED' }
    }
    await load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '发药核销失败')
    }
  } finally {
    dispensingId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.page-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 16px;
}

.page-head h2 {
  margin: 0 0 4px;
}

.page-sub {
  margin: 0;
  font-size: 13px;
  color: var(--sm-text-muted);
}

.toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.pickup-code-pill {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 6px;
  background: #f0fdfa;
  border: 1px solid rgba(10, 79, 92, 0.25);
  color: var(--sm-primary);
  font-family: var(--sm-font-mono, monospace);
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.6px;
}

.pickup-code-inline {
  font-family: var(--sm-font-mono, monospace);
  color: var(--sm-primary);
  letter-spacing: 0.6px;
}

.cell-main {
  font-weight: 600;
  color: var(--sm-text);
}

.cell-sub {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.med-preview-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.med-preview-chip {
  font-size: 12px;
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
}

.more-chip {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.amount-text {
  font-family: var(--sm-font-mono, monospace);
  font-weight: 700;
  color: var(--sm-primary);
}

.time-line {
  font-size: 12px;
  color: var(--sm-text-secondary);
}

.muted-text {
  color: var(--sm-text-muted);
}

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.detail-summary {
  padding: 14px 16px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px 18px;
  font-size: 13px;
}

.summary-grid > div {
  display: flex;
  align-items: center;
  gap: 8px;
}

.k {
  color: var(--sm-text-muted);
  flex-shrink: 0;
}

.diag-row {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--sm-border);
  display: flex;
  gap: 8px;
  font-size: 13px;
}

.mono-sm {
  font-family: var(--sm-font-mono, monospace);
  font-size: 12px;
}
</style>
