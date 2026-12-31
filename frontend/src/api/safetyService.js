import apiClient from './httpClient'

const safetyPath = '/api/v1/safety'
const targetPath = (targetUserId) => encodeURIComponent(targetUserId)
const privacyKeys = ['showOnlineStatus', 'showLastActiveTime', 'allowStrangerMatch', 'allowStrangerMessage', 'allowTeamInvite']

export const getPrivacySettings = () => apiClient.get(`${safetyPath}/privacy`)
export const updatePrivacySettings = (settings) => {
  if (!settings || privacyKeys.some(key => typeof settings[key] !== 'boolean')) {
    return Promise.reject(new Error('隐私设置的五个选项均须为布尔值'))
  }
  return apiClient.put(`${safetyPath}/privacy`, Object.fromEntries(privacyKeys.map(key => [key, settings[key]])))
}
export const getBlockedUsers = () => apiClient.get(`${safetyPath}/blocks`)
export const blockUser = ({ targetUserId, reason }) => apiClient.post(`${safetyPath}/blocks`, { targetUserId, reason })
export const unblockUser = (targetUserId) => apiClient.delete(`${safetyPath}/blocks/${targetPath(targetUserId)}`)
export const reportUser = ({ reportedUserId, reportType, description }) => apiClient.post(`${safetyPath}/reports`, { reportedUserId, reportType, description })
export const getUserRelationship = (targetUserId) => apiClient.get(`${safetyPath}/users/${targetPath(targetUserId)}/relationship`)
export const getSafetyRelationship = getUserRelationship
export const getAccountInfo = () => apiClient.get(`${safetyPath}/account`)
export const changeAccountPassword = ({ currentPassword, newPassword }) => apiClient.post(`${safetyPath}/account/password`, { currentPassword, newPassword })
export const deactivateAccount = ({ currentPassword, confirmation }) => apiClient.post(`${safetyPath}/account/deactivate`, { currentPassword, confirmation })
