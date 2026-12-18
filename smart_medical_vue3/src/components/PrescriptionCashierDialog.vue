<template>
  <el-dialog
    :model-value="modelValue"
    :title="paidResult ? '缴费成功' : '处方缴费收银台'"
    width="460px"
    append-to-body
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)"
    @closed="onClosed"
  >
    <!-- 缴费成功结果态 -->
    <div v-if="paidResult" class="cashier-result">
      <div class="result-hero">
        <div class="result-icon">
          <el-icon :size="28"><SuccessFilled /></el-icon>
        </div>
        <h4>缴费成功，请凭取药码领药</h4>
        <p>药房核销发药前，您可在病历详情页申请模拟退费</p>
        <div v-if="paidResult.pickupCode" class="pickup-box">
          <span class="pickup-label">取药核销码</span>
          <strong class="pickup-value">{{ paidResult.pickupCode }}</strong>
        </div>
      </div>

      <div class="result-detail">
        <div class="detail-row">
          <span>实付药费</span>
          <strong class="amount-paid">{{ formatMoney(paidResult.totalAmount ?? order?.totalAmount) }}</strong>
        </div>
        <div class="detail-row">
          <span>支付方式</span>
          <strong>{{ formatPayMethodLabel(paidResult.payMethod, paidResult.payMethodLabel) }}</strong>
        </div>
        <div v-if="paidResult.payTradeNo" class="detail-row">
          <span>交易流水号</span>
          <strong class="mono">{{ paidResult.payTradeNo }}</strong>
        </div>
      </div>
    </div>

    <!-- 收银台待支付态 -->
    <div v-else-if="order" class="cashier-body">
      <div class="amount-banner">
        <span class="amount-label">应付处方药费</span>
        <div class="amount-value">{{ formatMoney(order.totalAmount) }}</div>
        <div class="amount-sub">共 {{ itemCount }} 项处方药品 · 缴费后生成取药核销码</div>
      </div>

      <div class="order-brief">
        <div class="brief-row">
          <span>病历编号</span>
          <strong>#{{ order.recordId }}</strong>
        </div>
        <div v-if="order.doctorName" class="brief-row">
          <span>开方医生</span>
          <strong>
            {{ order.doctorName }}
            <template v-if="order.departmentName"> · {{ order.departmentName }}</template>
          </strong>
        </div>
        <div v-if="order.diagnosis" class="brief-row">
          <span>临床诊断</span>
          <strong>{{ order.diagnosis }}</strong>
        </div>
      </div>

      <div v-if="!isZeroAmount" class="method-section">
        <div class="method-title">选择支付方式（模拟结算）</div>
        <div class="method-list">
          <button
            v-for="opt in PAY_METHOD_OPTIONS"
            :key="opt.code"
            type="button"
            class="method-item"
            :class="{ active: selectedMethod === opt.code }"
            @click="selectedMethod = opt.code"
          >
            <span class="method-badge" :style="{ background: opt.accent }">{{ opt.badge }}</span>
            <div class="method-meta">
              <div class="method-name">{{ opt.label }}</div>
              <div class="method-desc">{{ opt.desc }}</div>
            </div>
            <span class="method-radio" :class="{ checked: selectedMethod === opt.code }" />
          </button>
        </div>
      </div>
      <div v-else class="free-hint">
        本次处方合计 ¥0.00，确认后将直接免支付生成取药核销码并锁定药品库存。
      </div>
    </div>

    <template #footer>
      <template v-if="paidResult">
        <el-button type="primary" @click="closeDialog">完成</el-button>
      </template>
      <template v-else>
        <el-button @click="closeDialog">暂不缴费</el-button>
        <el-button type="primary" :loading="paying" @click="confirmPay">
          {{ isZeroAmount ? '确认免费领取' : `确认支付 ${formatMoney(order?.totalAmount)}` }}
        </el-button>
      </template>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { SuccessFilled } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import {
  PAY_METHOD_OPTIONS,
  type SelectablePayMethod,
  formatMoney,
  formatPayMethodLabel,
  isFreeFee
} from '@/utils/payment'

const props = defineProps<{
  modelValue: boolean
  order: any | null
  itemCount?: number
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'paid', updated: any): void
}>()

const selectedMethod = ref<SelectablePayMethod>('WECHAT')
const paying = ref(false)
const paidResult = ref<any | null>(null)

