'use client'

import Link from 'next/link'
import { usePathname } from 'next/navigation'
import { useEffect, useState } from 'react'
import { BiBriefcase, BiBrain, BiCog, BiBarChart, BiMoon, BiSun, BiGlobe } from 'react-icons/bi'
import { useTheme } from 'next-themes'
import { API_BASE } from '@/lib/api'

const navigation = [
  { href: '/boss', label: '投递工作台', caption: '筛选条件与任务控制', icon: BiBriefcase },
  { href: '/boss/analysis', label: '投递记录', caption: '查看岗位与处理结果', icon: BiBarChart },
  { href: '/foreign', label: '外资企业岗位', caption: 'ATS 渠道同步与投递', icon: BiGlobe },
  { href: '/ai-config', label: '个人资料与 AI', caption: '技能介绍与匹配规则', icon: BiBrain },
  { href: '/env-config', label: '连接设置', caption: '模型接口与通知服务', icon: BiCog },
]

export default function Sidebar() {
  const pathname = usePathname()
  const { resolvedTheme, setTheme } = useTheme()
  const [mounted, setMounted] = useState(false)
  const [connected, setConnected] = useState<boolean | null>(null)
  useEffect(() => {
    setMounted(true)
    let disposed = false
    const check = async () => {
      try {
        const response = await fetch(`${API_BASE}/actuator/health`, { signal: AbortSignal.timeout(4000) })
        const data = await response.json()
        if (!disposed) setConnected(response.ok && data.status === 'UP')
      } catch { if (!disposed) setConnected(false) }
    }
    void check()
    const timer = setInterval(check, 30000)
    return () => { disposed = true; clearInterval(timer) }
  }, [])
  return (
    <aside className="workspace-sidebar">
      <Link href="/boss" className="workspace-brand" aria-label="Find Jobs 首页">
        <span className="workspace-mark">f.</span>
        <span><strong>Find Jobs</strong><small>个人求职工作台</small></span>
      </Link>
      <div className="workspace-section-label">WORKSPACE</div>
      <nav aria-label="主要导航">
        {navigation.map(({ href, label, caption, icon: Icon }) => (
          <Link key={href} href={href} aria-current={pathname === href ? 'page' : undefined} className={`workspace-nav ${pathname === href ? 'is-active' : ''}`}>
            <Icon aria-hidden="true" />
            <span><strong>{label}</strong><small>{caption}</small></span>
          </Link>
        ))}
      </nav>
      <div className="workspace-sidebar-footer">
        <div className="workspace-service"><span className={`workspace-dot ${connected ? 'online' : ''}`} /><span>{connected === null ? '正在连接本地服务' : connected ? '本地服务已连接' : '本地服务未连接'}</span></div>
        <p>专注 Boss 直聘 · 数据保存在本机</p>
        {mounted && <button className="workspace-theme" onClick={() => setTheme(resolvedTheme === 'dark' ? 'light' : 'dark')}>
          {resolvedTheme === 'dark' ? <BiSun /> : <BiMoon />}<span>{resolvedTheme === 'dark' ? '浅色外观' : '深色外观'}</span>
        </button>}
      </div>
    </aside>
  )
}
