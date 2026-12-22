import { createFileRoute, Link } from '@tanstack/react-router'
import { useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { Page, TopBar } from '@/components/PageHeader'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { analysesQuery } from '@/lib/analyses'

export const Route = createFileRoute('/analyses/')({ component: Analyses })

function Analyses() {
  const analyses = useQuery(analysesQuery)
  return (
    <>
      <TopBar trail={['Analyses']} actions={<Button size="sm" render={<Link to="/analyses/nouvelle" />}><Plus />Nouvelle analyse</Button>} />
      <Page title="Analyses" description="Contradictions entre pages de spécification, à arbitrer.">
        {analyses.error && <p className="text-sm text-destructive">{analyses.error.message}</p>}
        {analyses.data?.length === 0 && (
          <p className="rounded-xl border border-dashed p-8 text-center text-sm text-muted-foreground">Aucune analyse pour l'instant.</p>
        )}
        {!!analyses.data?.length && (
          <div className="divide-y rounded-xl border">
            {analyses.data.map((a) => (
              <Link key={a.id} to="/analyses/$analysisId" params={{ analysisId: String(a.id) }}
                    className="flex items-center justify-between gap-4 px-4 py-3 hover:bg-muted/50">
                <div className="min-w-0">
                  <p className="truncate font-medium">{a.spaceName ?? a.spaceKey}</p>
                  <p className="text-xs text-muted-foreground">
                    {a.pageCount} page(s) · {new Date(a.createdAt).toLocaleDateString('fr-FR')} · {a.createdByName}
                  </p>
                </div>
                {a.contradictionCount === 0
                  ? <Badge variant="secondary">Aucune contradiction</Badge>
                  : <Badge variant={a.pendingCount ? 'outline' : 'secondary'}>
                      {a.pendingCount ? `${a.pendingCount} à arbitrer sur ${a.contradictionCount}` : `${a.contradictionCount} arbitrée(s)`}
                    </Badge>}
              </Link>
            ))}
          </div>
        )}
      </Page>
    </>
  )
}
