<template>
  <div class="consult-workspace sm-fade-in">
    <!-- 左侧问诊信息栏 -->
    <aside class="info-sidebar sm-surface-card">
      <div class="info-banner">
        <UserAvatar
          v-if="doctorAvatar"
          :src="doctorAvatar"
          :text="(appointment?.doctorName || '医').charAt(0)"
          :size="56"
          shape="rounded"
          :radius="16"
          class="doc-badge-avatar"
        />
        <div v-else class="doc-badge-avatar">
          <DepartmentIcon icon-key="general-practice" :size="30" />
        </div>
        <h2>在线问诊</h2>
        <p>预约编号 #{{ appointmentId }}</p>
        <div
          class="ws-pill"
          :class="isCompleted ? 'completed' : (wsConnected ? 'online' : (wsReconnectFailed ? 'disconnected' : 'offline'))"
        >
          <span class="ws-dot"></span>
          <span>
            {{ isCompleted ? '问诊已结束' : (wsConnected ? '实时通道已连接' : (wsReconnectFailed ? '连接已断开' : '连接中...')) }}
          </span>
        </div>
      </div>

      <div class="info-body">
        <div v-if="appointment" class="meta-list">
          <div class="meta-row">
            <span class="m-label">接诊医生</span>
            <span class="m-val">{{ appointment.doctorName || '接诊医生' }}</span>
          </div>
          <div v-if="appointment.departmentName" class="meta-row">
            <span class="m-label">就诊科室</span>
            <span class="m-val">{{ appointment.departmentName }}</span>
          </div>
          <div v-if="appointment.appointmentDate" class="meta-row">
            <span class="m-label">预约日期</span>
            <span class="m-val">{{ appointment.appointmentDate }} {{ formatPeriod(appointment.period) }}</span>
          </div>
        </div>

        <div class="consult-tips">
          <div class="tips-title">沟通提示</div>
          <ul>
            <li>请尽量清晰说明主要症状、发病时间与用药情况，支持发送检查报告或患处图片。</li>
            <li>问诊结束后，医生出具的病历与处方将自动保存至「就诊记录」。</li>
          </ul>
        </div>

        <div class="sidebar-actions">
          <el-button plain style="width: 100%" @click="router.push('/patient/appointments')">
            <el-icon><ArrowLeft /></el-icon>
            <span>返回我的预约</span>
          </el-button>
          <el-button type="primary" plain style="width: 100%" @click="router.push('/patient/record/' + appointmentId)">
            <el-icon><Document /></el-icon>
            <span>查看本次病历</span>
          </el-button>
        </div>
      </div>
    </aside>

    <!-- 右侧实时聊天区 -->
    <section class="chat-panel sm-surface-card">
      <header class="chat-header">
        <div>
          <h1>{{ appointment?.doctorName ? `与 ${appointment.doctorName} 医生沟通中` : '医生在线问诊' }}</h1>
          <p>{{ statusText }}</p>
        </div>
        <div class="header-right-actions">
          <span v-if="isCompleted" class="sm-badge sm-badge-info">
            问诊已完成
          </span>
          <template v-else-if="wsReconnectFailed">
            <span class="sm-badge sm-badge-danger">连接已断开</span>
            <el-button type="primary" plain size="small" @click="manualReconnect">
              重新连接
            </el-button>
          </template>
          <span v-else class="sm-badge" :class="wsConnected ? 'sm-badge-success' : 'sm-badge-warning'">
            {{ wsConnected ? '实时在线' : '重连中' }}
          </span>
          <el-button class="mobile-back-btn" plain size="small" @click="router.push('/patient/appointments')">
            返回预约
          </el-button>
        </div>
      </header>

      <div class="msg-area" ref="msgBox">
        <div class="msg-inner">
          <div v-if="loading" class="loading-wrap">
            <el-skeleton :rows="4" animated />
          </div>
          <el-empty
            v-else-if="initError"
            :description="initError"
          >
            <el-button type="primary" @click="router.push('/patient/appointments')">返回我的预约</el-button>
          </el-empty>
          <el-empty
            v-else-if="messages.length === 0"
            description="暂无对话记录，向医生发送第一条消息开始问诊吧"
          />
          <template v-else>
            <div
              v-for="m in messages"
              :key="m.id"
              class="msg-row"
              :class="m.senderType === 'PATIENT' ? 'is-me' : 'is-doc'"
            >
              <UserAvatar
                :src="m.senderType === 'PATIENT' ? patientAvatar : doctorAvatar"
                :text="m.senderType === 'PATIENT' ? '我' : (appointment?.doctorName || '医').charAt(0)"
                :size="36"
                class="msg-avatar"
                :class="m.senderType === 'PATIENT' ? 'me' : 'doc'"
              />
              <div class="msg-content">
                <div class="msg-sender">{{ m.senderType === 'PATIENT' ? '我' : (appointment?.doctorName || '医生') }}</div>
                <div
                  class="msg-bubble"
                  :class="{ 'is-image-only': m.imageUrl && !m.content }"
                >
                  <div v-if="m.imageUrl" class="msg-image-wrap">
                    <el-image
                      :src="resolveAssetUrl(m.imageUrl)"
                      :preview-src-list="chatImageUrls"
                      :initial-index="getImagePreviewIndex(m.imageUrl)"
                      fit="cover"
                      preview-teleported
                      lazy
                      class="msg-image"
                      @load="onImageLoad"
                    >
                      <template #error>
                        <div class="msg-image-error">
                          <el-icon :size="20"><Picture /></el-icon>
                          <span>图片加载失败</span>
                        </div>
                      </template>
                    </el-image>
                  </div>
                  <div v-if="m.content" class="msg-text">{{ m.content }}</div>
                </div>
              </div>
            </div>
          </template>
        </div>
      </div>

      <footer class="composer-bar" v-if="!isCompleted && !initError">
        <div class="composer-wrap">
          <div v-if="pendingImagePreviewUrl" class="pending-image-bar">
            <img :src="pendingImagePreviewUrl" alt="待发送图片预览" class="pending-image-thumb" />
            <div class="pending-image-meta">
              <div class="pending-image-name">{{ pendingImageFile?.name || '待发送图片' }}</div>
              <div class="pending-image-size">
                {{ pendingImageFile ? formatFileSize(pendingImageFile.size) : '' }} · 随消息一同发送
              </div>
            </div>
            <el-button
              text
              circle
              size="small"
              class="pending-image-remove"
              title="移除图片"
              :disabled="sending"
              @click="clearPendingImage"
            >
              <el-icon><Close /></el-icon>
            </el-button>
          </div>
          <div class="composer-inner">
            <input
              ref="imageInputRef"
              type="file"
              :accept="CONSULTATION_IMAGE_ACCEPT"
              class="hidden-file-input"
              @change="onImageSelected"
            />
            <el-button
              plain
              class="img-pick-btn"
              :disabled="!consultationId || sending"
              title="发送图片（支持 JPG/PNG/WEBP，最大 5MB，也可直接粘贴）"
              @click="triggerImageSelect"
            >
              <el-icon :size="18"><Picture /></el-icon>
            </el-button>
            <el-input
              v-model="inputText"
              type="textarea"
              :autosize="{ minRows: 1, maxRows: 4 }"
              resize="none"
              placeholder="请输入您想向医生咨询的内容，支持粘贴图片（Enter 发送，Shift + Enter 换行）..."
              @keydown.enter.exact.prevent="send"
              @paste="onComposerPaste"
            />
            <el-button
              type="primary"
              class="send-btn"
              :loading="sending"
              :disabled="!consultationId || (!inputText.trim() && !pendingImageFile)"
              @click="send"
            >
              <el-icon v-if="!sending"><Promotion /></el-icon>
              <span>{{ sending ? (uploadingImage ? '上传中' : '发送中') : '发送' }}</span>
            </el-button>
          </div>
        </div>
      </footer>
      <footer class="composer-bar" v-else-if="isCompleted">
        <div class="composer-inner completed-footer">
          <span>本次问诊已结束，您可查看本次完整电子病历与处方</span>
          <el-button type="primary" size="small" @click="router.push('/patient/record/' + appointmentId)">
            <el-icon><Document /></el-icon>
            <span>查看电子病历与处方</span>
          </el-button>
        </div>
      </footer>
    </section>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, nextTick, onBeforeUnmount, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, Close, Document, Picture, Promotion } from '@element-plus/icons-vue'
