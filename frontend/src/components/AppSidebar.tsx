import { Link, useLocation } from '@tanstack/react-router'
import { useQuery } from '@tanstack/react-query'
import { FolderKanban, KeyRound, LogOut, ScanSearch, Settings, House } from 'lucide-react'
import {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarMenu,
  SidebarMenuButton,
  SidebarMenuItem,
} from '@/components/ui/sidebar'
import { meQuery } from '@/lib/me'
import { canSignOut, signOut } from '@/lib/auth'

type Item = { title: string; url: string; icon: typeof House }
const SECTIONS: { label: string; items: Item[]; admin?: boolean }[] = [
  { label: 'PROJETS', items: [{ title: 'Projets', url: '/projets', icon: FolderKanban }] },
  { label: 'REVUE DE SPECS', items: [{ title: 'Analyses', url: '/analyses', icon: ScanSearch }] },
  { label: 'ADMINISTRATION', admin: true, items: [{ title: 'Administration', url: '/admin', icon: Settings }] },
]

/** SAM's shell (light shadcn sidebar, groups in capitals) with the cyan primary. */
export function AppSidebar({ onTokens }: { onTokens: () => void }) {
  const { data: me } = useQuery(meQuery)
  const { pathname } = useLocation()
  const tokensOk = me?.tokens.every((t) => t.present && t.valid)
  const initials = (me?.name ?? '?').split(/\s+/).map((w) => w[0]).slice(0, 2).join('').toUpperCase()

  return (
    <Sidebar>
      <SidebarHeader className="h-14 flex-row items-center gap-2 border-b px-4">
        <Link to="/" className="flex items-center gap-2">
          <span className="grid size-7 place-items-center rounded-lg bg-primary text-sm font-bold text-primary-foreground">D</span>
          <span className="font-semibold">Designer</span>
        </Link>
      </SidebarHeader>
      <SidebarContent className="pt-2">
        <SidebarGroup>
          <SidebarMenu>
            <SidebarMenuItem>
              <SidebarMenuButton isActive={pathname === '/'} render={<Link to="/"><House /><span>Accueil</span></Link>} />
            </SidebarMenuItem>
          </SidebarMenu>
        </SidebarGroup>
        {SECTIONS.filter((s) => !s.admin || me?.admin).map((section) => (
          <SidebarGroup key={section.label}>
            <SidebarGroupLabel className="text-[11px] tracking-wide">{section.label}</SidebarGroupLabel>
            <SidebarGroupContent>
              <SidebarMenu>
                {section.items.map((item) => (
                  <SidebarMenuItem key={item.url}>
                    <SidebarMenuButton
                      isActive={pathname === item.url || pathname.startsWith(item.url + '/')}
                      render={<Link to={item.url}><item.icon /><span>{item.title}</span></Link>}
                    />
                  </SidebarMenuItem>
                ))}
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>
        ))}
      </SidebarContent>
      <SidebarFooter className="border-t">
        <div className="flex items-center gap-2 p-1">
          <span className="grid size-8 shrink-0 place-items-center rounded-full bg-primary/15 text-xs font-semibold text-primary">{initials}</span>
          <div className="min-w-0 flex-1 text-xs leading-tight">
            <p className="truncate font-medium">{me?.name}</p>
            <button type="button" onClick={onTokens} className="flex items-center gap-1 text-muted-foreground hover:text-foreground">
              <KeyRound className="size-3" />
              {tokensOk ? 'Jetons Jira et Confluence' : <span className="text-amber-700">Jetons à renseigner</span>}
            </button>
          </div>
          {canSignOut() && (
            <button type="button" aria-label="Se déconnecter" onClick={() => signOut()} className="text-muted-foreground hover:text-foreground">
              <LogOut className="size-4" />
            </button>
          )}
        </div>
      </SidebarFooter>
    </Sidebar>
  )
}
