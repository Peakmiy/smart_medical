<template>
  <div class="patient-shell" :class="{ 'is-workspace': isWorkspace }">
    <!-- 桌面端顶部水平导航栏 -->
    <header class="portal-header">
      <div class="header-inner">
        <div class="brand-area" @click="router.push('/patient/home')">
          <img class="brand-logo" src="@/assets/logo.jpg" alt="智慧医疗" />
          <div class="brand-titles">
            <span class="brand-name">智慧医疗</span>
            <span class="brand-en">SMART MEDICAL</span>
          </div>
        </div>

        <nav class="main-nav" aria-label="主导航">
          <router-link
            v-for="item in navItems"
            :key="item.to"
            :to="item.to"
            class="nav-link"
            :class="{ active: isNavActive(item) }"
          >
            <el-icon class="nav-icon"><component :is="item.icon" /></el-icon>
            <span>{{ item.label }}</span>
            <span v-if="item.badge" class="nav-ai-pill">{{ item.badge }}</span>
          </router-link>
        </nav>

        <div class="header-right">
          <el-dropdown trigger="click" @command="handleUserCommand">
            <div class="user-trigger">
              <UserAvatar
                :src="store.avatar"
                :text="avatarChar"
                :size="32"
                class="user-avatar"
              />
              <div class="user-meta">
                <span class="user-name">{{ displayName }}</span>
                <span class="user-tag">用户端</span>
              </div>
              <el-icon class="user-caret"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">
                  <el-icon><User /></el-icon>个人中心
                </el-dropdown-item>
                <el-dropdown-item command="appointments">
                  <el-icon><Calendar /></el-icon>我的预约
                </el-dropdown-item>
                <el-dropdown-item command="records">
                  <el-icon><Document /></el-icon>就诊记录
                </el-dropdown-item>
                <el-dropdown-item divided command="logout">
                  <el-icon><SwitchButton /></el-icon>退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>

          <!-- 窄屏折叠菜单按钮 -->
          <el-button class="mobile-menu-btn" text circle @click="mobileMenuOpen = true">
            <el-icon :size="22"><Menu /></el-icon>
          </el-button>
        </div>
      </div>
    </header>

    <!-- 窄屏响应式抽屉导航 -->
    <el-drawer
      v-model="mobileMenuOpen"
      direction="rtl"
      size="260px"
      :with-header="false"
      append-to-body
      class="mobile-nav-drawer"
    >
      <div class="drawer-brand">
        <img class="brand-logo" src="@/assets/logo.jpg" alt="智慧医疗" />
        <div class="brand-titles">
          <span class="brand-name">智慧医疗</span>
          <span class="brand-en">用户服务平台</span>
        </div>
      </div>
      <div class="drawer-links">
        <div
          v-for="item in navItems"
          :key="item.to"
          class="drawer-link"
          :class="{ active: isNavActive(item) }"
          @click="goAndClose(item.to)"
        >
          <el-icon><component :is="item.icon" /></el-icon>
          <span>{{ item.label }}</span>
        </div>
        <div
          class="drawer-link"
          :class="{ active: route.path === '/patient/profile' }"
          @click="goAndClose('/patient/profile')"
        >
          <el-icon><User /></el-icon>
          <span>个人中心</span>
        </div>
      </div>
      <div class="drawer-footer">
        <el-button type="danger" plain style="width: 100%" @click="handleLogout">
          <el-icon><SwitchButton /></el-icon>退出登录
        </el-button>
      </div>
    </el-drawer>

    <!-- 主内容区域 -->
    <main class="portal-main" :class="{ 'workspace-main': isWorkspace }">
      <div v-if="!isWorkspace && breadcrumbs.length" class="breadcrumb-bar">
        <div class="breadcrumb-inner">
          <el-breadcrumb separator="/">
            <el-breadcrumb-item :to="{ path: '/patient/home' }">首页</el-breadcrumb-item>
            <el-breadcrumb-item
              v-for="(crumb, idx) in breadcrumbs"
              :key="idx"
              :to="crumb.to ? { path: crumb.to } : undefined"
            >
              {{ crumb.label }}
            </el-breadcrumb-item>
          </el-breadcrumb>
          <el-button text size="small" class="back-link-btn" @click="router.back()">
            <el-icon><ArrowLeft /></el-icon>返回上一页
          </el-button>
        </div>
      </div>

      <div :class="isWorkspace ? 'workspace-container' : 'content-container'">
        <router-view />
      </div>
    </main>

    <!-- 常规页面底部页脚 -->
    <footer v-if="!isWorkspace" class="portal-footer">
      <div class="footer-inner">
        <span>© {{ new Date().getFullYear() }} Smart Medical 智慧医疗服务平台</span>
        <span class="footer-tip">AI 导诊与在线咨询仅供参考，急重症请及时前往医院急诊</span>
      </div>
    </footer>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus'
