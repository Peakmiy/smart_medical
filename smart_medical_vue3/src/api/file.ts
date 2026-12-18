import api from './index'

export const fileApi = {
  uploadAvatar: (file: File) => {
    const formData = new FormData()
    formData.append('file', file)
    return api.post<{ url: string }>('/files/avatar', formData)
  },
  uploadConsultationImage: (file: File) => {
    const formData = new FormData()
    formData.append('file', file)
    return api.post<{ url: string }>('/files/consultation-image', formData)
  }
}
