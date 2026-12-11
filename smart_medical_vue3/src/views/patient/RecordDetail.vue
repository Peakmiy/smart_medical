<template>
  <div class="record-detail-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>电子病历与处方详情</h1>
        <p>预约单号 #{{ appointmentId }} {{ record ? `· 建档时间 ${formatTime(record.createTime)}` : '' }}</p>
      </div>
      <div class="head-actions">
        <el-button v-if="record" plain :icon="Printer" @click="printPage">打印病历</el-button>
        <el-button type="primary" plain @click="router.push('/patient/records')">返回记录列表</el-button>
      </div>
    </div>

    <div v-if="loading" class="skeleton-box sm-surface-card">
      <el-skeleton :rows="6" animated />
    </div>

    <div v-else-if="record" class="dossier-grid">
      <!-- 左侧：电子病历正文 -->
      <section class="dossier-card sm-surface-card">
        <div class="card-section-head">
          <div class="section-icon">
            <el-icon :size="20"><Document /></el-icon>
          </div>
          <div>
            <h2>门诊电子病历</h2>
            <p>由接诊医师在线问诊后出具</p>
          </div>
        </div>

        <div class="clinical-list">
          <div class="clinical-item">
            <div class="c-label">主诉</div>
            <div class="c-value">{{ record.chiefComplaint || '未填写' }}</div>
          </div>
          <div class="clinical-item">
            <div class="c-label">现病史</div>
            <div class="c-value">{{ record.presentIllness || '未填写' }}</div>
          </div>
          <div class="clinical-item">
            <div class="c-label">既往史</div>
            <div class="c-value">{{ record.pastHistory || '无特殊记录' }}</div>
          </div>
          <div class="clinical-item diagnosis">
            <div class="c-label">临床诊断</div>
            <div class="c-value">{{ record.diagnosis || '待明确' }}</div>
          </div>
          <div class="clinical-item advice">
            <div class="c-label">医生医嘱与建议</div>
            <div class="c-value">{{ record.advice || '请按医嘱规律作息，如有不适及时复诊' }}</div>
          </div>
        </div>
      </section>

      <!-- 右侧：电子处方列表 -->
      <aside class="prescription-card sm-surface-card">
        <div class="card-section-head">
          <div class="section-icon rx">Rx</div>
          <div>
            <h2>电子处方明细</h2>
            <p>共 {{ prescriptions.length }} 项用药记录</p>
          </div>
        </div>

        <div v-if="prescriptions.length" class="rx-list">
          <div v-for="(p, idx) in prescriptions" :key="p.id || idx" class="rx-item">
            <div class="rx-top">
              <span class="rx-name">{{ p.medicineName || `药品 #${p.medicineId}` }}</span>
              <span v-if="p.days" class="sm-badge sm-badge-primary">{{ p.days }} 天疗程</span>
            </div>
            <div class="rx-tags">
              <span v-if="p.dosage" class="rx-meta-chip">用量：{{ p.dosage }}</span>
              <span v-if="p.usageMethod" class="rx-meta-chip">用法：{{ p.usageMethod }}</span>
              <span v-if="p.specification" class="rx-meta-chip">规格：{{ p.specification }}</span>
            </div>
            <div v-if="p.notes" class="rx-notes">备注：{{ p.notes }}</div>
          </div>
        </div>

        <el-empty v-else description="本次就诊暂未开具处方" :image-size="72" />
      </aside>
    </div>

    <div v-else class="empty-box sm-surface-card">
      <el-empty description="该预约暂无电子病历记录，医生提交病历后即可在此查看">
        <el-button type="primary" @click="router.push('/patient/appointments')">返回我的预约</el-button>
      </el-empty>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Document, Printer } from '@element-plus/icons-vue'
import { patientApi } from '@/api/patient'

const route = useRoute()
const router = useRouter()
const appointmentId = Number(route.params.appointmentId)

const record = ref<any>(null)
const prescriptions = ref<any[]>([])
const loading = ref(true)

let savedTitle: string | null = null

function formatTime(t: any) {
  if (!t) return '-'
  if (typeof t === 'string') return t.replace('T', ' ').substring(0, 19)
  return new Date(t).toLocaleString('zh-CN')
}

