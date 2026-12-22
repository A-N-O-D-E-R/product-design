import { useMemo, useState } from 'react'
import { createFileRoute, useNavigate } from '@tanstack/react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Page, TopBar } from '@/components/PageHeader'
import { PageTree } from '@/components/PageTree'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Spinner } from '@/components/ui/spinner'
import { api } from '@/lib/api'
import type { AnalysisDetail } from '@/lib/analyses'
import { pageTree, type Page as ConfluencePage, type Space } from '@/lib/projects'

export const Route = createFileRoute('/analyses/nouvelle')({ component: NewAnalysis })

const SELECT = 'h-9 w-full rounded-md border border-input bg-transparent px-2.5 text-sm shadow-xs focus-visible:ring-[3px] focus-visible:ring-ring/50 focus-visible:outline-none'

function NewAnalysis() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [spaceKey, setSpaceKey] = useState('')
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const spaces = useQuery({ queryKey: ['confluence', 'spaces'], queryFn: () => api<Space[]>('/api/confluence/spaces') })
  const pages = useQuery({
    queryKey: ['confluence', 'pages', spaceKey],
    queryFn: () => api<ConfluencePage[]>(`/api/confluence/spaces/${encodeURIComponent(spaceKey)}/pages`),
    enabled: !!spaceKey,
  })
  const tree = useMemo(() => pageTree(pages.data ?? []), [pages.data])
  const analyse = useMutation({
    mutationFn: () => api<AnalysisDetail>('/api/analyses', { method: 'POST', body: JSON.stringify({ spaceKey, pageIds: [...selected] }) }),
    onSuccess: (a) => {
      queryClient.invalidateQueries({ queryKey: ['analyses'] })
      navigate({ to: '/analyses/$analysisId', params: { analysisId: String(a.id) } })
    },
  })
  const toggle = (id: string) => setSelected((s) => {
    const next = new Set(s)
    if (next.has(id)) next.delete(id)
    else next.add(id)
    return next
  })

  return (
    <>
      <TopBar trail={['Analyses', 'Nouvelle analyse']} />
      <Page title="Nouvelle analyse" description="Les pages choisies sont lues avec votre jeton Confluence, puis relues pour y trouver les contradictions.">
        <Card>
          <CardHeader>
            <CardTitle>Pages à analyser</CardTitle>
            <CardDescription>100 000 caractères au plus par page (au-delà, la page est tronquée et c'est signalé).</CardDescription>
          </CardHeader>
          <CardContent className="space-y-3">
            <select aria-label="Espace Confluence" className={SELECT} value={spaceKey}
                    onChange={(e) => { setSpaceKey(e.target.value); setSelected(new Set()) }}>
              <option value="">{spaces.isPending ? 'Chargement…' : 'Choisir un espace'}</option>
              {spaces.data?.map((s) => <option key={s.key} value={s.key}>{s.name} ({s.key})</option>)}
            </select>
            {spaces.error && <p className="text-sm text-destructive">{spaces.error.message}</p>}
            {pages.isFetching && <p className="flex items-center gap-2 text-sm text-muted-foreground"><Spinner />Chargement des pages…</p>}
            {pages.error && <p className="text-sm text-destructive">{pages.error.message}</p>}
            {pages.data && (tree.length
              ? <div className="max-h-96 overflow-auto rounded-lg border p-2"><PageTree nodes={tree} selected={selected} onToggle={toggle} /></div>
              : <p className="text-sm text-muted-foreground">Aucune page dans cet espace.</p>)}
          </CardContent>
        </Card>
        <div className="mt-6 flex items-center gap-3">
          <Button onClick={() => analyse.mutate()} disabled={!selected.size || analyse.isPending}>
            {analyse.isPending ? <><Spinner />Analyse en cours (jusqu'à quelques minutes)…</> : `Analyser ${selected.size || ''} page(s)`}
          </Button>
          {analyse.error && <p role="alert" className="text-sm text-destructive">{analyse.error.message}</p>}
        </div>
      </Page>
    </>
  )
}
