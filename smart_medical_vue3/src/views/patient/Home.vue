<template>
  <div class="home-page sm-fade-up">
    <!-- 桌面端 Hero 横幅 -->
    <section class="hero-section">
      <div class="hero-main">
        <div class="hero-badge">
          <span class="badge-dot"></span>
          <span>在线诊疗服务正常运行中</span>
        </div>
        <h1 class="hero-title">
          你好，{{ userName }}<br />
          <span class="hero-highlight">欢迎使用智慧医疗服务平台</span>
        </h1>
        <p class="hero-desc">
          通过 AI 智能导诊快速匹配合适科室，在线预约专家排班，随时与医生实时问诊并查阅电子病历与处方。
        </p>
        <div class="hero-actions">
          <el-button size="large" class="hero-cta-primary" @click="router.push('/patient/ai-triage')">
            <el-icon><ChatDotRound /></el-icon>
            <span>开始 AI 智能导诊</span>
          </el-button>
          <el-button size="large" class="hero-cta-secondary" @click="router.push('/patient/departments')">
            <el-icon><Calendar /></el-icon>
            <span>立即预约挂号</span>
          </el-button>
        </div>
      </div>

      <div class="hero-right">
        <el-carousel :interval="4500" arrow="hover" height="230px" class="hero-carousel">
          <el-carousel-item v-for="(item, i) in banners" :key="i">
            <div class="banner-card" :style="{ background: item.gradient }" @click="router.push(item.to)">
              <div class="banner-top">
                <span class="banner-tag">{{ item.tag }}</span>
              </div>
              <div class="banner-body">
                <h3>{{ item.title }}</h3>
                <p>{{ item.desc }}</p>
              </div>
              <div class="banner-link">
                <span>立即体验</span>
                <el-icon><ArrowRight /></el-icon>
              </div>
            </div>
          </el-carousel-item>
        </el-carousel>
      </div>
    </section>

    <!-- 未完善真实姓名时的轻提示 -->
    <section
      v-if="showProfileTip"
      class="profile-tip-bar sm-surface-card is-interactive"
      @click="router.push('/patient/profile')"
    >
      <div class="profile-tip-left">
        <div class="profile-tip-icon">
          <el-icon :size="18"><User /></el-icon>
        </div>
        <div class="profile-tip-text">
          <span class="profile-tip-title">完善个人资料，就诊体验更顺畅</span>
          <span class="profile-tip-desc">您尚未填写真实姓名，补充基本信息有助于医生在问诊时更准确地了解您的情况</span>
        </div>
      </div>
      <div class="profile-tip-action">
        <span>去完善</span>
        <el-icon><ArrowRight /></el-icon>
      </div>
    </section>

    <!-- 快捷服务卡片网格 -->
    <section class="section-block">
      <div class="sm-section-title">核心服务入口</div>
      <div class="quick-grid">
        <div
          v-for="item in quickActions"
          :key="item.name"
          class="quick-card sm-surface-card is-interactive"
          @click="router.push(item.to)"
        >
          <div class="quick-icon" :style="{ background: item.bg, color: item.color }">
            <el-icon :size="24"><component :is="item.icon" /></el-icon>
          </div>
          <div class="quick-info">
            <div class="quick-title">{{ item.title }}</div>
            <div class="quick-desc">{{ item.desc }}</div>
          </div>
          <el-icon class="quick-arrow"><ArrowRight /></el-icon>
        </div>
      </div>
    </section>

    <!-- 科室搜索与卡片墙 -->
    <section class="section-block">
      <div class="dept-header">
        <div>
          <div class="sm-section-title" style="margin-bottom: 4px">门诊科室导航</div>
          <p class="dept-sub">选择科室查看出诊专家及排班号源</p>
        </div>
        <div class="dept-tools">
          <el-input
            v-model="searchQuery"
            placeholder="搜索科室名称或关键词..."
            clearable
            size="large"
            :prefix-icon="Search"
            class="dept-search"
          />
          <el-button plain @click="router.push('/patient/departments')">
            全部科室
            <el-icon class="el-icon--right"><ArrowRight /></el-icon>
          </el-button>
        </div>
      </div>

      <div v-if="loadingDepts" class="dept-skeleton">
        <el-skeleton :rows="3" animated />
      </div>

      <div v-else-if="filteredDepts.length" class="dept-grid">
        <div
          v-for="d in filteredDepts"
          :key="d.id"
          class="dept-card sm-surface-card is-interactive"
          @click="router.push('/patient/doctors/' + d.id)"
        >
          <div class="dept-card-top">
            <div class="dept-icon-box" :style="getDeptIconStyle(d.name)">
              <DepartmentIcon :name="d.name" :size="22" />
            </div>
            <el-icon class="dept-go"><ArrowRight /></el-icon>
          </div>
          <div class="dept-name">{{ d.name }}</div>
          <div class="dept-desc">{{ d.description || '点击查看科室坐诊医生与号源排班' }}</div>
        </div>
      </div>

      <el-empty v-else :description="searchQuery ? '未找到匹配的科室' : '暂无科室信息'" />
    </section>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  Search,
  ChatDotRound,
  Calendar,
  Document,
  User,
  ArrowRight
} from '@element-plus/icons-vue'
import DepartmentIcon from '@/components/DepartmentIcon.vue'
import { getDepartmentIconMeta } from '@/utils/departmentIcon'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const store = useUserStore()