function formatDateForFile(t: any): string {
  if (typeof t === 'string') {
    const match = t.match(/^(\d{4})-(\d{2})-(\d{2})/)
    if (match) return `${match[1]}-${match[2]}-${match[3]}`
  } else if (Array.isArray(t) && t.length >= 3) {
    const [y, m, d] = t
    return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
  }
  const date = t ? new Date(t) : new Date()
  const target = Number.isNaN(date.getTime()) ? new Date() : date
  const year = target.getFullYear()
  const month = String(target.getMonth() + 1).padStart(2, '0')
  const day = String(target.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function getPrintFileName(): string {
  const dateStr = formatDateForFile(record.value?.createTime)
  const id = record.value?.appointmentId ?? appointmentId
  return `${dateStr}_预约单号${id}`
}

function applyPrintTitle() {
  if (!record.value) return
  if (savedTitle === null) {
    savedTitle = document.title
  }
  document.title = getPrintFileName()
}

function restorePrintTitle() {
  if (savedTitle !== null) {
    document.title = savedTitle
    savedTitle = null
  }
}

function printPage() {
  applyPrintTitle()
  window.print()
}

onMounted(async () => {
  window.addEventListener('beforeprint', applyPrintTitle)
  window.addEventListener('afterprint', restorePrintTitle)
  try {
    const r = await patientApi.getMedicalRecord(appointmentId)
    record.value = r.data
    if (r.data && r.data.id) {
      const r2 = await patientApi.getPrescriptions(r.data.id)
      prescriptions.value = Array.isArray(r2.data) ? r2.data : (r2.data?.records || [])
    }
  } catch (e) {
    console.error('加载病历失败', e)
    record.value = null
  } finally {
    loading.value = false
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('beforeprint', applyPrintTitle)
  window.removeEventListener('afterprint', restorePrintTitle)
  restorePrintTitle()
})
</script>

<style scoped>
.head-actions {
  display: flex;
  gap: 10px;
}

.skeleton-box,
.empty-box {
  padding: 36px 24px;
}

.dossier-grid {
  display: grid;
  grid-template-columns: 1.3fr 1fr;
  gap: 24px;
  align-items: start;
}

.dossier-card,
.prescription-card {
  padding: 26px 28px;
}

.card-section-head {
  display: flex;
  align-items: center;
  gap: 14px;
  padding-bottom: 18px;
  margin-bottom: 20px;
  border-bottom: 1px solid var(--sm-border-light);
}

.section-icon {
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

.section-icon.rx {
  background: var(--sm-accent-soft);
  color: var(--sm-primary);
  font-family: Georgia, serif;
  font-weight: 700;
  font-size: 18px;
}

.card-section-head h2 {
  font-size: 18px;
  margin-bottom: 2px;
}

.card-section-head p {
  font-size: 12.5px;
  color: var(--sm-text-muted);
}

.clinical-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.clinical-item {
  padding: 14px 16px;
  border-radius: var(--sm-radius);
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
}

.clinical-item.diagnosis {
  background: var(--sm-sky);
  border-color: rgba(10, 79, 92, 0.2);
}

.clinical-item.advice {
  background: var(--sm-accent-soft);
  border-color: rgba(0, 212, 170, 0.3);
}

.c-label {
  font-size: 12px;
  font-weight: 700;
  color: var(--sm-primary);
  margin-bottom: 6px;
  letter-spacing: 0.4px;
}

.c-value {
  font-size: 14px;
  color: var(--sm-text);
  line-height: 1.7;
  white-space: pre-wrap;
}

.rx-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.rx-item {
  padding: 16px;
  border-radius: var(--sm-radius);
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
}

.rx-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}

.rx-name {
  font-size: 15.5px;
  font-weight: 700;
  color: var(--sm-text);
}

.rx-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.rx-meta-chip {
  font-size: 12.5px;
  color: var(--sm-text-secondary);
  background: #fff;
  border: 1px solid var(--sm-border);
  padding: 3px 10px;
  border-radius: 6px;
}

.rx-notes {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--sm-border);
  font-size: 12.5px;
  color: var(--sm-text-muted);
}

@media (max-width: 960px) {
  .dossier-grid {
    grid-template-columns: 1fr;
  }
}
</style>
