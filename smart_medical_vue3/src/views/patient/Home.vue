<template>
<div class="home-page sm-fade-up">
  <div class="home-header">
    <div class="greeting">
      <p class="greeting-sub">您好，欢迎回到</p>
      <h1 class="greeting-title">智慧医疗服务平台</h1>
    </div>
    <div class="header-card">
      <div class="header-card-text">
        <span class="header-card-label">今日健康指数</span>
        <span class="header-card-value">91</span>
      </div>
      <div class="header-card-icon">💚</div>
    </div>
  </div>

  <el-carousel :interval="4000" arrow="never" indicator-position="outside" height="140px" class="banner-carousel">
    <el-carousel-item v-for="(item,i) in banners" :key="i">
      <div class="banner-slide" :style="{background: item.gradient}">
        <div class="banner-icon">{{ item.icon }}</div>
        <div class="banner-content">
          <div class="banner-title">{{ item.title }}</div>
          <div class="banner-desc">{{ item.desc }}</div>
        </div>
      </div>
    </el-carousel-item>
  </el-carousel>

  <div class="quick-actions">
    <div class="section-title">快捷服务</div>
    <van-grid :column-num="3" :border="false">
      <van-grid-item v-for="a in quickActions" :key="a.name" :icon="a.icon" :text="a.text" :to="a.to" class="quick-item"/>
    </van-grid>
  </div>

  <div class="search-bar">
    <el-input
      v-model="searchQuery"
      placeholder="搜索科室"
      clearable
      :prefix-icon="Search"
      class="dept-search-input"
    />
  </div>

  <div class="dept-section">
    <div class="section-title">科室列表</div>
    <van-grid :column-num="3" :border="false" v-if="filteredDepts.length">
      <van-grid-item v-for="d in filteredDepts" :key="d.id" :text="d.name" :icon="d.icon||'medal-o'"
        @click="$router.push('/patient/doctors/'+d.id)" class="dept-item"/>
    </van-grid>
    <van-empty v-else-if="searchQuery" description="未找到相应科室" />
    <van-loading v-else style="text-align:center;padding:30px"/>
  </div>
</div>
</template>

<script setup lang="ts">
import {ref,onMounted,onUnmounted,computed,watch} from "vue";
import {patientApi} from "@/api/patient";
import {Search} from "@element-plus/icons-vue";

import {showToast} from "vant";
const allDepts=ref([]);
const searchResults=ref([]);
const searchQuery=ref('');
const isSearching=computed(()=>searchQuery.value.trim().length>0);
const filteredDepts=computed(()=>isSearching.value?searchResults.value:allDepts.value);

let searchTimer:number|null=null;
const doSearch=async (keyword:string)=>{
  const q=keyword.trim();
  if(!q){
    searchResults.value=[];
    return;
  }
  try{
    const r=await patientApi.getDepartments({keyword:q});
    searchResults.value=r||[];
  }catch(e:any){
    searchResults.value=[];
    console.error('Search departments failed:',e);
  }
};
watch(searchQuery,(val)=>{
  if(searchTimer) clearTimeout(searchTimer);
  searchTimer=window.setTimeout(()=>doSearch(val),300);
});
const banners=[
  {title:'预约挂号', desc:'在线预约，减少排队', icon:'📅', gradient:'linear-gradient(135deg, #0A4F5C 0%, #126B7A 100%)'},
  {title:'智能导诊', desc:'AI 辅助，精准分诊', icon:'🤖', gradient:'linear-gradient(135deg, #00A896 0%, #00D4AA 100%)'},
  {title:'在线问诊', desc:'随时随地，医患沟通', icon:'💬', gradient:'linear-gradient(135deg, #0EA5E9 0%, #38BDF8 100%)'},
];
const quickActions=[
  {name:'triage', text:'智能导诊', icon:'search', to:'/patient/ai-triage'},
  {name:'appoint', text:'预约挂号', icon:'calendar-o', to:'/patient/departments'},
  {name:'records', text:'就诊记录', icon:'records', to:'/patient/records'},
];
onMounted(async()=>{
  try{
    const r=await patientApi.getDepartments();
    allDepts.value=r.data||[];
  }catch(e){
    showToast('科室加载失败');
    console.error('Failed to load departments:', e)
  }
});
onUnmounted(()=>{
  if(searchTimer) clearTimeout(searchTimer);
});
</script>

<style scoped>
.home-page {
  padding-bottom: 20px;
}

.search-bar {
  margin-bottom: 16px;
}

.dept-search-input :deep(.el-input__wrapper) {
  border-radius: 24px;
  box-shadow: 0 2px 12px rgba(10, 79, 92, 0.08);
  padding: 4px 16px;
  background: #fff;
}

.dept-search-input :deep(.el-input__inner) {
  height: 40px;
  font-size: 14px;
}

.dept-search-input :deep(.el-input__prefix-inner) {
  color: var(--sm-primary);
}

.home-header {
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  border-radius: var(--sm-radius-xl);
  padding: 22px 20px;
  margin-bottom: 16px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  position: relative;
  overflow: hidden;
}

.home-header::after {
  content: '';
  position: absolute;
  right: -30px;
  top: -30px;
  width: 140px;
  height: 140px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.06);
}

.greeting {
  position: relative;
  z-index: 1;
}

.greeting-sub {
  color: rgba(255, 255, 255, 0.75);
  font-size: 12px;
  margin-bottom: 4px;
}

.greeting-title {
  color: #fff;
  font-size: 19px;
  font-weight: 700;
}

.header-card {
  background: rgba(255, 255, 255, 0.14);
  backdrop-filter: blur(8px);
  border: 1px solid rgba(255, 255, 255, 0.2);
  border-radius: var(--sm-radius);
  padding: 10px 14px;
  display: flex;
  align-items: center;
  gap: 10px;
  position: relative;
  z-index: 1;
}

.header-card-text {
  display: flex;
  flex-direction: column;
}

.header-card-label {
  color: rgba(255, 255, 255, 0.75);
  font-size: 11px;
}

.header-card-value {
  color: var(--sm-accent);
  font-size: 24px;
  font-weight: 700;
  line-height: 1;
}

.header-card-icon {
  font-size: 26px;
}

.banner-carousel {
  margin-bottom: 16px;
}

.banner-slide {
  height: 140px;
  border-radius: var(--sm-radius-lg);
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 0 22px;
  color: #fff;
  box-shadow: var(--sm-shadow);
}

.banner-icon {
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28px;
  flex-shrink: 0;
}

.banner-title {
  font-size: 20px;
  font-weight: 700;
  margin-bottom: 4px;
}

.banner-desc {
  font-size: 13px;
  opacity: 0.9;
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

.quick-actions {
  margin-bottom: 20px;
}

.quick-item :deep(.van-grid-item__content) {
  border-radius: var(--sm-radius);
  background: var(--sm-surface);
}

.quick-item :deep(.van-grid-item__icon) {
  color: var(--sm-primary);
  font-size: 28px;
}

.dept-section {
  margin-bottom: 20px;
}

.dept-item :deep(.van-grid-item__content) {
  border-radius: var(--sm-radius);
  background: var(--sm-surface);
}

.dept-item :deep(.van-grid-item__icon) {
  color: var(--sm-primary-light);
}
</style>
