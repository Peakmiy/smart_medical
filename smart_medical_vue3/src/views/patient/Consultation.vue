<template>
<div class="consultation-page">
  <div class="consultation-header">
    <div class="doctor-avatar">👨‍⚕️</div>
    <div class="consultation-info">
      <h1>在线问诊</h1>
      <p>预约 #{{ appointmentId }} · {{ statusText }}</p>
    </div>
    <div class="consultation-status">
      <span class="status-dot" :class="wsConnected?'online':'offline'"></span>
      <span>{{ wsConnected?'连接中':'未连接' }}</span>
    </div>
  </div>

  <div class="msg-area" ref="msgBox">
    <van-empty v-if="messages.length===0 && !loading" description="暂无消息，开始和医生沟通吧" />
    <van-loading v-if="loading" style="text-align:center;padding-top:40px"/>
    <div v-for="m in messages" :key="m.id" :class="['msg-item', m.senderType==='PATIENT'?'msg-right':'msg-left']">
      <div class="msg-sender">{{ m.senderType==='PATIENT'?'我':'医生' }}</div>
      <div class="msg-bubble">{{ m.content }}</div>
    </div>
  </div>

  <div class="input-bar">
    <input v-model="inputText" placeholder="请输入消息..." class="msg-input" @keyup.enter="send" />
    <button class="msg-send-btn" @click="send" :disabled="sending || !consultationId">{{ sending?'发送中':'发送' }}</button>
  </div>
</div>
</template>

