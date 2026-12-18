import api from './index'

export type SmsCodeScene = 'REGISTER' | 'LOGIN' | 'RESET_PASSWORD'

export interface PatientAppointmentQueryParams {
  status?: string
  doctorName?: string
  deptId?: number
  startDate?: string
  endDate?: string
  page?: number
  size?: number
}

export interface PatientConsultationQueryParams {
  status?: string
  keyword?: string
  deptId?: number
  startDate?: string
  endDate?: string
  page?: number
  size?: number
}

export const patientApi = {
  sendCode: (phone: string, scene: SmsCodeScene = 'REGISTER') => api.post('/patient/send-code', { phone, scene }),
  register: (data: { phone: string; code: string; password: string }) => api.post('/patient/register', data),
  login: (data: { phone: string; password: string }) => api.post('/patient/login', data),
  loginByCode: (data: { phone: string; code: string }) => api.post('/patient/login-by-code', data),
  getProfile: () => api.get('/patient/profile'),
  updateProfile: (data: any) => api.put('/patient/profile', data),
  changePassword: (data: any) => api.put('/patient/password', data),
  resetPassword: (data: { phone: string; code: string; newPassword: string }) => api.post('/patient/reset-password', data),
  getDepartments: (params?: { keyword?: string }) => api.get('/departments', { params }),
  getDoctorsByDept: (id: number) => api.get(`/departments/${id}/doctors`),
  getDoctorDetail: (id: number) => api.get(`/doctors/${id}`),
  getDoctorSchedules: (id: number, month?: string) => api.get(`/doctors/${id}/schedules`, { params: { month } }),
  searchDoctors: (keyword: string) => api.get('/doctors/search', { params: { keyword } }),
  getAppointmentConfig: () => api.get('/appointments/config'),
  createAppointment: (data: any) => api.post('/appointments', data),
  getAppointments: (params?: PatientAppointmentQueryParams) => api.get('/appointments', { params }),
  getAppointment: (id: number) => api.get(`/appointments/${id}`),
  payAppointment: (id: number, data?: { payMethod?: string }) => api.put(`/appointments/${id}/pay`, data || {}),
  cancelAppointment: (id: number) => api.put(`/appointments/${id}/cancel`),
  getConsultations: (params?: PatientConsultationQueryParams) => api.get('/consultations', { params }),
  getMessages: (id: number, params?: any) => api.get(`/consultations/${id}/messages`, { params }),
  sendMessage: (id: number, data: any) => api.post(`/consultations/${id}/messages`, data),
  getConsultationByAppointment: (appointmentId: number) => api.get(`/consultations/by-appointment/${appointmentId}`),
  getMedicalRecord: (appointmentId: number) => api.get(`/medical-records/${appointmentId}`),
  getPrescriptions: (recordId: number) => api.get(`/prescriptions/${recordId}`),
  getPrescriptionOrder: (recordId: number) => api.get(`/prescriptions/${recordId}/order`),
  payPrescriptionOrder: (recordId: number, data?: { payMethod?: string }) => api.put(`/prescriptions/${recordId}/pay`, data || {}),
  refundPrescriptionOrder: (recordId: number) => api.put(`/prescriptions/${recordId}/refund`),
  aiTriage: (symptoms: string, sessionId?: number) => api.post('/ai/triage', { symptoms, sessionId }),
  // 会话管理（每个会话独立保留上下文）
  createAiSession: () => api.post('/ai/triage/sessions', {}),
  listAiSessions: () => api.get('/ai/triage/sessions'),
  getAiSession: (id: number) => api.get(`/ai/triage/sessions/${id}`),
  deleteAiSession: (id: number) => api.delete(`/ai/triage/sessions/${id}`),
  clearAiSessions: () => api.delete('/ai/triage/sessions'),
  getDoctors: (params?: any) => api.get('/doctors', { params }),
}
