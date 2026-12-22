import { useEffect } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Check, CircleAlert, Circle } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Spinner } from '@/components/ui/spinner'
import { api } from '@/lib/api'
import type { CreationStatus } from '@/lib/projects'

type Step = { step: string; label: string; status: 'PENDING' | 'DONE' | 'FAILED'; error: string | null; note: string | null }
type Creation = { status: CreationStatus; steps: Step[] }

/** The creation saga of a Created project, refreshed while it runs; "Reprendre" restarts at the failed step. */
export function CreationProgress({ projectId }: { projectId: number }) {
  const queryClient = useQueryClient()
  const creation = useQuery({
    queryKey: ['projects', projectId, 'creation'],
    queryFn: () => api<Creation>(`/api/projects/${projectId}/creation`),
    refetchInterval: (q) => (q.state.data?.status === 'IN_PROGRESS' ? 1500 : false),
  })
  const resume = useMutation({
    mutationFn: () => api<Creation>(`/api/projects/${projectId}/creation/resume`, { method: 'POST' }),
    onSuccess: (c) => queryClient.setQueryData(['projects', projectId, 'creation'], c),
  })
  const data = creation.data
  // Done: refresh the project, whose page then shows the framing instead of this card.
  useEffect(() => {
    if (data?.status === 'READY') queryClient.invalidateQueries({ queryKey: ['projects', projectId], exact: true })
  }, [data?.status, projectId, queryClient])
  const running = data?.status === 'IN_PROGRESS'

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2">{running && <Spinner />}Création dans Jira et Confluence</CardTitle>
        <CardDescription>
          {data?.status === 'FAILED'
            ? "Une étape a échoué. Rien n'a été supprimé : « Reprendre » repart de cette étape, avec vos jetons."
            : 'Le projet Jira et l\'espace Confluence sont configurés comme le modèle, étape par étape.'}
        </CardDescription>
      </CardHeader>
      <CardContent>
        <ol className="space-y-2">
          {data?.steps.map((s) => (
            <li key={s.step} className="flex gap-2 text-sm">
              {s.status === 'DONE' ? <Check className="mt-0.5 size-4 text-primary" />
                : s.status === 'FAILED' ? <CircleAlert className="mt-0.5 size-4 text-destructive" />
                : <Circle className="mt-0.5 size-4 text-muted-foreground" />}
              <div>
                <p className={s.status === 'PENDING' ? 'text-muted-foreground' : ''}>{s.label}</p>
                {s.error && <p className="text-destructive">{s.error}</p>}
                {s.note && <p className="text-muted-foreground">{s.note}</p>}
              </div>
            </li>
          ))}
        </ol>
        {data?.status === 'FAILED' && (
          <div className="mt-4 flex items-center gap-3">
            <Button onClick={() => resume.mutate()} disabled={resume.isPending}>Reprendre</Button>
            {resume.error && <p className="text-sm text-destructive">{resume.error.message}</p>}
          </div>
        )}
      </CardContent>
    </Card>
  )
}
