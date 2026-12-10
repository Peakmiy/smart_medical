<template>
<div class="login-page sm-bg-gradient">
  <div class="sm-bg-grid"></div>
  <div class="sm-bg-pulse"></div>

  <div class="login-header sm-fade-up">
    <div class="logo-ring sm-heartbeat">
      <img class="logo" src="@/assets/logo.jpg" alt="logo"/>
    </div>
    <h1 class="title">智慧医疗</h1>
    <p class="subtitle">SMART MEDICAL · 用户登录</p>
    <div class="health-bar">
      <div class="health-pulse"></div>
    </div>
  </div>

  <div class="form-box sm-fade-up sm-delay-2">
    <div class="welcome-text">
      <h2>欢迎回来</h2>
      <p>请登录您的账号以继续预约与问诊</p>
    </div>

    <van-form @submit="onLogin">
      <van-cell-group inset class="login-fields">
        <van-field
          v-model="phone"
          name="phone"
          placeholder="请输入手机号"
          :rules="[{required:true,message:'请输入手机号'}]"
          left-icon="phone-o"
          class="login-field"
        />
        <van-field
          v-model="password"
          name="password"
          placeholder="请输入密码"
          type="password"
          :rules="[{required:true,message:'请输入密码'}]"
          left-icon="lock"
          class="login-field"
        />
      </van-cell-group>

      <div class="btn-row">
        <van-button round block type="primary" native-type="submit" :loading="loading" class="login-btn">
          登 录
        </van-button>
      </div>

      <div class="link-row">
        <span class="link-text">还没有账号？</span>
        <span class="link-action" @click="$router.push('/patient/register')">注册新账号</span>
      </div>

      <div class="sm-divider"></div>

      <div class="role-btns">
        <div class="role-card" @click="$router.push('/doctor/login')">
          <span class="role-icon">👨‍⚕️</span>
          <span class="role-label">医生入口</span>
        </div>
        <div class="role-card" @click="$router.push('/admin/login')">
          <span class="role-icon">🛡️</span>
          <span class="role-label">管理后台</span>
        </div>
      </div>
    </van-form>
  </div>
</div>
</template>

<script setup lang="ts">
import {ref} from 'vue'
import {patientApi} from '@/api/patient'
import {useUserStore} from '@/stores/user'
import {useRouter} from 'vue-router'
import {showToast} from 'vant'

const phone=ref(''), password=ref(''), loading=ref(false)
const store=useUserStore(), router=useRouter()

async function onLogin(){
  loading.value=true
  try{
    const res=await patientApi.login({phone: phone.value,password: password.value})
    store.login(res.data)
    showToast('登录成功')
    router.push('/patient/home')
  }catch(e:any){
    showToast(e.response?.data?.message || '登录失败')
  }finally{
    loading.value=false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
}

.login-header {
  text-align: center;
  padding: 56px 24px 32px;
  position: relative;
  z-index: 1;
}

.logo-ring {
  width: 96px;
  height: 96px;
  border-radius: 50%;
  margin: 0 auto 16px;
  padding: 4px;
  background: linear-gradient(135deg, rgba(0, 212, 170, 0.6), rgba(255, 255, 255, 0.2));
  display: flex;
  align-items: center;
  justify-content: center;
}

.logo {
  width: 84px;
  height: 84px;
  border-radius: 50%;
  object-fit: cover;
  border: 3px solid rgba(255, 255, 255, 0.9);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.2);
}

.title {
  color: #fff;
  font-size: 28px;
  font-weight: 700;
  letter-spacing: 2px;
  margin: 0;
}

.subtitle {
  color: rgba(255, 255, 255, 0.75);
  font-size: 12px;
  letter-spacing: 3px;
  margin: 8px 0 0;
  font-family: var(--sm-font-mono);
}

.health-bar {
  width: 80px;
  height: 4px;
  background: rgba(255, 255, 255, 0.2);
  border-radius: 2px;
  margin: 16px auto 0;
  overflow: hidden;
  position: relative;
}

.health-pulse {
  position: absolute;
  left: 0;
  top: 0;
  height: 100%;
  width: 40%;
  background: var(--sm-accent);
  border-radius: 2px;
  animation: healthMove 2s ease-in-out infinite;
  box-shadow: 0 0 12px var(--sm-accent-glow);
}

@keyframes healthMove {
  0%, 100% { left: -40%; }
  50% { left: 100%; }
}

.form-box {
  flex: 1;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(20px);
  border-radius: 28px 28px 0 0;
  padding: 28px 24px 40px;
  box-shadow: 0 -8px 32px rgba(0, 0, 0, 0.12);
  position: relative;
  z-index: 1;
}

.welcome-text {
  text-align: center;
  margin-bottom: 24px;
}

.welcome-text h2 {
  font-size: 22px;
  color: var(--sm-text);
  margin-bottom: 6px;
}

.welcome-text p {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.login-fields {
  border: 3px solid var(--sm-border);
  border-radius: var(--sm-radius-lg);
  overflow: hidden;
  box-shadow: var(--sm-shadow-sm);
}

.login-field {
  padding: 15px 0;
}

.login-field :deep(.van-field__left-icon) {
  color: var(--sm-primary);
  margin-right: 28px;
}

.btn-row {
  margin: 24px 8px 16px;
}

.login-btn {
  height: 46px;
  font-size: 16px;
  letter-spacing: 2px;
  border-radius: 24px !important;
}

.link-row {
  text-align: center;
  padding: 8px 0;
}

.link-text {
  font-size: 13px;
  color: var(--sm-text-muted);
  vertical-align: middle;
}

.link-action {
  font-size: 13px;
  color: var(--sm-primary);
  font-weight: 600;
  margin-left: 4px;
  cursor: pointer;
  transition: color 0.2s;
}

.link-action:hover {
  color: var(--sm-accent);
}

.role-btns {
  display: flex;
  justify-content: center;
  gap: 16px;
  padding: 8px 0;
}

.role-card {
  flex: 1;
  max-width: 140px;
  background: var(--sm-bg);
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius);
  padding: 14px 8px;
  text-align: center;
  cursor: pointer;
  transition: all 0.25s ease;
}

.role-card:hover {
  background: var(--sm-sky);
  border-color: rgba(0, 212, 170, 0.4);
  transform: translateY(-2px);
  box-shadow: var(--sm-shadow);
}

.role-icon {
  display: block;
  font-size: 24px;
  margin-bottom: 6px;
}

.role-label {
  font-size: 13px;
  color: var(--sm-text-secondary);
  font-weight: 500;
}
</style>
