<template>
  <div class="doc-profile-page sm-fade-up">
    <div class="sm-page-head">
      <div>
        <h1>医生个人信息</h1>
        <p>维护您展示给患者端的个人简介、职称与擅长领域</p>
      </div>
    </div>

    <div class="profile-grid">
      <!-- 左侧名片预览 -->
      <aside class="preview-card sm-surface-card">
        <div class="preview-banner">
          <div class="doc-avatar-wrap">
            <AvatarUploader
              v-model="form.avatar"
              variant="banner"
              shape="rounded"
              :radius="20"
              :size="76"
              :fallback-text="(form.name.trim() || '医').charAt(0)"
              @uploaded="persistAvatar"
              @removed="() => persistAvatar('')"
            />
          </div>
          <h2>{{ form.name.trim() || '未设置姓名' }}</h2>
          <span class="title-pill">{{ form.title || '执业医师' }}</span>
        </div>
        <div class="preview-body">
          <div class="preview-block">
            <div class="p-label">擅长领域预览</div>
            <p>{{ form.specialty || '暂未填写擅长领域' }}</p>
          </div>
          <div class="preview-block">
            <div class="p-label">个人简介预览</div>
            <p>{{ form.intro || '暂未填写个人简介' }}</p>
          </div>
        </div>
      </aside>

      <!-- 右侧编辑表单 + 账号安全 -->
      <section class="profile-main">
        <div class="edit-card sm-surface-card">
          <div class="edit-head">
            <h3>资料编辑</h3>
            <p>保存后将即时同步到患者端医生列表与医生详情页</p>
          </div>

          <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px" class="doc-form">
            <el-form-item label="医生头像">
              <AvatarUploader
                v-model="form.avatar"
                variant="form"
                shape="rounded"
                :radius="16"
                :size="60"
                :fallback-text="(form.name.trim() || '医').charAt(0)"
                @uploaded="persistAvatar"
                @removed="() => persistAvatar('')"
              />
            </el-form-item>
            <el-form-item label="姓名" prop="name">
              <el-input v-model="form.name" placeholder="请输入医生姓名" maxlength="50" />
            </el-form-item>
            <el-form-item label="职称">
              <el-input :model-value="form.title || '未设置'" disabled />
              <div class="field-hint">职称由医院管理员统一评定与维护，不支持自行修改</div>
            </el-form-item>
            <el-form-item label="擅长领域">
              <el-input
                v-model="form.specialty"
                type="textarea"
                :rows="3"
                placeholder="请输入主要擅长的疾病诊治方向..."
              />
            </el-form-item>
            <el-form-item label="个人简介">
              <el-input
                v-model="form.intro"
                type="textarea"
                :rows="5"
                placeholder="请输入从医履历、学术背景与诊疗理念..."
              />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="saving" @click="save">保存资料</el-button>
            </el-form-item>
          </el-form>
        </div>

        <div class="security-card sm-surface-card">
          <div class="edit-head">
            <h3>账号安全</h3>
            <p>定期更新登录密码可保障医生工作台账号安全</p>
          </div>

          <div class="security-row">
            <div>
              <div class="sec-title">登录密码</div>
              <div class="sec-desc">用于医生工作台账号密码登录，修改成功后需使用新密码重新登录</div>
            </div>
            <el-button plain type="primary" @click="openPwdDialog">修改密码</el-button>
          </div>
        </div>
      </section>
    </div>

    <!-- 修改密码弹窗 -->
    <el-dialog
      v-model="showPwd"
      title="修改登录密码"
      width="440px"
      append-to-body
      :close-on-click-modal="false"
      @closed="resetPwdForm"
    >
      <el-form ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-position="top">
        <el-form-item label="原密码" prop="oldPassword">
          <el-input
            v-model="pwdForm.oldPassword"
            type="password"
            show-password
            autocomplete="current-password"
            placeholder="请输入原密码"
          />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input
            v-model="pwdForm.newPassword"
            type="password"
            show-password
            autocomplete="new-password"
            placeholder="请输入新密码（不少于6位）"
          />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input
            v-model="pwdForm.confirmPassword"
            type="password"
            show-password
            autocomplete="new-password"
            placeholder="请再次输入新密码"
          />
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
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { showApiError } from '@/api'
import { doctorApi } from '@/api/doctor'
import { useUserStore } from '@/stores/user'
import AvatarUploader from '@/components/AvatarUploader.vue'

