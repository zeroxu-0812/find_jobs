'use client'
import { ReactNode } from 'react'

export default function PageHeader({ icon, title, subtitle, actions }: {
  icon: ReactNode
  title: string
  subtitle?: string
  iconClass?: string
  accentBgClass?: string
  actions?: ReactNode
}) {
  return <header className="workspace-page-header">
    <div className="workspace-page-title"><span className="workspace-page-icon" aria-hidden="true">{icon}</span><div><h1>{title}</h1>{subtitle && <p>{subtitle}</p>}</div></div>
    {actions && <div className="workspace-page-actions">{actions}</div>}
  </header>
}
