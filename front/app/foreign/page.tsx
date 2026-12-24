'use client'

// 外资企业岗位：公开 ATS 渠道同步 -> 过滤 -> AI 匹配 -> cover letter -> 预填投递。
// 数据全部走后端 /api/foreign/**，见 docs/foreign-jobs.md。

import { useCallback, useEffect, useState } from 'react'
import { BiGlobe, BiRefresh, BiPlus, BiTrash, BiCopy, BiSend, BiBrain, BiStar, BiCheck } from 'react-icons/bi'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select } from '@/components/ui/select'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { Textarea } from '@/components/ui/textarea'
import PageHeader from '@/app/components/PageHeader'
import { apiUrl } from '@/lib/api'

interface Board {
  id: number
  provider: string
  boardToken: string
  companyName: string
  enabled: number
  lastSyncAt?: string
  lastError?: string
}

interface Job {
  id: number
  provider: string
  company: string
  title: string
  location: string
  department?: string
  jobUrl: string
  applyUrl: string
  description?: string
  postedAt?: string
  matchScore?: number
  matchReason?: string
  coverLetter?: string
  status: string
  applyError?: string
  appliedAt?: string
}

interface Profile {
  fullName?: string
  email?: string
  phone?: string
  linkedin?: string
  github?: string
  resumePath?: string
  location?: string
  workAuthorization?: string
  noticePeriod?: string
  salaryExpectation?: string
  summary?: string
}

interface ForeignConfig {
  includeKeywords?: string
  excludeKeywords?: string
  locations?: string
  autoSubmit?: number
}

interface SyncDetail {
  company: string
  provider: string
  success: boolean
  fetched: number
  added: number
  updated: number
  filtered: number
  error?: string
}

const STATUS_LABELS: Record<string, string> = {
  NEW: '新岗位',
  FILTERED: '已过滤',
  SHORTLISTED: '已收藏',
  APPLYING: '投递中',
  APPLIED: '已投递',
  FAILED: '投递失败',
  INTERVIEW: '面试中',
  REJECTED: '已拒绝',
}

const STATUS_STYLES: Record<string, string> = {
  NEW: 'bg-blue-100 text-blue-800',
  FILTERED: 'bg-gray-100 text-gray-500',
  SHORTLISTED: 'bg-amber-100 text-amber-800',
  APPLYING: 'bg-purple-100 text-purple-800',
  APPLIED: 'bg-green-100 text-green-800',
  FAILED: 'bg-red-100 text-red-800',
  INTERVIEW: 'bg-teal-100 text-teal-800',
  REJECTED: 'bg-gray-200 text-gray-600',
}

// 与后端 ForeignJobService.TRANSITIONS 对齐，只展示允许的流转按钮
const TRANSITIONS: Record<string, string[]> = {
  NEW: ['SHORTLISTED', 'REJECTED', 'FILTERED'],
  FILTERED: ['NEW', 'SHORTLISTED'],
  SHORTLISTED: ['NEW', 'REJECTED'],
  APPLYING: ['APPLIED', 'FAILED', 'SHORTLISTED'],
  APPLIED: ['INTERVIEW', 'REJECTED'],
  FAILED: ['SHORTLISTED', 'REJECTED'],
  INTERVIEW: ['REJECTED'],
  REJECTED: ['NEW', 'SHORTLISTED'],
}

async function api<T>(path: string, options?: RequestInit): Promise<T> {
  const response = await fetch(apiUrl(path), {
    headers: { 'Content-Type': 'application/json' },
    ...options,
  })
  const body = await response.json().catch(() => ({}))
  if (!response.ok || body.success === false) {
    throw new Error(body.message || `请求失败（HTTP ${response.status}）`)
  }
  return body.data as T
}

