import { createFileRoute, Link } from '@tanstack/react-router'
import { useQuery } from '@tanstack/react-query'
import { Plus } from 'lucide-react'
import { Page, TopBar } from '@/components/PageHeader'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { KIND_LABEL, PHASE_LABEL, projectsQuery } from '@/lib/projects'

export const Route = createFileRoute('/projets/')({ component: Projects })

function Projects() {
  const projects = useQuery(projectsQuery)
  return (
    <>
      <TopBar
        trail={['Projets']}
        actions={<Button size="sm" render={<Link to="/projets/nouveau" />}><Plus />Nouveau projet</Button>}
      />
      <Page title="Projets" description="Projets créés depuis le modèle ou liés à un projet Jira et à des pages Confluence existants.">
        {projects.error && <p className="text-sm text-destructive">{projects.error.message}</p>}
        {projects.data?.length === 0 && (
          <p className="rounded-xl border border-dashed p-8 text-center text-sm text-muted-foreground">Aucun projet pour l'instant.</p>
        )}
        {!!projects.data?.length && (
          <div className="divide-y rounded-xl border">
            {projects.data.map((p) => (
              <Link key={p.id} to="/projets/$projectId" params={{ projectId: String(p.id) }}
                    className="flex items-center justify-between gap-4 px-4 py-3 hover:bg-muted/50">
                <div className="min-w-0">
                  <p className="truncate font-medium">{p.name}</p>
                  <p className="text-xs text-muted-foreground">
                    {KIND_LABEL[p.kind]} · Jira {p.jiraProjectKey ?? '—'} · Confluence {p.confluenceSpaceKey ?? '—'} · {p.createdByName}
                  </p>
                </div>
                {p.creationStatus === 'READY'
                  ? <Badge variant="secondary">{PHASE_LABEL[p.phase]}</Badge>
                  : <Badge variant={p.creationStatus === 'FAILED' ? 'destructive' : 'outline'}>{p.creationStatus === 'FAILED' ? 'Création en échec' : 'Création en cours'}</Badge>}
              </Link>
            ))}
          </div>
        )}
      </Page>
    </>
  )
}