import DepartmentIcon from '@/components/DepartmentIcon.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import { patientApi } from '@/api/patient'
import { fileApi } from '@/api/file'
import { WS_BASE_URL, isHandledApiError, showApiError } from '@/api'
import { getAuthByPath } from '@/utils/auth'
import { resolveAssetUrl } from '@/utils/assetUrl'
import {
  CONSULTATION_IMAGE_ACCEPT,
  extractPastedImage,
  formatFileSize,
  validateConsultationImage
} from '@/utils/consultationImage'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
const appointmentId = Number(route.params.id)

const appointment = ref<any>(null)
const consultationDoctorAvatar = ref('')
const consultationPatientAvatar = ref('')
const doctorAvatar = computed(() => appointment.value?.doctorAvatar || consultationDoctorAvatar.value || '')
const patientAvatar = computed(() => store.avatar || consultationPatientAvatar.value || '')
const consultationId = ref<number | null>(null)
const consultationStatus = ref<string>('IN_PROGRESS')
const initError = ref('')
const isCompleted = computed(() => consultationStatus.value === 'COMPLETED')
const messages = ref<any[]>([])
const inputText = ref('')
const sending = ref(false)
const uploadingImage = ref(false)
const imageInputRef = ref<HTMLInputElement | null>(null)
const pendingImageFile = ref<File | null>(null)
const pendingImagePreviewUrl = ref('')
const pendingUploadedUrl = ref('')
const loading = ref(true)
const wsConnected = ref(false)
const wsReconnectFailed = ref(false)
const msgBox = ref<HTMLElement | null>(null)
let ws: WebSocket | null = null
let heartbeatTimer: number | null = null
let reconnectTimer: number | null = null
let visibilityDebounceTimer: number | null = null
let unmounted = false
let reconnectAttempts = 0
const MAX_RECONNECT_ATTEMPTS = 5