import {
  HomeFilled,
  OfficeBuilding,
  ChatDotRound,
  Calendar,
  Document,
  User,
  ArrowDown,
  ArrowLeft,
  SwitchButton,
  Menu
} from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import UserAvatar from '@/components/UserAvatar.vue'
import {
  connectNotifications,
  disconnectNotifications,
  subscribeNotifications,
  type RealtimeNotificationEvent
} from '@/utils/notificationSocket'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
const mobileMenuOpen = ref(false)
let unsubscribe: (() => void) | null = null

function handlePatientNotification(evt: RealtimeNotificationEvent) {
  if (evt.event === 'APPOINTMENT_CONFIRMED') {
    ElNotification({
      title: evt.title || '医生已确认接诊',
      message: evt.message || '医生已确认接诊，点击立即进入在线问诊',
      type: 'success',
      duration: 6000,
      onClick: () => {
        if (evt.appointmentId) {
          router.push(`/patient/consultation/${evt.appointmentId}`)
        } else {
          router.push('/patient/appointments')
        }
      }
    })
  } else if (evt.event === 'APPOINTMENT_COMPLETED') {
    const inSameConsultation =
      route.name === 'Consultation' && String(route.params.id) === String(evt.appointmentId)
    if (inSameConsultation) return
    ElNotification({
      title: evt.title || '本次问诊已完成',
      message: evt.message || '医生已结束问诊，点击查看电子病历与处方',
      type: 'info',
      duration: 5000,
      onClick: () => {
        if (evt.appointmentId) {
          router.push(`/patient/record/${evt.appointmentId}`)
        } else {
          router.push('/patient/records')
        }
      }
    })
  } else if (evt.event === 'PRESCRIPTION_DISPENSED') {
    ElNotification({
      title: evt.title || '处方已完成发药',
      message: evt.message || '您的处方已由药房核销发药，请按医嘱规范用药',
      type: 'success',
      duration: 6000,
      onClick: () => {
        if (evt.appointmentId) {
          router.push(`/patient/record/${evt.appointmentId}`)
        } else {
          router.push('/patient/records')
        }
      }
    })
  } else if (evt.event === 'SCHEDULE_SUSPENDED') {
    ElNotification({
      title: evt.title || '门诊停诊通知',
      message: evt.message || '您预约的门诊已停诊，预约已自动取消并退款，点击查看详情',
      type: 'warning',
      duration: 8000,
      onClick: () => {
        if (route.path !== '/patient/appointments') {
          router.push('/patient/appointments')
        }
      }
    })
  }
}

onMounted(() => {
  store.refresh()
  store.syncProfile('PATIENT')
  connectNotifications('PATIENT')
  unsubscribe = subscribeNotifications('PATIENT', handlePatientNotification)
})

onBeforeUnmount(() => {
  unsubscribe?.()
  unsubscribe = null
  disconnectNotifications('PATIENT')
})

