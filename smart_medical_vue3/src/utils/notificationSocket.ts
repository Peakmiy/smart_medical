import { WS_BASE_URL } from '@/api'
import { getAuth, type Role } from '@/utils/auth'

export interface RealtimeNotificationEvent {
  type: 'NOTIFICATION'
  event:
    | 'APPOINTMENT_CREATED'
    | 'APPOINTMENT_PAID'
    | 'APPOINTMENT_CANCELLED'
    | 'APPOINTMENT_CONFIRMED'
    | 'APPOINTMENT_COMPLETED'
    | 'PRESCRIPTION_DISPENSED'
    | 'SCHEDULE_SUSPENDED'
    | 'SCHEDULE_UPDATED'
    | string
  appointmentId?: number
  consultationId?: number
  scheduleId?: number
  recordId?: number
  orderId?: number
  status?: string
  title?: string
  message?: string
  timestamp?: string
}

export type NotificationListener = (evt: RealtimeNotificationEvent) => void

interface RoleSocketState {
  ws: WebSocket | null
  heartbeatTimer: number | null
  reconnectTimer: number | null
  reconnectAttempts: number
  active: boolean
  listeners: Set<NotificationListener>
  visibilityHandler: (() => void) | null
}

const MAX_RECONNECT_ATTEMPTS = 10
const HEARTBEAT_INTERVAL_MS = 25000
const RECONNECT_DELAY_MS = 3000

const states = new Map<Role, RoleSocketState>()

function getState(role: Role): RoleSocketState {
  let state = states.get(role)
  if (!state) {
    state = {
      ws: null,
      heartbeatTimer: null,
      reconnectTimer: null,
      reconnectAttempts: 0,
      active: false,
      listeners: new Set(),
      visibilityHandler: null
    }
    states.set(role, state)
  }
  return state
}

function clearTimers(state: RoleSocketState) {
  if (state.heartbeatTimer !== null) {
    clearInterval(state.heartbeatTimer)
    state.heartbeatTimer = null
  }
  if (state.reconnectTimer !== null) {
    clearTimeout(state.reconnectTimer)
    state.reconnectTimer = null
  }
}

function closeSocket(state: RoleSocketState) {
  clearTimers(state)
  if (state.ws) {
    state.ws.onopen = null
    state.ws.onmessage = null
    state.ws.onclose = null
    state.ws.onerror = null
    state.ws.close()
    state.ws = null
  }
}

function openSocket(role: Role) {
  const state = getState(role)
  if (!state.active) return
  if (state.ws && (state.ws.readyState === WebSocket.OPEN || state.ws.readyState === WebSocket.CONNECTING)) {
    return
  }

  const { token } = getAuth(role)
  if (!token) return

  closeSocket(state)

  const url = `${WS_BASE_URL}/ws/notifications?token=${encodeURIComponent(token)}`
  try {
    const ws = new WebSocket(url)
    state.ws = ws

    ws.onopen = () => {
      state.reconnectAttempts = 0
      clearTimers(state)
      state.heartbeatTimer = window.setInterval(() => {
        if (state.ws?.readyState === WebSocket.OPEN) {
          state.ws.send('ping')
        }
      }, HEARTBEAT_INTERVAL_MS)
    }

    ws.onmessage = (e: MessageEvent) => {
      if (e.data === 'pong' || e.data === 'ping') return
      try {
        const parsed = JSON.parse(e.data) as RealtimeNotificationEvent
        if (parsed?.type !== 'NOTIFICATION') return
        state.listeners.forEach(listener => {
          try {
            listener(parsed)
          } catch (err) {
            console.error('[NotificationSocket] listener error:', err)
          }
        })
      } catch (err) {
        console.error('[NotificationSocket] parse error:', err)
      }
    }

    ws.onclose = () => {
      state.ws = null
      clearTimers(state)
      if (!state.active) return
      if (state.reconnectAttempts < MAX_RECONNECT_ATTEMPTS) {
        state.reconnectAttempts++
        state.reconnectTimer = window.setTimeout(() => openSocket(role), RECONNECT_DELAY_MS)
      }
    }

    ws.onerror = () => {
      ws.close()
    }
  } catch (err) {
    console.error('[NotificationSocket] connect exception:', err)
  }
}

export function connectNotifications(role: Role): void {
  const state = getState(role)
  state.active = true
  state.reconnectAttempts = 0
  if (!state.visibilityHandler) {
    state.visibilityHandler = () => {
      if (!document.hidden && state.active) {
        state.reconnectAttempts = 0
        if (!state.ws || state.ws.readyState !== WebSocket.OPEN) {
          openSocket(role)
        }
      }
    }
    document.addEventListener('visibilitychange', state.visibilityHandler)
  }
  openSocket(role)
}

export function disconnectNotifications(role: Role): void {
  const state = getState(role)
  state.active = false
  if (state.visibilityHandler) {
    document.removeEventListener('visibilitychange', state.visibilityHandler)
    state.visibilityHandler = null
  }
  closeSocket(state)
}

export function subscribeNotifications(role: Role, listener: NotificationListener): () => void {
  const state = getState(role)
  state.listeners.add(listener)
  return () => {
    state.listeners.delete(listener)
  }
}
