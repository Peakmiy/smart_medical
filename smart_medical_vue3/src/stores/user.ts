import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { getRoleByPath, getAuth, setAuth, clearAuth, type Role } from '@/utils/auth'

function currentRole(): Role {
  return getRoleByPath(location.pathname)
}

export const useUserStore = defineStore('user', () => {
  const role = ref<Role>(currentRole())
  const auth = ref(getAuth(role.value))

  const token = computed(() => auth.value.token)
  const refreshToken = computed(() => auth.value.refreshToken)
  const userRole = computed(() => auth.value.userRole)
  const userId = computed(() => auth.value.userId)
  const userName = computed(() => auth.value.userName)
  const isLoggedIn = computed(() => !!auth.value.token)

  function refresh() {
    role.value = currentRole()
    auth.value = getAuth(role.value)
  }

  function login(data: { accessToken: string; refreshToken: string; userId: number; userName: string; role: string }) {
    const r = data.role as Role
    role.value = r
    auth.value = {
      token: data.accessToken,
      refreshToken: data.refreshToken,
      userRole: data.role,
      userId: String(data.userId),
      userName: data.userName
    }
    setAuth(r, auth.value)
  }

  function logout(role?: Role) {
    const r = role || role.value
    clearAuth(r)
    auth.value = { token: '', refreshToken: '', userRole: '', userId: '', userName: '' }
  }

  function logoutCurrent() {
    logout(currentRole())
  }

  function logoutAll() {
    clearAuth('PATIENT')
    clearAuth('DOCTOR')
    clearAuth('ADMIN')
    auth.value = { token: '', refreshToken: '', userRole: '', userId: '', userName: '' }
  }

  return { token, refreshToken, userRole, userId, userName, isLoggedIn, role, login, logout, logoutCurrent, logoutAll, refresh }
})
