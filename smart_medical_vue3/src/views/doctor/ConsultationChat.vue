<template>
  <div class="doc-consult-workspace sm-fade-in">
    <!-- 左侧：实时问诊聊天区 -->
    <section class="chat-pane sm-surface-card">
      <header class="pane-header">
        <div class="pane-title-wrap">
          <div class="pane-icon">
            <el-icon :size="20"><ChatDotRound /></el-icon>
          </div>
          <div>
            <h2>在线问诊聊天</h2>
            <p>{{ patientName ? `患者：${patientName} · ` : '' }}预约单号 #{{ appointmentId }}</p>
          </div>
        </div>
        <div class="pane-actions">
          <span v-if="isCompleted" class="sm-badge sm-badge-info">问诊已完成</span>
          <template v-else-if="wsReconnectFailed">
            <span class="sm-badge sm-badge-danger">连接已断开</span>
            <el-button size="small" type="primary" plain @click="manualReconnect">重新连接</el-button>
          </template>
          <span v-else class="sm-badge" :class="wsConnected ? 'sm-badge-success' : 'sm-badge-warning'">
            {{ wsConnected ? '实时通道在线' : '连接中...' }}
          </span>
          <el-button size="small" plain @click="router.push('/doctor/consultations')">返回列表</el-button>
          <el-button
            v-if="consultationId && !isCompleted"
            size="small"
            type="success"
            :loading="finishing"
            @click="finishConsultation"
          >
            完成问诊
          </el-button>
        </div>
      </header>

      <div class="chat-messages" ref="chatBox">
        <el-empty v-if="messages.length === 0" description="暂无消息，等待或主动向患者发起沟通" />
        <div
          v-for="m in messages"
          :key="m.id"
          class="msg-row"
          :class="m.senderType === 'DOCTOR' ? 'is-doctor' : 'is-patient'"
        >
          <UserAvatar
            :src="m.senderType === 'DOCTOR' ? doctorAvatar : patientAvatar"
            :text="m.senderType === 'DOCTOR' ? '医' : getPatientAvatar(m)"
            :size="34"
            class="msg-avatar"
            :class="m.senderType === 'DOCTOR' ? 'doc' : 'pat'"
          />
          <div class="msg-body">
            <div class="msg-sender">{{ m.senderType === 'DOCTOR' ? '我（医生）' : getPatientDisplayName(m) }}</div>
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
      </div>

      <footer class="chat-composer-wrap" v-if="!isCompleted">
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
        <div class="chat-composer">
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
            :autosize="{ minRows: 1, maxRows: 3 }"
            resize="none"
            placeholder="输入回复内容，支持粘贴图片（Enter 发送，Shift + Enter 换行）..."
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
      </footer>
      <footer class="chat-composer chat-composer-ended" v-else>
        本次问诊已结束，仅支持查看聊天记录与病历处方
      </footer>
    </section>

    <!-- 右侧：病历与处方工作台 -->
    <aside class="clinical-pane sm-surface-card">
      <el-tabs v-model="activeTab" class="clinical-tabs">
        <el-tab-pane name="record">
          <template #label>
            <span class="tab-label">
              <el-icon><Document /></el-icon>
              <span>填写病历</span>
              <span v-if="prescForm.recordId" class="tab-dot saved" title="已保存病历"></span>
            </span>
          </template>

          <div class="tab-scroll-body">
            <div class="status-banner" :class="prescForm.recordId ? 'is-saved' : 'is-pending'">
              <el-icon><InfoFilled /></el-icon>
              <span>
                {{
                  prescForm.recordId
                    ? `病历已建档（病历编号 #${prescForm.recordId}），可继续切换至「开具处方」添加药品。`
                    : '请根据问诊沟通内容填写主诉、诊断与医嘱，保存病历后即可开具处方。'
                }}
              </span>
            </div>

            <el-form :model="recordForm" label-position="top" class="clinical-form">
              <el-form-item label="主诉">
                <el-input
                  v-model="recordForm.chiefComplaint"
                  type="textarea"
                  :rows="2"
                  placeholder="记录患者主要不适症状及持续时间..."
                />
              </el-form-item>
              <el-form-item label="现病史">
                <el-input
                  v-model="recordForm.presentIllness"
                  type="textarea"
                  :rows="2"
                  placeholder="记录本次发病过程、伴随症状及既往诊治情况（选填）..."
                />
              </el-form-item>
              <el-form-item label="既往史">
                <el-input
                  v-model="recordForm.pastHistory"
                  type="textarea"
                  :rows="2"
                  placeholder="记录既往疾病史、过敏史或手术史（选填）..."
                />
              </el-form-item>
              <el-form-item label="临床诊断">
                <el-input
                  v-model="recordForm.diagnosis"
                  type="textarea"
                  :rows="3"
                  placeholder="输入初步诊断或确诊结论..."
                />
              </el-form-item>
              <el-form-item label="医嘱与建议">
                <el-input
                  v-model="recordForm.advice"
                  type="textarea"
                  :rows="4"
                  placeholder="输入用药注意事项、生活调理及复诊建议..."
                />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="savingRecord" style="width: 100%; height: 42px" @click="saveRecord">
                  保存电子病历
                </el-button>
              </el-form-item>
            </el-form>
          </div>
        </el-tab-pane>

        <el-tab-pane name="prescription">
          <template #label>
            <span class="tab-label">
              <el-icon><FirstAidKit /></el-icon>
              <span>开具处方</span>
              <el-tag v-if="prescriptions.length" size="small" round type="success" style="margin-left: 4px">
                {{ prescriptions.length }}
              </el-tag>
            </span>
          </template>

          <div class="tab-scroll-body">
            <div v-if="!prescForm.recordId" class="status-banner is-warn">
              <el-icon><WarningFilled /></el-icon>
              <span>请先在「填写病历」标签页保存病历，再为患者添加处方药品。</span>
            </div>

            <el-form :model="prescForm" label-position="top" class="clinical-form">
              <el-form-item label="选择药品">
                <el-select
                  v-model="prescForm.medicineId"
                  filterable
                  placeholder="搜索并选择药品"
                  style="width: 100%"
                >
                  <el-option
                    v-for="m in medicines"
                    :key="m.id"
                    :label="m.specification ? `${m.name} (${m.specification})` : m.name"
                    :value="m.id"
                  />
                </el-select>
              </el-form-item>

              <div class="form-row-2">
                <el-form-item label="单次用量">
                  <el-input v-model="prescForm.dosage" placeholder="如：1片 / 10ml" />
                </el-form-item>
                <el-form-item label="用药天数">
                  <el-input-number v-model="prescForm.days" :min="1" :max="90" style="width: 100%" />
                </el-form-item>
              </div>

              <el-form-item label="用法频次">
                <el-input v-model="prescForm.usageMethod" placeholder="如：口服，每日三次，饭后服用" />
              </el-form-item>

              <el-form-item label="备注说明（选填）">
                <el-input v-model="prescForm.notes" placeholder="特殊注意事项..." />
              </el-form-item>

              <el-form-item>
                <el-button
                  type="primary"
                  :loading="addingPresc"
                  :disabled="!prescForm.recordId"
                  style="width: 100%; height: 42px"
                  @click="addPrescription"
                >
                  添加到处方单
                </el-button>
              </el-form-item>
            </el-form>

            <!-- 已开具处方列表 -->
            <div v-if="prescriptions.length" class="rx-history">
              <div class="rx-history-title">本次已开具处方（{{ prescriptions.length }}）</div>
              <div v-for="(p, idx) in prescriptions" :key="p.id || idx" class="rx-item">
                <div class="rx-name">{{ p.medicineName || getMedicineName(p.medicineId) }}</div>
                <div class="rx-meta">
                  <span v-if="p.dosage">用量：{{ p.dosage }}</span>
                  <span v-if="p.usageMethod">{{ p.usageMethod }}</span>
                  <span v-if="p.days">{{ p.days }} 天</span>
                </div>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, nextTick, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ChatDotRound,
  Close,
  Document,
  FirstAidKit,
  Picture,
  Promotion,
  InfoFilled,
  WarningFilled
} from '@element-plus/icons-vue'
import { doctorApi } from '@/api/doctor'
import { fileApi } from '@/api/file'
import { WS_BASE_URL, showApiError } from '@/api'
import { getAuthByPath } from '@/utils/auth'
import { resolveAssetUrl } from '@/utils/assetUrl'
import {
  CONSULTATION_IMAGE_ACCEPT,
  extractPastedImage,
  formatFileSize,
  validateConsultationImage
} from '@/utils/consultationImage'
import { useUserStore } from '@/stores/user'
import UserAvatar from '@/components/UserAvatar.vue'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
const appointmentId = Number(route.params.id)

