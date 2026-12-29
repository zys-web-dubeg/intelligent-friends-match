import { agents } from '@/config/agents'

export const getRecentAgents = (userId) => {
  if (!userId) return []
  try {
    const stored = JSON.parse(localStorage.getItem(`recent_agents_${userId}`) || '[]')
    if (!Array.isArray(stored)) return []
    return stored.filter(item => agents.some(agent => agent.id === item?.id) && Number.isFinite(item.visitedAt))
      .sort((first, second) => second.visitedAt - first.visitedAt).slice(0, 3)
      .map(item => ({ ...agents.find(agent => agent.id === item.id), visitedAt: item.visitedAt }))
  } catch {
    return []
  }
}

export const recordRecentAgent = (userId, agentId) => {
  if (!userId || !agents.some(agent => agent.id === agentId)) return
  try {
    const recent = getRecentAgents(userId).filter(agent => agent.id !== agentId)
      .map(agent => ({ id: agent.id, visitedAt: agent.visitedAt }))
    localStorage.setItem(`recent_agents_${userId}`, JSON.stringify([
      { id: agentId, visitedAt: Date.now() }, ...recent,
    ].slice(0, 3)))
  } catch {}
}
