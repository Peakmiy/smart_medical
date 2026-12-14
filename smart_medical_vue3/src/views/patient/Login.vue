<template>
  <div class="login-page sm-bg-gradient">
    <div class="sm-bg-grid"></div>
    <div class="sm-bg-pulse"></div>

    <div class="login-panel sm-fade-up">
      <div class="brand-side">
        <div class="logo-ring sm-heartbeat">
          <img class="logo" src="@/assets/logo.jpg" alt="智慧医疗" />
        </div>
        <h1 class="brand-title">智慧医疗</h1>
        <p class="brand-subtitle">SMART MEDICAL · 用户服务门户</p>
        <div class="health-bar"><div class="health-pulse"></div></div>
        <p class="brand-desc">AI 智能导诊、在线预约挂号与实时在线问诊，打造便捷可信赖的数字化就医体验</p>
        <div class="brand-highlights">
          <div class="highlight-item">
            <span class="dot"></span>
            <span>AI 智能症状分析与科室推荐</span>
          </div>
          <div class="highlight-item">
            <span class="dot"></span>
            <span>多科室实时排班在线挂号</span>
          </div>
          <div class="highlight-item">
            <span class="dot"></span>
            <span>在线实时问诊与电子病历处方</span>
          </div>
        </div>
      </div>

      <div class="form-side">
        <div class="form-head">
          <span class="portal-pill">用户登录</span>
          <h2 class="form-title">欢迎回来</h2>
          <p class="form-subtitle">
            {{ loginMode === 'password' ? '请使用手机号和密码登录您的账号' : '请使用手机号和短信验证码快捷登录' }}
          </p>
        </div>

        <div class="login-mode-tabs" role="tablist" aria-label="登录方式">
          <button
            type="button"
            role="tab"
            class="mode-tab"
            :class="{ active: loginMode === 'password' }"
            :aria-selected="loginMode === 'password'"
            @click="switchMode('password')"
          >
            密码登录
          </button>
          <button
            type="button"
            role="tab"
            class="mode-tab"
            :class="{ active: loginMode === 'code' }"
            :aria-selected="loginMode === 'code'"
            @click="switchMode('code')"
          >
            验证码登录
          </button>
        </div>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          class="login-form"
          @submit.prevent="onLogin"
        >
          <el-form-item prop="phone">
            <el-input
              v-model="form.phone"
              placeholder="请输入手机号"
              size="large"
              clearable
            >
              <template #prefix><el-icon><Iphone /></el-icon></template>
            </el-input>
          </el-form-item>

          <el-form-item v-if="loginMode === 'password'" prop="password" class="password-item">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="请输入密码"
              show-password
              size="large"
            >
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
            <div class="forgot-row">
              <button type="button" class="forgot-link" @click="openResetDialog">忘记密码？</button>
            </div>
          </el-form-item>

          <el-form-item v-else prop="code">
            <div class="code-row">
              <el-input
                v-model="form.code"
                placeholder="请输入 6 位验证码"
                maxlength="6"
                size="large"
                clearable
              >
                <template #prefix><el-icon><Message /></el-icon></template>
              </el-input>
              <el-button
                type="primary"
                plain
                size="large"
                class="code-btn"
                :disabled="cooldown > 0 || sendingCode"
                :loading="sendingCode"
                @click="sendCode"
              >
                {{ cooldown > 0 ? `${cooldown}s 后重试` : '获取验证码' }}
              </el-button>
            </div>
          </el-form-item>

          <el-form-item class="submit-item">
            <el-button
              type="primary"
              size="large"
              class="submit-btn"
              native-type="submit"
              :loading="loading"
            >
              登 录
            </el-button>
          </el-form-item>
        </el-form>

        <div class="link-row">
          <span class="link-text">还没有账号？</span>
          <span class="link-action" @click="router.push('/patient/register')">立即注册新账号</span>
        </div>

        <div class="role-divider">
          <span>其他身份入口</span>
        </div>

        <div class="role-btns">
          <div class="role-card" @click="router.push('/doctor/login')">
            <div class="role-icon doctor">
              <el-icon><UserFilled /></el-icon>
            </div>
            <div class="role-text">
              <div class="role-label">医生工作台</div>
              <div class="role-sub">接诊与病历管理</div>
            </div>
            <el-icon class="role-arrow"><ArrowRight /></el-icon>
          </div>
          <div class="role-card" @click="router.push('/admin/login')">
            <div class="role-icon admin">
              <el-icon><Setting /></el-icon>
            </div>
            <div class="role-text">
              <div class="role-label">管理后台</div>
              <div class="role-sub">医院运营与统计</div>
            </div>
            <el-icon class="role-arrow"><ArrowRight /></el-icon>
          </div>
        </div>
      </div>
    </div>

    <el-dialog
      v-model="showResetDialog"
      title="重置登录密码"
      width="440px"
      append-to-body
      :close-on-click-modal="false"
    >
      <p class="dialog-hint">通过绑定手机号接收短信验证码，即可重新设置登录密码</p>
      <el-form
        ref="resetFormRef"
        :model="resetForm"
        :rules="resetRules"
        label-position="top"
        @submit.prevent="onResetPassword"
      >
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="resetForm.phone" placeholder="请输入注册手机号" clearable />
        </el-form-item>
        <el-form-item label="短信验证码" prop="code">
          <div class="code-row">
            <el-input v-model="resetForm.code" placeholder="请输入 6 位验证码" maxlength="6" clearable />
            <el-button
              type="primary"
              plain
              class="dialog-code-btn"
              :disabled="resetCooldown > 0 || sendingResetCode"
              :loading="sendingResetCode"
              @click="sendResetCode"
            >
              {{ resetCooldown > 0 ? `${resetCooldown}s 后重试` : '获取验证码' }}
            </el-button>
          </div>
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="resetForm.newPassword" type="password" show-password placeholder="请设置至少 6 位新密码" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input v-model="resetForm.confirmPassword" type="password" show-password placeholder="请再次输入新密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showResetDialog = false">取消</el-button>
        <el-button type="primary" :loading="resetLoading" @click="onResetPassword">确认重置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Iphone, Lock, Message, UserFilled, Setting, ArrowRight } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { useUserStore } from '@/stores/user'