const allDepts = ref<any[]>([])
const searchResults = ref<any[]>([])
const searchQuery = ref('')
const loadingDepts = ref(true)

const userName = computed(() => store.patientDisplayName)
const showProfileTip = computed(() => store.patientHasRealName === false)
const isSearching = computed(() => searchQuery.value.trim().length > 0)
const filteredDepts = computed(() => (isSearching.value ? searchResults.value : allDepts.value))

const banners = [
  {
    tag: 'AI 智能导诊',
    title: '不知道挂什么科？问问 AI 助手',
    desc: '自然语言描述症状，智能分析可能病因并推荐最合适的就诊科室',
    to: '/patient/ai-triage',
    gradient: 'linear-gradient(135deg, #008B7D 0%, #00C49A 100%)'
  },
  {
    tag: '预约挂号',
    title: '在线选医生，免排队候诊',
    desc: '实时查看各科室专家排班与剩余号源，一键确认预约',
    to: '/patient/departments',
    gradient: 'linear-gradient(135deg, #0A4F5C 0%, #167C8F 100%)'
  },
  {
    tag: '在线问诊',
    title: '医患实时沟通，电子病历随时查',
    desc: '预约支付后即可与医生在线图文沟通，诊疗结束后完整留存病历与处方',
    to: '/patient/appointments',
    gradient: 'linear-gradient(135deg, #0369A1 0%, #0EA5E9 100%)'
  }
]

function getDeptIconStyle(name?: string) {
  const meta = getDepartmentIconMeta(name)
  return {
    '--dept-bg': meta.bg,
    '--dept-color': meta.color,
    '--dept-shadow': meta.hoverShadow
  }
}

const quickActions = [
  {
    name: 'triage',
    title: 'AI 智能导诊',
    desc: '描述不适症状，智能推荐科室',
    icon: ChatDotRound,
    bg: '#E8FAF5',
    color: '#0A4F5C',
    to: '/patient/ai-triage'
  },
  {
    name: 'appoint',
    title: '科室预约挂号',
    desc: '按科室挑选医生与出诊时段',
    icon: Calendar,
    bg: '#E8F7FA',
    color: '#0E7490',
    to: '/patient/departments'
  },
  {
    name: 'records',
    title: '就诊记录与病历',
    desc: '查看历史问诊、诊断与处方',
    icon: Document,
    bg: '#EFF6FF',
    color: '#2563EB',
    to: '/patient/records'
  },
  {
    name: 'profile',
    title: '个人健康中心',
    desc: '维护基本资料与账号安全',
    icon: User,
    bg: '#F3E8FF',
    color: '#7C3AED',
    to: '/patient/profile'
  }
]

function extractList(res: any): any[] {
  if (Array.isArray(res)) return res
  if (Array.isArray(res?.data)) return res.data
  if (Array.isArray(res?.data?.records)) return res.data.records
  return []
}

