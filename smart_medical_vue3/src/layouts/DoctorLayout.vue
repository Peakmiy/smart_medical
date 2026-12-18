<template>
<el-container class="doctor-layout">
  <el-aside width="220px" class="doctor-aside">
    <div class="brand">
      <div class="brand-dot"></div>
      <span class="brand-text">医生工作台</span>
    </div>
    <div class="brand-sub">Smart Medical</div>

    <el-menu router :default-active="route.path" class="doctor-menu">
      <el-menu-item index="/doctor/dashboard">
        <el-icon><Monitor /></el-icon>
        <span>工作台</span>
      </el-menu-item>
      <el-menu-item index="/doctor/schedules">
        <el-icon><Calendar /></el-icon>
        <span>排班管理</span>
      </el-menu-item>
      <el-menu-item index="/doctor/appointments">
        <el-icon><List /></el-icon>
        <span>预约管理</span>
      </el-menu-item>
      <el-menu-item index="/doctor/consultations">
        <el-icon><ChatDotRound /></el-icon>
        <span>问诊管理</span>
      </el-menu-item>
      <el-menu-item index="/doctor/profile">
        <el-icon><User /></el-icon>
        <span>个人信息</span>
      </el-menu-item>
    </el-menu>

    <div class="aside-footer">
      <div class="doctor-info" v-if="store.userName">
        <UserAvatar
          :src="store.avatar"
          :text="store.userName ? store.userName.charAt(0) : '医'"
          :size="36"
          class="doctor-avatar"
        />
        <div class="doctor-meta">
          <div class="doctor-name">{{ store.userName }}</div>
          <div class="doctor-role">医生</div>
        </div>
      </div>
      <el-button class="logout-btn" @click="logout">
        <el-icon><SwitchButton /></el-icon>
        <span>退出登录</span>
      </el-button>
    </div>
  </el-aside>

  <el-container class="doctor-body">
    <el-header class="doctor-header">
      <div class="header-left">
        <span class="page-title">{{ route.meta?.title || '工作台' }}</span>
      </div>
      <div class="header-right">
        <div class="status-pill">
          <span class="status-dot online"></span>
          <span>在线接诊</span>
        </div>
      </div>
    </el-header>
    <el-main class="doctor-main">
      <router-view />
    </el-main>
  </el-container>
</el-container>
</template>

<script setup lang="ts">
import { onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElNotification } from 'element-plus'
import { useUserStore } from '@/stores/user'
import UserAvatar from '@/components/UserAvatar.vue'
import {
  connectNotifications,
  disconnectNotifications,
  subscribeNotifications,
  type RealtimeNotificationEvent
} from '@/utils/notificationSocket'
import { Monitor, Calendar, List, ChatDotRound, User, SwitchButton } from '@element-plus/icons-vue'

const route = useRoute(), router = useRouter(), store = useUserStore()
let unsubscribe: (() => void) | null = null

function handleDoctorNotification(evt: RealtimeNotificationEvent) {
  if (evt.event === 'APPOINTMENT_PAID') {
    ElNotification({
      title: evt.title || '患者已完成挂号支付',
      message: evt.message || '有新的已支付预约，点击前往预约管理确认接诊',
      type: 'success',
      duration: 5000,
      onClick: () => {
        if (route.path !== '/doctor/appointments') {
          router.push('/doctor/appointments')
        }
      }
    })
  } else if (evt.event === 'APPOINTMENT_CREATED') {
    ElNotification({
      title: evt.title || '收到新的挂号预约',
      message: evt.message || '患者已提交预约，请留意待支付状态更新',
      type: 'info',
      duration: 4000,
      onClick: () => {
        if (route.path !== '/doctor/appointments') {
          router.push('/doctor/appointments')
        }
      }
    })
  } else if (evt.event === 'APPOINTMENT_CANCELLED') {
    ElNotification({
      title: evt.title || '预约已取消',
      message: evt.message || '有预约已取消并释放号源',
      type: 'warning',
      duration: 4000
    })
  } else if (evt.event === 'SCHEDULE_SUSPENDED') {
    ElNotification({
      title: evt.title || '排班已停诊',
      message: evt.message || '您的门诊排班已被设为停诊，点击查看排班管理',
      type: 'warning',
      duration: 7000,
      onClick: () => {
        if (route.path !== '/doctor/schedules') {
          router.push('/doctor/schedules')
        }
      }
    })
  } else if (evt.event === 'SCHEDULE_UPDATED') {
    ElNotification({
      title: evt.title || '排班变更通知',
      message: evt.message || '您的门诊排班信息已更新，点击查看排班管理',
      type: 'info',
      duration: 5000,
      onClick: () => {
        if (route.path !== '/doctor/schedules') {
          router.push('/doctor/schedules')
        }
      }
    })
  }
}

