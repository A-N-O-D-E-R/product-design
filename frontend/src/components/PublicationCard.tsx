import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ExternalLink, Upload } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Spinner } from '@/components/ui/spinner'
import { api, ApiError, apiText } from '@/lib/api'
import { DESIGN_KINDS, framingQuery } from '@/lib/framing'
import { mermaidPngs } from '@/lib/mermaidPng'
import { mockupPng } from '@/lib/mockupPng'

type Kind = 'MAP' | 'GLOSSARY' | 'PROTOTYPE' | 'SPEC' | 'DESIGN'
type Publication = { kind: Kind | 'SPEC_ROOT' | 'DESIGN_ROOT'; sourceId: number | null; url: string; publishedByName: string | null; publishedAt: string }
/** mockup: a brief whose surface has a mockup, rendered as a PNG at publication. */
type Target = { kind: Kind; sourceId: number | null; title: string; markdown: string; mockup?: boolean }
type Conflict = { target: Target; detail: string; pageUrl?: string; compareUrl?: string }

/** Publishing the pages the app owns to Confluence, and the Backlog to Jira, as the signed-in user. */
export function PublicationCard({ projectId }: { projectId: number }) {
  const queryClient = useQueryClient()
  const framing = useQuery(framingQuery(projectId))
  const publications = useQuery({ queryKey: ['projects', projectId, 'publications'], queryFn: () => api<Publication[]>(`/api/projects/${projectId}/publications`) })
  const [busy, setBusy] = useState<string>()
  const [messages, setMessages] = useState<string[]>([])
  const [conflict, setConflict] = useState<Conflict>()
  const backlog = useMutation({
    mutationFn: () => api<{ created: number; updated: number }>(`/api/projects/${projectId}/backlog/publish`, { method: 'POST' }),
    onSuccess: (r) => { setMessages([`Backlog publié dans Jira : ${r.created} ticket(s) créé(s), ${r.updated} mis à jour.`]); framing.refetch() },
    onError: (e) => setMessages([e.message]),
  })
  const f = framing.data
  if (!f || f.phase === 'MAPPING') return null

  const targets: Target[] = [
    { kind: 'MAP', sourceId: null, title: 'Carte du cadrage', markdown: '' },
    ...(f.glossary.length ? [{ kind: 'GLOSSARY' as const, sourceId: null, title: 'Glossaire', markdown: '' }] : []),
    ...f.decisions.filter((d) => d.status === 'SETTLED' && d.type === 'PROTOTYPE' && d.artifact)
      .map((d) => ({ kind: 'PROTOTYPE' as const, sourceId: d.id, title: `Ébauche — ${d.title}`, markdown: d.artifact! })),
    ...f.deliverables.filter((d) => DESIGN_KINDS.includes(d.kind) && d.status === 'DRAFTED').map((d) => ({
      kind: 'DESIGN' as const, sourceId: d.id, markdown: d.kind === 'SYSTEM' ? '' : d.body ?? '', mockup: d.mockups.length > 0,
      title: d.kind === 'PRODUCT' ? 'Produit' : d.kind === 'SYSTEM' ? 'Système de design' : `Brief — ${d.title}`,
    })),
    ...f.deliverables.filter((d) => d.kind === 'PAGE' && d.status === 'DRAFTED')
      .map((d) => ({ kind: 'SPEC' as const, sourceId: d.id, title: d.title, markdown: d.body ?? '' })),
  ]
  const publishedOf = (t: Target) => publications.data?.find((p) => p.kind === t.kind && (p.sourceId ?? null) === t.sourceId)
  const key = (t: Target) => `${t.kind}-${t.sourceId}`
  const epics = f.deliverables.filter((d) => d.kind === 'EPIC' && d.status === 'DRAFTED')
  const stories = f.deliverables.filter((d) => d.kind === 'STORY')
  const inJira = [...epics, ...stories].filter((d) => d.jiraKey).length

  async function publish(t: Target, overwrite = false) {
    setBusy(key(t))
    setMessages([])
    try {
      const images = await mermaidPngs(t.markdown)
      const mockup = t.mockup ? await mockupPng(await apiText(`/api/projects/${projectId}/framing/deliverables/${t.sourceId}/mockup`)) : null
      const result = await api<{ url: string; warnings: string[] }>(`/api/projects/${projectId}/publications`, {
        method: 'POST', body: JSON.stringify({ kind: t.kind, sourceId: t.sourceId, overwrite, images, mockup }),
      })
      setMessages([`« ${t.title} » publiée.`, ...result.warnings])
      setConflict(undefined)
      queryClient.invalidateQueries({ queryKey: ['projects', projectId, 'publications'] })
    } catch (e) {
      if (e instanceof ApiError && e.status === 409 && e.problem?.editedInConfluence) {
        setConflict({ target: t, detail: e.message, pageUrl: e.problem.pageUrl as string, compareUrl: e.problem.compareUrl as string })
      } else {
        setMessages([(e as Error).message])
      }
    } finally {
      setBusy(undefined)
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>Publication</CardTitle>
        <CardDescription>Pages publiées dans l'espace Confluence du projet, et backlog créé dans son projet Jira, à votre nom.</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <div className="divide-y rounded-[12px] border">
          {targets.map((t) => {
            const p = publishedOf(t)
            return (
              <div key={key(t)} className="flex items-center justify-between gap-3 px-4 py-2.5 text-sm">
                <div className="min-w-0">
                  <p className="truncate">{t.title}</p>
                  <p className="text-xs text-muted-foreground">{p ? `Publiée le ${new Date(p.publishedAt).toLocaleString('fr-FR')} par ${p.publishedByName}` : 'Non publiée'}</p>
                </div>
                <div className="flex items-center gap-2">
                  {p && <a href={p.url} target="_blank" rel="noreferrer" className="text-muted-foreground hover:text-primary" aria-label="Ouvrir dans Confluence"><ExternalLink className="size-4" /></a>}
                  <Button size="sm" variant={p ? 'ghost' : 'outline'} disabled={!!busy} onClick={() => publish(t)}>
                    {busy === key(t) ? <Spinner /> : <Upload />}{p ? 'Republier' : 'Publier'}
                  </Button>
                </div>
              </div>
            )
          })}
        </div>
        {epics.length > 0 && (
          <div className="flex items-center justify-between gap-3 rounded-[12px] border px-4 py-2.5 text-sm">
            <div>
              <p>Backlog Jira</p>
              <p className="text-xs text-muted-foreground">{epics.length} epic(s), {stories.length} story(s) · {inJira} déjà dans Jira</p>
            </div>
            <Button size="sm" variant="outline" disabled={backlog.isPending} onClick={() => backlog.mutate()}>
              {backlog.isPending ? <Spinner /> : <Upload />}Publier dans Jira
            </Button>
          </div>
        )}
        {messages.length > 0 && <ul className="space-y-1 text-sm">{messages.map((m, i) => <li key={i} className={i === 0 ? '' : 'text-amber-700'}>{m}</li>)}</ul>}
      </CardContent>
      <Dialog open={!!conflict} onOpenChange={(open) => !open && setConflict(undefined)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Page modifiée dans Confluence</DialogTitle>
            <DialogDescription>{conflict?.detail}. Écraser remplace ces modifications ; Confluence garde l'ancienne version dans son historique.</DialogDescription>
          </DialogHeader>
          <div className="flex gap-4 text-sm">
            {conflict?.pageUrl && <a className="text-primary hover:underline" href={conflict.pageUrl} target="_blank" rel="noreferrer">Voir la page</a>}
            {conflict?.compareUrl && <a className="text-primary hover:underline" href={conflict.compareUrl} target="_blank" rel="noreferrer">Comparer les versions</a>}
          </div>
          <DialogFooter>
            <Button variant="ghost" onClick={() => setConflict(undefined)}>Annuler</Button>
            <Button variant="destructive" disabled={!!busy} onClick={() => conflict && publish(conflict.target, true)}>Écraser</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </Card>
  )
}