const statusText = computed(() => {
  if (initError.value) return initError.value
  if (!consultationId.value) return '正在初始化问诊会话...'
  if (isCompleted.value) return '本次问诊已完成（仅可查看历史记录）'
  if (wsReconnectFailed.value) return '实时通道连接已断开，请点击「重新连接」恢复'
  return wsConnected.value ? '实时问诊消息通道已就绪' : '正在尝试重新连接实时通道...'
})

const chatImageUrls = computed(() =>
  messages.value
    .map(m => resolveAssetUrl(m.imageUrl))
    .filter(Boolean)
)

function getImagePreviewIndex(imageUrl?: string) {
  const resolved = resolveAssetUrl(imageUrl)
  const idx = chatImageUrls.value.indexOf(resolved)
  return idx >= 0 ? idx : 0
}

function setPendingImage(file: File) {
  const checked = validateConsultationImage(file)
  if (!checked.ok) {
    ElMessage.warning(checked.message)
    return
  }
  clearPendingImage()
  pendingImageFile.value = checked.file
  pendingImagePreviewUrl.value = URL.createObjectURL(checked.file)
  pendingUploadedUrl.value = ''
}

function clearPendingImage() {
  if (pendingImagePreviewUrl.value) {
    URL.revokeObjectURL(pendingImagePreviewUrl.value)
    pendingImagePreviewUrl.value = ''
  }
  pendingImageFile.value = null
  pendingUploadedUrl.value = ''
}

function triggerImageSelect() {
  if (!consultationId.value || sending.value || isCompleted.value) return
  imageInputRef.value?.click()
}

function onImageSelected(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  target.value = ''
  if (!file) return
  setPendingImage(file)
}

function onComposerPaste(event: ClipboardEvent) {
  if (!consultationId.value || sending.value || isCompleted.value) return
  const file = extractPastedImage(event)
  if (!file) return
  event.preventDefault()
  setPendingImage(file)
}

function onImageLoad() {
  if (!msgBox.value) return
  const distanceToBottom = msgBox.value.scrollHeight - msgBox.value.scrollTop - msgBox.value.clientHeight
  if (distanceToBottom < 260) {
    scrollBottom()
  }
}

function formatPeriod(period?: string) {
  if (!period) return ''
  const p = String(period).toUpperCase()
  if (p === 'AM') return '上午'
  if (p === 'PM') return '下午'
  return period
}

async function initConsultation() {
  initError.value = ''
  try {
    const [consRes, apptRes] = await Promise.all([
      patientApi.getConsultationByAppointment(appointmentId),
      patientApi.getAppointment(appointmentId).catch(() => null)
    ])
    if (consRes.data) {
      consultationId.value = consRes.data.id
      consultationStatus.value = consRes.data.status || 'IN_PROGRESS'
      consultationDoctorAvatar.value = consRes.data.doctorAvatar || ''
      consultationPatientAvatar.value = consRes.data.patientAvatar || ''
    }
    if (apptRes?.data) {
      appointment.value = apptRes.data
    }
  } catch (e: any) {
    const msg = e.response?.data?.message || '咨询初始化失败'
    initError.value = msg
    if (!isHandledApiError(e)) {
      ElMessage.error(msg)
    }
  }
}