const router = useRouter()
const store = useUserStore()
const formRef = ref<FormInstance>()
const pwdFormRef = ref<FormInstance>()
const savedAvatar = ref('')
const form = ref({ name: '', title: '', specialty: '', intro: '', avatar: '' })
const formRules: FormRules = {
  name: [
    {
      required: true,
      validator: (_rule, value, callback) => {
        if (!value || !String(value).trim()) {
          callback(new Error('请输入医生姓名'))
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
const pwdForm = ref({ oldPassword: '', newPassword: '', confirmPassword: '' })
const pwdRules: FormRules = {
  oldPassword: [
    { required: true, message: '请输入原密码', trigger: 'blur' }
  ],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        const trimmed = String(value || '').trim()
        if (trimmed.length < 6) {
          callback(new Error('新密码长度不能少于 6 位'))
        } else if (trimmed === pwdForm.value.oldPassword) {
          callback(new Error('新密码不能与原密码相同'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== pwdForm.value.newPassword) {
          callback(new Error('两次输入的新密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ]
}

async function load() {
  const r = await doctorApi.getProfile()
  if (r.data) {
    const docName = String(r.data.name || '').trim()
    const docAvatar = String(r.data.avatar || '').trim()
    savedAvatar.value = docAvatar
    Object.assign(form.value, {
      name: docName,
      title: r.data.title || '',
      specialty: r.data.specialty || '',
      intro: r.data.intro || '',
      avatar: docAvatar
    })
    if (docName) {
      store.setUserName(docName, 'DOCTOR')
    }
    store.setUserAvatar(docAvatar, 'DOCTOR')
  }
}

async function persistAvatar(nextUrl: string) {
  const prevUrl = savedAvatar.value
  try {
    await doctorApi.updateProfile({ avatar: nextUrl })
    savedAvatar.value = nextUrl
    form.value.avatar = nextUrl
    store.setUserAvatar(nextUrl, 'DOCTOR')
    ElMessage.success(nextUrl ? '头像已更新' : '已恢复默认头像')
  } catch (e: any) {
    form.value.avatar = prevUrl
    showApiError(e, '头像保存失败')
  }
}

async function save() {
  if (formRef.value) {
    const valid = await formRef.value.validate().catch(() => false)
    if (!valid) return
  }
  const trimmedName = form.value.name.trim()
  if (!trimmedName) {
    ElMessage.warning('请输入医生姓名')
    return
  }
  form.value.name = trimmedName
  saving.value = true
  try {
    await doctorApi.updateProfile({
      name: trimmedName,
      specialty: form.value.specialty,
      intro: form.value.intro,
      avatar: form.value.avatar
    })
    savedAvatar.value = form.value.avatar
    store.setUserName(trimmedName, 'DOCTOR')
    store.setUserAvatar(form.value.avatar, 'DOCTOR')
    ElMessage.success('个人资料保存成功')
  } catch (e: any) {
    showApiError(e, '个人资料保存失败')
  } finally {
    saving.value = false
  }
}

function openPwdDialog() {
  resetPwdForm()
  showPwd.value = true
}

function resetPwdForm() {
  pwdForm.value = { oldPassword: '', newPassword: '', confirmPassword: '' }
  pwdFormRef.value?.clearValidate()
}

async function changePwd() {
  if (pwdFormRef.value) {
    const valid = await pwdFormRef.value.validate().catch(() => false)
    if (!valid) return
  }
  pwdLoading.value = true
  try {
    await doctorApi.changePassword({
      oldPassword: pwdForm.value.oldPassword,
      newPassword: pwdForm.value.newPassword.trim()
    })
    ElMessage.success('密码修改成功，请使用新密码重新登录')
    showPwd.value = false
    resetPwdForm()
    store.logoutCurrent({ skipBackend: true })
    router.push('/doctor/login')
  } catch (e: any) {
    showApiError(e, '密码修改失败')
  } finally {
    pwdLoading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.profile-grid {
  display: grid;
  grid-template-columns: 320px 1fr;
  gap: 24px;
  align-items: start;
}

.preview-card {
  overflow: hidden;
}

.preview-banner {
  background: linear-gradient(145deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  padding: 30px 24px;
  text-align: center;
}

.doc-avatar-wrap {
  display: flex;
  justify-content: center;
  margin-bottom: 12px;
}

.preview-banner h2 {
  color: #fff;
  font-size: 20px;
  margin-bottom: 8px;
}

.title-pill {
  display: inline-block;
  padding: 3px 12px;
  border-radius: 999px;
  background: rgba(0, 212, 170, 0.24);
  border: 1px solid rgba(0, 212, 170, 0.45);
  font-size: 12px;
}

.preview-body {
  padding: 20px 22px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.p-label {
  font-size: 12px;
  font-weight: 700;
  color: var(--sm-primary);
  margin-bottom: 6px;
}

.preview-block p {
  font-size: 13.5px;
  color: var(--sm-text-secondary);
  line-height: 1.65;
}

.profile-main {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.edit-card,
.security-card {
  padding: 26px 30px;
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

.edit-head {
  padding-bottom: 16px;
  margin-bottom: 22px;
  border-bottom: 1px solid var(--sm-border-light);
}

.edit-head h3 {
  font-size: 17px;
  margin-bottom: 4px;
}

.edit-head p {
  font-size: 13px;
  color: var(--sm-text-muted);
}

.doc-form {
  max-width: 620px;
}

.field-hint {
  margin-top: 4px;
  font-size: 12px;
  color: var(--sm-text-muted);
  line-height: 1.4;
}

@media (max-width: 960px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }
}
</style>
