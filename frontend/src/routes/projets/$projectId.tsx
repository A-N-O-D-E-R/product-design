import { useState } from 'react'
import { createFileRoute, useNavigate } from '@tanstack/react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ExternalLink } from 'lucide-react'
import { CreationProgress } from '@/components/CreationProgress'
import { FramingPanel } from '@/components/framing/FramingPanel'
import { Page, TopBar } from '@/components/PageHeader'
import { PublicationCard } from '@/components/PublicationCard'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { api } from '@/lib/api'
import { KIND_LABEL, projectQuery } from '@/lib/projects'

export const Route = createFileRoute('/projets/$projectId')({ component: ProjectPage })

function ProjectPage() {
  const { projectId } = Route.useParams()
  const project = useQuery(projectQuery(Number(projectId)))
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [confirming, setConfirming] = useState(false)
  const remove = useMutation({
    mutationFn: () => api<void>(`/api/projects/${projectId}`, { method: 'DELETE' }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['projects'] })
      navigate({ to: '/projets' })
    },
  })
  const p = project.data

  return (
    <>
      <TopBar trail={['Projets', p?.name ?? '…']} />
      <Page title={p?.name ?? ''} description={p ? `${KIND_LABEL[p.kind]} · Jira ${p.jiraProjectKey} · Confluence ${p.confluenceSpaceKey} · ${p.createdByName}` : undefined}>
        {project.error && <p className="text-sm text-destructive">{project.error.message}</p>}
        {p && (
          <div className="space-y-6">
            {p.creationStatus !== 'READY' && <CreationProgress projectId={p.id} />}
            {p.creationStatus === 'READY' && <FramingPanel projectId={p.id} />}
            {p.creationStatus === 'READY' && <PublicationCard projectId={p.id} />}
            {p.pages.length > 0 && (
              <Card>
                <CardHeader><CardTitle>Pages Confluence</CardTitle></CardHeader>
                <CardContent className="divide-y">
                  {p.pages.map((page) => (
                    <a key={page.pageId} href={page.url ?? '#'} target="_blank" rel="noreferrer"
                       className="flex items-center justify-between py-2 text-sm hover:text-primary">
                      {page.title}<ExternalLink className="size-3.5 text-muted-foreground" />
                    </a>
                  ))}
                </CardContent>
              </Card>
            )}
            <div className="flex items-center gap-2">
              {confirming ? (
                <>
                  <span className="text-sm">Supprimer le projet ? Jira et Confluence ne sont pas modifiés.</span>
                  <Button variant="destructive" size="sm" onClick={() => remove.mutate()} disabled={remove.isPending}>Supprimer</Button>
                  <Button variant="ghost" size="sm" onClick={() => setConfirming(false)}>Annuler</Button>
                </>
              ) : (
                <Button variant="ghost" size="sm" onClick={() => setConfirming(true)}>Supprimer le projet</Button>
              )}
            </div>
            {remove.error && <p className="text-sm text-destructive">{remove.error.message}</p>}
          </div>
        )}
      </Page>
    </>
  )
}
