import { useEffect, useState } from 'react'
import { createRootRouteWithContext, Outlet } from '@tanstack/react-router'
import type { QueryClient } from '@tanstack/react-query'
import { AppSidebar } from '@/components/AppSidebar'
import { TokenDialog } from '@/components/TokenDialog'
import { SidebarInset, SidebarProvider } from '@/components/ui/sidebar'
import { TooltipProvider } from '@/components/ui/tooltip'
import { onTokenRequired, type Tool } from '@/lib/api'
import { meQuery } from '@/lib/me'

export const Route = createRootRouteWithContext<{ queryClient: QueryClient }>()({
  loader: ({ context }) => context.queryClient.ensureQueryData(meQuery),
  component: Layout,
  notFoundComponent: () => <p className="p-8 text-muted-foreground">Page introuvable.</p>,
})

function Layout() {
  const [tokens, setTokens] = useState<{ open: boolean; focus?: Tool }>({ open: false })
  // An action answered 428: open the dialog on the missing token.
  useEffect(() => onTokenRequired((tool) => setTokens({ open: true, focus: tool })), [])

  return (
    <TooltipProvider>
      <SidebarProvider>
        <AppSidebar onTokens={() => setTokens({ open: true })} />
        <SidebarInset>
          <Outlet />
        </SidebarInset>
        <TokenDialog open={tokens.open} focus={tokens.focus} onOpenChange={(open) => setTokens({ open })} />
      </SidebarProvider>
    </TooltipProvider>
  )
}