async function load() {
  if (!consultationId.value) return
  try {
    const r = await patientApi.getMessages(consultationId.value, { page: 1, size: 200 })
    messages.value = r.data.records || []
    scrollBottom()
  } catch (e: any) {
    console.error('[PatientConsultation] load messages failed:', e)
  } finally {
    loading.value = false
  }
}

function scrollBottom() {
  nextTick(() => {
    if (msgBox.value) {
      msgBox.value.scrollTop = msgBox.value.scrollHeight
    }
  })
}

function clearHeartbeat() {
  if (heartbeatTimer) {
    clearInterval(heartbeatTimer)
    heartbeatTimer = null
  }
}

function disconnectWs() {
  clearHeartbeat()
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  if (ws) {
    ws.onclose = null
    ws.onerror = null
    ws.close()
    ws = null
  }
  wsConnected.value = false
}

function handleConsultationFinished(notice?: string) {
  const wasActive = !isCompleted.value
  consultationStatus.value = 'COMPLETED'
  wsReconnectFailed.value = false
  clearPendingImage()
  disconnectWs()
  if (wasActive) {
    ElMessage.info(notice || '医生已结束本次问诊，您可以前往查看电子病历与处方')
    load()
  }
}

async function syncConsultationState() {
  if (!consultationId.value) return
  try {
    const res = await patientApi.getConsultationByAppointment(appointmentId)
    if (res?.data?.status === 'COMPLETED' && !isCompleted.value) {
      handleConsultationFinished()
      return
    }
  } catch { /* ignore */ }
  await load()
  if (!isCompleted.value && (!ws || ws.readyState !== WebSocket.OPEN)) {
    wsReconnectFailed.value = false
    reconnectAttempts = 0
    connectWs()
  }
}

function manualReconnect() {
  if (isCompleted.value) return
  wsReconnectFailed.value = false
  reconnectAttempts = 0
  syncConsultationState()
}

function connectWs() {
  if (unmounted || !consultationId.value || isCompleted.value) return
  const { token } = getAuthByPath(location.pathname)
  if (!token) return

  disconnectWs()

  const url = `${WS_BASE_URL}/ws/consultation/${consultationId.value}?token=${encodeURIComponent(token)}`
  try {
    ws = new WebSocket(url)

    ws.onopen = () => {
      wsConnected.value = true
      wsReconnectFailed.value = false
      reconnectAttempts = 0
      clearHeartbeat()
      heartbeatTimer = window.setInterval(() => {
        if (ws?.readyState === WebSocket.OPEN) ws.send('ping')
      }, 25000)
    }

    ws.onmessage = (e: MessageEvent) => {
      try {
        if (e.data === 'pong' || e.data === 'ping') return
        const msg = JSON.parse(e.data)
        if (msg?.type === 'SYSTEM' && msg?.event === 'CONSULTATION_FINISHED') {
          handleConsultationFinished(msg.message)
          return
        }
        if (msg && msg.id != null && !messages.value.some(m => m.id === msg.id)) {
          messages.value.push(msg)
          scrollBottom()
        }
      } catch (x) {
        console.error('[PatientConsultation] ws message parse error:', x)
      }
    }

    ws.onclose = (event: CloseEvent) => {
      wsConnected.value = false
      clearHeartbeat()
      if (event.reason === 'CONSULTATION_FINISHED') {
        handleConsultationFinished()
        return
      }
      if (!unmounted && !isCompleted.value) {
        if (reconnectAttempts < MAX_RECONNECT_ATTEMPTS) {
          reconnectAttempts++
          reconnectTimer = window.setTimeout(connectWs, 3000)
        } else {
          wsReconnectFailed.value = true
          ElMessage.warning('实时消息通道已断开，请点击「重新连接」恢复')
        }
      }
    }

    ws.onerror = () => {
      ws?.close()
    }
  } catch (e) {
    console.error('[PatientConsultation] ws connect exception:', e)
  }
}

