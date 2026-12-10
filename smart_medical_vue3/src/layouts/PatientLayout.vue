<template>
<div class="patient-layout">
  <van-nav-bar :title="title" left-arrow @click-left="router.back" fixed placeholder class="patient-nav">
    <template #right>
      <span class="nav-role-badge">用户端</span>
    </template>
  </van-nav-bar>

  <div class="patient-content">
    <router-view />
  </div>

  <van-tabbar v-model="active" route fixed class="patient-tabbar">
    <van-tabbar-item icon="home-o" to="/patient/home">首页</van-tabbar-item>
    <van-tabbar-item icon="notes-o" to="/patient/appointments">就诊</van-tabbar-item>
    <van-tabbar-item icon="chat-o" to="/patient/ai-triage">AI导诊</van-tabbar-item>
    <van-tabbar-item icon="user-o" to="/patient/profile">我的</van-tabbar-item>
  </van-tabbar>
</div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
const route = useRoute(), router = useRouter(), active = ref(0)
const title = computed(() => (route.meta?.title as string) || '智慧医疗')
</script>

<style scoped>
.patient-layout {
  min-height: 100vh;
  background: var(--sm-bg);
  padding-bottom: calc(60px + env(safe-area-inset-bottom));
}

.patient-content {
  padding: 12px 14px;
  padding-top: calc(var(--van-nav-bar-height) + 12px);
  padding-bottom: 70px;
}

.nav-role-badge {
  font-size: 11px;
  color: rgba(255, 255, 255, 0.9);
  background: rgba(255, 255, 255, 0.15);
  padding: 2px 8px;
  border-radius: 999px;
  border: 1px solid rgba(255, 255, 255, 0.25);
}

.patient-tabbar {
  background: rgba(255, 255, 255, 0.95) !important;
  backdrop-filter: blur(16px);
}
</style>
