<template>
  <div class="profile-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>个人中心</h1>
        <p>管理您的个人健康档案与账号安全设置</p>
      </div>
    </div>

    <div v-if="!loaded" class="skeleton-box sm-surface-card">
      <el-skeleton :rows="6" animated />
    </div>

    <div v-else class="profile-grid">
      <!-- 左侧：用户概览与统计卡片 -->
      <aside class="profile-summary sm-surface-card">
        <div class="summary-banner">
          <div class="avatar-circle" :class="{ 'is-multi': avatarText.length > 1 }">{{ avatarText }}</div>
          <h2>{{ summaryName }}</h2>
          <p>{{ profile.phone || '-' }}</p>
        </div>

        <div class="stats-grid">
          <div class="stat-box" @click="router.push('/patient/appointments')">
            <span class="stat-val">{{ stats.appointments }}</span>
            <span class="stat-lbl">预约总数</span>
          </div>
          <div class="stat-box" @click="router.push('/patient/records')">
            <span class="stat-val">{{ stats.consultations }}</span>
            <span class="stat-lbl">问诊记录</span>
          </div>
          <div class="stat-box" @click="router.push('/patient/records')">
            <span class="stat-val">{{ stats.completed }}</span>
            <span class="stat-lbl">已完结</span>
          </div>
        </div>

        <div class="summary-links">
          <div class="quick-link" @click="router.push('/patient/appointments')">
            <span><el-icon><Calendar /></el-icon> 我的预约</span>
            <el-icon><ArrowRight /></el-icon>
          </div>
          <div class="quick-link" @click="router.push('/patient/records')">
            <span><el-icon><Document /></el-icon> 就诊病历</span>
            <el-icon><ArrowRight /></el-icon>
          </div>
          <div class="quick-link" @click="router.push('/patient/ai-triage')">
            <span><el-icon><ChatDotRound /></el-icon> AI 智能导诊</span>
            <el-icon><ArrowRight /></el-icon>
          </div>
        </div>
      </aside>

      <!-- 右侧：基本资料表单 + 账号安全 -->
      <section class="profile-main">
        <div class="form-card sm-surface-card">
          <div class="card-head">
            <h3>基本资料</h3>
            <p>完善的个人信息有助于医生在问诊时更准确地了解您的情况</p>
          </div>

          <el-form
            ref="formRef"
            :model="editForm"
            :rules="formRules"
            label-width="96px"
            label-position="left"
            class="profile-form"
          >
            <el-form-item label="绑定手机号">
              <el-input :model-value="profile.phone || '-'" disabled />
            </el-form-item>

            <el-form-item label="真实姓名" prop="name">
              <el-input v-model="editForm.name" placeholder="请输入您的真实姓名" maxlength="50" clearable />
            </el-form-item>

            <el-form-item label="性别">
              <el-radio-group v-model="editForm.gender">
                <el-radio :value="1" border>男</el-radio>
                <el-radio :value="2" border>女</el-radio>
              </el-radio-group>
            </el-form-item>

            <el-form-item label="年龄">
              <el-input-number
                v-model="editForm.age"
                :min="0"
                :max="150"
                controls-position="right"
                placeholder="请输入年龄"
              />
              <span class="unit-text">岁</span>
            </el-form-item>

            <el-form-item>
              <el-button type="primary" :loading="saving" @click="save">保存个人资料</el-button>
            </el-form-item>
          </el-form>
        </div>

        <div class="security-card sm-surface-card">
          <div class="card-head">
            <h3>账号安全</h3>
            <p>定期更新密码可保障您的个人健康数据安全</p>
          </div>

          <div class="security-row">
            <div>
              <div class="sec-title">登录密码</div>
              <div class="sec-desc">用于患者端账号手机号密码登录</div>
            </div>
            <el-button plain type="primary" @click="showPwd = true">修改密码</el-button>
          </div>

          <div class="security-row danger-row">
            <div>
              <div class="sec-title">退出当前账号</div>
              <div class="sec-desc">退出后需重新登录方可预约与查看病历</div>
            </div>
            <el-button plain type="danger" @click="handleLogout">退出登录</el-button>
          </div>
        </div>
      </section>
    </div>

    <!-- 修改密码弹窗 -->
    <el-dialog v-model="showPwd" title="修改登录密码" width="440px" append-to-body :close-on-click-modal="false">
      <el-form :model="pwdForm" label-position="top">
        <el-form-item label="原密码">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password placeholder="请输入原密码" />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="请输入新密码" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showPwd = false">取消</el-button>
        <el-button type="primary" :loading="pwdLoading" @click="changePwd">确认修改</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Calendar, Document, ChatDotRound, ArrowRight } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { useUserStore } from '@/stores/user'
import { formatDefaultPatientName, getPatientAvatarText } from '@/utils/userDisplay'

const store = useUserStore()
const router = useRouter()
const formRef = ref<FormInstance>()

const profile = ref<any>({})
const editForm = ref<{ name: string; gender: number; age: number | undefined }>({
  name: '',
  gender: 1,
  age: undefined
})
const formRules: FormRules = {
  name: [
    {
      required: true,
      validator: (_rule, value, callback) => {
        if (!value || !String(value).trim()) {
          callback(new Error('请输入真实姓名'))
        } else {
          callback()
        }
      },
      trigger: ['blur', 'change']
    }
  ]
}
const saving = ref(false)
const showPwd = ref(false)
const pwdLoading = ref(false)
const pwdForm = ref({ oldPassword: '', newPassword: '' })
const loaded = ref(false)
const stats = ref({ appointments: 0, consultations: 0, completed: 0 })