const activeTab = ref('record')
const messages = ref<any[]>([])
const inputText = ref('')
const sending = ref(false)
const uploadingImage = ref(false)
const imageInputRef = ref<HTMLInputElement | null>(null)
const pendingImageFile = ref<File | null>(null)
const pendingImagePreviewUrl = ref('')
const pendingUploadedUrl = ref('')
const savingRecord = ref(false)
const addingPresc = ref(false)
const finishing = ref(false)
const chatBox = ref<HTMLElement | null>(null)
const consultationId = ref<number | null>(null)
const patientName = ref('')
const patientAvatar = ref('')
const consultationDoctorAvatar = ref('')
const doctorAvatar = computed(() => store.avatar || consultationDoctorAvatar.value || '')
const consultationStatus = ref<string>('IN_PROGRESS')
const isCompleted = ref(false)
const wsConnected = ref(false)
const wsReconnectFailed = ref(false)
let ws: WebSocket | null = null
let heartbeatTimer: number | null = null
let reconnectTimer: number | null = null
let visibilityDebounceTimer: number | null = null
let unmounted = false
let reconnectAttempts = 0
const MAX_RECONNECT_ATTEMPTS = 5

const recordForm = ref({
  chiefComplaint: '',
  presentIllness: '',
  pastHistory: '',
  diagnosis: '',
  advice: '',
  appointmentId: appointmentId
})

