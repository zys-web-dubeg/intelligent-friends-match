export const notificationRoute = (notification) => {
  if (notification.targetType === 'team') {
    return { name: 'TeamDetail', params: { id: notification.targetId } }
  }
  if (notification.targetType === 'match_request') {
    return { name: 'PartnerMatching', query: { tab: notification.type === 'MATCH_REJECTED' ? 'sent' : 'received' } }
  }
  if (notification.targetType === 'partner') {
    return { name: 'UserProfileDetail', params: { userId: notification.targetId } }
  }
  return { name: 'NotificationCenter' }
}

export const notificationTypeLabel = (type) => ({
  MATCH_REQUEST: '匹配邀请',
  MATCH_ACCEPTED: '邀请已接受',
  MATCH_REJECTED: '邀请已拒绝',
  MATCH_CANCELLED: '邀请已取消',
  PARTNER_CREATED: '新的伙伴',
  PARTNER_REMOVED: '关系变更',
  TEAM_JOINED: '队伍动态',
  TEAM_ACTIVITY: '队伍活动',
})[type] || '系统通知'

export const notificationTime = (time) => {
  if (!time) return ''
  const date = new Date(time)
  if (Number.isNaN(date.getTime())) return String(time)
  return date.toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}
