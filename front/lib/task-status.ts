export interface TaskStatus {
  isRunning: boolean
  isLoggedIn?: boolean
  phase?: string
  message?: string
  messageType?: string
  lastProgressAt?: number
  current?: number
  total?: number
  runningSeconds?: number
  idleSeconds?: number
}

export function describeTaskStatus(status: TaskStatus) {
  const titles: Record<string, string> = {
    idle: '等待开始', running: '任务进行中', stopping: '正在停止',
    completed: '本轮已结束', failed: '任务失败', cancelled: '任务已取消',
  }
  const phase = status.phase || (status.isRunning ? 'running' : 'idle')
  const seconds = Math.max(0, Math.floor(status.idleSeconds || 0))
  return {
    title: titles[phase] || '任务状态',
    message: status.message || (status.isRunning ? '等待后台进度更新' : '尚无任务记录'),
    notice: status.isRunning && seconds >= 45
      ? `已 ${seconds} 秒没有新的进度，尚不能判断为筛选结束。可能仍在等待网页或 AI 响应，请结合当前步骤查看。`
      : '',
  }
}
