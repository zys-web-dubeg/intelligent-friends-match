export const parseProfileTags = (value) => {
  if (Array.isArray(value)) {
    return [...new Set(value.filter(tag => typeof tag === 'string').map(tag => tag.trim()).filter(Boolean))]
  }
  if (typeof value !== 'string' || !value.trim()) return []
  try {
    const parsed = JSON.parse(value)
    if (Array.isArray(parsed)) return parseProfileTags(parsed)
    if (parsed === null) return []
  } catch {}
  return [...new Set(value.split(/[,，]/).map(tag => tag.trim()).filter(Boolean))]
}

const hasText = (value) => typeof value === 'string' && value.trim().length > 0

export const getProfileCompleteness = (profile, user) => {
  const values = { ...(profile || {}), username: user?.username }
  const groups = [
    { label: '基础画像', fields: [['username', '用户名'], ['avatar', '头像']] },
    { label: '性格信息', fields: [['mbtiType', 'MBTI'], ['personalityTraits', '性格特征']] },
    { label: '兴趣信息', fields: [['tags', '个人标签'], ['interests', '兴趣爱好']] },
    { label: '沟通信息', fields: [['communicationStyle', '沟通风格']] },
    { label: '交友偏好', fields: [['preferences', '偏好设置']] },
  ].map(group => {
    const fields = group.fields.map(([key, label]) => ({
      key,
      label,
      complete: key === 'tags' ? parseProfileTags(values[key]).length > 0 : hasText(values[key]),
    }))
    return { ...group, fields, completed: fields.filter(field => field.complete).length }
  })
  return {
    percentage: Math.round(groups.reduce((total, group) => total + group.completed / group.fields.length * 20, 0)),
    groups,
    missing: groups.flatMap(group => group.fields.filter(field => !field.complete).map(field => field.label)),
  }
}
