<template>
<div class="consultation-chat">
  <h2>问诊聊天</h2>
  <el-card class="chat-box" ref="chatBox">
    <el-empty v-if="messages.length===0" description="暂无消息" />
    <div v-for="m in messages" :key="m.id" :style="{textAlign:m.senderType==='DOCTOR'?'right':'left',margin:'10px 0'}">
      <el-tag size="small">{{ m.senderType==='DOCTOR'?'医生':'患者' }}</el-tag>
      <div :style="{background:m.senderType==='DOCTOR'?'#d9ecff':'#f0f0f0',padding:'8px 12px',borderRadius:'8px',display:'inline-block',maxWidth:'70%'}">{{ m.content }}</div>
    </div>
  </el-card>
  <div class="send-bar">
    <el-input v-model="inputText" placeholder="请输入消息..." style="flex:1" @keyup.enter="send" />
    <el-button type="primary" @click="send" :loading="sending">发送</el-button>
  </div>
  <div class="section">
    <h3>填写病历</h3>
    <el-form :model="recordForm" label-width="80px">
      <el-form-item label="主诉">
        <el-input v-model="recordForm.chiefComplaint" type="textarea" />
      </el-form-item>
      <el-form-item label="诊断">
        <el-input v-model="recordForm.diagnosis" type="textarea" />
      </el-form-item>
      <el-form-item label="医嘱">
        <el-input v-model="recordForm.advice" type="textarea" />
      </el-form-item>
      <el-form-item>
        <el-button type="success" @click="saveRecord">保存病历</el-button>
      </el-form-item>
    </el-form>
  </div>
  <div class="section">
    <h3>开具处方</h3>
    <el-form :model="prescForm" inline>
      <el-form-item label="药品">
        <el-select v-model="prescForm.medicineId" filterable placeholder="请选择药品">
          <el-option v-for="m in medicines" :key="m.id" :label="m.name" :value="m.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="用量">
        <el-input v-model="prescForm.dosage" style="width:120px" />
      </el-form-item>
      <el-form-item label="用法">
        <el-input v-model="prescForm.usageMethod" style="width:150px" />
      </el-form-item>
      <el-form-item label="天数">
        <el-input-number v-model="prescForm.days" :min="1" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="addPrescription">添加处方</el-button>
      </el-form-item>
    </el-form>
  </div>
</div>
</template>
<script setup lang="ts">
import { ref, onMounted, nextTick, onBeforeUnmount } from "vue"
import { useRoute, useRouter } from "vue-router"
import { doctorApi } from "@/api/doctor"
import { WS_BASE_URL } from "@/api"
import { getAuthByPath } from "@/utils/auth"
import { ElMessage } from "element-plus"

const route = useRoute()
const router = useRouter()
const appointmentId = Number(route.params.id)
const messages = ref<any[]>([])
const inputText = ref("")
const sending = ref(false)
const chatBox = ref<any>(null)
let consultationId: number | null = null
let ws: WebSocket | null = null
let wsConnected = false
let reconnectTimer: number | null = null

const recordForm = ref({
  chiefComplaint: "",
  diagnosis: "",
  advice: "",
  appointmentId: appointmentId
})
const prescForm = ref({
  medicineId: null as number | null,
  dosage: "",
  usageMethod: "",
  days: 7,
  notes: "",
  recordId: null as number | null
})
const medicines = ref<any[]>([])

function scrollBottom() {
  nextTick(() => {
    if (chatBox.value) {
      const el = chatBox.value.$el || chatBox.value
      const inner = el.querySelector('.el-card__body')
      if (inner) inner.scrollTop = inner.scrollHeight
    }
  })
}

async function loadMedicines() {
  try {
    const r = await doctorApi.searchMedicines("")
    medicines.value = r.data.records || []
  } catch (e) { /* ignore */ }
}

async function loadConsultation() {
  try {
    const r = await doctorApi.getConsultationByAppointment(appointmentId)
    if (r.data) {
      consultationId = r.data.id
    }
  } catch (e) { /* ignore */ }
}

async function loadMessages() {
  if (!consultationId) return
  console.log(`[DoctorConsultation] load messages | consultationId=${consultationId}`)
  try {
    const r = await doctorApi.getMessages(consultationId, { page: 1, size: 200 })
    messages.value = r.data.records || []
    scrollBottom()
  } catch (e: any) {
    console.error('[DoctorConsultation] load messages failed:', e.response?.status, e.response?.data)
  }
}

