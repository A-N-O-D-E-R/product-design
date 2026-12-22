import { useState } from 'react'
import { createFileRoute, useNavigate } from '@tanstack/react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ExternalLink, MessageSquare } from 'lucide-react'
import { Page, TopBar } from '@/components/PageHeader'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Textarea } from '@/components/ui/textarea'
import { api } from '@/lib/api'
import { analysisQuery, RULING_LABEL, SEVERITY, type AnalysisDetail, type Contradiction } from '@/lib/analyses'

export const Route = createFileRoute('/analyses/$analysisId')({ component: AnalysisReport })

function AnalysisReport() {
  const { analysisId } = Route.useParams()
  const id = Number(analysisId)
  const analysis = useQuery(analysisQuery(id))
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const remove = useMutation({
    mutationFn: () => api<void>(`/api/analyses/${id}`, { method: 'DELETE' }),
    onSuccess: () => { queryClient.invalidateQueries({ queryKey: ['analyses'] }); navigate({ to: '/analyses' }) },
  })
  const a = analysis.data
  const pending = a?.contradictions.filter((c) => c.ruling === 'PENDING').length ?? 0
  return (
    <>
      <TopBar trail={['Analyses', a?.spaceName ?? '…']} />
      <Page title={a ? `Analyse · ${a.spaceName ?? a.spaceKey}` : ''}
            description={a ? `${new Date(a.createdAt).toLocaleString('fr-FR')} · ${a.createdByName} · ${a.contradictions.length} contradiction(s), ${pending} à arbitrer` : undefined}>
        {analysis.error && <p className="text-sm text-destructive">{analysis.error.message}</p>}
        {a && (
          <div className="space-y-6">
            <Card>
              <CardHeader><CardTitle>Synthèse de l'analyse</CardTitle></CardHeader>
              <CardContent className="space-y-3">
                <p className="text-[15px] leading-relaxed">{a.overview}</p>
                <div className="flex flex-wrap gap-2">
                  {a.pages.map((p) => (
                    <a key={p.pageId} href={p.url ?? '#'} target="_blank" rel="noreferrer"
                       className="inline-flex items-center gap-1 rounded-md border px-2 py-1 text-xs hover:text-primary">
                      {p.title}{p.truncated && <span className="text-amber-700">(tronquée)</span>}<ExternalLink className="size-3" />
                    </a>
                  ))}
                </div>
              </CardContent>
            </Card>
            {a.contradictions.length === 0 && (
              <p className="rounded-xl border border-dashed p-8 text-center text-sm text-muted-foreground">Aucune contradiction relevée.</p>
            )}
            {a.contradictions.map((c) => <ContradictionCard key={c.id} analysis={a} c={c} />)}
            <Button variant="ghost" size="sm" onClick={() => remove.mutate()} disabled={remove.isPending}>Supprimer l'analyse</Button>
          </div>
        )}
      </Page>
    </>
  )
}

