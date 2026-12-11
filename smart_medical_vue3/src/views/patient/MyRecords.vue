<template>
  <div class="records-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>就诊记录</h1>
        <p>查阅您的历史在线问诊、电子病历与处方单</p>
      </div>
      <el-button plain @click="router.push('/patient/appointments')">
        查看我的预约
      </el-button>
    </div>

    <div v-if="loading" class="skeleton-box sm-surface-card">
      <el-skeleton :rows="4" animated />
    </div>

    <div v-else-if="records.length" class="records-grid">
      <div
        v-for="r in records"
        :key="r.id"
        class="record-card sm-surface-card is-interactive"
        @click="router.push('/patient/record/' + r.appointmentId)"
      >
        <div class="rec-top">
          <div class="rec-icon">
            <el-icon :size="20"><Document /></el-icon>
          </div>
          <div class="rec-title-wrap">
            <h3>在线问诊 #{{ r.id }}</h3>
            <span class="rec-sub">关联预约 #{{ r.appointmentId }}</span>
          </div>
          <span class="sm-badge" :class="r.status === 'COMPLETED' ? 'sm-badge-success' : 'sm-badge-primary'">
            {{ statusLabel(r.status) }}
          </span>
        </div>

        <div class="rec-meta">
          <div class="meta-item">
            <el-icon><Clock /></el-icon>
            <span>就诊时间：{{ formatTime(r.createTime) }}</span>
          </div>
        </div>

        <div class="rec-footer">
          <el-button
            v-if="r.status === 'IN_PROGRESS'"
            type="primary"
            size="small"
            @click.stop="router.push('/patient/consultation/' + r.appointmentId)"
          >
            继续问诊
          </el-button>
          <el-button
            type="primary"
            plain
            size="small"
            @click.stop="router.push('/patient/record/' + r.appointmentId)"
          >
            查看病历与处方
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
      </div>
    </div>

    <div v-else class="empty-box sm-surface-card">
      <el-empty description="暂无就诊与病历记录">
        <el-button type="primary" @click="router.push('/patient/departments')">去预约挂号</el-button>
      </el-empty>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Document, Clock, ArrowRight } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'

const router = useRouter()
const records = ref<any[]>([])
const loading = ref(true)

function statusLabel(status?: string) {
  if (status === 'COMPLETED') return '已完成'
  if (status === 'IN_PROGRESS') return '问诊中'
  if (status === 'CANCELLED') return '已取消'
  return status || '已归档'
}

function formatTime(t: any) {
  if (!t) return '-'
  if (typeof t === 'string') return t.replace('T', ' ').substring(0, 16)
  return new Date(t).toLocaleString('zh-CN')
}

onMounted(async () => {
  try {
    const r = await patientApi.getConsultations({ page: 1, size: 50 })
    records.value = r.data?.records || []
  } catch (e: any) {
    showApiError(e, '就诊记录加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.skeleton-box,
.empty-box {
  padding: 36px 24px;
}

.records-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 18px;
}

.record-card {
  padding: 22px 24px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.rec-top {
  display: flex;
  align-items: center;
  gap: 14px;
}

.rec-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: var(--sm-sky);
  color: var(--sm-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.rec-title-wrap {
  flex: 1;
  min-width: 0;
}

.rec-title-wrap h3 {
  font-size: 16px;
  font-weight: 700;
  margin-bottom: 2px;
}

.rec-sub {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.rec-meta {
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.rec-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding-top: 12px;
  border-top: 1px solid var(--sm-border-light);
}

@media (max-width: 820px) {
  .records-grid {
    grid-template-columns: 1fr;
  }
}
</style>
