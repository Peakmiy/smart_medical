<template>
  <div class="register-page sm-bg-gradient">
    <div class="sm-bg-grid"></div>
    <div class="sm-bg-pulse"></div>

    <div class="register-panel sm-fade-up">
      <div class="brand-side">
        <div class="logo-ring sm-heartbeat">
          <img class="logo" src="@/assets/logo.jpg" alt="智慧医疗" />
        </div>
        <h1 class="brand-title">智慧医疗</h1>
        <p class="brand-subtitle">SMART MEDICAL · 新用户注册</p>
        <div class="health-bar"><div class="health-pulse"></div></div>
        <p class="brand-desc">加入智慧医疗服务平台，一站式管理个人健康档案、在线挂号与 AI 智能导诊</p>
      </div>

      <div class="form-side">
        <div class="back-action" @click="router.push('/patient/login')">
          <el-icon><ArrowLeft /></el-icon>
          <span>返回登录</span>
        </div>

        <h2 class="form-title">创建用户账号</h2>
        <p class="form-subtitle">填写手机号并验证即可快速注册</p>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          class="register-form"
          @submit.prevent="onRegister"
        >
          <el-form-item prop="phone">
            <el-input v-model="form.phone" placeholder="请输入手机号" size="large" clearable>
              <template #prefix><el-icon><Iphone /></el-icon></template>
            </el-input>
          </el-form-item>

          <el-form-item prop="code">
            <div class="code-row">
              <el-input v-model="form.code" placeholder="请输入验证码" size="large" clearable>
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

          <el-form-item prop="password">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="请设置登录密码"
              show-password
              size="large"
            >
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
          </el-form-item>

          <el-form-item class="submit-item">
            <el-button
              type="primary"
              size="large"
              class="submit-btn"
              native-type="submit"
              :loading="loading"
            >
              立即注册
            </el-button>
          </el-form-item>
        </el-form>

        <div class="link-row">
          <span class="link-text">已有账号？</span>
          <span class="link-action" @click="router.push('/patient/login')">直接登录</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { ArrowLeft, Iphone, Message, Lock } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const store = useUserStore()
const formRef = ref<FormInstance>()
const loading = ref(false)
const sendingCode = ref(false)
const cooldown = ref(0)
let timer: number | null = null

const form = reactive({
  phone: '',
  code: '',
  password: ''
})

const PHONE_REGEX = /^1[3-9]\d{9}$/
const VERIFY_CODE_REGEX = /^\d{6}$/

const rules: FormRules = {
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
  password: [{ required: true, message: '请设置密码', trigger: 'blur' }]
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
  patientApi.sendCode(phone, 'REGISTER').then(() => {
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

async function onRegister() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  try {
    const res = await patientApi.register({
      phone: form.phone.trim(),
      code: form.code.trim(),
      password: form.password
    })
    store.login(res.data)
    ElMessage.success('注册成功')
    router.push('/patient/home')
  } catch (e: any) {
    showApiError(e, '注册失败')
  } finally {
    loading.value = false
  }
}

onBeforeUnmount(() => {
  if (timer) clearInterval(timer)
})
</script>

<style scoped>
.register-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 24px;
  position: relative;
}

.register-panel {
  display: grid;
  grid-template-columns: 1fr 1.15fr;
  width: 900px;
  max-width: 96vw;
  min-height: 540px;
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
  padding: 48px 36px;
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
  max-width: 260px;
  position: relative;
  z-index: 1;
}

.form-side {
  padding: 44px 48px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  position: relative;
}

.back-action {
  position: absolute;
  top: 24px;
  left: 32px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--sm-text-muted);
  font-size: 13px;
  cursor: pointer;
  transition: color 0.2s;
}

.back-action:hover {
  color: var(--sm-primary);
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
  margin-bottom: 26px;
}

.register-form :deep(.el-input__inner) {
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

.submit-item {
  margin-top: 8px;
  margin-bottom: 14px;
}

.submit-btn {
  width: 100%;
  height: 46px;
  font-size: 15px;
  letter-spacing: 2px;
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
}

.link-action:hover {
  color: var(--sm-accent-deep);
}

@media (max-width: 780px) {
  .register-panel {
    grid-template-columns: 1fr;
  }
  .brand-side {
    padding: 32px 24px;
  }
  .form-side {
    padding: 56px 24px 32px;
  }
}
</style>