async function send() {
  const text = inputText.value.trim()
  if (isCompleted.value || (!text && !pendingImageFile.value) || !consultationId.value || sending.value) return
  sending.value = true
  try {
    let imageUrl = pendingUploadedUrl.value
    if (pendingImageFile.value && !imageUrl) {
      uploadingImage.value = true
      try {
        const uploadRes = await fileApi.uploadConsultationImage(pendingImageFile.value)
        imageUrl = uploadRes.data?.url || ''
        if (!imageUrl) {
          ElMessage.error('图片上传失败，未返回有效地址')
          return
        }
        pendingUploadedUrl.value = imageUrl
      } finally {
        uploadingImage.value = false
      }
    }

    const payload: { content?: string; imageUrl?: string } = {}
    if (text) payload.content = text
    if (imageUrl) payload.imageUrl = imageUrl

    const res = await patientApi.sendMessage(consultationId.value, payload)
    if (!messages.value.some(m => m.id === res.data.id)) {
      messages.value.push(res.data)
    }
    inputText.value = ''
    clearPendingImage()
    scrollBottom()
  } catch (e: any) {
    const code = e?.response?.data?.code
    const msg = String(e?.response?.data?.message || '')
    if (code === 5002 || msg.includes('已结束')) {
      handleConsultationFinished('本次问诊已结束，您可以前往查看电子病历与处方')
    } else {
      showApiError(e, '消息发送失败')
    }
  } finally {
    uploadingImage.value = false
    sending.value = false
  }
}

function onVisibilityChange() {
  if (!document.hidden && consultationId.value) {
    if (visibilityDebounceTimer) clearTimeout(visibilityDebounceTimer)
    visibilityDebounceTimer = window.setTimeout(() => {
      syncConsultationState()
    }, 300)
  }
}

onMounted(async () => {
  const { token } = getAuthByPath(location.pathname)
  if (!token) {
    ElMessage.warning('登录已过期，请重新登录')
    router.replace('/patient/login')
    return
  }
  await initConsultation()
  if (consultationId.value) {
    await load()
    if (!isCompleted.value) {
      connectWs()
    }
  } else {
    loading.value = false
  }
  document.addEventListener('visibilitychange', onVisibilityChange)
})

onBeforeUnmount(() => {
  unmounted = true
  clearPendingImage()
  document.removeEventListener('visibilitychange', onVisibilityChange)
  clearHeartbeat()
  if (reconnectTimer) clearTimeout(reconnectTimer)
  if (visibilityDebounceTimer) clearTimeout(visibilityDebounceTimer)
  if (ws) {
    ws.onclose = null
    ws.close()
    ws = null
  }
})
</script>

<style scoped>
.consult-workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 300px 1fr;
  gap: 18px;
}

/* ---------- Sidebar ---------- */
.info-sidebar {
  display: flex;
  flex-direction: column;
  overflow-y: auto;
}

.info-banner {
  background: linear-gradient(145deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  padding: 26px 20px;
  text-align: center;
}

.doc-badge-avatar {
  width: 62px;
  height: 62px;
  border-radius: 18px;
  margin: 0 auto 12px;
  background: rgba(255, 255, 255, 0.18);
  border: 2px solid rgba(255, 255, 255, 0.35);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.info-banner h2 {
  color: #fff;
  font-size: 18px;
  margin-bottom: 4px;
}

.info-banner p {
  font-size: 12.5px;
  color: rgba(255, 255, 255, 0.78);
  margin-bottom: 14px;
}

.ws-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 12px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.14);
  font-size: 12px;
}

.ws-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.ws-pill.online .ws-dot {
  background: var(--sm-accent);
  box-shadow: 0 0 8px var(--sm-accent);
}

.ws-pill.offline .ws-dot {
  background: var(--sm-warning);
}

.ws-pill.disconnected .ws-dot {
  background: var(--sm-danger);
}

.ws-pill.completed .ws-dot {
  background: var(--sm-info);
}

.completed-footer {
  justify-content: center;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  color: #475569;
  font-size: 13px;
  padding: 6px 0;
}

.info-body {
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  flex: 1;
}

.meta-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.meta-row {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--sm-surface-muted);
}

.m-label {
  color: var(--sm-text-muted);
}

.m-val {
  color: var(--sm-text);
  font-weight: 600;
}

.consult-tips {
  background: var(--sm-sky);
  border-radius: var(--sm-radius);
  padding: 14px 16px;
}

.tips-title {
  font-size: 13px;
  font-weight: 700;
  color: var(--sm-primary);
  margin-bottom: 8px;
}

.consult-tips ul {
  margin: 0;
  padding-left: 16px;
  font-size: 12.5px;
  color: var(--sm-text-secondary);
  line-height: 1.65;
}