let searchTimer: number | null = null

async function doSearch(keyword: string) {
  const q = keyword.trim()
  if (!q) {
    searchResults.value = []
    return
  }
  try {
    const r = await patientApi.getDepartments({ keyword: q })
    searchResults.value = extractList(r)
  } catch (e) {
    // 接口搜索异常时回退本地过滤
    const lower = q.toLowerCase()
    searchResults.value = allDepts.value.filter(
      (d: any) =>
        String(d.name || '').toLowerCase().includes(lower) ||
        String(d.description || '').toLowerCase().includes(lower)
    )
  }
}

watch(searchQuery, (val) => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => doSearch(val), 280)
})

onMounted(async () => {
  try {
    const r = await patientApi.getDepartments()
    allDepts.value = extractList(r)
  } catch (e: any) {
    showApiError(e, '科室列表加载失败')
  } finally {
    loadingDepts.value = false
  }
})

onUnmounted(() => {
  if (searchTimer) clearTimeout(searchTimer)
})
</script>

<style scoped>
.home-page {
  display: flex;
  flex-direction: column;
  gap: 32px;
}

/* ---------- Hero ---------- */
.hero-section {
  display: grid;
  grid-template-columns: 1.2fr 1fr;
  gap: 28px;
  padding: 36px 40px;
  border-radius: var(--sm-radius-xl);
  background: linear-gradient(135deg, #0A4F5C 0%, #0E6373 58%, #073842 100%);
  color: #fff;
  position: relative;
  overflow: hidden;
  box-shadow: 0 18px 46px rgba(10, 79, 92, 0.2);
}

.hero-section::before {
  content: '';
  position: absolute;
  inset: 0;
  background:
    radial-gradient(circle at 12% 20%, rgba(0, 212, 170, 0.2) 0%, transparent 40%),
    radial-gradient(circle at 85% 80%, rgba(14, 165, 233, 0.16) 0%, transparent 45%);
  pointer-events: none;
}

.hero-main {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.hero-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  align-self: flex-start;
  padding: 5px 14px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.2);
  font-size: 12px;
  color: rgba(255, 255, 255, 0.92);
  margin-bottom: 16px;
}

.badge-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--sm-accent);
  box-shadow: 0 0 10px var(--sm-accent);
}

.hero-title {
  color: #fff;
  font-size: 28px;
  font-weight: 700;
  line-height: 1.35;
  margin-bottom: 12px;
}

.hero-highlight {
  color: var(--sm-accent);
}

.hero-desc {
  color: rgba(255, 255, 255, 0.82);
  font-size: 14px;
  line-height: 1.75;
  max-width: 520px;
  margin-bottom: 24px;
}

.hero-actions {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}

.hero-cta-primary {
  background: linear-gradient(135deg, #00E0B5 0%, #00BD97 100%) !important;
  color: #05323B !important;
  font-weight: 700;
  border: none !important;
  border-radius: 10px !important;
  padding: 0 24px;
  height: 44px;
  box-shadow: 0 8px 24px rgba(0, 212, 170, 0.35) !important;
  transition: all 0.2s ease;
}

.hero-cta-primary:hover {
  background: linear-gradient(135deg, #1AE8C0 0%, #00CEA5 100%) !important;
  color: #042830 !important;
  transform: translateY(-1px);
  box-shadow: 0 10px 28px rgba(0, 212, 170, 0.45) !important;
}

.hero-cta-secondary {
  background: rgba(255, 255, 255, 0.14) !important;
  border: 1px solid rgba(255, 255, 255, 0.3) !important;
  color: #fff !important;
  height: 44px;
  padding: 0 22px;
  border-radius: 10px !important;
}

.hero-cta-secondary:hover {
  background: rgba(255, 255, 255, 0.22) !important;
}

.hero-right {
  position: relative;
  z-index: 1;
  min-width: 0;
}

.hero-carousel :deep(.el-carousel__container) {
  border-radius: var(--sm-radius-lg);
}

.banner-card {
  height: 100%;
  border-radius: var(--sm-radius-lg);
  padding: 24px 26px;
  color: #fff;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  cursor: pointer;
  border: 1px solid rgba(255, 255, 255, 0.18);
}

.banner-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.banner-tag {
  font-size: 12px;
  font-weight: 600;
  padding: 4px 10px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.18);
}

.banner-body h3 {
  color: #fff;
  font-size: 19px;
  margin-bottom: 6px;
}

.banner-body p {
  font-size: 13px;
  color: rgba(255, 255, 255, 0.88);
  line-height: 1.55;
}

.banner-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  font-weight: 600;
  color: #fff;
}

