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
          <div class="summary-avatar-wrap">
            <AvatarUploader
              v-model="editForm.avatar"
              variant="banner"
              :size="76"
              :fallback-text="avatarText"
              @uploaded="persistAvatar"
              @removed="() => persistAvatar('')"
            />
          </div>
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
            <el-form-item label="个人头像">
              <AvatarUploader
                v-model="editForm.avatar"
                variant="form"
                :size="60"
                :fallback-text="avatarText"
                @uploaded="persistAvatar"
                @removed="() => persistAvatar('')"
              />
            </el-form-item>

            <el-form-item label="绑定手机号">
              <el-input :model-value="profile.phone || '-'" disabled />
            </el-form-item>

            <el-form-item label="真实姓名" prop="name">
              <el-input v-model="editForm.name" placeholder="请输入您的真实姓名" maxlength="50" clearable />
            </el-form-item>

            <el-form-item label="身份证号" prop="idCard">
              <div v-if="hasSavedIdCard && !editingIdCard" class="idcard-readonly-row">
                <el-input :model-value="profile.idCard" disabled class="idcard-mono-input" />
                <el-button plain type="primary" @click="startEditIdCard">修改</el-button>
              </div>
              <div v-else class="idcard-edit-wrap">
                <div class="idcard-input-row">
                  <el-input
                    v-model="editForm.idCard"
                    placeholder="选填，请输入 18 位居民身份证号"
                    maxlength="18"
                    clearable
                    class="idcard-mono-input"
                  />
                  <el-button v-if="hasSavedIdCard" plain @click="cancelEditIdCard">取消</el-button>
                </div>
                <div class="field-hint">
                  {{ hasSavedIdCard ? '请输入新的 18 位身份证号，留空保存可清除已填信息' : '身份证号仅用于实名就诊核验，保存后将自动脱敏展示' }}
                </div>
              </div>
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
              <div class="sec-desc">用于用户端账号手机号密码登录</div>
            </div>
            <el-button plain type="primary" @click="openPwdDialog">修改密码</el-button>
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

    <!-- 修改 / 重置密码弹窗 -->
    <el-dialog v-model="showPwd" title="修改登录密码" width="440px" append-to-body :close-on-click-modal="false">
      <div class="pwd-mode-tabs" role="tablist" aria-label="修改密码方式">
        <button
          type="button"
          role="tab"
          class="pwd-mode-tab"
          :class="{ active: pwdMode === 'old' }"
          :aria-selected="pwdMode === 'old'"
          @click="switchPwdMode('old')"
        >
          原密码修改
        </button>
        <button
          type="button"
          role="tab"
          class="pwd-mode-tab"
          :class="{ active: pwdMode === 'code' }"
          :aria-selected="pwdMode === 'code'"
          @click="switchPwdMode('code')"
        >
          验证码重置
        </button>
      </div>

      <el-form v-if="pwdMode === 'old'" :model="pwdForm" label-position="top">
        <el-form-item label="原密码">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password placeholder="请输入原密码" />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="请输入至少 6 位新密码" />
        </el-form-item>
      </el-form>

      <el-form
        v-else
        ref="resetPwdFormRef"
        :model="resetPwdForm"
        :rules="resetPwdRules"
        label-position="top"
        @submit.prevent="changePwd"
      >
        <el-form-item label="绑定手机号">
          <el-input :model-value="profile.phone || '-'" disabled />
        </el-form-item>
        <el-form-item label="短信验证码" prop="code">
          <div class="pwd-code-row">
            <el-input v-model="resetPwdForm.code" placeholder="请输入 6 位验证码" maxlength="6" clearable />
            <el-button
              type="primary"
              plain
              class="pwd-code-btn"
              :disabled="pwdCooldown > 0 || sendingPwdCode || !profile.phone"
              :loading="sendingPwdCode"
              @click="sendPwdResetCode"
            >
              {{ pwdCooldown > 0 ? `${pwdCooldown}s 后重试` : '获取验证码' }}
            </el-button>
          </div>
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="resetPwdForm.newPassword" type="password" show-password placeholder="请输入至少 6 位新密码" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input v-model="resetPwdForm.confirmPassword" type="password" show-password placeholder="请再次输入新密码" />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="showPwd = false">取消</el-button>
        <el-button type="primary" :loading="pwdLoading" @click="changePwd">
          {{ pwdMode === 'old' ? '确认修改' : '确认重置' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Calendar, Document, ChatDotRound, ArrowRight } from '@element-plus/icons-vue'
import { showApiError } from '@/api'
import { patientApi } from '@/api/patient'
import { useUserStore } from '@/stores/user'
import { formatDefaultPatientName, getPatientAvatarText } from '@/utils/userDisplay'
import { isValidIdCard } from '@/utils/idCard'
import AvatarUploader from '@/components/AvatarUploader.vue'

const store = useUserStore()
const router = useRouter()
const formRef = ref<FormInstance>()

const profile = ref<any>({})
const editingIdCard = ref(false)
const editForm = ref<{ name: string; gender: number; age: number | undefined; idCard: string; avatar: string }>({
  name: '',
  gender: 1,
  age: undefined,
  idCard: '',
  avatar: ''
})
const hasSavedIdCard = computed(() => Boolean(String(profile.value.idCard || '').trim()))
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
  ],
  idCard: [
    {
      validator: (_rule, value, callback) => {
        if (hasSavedIdCard.value && !editingIdCard.value) {
          callback()
          return
        }
        const trimmed = String(value || '').trim()
        if (!trimmed) {
          callback()
          return
        }
        if (!isValidIdCard(trimmed)) {
          callback(new Error('请输入有效的 18 位身份证号'))
          return
        }
        callback()
      },
      trigger: ['blur', 'change']
    }
  ]
}
const saving = ref(false)
const showPwd = ref(false)
const pwdMode = ref<'old' | 'code'>('old')
const pwdLoading = ref(false)
const pwdForm = ref({ oldPassword: '', newPassword: '' })
const resetPwdFormRef = ref<FormInstance>()
const resetPwdForm = ref({ code: '', newPassword: '', confirmPassword: '' })
const sendingPwdCode = ref(false)
const pwdCooldown = ref(0)
let pwdTimer: number | null = null

