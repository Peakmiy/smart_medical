import api from './index'

export const adminApi = {
  login: (data: { username: string; password: string }) => api.post('/admin/login', data),
  getDepartments: (params?: any) => api.get('/admin/departments', { params }),
  addDepartment: (data: any) => api.post('/admin/departments', data),
  updateDepartment: (id: number, data: any) => api.put(`/admin/departments/${id}`, data),
  deleteDepartment: (id: number) => api.delete(`/admin/departments/${id}`),
  getDoctors: (params?: any) => api.get('/admin/doctors', { params }),
  addDoctor: (data: any) => api.post('/admin/doctors', data),
  updateDoctor: (id: number, data: any) => api.put(`/admin/doctors/${id}`, data),
  toggleDoctorStatus: (id: number) => api.put(`/admin/doctors/${id}/status`),
  getPatients: (params?: any) => api.get('/admin/patients', { params }),
  togglePatientStatus: (id: number) => api.put(`/admin/patients/${id}/status`),
  getMedicines: (params?: any) => api.get('/admin/medicines', { params }),
  addMedicine: (data: any) => api.post('/admin/medicines', data),
  updateMedicine: (id: number, data: any) => api.put(`/admin/medicines/${id}`, data),
  deleteMedicine: (id: number) => api.delete(`/admin/medicines/${id}`),
  getSchedules: (params?: any) => api.get('/admin/schedules', { params }),
  addSchedule: (data: any) => api.post('/admin/schedules', data),
  getScheduleImpact: (id: number) => api.get(`/admin/schedules/${id}/impact`),
  updateSchedule: (id: number, data: any) => api.put(`/admin/schedules/${id}`, data),
  syncScheduleStock: (scheduleId?: number) =>
    api.post('/admin/schedules/stock/sync', null, { params: scheduleId ? { scheduleId } : undefined }),
  deleteSchedule: (id: number) => api.delete(`/admin/schedules/${id}`),
  batchDeleteSchedules: (ids: number[]) => api.post('/admin/schedules/batch-delete', { ids }),
  getAppointmentStats: () => api.get('/admin/statistics/appointments'),
  getAppointmentTrend: () => api.get('/admin/statistics/appointments/trend'),
  getStatisticsOverview: (params?: { range?: 'recent' | 'past7' | 'week' }) =>
    api.get('/admin/statistics/overview', { params }),
  getAppointmentConfig: () => api.get('/appointments/config'),
}
