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
  toggleMedicineStatus: (id: number) => api.put(`/admin/medicines/${id}/status`),
  deleteMedicine: (id: number) => api.delete(`/admin/medicines/${id}`),
  getPrescriptionOrders: (params?: any) => api.get('/admin/prescription-orders', { params }),
  getPrescriptionOrderDetail: (id: number) => api.get(`/admin/prescription-orders/${id}`),
  dispensePrescriptionOrder: (id: number) => api.put(`/admin/prescription-orders/${id}/dispense`),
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
  // RAG 医疗知识库管理
  getKnowledgeStats: () => api.get('/admin/knowledge/stats'),
  getKnowledgeDocuments: (params?: any) => api.get('/admin/knowledge/documents', { params }),
  getKnowledgeDocument: (id: number) => api.get(`/admin/knowledge/documents/${id}`),
  createKnowledgeDocument: (data: any) => api.post('/admin/knowledge/documents', data),
  updateKnowledgeDocument: (id: number, data: any) => api.put(`/admin/knowledge/documents/${id}`, data),
  toggleKnowledgeDocumentStatus: (id: number) => api.put(`/admin/knowledge/documents/${id}/status`),
  deleteKnowledgeDocument: (id: number) => api.delete(`/admin/knowledge/documents/${id}`),
  uploadKnowledgeDocument: (file: File, category: string, title?: string) => {
    const formData = new FormData()
    formData.append('file', file)
    formData.append('category', category)
    if (title && title.trim()) {
      formData.append('title', title.trim())
    }
    return api.post('/admin/knowledge/documents/upload', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 60000
    })
  },
  reindexKnowledgeDocument: (id: number) =>
    api.post(`/admin/knowledge/documents/${id}/reindex`, null, { timeout: 60000 }),
  rebuildKnowledgeIndex: () =>
    api.post('/admin/knowledge/rebuild', null, { timeout: 180000 }),
  importSeedKnowledgeDocuments: (rebuild = false) =>
    api.post('/admin/knowledge/seed', null, { params: { rebuild }, timeout: 180000 }),
  searchKnowledgeTest: (data: { query: string; category?: string; topK?: number; minScore?: number }) =>
    api.post('/admin/knowledge/search-test', data, { timeout: 30000 }),
  getTriageCacheStats: () => api.get('/admin/knowledge/cache/stats'),
  clearTriageCache: () => api.delete('/admin/knowledge/cache'),
}
