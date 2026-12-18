<template>
  <div>
    <h2>排班管理</h2>
    <div class="toolbar">
      <el-input
        v-model="doctorName"
        placeholder="输入医生姓名搜索..."
        style="width: 220px"
        clearable
        @input="onSearchInput"
        @clear="search"
        @keyup.enter="search"
      />
      <el-date-picker
        v-model="scheduleDate"
        type="date"
        value-format="YYYY-MM-DD"
        placeholder="按排班日期筛选"
        clearable
        style="width: 170px"
        @change="search"
      />
      <el-select
        v-model="statusFilter"
        placeholder="排班状态"
        clearable
        style="width: 130px"
        @change="search"
      >
        <el-option label="正常出诊" :value="1" />
        <el-option label="已停诊" :value="0" />
      </el-select>

      <div class="toolbar-actions">
        <el-button type="primary" @click="openAddDialog">新增排班</el-button>
        <el-button plain :loading="syncingAll" @click="syncAllStock">同步全部库存</el-button>
        <el-button
          type="danger"
          plain
          :disabled="selectedIds.length === 0"
          :loading="batchDeleting"
          @click="batchDelete"
        >
          批量删除{{ selectedIds.length > 0 ? ` (${selectedIds.length})` : '' }}
        </el-button>
      </div>
    </div>

    <el-table
      ref="tableRef"
      :data="tableData"
      v-loading="loading"
      border
      row-key="id"
      @selection-change="onSelectionChange"
    >
      <el-table-column type="selection" width="48" />
      <el-table-column prop="id" label="编号" width="76" />
      <el-table-column prop="doctorName" label="医生姓名" min-width="105">
        <template #default="{ row }">
          <span>{{ row.doctorName || `医生#${row.doctorId}` }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="deptName" label="所属科室" min-width="115">
        <template #default="{ row }">
          <span>{{ row.deptName || '-' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="scheduleDate" label="日期" width="116" />
      <el-table-column prop="period" label="时段" width="76">
        <template #default="{ row }">
          <el-tag :type="isMorning(row.period) ? 'primary' : 'warning'" effect="plain" size="small">
            {{ formatPeriod(row.period) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="号源使用" width="108" align="center">
        <template #default="{ row }">
          <span>{{ row.reservedCount ?? 0 }} / {{ row.maxPatients ?? 0 }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="status" label="状态" width="96" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'danger'" effect="light" size="small">
            {{ row.status === 1 ? '正常' : '已停诊' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="290" fixed="right">
        <template #default="{ row }">
          <div class="row-actions">
            <el-button
              size="small"
              type="primary"
              plain
              :disabled="isPastDate(row.scheduleDate)"
              @click="openEditDialog(row)"
            >
              编辑
            </el-button>
            <el-button
              v-if="row.status === 1"
              size="small"
              type="warning"
              plain
              :disabled="isPastDate(row.scheduleDate)"
              @click="openSuspendDialog(row)"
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
              plain
              :loading="syncingRowId === row.id"
              @click="syncRowStock(row)"
            >
              同步库存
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

    <!-- 新增 / 编辑排班弹窗 -->
    <el-dialog
      v-model="formDialogVisible"
      :title="isEditMode ? '编辑排班' : '新增排班'"
      width="480px"
      append-to-body
    >
      <el-alert
        v-if="isEditMode && editingLocked"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 16px"
        title="该排班存在有效预约，医生、日期与时段已锁定，仅支持调整号源上限（如需改期或换医生请先停诊并新建排班）。"
      />
      <el-form :model="scheduleForm" label-width="96px">
        <el-form-item label="排班医生" required>
          <el-select
            v-model="scheduleForm.doctorId"
            filterable
            placeholder="请选择医生"
            style="width: 100%"
            :disabled="isEditMode && editingLocked"
          >
            <el-option
              v-for="doc in doctors"
              :key="doc.id"
              :label="formatDoctorOption(doc)"
              :value="doc.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="出诊日期" required>
          <el-date-picker
            v-model="scheduleForm.scheduleDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择出诊日期"
            :disabled-date="disablePastDates"
            :disabled="isEditMode && editingLocked"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="出诊时段" required>
          <el-select
            v-model="scheduleForm.period"
            style="width: 100%"
            :disabled="isEditMode && editingLocked"
          >
            <el-option label="上午" value="AM" />
            <el-option label="下午" value="PM" />
          </el-select>
        </el-form-item>
        <el-form-item label="最大号源数" required>
          <el-input-number
            v-model="scheduleForm.maxPatients"
            :min="isEditMode ? Math.max(1, editingReservedCount) : 1"
            :max="500"
          />
          <span v-if="isEditMode && editingReservedCount > 0" class="field-hint">
            当前已预约 {{ editingReservedCount }} 人
          </span>
        </el-form-item>
        <el-form-item v-if="!isEditMode" label="初始状态">
          <el-radio-group v-model="scheduleForm.status">
            <el-radio :value="1">正常出诊</el-radio>
            <el-radio :value="0">暂不开放（停诊）</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingForm" @click="submitScheduleForm">
          {{ isEditMode ? '保存修改' : '确认新增' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 停诊确认弹窗（含影响预估与可选停诊原因） -->
    <el-dialog
      v-model="suspendDialogVisible"
      title="排班停诊确认"
      width="500px"
      append-to-body
    >
      <div v-if="suspendTarget" class="suspend-body" v-loading="impactLoading">
        <p class="suspend-summary">
          即将停诊：<strong>{{ suspendTarget.doctorName || `医生#${suspendTarget.doctorId}` }}</strong>
          · {{ suspendTarget.scheduleDate }} {{ formatPeriod(suspendTarget.period) }}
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
              停诊将自动取消 {{ totalCancellableImpact }} 条未开诊预约（待支付 {{ suspendImpact.unpaidCount }} 条、已支付 {{ suspendImpact.paidCount }} 条，其中 {{ suspendImpact.refundableCount }} 条将自动原路退款），并实时通知相关患者和医生。
            </span>
            <span v-else>
              该排班当前无未开诊预约，停诊后将立即停止患者挂号并清理 Redis 库存。
            </span>
          </template>
        </el-alert>

        <p v-if="suspendImpact && suspendImpact.completedCount > 0" class="completed-hint">
          注：该排班已有 {{ suspendImpact.completedCount }} 条已完成就诊记录，停诊不会影响已完成记录。
        </p>

        <el-form label-position="top">
          <el-form-item label="停诊原因（可选，将展示给患者并写入取消记录）">
            <el-input
              v-model="suspendReason"
              type="textarea"
              :rows="3"
              maxlength="180"
              show-word-limit
              placeholder="例如：医生临时外出学术会议 / 门诊调休（留空将使用默认停诊文案）"
              :disabled="Boolean(suspendImpact && !suspendImpact.canSuspend)"
            />
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="suspendDialogVisible = false">取消</el-button>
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
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import type { TableInstance } from "element-plus";
import { showApiError } from "@/api";
import { adminApi } from "@/api/admin";
import { getLocalTodayStr } from "@/utils/scheduleCalendar";

interface AdminScheduleRow {
  id: number;
  doctorId: number;
  doctorName?: string;
  deptName?: string;
  scheduleDate: string;
  period: string;
  maxPatients: number;
  reservedCount: number;
  status: number;
}

interface DoctorOption {
  id: number;
  name: string;
  title?: string;
  status?: number;
}

interface ScheduleImpact {
  scheduleId: number;
  unpaidCount: number;
  paidCount: number;
  refundableCount: number;
  inProgressCount: number;
  completedCount: number;
  canSuspend: boolean;
  blockReason?: string | null;
}

const todayStr = getLocalTodayStr();
const tableRef = ref<TableInstance>();
const tableData = ref<AdminScheduleRow[]>([]);
const doctors = ref<DoctorOption[]>([]);
const doctorName = ref("");
const scheduleDate = ref<string | null>(null);
const statusFilter = ref<number | undefined>(undefined);
const selectedIds = ref<number[]>([]);
const loading = ref(false);
const batchDeleting = ref(false);
const syncingAll = ref(false);
const syncingRowId = ref<number | null>(null);
const currentPage = ref(1);
const pageSize = ref(10);
const total = ref(0);

// 新增 / 编辑弹窗状态
const formDialogVisible = ref(false);
const isEditMode = ref(false);
const editingId = ref<number | null>(null);
const editingReservedCount = ref(0);
const savingForm = ref(false);
const scheduleForm = ref<{
  doctorId: number | undefined;
  scheduleDate: string;
  period: string;
  maxPatients: number;
  status: number;
}>({
  doctorId: undefined,
  scheduleDate: "",
  period: "AM",
  maxPatients: 20,
  status: 1
});

const editingLocked = computed(() => isEditMode.value && editingReservedCount.value > 0);

// 停诊确认弹窗状态
const suspendDialogVisible = ref(false);
const suspendTarget = ref<AdminScheduleRow | null>(null);
const suspendImpact = ref<ScheduleImpact | null>(null);
const impactLoading = ref(false);
const suspendReason = ref("");
const suspending = ref(false);

const totalCancellableImpact = computed(() => {
  if (!suspendImpact.value) return 0;
  return (suspendImpact.value.unpaidCount || 0) + (suspendImpact.value.paidCount || 0);
});

let searchTimer: ReturnType<typeof setTimeout> | null = null;
let latestRequestId = 0;

function isMorning(period?: string) {
  const p = String(period || "").toUpperCase();
  return p === "AM" || p === "MORNING";
}

function isPastDate(dateStr?: string) {
  return Boolean(dateStr && dateStr < todayStr);
}

function disablePastDates(time: Date) {
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return time.getTime() < today.getTime();
}

function formatDoctorOption(doc: DoctorOption) {
  const titlePart = doc.title ? `（${doc.title}）` : "";
  const statusPart = doc.status === 0 ? " [已停用]" : "";
  return `${doc.name}${titlePart}${statusPart}`;
}

async function loadDoctors() {
  try {
    const r = await adminApi.getDoctors({ page: 1, size: 200 });
    doctors.value = r.data?.records || [];
  } catch {
    doctors.value = [];
  }
}

async function load() {
  const requestId = ++latestRequestId;
  loading.value = true;
  try {
    const params: Record<string, any> = {
      page: currentPage.value,
      size: pageSize.value
    };
    const trimmedName = doctorName.value.trim();
    if (trimmedName) {
      params.doctorName = trimmedName;
    }
    if (scheduleDate.value) {
      params.scheduleDate = scheduleDate.value;
    }
    if (statusFilter.value === 0 || statusFilter.value === 1) {
      params.status = statusFilter.value;
    }
    const r = await adminApi.getSchedules(params);
    if (requestId !== latestRequestId) return;
    tableData.value = r.data?.records || [];
    total.value = r.data?.total || 0;
    selectedIds.value = [];
    tableRef.value?.clearSelection();
  } catch (e: any) {
    if (requestId !== latestRequestId) return;
    showApiError(e, "加载排班列表失败");
  } finally {
    if (requestId === latestRequestId) {
      loading.value = false;
    }
  }
}

function search() {
  if (searchTimer) {
    clearTimeout(searchTimer);
    searchTimer = null;
  }
  currentPage.value = 1;
  load();
}

function onSearchInput() {
  if (searchTimer) {
    clearTimeout(searchTimer);
  }
  searchTimer = setTimeout(() => {
    searchTimer = null;
    currentPage.value = 1;
    load();
  }, 300);
}

function onSelectionChange(rows: AdminScheduleRow[]) {
  selectedIds.value = rows.map(row => row.id);
}

function formatPeriod(period?: string) {
  const p = String(period || "").toUpperCase();
  if (p === "AM" || p === "MORNING") return "上午";
  if (p === "PM" || p === "AFTERNOON") return "下午";
  return period || "-";
}

function openAddDialog() {
  isEditMode.value = false;
  editingId.value = null;
  editingReservedCount.value = 0;
  scheduleForm.value = {
    doctorId: undefined,
    scheduleDate: "",
    period: "AM",
    maxPatients: 20,
    status: 1
  };
  if (doctors.value.length === 0) {
    loadDoctors();
  }
  formDialogVisible.value = true;
}

function openEditDialog(row: AdminScheduleRow) {
  isEditMode.value = true;
  editingId.value = row.id;
  editingReservedCount.value = Number(row.reservedCount || 0);
  scheduleForm.value = {
    doctorId: row.doctorId,
    scheduleDate: row.scheduleDate,
    period: String(row.period || "AM").toUpperCase(),
    maxPatients: Number(row.maxPatients || 20),
    status: row.status ?? 1
  };
  if (doctors.value.length === 0) {
    loadDoctors();
  }
  formDialogVisible.value = true;
}

async function submitScheduleForm() {
  if (!scheduleForm.value.doctorId) {
    ElMessage.warning("请选择排班医生");
    return;
  }
  if (!scheduleForm.value.scheduleDate) {
    ElMessage.warning("请选择出诊日期");
    return;
  }
  savingForm.value = true;
  try {
    if (isEditMode.value && editingId.value !== null) {
      const payload: Record<string, any> = {
        maxPatients: scheduleForm.value.maxPatients
      };
      if (!editingLocked.value) {
        payload.doctorId = scheduleForm.value.doctorId;
        payload.scheduleDate = scheduleForm.value.scheduleDate;
        payload.period = scheduleForm.value.period;
      }
      await adminApi.updateSchedule(editingId.value, payload);
      ElMessage.success("排班修改成功");
    } else {
      await adminApi.addSchedule({
        doctorId: scheduleForm.value.doctorId,
        scheduleDate: scheduleForm.value.scheduleDate,
        period: scheduleForm.value.period,
        maxPatients: scheduleForm.value.maxPatients,
        status: scheduleForm.value.status
      });
      ElMessage.success("新增排班成功");
    }
    formDialogVisible.value = false;
    await load();
  } catch (e: any) {
    showApiError(e, isEditMode.value ? "修改排班失败" : "新增排班失败");
  } finally {
    savingForm.value = false;
  }
}

async function openSuspendDialog(row: AdminScheduleRow) {
  suspendTarget.value = row;
  suspendImpact.value = null;
  suspendReason.value = "";
  suspendDialogVisible.value = true;
  impactLoading.value = true;
  try {
    const r = await adminApi.getScheduleImpact(row.id);
    suspendImpact.value = r.data || null;
  } catch (e: any) {
    suspendDialogVisible.value = false;
    showApiError(e, "获取排班停诊影响失败");
  } finally {
    impactLoading.value = false;
  }
}

async function confirmSuspend() {
  if (!suspendTarget.value) return;
  suspending.value = true;
  try {
    const r = await adminApi.updateSchedule(suspendTarget.value.id, {
      status: 0,
      suspendReason: suspendReason.value.trim() || undefined
    });
    const cancelledCount = Number(r.data?.cancelledCount || 0);
    const refundedCount = Number(r.data?.refundedCount || 0);
    if (cancelledCount > 0) {
      ElMessage.success(
        `排班已停诊，已自动取消 ${cancelledCount} 条预约（含自动退款 ${refundedCount} 条）并通知医患`
      );
    } else {
      ElMessage.success("排班已设为停诊");
    }
    suspendDialogVisible.value = false;
    await load();
  } catch (e: any) {
    showApiError(e, "停诊操作失败");
  } finally {
    suspending.value = false;
  }
}

async function resumeSchedule(row: AdminScheduleRow) {
  const targetName = row.doctorName || `医生#${row.doctorId}`;
  try {
    await ElMessageBox.confirm(
      `确定恢复 ${targetName} 在 ${row.scheduleDate} ${formatPeriod(row.period)} 的出诊排班吗？恢复后将重新开放患者挂号。`,
      "恢复出诊确认",
      {
        confirmButtonText: "确认恢复",
        cancelButtonText: "取消",
        type: "info"
      }
    );
    await adminApi.updateSchedule(row.id, { status: 1 });
    ElMessage.success("排班已恢复出诊");
    await load();
  } catch (e: any) {
    if (e !== "cancel" && e !== "close") {
      showApiError(e, "恢复出诊失败");
    }
  }
}

async function syncAllStock() {
  syncingAll.value = true;
  try {
    const r = await adminApi.syncScheduleStock();
    const count = Number(r.data?.syncedCount || 0);
    ElMessage.success(`Redis 号源库存同步完成，共校准 ${count} 条有效排班`);
  } catch (e: any) {
    showApiError(e, "同步全部库存失败");
  } finally {
    syncingAll.value = false;
  }
}

async function syncRowStock(row: AdminScheduleRow) {
  syncingRowId.value = row.id;
  try {
    const r = await adminApi.syncScheduleStock(row.id);
    if (r.data?.synced) {
      ElMessage.success(`排班 #${row.id} 库存已校准`);
    } else {
      ElMessage.info(`排班 #${row.id} 已停诊或过期，已清理其 Redis 库存缓存`);
    }
  } catch (e: any) {
    showApiError(e, "同步单条库存失败");
  } finally {
    syncingRowId.value = null;
  }
}

async function deleteOne(row: AdminScheduleRow) {
  const targetName = row.doctorName || `医生#${row.doctorId}`;
  try {
    await ElMessageBox.confirm(
      `确定要删除 ${targetName} 在 ${row.scheduleDate} ${formatPeriod(row.period)} 的排班吗？`,
      "删除确认",
      {
        confirmButtonText: "确认删除",
        cancelButtonText: "取消",
        type: "warning"
      }
    );
    await adminApi.deleteSchedule(row.id);
    ElMessage.success("删除成功");
    if (tableData.value.length <= 1 && currentPage.value > 1) {
      currentPage.value -= 1;
    }
    await load();
  } catch (e: any) {
    if (e !== "cancel" && e !== "close") {
      showApiError(e, "删除失败");
    }
  }
}

async function batchDelete() {
  if (selectedIds.value.length === 0) return;
  const ids = [...selectedIds.value];
  try {
    await ElMessageBox.confirm(
      `确定要删除选中的 ${ids.length} 条排班吗？存在有效预约的排班将自动跳过。`,
      "批量删除确认",
      {
        confirmButtonText: "确认删除",
        cancelButtonText: "取消",
        type: "warning"
      }
    );
    batchDeleting.value = true;
    const r = await adminApi.batchDeleteSchedules(ids);
    const deletedCount = Number(r.data?.deletedCount || 0);
    const skippedCount = Number(r.data?.skippedCount || 0);
    if (deletedCount > 0 && skippedCount === 0) {
      ElMessage.success(`成功删除 ${deletedCount} 条排班`);
    } else if (deletedCount > 0 && skippedCount > 0) {
      ElMessage.warning(`成功删除 ${deletedCount} 条，跳过 ${skippedCount} 条（存在有效预约）`);
    } else if (deletedCount === 0 && skippedCount > 0) {
      ElMessage.warning(`未删除任何排班，跳过 ${skippedCount} 条（存在有效预约）`);
    } else {
      ElMessage.info("未删除任何排班");
    }
    if (deletedCount > 0 && deletedCount >= tableData.value.length && currentPage.value > 1) {
      currentPage.value -= 1;
    }
    await load();
  } catch (e: any) {
    if (e !== "cancel" && e !== "close") {
      showApiError(e, "批量删除失败");
    }
  } finally {
    batchDeleting.value = false;
  }
}

onMounted(() => {
  loadDoctors();
  load();
});

onBeforeUnmount(() => {
  if (searchTimer) {
    clearTimeout(searchTimer);
    searchTimer = null;
  }
});
</script>

<style scoped>
h2 {
  margin-bottom: 16px;
}
.toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
.toolbar-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-left: auto;
}
.row-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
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
.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
