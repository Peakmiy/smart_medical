<template>
  <div class="doc-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>问诊管理</h1>
        <p>进入进行中的在线图文问诊，填写病历处方并完结诊疗</p>
      </div>
      <el-button plain :icon="Refresh" @click="load">刷新列表</el-button>
    </div>

    <div class="table-card sm-surface-card">
      <el-table :data="list" v-loading="loading" stripe style="width: 100%">
        <el-table-column prop="id" label="问诊编号" width="110">
          <template #default="{ row }">
            <strong>#{{ row.id }}</strong>
          </template>
        </el-table-column>
        <el-table-column prop="appointmentId" label="关联预约" width="120">
          <template #default="{ row }">
            预约 #{{ row.appointmentId }}
          </template>
        </el-table-column>
        <el-table-column label="问诊状态" width="130">
          <template #default="{ row }">
            <span class="sm-badge" :class="row.status === 'COMPLETED' ? 'sm-badge-success' : 'sm-badge-warning'">
              {{ row.status === 'COMPLETED' ? '已完成' : '进行中' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="180">
          <template #default="{ row }">
            {{ formatTime(row.createTime) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="240" align="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'IN_PROGRESS'"
              type="primary"
              size="small"
              @click="router.push('/doctor/consultation/' + row.appointmentId)"
            >
              进入问诊工作台
            </el-button>
            <el-button
              v-if="row.status === 'IN_PROGRESS'"
              type="success"
              plain
              size="small"
              @click="finish(row.id)"
            >
              完成问诊
            </el-button>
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
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { doctorApi } from '@/api/doctor'

const router = useRouter()
const list = ref<any[]>([])
const loading = ref(false)

function formatTime(t: any) {
  if (!t) return '-'
  if (typeof t === 'string') return t.replace('T', ' ').substring(0, 19)
  return new Date(t).toLocaleString('zh-CN')
}

async function load() {
  loading.value = true
  try {
    const r = await doctorApi.getConsultations({ page: 1, size: 100 })
    list.value = r.data?.records || []
  } finally {
    loading.value = false
  }
}

async function finish(id: number) {
  try {
    await ElMessageBox.confirm('确定将本次问诊标记为已完成吗？', '完成问诊', {
      confirmButtonText: '确认完成',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await doctorApi.finishConsultation(id)
    ElMessage.success('问诊已完成')
    load()
  } catch {
    // cancelled
  }
}

onMounted(load)
</script>

<style scoped>
.table-card {
  padding: 20px 24px 24px;
}
</style>