function ContradictionCard({ analysis, c }: { analysis: AnalysisDetail; c: Contradiction }) {
  const queryClient = useQueryClient()
  const [editing, setEditing] = useState(false)
  const [text, setText] = useState(c.retainedText ?? c.proposedRule)
  const [confirming, setConfirming] = useState(false)
  const update = (next: Contradiction) => queryClient.setQueryData(analysisQuery(analysis.id).queryKey,
    (old: AnalysisDetail | undefined) => old && { ...old, contradictions: old.contradictions.map((x) => (x.id === next.id ? next : x)) })
  const rule = useMutation({
    mutationFn: (body: { ruling: string; retainedText?: string }) =>
      api<Contradiction>(`/api/contradictions/${c.id}/ruling`, { method: 'PUT', body: JSON.stringify(body) }),
    onSuccess: (next) => { update(next); setEditing(false); queryClient.invalidateQueries({ queryKey: ['analyses'], exact: true }) },
  })
  const comment = useMutation({
    mutationFn: () => api<Contradiction>(`/api/contradictions/${c.id}/comment`, { method: 'POST' }),
    onSuccess: (next) => { update(next); setConfirming(false) },
  })
  const title = (pageId: string) => analysis.pages.find((p) => p.pageId === pageId)?.title ?? pageId
  const pagesConcerned = [...new Set(c.excerpts.map((e) => title(e.pageId)))]
  const error = rule.error ?? comment.error

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex flex-wrap items-center gap-2">
          <span className={`rounded px-1.5 py-0.5 text-[11px] font-medium ${SEVERITY[c.severity].className}`}>{SEVERITY[c.severity].label}</span>
          {c.subject}
          <Badge variant={c.ruling === 'PENDING' ? 'outline' : 'secondary'} className="ml-auto">{RULING_LABEL[c.ruling]}</Badge>
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <p className="text-sm">{c.explanation}</p>
        <div className="space-y-2">
          {c.excerpts.map((e, i) => (
            <blockquote key={i} className="border-l-2 border-primary/40 pl-3 text-sm">
              <p className="italic">« {e.quote} »</p>
              <p className="text-xs text-muted-foreground">{title(e.pageId)}</p>
            </blockquote>
          ))}
        </div>
        <div className="rounded-xl border bg-muted/30 p-4">
          <p className="mb-1 text-xs font-medium text-muted-foreground">{c.ruling === 'PENDING' || c.ruling === 'REFUSED' ? 'Règle proposée' : 'Règle retenue'}</p>
          {editing ? (
            <Textarea rows={3} value={text} onChange={(e) => setText(e.target.value)} />
          ) : (
            <p className="text-[15px]">{c.ruling === 'ACCEPTED' || c.ruling === 'MODIFIED' ? c.retainedText : c.proposedRule}</p>
          )}
          {c.ruledByName && <p className="mt-2 text-xs text-muted-foreground">Arbitrée par {c.ruledByName}</p>}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {editing ? (
            <>
              <Button size="sm" disabled={!text.trim() || rule.isPending} onClick={() => rule.mutate({ ruling: 'MODIFIED', retainedText: text })}>Enregistrer la règle</Button>
              <Button size="sm" variant="ghost" onClick={() => setEditing(false)}>Annuler</Button>
            </>
          ) : (
            <>
              <Button size="sm" variant={c.ruling === 'ACCEPTED' ? 'default' : 'outline'} disabled={rule.isPending} onClick={() => rule.mutate({ ruling: 'ACCEPTED' })}>Accepter</Button>
              <Button size="sm" variant={c.ruling === 'MODIFIED' ? 'default' : 'outline'} onClick={() => setEditing(true)}>Modifier</Button>
              <Button size="sm" variant={c.ruling === 'REFUSED' ? 'default' : 'outline'} disabled={rule.isPending} onClick={() => rule.mutate({ ruling: 'REFUSED' })}>Refuser</Button>
              {c.retainedText && (c.commentPostedAt
                ? <span className="ml-auto text-xs text-muted-foreground">Commentée dans Confluence le {new Date(c.commentPostedAt).toLocaleDateString('fr-FR')}</span>
                : <Button size="sm" variant="ghost" className="ml-auto" onClick={() => setConfirming(true)}><MessageSquare />Commenter dans Confluence</Button>)}
            </>
          )}
        </div>
        {error && <p role="alert" className="text-sm text-destructive">{error.message}</p>}
      </CardContent>
      <Dialog open={confirming} onOpenChange={setConfirming}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Commenter dans Confluence</DialogTitle>
            <DialogDescription>
              Un commentaire avec la règle retenue sera ajouté en bas de {pagesConcerned.length > 1 ? 'ces pages' : 'cette page'}, à votre nom :
              {' '}{pagesConcerned.join(', ')}.
            </DialogDescription>
          </DialogHeader>
          <p className="rounded-lg border bg-muted/30 p-3 text-sm">{c.retainedText}</p>
          <DialogFooter>
            <Button variant="ghost" onClick={() => setConfirming(false)}>Annuler</Button>
            <Button onClick={() => comment.mutate()} disabled={comment.isPending}>{comment.isPending ? 'Publication…' : 'Publier le commentaire'}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </Card>
  )
}
