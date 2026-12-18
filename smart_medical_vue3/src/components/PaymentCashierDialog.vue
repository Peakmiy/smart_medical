<template>
  <el-dialog
    :model-value="modelValue"
    :title="paidResult ? '支付成功' : '挂号收银台'"
    width="460px"
    append-to-body
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)"
    @closed="onClosed"
  >
    <!-- 支付成功结果态 -->
    <div v-if="paidResult" class="cashier-result">
      <div class="result-hero">
        <div class="result-icon">
          <el-icon :size="28"><SuccessFilled /></el-icon>
        </div>
        <h4>支付成功，等待医生接诊</h4>
        <p>预约单 #{{ paidResult.id }} 已完成结算，医生接诊后将实时通知您</p>
      </div>

      <div class="result-detail">
        <div class="detail-row">
          <span>实付金额</span>
          <strong class="amount-paid">{{ formatMoney(paidResult.fee ?? appointment?.fee) }}</strong>
        </div>
        <div class="detail-row">
          <span>支付方式</span>
          <strong>{{ formatPayMethodLabel(paidResult.payMethod) }}</strong>
        </div>
        <div v-if="paidResult.payTradeNo" class="detail-row">
          <span>交易流水号</span>
          <strong class="mono">{{ paidResult.payTradeNo }}</strong>
        </div>
      </div>
    </div>

    <!-- 收银台待支付态 -->
    <div v-else-if="appointment" class="cashier-body">
      <div class="amount-banner">
        <span class="amount-label">应付挂号费</span>
        <div class="amount-value">{{ formatMoney(appointment.fee) }}</div>
        <div v-if="remainingSeconds != null" class="amount-countdown" :class="{ urgent: remainingSeconds <= 120 }">
          <el-icon><Clock /></el-icon>
          <span v-if="remainingSeconds > 0">
            请在 <strong>{{ formatCountdown(remainingSeconds) }}</strong> 内完成支付
          </span>
          <span v-else>订单已超过支付时限，即将自动取消</span>
        </div>
      </div>

      <div class="order-brief">
        <div class="brief-row">
          <span>预约单号</span>
          <strong>#{{ appointment.id }}</strong>
        </div>
        <div class="brief-row">
          <span>就诊医生</span>
          <strong>
            {{ appointment.doctorName || '接诊医生' }}
            <template v-if="appointment.doctorTitle">（{{ appointment.doctorTitle }}）</template>
          </strong>
        </div>
        <div v-if="appointment.departmentName" class="brief-row">
          <span>所属科室</span>
          <strong>{{ appointment.departmentName }}</strong>
        </div>
        <div class="brief-row">
          <span>就诊时段</span>
          <strong>{{ appointment.appointmentDate }} · {{ formatPeriodLabel(appointment.period) }}</strong>
        </div>
      </div>

      <div class="method-section">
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
    </div>

    <template #footer>
      <template v-if="paidResult">
        <el-button type="primary" @click="closeDialog">完成</el-button>
      </template>
      <template v-else>
        <el-button @click="closeDialog">暂不支付</el-button>
        <el-button
          type="primary"
          :loading="paying"
          :disabled="isExpired"
          @click="confirmPay"
        >
          {{ isExpired ? '支付已超时' : `确认支付 ${formatMoney(appointment?.fee)}` }}
        </el-button>
      </template>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Clock, SuccessFilled } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { formatPeriodLabel } from '@/utils/scheduleCalendar'
import {
  PAY_METHOD_OPTIONS,
  type SelectablePayMethod,
  formatMoney,
  formatPayMethodLabel
} from '@/utils/payment'

const props = defineProps<{
  modelValue: boolean
  appointment: any | null
  remainingSeconds?: number | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'paid', updated: any): void
  (e: 'expired'): void
}>()

const selectedMethod = ref<SelectablePayMethod>('WECHAT')
const paying = ref(false)
const paidResult = ref<any | null>(null)

const isExpired = computed(() => {
  return props.remainingSeconds !== null && props.remainingSeconds !== undefined && props.remainingSeconds <= 0
})

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      selectedMethod.value = 'WECHAT'
      paidResult.value = null
    }
  }
)

function formatCountdown(seconds: number): string {
  const mins = Math.floor(seconds / 60)
  const secs = seconds % 60
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
}

async function confirmPay() {
  if (!props.appointment?.id || isExpired.value) return
  paying.value = true
  try {
    const res = await patientApi.payAppointment(props.appointment.id, {
      payMethod: selectedMethod.value
    })
    paidResult.value = res.data || {
      ...props.appointment,
      status: 'PAID',
      payMethod: selectedMethod.value
    }
    ElMessage.success('支付成功，请等待医生确认接诊')
    emit('paid', paidResult.value)
  } catch (e: any) {
    showApiError(e, '支付失败')
    if (String(e?.response?.data?.message || '').includes('超时')) {
      emit('expired')
      closeDialog()
    }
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
  letter-spacing: -0.5px;
}

.amount-countdown {
  margin-top: 8px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 10px;
  border-radius: 999px;
  background: #fffbeb;
  color: #b45309;
  font-size: 12px;
}

.amount-countdown.urgent {
  background: #fef2f2;
  color: #dc2626;
}

.order-brief {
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

.result-detail {
  padding: 12px 14px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border-light);
  display: flex;
  flex-direction: column;
  gap: 8px;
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
