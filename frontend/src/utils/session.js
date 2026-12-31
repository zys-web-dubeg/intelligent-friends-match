const sessionCleanups = new Set()

export const registerSessionCleanup = (cleanup) => {
  sessionCleanups.add(cleanup)
  return () => sessionCleanups.delete(cleanup)
}

export const runSessionCleanup = () => {
  for (const cleanup of [...sessionCleanups]) {
    try { cleanup() }
    catch (failure) { console.warn('清理登录会话资源失败', failure) }
  }
}
