import apiClient from './httpClient'

const teamPath = (teamId) => `/api/v1/teams/${encodeURIComponent(teamId)}`
const resourcePath = (teamId, resource, resourceId) => `${teamPath(teamId)}/${resource}/${encodeURIComponent(resourceId)}`

const announcementBody = ({ title, content, pinned }) => ({ title, content, pinned })
const taskBody = ({ title, description, assigneeId, dueTime }) => ({ title, description, assigneeId, dueTime })
const activityBody = ({ title, description, startTime, location, maxParticipants }) => ({
  title,
  description,
  startTime,
  location,
  maxParticipants,
})

export const getTeamAnnouncements = (teamId) => apiClient.get(`${teamPath(teamId)}/announcements`)
export const createTeamAnnouncement = (teamId, announcement) => apiClient.post(`${teamPath(teamId)}/announcements`, announcementBody(announcement))
export const updateTeamAnnouncement = (teamId, announcementId, announcement) => apiClient.put(resourcePath(teamId, 'announcements', announcementId), announcementBody(announcement))
export const deleteTeamAnnouncement = (teamId, announcementId) => apiClient.delete(resourcePath(teamId, 'announcements', announcementId))

export const getTeamTasks = (teamId, status) => apiClient.get(`${teamPath(teamId)}/tasks`, status ? { params: { status } } : undefined)
export const createTeamTask = (teamId, task) => apiClient.post(`${teamPath(teamId)}/tasks`, taskBody(task))
export const updateTeamTask = (teamId, taskId, task) => apiClient.put(resourcePath(teamId, 'tasks', taskId), taskBody(task))
export const updateTeamTaskStatus = (teamId, taskId, status) => apiClient.patch(`${resourcePath(teamId, 'tasks', taskId)}/status`, { status })
export const deleteTeamTask = (teamId, taskId) => apiClient.delete(resourcePath(teamId, 'tasks', taskId))

export const getTeamActivities = (teamId) => apiClient.get(`${teamPath(teamId)}/activities`)
export const createTeamActivity = (teamId, activity) => apiClient.post(`${teamPath(teamId)}/activities`, activityBody(activity))
export const getTeamActivityDetail = (teamId, activityId) => apiClient.get(resourcePath(teamId, 'activities', activityId))
export const joinTeamActivity = (teamId, activityId) => apiClient.post(`${resourcePath(teamId, 'activities', activityId)}/join`)
export const leaveTeamActivity = (teamId, activityId) => apiClient.delete(`${resourcePath(teamId, 'activities', activityId)}/join`)
export const cancelTeamActivity = (teamId, activityId) => apiClient.post(`${resourcePath(teamId, 'activities', activityId)}/cancel`)
