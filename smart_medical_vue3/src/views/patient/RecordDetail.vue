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

      <!-- 右侧：电子处方列表与缴费取药闭环 -->
      <aside class="prescription-card sm-surface-card">
        <div class="card-section-head">
          <div class="section-icon rx">Rx</div>
          <div class="section-head-main">
            <h2>电子处方明细</h2>
            <p>共 {{ prescriptions.length }} 项用药记录</p>
          </div>
          <el-tag
            v-if="prescriptionOrder && prescriptions.length"
            :type="orderStatusTagType(prescriptionOrder.status)"
            effect="light"
            size="default"
          >
            {{ orderStatusLabel(prescriptionOrder.status) }}
          </el-tag>
        </div>

        <div v-if="prescriptions.length" class="rx-list">
          <div v-for="(p, idx) in prescriptions" :key="p.id || idx" class="rx-item">
            <div class="rx-top">
              <span class="rx-name">{{ p.medicineName || `药品 #${p.medicineId}` }}</span>
              <div class="rx-top-right">
                <span v-if="p.days" class="sm-badge sm-badge-primary">{{ p.days }} 天疗程</span>
                <span class="rx-subtotal">
                  {{ formatMoney(p.subtotal ?? ((p.unitPrice ?? 0) * (p.quantity ?? 1))) }}
                </span>
              </div>
            </div>
            <div class="rx-tags">
              <span class="rx-meta-chip">数量：{{ p.quantity ?? 1 }}</span>
              <span v-if="p.unitPrice != null" class="rx-meta-chip">单价：{{ formatMoney(p.unitPrice) }}</span>
              <span v-if="p.dosage" class="rx-meta-chip">用量：{{ p.dosage }}</span>
              <span v-if="p.usageMethod" class="rx-meta-chip">用法：{{ p.usageMethod }}</span>
              <span v-if="p.specification" class="rx-meta-chip">规格：{{ p.specification }}</span>
            </div>
            <div v-if="p.notes" class="rx-notes">备注：{{ p.notes }}</div>
          </div>

          <!-- 处方结算与药房履约面板 -->
          <div v-if="prescriptionOrder" class="fulfillment-box" :class="`is-${String(prescriptionOrder.status || 'UNPAID').toLowerCase()}`">
            <div class="fulfillment-amount-row">
              <span>处方合计金额</span>
              <strong class="fulfillment-total">{{ formatMoney(prescriptionOrder.totalAmount) }}</strong>
            </div>

            <!-- 待缴费态 -->
            <template v-if="prescriptionOrder.status === 'UNPAID'">
              <div v-if="prescriptionOrder.refundStatus === 'REFUNDED'" class="fulfillment-tip is-info">
                该处方单已于 {{ formatTime(prescriptionOrder.refundTime) }} 完成退费，确认明细后可重新缴费。
              </div>

              <div v-if="prescriptionOrder.canPay" class="fulfillment-actions">
                <el-button type="primary" size="large" style="width: 100%" @click="cashierVisible = true">
                  立即缴费结算 {{ formatMoney(prescriptionOrder.totalAmount) }}
                </el-button>
              </div>
              <div v-else class="fulfillment-tip is-warn">
                当前问诊仍在进行中，请等待医生确认「完成问诊」后开放处方缴费与取药码生成。
              </div>
            </template>

            <!-- 已缴费待取药态 -->
            <template v-else-if="prescriptionOrder.status === 'PAID'">
              <div class="pickup-card">
                <div>
                  <div class="pickup-k">药房取药核销码</div>
                  <div class="pickup-code">{{ prescriptionOrder.pickupCode }}</div>
                </div>
                <el-button size="small" plain @click="copyPickupCode(prescriptionOrder.pickupCode)">
                  复制取药码
                </el-button>
              </div>
              <div class="fulfillment-meta">
                <div><span>支付方式</span><strong>{{ formatPayMethodLabel(prescriptionOrder.payMethod, prescriptionOrder.payMethodLabel) }}</strong></div>
                <div v-if="prescriptionOrder.payTime"><span>缴费时间</span><strong>{{ formatTime(prescriptionOrder.payTime) }}</strong></div>
                <div v-if="prescriptionOrder.payTradeNo"><span>交易流水号</span><strong class="mono-sm">{{ prescriptionOrder.payTradeNo }}</strong></div>
              </div>
              <div class="fulfillment-actions">
                <el-button
                  plain
                  type="danger"
                  size="small"
                  :loading="refunding"
                  @click="handleRefund"
                >
                  发药前申请退费
                </el-button>
              </div>
            </template>

            <!-- 已发药态 -->
            <template v-else-if="prescriptionOrder.status === 'DISPENSED'">
              <div class="dispensed-banner">
                <strong>已完成药房核销发药</strong>
                <span>请遵医嘱按时按量服药，如有不良反应请及时复诊。</span>
              </div>
              <div class="fulfillment-meta">
                <div v-if="prescriptionOrder.pickupCode"><span>核销取药码</span><strong class="mono-sm">{{ prescriptionOrder.pickupCode }}</strong></div>
                <div v-if="prescriptionOrder.dispenseTime"><span>发药时间</span><strong>{{ formatTime(prescriptionOrder.dispenseTime) }}</strong></div>
                <div><span>支付方式</span><strong>{{ formatPayMethodLabel(prescriptionOrder.payMethod, prescriptionOrder.payMethodLabel) }}</strong></div>
              </div>
            </template>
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

    <PrescriptionCashierDialog
      v-model="cashierVisible"
      :order="prescriptionOrder"
      :item-count="prescriptions.length"
      @paid="onOrderPaid"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Printer } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { formatMoney, formatPayMethodLabel } from '@/utils/payment'