const navItems = [
  { label: '首页', to: '/patient/home', icon: HomeFilled, match: ['/patient/home'] },
  {
    label: '科室挂号',
    to: '/patient/departments',
    icon: OfficeBuilding,
    match: ['/patient/departments', '/patient/doctors', '/patient/doctor', '/patient/appointment']
  },
  { label: 'AI 导诊', to: '/patient/ai-triage', icon: ChatDotRound, badge: 'AI', match: ['/patient/ai-triage'] },
  {
    label: '我的预约',
    to: '/patient/appointments',
    icon: Calendar,
    match: ['/patient/appointments', '/patient/consultation']
  },
  {
    label: '就诊记录',
    to: '/patient/records',
    icon: Document,
    match: ['/patient/records', '/patient/record']
  }
]

const isWorkspace = computed(() =>
  route.name === 'AiTriage' || route.name === 'Consultation'
)

const displayName = computed(() => store.patientDisplayName)
const avatarChar = computed(() => store.patientAvatarText)

function isNavActive(item: (typeof navItems)[number]) {
  return item.match.some(prefix => {
    if (prefix === '/patient/appointment') {
      return route.path === '/patient/appointment'
    }
    return route.path === prefix || route.path.startsWith(prefix + '/')
  })
}

const breadcrumbs = computed(() => {
  const name = route.name as string
  if (name === 'DoctorsByDept') {
    return [
      { label: '科室挂号', to: '/patient/departments' },
      { label: '医生列表' }
    ]
  }
  if (name === 'DoctorDetail') {
    return [
      { label: '科室挂号', to: '/patient/departments' },
      { label: '医生详情与排班' }
    ]
  }
  if (name === 'Appointment') {
    return [
      { label: '科室挂号', to: '/patient/departments' },
      { label: '确认预约' }
    ]
  }
  if (name === 'RecordDetail') {
    return [
      { label: '就诊记录', to: '/patient/records' },
      { label: '病历与处方详情' }
    ]
  }
  return []
})

function goAndClose(path: string) {
  mobileMenuOpen.value = false
  router.push(path)
}

function handleUserCommand(cmd: string) {
  if (cmd === 'profile') router.push('/patient/profile')
  else if (cmd === 'appointments') router.push('/patient/appointments')
  else if (cmd === 'records') router.push('/patient/records')
  else if (cmd === 'logout') handleLogout()
}

async function handleLogout() {
  try {
    await ElMessageBox.confirm('确定要退出当前账号吗？', '退出登录', {
      confirmButtonText: '确定退出',
      cancelButtonText: '取消',
      type: 'warning'
    })
    mobileMenuOpen.value = false
    disconnectNotifications('PATIENT')
    store.logoutCurrent()
    ElMessage.success('已退出登录')
    router.push('/patient/login')
  } catch {
    // cancelled
  }
}
</script>

<style scoped>
.patient-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--sm-bg);
}

.patient-shell.is-workspace {
  height: 100vh;
  overflow: hidden;
}

/* ---------- Header ---------- */
.portal-header {
  position: sticky;
  top: 0;
  z-index: 100;
  height: var(--sm-header-height);
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: blur(16px);
  border-bottom: 1px solid var(--sm-border);
  box-shadow: 0 2px 12px rgba(10, 79, 92, 0.04);
  flex-shrink: 0;
}

.header-inner {
  max-width: 1380px;
  height: 100%;
  margin: 0 auto;
  padding: 0 28px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
}

.brand-area {
  display: flex;
  align-items: center;
  gap: 12px;
  cursor: pointer;
  flex-shrink: 0;
  user-select: none;
}

.brand-logo {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  object-fit: cover;
  border: 2px solid rgba(0, 212, 170, 0.45);
  box-shadow: 0 3px 10px rgba(10, 79, 92, 0.14);
}

.brand-titles {
  display: flex;
  flex-direction: column;
  line-height: 1.15;
}

.brand-name {
  font-size: 17px;
  font-weight: 700;
  color: var(--sm-primary);
  letter-spacing: 1px;
}

.brand-en {
  font-size: 10px;
  color: var(--sm-text-muted);
  letter-spacing: 1.6px;
  font-family: var(--sm-font-mono);
}

/* ---------- Nav ---------- */
.main-nav {
  display: flex;
  align-items: center;
  gap: 6px;
}

.nav-link {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 40px;
  padding: 0 16px;
  border-radius: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--sm-text-secondary);
  transition: all 0.2s ease;
  white-space: nowrap;
}