const VERIFY_CODE_REGEX = /^\d{6}$/
const resetPwdRules: FormRules = {
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (!VERIFY_CODE_REGEX.test((value ?? '').trim())) {
          callback(new Error('请输入 6 位数字验证码'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if ((value ?? '').trim().length < 6) {
          callback(new Error('新密码长度不能少于 6 位'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if ((value ?? '').trim() !== resetPwdForm.value.newPassword.trim()) {
          callback(new Error('两次输入的新密码不一致'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ]
}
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
      editingIdCard.value = false
      editForm.value = {
        name: profileRes.data.name || '',
        gender: profileRes.data.gender || 1,
        age: profileRes.data.age !== null && profileRes.data.age !== undefined ? Number(profileRes.data.age) : undefined,
        idCard: '',
        avatar: profileRes.data.avatar || ''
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

function startEditIdCard() {
  editForm.value.idCard = ''
  editingIdCard.value = true
  formRef.value?.clearValidate('idCard')
}

function cancelEditIdCard() {
  editForm.value.idCard = ''
  editingIdCard.value = false
  formRef.value?.clearValidate('idCard')
}

async function persistAvatar(nextUrl: string) {
  const prevUrl = profile.value.avatar || ''
  try {
    await patientApi.updateProfile({ avatar: nextUrl })
    profile.value = { ...profile.value, avatar: nextUrl }
    editForm.value.avatar = nextUrl
    store.setUserAvatar(nextUrl, 'PATIENT')
    ElMessage.success(nextUrl ? '头像已更新' : '已恢复默认头像')
  } catch (e: any) {
    editForm.value.avatar = prevUrl
    showApiError(e, '头像保存失败')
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
  const payload: Record<string, any> = {
    name: trimmedName,
    gender: editForm.value.gender,
    age: editForm.value.age,
    avatar: editForm.value.avatar
  }
  if (!hasSavedIdCard.value || editingIdCard.value) {
    payload.idCard = editForm.value.idCard.trim().toUpperCase()
  }
  saving.value = true
  try {
    await patientApi.updateProfile(payload)
    store.setPatientProfileInfo({
      name: trimmedName,
      phone: profile.value.phone,
      avatar: editForm.value.avatar
    })
    ElMessage.success('个人资料已保存')
    await loadData()
  } catch (e: any) {
    showApiError(e, '保存失败')
  } finally {
    saving.value = false
  }
}

function openPwdDialog() {
  pwdMode.value = 'old'
  pwdForm.value = { oldPassword: '', newPassword: '' }
  resetPwdForm.value = { code: '', newPassword: '', confirmPassword: '' }
  showPwd.value = true
  resetPwdFormRef.value?.clearValidate()
}

function switchPwdMode(mode: 'old' | 'code') {
  if (pwdMode.value === mode) return
  pwdMode.value = mode
  resetPwdFormRef.value?.clearValidate()
}

function sendPwdResetCode() {
  if (pwdCooldown.value > 0 || sendingPwdCode.value) return
  const phone = String(profile.value.phone || '').trim()
  if (!phone) {
    ElMessage.warning('未获取到绑定手机号，请刷新后重试')
    return
  }
  sendingPwdCode.value = true
  patientApi.sendCode(phone, 'RESET_PASSWORD').then(() => {
    ElMessage.success('验证码已发送，请查看控制台')
    pwdCooldown.value = 60
    pwdTimer = window.setInterval(() => {
      pwdCooldown.value--
      if (pwdCooldown.value <= 0 && pwdTimer) {
        clearInterval(pwdTimer)
        pwdTimer = null
      }
    }, 1000)
  }).catch((e: any) => {
    showApiError(e, '验证码发送失败')
  }).finally(() => {
    sendingPwdCode.value = false
  })
}

async function changePwd() {
  if (pwdMode.value === 'old') {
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
    return
  }

  if (resetPwdFormRef.value) {
    const valid = await resetPwdFormRef.value.validate().catch(() => false)
    if (!valid) return
  }
  const phone = String(profile.value.phone || '').trim()
  if (!phone) {
    ElMessage.warning('未获取到绑定手机号，请刷新后重试')
    return
  }

  pwdLoading.value = true
  try {
    await patientApi.resetPassword({
      phone,
      code: resetPwdForm.value.code.trim(),
      newPassword: resetPwdForm.value.newPassword.trim()
    })
    ElMessage.success('密码重置成功，请使用新密码重新登录')
    showPwd.value = false
    resetPwdForm.value = { code: '', newPassword: '', confirmPassword: '' }
    store.logoutCurrent({ skipBackend: true })
    router.push('/patient/login')
  } catch (e: any) {
    showApiError(e, '密码重置失败')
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

onBeforeUnmount(() => {
  if (pwdTimer) clearInterval(pwdTimer)
})
</script>

<style scoped>
.skeleton-box {
  padding: 32px;
}

.pwd-mode-tabs {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
  padding: 4px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
  border-radius: var(--sm-radius);
  margin-bottom: 18px;
}

.pwd-mode-tab {
  height: 34px;
  border: none;
  border-radius: calc(var(--sm-radius) - 3px);
  background: transparent;
  color: var(--sm-text-muted);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s ease;
}

.pwd-mode-tab:hover {
  color: var(--sm-primary);
}

.pwd-mode-tab.active {
  background: #fff;
  color: var(--sm-primary);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.08);
}

.pwd-code-row {
  display: flex;
  gap: 10px;
  width: 100%;
}

.pwd-code-btn {
  flex-shrink: 0;
  min-width: 112px;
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

.summary-avatar-wrap {
  display: flex;
  justify-content: center;
  margin-bottom: 12px;
}

.idcard-readonly-row,
.idcard-input-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.idcard-edit-wrap {
  width: 100%;
}

.idcard-mono-input :deep(input) {
  font-family: var(--sm-font-mono);
  letter-spacing: 0.5px;
}

.field-hint {
  margin-top: 5px;
  font-size: 12px;
  color: var(--sm-text-muted);
  line-height: 1.4;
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