.sidebar-actions {
  margin-top: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sidebar-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

/* ---------- Chat Panel ---------- */
.chat-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.chat-header {
  padding: 16px 24px;
  border-bottom: 1px solid var(--sm-border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-shrink: 0;
}

.chat-header h1 {
  font-size: 17px;
  margin-bottom: 2px;
}

.chat-header p {
  font-size: 12.5px;
  color: var(--sm-text-muted);
}

.header-right-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mobile-back-btn {
  display: none;
}

.msg-area {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 24px 28px;
  background: var(--sm-surface-muted);
}

.msg-inner {
  max-width: 820px;
  margin: 0 auto;
}

.loading-wrap {
  background: #fff;
  padding: 24px;
  border-radius: var(--sm-radius);
}

.msg-row {
  display: flex;
  gap: 12px;
  margin-bottom: 18px;
  align-items: flex-start;
}

.msg-row.is-me {
  flex-direction: row-reverse;
}

.msg-avatar {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  font-weight: 700;
  flex-shrink: 0;
}

.msg-avatar.me {
  background: linear-gradient(135deg, var(--sm-primary), var(--sm-primary-light));
  color: #fff;
}

.msg-avatar.doc {
  background: var(--sm-accent-soft);
  color: var(--sm-primary);
  border: 1px solid rgba(0, 212, 170, 0.35);
}

.msg-content {
  max-width: 72%;
  display: flex;
  flex-direction: column;
}

.msg-row.is-me .msg-content {
  align-items: flex-end;
}

.msg-sender {
  font-size: 12px;
  color: var(--sm-text-muted);
  margin-bottom: 4px;
}

.msg-bubble {
  padding: 11px 16px;
  border-radius: 14px;
  font-size: 14.5px;
  line-height: 1.6;
  word-break: break-word;
}

.msg-bubble.is-image-only {
  padding: 6px;
}

.msg-image-wrap {
  line-height: 0;
}

.msg-image-wrap + .msg-text {
  margin-top: 8px;
}

.msg-image {
  display: block;
  width: 220px;
  max-width: 100%;
  max-height: 220px;
  border-radius: 10px;
  cursor: zoom-in;
  background: rgba(15, 23, 42, 0.06);
}

.msg-image-error {
  width: 180px;
  height: 120px;
  border-radius: 10px;
  background: rgba(15, 23, 42, 0.08);
  color: inherit;
  opacity: 0.78;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 12px;
}

.msg-text {
  white-space: pre-wrap;
  word-break: break-word;
}

.msg-row.is-me .msg-bubble {
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  border-top-right-radius: 4px;
  box-shadow: 0 4px 12px rgba(10, 79, 92, 0.16);
}

.msg-row.is-doc .msg-bubble {
  background: #fff;
  color: var(--sm-text);
  border: 1px solid var(--sm-border);
  border-top-left-radius: 4px;
}

.composer-bar {
  padding: 14px 24px 16px;
  background: #fff;
  border-top: 1px solid var(--sm-border-light);
  flex-shrink: 0;
}

.composer-wrap {
  max-width: 820px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.pending-image-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 12px;
  border-radius: 12px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
}

.pending-image-thumb {
  width: 52px;
  height: 52px;
  border-radius: 8px;
  object-fit: cover;
  flex-shrink: 0;
  border: 1px solid var(--sm-border-light);
}

.pending-image-meta {
  flex: 1;
  min-width: 0;
}

.pending-image-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pending-image-size {
  font-size: 12px;
  color: var(--sm-text-muted);
  margin-top: 2px;
}

.pending-image-remove {
  flex-shrink: 0;
}

.hidden-file-input {
  display: none;
}

.composer-inner {
  width: 100%;
  display: flex;
  align-items: flex-end;
  gap: 10px;
}

.img-pick-btn {
  width: 44px;
  height: 44px;
  padding: 0;
  border-radius: 12px;
  flex-shrink: 0;
}

.composer-inner :deep(.el-textarea__inner) {
  padding: 10px 14px;
  font-size: 14px;
  background: var(--sm-surface-muted);
  border-radius: 12px !important;
  box-shadow: 0 0 0 1px var(--sm-border) inset;
}

.send-btn {
  height: 44px;
  padding: 0 22px;
  flex-shrink: 0;
}

@media (max-width: 960px) {
  .consult-workspace {
    grid-template-columns: 1fr;
  }
  .info-sidebar {
    display: none;
  }
  .mobile-back-btn {
    display: inline-flex;
  }
  .msg-area {
    padding: 16px;
  }
}
</style>
