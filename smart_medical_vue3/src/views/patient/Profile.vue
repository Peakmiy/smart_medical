<template>
<div class="profile-page sm-fade-up">
  <div class="profile-header">
    <div class="profile-info">
      <div class="profile-avatar">{{ avatarText }}</div>
      <div class="profile-text">
        <h1>{{ profile.name || '患者用户' }}</h1>
        <p>{{ profile.phone || '-' }}</p>
      </div>
    </div>
    <div class="profile-card">
      <div class="profile-stat">
        <span class="value">{{ stats.appointments }}</span>
        <span class="label">预约</span>
      </div>
      <div class="profile-stat">
        <span class="value">{{ stats.records }}</span>
        <span class="label">病历</span>
      </div>
      <div class="profile-stat">
        <span class="value">{{ stats.consultations }}</span>
        <span class="label">咨询</span>
      </div>
    </div>
  </div>

  <div class="section-title">个人资料</div>
  <van-cell-group inset v-if="loaded" class="profile-form">
    <van-cell title="手机号" :value="profile.phone||'-'" class="readonly-cell"/>
    <van-cell title="姓名" is-link @click="showEdit=true">
      <template #value>
        <van-field v-if="showEdit" v-model="editForm.name" style="padding:0" placeholder="请输入姓名"/>
        <span v-else>{{profile.name||'未设置'}}</span>
      </template>
    </van-cell>
    <van-cell title="性别">
      <template #value>
        <van-radio-group v-model="editForm.gender" direction="horizontal">
          <van-radio :name="1">男</van-radio>
          <van-radio :name="2">女</van-radio>
        </van-radio-group>
      </template>
    </van-cell>
    <van-cell title="年龄">
      <template #value>
        <van-field v-model="editForm.age" type="number" style="padding:0;width:80px" placeholder="岁"/>
      </template>
    </van-cell>
  </van-cell-group>

  <div v-if="loaded" class="btn-group">
    <van-button round block type="primary" @click="save" :loading="loading">保存资料</van-button>
  </div>

  <div class="section-title">账号安全</div>
  <van-cell-group v-if="loaded" inset class="profile-form">
    <van-cell title="修改密码" is-link @click="showPwd=true">
      <template #right-icon><van-icon name="arrow" class="cell-arrow"/></template>
    </van-cell>
  </van-cell-group>

  <div v-if="loaded" class="btn-group">
    <van-button round block plain type="danger" @click="handleLogout" class="logout-btn">退出登录</van-button>
  </div>

  <van-dialog v-model:show="showPwd" title="修改密码" show-cancel-button @confirm="changePwd">
    <van-field v-model="pwdForm.oldPassword" type="password" placeholder="原密码" style="margin:8px 0"/>
    <van-field v-model="pwdForm.newPassword" type="password" placeholder="新密码"/>
  </van-dialog>

  <van-loading v-if="!loaded" style="text-align:center;padding:40px"/>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted,computed} from 'vue'
import {patientApi} from '@/api/patient'
import {showToast, showConfirmDialog} from 'vant'
import {useUserStore} from '@/stores/user'
import {useRouter} from 'vue-router'
const store = useUserStore()
const router = useRouter()
const profile=ref<any>({}),
  editForm=ref({name:'',gender:1,age:''}),
  loading=ref(false),
  showPwd=ref(false),
  pwdForm=ref({oldPassword:'',newPassword:''}),
  showEdit=ref(false),
  loaded=ref(false),
  stats=ref({appointments:0,records:0,consultations:0})

const avatarText = computed(() => {
  const n = profile.value.name
  return n ? n.charAt(0) : '患'
})

async function loadData(){
  try{
    const r=await patientApi.getProfile()
    if(r.data){
      profile.value=r.data
      editForm.value={name:r.data.name||'',gender:r.data.gender||1,age:r.data.age||''}
    }
    const ar = await patientApi.getAppointments({page:1,size:1})
    stats.value.appointments = ar.data.total || 0
  }catch(e:any){
    showToast('加载失败，请重新登录')
  }finally{
    loaded.value=true
  }
}
async function save(){
  loading.value=true
  try{
    await patientApi.updateProfile(editForm.value)
    showToast('保存成功')
    showEdit.value=false
    loaded.value=false
    await loadData()
  }catch(e:any){
    showToast(e.response?.data?.message||'保存失败')
  }finally{loading.value=false}
}
async function changePwd(){
  try{
    await patientApi.changePassword(pwdForm.value)
    showToast('密码修改成功')
    showPwd.value=false
  }catch(e:any){
    showToast(e.response?.data?.message||'修改失败')
  }
}
async function handleLogout() {
  try {
    await showConfirmDialog({ title: '提示', message: '确定要退出登录吗？' })
    store.logoutCurrent()
    showToast('已退出登录')
    router.push('/patient/login')
  } catch { /* 用户取消 */ }
}
onMounted(loadData)
</script>

<style scoped>
.profile-page {
  padding-bottom: 24px;
}

.profile-header {
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  border-radius: var(--sm-radius-xl);
  padding: 24px 20px;
  margin-bottom: 20px;
  position: relative;
  overflow: hidden;
}

.profile-header::after {
  content: '';
  position: absolute;
  right: -20px;
  top: -20px;
  width: 120px;
  height: 120px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.06);
}

.profile-info {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 20px;
  position: relative;
  z-index: 1;
}

.profile-avatar {
  width: 64px;
  height: 64px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  border: 2px solid rgba(255, 255, 255, 0.35);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26px;
  color: #fff;
  font-weight: 600;
}

.profile-text h1 {
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  margin-bottom: 4px;
}

.profile-text p {
  color: rgba(255, 255, 255, 0.75);
  font-size: 13px;
}

.profile-card {
  background: rgba(255, 255, 255, 0.12);
  backdrop-filter: blur(8px);
  border: 1px solid rgba(255, 255, 255, 0.15);
  border-radius: var(--sm-radius);
  display: flex;
  justify-content: space-around;
  padding: 14px 0;
  position: relative;
  z-index: 1;
}

.profile-stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.profile-stat .value {
  color: #fff;
  font-size: 22px;
  font-weight: 700;
}

.profile-stat .label {
  color: rgba(255, 255, 255, 0.7);
  font-size: 12px;
}

.section-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--sm-text);
  margin-bottom: 12px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.section-title::before {
  content: '';
  width: 4px;
  height: 16px;
  background: linear-gradient(180deg, var(--sm-accent) 0%, var(--sm-primary) 100%);
  border-radius: 2px;
}

.profile-form {
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius-lg);
  overflow: hidden;
  box-shadow: var(--sm-shadow-sm);
  margin-bottom: 16px;
}

.readonly-cell :deep(.van-cell__value) {
  color: var(--sm-text-muted);
}

.btn-group {
  margin: 0 4px 20px;
}

.logout-btn {
  border-radius: 24px !important;
}

.cell-arrow {
  color: var(--sm-text-muted);
}
</style>