const prescForm = ref({
  medicineId: null as number | null,
  dosage: '',
  usageMethod: '',
  days: 7,
  notes: '',
  recordId: null as number | null
})

const medicines = ref<any[]>([])
const prescriptions = ref<any[]>([])

function getPatientDisplayName(msg?: any) {
  const name = String(msg?.senderName || patientName.value || '').trim()
  return name || '患者'
}

function getPatientAvatar(msg?: any) {
  const name = String(msg?.senderName || patientName.value || '').trim()
  return name ? name.charAt(0) : '患'
}

function getMedicineName(id: number) {
  const found = medicines.value.find(m => m.id === id)
  return found ? found.name : `药品 #${id}`
}

function scrollBottom() {
  nextTick(() => {
    if (chatBox.value) {
      chatBox.value.scrollTop = chatBox.value.scrollHeight
    }
  })
}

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
  if (!chatBox.value) return
  const distanceToBottom = chatBox.value.scrollHeight - chatBox.value.scrollTop - chatBox.value.clientHeight
  if (distanceToBottom < 260) {
    scrollBottom()
  }
}

async function loadMedicines() {
  try {
    const r = await doctorApi.searchMedicines('')
    medicines.value = r.data?.records || []
  } catch { /* ignore */ }
}

async function loadConsultation() {
  try {
    const r = await doctorApi.getConsultationByAppointment(appointmentId)
    if (r.data) {
      consultationId.value = r.data.id
      patientName.value = String(r.data.patientName || '').trim()
      patientAvatar.value = String(r.data.patientAvatar || '').trim()
      consultationDoctorAvatar.value = String(r.data.doctorAvatar || '').trim()
      consultationStatus.value = r.data.status || 'IN_PROGRESS'
      isCompleted.value = consultationStatus.value === 'COMPLETED'
    }
  } catch (e: any) {
    showApiError(e, '加载问诊会话失败')
  }
}

async function loadMessages() {
  if (!consultationId.value) return
  try {
    const r = await doctorApi.getMessages(consultationId.value, { page: 1, size: 200 })
    messages.value = r.data?.records || []
    scrollBottom()
  } catch (e) {
    console.error('[DoctorConsultation] load messages failed:', e)
  }
}

async function loadPrescriptions(recordId: number) {
  try {
    const r = await doctorApi.getPrescriptions(recordId)
    prescriptions.value = Array.isArray(r.data) ? r.data : (r.data?.records || [])
  } catch { /* ignore */ }
}