async function loadRecord() {
  try {
    const r = await doctorApi.getMedicalRecord(appointmentId)
    if (r.data) {
      prescForm.value.recordId = r.data.id
    }
  } catch (e) { /* ignore */ }
}

function connectWs() {
  if (!consultationId) return
  const { token } = getAuthByPath(location.pathname)
  if (!token) {
    console.warn('[DoctorConsultation] ws skipped: no token')
    return
  }
  if (ws) {
    ws.onclose = null
    ws.close()
    ws = null
  }
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  const url = `${WS_BASE_URL}/ws/consultation/${consultationId}?token=${token}`
  console.log(`[DoctorConsultation] ws connecting | ${url.replace(/token=.*/, 'token=***')}`)
  try {
    ws = new WebSocket(url)
    let heartbeatTimer: number | null = null
    ws.onmessage = (e: MessageEvent) => {
      console.log('[DoctorConsultation] ws message:', e.data)
      try {
        if (e.data === 'pong' || e.data === 'ping') return
        const msg = JSON.parse(e.data)
        if (!messages.value.some(m => m.id === msg.id)) {
          messages.value.push(msg)
          scrollBottom()
        }
      } catch (x) {
        console.error('[DoctorConsultation] ws message parse error:', x)
      }
    }
    ws.onopen = () => {
      wsConnected = true
      console.log('[DoctorConsultation] ws connected')
      heartbeatTimer = window.setInterval(() => {
        if (ws?.readyState === WebSocket.OPEN) {
          ws.send('ping')
        }
      }, 25000)
    }
    ws.onclose = (e) => {
      wsConnected = false
      console.warn('[DoctorConsultation] ws closed:', e.code, e.reason)
      if (heartbeatTimer) {
        clearInterval(heartbeatTimer)
        heartbeatTimer = null
      }
      reconnectTimer = window.setTimeout(connectWs, 3000)
    }
    ws.onerror = (e) => {
      console.error('[DoctorConsultation] ws error:', e)
      ws?.close()
    }
  } catch (e) {
    console.error('[DoctorConsultation] ws connect exception:', e)
  }
}

async function send() {
  if (!inputText.value.trim() || !consultationId) return
  sending.value = true
  try {
    const res = await doctorApi.sendMessage(consultationId, { content: inputText.value })
    if (!messages.value.some(m => m.id === res.data.id)) {
      messages.value.push(res.data)
    }
    inputText.value = ""
    scrollBottom()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || "发送失败")
  } finally {
    sending.value = false
  }
}

let visibilityDebounceTimer: number | null = null

function onVisibilityChange() {
  console.log(`[DoctorConsultation] visibilitychange | hidden=${document.hidden} | consultationId=${consultationId}`)
  if (!document.hidden && consultationId) {
    if (visibilityDebounceTimer) clearTimeout(visibilityDebounceTimer)
    visibilityDebounceTimer = window.setTimeout(() => {
      loadMessages()
      if (!ws || ws.readyState !== WebSocket.OPEN) {
        connectWs()
      }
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
  if (consultationId) {
    await loadMessages()
    connectWs()
  }
  loadRecord()
  document.addEventListener('visibilitychange', onVisibilityChange)
})

onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange', onVisibilityChange)
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  if (ws) {
    ws.onclose = null
    ws.close()
    ws = null
  }
})
async function saveRecord() {
  try {
    const res = await doctorApi.createMedicalRecord(recordForm.value)
    prescForm.value.recordId = res.data?.id
    ElMessage.success("病历保存成功")
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || "保存失败")
  }
}

async function addPrescription() {
  if (!prescForm.value.recordId) {
    ElMessage.warning("请先保存病历")
    return
  }
  try {
    await doctorApi.createPrescription(prescForm.value)
    ElMessage.success("处方已添加")
    prescForm.value = {
      medicineId: null,
      dosage: "",
      usageMethod: "",
      days: 7,
      notes: "",
      recordId: prescForm.value.recordId
    }
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || "添加失败")
  }
}

</script>
<style scoped>
.consultation-chat{padding:20px}
.chat-box{height:50vh;overflow-y:auto;margin-bottom:16px}
.send-bar{display:flex;gap:8px}
.section{margin-top:20px;padding:16px;background:#fafafa;border-radius:8px}
.section h3{margin-top:0}
</style>