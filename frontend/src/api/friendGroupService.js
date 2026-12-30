import apiClient from './httpClient'

export const getFriendGroups = () => apiClient.get('/api/v1/friend-groups')
export const createFriendGroup = (name) => apiClient.post('/api/v1/friend-groups', { name })
export const renameFriendGroup = (id, name) => apiClient.put(`/api/v1/friend-groups/${id}`, { name })
export const deleteFriendGroup = (id) => apiClient.delete(`/api/v1/friend-groups/${id}`)
export const getRelationGroupIds = (relationId) => apiClient.get(`/api/v1/friend-groups/relation/${relationId}`)
export const setRelationGroups = (relationId, groupIds) => apiClient.put(`/api/v1/friend-groups/relation/${relationId}`, { groupIds })
export const getGroupRelationIds = (id) => apiClient.get(`/api/v1/friend-groups/${id}/relations`)