async function loadRecord() {
  try {
    const r = await doctorApi.getMedicalRecord(appointmentId)
    if (r.data) {
      prescForm.value.recordId = r.data.id
      if (r.data.chiefComplaint) recordForm.value.chiefComplaint = r.data.chiefComplaint
      if (r.data.presentIllness) recordForm.value.presentIllness = r.data.presentIllness
      if (r.data.pastHistory) recordForm.value.pastHistory = r.data.pastHistory
      if (r.data.diagnosis) recordForm.value.diagnosis = r.data.diagnosis
      if (r.data.advice) recordForm.value.advice = r.data.advice
      if (r.data.id) loadPrescriptions(r.data.id)
    }
  } catch { /* ignore */ }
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

function handleConsultationFinished() {
  consultationStatus.value = 'COMPLETED'
  isCompleted.value = true
  wsReconnectFailed.value = false
  clearPendingImage()
  disconnectWs()
}

async function syncConsultationState() {
  if (!consultationId.value) return
  await loadConsultation()
  await loadMessages()
  if (isCompleted.value) {
    disconnectWs()
    return
  }
  if (!ws || ws.readyState !== WebSocket.OPEN) {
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
          if (!isCompleted.value) {
            handleConsultationFinished()
            ElMessage.info('本次问诊已结束')
          }
          return
        }
        if (msg && msg.id != null && !messages.value.some(m => m.id === msg.id)) {
          messages.value.push(msg)
          scrollBottom()
        }
      } catch (x) {
        console.error('[DoctorConsultation] ws message parse error:', x)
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
    console.error('[DoctorConsultation] ws connect exception:', e)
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

    const res = await doctorApi.sendMessage(consultationId.value, payload)
    if (!messages.value.some(m => m.id === res.data.id)) {
      messages.value.push(res.data)
    }
    inputText.value = ''
    clearPendingImage()
    scrollBottom()
  } catch (e: any) {
    showApiError(e, '发送失败')
  } finally {
    uploadingImage.value = false
    sending.value = false
  }
}

async function saveRecord() {
  if (!recordForm.value.chiefComplaint.trim() && !recordForm.value.diagnosis.trim()) {
    ElMessage.warning('请至少填写主诉或临床诊断')
    return
  }
  savingRecord.value = true
  try {
    if (prescForm.value.recordId) {
      await doctorApi.updateMedicalRecord(prescForm.value.recordId, recordForm.value)
      ElMessage.success('病历已更新保存')
    } else {
      const res = await doctorApi.createMedicalRecord(recordForm.value)
      prescForm.value.recordId = res.data?.id
      ElMessage.success('病历保存成功，现在可以为患者开具处方')
    }
  } catch (e: any) {
    showApiError(e, '病历保存失败')
  } finally {
    savingRecord.value = false
  }
}

async function addPrescription() {
  if (!prescForm.value.recordId) {
    ElMessage.warning('请先保存病历')
    return
  }
  if (!prescForm.value.medicineId) {
    ElMessage.warning('请选择药品')
    return
  }
  addingPresc.value = true
  try {
    const recordId = prescForm.value.recordId
    await doctorApi.createPrescription(prescForm.value)
    ElMessage.success('处方已添加')
    prescForm.value = {
      medicineId: null,
      dosage: '',
      usageMethod: '',
      days: 7,
      notes: '',
      recordId
    }
    await loadPrescriptions(recordId)
  } catch (e: any) {
    showApiError(e, '添加失败')
  } finally {
    addingPresc.value = false
  }
}

async function finishConsultation() {
  if (!consultationId.value) return
  try {
    await ElMessageBox.confirm('确定要结束本次问诊吗？请确认病历和处方均已保存。', '完成问诊', {
      confirmButtonText: '确认完成',
      cancelButtonText: '取消',
      type: 'warning'
    })
    finishing.value = true
    await doctorApi.finishConsultation(consultationId.value)
    handleConsultationFinished()
    ElMessage.success('问诊已完成')
    router.push('/doctor/consultations')
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '操作失败')
    }
  } finally {
    finishing.value = false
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
    router.replace('/doctor/login')
    return
  }
  loadMedicines()
  await loadConsultation()
  if (consultationId.value) {
    await loadMessages()
    if (!isCompleted.value) {
      connectWs()
    }
  }
  loadRecord()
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
.doc-consult-workspace {
  height: calc(100vh - 112px);
  min-height: 540px;
  display: grid;
  grid-template-columns: 1.25fr 1fr;
  gap: 20px;
}

