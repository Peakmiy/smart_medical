<template>
<el-container class="admin-layout">
  <el-aside width="220px" class="admin-aside">
    <div class="brand">
      <div class="brand-dot"></div>
      <span class="brand-text">管理后台</span>
    </div>
    <div class="brand-sub">Smart Medical Admin</div>

    <el-menu router :default-active="route.path" class="admin-menu">
      <el-menu-item index="/admin/dashboard">
        <el-icon><DataAnalysis /></el-icon>
        <span>仪表盘</span>
      </el-menu-item>
      <el-menu-item index="/admin/departments">
        <el-icon><OfficeBuilding /></el-icon>
        <span>科室管理</span>
      </el-menu-item>
      <el-menu-item index="/admin/doctors">
        <el-icon><UserFilled /></el-icon>
        <span>医生管理</span>
      </el-menu-item>
      <el-menu-item index="/admin/patients">
        <el-icon><Avatar /></el-icon>
        <span>患者管理</span>
      </el-menu-item>
      <el-menu-item index="/admin/medicines">
        <el-icon><FirstAidKit /></el-icon>
        <span>药品管理</span>
      </el-menu-item>
      <el-menu-item index="/admin/pharmacy">
        <el-icon><Tickets /></el-icon>
        <span>药房发药</span>
      </el-menu-item>
      <el-menu-item index="/admin/schedules">
        <el-icon><Calendar /></el-icon>
        <span>排班管理</span>
      </el-menu-item>
      <el-menu-item index="/admin/knowledge">
        <el-icon><Reading /></el-icon>
        <span>知识库管理</span>
      </el-menu-item>
      <el-menu-item index="/admin/statistics">
        <el-icon><TrendCharts /></el-icon>
        <span>数据统计</span>
      </el-menu-item>
    </el-menu>

    <div class="aside-footer">
      <div class="admin-info" v-if="store.userName">
        <el-avatar :size="36" :icon="User" class="admin-avatar" />
        <div class="admin-meta">
          <div class="admin-name">{{ store.userName }}</div>
          <div class="admin-role">系统管理员</div>
        </div>
      </div>
      <el-button class="logout-btn" @click="logout">
        <el-icon><SwitchButton /></el-icon>
        <span>退出登录</span>
      </el-button>
    </div>
  </el-aside>

  <el-container class="admin-body">
    <el-header class="admin-header">
      <div class="header-left">
        <span class="page-title">{{ route.meta?.title || '仪表盘' }}</span>
      </div>
      <div class="header-right">
        <div class="status-pill">
          <span class="status-dot online"></span>
          <span>系统运行正常</span>
        </div>
      </div>
    </el-header>
    <el-main class="admin-main">
      <router-view />
    </el-main>
  </el-container>
</el-container>
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { DataAnalysis, OfficeBuilding, UserFilled, Avatar, FirstAidKit, Tickets, Calendar, Reading, TrendCharts, User, SwitchButton } from '@element-plus/icons-vue'

const route = useRoute(), router = useRouter(), store = useUserStore()
onMounted(() => store.refresh())
function logout() { store.logoutCurrent(); router.push('/admin/login') }
</script>

<style scoped>
.admin-layout {
  height: 100vh;
  overflow: hidden;
  background: var(--sm-bg);
}

.admin-aside {
  height: 100vh;
  background: linear-gradient(180deg, #0A2E36 0%, #051C21 100%);
  color: #fff;
  display: flex;
  flex-direction: column;
  position: relative;
  overflow: hidden;
}

.admin-body {
  flex: 1;
  overflow: hidden;
}

.admin-aside::before {
  content: '';
  position: absolute;
  inset: 0;
  background:
    radial-gradient(circle at 15% 15%, rgba(0, 212, 170, 0.1) 0%, transparent 40%),
    radial-gradient(circle at 85% 85%, rgba(14, 165, 233, 0.08) 0%, transparent 40%);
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
  font-size: 10px;
  color: rgba(255, 255, 255, 0.4);
  letter-spacing: 1.5px;
  font-family: var(--sm-font-mono);
  position: relative;
  z-index: 1;
}

.admin-menu {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  background: transparent !important;
  position: relative;
  z-index: 1;
  border-right: none;
}

.admin-menu::-webkit-scrollbar {
  width: 4px;
}

.admin-menu::-webkit-scrollbar-thumb {
  background: rgba(255, 255, 255, 0.15);
  border-radius: 4px;
}

.admin-menu :deep(.el-menu-item) {
  color: rgba(255, 255, 255, 0.7);
  border-radius: 0 24px 24px 0;
  margin: 4px 12px 4px 0;
  height: 48px;
}

.admin-menu :deep(.el-menu-item:hover) {
  color: #fff;
  background: rgba(0, 212, 170, 0.12);
}

.admin-menu :deep(.el-menu-item.is-active) {
  color: var(--sm-accent);
  background: rgba(0, 212, 170, 0.15);
}

.admin-menu :deep(.el-icon) {
  color: inherit;
  font-size: 18px;
}

.aside-footer {
  padding: 16px 20px 24px;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  position: relative;
  z-index: 1;
}

.admin-info {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.admin-avatar {
  background: rgba(0, 212, 170, 0.2);
  color: var(--sm-accent);
}

.admin-name {
  font-size: 14px;
  font-weight: 600;
  color: #fff;
}

.admin-role {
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

.admin-header {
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

.admin-main {
  height: calc(100vh - 64px);
  overflow-y: auto;
  padding: 24px;
  background: var(--sm-bg);
}

.admin-main::-webkit-scrollbar {
  width: 8px;
}

.admin-main::-webkit-scrollbar-thumb {
  background: rgba(10, 79, 92, 0.15);
  border-radius: 4px;
}

.admin-main::-webkit-scrollbar-track {
  background: transparent;
}
</style>