const PHONE_REGEX = /^1[3-9]\d{9}$/
const VERIFY_CODE_REGEX = /^\d{6}$/

const router = useRouter()
const store = useUserStore()
const formRef = ref<FormInstance>()
const resetFormRef = ref<FormInstance>()
const loading = ref(false)
const sendingCode = ref(false)
const cooldown = ref(0)
const loginMode = ref<'password' | 'code'>('password')
let timer: number | null = null

const showResetDialog = ref(false)
const resetLoading = ref(false)
const sendingResetCode = ref(false)
const resetCooldown = ref(0)
let resetTimer: number | null = null

const form = reactive({
  phone: '13800001001',
  password: '123456',
  code: ''
})

const resetForm = reactive({
  phone: '',
  code: '',
  newPassword: '',
  confirmPassword: ''
})

const resetRules: FormRules = {
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (!PHONE_REGEX.test((value ?? '').trim())) {
          callback(new Error('请输入正确的手机号'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (!VERIFY_CODE_REGEX.test((value ?? '').trim())) {
          callback(new Error('请输入 6 位数字验证码'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if ((value ?? '').trim().length < 6) {
          callback(new Error('新密码长度不能少于 6 位'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if ((value ?? '').trim() !== resetForm.newPassword.trim()) {
          callback(new Error('两次输入的新密码不一致'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ]
}

const rules = computed<FormRules>(() => {
  if (loginMode.value === 'code') {
    return {
      phone: [
        { required: true, message: '请输入手机号', trigger: 'blur' },
        {
          validator: (_rule, value: string, callback) => {
            if (!PHONE_REGEX.test((value ?? '').trim())) {
              callback(new Error('请输入正确的手机号'))
              return
            }
            callback()
          },
          trigger: 'blur'
        }
      ],
      code: [
        { required: true, message: '请输入验证码', trigger: 'blur' },
        {
          validator: (_rule, value: string, callback) => {
            if (!VERIFY_CODE_REGEX.test((value ?? '').trim())) {
              callback(new Error('请输入 6 位数字验证码'))
              return
            }
            callback()
          },
          trigger: 'blur'
        }
      ]
    }
  }
  return {
    phone: [{ required: true, message: '请输入手机号', trigger: 'blur' }],
    password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
  }
})

function switchMode(mode: 'password' | 'code') {
  if (loginMode.value === mode) return
  loginMode.value = mode
  formRef.value?.clearValidate()
}

function sendCode() {
  if (cooldown.value > 0 || sendingCode.value) return
  const phone = form.phone.trim()
  if (!phone) {
    ElMessage.warning('请先输入手机号')
    return
  }
  if (!PHONE_REGEX.test(phone)) {
    ElMessage.warning('请输入正确的手机号')
    formRef.value?.validateField('phone').catch(() => {})
    return
  }
  sendingCode.value = true
  patientApi.sendCode(phone, 'LOGIN').then(() => {
    ElMessage.success('验证码已发送，请查看控制台')
    cooldown.value = 60
    timer = window.setInterval(() => {
      cooldown.value--
      if (cooldown.value <= 0 && timer) {
        clearInterval(timer)
        timer = null
      }
    }, 1000)
  }).catch((e: any) => {
    showApiError(e, '验证码发送失败')
  }).finally(() => {
    sendingCode.value = false
  })
}

async function onLogin() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  try {
    const res = loginMode.value === 'password'
      ? await patientApi.login({ phone: form.phone.trim(), password: form.password })
      : await patientApi.loginByCode({ phone: form.phone.trim(), code: form.code.trim() })
    store.login(res.data)
    ElMessage.success('登录成功')
    router.push('/patient/home')
  } catch (e: any) {
    showApiError(
      e,
      loginMode.value === 'password' ? '登录失败，请检查账号或密码' : '登录失败，请检查手机号或验证码'
    )
  } finally {
    loading.value = false
  }
}

function openResetDialog() {
  resetForm.phone = form.phone.trim()
  resetForm.code = ''
  resetForm.newPassword = ''
  resetForm.confirmPassword = ''
  showResetDialog.value = true
  resetFormRef.value?.clearValidate()
}

function sendResetCode() {
  if (resetCooldown.value > 0 || sendingResetCode.value) return
  const phone = resetForm.phone.trim()
  if (!phone) {
    ElMessage.warning('请先输入手机号')
    return
  }
  if (!PHONE_REGEX.test(phone)) {
    ElMessage.warning('请输入正确的手机号')
    resetFormRef.value?.validateField('phone').catch(() => {})
    return
  }
  sendingResetCode.value = true
  patientApi.sendCode(phone, 'RESET_PASSWORD').then(() => {
    ElMessage.success('验证码已发送，请查看控制台')
    resetCooldown.value = 60
    resetTimer = window.setInterval(() => {
      resetCooldown.value--
      if (resetCooldown.value <= 0 && resetTimer) {
        clearInterval(resetTimer)
        resetTimer = null
      }
    }, 1000)
  }).catch((e: any) => {
    showApiError(e, '验证码发送失败')
  }).finally(() => {
    sendingResetCode.value = false
  })
}

async function onResetPassword() {
  if (!resetFormRef.value) return
  const valid = await resetFormRef.value.validate().catch(() => false)
  if (!valid) return

  resetLoading.value = true
  try {
    const phone = resetForm.phone.trim()
    await patientApi.resetPassword({
      phone,
      code: resetForm.code.trim(),
      newPassword: resetForm.newPassword.trim()
    })
    ElMessage.success('密码重置成功，请使用新密码登录')
    showResetDialog.value = false
    loginMode.value = 'password'
    form.phone = phone
    form.password = ''
    formRef.value?.clearValidate()
  } catch (e: any) {
    showApiError(e, '密码重置失败')
  } finally {
    resetLoading.value = false
  }
}

onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
  if (resetTimer) clearInterval(resetTimer)
})
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 24px;
  position: relative;
}

.login-panel {
  display: grid;
  grid-template-columns: 1fr 1.15fr;
  width: 920px;
  max-width: 96vw;
  min-height: 560px;
  background: rgba(255, 255, 255, 0.98);
  backdrop-filter: blur(24px);
  border-radius: var(--sm-radius-xl);
  box-shadow: 0 28px 80px rgba(0, 0, 0, 0.24);
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.5);
  position: relative;
  z-index: 1;
}

.brand-side {
  background: linear-gradient(160deg, var(--sm-primary) 0%, var(--sm-primary-dark) 100%);
  color: #fff;
  padding: 48px 38px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  position: relative;
  overflow: hidden;
}

.brand-side::before {
  content: '';
  position: absolute;
  inset: 0;
  background:
    radial-gradient(circle at 25% 20%, rgba(0, 212, 170, 0.16) 0%, transparent 45%),
    radial-gradient(circle at 80% 85%, rgba(14, 165, 233, 0.14) 0%, transparent 45%);
  pointer-events: none;
}

.logo-ring {
  width: 96px;
  height: 96px;
  border-radius: 50%;
  padding: 4px;
  background: linear-gradient(135deg, rgba(0, 212, 170, 0.65), rgba(255, 255, 255, 0.2));
  margin-bottom: 18px;
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

.logo {
  width: 84px;
  height: 84px;
  border-radius: 50%;
  object-fit: cover;
  border: 3px solid rgba(255, 255, 255, 0.92);
}

.brand-title {
  color: #fff;
  font-size: 28px;
  font-weight: 700;
  letter-spacing: 3px;
  position: relative;
  z-index: 1;
}

.brand-subtitle {
  color: rgba(255, 255, 255, 0.72);
  font-size: 12px;
  letter-spacing: 2.5px;
  margin: 8px 0 16px;
  font-family: var(--sm-font-mono);
  position: relative;
  z-index: 1;
}

.health-bar {
  width: 84px;
  height: 4px;
  background: rgba(255, 255, 255, 0.2);
  border-radius: 2px;
  overflow: hidden;
  position: relative;
  z-index: 1;
}

.health-pulse {
  position: absolute;
  left: 0;
  top: 0;
  height: 100%;
  width: 40%;
  background: var(--sm-accent);
  border-radius: 2px;
  animation: healthMove 2.2s ease-in-out infinite;
  box-shadow: 0 0 12px var(--sm-accent-glow);
}

@keyframes healthMove {
  0%, 100% { left: -40%; }
  50% { left: 100%; }
}

.brand-desc {
  color: rgba(255, 255, 255, 0.8);
  font-size: 13px;
  margin-top: 22px;
  line-height: 1.75;
  max-width: 280px;
  position: relative;
  z-index: 1;
}

.brand-highlights {
  margin-top: 28px;
  width: 100%;
  max-width: 260px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  text-align: left;
  position: relative;
  z-index: 1;
}

.highlight-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 14px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.12);
  font-size: 12.5px;
  color: rgba(255, 255, 255, 0.9);
}

.highlight-item .dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--sm-accent);
  box-shadow: 0 0 8px var(--sm-accent-glow);
  flex-shrink: 0;
}

.form-side {
  padding: 44px 48px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.portal-pill {
  display: inline-block;
  font-size: 12px;
  font-weight: 600;
  color: var(--sm-primary);
  background: var(--sm-accent-soft);
  border: 1px solid rgba(0, 212, 170, 0.3);
  padding: 3px 12px;
  border-radius: 999px;
  margin-bottom: 12px;
}

.form-title {
  font-size: 26px;
  font-weight: 700;
  color: var(--sm-text);
  margin-bottom: 6px;
}

.form-subtitle {
  font-size: 13.5px;
  color: var(--sm-text-muted);
  margin-bottom: 18px;
}

.login-mode-tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
  padding: 4px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius);
  margin-bottom: 20px;
}

.mode-tab {
  height: 36px;
  border: none;
  border-radius: calc(var(--sm-radius) - 3px);
  background: transparent;
  color: var(--sm-text-muted);
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;
}

.mode-tab:hover {
  color: var(--sm-primary);
}

.mode-tab.active {
  background: #fff;
  color: var(--sm-primary);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.08);
}

.login-form :deep(.el-input__inner) {
  height: 44px;
}

.code-row {
  display: flex;
  gap: 10px;
  width: 100%;
}

.code-btn {
  flex-shrink: 0;
  height: 44px;
  min-width: 118px;
}

.password-item {
  margin-bottom: 14px;
}

.forgot-row {
  width: 100%;
  display: flex;
  justify-content: flex-end;
  margin-top: 6px;
}

.forgot-link {
  border: none;
  background: transparent;
  padding: 0;
  color: var(--sm-primary);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: color 0.2s;
}

.forgot-link:hover {
  color: var(--sm-accent-deep);
}

.dialog-hint {
  margin: 0 0 16px;
  font-size: 13px;
  color: var(--sm-text-muted);
  line-height: 1.6;
}

.dialog-code-btn {
  flex-shrink: 0;
  min-width: 112px;
}

.submit-item {
  margin-top: 8px;
  margin-bottom: 14px;
}

.submit-btn {
  width: 100%;
  height: 46px;
  font-size: 15px;
  letter-spacing: 3px;
}

.link-row {
  text-align: center;
  font-size: 13.5px;
}

.link-text {
  color: var(--sm-text-muted);
}

.link-action {
  color: var(--sm-primary);
  font-weight: 600;
  margin-left: 6px;
  cursor: pointer;
  transition: color 0.2s;
}

.link-action:hover {
  color: var(--sm-accent-deep);
}

.role-divider {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 26px 0 16px;
  color: var(--sm-text-muted);
  font-size: 12px;
}

.role-divider::before,
.role-divider::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--sm-border);
}

.role-btns {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.role-card {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius);
  cursor: pointer;
  transition: all 0.2s ease;
}

.role-card:hover {
  background: var(--sm-sky);
  border-color: rgba(0, 212, 170, 0.5);
  transform: translateY(-2px);
  box-shadow: var(--sm-shadow-sm);
}

.role-icon {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
  flex-shrink: 0;
}

.role-icon.doctor {
  background: #E8F7FA;
  color: var(--sm-primary);
}

.role-icon.admin {
  background: #ECFDF5;
  color: var(--sm-success);
}

.role-text {
  flex: 1;
  min-width: 0;
}

.role-label {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--sm-text);
}

.role-sub {
  font-size: 11px;
  color: var(--sm-text-muted);
}

.role-arrow {
  color: var(--sm-text-muted);
  font-size: 14px;
}

@media (max-width: 780px) {
  .login-panel {
    grid-template-columns: 1fr;
  }
  .brand-side {
    padding: 32px 24px;
  }
  .brand-highlights {
    display: none;
  }
  .form-side {
    padding: 32px 24px;
  }
  .role-btns {
    grid-template-columns: 1fr;
  }
}
</style>
