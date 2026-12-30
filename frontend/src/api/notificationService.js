import apiClient from './httpClient'

export const getNotifications = (params = {}) => apiClient.get('/api/v1/notifications', { params })
export const getUnreadCount = () => apiClient.get('/api/v1/notifications/unread-count')
export const markNotificationRead = (id) => apiClient.put(`/api/v1/notifications/${id}/read`)
export const markAllNotificationsRead = () => apiClient.put('/api/v1/notifications/read-all')
