'use client'
import { ReactNode } from 'react'
import { usePathname } from 'next/navigation'

export default function ContentArea({ children }: { children: ReactNode }) {
  const pathname = usePathname()
  const section = pathname.startsWith('/boss') ? 'BOSS 直聘' : pathname === '/ai-config' ? 'AI 配置' : '连接设置'
  return <main className="workspace-main">
    <div className="workspace-topbar"><span>个人工作空间 <span aria-hidden="true"> / </span> <strong>{section}</strong></span><span className="workspace-local">LOCAL WORKSPACE</span></div>
    <div className="workspace-content">{children}</div>
  </main>
}