/* ---------- Profile Completion Tip ---------- */
.profile-tip-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 20px;
  background: linear-gradient(135deg, #F0FDFA 0%, #ECFDF5 100%);
  border: 1px solid rgba(0, 212, 170, 0.35);
}

.profile-tip-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.profile-tip-icon {
  width: 36px;
  height: 36px;
  border-radius: 10px;
  background: rgba(10, 79, 92, 0.1);
  color: var(--sm-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.profile-tip-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.profile-tip-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-primary);
}

.profile-tip-desc {
  font-size: 12.5px;
  color: var(--sm-text-secondary);
}

.profile-tip-action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 14px;
  border-radius: 999px;
  background: var(--sm-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  flex-shrink: 0;
  transition: background 0.2s ease, transform 0.2s ease;
}

.profile-tip-bar:hover .profile-tip-action {
  background: var(--sm-primary-light);
  transform: translateX(2px);
}

/* ---------- Quick grid ---------- */
.quick-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 18px;
}

.quick-card {
  padding: 20px;
  display: flex;
  align-items: center;
  gap: 14px;
}

.quick-icon {
  width: 50px;
  height: 50px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.quick-info {
  flex: 1;
  min-width: 0;
}

.quick-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--sm-text);
  margin-bottom: 3px;
}

.quick-desc {
  font-size: 12.5px;
  color: var(--sm-text-muted);
}

.quick-arrow {
  color: var(--sm-text-muted);
  transition: transform 0.2s ease, color 0.2s ease;
}

.quick-card:hover .quick-arrow {
  color: var(--sm-primary);
  transform: translateX(3px);
}

/* ---------- Departments ---------- */
.dept-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 16px;
  margin-bottom: 18px;
  flex-wrap: wrap;
}

.dept-sub {
  font-size: 13px;
  color: var(--sm-text-muted);
  padding-left: 14px;
}

.dept-tools {
  display: flex;
  align-items: center;
  gap: 12px;
}

.dept-search {
  width: 280px;
}

.dept-skeleton {
  background: #fff;
  padding: 24px;
  border-radius: var(--sm-radius-lg);
  border: 1px solid var(--sm-border);
}

.dept-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 18px;
}

.dept-card {
  padding: 22px 20px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.dept-card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.dept-icon-box {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: var(--dept-bg, var(--sm-sky));
  color: var(--dept-color, var(--sm-primary));
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.22s ease;
}

.dept-card:hover .dept-icon-box {
  background: var(--dept-color, var(--sm-primary));
  color: #fff;
  box-shadow: 0 6px 16px var(--dept-shadow, rgba(10, 79, 92, 0.24));
}

.dept-go {
  color: var(--sm-text-muted);
  transition: transform 0.2s ease, color 0.2s ease;
}

.dept-card:hover .dept-go {
  color: var(--sm-primary);
  transform: translateX(4px);
}

.dept-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--sm-text);
}

.dept-desc {
  font-size: 13px;
  color: var(--sm-text-secondary);
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* ---------- Responsive ---------- */
@media (max-width: 1080px) {
  .hero-section {
    grid-template-columns: 1fr;
    padding: 28px;
  }
  .quick-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .dept-grid {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 720px) {
  .profile-tip-bar {
    flex-direction: column;
    align-items: flex-start;
  }
  .quick-grid,
  .dept-grid {
    grid-template-columns: 1fr;
  }
  .dept-tools {
    width: 100%;
  }
  .dept-search {
    flex: 1;
    width: auto;
  }
}
</style>