.nav-link:hover {
  color: var(--sm-primary);
  background: var(--sm-sky);
}

.nav-link.active {
  color: var(--sm-primary);
  font-weight: 600;
  background: linear-gradient(135deg, rgba(10, 79, 92, 0.09) 0%, rgba(0, 212, 170, 0.14) 100%);
}

.nav-link.active::after {
  content: '';
  position: absolute;
  bottom: -14px;
  left: 16px;
  right: 16px;
  height: 3px;
  border-radius: 3px 3px 0 0;
  background: linear-gradient(90deg, var(--sm-primary), var(--sm-accent));
}

.nav-icon {
  font-size: 16px;
}

.nav-ai-pill {
  font-size: 10px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 999px;
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-accent-deep) 100%);
  color: #fff;
  letter-spacing: 0.5px;
}

/* ---------- Right user ---------- */
.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 5px 12px 5px 6px;
  border-radius: 999px;
  border: 1px solid var(--sm-border);
  background: #fff;
  cursor: pointer;
  transition: all 0.2s ease;
}

.user-trigger:hover {
  border-color: rgba(10, 79, 92, 0.35);
  box-shadow: var(--sm-shadow-xs);
}

.user-avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.user-avatar.is-multi {
  font-size: 11px;
  letter-spacing: -0.5px;
}

.user-meta {
  display: flex;
  flex-direction: column;
  line-height: 1.2;
}

.user-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text);
  max-width: 150px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-tag {
  font-size: 11px;
  color: var(--sm-text-muted);
}

.user-caret {
  color: var(--sm-text-muted);
  font-size: 13px;
}

.mobile-menu-btn {
  display: none;
  color: var(--sm-primary);
}

/* ---------- Main ---------- */
.portal-main {
  flex: 1;
  display: flex;
  flex-direction: column;
}

.portal-main.workspace-main {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.breadcrumb-bar {
  background: rgba(255, 255, 255, 0.72);
  border-bottom: 1px solid var(--sm-border-light);
}

.breadcrumb-inner {
  max-width: var(--sm-container-width);
  margin: 0 auto;
  padding: 12px 24px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.back-link-btn {
  color: var(--sm-text-secondary);
}

.back-link-btn:hover {
  color: var(--sm-primary);
}

.content-container {
  width: 100%;
  max-width: var(--sm-container-width);
  margin: 0 auto;
  padding: 28px 24px 48px;
  flex: 1;
}

.workspace-container {
  width: 100%;
  max-width: 1440px;
  height: 100%;
  margin: 0 auto;
  padding: 18px 24px 20px;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

/* ---------- Footer ---------- */
.portal-footer {
  border-top: 1px solid var(--sm-border-light);
  background: rgba(255, 255, 255, 0.75);
  margin-top: auto;
}

.footer-inner {
  max-width: var(--sm-container-width);
  margin: 0 auto;
  padding: 18px 24px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 12px;
  color: var(--sm-text-muted);
}

/* ---------- Drawer ---------- */
.drawer-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 4px 20px;
  border-bottom: 1px solid var(--sm-border-light);
  margin-bottom: 14px;
}

.drawer-links {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.drawer-link {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  font-size: 14px;
  font-weight: 500;
  color: var(--sm-text-secondary);
  cursor: pointer;
}

.drawer-link.active {
  background: var(--sm-sky);
  color: var(--sm-primary);
  font-weight: 600;
}

.drawer-footer {
  margin-top: 28px;
  padding-top: 16px;
  border-top: 1px solid var(--sm-border-light);
}

/* ---------- Responsive ---------- */
@media (max-width: 960px) {
  .main-nav {
    display: none;
  }
  .mobile-menu-btn {
    display: inline-flex;
  }
  .header-inner {
    padding: 0 16px;
  }
  .user-meta {
    display: none;
  }
  .user-trigger {
    padding: 4px 8px 4px 4px;
  }
  .content-container {
    padding: 20px 16px 36px;
  }
  .workspace-container {
    padding: 10px 12px 12px;
  }
}
</style>
