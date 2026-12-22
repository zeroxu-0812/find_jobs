import test from 'node:test'
import assert from 'node:assert/strict'
import { describeTaskStatus } from '../lib/task-status.ts'

test('failed task preserves error cause', () => {
  const view = describeTaskStatus({ isRunning: false, phase: 'failed', message: '提示词格式错误', idleSeconds: 0 })
  assert.equal(view.title, '任务失败')
  assert.equal(view.message, '提示词格式错误')
})
test('long silence is uncertainty instead of claiming filters exhausted', () => {
  const view = describeTaskStatus({ isRunning: true, phase: 'running', message: '等待 AI 响应', idleSeconds: 65 })
  assert.match(view.notice, /65/)
  assert.match(view.notice, /尚不能判断/)
})
test('stop remains running until actual completion', () => {
  const view = describeTaskStatus({ isRunning: true, phase: 'stopping', message: '等待当前操作结束' })
  assert.equal(view.title, '正在停止')
})
test('completed task uses server summary', () => {
  const view = describeTaskStatus({ isRunning: false, phase: 'completed', message: '本轮结束，共发起0个聊天' })
  assert.equal(view.title, '本轮已结束')
  assert.equal(view.message, '本轮结束，共发起0个聊天')
})
