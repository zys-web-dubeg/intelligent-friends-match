export const reportTypes = [
  { value: 'profile', label: '资料不当' },
  { value: 'harassment', label: '骚扰消息' },
  { value: 'false_info', label: '虚假信息' },
  { value: 'advertising', label: '广告营销' },
  { value: 'other', label: '其他' },
]

export const normalizeSafetyUserId = (value) => {
  if (typeof value !== 'number' && typeof value !== 'string') return null
  if (!/^[1-9]\d*$/.test(String(value).trim())) return null
  const userId = Number(value)
  return Number.isSafeInteger(userId) && userId > 0 ? userId : null
}

export const safetyTime = (value) => {
  if (!value) return '暂无记录'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '时间暂不可用' : date.toLocaleString('zh-CN')
}

export const isSafetyRelationship = (relationship) => ['blockedByMe', 'interactionAllowed', 'canMatch', 'canTeamInvite', 'targetActive'].every(key => typeof relationship?.[key] === 'boolean')
