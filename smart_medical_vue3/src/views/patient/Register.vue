<template>
<div class="register-page sm-bg-gradient">
  <div class="sm-bg-grid"></div>
  <div class="sm-bg-pulse"></div>

  <div class="register-header sm-fade-up">
    <div class="back-btn" @click="$router.back()">
      <van-icon name="arrow-left" />
    </div>
    <div class="logo-ring sm-heartbeat">
      <img class="logo" src="@/assets/logo.jpg" alt="logo"/>
    </div>
    <h1 class="title">注册账号</h1>
    <p class="subtitle">加入智慧医疗，开启便捷就医</p>
  </div>

  <div class="form-box sm-fade-up sm-delay-2">
    <van-form @submit="onRegister">
      <van-cell-group class="register-fields">
        <van-field
          v-model="phone"
          name="phone"
          label="手机号"
          placeholder="请输入手机号"
          :rules="[{required:true}]"
          left-icon="phone-o"
        />
        <van-field
          v-model="code"
          name="code"
          label="验证码"
          placeholder="请输入验证码"
          :rules="[{required:true}]"
        >
          <template #button>
            <van-button size="small" type="primary" @click="sendCode" :disabled="cooldown>0" class="code-btn">
              {{cooldown>0?cooldown+'s':'获取验证码'}}
            </van-button>
          </template>
        </van-field>
        <van-field
          v-model="password"
          name="password"
          label="密码"
          placeholder="请设置密码"
          type="password"
          :rules="[{required:true}]"
          left-icon="lock"
        />
      </van-cell-group>

      <div class="btn-row">
        <van-button round block type="primary" native-type="submit" :loading="loading" class="register-btn">
          注 册
        </van-button>
      </div>

      <div class="link-row">
        <span class="link-text">已有账号？</span>
        <span class="link-action" @click="$router.push('/patient/login')">立即登录</span>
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

const phone=ref(''),code=ref(''),password=ref(''),loading=ref(false),cooldown=ref(0),store=useUserStore(),router=useRouter()

function sendCode(){
    patientApi.sendCode(phone.value).then(()=>{
        showToast('验证码已发送，请查看控制台')
            cooldown.value=60
            const t=setInterval(()=>{
                cooldown.value--;
                if(cooldown.value<=0)clearInterval(t)
            },1000)
}).catch((e:any)=>showToast(e.response?.data?.message||'发送失败'))
}

async function onRegister(){
  loading.value=true
  try{
    const res=await patientApi.register({phone:phone.value,code:code.value,password:password.value})
    store.login(res.data)
    showToast('注册成功')
    router.push('/patient/home')
  }catch(e:any){
    showToast(e.response?.data?.message||'注册失败')
  }finally{loading.value=false}
}
</script>

<style scoped>
.register-page{
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  position: relative;
}

.register-header {
  text-align: center;
  padding: 44px 24px 28px;
  position: relative;
  z-index: 1;
}

.back-btn {
  position: absolute;
  left: 16px;
  top: 16px;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.12);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 18px;
  cursor: pointer;
  transition: background 0.2s;
}

.back-btn:hover {
  background: rgba(255, 255, 255, 0.2);
}

.logo-ring {
  width: 88px;
  height: 88px;
  border-radius: 50%;
  margin: 0 auto 16px;
  padding: 4px;
  background: linear-gradient(135deg, rgba(0, 212, 170, 0.6), rgba(255, 255, 255, 0.2));
  display: flex;
  align-items: center;
  justify-content: center;
}

.logo {
  width: 76px;
  height: 76px;
  border-radius: 50%;
  object-fit: cover;
  border: 3px solid rgba(255, 255, 255, 0.9);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.2);
}

.title {
  color: #fff;
  font-size: 26px;
  font-weight: 700;
  margin: 0;
}

.subtitle {
  color: rgba(255, 255, 255, 0.75);
  font-size: 13px;
  margin: 8px 0 0;
}

.form-box{
  flex: 1;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(20px);
  border-radius: 28px 28px 0 0;
  padding: 28px 24px 40px;
  box-shadow: 0 -8px 32px rgba(0, 0, 0, 0.12);
  position: relative;
  z-index: 1;
}

.register-fields {
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius-lg);
  overflow: hidden;
  box-shadow: var(--sm-shadow-sm);
}

.code-btn {
  border-radius: 10px !important;
  height: 30px;
  padding: 0 12px;
}

.btn-row {
  margin: 24px 8px 16px;
}

.register-btn {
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
</style>