/* ---------- Chat Pane ---------- */
.chat-pane {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.pane-header {
  padding: 16px 20px;
  border-bottom: 1px solid var(--sm-border-light);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  flex-shrink: 0;
}

.pane-title-wrap {
  display: flex;
  align-items: center;
  gap: 12px;
}

.pane-icon {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: var(--sm-sky);
  color: var(--sm-primary);
  display: flex;
  align-items: center;
  justify-content: center;
}

.pane-title-wrap h2 {
  font-size: 16px;
  margin-bottom: 2px;
}

.pane-title-wrap p {
  font-size: 12px;
  color: var(--sm-text-muted);
}

.pane-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.chat-messages {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 20px;
  background: var(--sm-surface-muted);
}

.msg-row {
  display: flex;
  gap: 10px;
  margin-bottom: 16px;
  align-items: flex-start;
}

.msg-row.is-doctor {
  flex-direction: row-reverse;
}

.msg-avatar {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  flex-shrink: 0;
}

.msg-avatar.doc {
  background: linear-gradient(135deg, var(--sm-primary), var(--sm-primary-light));
  color: #fff;
}

.msg-avatar.pat {
  background: #E2E8F0;
  color: var(--sm-text-secondary);
}

.msg-body {
  max-width: 75%;
  display: flex;
  flex-direction: column;
}

.msg-row.is-doctor .msg-body {
  align-items: flex-end;
}

.msg-sender {
  font-size: 11.5px;
  color: var(--sm-text-muted);
  margin-bottom: 4px;
}

.msg-bubble {
  padding: 10px 14px;
  border-radius: 12px;
  font-size: 14px;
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
  width: 210px;
  max-width: 100%;
  max-height: 210px;
  border-radius: 9px;
  cursor: zoom-in;
  background: rgba(15, 23, 42, 0.06);
}

.msg-image-error {
  width: 170px;
  height: 112px;
  border-radius: 9px;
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

.msg-row.is-doctor .msg-bubble {
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  border-top-right-radius: 4px;
}

.msg-row.is-patient .msg-bubble {
  background: #fff;
  color: var(--sm-text);
  border: 1px solid var(--sm-border);
  border-top-left-radius: 4px;
}

.chat-composer-wrap {
  padding: 12px 16px;
  border-top: 1px solid var(--sm-border-light);
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 10px;
  flex-shrink: 0;
}

.pending-image-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 7px 10px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
}

.pending-image-thumb {
  width: 48px;
  height: 48px;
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
  font-size: 12.5px;
  font-weight: 600;
  color: var(--sm-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pending-image-size {
  font-size: 11.5px;
  color: var(--sm-text-muted);
  margin-top: 2px;
}

.pending-image-remove {
  flex-shrink: 0;
}

.hidden-file-input {
  display: none;
}

.chat-composer {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  flex-shrink: 0;
}

.chat-composer-ended {
  padding: 12px 16px;
  border-top: 1px solid var(--sm-border-light);
  background: #fff;
  justify-content: center;
  color: #64748B;
  font-size: 13px;
}

.img-pick-btn {
  width: 40px;
  height: 40px;
  padding: 0;
  border-radius: 10px;
  flex-shrink: 0;
}

.send-btn {
  height: 40px;
  padding: 0 20px;
  flex-shrink: 0;
}

/* ---------- Clinical Pane ---------- */
.clinical-pane {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  padding: 8px 22px 18px;
}

.clinical-tabs {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.clinical-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.clinical-tabs :deep(.el-tab-pane) {
  height: 100%;
}

.tab-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.tab-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.tab-dot.saved {
  background: var(--sm-success);
}

.tab-scroll-body {
  height: 100%;
  overflow-y: auto;
  padding: 6px 2px 12px;
}

.status-banner {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 11px 14px;
  border-radius: 10px;
  font-size: 12.5px;
  line-height: 1.55;
  margin-bottom: 18px;
}

.status-banner.is-pending {
  background: var(--sm-sky);
  color: var(--sm-primary);
}

.status-banner.is-saved {
  background: #ECFDF5;
  color: #047857;
}

.status-banner.is-warn {
  background: #FFFBEB;
  color: #B45309;
}

.form-row-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.rx-history {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid var(--sm-border-light);
}

.rx-history-title {
  font-size: 13px;
  font-weight: 700;
  color: var(--sm-primary);
  margin-bottom: 10px;
}

.rx-item {
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--sm-surface-muted);
  border: 1px solid var(--sm-border);
  margin-bottom: 8px;
}

.rx-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-text);
  margin-bottom: 4px;
}

.rx-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
  color: var(--sm-text-secondary);
}

@media (max-width: 1120px) {
  .doc-consult-workspace {
    height: auto;
    grid-template-columns: 1fr;
  }
  .chat-pane {
    height: 520px;
  }
  .clinical-pane {
    height: auto;
  }
}
</style>
