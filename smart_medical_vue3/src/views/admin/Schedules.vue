<template>
<div>
    <h2>排班管理</h2>
    <div class="toolbar">
        <el-input
            v-model="doctorName"
            placeholder="输入医生姓名搜索..."
            style="width: 260px"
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
            style="width: 180px"
            @change="search"
        />
        <el-button
            type="danger"
            :disabled="selectedIds.length === 0"
            :loading="batchDeleting"
            @click="batchDelete"
        >
            批量删除{{ selectedIds.length > 0 ? ` (${selectedIds.length})` : '' }}
        </el-button>
    </div>
    <el-table
        ref="tableRef"
        :data="tableData"
        v-loading="loading"
        border
        row-key="id"
        @selection-change="onSelectionChange"
    >
        <el-table-column type="selection" width="48"/>
        <el-table-column prop="id" label="编号" width="80"/>
        <el-table-column prop="doctorId" label="医生ID" width="80"/>
        <el-table-column prop="doctorName" label="医生姓名" min-width="110">
            <template #default="{row}">
                <span>{{ row.doctorName || '-' }}</span>
            </template>
        </el-table-column>
        <el-table-column prop="deptName" label="所属科室" min-width="130">
            <template #default="{row}">
                <span>{{ row.deptName || '-' }}</span>
            </template>
        </el-table-column>
        <el-table-column prop="scheduleDate" label="日期" min-width="120"/>
        <el-table-column prop="period" label="时段" width="80">
            <template #default="{row}">
                <span>{{ formatPeriod(row.period) }}</span>
            </template>
        </el-table-column>
        <el-table-column prop="maxPatients" label="号源数" width="80"/>
        <el-table-column prop="reservedCount" label="已预约" width="80"/>
        <el-table-column label="操作" width="100">
            <template #default="{row}">
                <el-button size="small" type="danger" @click="deleteOne(row)">删除</el-button>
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
</div>
</template>

<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount } from "vue";
import { ElMessage, ElMessageBox } from "element-plus";
import type { TableInstance } from "element-plus";
import { showApiError } from "@/api";
import { adminApi } from "@/api/admin";

interface AdminScheduleRow {
    id: number;
    doctorId: number;
    doctorName?: string;
    deptName?: string;
    scheduleDate: string;
    period: string;
    maxPatients: number;
    reservedCount: number;
    status?: number;
}

const tableRef = ref<TableInstance>();
const tableData = ref<AdminScheduleRow[]>([]);
const doctorName = ref("");
const scheduleDate = ref<string | null>(null);
const selectedIds = ref<number[]>([]);
const loading = ref(false);
const batchDeleting = ref(false);
const currentPage = ref(1);
const pageSize = ref(10);
const total = ref(0);

let searchTimer: ReturnType<typeof setTimeout> | null = null;
let latestRequestId = 0;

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
.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
