export type Role = 'PATIENT' | 'DOCTOR' | 'ADMIN'

export interface AuthData {
  token: string
  refreshToken: string
  userRole: string
  userId: string
  userName: string
  avatar: string
}

export function getRoleByPath(path: string): Role {
  if (path.startsWith('/doctor')) return 'DOCTOR'
  if (path.startsWith('/admin')) return 'ADMIN'
  return 'PATIENT'
}

function key(role: Role, field: keyof AuthData): string {
  return `${role.toLowerCase()}_${field}`
}

export function getAuth(role: Role): AuthData {
  return {
    token: localStorage.getItem(key(role, 'token')) || '',
    refreshToken: localStorage.getItem(key(role, 'refreshToken')) || '',
    userRole: localStorage.getItem(key(role, 'userRole')) || '',
    userId: localStorage.getItem(key(role, 'userId')) || '',
    userName: localStorage.getItem(key(role, 'userName')) || '',
    avatar: localStorage.getItem(key(role, 'avatar')) || ''
  }
}

export function setAuth(role: Role, data: Partial<AuthData>): void {
  if (data.token !== undefined) localStorage.setItem(key(role, 'token'), data.token)
  if (data.refreshToken !== undefined) localStorage.setItem(key(role, 'refreshToken'), data.refreshToken)
  if (data.userRole !== undefined) localStorage.setItem(key(role, 'userRole'), data.userRole)
  if (data.userId !== undefined) localStorage.setItem(key(role, 'userId'), data.userId)
  if (data.userName !== undefined) localStorage.setItem(key(role, 'userName'), data.userName)
  if (data.avatar !== undefined) localStorage.setItem(key(role, 'avatar'), data.avatar)
}

export function clearAuth(role: Role): void {
  localStorage.removeItem(key(role, 'token'))
  localStorage.removeItem(key(role, 'refreshToken'))
  localStorage.removeItem(key(role, 'userRole'))
  localStorage.removeItem(key(role, 'userId'))
  localStorage.removeItem(key(role, 'userName'))
  localStorage.removeItem(key(role, 'avatar'))
}

export function clearAllAuth(): void {
  clearAuth('PATIENT')
  clearAuth('DOCTOR')
  clearAuth('ADMIN')
}

export function getAuthByPath(path: string): AuthData {
  return getAuth(getRoleByPath(path))
}

export function clearAuthByPath(path: string): void {
  clearAuth(getRoleByPath(path))
}