onMounted(() => {
  store.refresh()
  store.syncProfile('DOCTOR')
  connectNotifications('DOCTOR')
  unsubscribe = subscribeNotifications('DOCTOR', handleDoctorNotification)
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribe = null
  disconnectNotifications('DOCTOR')
})

function logout() {
  disconnectNotifications('DOCTOR')
  store.logoutCurrent()
  router.push('/doctor/login')
}
</script>

<style scoped>
.doctor-layout {
  height: 100vh;
  overflow: hidden;
  background: var(--sm-bg);
}

.doctor-aside {
  height: 100vh;
  background: linear-gradient(180deg, #0A3A42 0%, #06282E 100%);
  color: #fff;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.doctor-body {
  flex: 1;
  overflow: hidden;
}

.doctor-aside::before {
  content: '';
  position: absolute;
  inset: 0;
  background:
    radial-gradient(circle at 20% 10%, rgba(0, 212, 170, 0.1) 0%, transparent 40%),
    radial-gradient(circle at 80% 90%, rgba(14, 165, 233, 0.08) 0%, transparent 40%);
  pointer-events: none;
}

.brand {
  padding: 28px 20px 6px;
  display: flex;
  align-items: center;
  gap: 10px;
  position: relative;
  z-index: 1;
}

.brand-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--sm-accent);
  box-shadow: 0 0 12px var(--sm-accent-glow);
}

.brand-text {
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 1px;
}

.brand-sub {
  padding: 0 20px 20px;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.45);
  letter-spacing: 2px;
  font-family: var(--sm-font-mono);
  position: relative;
  z-index: 1;
}

.doctor-menu {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  background: transparent !important;
  position: relative;
  z-index: 1;
  border-right: none;
}

.doctor-menu::-webkit-scrollbar {
  width: 4px;
}

.doctor-menu::-webkit-scrollbar-thumb {
  background: rgba(255, 255, 255, 0.15);
  border-radius: 4px;
}

.doctor-menu :deep(.el-menu-item) {
  color: rgba(255, 255, 255, 0.7);
  border-radius: 0 24px 24px 0;
  margin: 4px 12px 4px 0;
  height: 48px;
}

.doctor-menu :deep(.el-menu-item:hover) {
  color: #fff;
  background: rgba(0, 212, 170, 0.12);
}

.doctor-menu :deep(.el-menu-item.is-active) {
  color: var(--sm-accent);
  background: rgba(0, 212, 170, 0.15);
}

.doctor-menu :deep(.el-icon) {
  color: inherit;
  font-size: 18px;
}

.aside-footer {
  padding: 16px 20px 24px;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  position: relative;
  z-index: 1;
}

.doctor-info {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.doctor-avatar {
  background: rgba(0, 212, 170, 0.2);
  color: var(--sm-accent);
}

.doctor-name {
  font-size: 14px;
  font-weight: 600;
  color: #fff;
}

.doctor-role {
  font-size: 11px;
  color: rgba(255, 255, 255, 0.5);
}

.logout-btn {
  width: 100%;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.12);
  color: rgba(255, 255, 255, 0.75);
  border-radius: 10px;
  transition: all 0.2s;
}

.logout-btn:hover {
  background: rgba(255, 255, 255, 0.15);
  color: #fff;
}

.doctor-header {
  background: rgba(255, 255, 255, 0.95) !important;
  backdrop-filter: blur(12px);
  border-bottom: 1px solid var(--sm-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 28px;
  height: 64px;
}

.page-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--sm-text);
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  background: var(--sm-accent-soft);
  color: var(--sm-primary);
  border-radius: 999px;
  font-size: 13px;
  font-weight: 500;
  border: 1px solid rgba(0, 212, 170, 0.25);
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.status-dot.online {
  background: var(--sm-success);
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.2);
}

.doctor-main {
  height: calc(100vh - 64px);
  overflow-y: auto;
  padding: 24px;
  background: var(--sm-bg);
}

.doctor-main::-webkit-scrollbar {
  width: 8px;
}

.doctor-main::-webkit-scrollbar-thumb {
  background: rgba(10, 79, 92, 0.15);
  border-radius: 4px;
}

.doctor-main::-webkit-scrollbar-track {
  background: transparent;
}
</style>
