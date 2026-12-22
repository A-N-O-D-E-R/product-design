import type { ReactNode } from 'react'
import { SidebarTrigger } from '@/components/ui/sidebar'

/** SAM's top bar: sidebar toggle, breadcrumb, optional actions on the right. */
export function TopBar({ trail, actions }: { trail: string[]; actions?: ReactNode }) {
  return (
    <header className="flex h-14 shrink-0 items-center gap-3 border-b px-4 text-sm">
      <SidebarTrigger />
      <p className="text-muted-foreground">
        {trail.map((part, i) => (
          <span key={i}>
            {i > 0 && <span className="mx-1.5">/</span>}
            <span className={i === trail.length - 1 ? 'font-medium text-foreground' : ''}>{part}</span>
          </span>
        ))}
      </p>
      <div className="ml-auto">{actions}</div>
    </header>
  )
}

export function Page({ title, description, children }: { title: string; description?: string; children?: ReactNode }) {
  return (
    <main className="mx-auto w-full max-w-3xl px-6 py-8">
      <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
      {description && <p className="mt-1 text-sm text-muted-foreground">{description}</p>}
      <div className="mt-6">{children}</div>
    </main>
  )
}