export default function ForeignPage() {
  const [notice, setNotice] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')

  const [boards, setBoards] = useState<Board[]>([])
  const [newBoard, setNewBoard] = useState({ provider: 'greenhouse', boardToken: '', companyName: '' })
  const [syncDetails, setSyncDetails] = useState<SyncDetail[]>([])

  const [jobs, setJobs] = useState<Job[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [statusFilter, setStatusFilter] = useState('NEW')
  const [companyFilter, setCompanyFilter] = useState('')
  const [keyword, setKeyword] = useState('')
  const [stats, setStats] = useState<Record<string, number>>({})
  const [selected, setSelected] = useState<Job | null>(null)

  const [profile, setProfile] = useState<Profile>({})
  const [config, setConfig] = useState<ForeignConfig>({})

  const pageSize = 20

  const loadBoards = useCallback(async () => {
    setBoards(await api<Board[]>('/api/foreign/boards'))
  }, [])

  const loadJobs = useCallback(async () => {
    const params = new URLSearchParams({ page: String(page), size: String(pageSize) })
    if (statusFilter) params.set('status', statusFilter)
    if (companyFilter) params.set('company', companyFilter)
    if (keyword) params.set('keyword', keyword)
    const data = await api<{ total: number; items: Job[] }>(`/api/foreign/jobs?${params}`)
    setJobs(data.items)
    setTotal(data.total)
    setStats(await api<Record<string, number>>('/api/foreign/jobs/stats'))
  }, [page, statusFilter, companyFilter, keyword])

  const loadProfileAndConfig = useCallback(async () => {
    setProfile(await api<Profile>('/api/foreign/profile'))
    setConfig(await api<ForeignConfig>('/api/foreign/config'))
  }, [])

  useEffect(() => {
    loadBoards().catch((e) => setError(e.message))
    loadProfileAndConfig().catch((e) => setError(e.message))
  }, [loadBoards, loadProfileAndConfig])

  useEffect(() => {
    loadJobs().catch((e) => setError(e.message))
  }, [loadJobs])

  async function run(label: string, action: () => Promise<void>) {
    setBusy(label)
    setError('')
    try {
      await action()
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e))
    } finally {
      setBusy('')
    }
  }

  const sync = (boardId?: number) =>
    run('sync', async () => {
      setNotice('正在同步渠道，岗位多的公司可能需要一两分钟…')
      const result = await api<{ fetched: number; added: number; updated: number; filtered: number; details: SyncDetail[] }>(
        `/api/foreign/sync${boardId ? `?boardId=${boardId}` : ''}`,
        { method: 'POST' },
      )
      setSyncDetails(result.details)
      setNotice(`同步完成：拉取 ${result.fetched} 个岗位，新增 ${result.added}，更新 ${result.updated}，过滤 ${result.filtered}`)
      await loadBoards()
      await loadJobs()
    })

  const openJob = (id: number) =>
    run('detail', async () => {
      setSelected(await api<Job>(`/api/foreign/jobs/${id}`))
    })

  const transition = (job: Job, status: string) =>
    run('status', async () => {
      const updated = await api<Job>(`/api/foreign/jobs/${job.id}/status`, {
        method: 'PATCH',
        body: JSON.stringify({ status }),
      })
      setNotice(`「${job.title}」已标记为${STATUS_LABELS[status]}`)
      if (selected?.id === job.id) setSelected({ ...selected, ...updated })
      await loadJobs()
    })

  const match = (job: Job) =>
    run('match', async () => {
      const updated = await api<Job>(`/api/foreign/jobs/${job.id}/match`, { method: 'POST' })
      setSelected(updated)
      setNotice(`AI 匹配完成：${updated.matchScore} 分`)
      await loadJobs()
    })

  const coverLetter = (job: Job) =>
    run('cover', async () => {
      const updated = await api<Job>(`/api/foreign/jobs/${job.id}/cover-letter`, { method: 'POST' })
      setSelected(updated)
      setNotice('Cover letter 已生成并保存，可复制到申请表单')
    })

  const apply = (job: Job) =>
    run('apply', async () => {
      const response = await fetch(apiUrl(`/api/foreign/jobs/${job.id}/apply`), { method: 'POST' })
      const body = await response.json().catch(() => ({}))
      if (!response.ok) throw new Error(body.message || `投递请求失败（HTTP ${response.status}）`)
      const data = body.data || {}
      const warnings = (data.warnings || []).join('；')
      setNotice(`${body.message}${warnings ? `（${warnings}）` : ''}`)
      setSelected(await api<Job>(`/api/foreign/jobs/${job.id}`))
      await loadJobs()
    })

  const copyText = async (text: string) => {
    await navigator.clipboard.writeText(text)
    setNotice('已复制到剪贴板')
  }

  return (
    <div>
      <PageHeader
        icon={<BiGlobe size={26} />}
        title="外资企业岗位"
        subtitle="Greenhouse / Lever / Ashby 公开渠道同步，AI 匹配与 cover letter，预填后人工确认提交"
        actions={
          <Button onClick={() => sync()} disabled={busy === 'sync'}>
            <BiRefresh /> {busy === 'sync' ? '同步中…' : '同步全部渠道'}
          </Button>
        }
      />

      {error && <div className="mb-4 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
      {notice && <div className="mb-4 rounded-lg bg-green-50 px-4 py-3 text-sm text-green-800">{notice}</div>}

      <div className="mb-4 flex flex-wrap gap-2 text-xs">
        {Object.entries(STATUS_LABELS).map(([status, label]) => (
          <button
            key={status}
            onClick={() => { setStatusFilter(status); setPage(1) }}
            className={`rounded-full px-3 py-1 ${STATUS_STYLES[status]} ${statusFilter === status ? 'ring-2 ring-offset-1 ring-gray-400' : ''}`}
          >
            {label} {stats[status] ?? 0}
          </button>
        ))}
        <button
          onClick={() => { setStatusFilter(''); setPage(1) }}
          className={`rounded-full bg-gray-100 px-3 py-1 text-gray-700 ${statusFilter === '' ? 'ring-2 ring-offset-1 ring-gray-400' : ''}`}
        >
          全部
        </button>
      </div>

      <Tabs defaultValue="jobs">
        <TabsList>
          <TabsTrigger value="jobs">岗位列表</TabsTrigger>
          <TabsTrigger value="boards">渠道管理</TabsTrigger>
          <TabsTrigger value="profile">申请人档案与过滤配置</TabsTrigger>
        </TabsList>

        <TabsContent value="jobs">
          <Card>
            <CardHeader>
              <CardTitle>岗位（共 {total} 个）</CardTitle>
              <CardDescription>按 AI 匹配分排序；点标题看详情、生成 cover letter 并投递</CardDescription>
            </CardHeader>
            <CardContent>
              <div className="mb-4 flex flex-wrap gap-3">
                <Input placeholder="公司名" value={companyFilter}
                  onChange={(e) => { setCompanyFilter(e.target.value); setPage(1) }} className="w-44" />
                <Input placeholder="关键词（标题/描述/地点）" value={keyword}
                  onChange={(e) => { setKeyword(e.target.value); setPage(1) }} className="w-64" />
              </div>
              <div className="space-y-2">
                {jobs.map((job) => (
                  <div key={job.id} className="flex flex-wrap items-center gap-3 rounded-lg border px-4 py-3">
                    <div className="min-w-0 flex-1">
                      <button className="text-left font-medium hover:underline" onClick={() => openJob(job.id)}>
                        {job.title}
                      </button>
                      <div className="text-xs text-gray-500">
                        {job.company} · {job.location}{job.department ? ` · ${job.department}` : ''} · {job.provider}
                      </div>
                      {job.matchReason && <div className="mt-1 text-xs text-gray-600">{job.matchReason}</div>}
                      {job.applyError && <div className="mt-1 text-xs text-red-600">{job.applyError}</div>}
                    </div>
                    {job.matchScore != null && (
                      <span className="rounded-full bg-emerald-100 px-2 py-1 text-xs font-semibold text-emerald-800">
                        匹配 {job.matchScore}
                      </span>
                    )}
                    <span className={`rounded-full px-2 py-1 text-xs ${STATUS_STYLES[job.status]}`}>
                      {STATUS_LABELS[job.status] || job.status}
                    </span>
                    <Button variant="outline" size="sm" onClick={() => transition(job, 'SHORTLISTED')}
                      disabled={job.status === 'SHORTLISTED'}>
                      <BiStar /> 收藏
                    </Button>
                  </div>
                ))}
                {jobs.length === 0 && (
                  <p className="py-8 text-center text-sm text-gray-500">
                    暂无岗位。先在右上角同步渠道，或检查「申请人档案与过滤配置」里的地点/关键词是否太严。
                  </p>
                )}
              </div>
              <div className="mt-4 flex items-center gap-3 text-sm">
                <Button variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage(page - 1)}>上一页</Button>
                <span>第 {page} 页</span>
                <Button variant="outline" size="sm" disabled={page * pageSize >= total}
                  onClick={() => setPage(page + 1)}>下一页</Button>
              </div>
            </CardContent>
          </Card>

          {selected && (
            <Card className="mt-4">
              <CardHeader>
                <CardTitle>{selected.title}</CardTitle>
                <CardDescription>
                  {selected.company} · {selected.location} · {selected.provider}
                  {selected.postedAt ? ` · 发布于 ${selected.postedAt.slice(0, 10)}` : ''}
                </CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                <div className="flex flex-wrap gap-2">
                  <span className={`rounded-full px-2 py-1 text-xs ${STATUS_STYLES[selected.status]}`}>
                    {STATUS_LABELS[selected.status] || selected.status}
                  </span>
                  {selected.matchScore != null && (
                    <span className="rounded-full bg-emerald-100 px-2 py-1 text-xs text-emerald-800">
                      AI 匹配 {selected.matchScore} 分
                    </span>
                  )}
                  <a className="text-sm text-blue-600 underline" href={selected.jobUrl} target="_blank" rel="noreferrer">
                    查看原岗位
                  </a>
                  <a className="text-sm text-blue-600 underline" href={selected.applyUrl} target="_blank" rel="noreferrer">
                    打开申请页（手动投递）
                  </a>
                </div>
                {selected.matchReason && <p className="text-sm text-gray-700">匹配理由：{selected.matchReason}</p>}
                {selected.applyError && <p className="text-sm text-red-600">投递失败原因：{selected.applyError}</p>}

                <div className="flex flex-wrap gap-2">
                  <Button size="sm" variant="outline" onClick={() => match(selected)} disabled={busy === 'match'}>
                    <BiBrain /> {busy === 'match' ? '打分中…' : 'AI 匹配打分'}
                  </Button>
                  <Button size="sm" variant="outline" onClick={() => coverLetter(selected)} disabled={busy === 'cover'}>
                    <BiCopy /> {busy === 'cover' ? '生成中…' : '生成 Cover Letter'}
                  </Button>
                  <Button size="sm" onClick={() => apply(selected)} disabled={busy === 'apply'}>
                    <BiSend /> {busy === 'apply' ? '打开申请页预填中…' : '投递（预填表单）'}
                  </Button>
                  {(TRANSITIONS[selected.status] || []).map((status) => (
                    <Button key={status} size="sm" variant="ghost" onClick={() => transition(selected, status)}>
                      <BiCheck /> 标为{STATUS_LABELS[status]}
                    </Button>
                  ))}
                </div>
                <p className="text-xs text-gray-500">
                  默认不自动提交：点投递会在浏览器打开申请页并预填档案，停在提交前，
                  你检查（验证码/自定义问题需手动完成）后手动提交，再回来标为已投递。
                </p>

                {selected.coverLetter && (
                  <div>
                    <div className="mb-2 flex items-center justify-between">
                      <Label>Cover Letter</Label>
                      <Button size="sm" variant="outline" onClick={() => copyText(selected.coverLetter!)}>
                        <BiCopy /> 复制
                      </Button>
                    </div>
                    <Textarea readOnly rows={10} value={selected.coverLetter} />
                  </div>
                )}
                <div>
                  <Label>岗位描述</Label>
                  <pre className="mt-2 max-h-96 overflow-auto whitespace-pre-wrap rounded-lg bg-gray-50 p-4 text-sm">
                    {selected.description || '（无描述）'}
                  </pre>
                </div>
              </CardContent>
            </Card>
          )}
        </TabsContent>

        <TabsContent value="boards">
          <Card>
            <CardHeader>
              <CardTitle>渠道（公司招聘页）</CardTitle>
              <CardDescription>
                公开 ATS 接口，无需登录。新增公司时填它在 Greenhouse/Lever/Ashby 上的 board token
                （招聘页 URL 里公司名那一段），详见 docs/foreign-jobs.md
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-4">
              <div className="flex flex-wrap items-end gap-3">
                <div>
                  <Label>平台</Label>
                  <Select value={newBoard.provider}
                    onChange={(e) => setNewBoard({ ...newBoard, provider: e.target.value })}>
                    <option value="greenhouse">Greenhouse</option>
                    <option value="lever">Lever</option>
                    <option value="ashby">Ashby</option>
                  </Select>
                </div>
                <div>
                  <Label>Board token</Label>
                  <Input placeholder="如 stripe" value={newBoard.boardToken}
                    onChange={(e) => setNewBoard({ ...newBoard, boardToken: e.target.value })} />
                </div>
                <div>
                  <Label>公司名</Label>
                  <Input placeholder="如 Stripe" value={newBoard.companyName}
                    onChange={(e) => setNewBoard({ ...newBoard, companyName: e.target.value })} />
                </div>
                <Button onClick={() => run('add-board', async () => {
                  await api('/api/foreign/boards', { method: 'POST', body: JSON.stringify(newBoard) })
                  setNewBoard({ provider: 'greenhouse', boardToken: '', companyName: '' })
                  setNotice('渠道已添加，点同步即可拉取岗位')
                  await loadBoards()
                })}>
                  <BiPlus /> 添加渠道
                </Button>
              </div>

              <div className="space-y-2">
                {boards.map((board) => (
                  <div key={board.id} className="flex flex-wrap items-center gap-3 rounded-lg border px-4 py-3">
                    <div className="flex-1">
                      <div className="font-medium">{board.companyName}
                        <span className="ml-2 text-xs text-gray-500">{board.provider}/{board.boardToken}</span>
                      </div>
                      <div className="text-xs text-gray-500">
                        {board.lastSyncAt ? `上次同步 ${board.lastSyncAt.replace('T', ' ').slice(0, 16)}` : '尚未同步'}
                        {board.lastError && <span className="text-red-600"> · 失败：{board.lastError}</span>}
                      </div>
                    </div>
                    <Button size="sm" variant="outline" onClick={() => sync(board.id)} disabled={busy === 'sync'}>
                      同步此渠道
                    </Button>
                    <Button size="sm" variant="outline" onClick={() => run('toggle', async () => {
                      await api(`/api/foreign/boards/${board.id}`, {
                        method: 'PUT',
                        body: JSON.stringify({ enabled: board.enabled ? 0 : 1 }),
                      })
                      await loadBoards()
                    })}>
                      {board.enabled ? '停用' : '启用'}
                    </Button>
                    <Button size="sm" variant="ghost" onClick={() => run('delete', async () => {
                      await api(`/api/foreign/boards/${board.id}`, { method: 'DELETE' })
                      await loadBoards()
                    })}>
                      <BiTrash />
                    </Button>
                  </div>
                ))}
              </div>

              {syncDetails.length > 0 && (
                <div className="rounded-lg bg-gray-50 p-4 text-sm">
                  <div className="mb-2 font-medium">最近一次同步结果</div>
                  {syncDetails.map((detail, index) => (
                    <div key={index}>
                      {detail.company}（{detail.provider}）：
                      {detail.success
                        ? `拉取 ${detail.fetched}，新增 ${detail.added}，更新 ${detail.updated}，过滤 ${detail.filtered}`
                        : <span className="text-red-600">失败：{detail.error}</span>}
                    </div>
                  ))}
                </div>
              )}
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="profile">
          <div className="grid gap-4 lg:grid-cols-2">
            <Card>
              <CardHeader>
                <CardTitle>申请人档案</CardTitle>
                <CardDescription>投递预填和 AI 匹配/cover letter 都读这里；只保存在本机数据库</CardDescription>
              </CardHeader>
              <CardContent className="space-y-3">
                {([
                  ['fullName', '姓名（英文，如 San Zhang）'],
                  ['email', '邮箱'],
                  ['phone', '电话（含国家码）'],
                  ['linkedin', 'LinkedIn 链接'],
                  ['github', 'GitHub 链接'],
                  ['resumePath', '简历文件绝对路径（投递时自动上传）'],
                  ['location', '当前所在地（如 Shanghai, China）'],
                  ['workAuthorization', '工作许可（如 Authorized to work in China）'],
                  ['noticePeriod', '到岗时间（如 1 month）'],
                  ['salaryExpectation', '薪资期望'],
                ] as [keyof Profile, string][]).map(([field, label]) => (
                  <div key={field}>
                    <Label>{label}</Label>
                    <Input value={profile[field] || ''}
                      onChange={(e) => setProfile({ ...profile, [field]: e.target.value })} />
                  </div>
                ))}
                <div>
                  <Label>个人摘要（建议英文，AI 打分和写 cover letter 的依据）</Label>
                  <Textarea rows={6} value={profile.summary || ''}
                    placeholder="e.g. Backend engineer with 5 years of Java/Spring experience…"
                    onChange={(e) => setProfile({ ...profile, summary: e.target.value })} />
                </div>
                <Button onClick={() => run('profile', async () => {
                  setProfile(await api<Profile>('/api/foreign/profile', {
                    method: 'PUT', body: JSON.stringify(profile),
                  }))
                  setNotice('申请人档案已保存')
                })}>保存档案</Button>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle>过滤与投递配置</CardTitle>
                <CardDescription>同步时按这里过滤；改完重新同步即可重判新岗位/已过滤岗位</CardDescription>
              </CardHeader>
              <CardContent className="space-y-3">
                <div>
                  <Label>地点白名单（逗号分隔，岗位地点包含任一即通过；留空不过滤）</Label>
                  <Textarea rows={3} value={config.locations || ''}
                    onChange={(e) => setConfig({ ...config, locations: e.target.value })} />
                </div>
                <div>
                  <Label>必须包含的关键词（逗号分隔，标题/描述命中任一；留空不过滤）</Label>
                  <Input value={config.includeKeywords || ''} placeholder="如 java, backend, engineer"
                    onChange={(e) => setConfig({ ...config, includeKeywords: e.target.value })} />
                </div>
                <div>
                  <Label>排除关键词（逗号分隔，命中任一即过滤）</Label>
                  <Input value={config.excludeKeywords || ''} placeholder="如 intern, sales"
                    onChange={(e) => setConfig({ ...config, excludeKeywords: e.target.value })} />
                </div>
                <label className="flex items-start gap-2 text-sm">
                  <input type="checkbox" className="mt-1" checked={config.autoSubmit === 1}
                    onChange={(e) => setConfig({ ...config, autoSubmit: e.target.checked ? 1 : 0 })} />
                  <span>
                    自动提交（危险，默认关闭）
                    <span className="block text-xs text-gray-500">
                      开启后点投递会直接点击提交，点错无法撤回；验证码和自定义问题仍可能导致失败。
                      建议保持关闭，预填后人工确认提交。
                    </span>
                  </span>
                </label>
                <Button onClick={() => run('config', async () => {
                  setConfig(await api<ForeignConfig>('/api/foreign/config', {
                    method: 'PUT', body: JSON.stringify(config),
                  }))
                  setNotice('配置已保存，重新同步后生效')
                })}>保存配置</Button>
              </CardContent>
            </Card>
          </div>
        </TabsContent>
      </Tabs>
    </div>
  )
}
