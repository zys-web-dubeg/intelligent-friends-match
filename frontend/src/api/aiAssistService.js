import apiClient from './httpClient'

const generate = (path, data, signal) => apiClient.post(`/api/v1/ai${path}`, data, {
  signal,
  timeout: 90000,
})

export const getAiMatchReason = (targetUserId, matchType = 'friend', signal) =>
  generate(`/partners/${targetUserId}/reason`, { matchType }, signal)

export const generateIcebreaker = (targetUserId, matchType = 'friend', signal) =>
  generate(`/partners/${targetUserId}/icebreaker`, { matchType }, signal)

export const generatePersonalIntroduction = (profile, signal) => generate('/profile/introduction', {
  profile: profile ? {
    mbtiType: profile.mbtiType,
    tags: profile.tags,
    interests: profile.interests,
    preferences: profile.preferences,
    personalityTraits: profile.personalityTraits,
    communicationStyle: profile.communicationStyle,
  } : undefined,
}, signal)

export const summarizeTeamChat = (teamId, signal) => generate(`/teams/${teamId}/summary`, {}, signal)

export const generateTeamPlan = (teamId, goal, signal) => generate(`/teams/${teamId}/plan`, { goal }, signal)

export const getPendingAiActions = (memoryId, signal) => apiClient.get('/api/v1/partners/ai-actions', {
  params: { memoryId },
  signal,
})

export const confirmAiAction = (actionId, memoryId) => apiClient.post(`/api/v1/partners/ai-actions/${actionId}/confirm`, null, {
  params: { memoryId },
})

export const dismissAiAction = (actionId, memoryId) => apiClient.delete(`/api/v1/partners/ai-actions/${actionId}`, {
  params: { memoryId },
})