const isZeroAmount = computed(() => isFreeFee(props.order?.totalAmount))

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      selectedMethod.value = 'WECHAT'
      paidResult.value = null
    }
  }
)

async function confirmPay() {
  if (!props.order?.recordId) return
  paying.value = true
  try {
    const res = await patientApi.payPrescriptionOrder(props.order.recordId, {
      payMethod: isZeroAmount.value ? 'FREE' : selectedMethod.value
    })
    paidResult.value = res.data || {
      ...props.order,
      status: 'PAID',
      payMethod: isZeroAmount.value ? 'FREE' : selectedMethod.value
    }
    ElMessage.success('处方缴费成功，已生成取药码')
    emit('paid', paidResult.value)
  } catch (e: any) {
    showApiError(e, '处方缴费失败')
  } finally {
    paying.value = false
  }
}

function closeDialog() {
  emit('update:modelValue', false)
}

function onClosed() {
  paidResult.value = null
  selectedMethod.value = 'WECHAT'
}
</script>

<style scoped>
.cashier-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.amount-banner {
  text-align: center;
  padding: 18px 16px;
  border-radius: 12px;
  background: linear-gradient(135deg, #f0fdfa 0%, #eff6ff 100%);
  border: 1px solid rgba(10, 79, 92, 0.14);
}

.amount-label {
  font-size: 12.5px;
  color: var(--sm-text-muted);
}

.amount-value {
  margin-top: 4px;
  font-size: 32px;
  font-weight: 800;
  color: var(--sm-primary);
  font-family: var(--sm-font-mono, monospace);
}

.amount-sub {
  margin-top: 6px;
  font-size: 12px;
  color: var(--sm-text-secondary);
}

.order-brief,
.result-detail {
  padding: 12px 14px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.brief-row,
.detail-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  font-size: 13px;
}

.brief-row span,
.detail-row span {
  color: var(--sm-text-muted);
}

.brief-row strong,
.detail-row strong {
  color: var(--sm-text);
  font-weight: 600;
}

.method-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text);
  margin-bottom: 10px;
}

.method-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.method-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 11px 14px;
  border-radius: 10px;
  border: 1.5px solid var(--sm-border);
  background: #fff;
  cursor: pointer;
  text-align: left;
  transition: all 0.18s ease;
}

.method-item:hover {
  border-color: var(--sm-primary-light);
  background: #f8fafc;
}

.method-item.active {
  border-color: var(--sm-primary);
  background: #f0fdfa;
}

.method-badge {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  color: #fff;
  font-size: 15px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.method-meta {
  flex: 1;
  min-width: 0;
}

.method-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-text);
}

.method-desc {
  margin-top: 2px;
  font-size: 12px;
  color: var(--sm-text-muted);
}

.method-radio {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  border: 2px solid #cbd5e1;
  position: relative;
  flex-shrink: 0;
}

.method-radio.checked {
  border-color: var(--sm-primary);
}

.method-radio.checked::after {
  content: '';
  position: absolute;
  inset: 3px;
  border-radius: 50%;
  background: var(--sm-primary);
}

.free-hint {
  padding: 12px 14px;
  border-radius: 10px;
  background: #ecfdf5;
  color: #047857;
  font-size: 13px;
}

.cashier-result {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.result-hero {
  text-align: center;
  padding: 18px 16px;
  border-radius: 12px;
  background: #ecfdf5;
  border: 1px solid rgba(16, 185, 129, 0.22);
}

.result-icon {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  background: #10b981;
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 10px;
}

.result-hero h4 {
  font-size: 16px;
  font-weight: 700;
  color: #065f46;
  margin-bottom: 4px;
}

.result-hero p {
  font-size: 12.5px;
  color: #047857;
}

.pickup-box {
  margin-top: 12px;
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 8px 20px;
  border-radius: 10px;
  background: #fff;
  border: 1px dashed rgba(10, 79, 92, 0.35);
}

.pickup-label {
  font-size: 11px;
  color: var(--sm-text-muted);
}

.pickup-value {
  font-size: 22px;
  font-weight: 800;
  letter-spacing: 2px;
  color: var(--sm-primary);
  font-family: var(--sm-font-mono, monospace);
}

.amount-paid {
  color: var(--sm-primary) !important;
  font-size: 15px;
}

.mono {
  font-family: var(--sm-font-mono, monospace);
  font-size: 12.5px;
}
</style>