<script setup lang="ts">
import { ref, onMounted, nextTick, onBeforeUnmount, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { patientApi } from '@/api/patient'
import { WS_BASE_URL } from '@/api'
import { showToast } from 'vant'

import { getAuthByPath } from '@/utils/auth'

const route = useRoute()
const router = useRouter()
const appointmentId = Number(route.params.id)
const consultationId = ref<number | null>(null)
const messages = ref<any[]>([])
const inputText = ref('')
const sending = ref(false)
const loading = ref(true)
const wsConnected = ref(false)
const msgBox = ref<any>(null)
let ws: WebSocket | null = null

const statusText = computed(() => {
  if (!consultationId.value) return '准备咨询'
  return wsConnected.value ? '实时沟通中' : '加载中'
})

async function initConsultation() {
  const { token, userRole } = getAuthByPath(location.pathname)
  console.log(`[PatientConsultation] appointmentId=${appointmentId} | role=${userRole} | hasToken=${!!token}`)
  try {
    const r = await patientApi.getConsultationByAppointment(appointmentId)
    console.log('[PatientConsultation] init success:', r.data)
    if (r.data) {
      consultationId.value = r.data.id
    }
  } catch (e: any) {
    console.error('[PatientConsultation] init failed:', e.response?.status, e.response?.data)
    showToast(e.response?.data?.message || '咨询初始化失败')
  }
}

async function load() {
  if (!consultationId.value) return
  console.log(`[PatientConsultation] load messages | consultationId=${consultationId.value}`)
  try {
    const r = await patientApi.getMessages(consultationId.value, { page: 1, size: 200 })
    messages.value = r.data.records || []
    scrollBottom()
  } catch (e: any) {
    console.error('[PatientConsultation] load messages failed:', e.response?.status, e.response?.data)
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

let reconnectTimer: number | null = null

function connectWs() {
  if (!consultationId.value) return
  const { token } = getAuthByPath(location.pathname)
  if (!token) {
    console.warn('[PatientConsultation] ws skipped: no token')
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
  const url = `${WS_BASE_URL}/ws/consultation/${consultationId.value}?token=${token}`
  console.log(`[PatientConsultation] ws connecting | ${url.replace(/token=.*/, 'token=***')}`)
  try {
    ws = new WebSocket(url)
    let heartbeatTimer: number | null = null
    ws.onopen = () => {
      wsConnected.value = true
      console.log('[PatientConsultation] ws connected')
      heartbeatTimer = window.setInterval(() => {
        if (ws?.readyState === WebSocket.OPEN) {
          ws.send('ping')
        }
      }, 25000)
    }
    ws.onmessage = (e: MessageEvent) => {
      console.log('[PatientConsultation] ws message:', e.data)
      try {
        if (e.data === 'pong' || e.data === 'ping') return
        const msg = JSON.parse(e.data)
        if (!messages.value.some(m => m.id === msg.id)) {
          messages.value.push(msg)
          scrollBottom()
        }
      } catch (x) {
        console.error('[PatientConsultation] ws message parse error:', x)
      }
    }
    ws.onclose = (e) => {
      wsConnected.value = false
      console.warn('[PatientConsultation] ws closed:', e.code, e.reason)
      if (heartbeatTimer) {
        clearInterval(heartbeatTimer)
        heartbeatTimer = null
      }
      reconnectTimer = window.setTimeout(connectWs, 3000)
    }
    ws.onerror = (e) => {
      console.error('[PatientConsultation] ws error:', e)
      ws?.close()
    }
  } catch (e) {
    console.error('[PatientConsultation] ws connect exception:', e)
  }
}

async function send() {
  if (!inputText.value.trim() || !consultationId.value) return
  sending.value = true
  try {
    const res = await patientApi.sendMessage(consultationId.value, { content: inputText.value })
    if (!messages.value.some(m => m.id === res.data.id)) {
      messages.value.push(res.data)
    }
    inputText.value = ''
    scrollBottom()
  } catch (e: any) {
    showToast(e.response?.data?.message || '发送失败')
  } finally {
    sending.value = false
  }
}

let visibilityDebounceTimer: number | null = null

function onVisibilityChange() {
  console.log(`[PatientConsultation] visibilitychange | hidden=${document.hidden} | consultationId=${consultationId.value}`)
  if (!document.hidden && consultationId.value) {
    if (visibilityDebounceTimer) clearTimeout(visibilityDebounceTimer)
    visibilityDebounceTimer = window.setTimeout(() => {
      load()
      if (!ws || ws.readyState !== WebSocket.OPEN) {
        connectWs()
      }
    }, 300)
  }
}

onMounted(async () => {
  const { token } = getAuthByPath(location.pathname)
  if (!token) {
    showToast('登录已过期，请重新登录')
    router.replace('/patient/login')
    return
  }
  await initConsultation()
  if (consultationId.value) {
    await load()
    connectWs()
  } else {
    loading.value = false
  }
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
</script>

<style scoped>
.consultation-page{
  position: fixed;
  top: var(--van-nav-bar-height, 46px);
  bottom: var(--van-tabbar-height, 50px);
  left: 0;
  right: 0;
  width: 100%;
  background: var(--sm-bg);
  z-index: 1;
  display:flex;
  flex-direction:column;
}

.consultation-header {
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  padding: 14px 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.doctor-avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  border: 2px solid rgba(255, 255, 255, 0.3);
  flex-shrink: 0;
}

.consultation-info {
  flex: 1;
  min-width: 0;
}

.consultation-info h1 {
  color: #fff;
  font-size: 17px;
  font-weight: 600;
  margin: 0;
}

.consultation-info p {
  color: rgba(255, 255, 255, 0.75);
  font-size: 12px;
  margin: 2px 0 0;
}

.consultation-status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  background: rgba(255, 255, 255, 0.12);
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  flex-shrink: 0;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.status-dot.online {
  background: var(--sm-success);
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.25);
}

.status-dot.offline {
  background: var(--sm-text-muted);
}

.msg-area{
  flex:1;
  min-height:0;
  overflow-y:auto;
  padding:12px 14px;
}

.msg-item{
  margin:14px 0;
  max-width:85%;
  display: flex;
  flex-direction: column;
}

.msg-right{
  margin-left:auto;
  text-align:right;
  align-items: flex-end;
}

.msg-left{
  margin-right:auto;
  text-align:left;
  align-items: flex-start;
}

.msg-sender{
  font-size:11px;
  color: var(--sm-text-muted);
  margin-bottom:4px;
}

.msg-bubble{
  display:inline-block;
  padding:10px 14px;
  border-radius:14px;
  font-size:15px;
  line-height:1.5;
  word-break:break-word;
}

.msg-right .msg-bubble{
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color:#fff;
  border-bottom-right-radius:4px;
}

.msg-left .msg-bubble{
  background:#fff;
  color: var(--sm-text);
  border: 1px solid var(--sm-border);
  border-bottom-left-radius:4px;
}

.input-bar{
  display:flex;
  align-items:center;
  padding:10px 12px;
  padding-bottom:calc(10px + env(safe-area-inset-bottom, 0px));
  background:#fff;
  border-top:1px solid var(--sm-border);
  gap:10px;
  flex-shrink: 0;
  box-shadow: 0 -2px 12px rgba(10, 79, 92, 0.06);
}

.msg-input{
  flex:1;
  height:42px;
  border:1px solid var(--sm-border);
  border-radius:21px;
  padding:0 16px;
  font-size:15px;
  outline:none;
  background: var(--sm-bg);
  transition: border-color 0.2s;
}

.msg-input:focus{
  border-color: var(--sm-primary);
}

.msg-send-btn{
  height:42px;
  padding:0 20px;
  border:none;
  border-radius:21px;
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color:#fff;
  font-size:15px;
  white-space:nowrap;
  flex-shrink:0;
  box-shadow: 0 4px 12px rgba(10, 79, 92, 0.2);
  transition: all 0.2s;
}

.msg-send-btn:active{
  transform: translateY(1px);
}

.msg-send-btn:disabled{
  opacity:.6;
  cursor: not-allowed;
}
</style>
