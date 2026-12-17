import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { API_BASE_URL } from '@/api'
import { patientApi } from '@/api/patient'
import { doctorApi } from '@/api/doctor'
import { getRoleByPath, getAuth, setAuth, clearAuth, type Role } from '@/utils/auth'
import { formatDefaultPatientName, formatPatientDisplayName, getPatientAvatarText } from '@/utils/userDisplay'

function currentRole(): Role {
  return getRoleByPath(location.pathname)
}

function notifyBackendLogout(token: string) {
  if (!token) return
  fetch(`${API_BASE_URL}/auth/logout`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    keepalive: true
  }).catch(() => {
    // best-effort: token may already be expired
  })
}

export const useUserStore = defineStore('user', () => {
  const role = ref<Role>(currentRole())
  const auth = ref(getAuth(role.value))
  // null 表示尚未向后端确认；false 表示患者未设置真实姓名；true 表示已设置真实姓名
  const patientHasRealName = ref<boolean | null>(null)
  const syncingPromises: Partial<Record<Role, Promise<void>>> = {}

  const token = computed(() => auth.value.token)
  const refreshToken = computed(() => auth.value.refreshToken)
  const userRole = computed(() => auth.value.userRole)
  const userId = computed(() => auth.value.userId)
  const userName = computed(() => auth.value.userName)
  const avatar = computed(() => auth.value.avatar)
  const isLoggedIn = computed(() => !!auth.value.token)

  const patientDisplayName = computed(() => formatPatientDisplayName(auth.value.userName))
  const patientAvatarText = computed(() => getPatientAvatarText(patientDisplayName.value, patientHasRealName.value))

  function refresh() {
    role.value = currentRole()
    auth.value = getAuth(role.value)
  }

  function setUserName(name: string, targetRole?: Role) {
    const r = targetRole || role.value
    const nextName = String(name || '').trim()
    setAuth(r, { userName: nextName })
    if (role.value === r) {
      auth.value = {
        ...auth.value,
        userName: nextName
      }
    }
  }

  function setUserAvatar(nextAvatar?: string | null, targetRole?: Role) {
    const r = targetRole || role.value
    const normalized = String(nextAvatar || '').trim()
    setAuth(r, { avatar: normalized })
    if (role.value === r) {
      auth.value = {
        ...auth.value,
        avatar: normalized
      }
    }
  }

  function setPatientProfileInfo(profile: { name?: string | null; phone?: string | null; avatar?: string | null }) {
    const realName = String(profile?.name || '').trim()
    patientHasRealName.value = !!realName
    const displayName = realName || formatDefaultPatientName(profile?.phone)
    setUserName(displayName, 'PATIENT')
    if (profile && 'avatar' in profile) {
      setUserAvatar(profile.avatar, 'PATIENT')
    }
  }

  async function syncProfile(targetRole?: Role) {
    const r = targetRole || currentRole()
    const currentAuth = getAuth(r)
    if (!currentAuth.token) {
      if (r === 'PATIENT') patientHasRealName.value = null
      return
    }
    if (r !== 'PATIENT' && r !== 'DOCTOR') return

    if (syncingPromises[r]) {
      return syncingPromises[r]
    }

    const task = (async () => {
      try {
        if (r === 'PATIENT') {
          const res = await patientApi.getProfile()
          if (res?.data) {
            setPatientProfileInfo(res.data)
          }
        } else if (r === 'DOCTOR') {
          const res = await doctorApi.getProfile()
          if (res?.data) {
            const docName = String(res.data.name || '').trim() || String(res.data.username || '').trim()
            if (docName) {
              setUserName(docName, 'DOCTOR')
            }
            setUserAvatar(res.data.avatar, 'DOCTOR')
          }
        }
      } catch {
        // 401 已由请求拦截器统一处理，此处静默降级保留本地缓存
      } finally {
        delete syncingPromises[r]
      }
    })()

    syncingPromises[r] = task
    return task
  }

  function login(data: {
    accessToken: string
    refreshToken: string
    userId: number
    userName: string
    role: string
    avatar?: string | null
  }) {
    const r = data.role as Role
    role.value = r
    const normalizedName = r === 'PATIENT' ? formatPatientDisplayName(data.userName) : String(data.userName || '').trim()
    auth.value = {
      token: data.accessToken,
      refreshToken: data.refreshToken || '',
      userRole: data.role,
      userId: String(data.userId),
      userName: normalizedName,
      avatar: String(data.avatar || '').trim()
    }
    if (r === 'PATIENT') {
      patientHasRealName.value = null
    }
    setAuth(r, auth.value)
  }

  function logout(targetRole?: Role, options: { skipBackend?: boolean } = {}) {
    const r = targetRole || role.value
    if (!options.skipBackend) {
      notifyBackendLogout(getAuth(r).token)
    }
    clearAuth(r)
    if (r === 'PATIENT') {
      patientHasRealName.value = null
    }
    auth.value = { token: '', refreshToken: '', userRole: '', userId: '', userName: '', avatar: '' }
  }

  function logoutCurrent(options: { skipBackend?: boolean } = {}) {
    logout(currentRole(), options)
  }

  function logoutAll() {
    for (const r of ['PATIENT', 'DOCTOR', 'ADMIN'] as Role[]) {
      notifyBackendLogout(getAuth(r).token)
      clearAuth(r)
    }
    patientHasRealName.value = null
    auth.value = { token: '', refreshToken: '', userRole: '', userId: '', userName: '', avatar: '' }
  }

  return {
    token,
    refreshToken,
    userRole,
    userId,
    userName,
    avatar,
    patientHasRealName,
    patientDisplayName,
    patientAvatarText,
    isLoggedIn,
    role,
    login,
    logout,
    logoutCurrent,
    logoutAll,
    refresh,
    setUserName,
    setUserAvatar,
    setPatientProfileInfo,
    syncProfile
  }
})