const hasRealName = computed(() => !!String(profile.value.name || '').trim())
const summaryName = computed(() =>
  hasRealName.value ? String(profile.value.name).trim() : formatDefaultPatientName(profile.value.phone)
)
const avatarText = computed(() => getPatientAvatarText(summaryName.value, hasRealName.value))

async function loadData() {
  try {
    const [profileRes, apptRes, consultRes] = await Promise.all([
      patientApi.getProfile(),
      patientApi.getAppointments({ page: 1, size: 1 }).catch(() => null),
      patientApi.getConsultations({ page: 1, size: 50 }).catch(() => null)
    ])

    if (profileRes.data) {
      profile.value = profileRes.data
      store.setPatientProfileInfo(profileRes.data)
      editForm.value = {
        name: profileRes.data.name || '',
        gender: profileRes.data.gender || 1,
        age: profileRes.data.age !== null && profileRes.data.age !== undefined ? Number(profileRes.data.age) : undefined
      }
    }

    stats.value.appointments = apptRes?.data?.total || 0
    const consultRecords = consultRes?.data?.records || []
    stats.value.consultations = consultRes?.data?.total ?? consultRecords.length
    stats.value.completed = consultRecords.filter((c: any) => c.status === 'COMPLETED').length
  } catch (e: any) {
    showApiError(e, '个人资料加载失败，请重新登录')
  } finally {
    loaded.value = true
  }
}

async function save() {
  if (formRef.value) {
    const valid = await formRef.value.validate().catch(() => false)
    if (!valid) return
  }
  const trimmedName = editForm.value.name.trim()
  if (!trimmedName) {
    ElMessage.warning('请输入真实姓名')
    return
  }
  editForm.value.name = trimmedName
  saving.value = true
  try {
    await patientApi.updateProfile({
      ...editForm.value,
      name: trimmedName
    })
    store.setPatientProfileInfo({
      name: trimmedName,
      phone: profile.value.phone
    })
    ElMessage.success('个人资料已保存')
    await loadData()
  } catch (e: any) {
    showApiError(e, '保存失败')
  } finally {
    saving.value = false
  }
}

async function changePwd() {
  if (!pwdForm.value.oldPassword || !pwdForm.value.newPassword) {
    ElMessage.warning('请完整填写原密码和新密码')
    return
  }
  pwdLoading.value = true
  try {
    await patientApi.changePassword(pwdForm.value)
    ElMessage.success('密码修改成功，请使用新密码重新登录')
    showPwd.value = false
    pwdForm.value = { oldPassword: '', newPassword: '' }
    store.logoutCurrent({ skipBackend: true })
    router.push('/patient/login')
  } catch (e: any) {
    showApiError(e, '修改失败')
  } finally {
    pwdLoading.value = false
  }
}

async function handleLogout() {
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '退出登录', {
      confirmButtonText: '确定退出',
      cancelButtonText: '取消',
      type: 'warning'
    })
    store.logoutCurrent()
    ElMessage.success('已退出登录')
    router.push('/patient/login')
  } catch {
    // cancelled
  }
}

onMounted(loadData)
</script>

<style scoped>
.skeleton-box {
  padding: 32px;
}

.profile-grid {
  display: grid;
  grid-template-columns: 330px 1fr;
  gap: 24px;
  align-items: start;
}

.profile-summary {
  overflow: hidden;
}

.summary-banner {
  background: linear-gradient(145deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  padding: 30px 24px 24px;
  text-align: center;
}

.avatar-circle {
  width: 74px;
  height: 74px;
  border-radius: 50%;
  margin: 0 auto 12px;
  background: rgba(255, 255, 255, 0.2);
  border: 2px solid rgba(255, 255, 255, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28px;
  font-weight: 700;
}

.avatar-circle.is-multi {
  font-size: 22px;
}

.summary-banner h2 {
  color: #fff;
  font-size: 20px;
  margin-bottom: 4px;
}

.summary-banner p {
  color: rgba(255, 255, 255, 0.78);
  font-size: 13px;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  border-bottom: 1px solid var(--sm-border-light);
}

.stat-box {
  padding: 18px 8px;
  text-align: center;
  display: flex;
  flex-direction: column;
  gap: 4px;
  cursor: pointer;
  transition: background 0.2s;
}

.stat-box:hover {
  background: var(--sm-sky);
}

.stat-box + .stat-box {
  border-left: 1px solid var(--sm-border-light);
}

.stat-val {
  font-size: 22px;
  font-weight: 700;
  color: var(--sm-primary);
}

.stat-lbl {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.summary-links {
  padding: 12px 16px 16px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.quick-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 11px 12px;
  border-radius: 10px;
  font-size: 13.5px;
  color: var(--sm-text-secondary);
  cursor: pointer;
  transition: all 0.2s;
}

.quick-link span {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.quick-link:hover {
  background: var(--sm-surface-muted);
  color: var(--sm-primary);
}

/* ---------- Right Column ---------- */
.profile-main {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.form-card,
.security-card {
  padding: 26px 30px;
}

.card-head {
  padding-bottom: 16px;
  margin-bottom: 22px;
  border-bottom: 1px solid var(--sm-border-light);
}

.card-head h3 {
  font-size: 17px;
  margin-bottom: 4px;
}

.card-head p {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.profile-form {
  max-width: 520px;
}

.unit-text {
  margin-left: 10px;
  font-size: 13.5px;
  color: var(--sm-text-secondary);
}

.security-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 16px;
  border-radius: var(--sm-radius);
  background: var(--sm-surface-muted);
}

.security-row + .security-row {
  margin-top: 12px;
}

.sec-title {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--sm-text);
  margin-bottom: 2px;
}

.sec-desc {
  font-size: 12.5px;
  color: var(--sm-text-muted);
}

@media (max-width: 900px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }
}
</style>
