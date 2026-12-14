<template>
<div class="login-page sm-bg-gradient">
  <div class="sm-bg-grid"></div>
  <div class="sm-bg-pulse"></div>

  <div class="login-panel sm-fade-up">
    <div class="brand-side">
      <div class="logo-ring sm-heartbeat">
        <img class="logo" src="@/assets/test.png" alt="admin"/>
      </div>
      <h1 class="brand-title">智慧医疗</h1>
      <p class="brand-subtitle">SMART MEDICAL · 管理后台</p>
      <div class="health-bar"><div class="health-pulse"></div></div>
      <p class="brand-desc">数据驱动医院运营，让管理决策更科学、更高效</p>
    </div>

    <div class="form-side">
      <div class="back-action" @click="router.push('/patient/login')">
        <el-icon><ArrowLeft /></el-icon>
        <span>返回用户端</span>
      </div>

      <h2 class="form-title">管理员登录</h2>
      <p class="form-subtitle">请输入管理员账号和密码</p>

      <el-form :model="form" class="login-form" @submit.prevent="doLogin">
        <el-form-item>
          <el-input v-model="form.username" placeholder="请输入用户名" size="large">
            <template #prefix><el-icon><User /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-form-item>
          <el-input v-model="form.password" type="password" placeholder="请输入密码" show-password size="large">
            <template #prefix><el-icon><Lock /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" size="large" style="width:100%;height:46px" native-type="submit" :loading="loading">
            登 录
          </el-button>
        </el-form-item>
      </el-form>
    </div>
  </div>
</div>
</template>

<script setup lang="ts">
import {ref} from 'vue'
import {showApiError} from '@/api'
import {adminApi} from '@/api/admin'
import {useUserStore} from '@/stores/user'
import {useRouter} from 'vue-router'
import {ElMessage} from 'element-plus'
import { ArrowLeft, User, Lock } from '@element-plus/icons-vue'

const form=ref({username:'admin',password:'admin123'}),
    loading=ref(false),
    store=useUserStore(),
    router=useRouter()

async function doLogin(){
  if(!form.value.username || !form.value.password){
    ElMessage.warning('请输入用户名和密码')
    return
  }
  loading.value=true
  try{
    const res=await adminApi.login(form.value)
    store.login(res.data)
    ElMessage.success('登录成功')
    router.push('/admin/dashboard')
  }catch(e:any){
    showApiError(e, '登录失败')
  }finally{
    loading.value=false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 20px;
  position: relative;
}

.login-panel {
  display: grid;
  grid-template-columns: 1fr 1.1fr;
  width: 860px;
  max-width: 92vw;
  min-height: 520px;
  background: rgba(255, 255, 255, 0.97);
  backdrop-filter: blur(24px);
  border-radius: var(--sm-radius-xl);
  box-shadow: 0 24px 80px rgba(0, 0, 0, 0.22);
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.5);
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
    radial-gradient(circle at 30% 20%, rgba(0, 212, 170, 0.15) 0%, transparent 45%),
    radial-gradient(circle at 70% 80%, rgba(14, 165, 233, 0.12) 0%, transparent 45%);
}

.logo-ring {
  width: 100px;
  height: 100px;
  border-radius: 50%;
  padding: 4px;
  background: linear-gradient(135deg, rgba(0, 212, 170, 0.6), rgba(255, 255, 255, 0.2));
  margin-bottom: 20px;
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

.logo {
  width: 88px;
  height: 88px;
  border-radius: 50%;
  object-fit: cover;
  border: 3px solid rgba(255, 255, 255, 0.9);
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
  color: rgba(255, 255, 255, 0.7);
  font-size: 12px;
  letter-spacing: 3px;
  margin: 8px 0 16px;
  font-family: var(--sm-font-mono);
  position: relative;
  z-index: 1;
}

.health-bar {
  width: 80px;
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
  animation: healthMove 2s ease-in-out infinite;
  box-shadow: 0 0 12px var(--sm-accent-glow);
}

@keyframes healthMove {
  0%, 100% { left: -40%; }
  50% { left: 100%; }
}

.brand-desc {
  color: rgba(255, 255, 255, 0.75);
  font-size: 13px;
  margin-top: 28px;
  line-height: 1.7;
  max-width: 220px;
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
  left: 28px;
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
  color: var(--sm-text);
  margin-bottom: 6px;
}

.form-subtitle {
  font-size: 13px;
  color: var(--sm-text-muted);
  margin-bottom: 28px;
}

.login-form :deep(.el-input__inner) {
  height: 46px;
}

@media (max-width: 720px) {
  .login-panel {
    grid-template-columns: 1fr;
  }
  .brand-side {
    padding: 32px 24px;
    min-height: 220px;
  }
  .form-side {
    padding: 56px 24px 32px;
  }
  .brand-desc {
    margin-top: 16px;
  }
}
</style>