import { subscribeNotifications } from '@/utils/notificationSocket'
import PrescriptionCashierDialog from '@/components/PrescriptionCashierDialog.vue'

const route = useRoute()
const router = useRouter()
const appointmentId = Number(route.params.appointmentId)

const record = ref<any>(null)
const prescriptions = ref<any[]>([])
const prescriptionOrder = ref<any | null>(null)
const loading = ref(true)
const cashierVisible = ref(false)
const refunding = ref(false)

let savedTitle: string | null = null
let unsubscribe: (() => void) | null = null

function orderStatusLabel(status?: string) {
  if (status === 'DISPENSED') return '已发药'
  if (status === 'PAID') return '已缴费待取药'
  return '待缴费'
}

function orderStatusTagType(status?: string) {
  if (status === 'DISPENSED') return 'success'
  if (status === 'PAID') return 'warning'
  return 'info'
}

async function copyPickupCode(code?: string) {
  if (!code) return
  try {
    await navigator.clipboard.writeText(code)
    ElMessage.success('取药码已复制到剪贴板')
  } catch {
    ElMessage.info(`取药码：${code}`)
  }
}

async function loadAll(silent = false) {
  if (!silent) loading.value = true
  try {
    const r = await patientApi.getMedicalRecord(appointmentId)
    record.value = r.data
    if (r.data && r.data.id) {
      const [r2, orderRes] = await Promise.all([
        patientApi.getPrescriptions(r.data.id),
        patientApi.getPrescriptionOrder(r.data.id).catch(() => ({ data: null }))
      ])
      prescriptions.value = Array.isArray(r2.data) ? r2.data : (r2.data?.records || [])
      prescriptionOrder.value = orderRes?.data || null
    } else {
      prescriptions.value = []
      prescriptionOrder.value = null
    }
  } catch (e) {
    console.error('加载病历失败', e)
    if (!silent) record.value = null
  } finally {
    if (!silent) loading.value = false
  }
}

function onOrderPaid(updated: any) {
  prescriptionOrder.value = updated
  loadAll(true)
}

async function handleRefund() {
  if (!record.value?.id) return
  try {
    await ElMessageBox.confirm(
      '确认在药房发药前申请处方退费吗？退费后原取药码将失效，药费将模拟原路退回并释放药品库存。',
      '处方退费确认',
      {
        confirmButtonText: '确认退费',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
    refunding.value = true
    const res = await patientApi.refundPrescriptionOrder(record.value.id)
    prescriptionOrder.value = res.data || null
    ElMessage.success('退费成功，药费已原路退回')
    await loadAll(true)
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '退费失败')
    }
  } finally {
    refunding.value = false
  }
}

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
  await loadAll()
  unsubscribe = subscribeNotifications('PATIENT', evt => {
    if (
      evt.event === 'APPOINTMENT_COMPLETED' ||
      evt.event === 'PRESCRIPTION_DISPENSED'
    ) {
      loadAll(true)
    }
  })
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribe = null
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

.section-head-main {
  flex: 1;
  min-width: 0;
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

.rx-top-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.rx-subtotal {
  font-family: var(--sm-font-mono, monospace);
  font-size: 14px;
  font-weight: 700;
  color: var(--sm-primary);
}

.fulfillment-box {
  margin-top: 8px;
  padding: 16px;
  border-radius: 12px;
  background: #f8fafc;
  border: 1px solid var(--sm-border);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.fulfillment-box.is-paid {
  background: #f0fdfa;
  border-color: rgba(10, 79, 92, 0.25);
}

.fulfillment-box.is-dispensed {
  background: #ecfdf5;
  border-color: rgba(16, 185, 129, 0.3);
}

.fulfillment-amount-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13.5px;
  color: var(--sm-text-secondary);
}

.fulfillment-total {
  font-size: 22px;
  font-weight: 800;
  color: var(--sm-primary);
  font-family: var(--sm-font-mono, monospace);
}

.fulfillment-tip {
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 12.5px;
  line-height: 1.5;
}

.fulfillment-tip.is-warn {
  background: #fffbeb;
  color: #b45309;
  border: 1px solid rgba(217, 119, 6, 0.2);
}

.fulfillment-tip.is-info {
  background: #eff6ff;
  color: #1d4ed8;
  border: 1px solid rgba(37, 99, 235, 0.16);
}

.pickup-card {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 10px;
  background: #fff;
  border: 1px dashed rgba(10, 79, 92, 0.35);
}

.pickup-k {
  font-size: 11.5px;
  color: var(--sm-text-muted);
}

.pickup-code {
  margin-top: 2px;
  font-size: 20px;
  font-weight: 800;
  letter-spacing: 2px;
  color: var(--sm-primary);
  font-family: var(--sm-font-mono, monospace);
}

.fulfillment-meta {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12.5px;
}

.fulfillment-meta > div {
  display: flex;
  justify-content: space-between;
  gap: 10px;
}

.fulfillment-meta span {
  color: var(--sm-text-muted);
}

.fulfillment-meta strong {
  color: var(--sm-text);
  font-weight: 600;
}

.fulfillment-actions {
  display: flex;
  justify-content: flex-end;
}

.dispensed-banner {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid rgba(16, 185, 129, 0.25);
  color: #065f46;
  font-size: 13px;
}

.dispensed-banner span {
  font-size: 12px;
  color: #047857;
}

.mono-sm {
  font-family: var(--sm-font-mono, monospace);
  font-size: 12px;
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
