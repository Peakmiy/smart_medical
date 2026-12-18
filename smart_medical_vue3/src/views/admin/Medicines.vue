<template>
  <div class="admin-medicines-page">
    <div class="page-head">
      <div>
        <h2>药品管理</h2>
        <p class="page-sub">维护药品参考价、库存数量与上架/下架状态；已被处方引用的药品不可删除，请改用下架停用</p>
      </div>
    </div>

    <div class="toolbar">
      <el-button type="primary" @click="openAdd">添加药品</el-button>
      <el-input
        v-model="keyword"
        placeholder="搜索药品名称或生产厂家..."
        style="width: 280px"
        clearable
        @keyup.enter="search"
        @clear="search"
      />
      <el-select
        v-model="statusFilter"
        placeholder="全部状态"
        clearable
        style="width: 140px"
        @change="search"
      >
        <el-option label="已上架" :value="1" />
        <el-option label="已下架" :value="0" />
      </el-select>
      <el-button plain @click="search">查询</el-button>
    </div>

    <el-table :data="tableData" v-loading="loading" border stripe>
      <el-table-column prop="id" label="编号" width="80" />
      <el-table-column prop="name" label="药品名称" min-width="160" />
      <el-table-column prop="specification" label="规格" min-width="130" />
      <el-table-column prop="manufacturer" label="生产厂家" min-width="180" show-overflow-tooltip />
      <el-table-column label="参考价格" width="110" align="right">
        <template #default="{ row }">
          <span class="price-text">{{ formatMoney(row.referencePrice) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="库存" width="110" align="center">
        <template #default="{ row }">
          <el-tag
            size="small"
            :type="(row.stock ?? 0) <= 0 ? 'danger' : (row.stock ?? 0) <= 10 ? 'warning' : 'success'"
            effect="light"
          >
            {{ row.stock ?? 0 }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'info' : 'success'" size="small">
            {{ row.status === 0 ? '已下架' : '已上架' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="edit(row)">编辑</el-button>
          <el-button
            size="small"
            :type="row.status === 0 ? 'success' : 'warning'"
            plain
            @click="toggleStatus(row)"
          >
            {{ row.status === 0 ? '上架' : '下架' }}
          </el-button>
          <el-button size="small" type="danger" plain @click="del(row)">删除</el-button>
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

    <el-dialog v-model="showForm" :title="editing ? '编辑药品' : '添加药品'" width="460px" append-to-body>
      <el-form :model="form" label-width="88px">
        <el-form-item label="药品名称" required>
          <el-input v-model="form.name" placeholder="请输入药品名称" />
        </el-form-item>
        <el-form-item label="规格">
          <el-input v-model="form.specification" placeholder="如：0.25g×24粒" />
        </el-form-item>
        <el-form-item label="生产厂家">
          <el-input v-model="form.manufacturer" placeholder="请输入生产厂家" />
        </el-form-item>
        <el-form-item label="参考价格">
          <el-input-number v-model="form.referencePrice" :min="0" :precision="2" :step="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="库存数量">
          <el-input-number v-model="form.stock" :min="0" :max="999999" :step="10" style="width: 100%" />
        </el-form-item>
        <el-form-item label="上架状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">上架（允许医生开具）</el-radio>
            <el-radio :value="0">下架（停用）</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showForm = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { showApiError } from '@/api'
import { adminApi } from '@/api/admin'
import { formatMoney } from '@/utils/payment'
import { ElMessage, ElMessageBox } from 'element-plus'

const tableData = ref<any[]>([])
const loading = ref(false)
const submitting = ref(false)
const showForm = ref(false)
const editing = ref<number | null>(null)
const form = ref({
  name: '',
  specification: '',
  manufacturer: '',
  referencePrice: 0,
  stock: 100,
  status: 1
})
const keyword = ref('')
const statusFilter = ref<number | undefined>(undefined)
const currentPage = ref(1)
const pageSize = ref(10)
const total = ref(0)

function openAdd() {
  editing.value = null
  form.value = {
    name: '',
    specification: '',
    manufacturer: '',
    referencePrice: 0,
    stock: 100,
    status: 1
  }
  showForm.value = true
}

async function load() {
  loading.value = true
  try {
    const r = await adminApi.getMedicines({
      page: currentPage.value,
      size: pageSize.value,
      keyword: keyword.value.trim() || undefined,
      status: statusFilter.value
    })
    tableData.value = r.data?.records || []
    total.value = r.data?.total || 0
  } catch (e: any) {
    showApiError(e, '加载药品列表失败')
  } finally {
    loading.value = false
  }
}

function search() {
  currentPage.value = 1
  load()
}

function edit(row: any) {
  editing.value = row.id
  form.value = {
    name: row.name || '',
    specification: row.specification || '',
    manufacturer: row.manufacturer || '',
    referencePrice: Number(row.referencePrice ?? 0),
    stock: Number(row.stock ?? 0),
    status: row.status === 0 ? 0 : 1
  }
  showForm.value = true
}

async function submit() {
  if (!form.value.name?.trim()) {
    ElMessage.warning('请输入药品名称')
    return
  }
  submitting.value = true
  try {
    if (editing.value) {
      await adminApi.updateMedicine(editing.value, form.value)
    } else {
      await adminApi.addMedicine(form.value)
    }
    ElMessage.success('保存成功')
    showForm.value = false
    load()
  } catch (e: any) {
    showApiError(e, '保存失败')
  } finally {
    submitting.value = false
  }
}

async function toggleStatus(row: any) {
  const nextLabel = row.status === 0 ? '上架' : '下架'
  const hint =
    row.status === 0
      ? `确定重新上架药品「${row.name}」吗？上架后医生开方列表将展示该药品。`
      : `确定下架药品「${row.name}」吗？下架后医生将无法新开此药，已开具的历史处方不受影响。`
  try {
    await ElMessageBox.confirm(hint, `${nextLabel}确认`, {
      confirmButtonText: `确认${nextLabel}`,
      cancelButtonText: '取消',
      type: 'warning'
    })
    await adminApi.toggleMedicineStatus(row.id)
    ElMessage.success(`已${nextLabel}`)
    load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, `${nextLabel}失败`)
    }
  }
}

async function del(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定要物理删除药品「${row.name}」吗？若该药品已被处方引用，系统将拦截删除。`,
      '删除确认',
      {
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    await adminApi.deleteMedicine(row.id)
    ElMessage.success('删除成功')
    load()
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '删除失败')
    }
  }
}

onMounted(() => load())
</script>

<style scoped>
.page-head {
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

.price-text {
  font-family: var(--sm-font-mono, monospace);
  font-weight: 600;
  color: var(--sm-primary);
}

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}
</style>
