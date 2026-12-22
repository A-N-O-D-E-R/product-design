import { useMemo, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Check, Map as MapIcon } from 'lucide-react'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent } from '@/components/ui/card'
import { Checkbox } from '@/components/ui/checkbox'
import { Sheet, SheetContent, SheetHeader, SheetTitle } from '@/components/ui/sheet'
import { Spinner } from '@/components/ui/spinner'
import { Design } from '@/components/framing/Design'
import { Markdown } from '@/components/framing/Markdown'
import { RoundForm } from '@/components/framing/RoundForm'
import { Writing } from '@/components/framing/Writing'
import { api, ApiError } from '@/lib/api'
import { framingQuery, TYPE_COLOR, TYPE_LABEL, type DecisionView, type Framing, type NewDecision } from '@/lib/framing'
import { PHASE_LABEL } from '@/lib/projects'

type Action = { path: string; body?: unknown }

/** The Framing of a project (prototype C4): phase stepper, one question at a time, the Map in a side sheet. */
export function FramingPanel({ projectId }: { projectId: number }) {
  const queryClient = useQueryClient()
  const framing = useQuery(framingQuery(projectId))
  const [mapOpen, setMapOpen] = useState(false)
  const [studio, setStudio] = useState<number | null>(null)
  const act = useMutation({
    mutationFn: ({ path, body }: Action) => api<Framing>(`/api/projects/${projectId}/framing${path}`, {
      method: 'POST', body: body === undefined ? undefined : JSON.stringify(body),
    }),
    onSuccess: (state) => queryClient.setQueryData(framingQuery(projectId).queryKey, state),
    onError: (e) => { if (e instanceof ApiError && e.status === 409) framing.refetch() },
  })
  const f = framing.data
  if (framing.error) return <p className="text-sm text-destructive">{framing.error.message}</p>
  if (!f) return <p className="flex items-center gap-2 text-sm text-muted-foreground"><Spinner />Chargement du cadrage…</p>

  const readOnly = !!f.lock && !f.lock.mine
  const run = (path: string, body?: unknown) => act.mutate({ path, body })
  const byId = new Map(f.decisions.map((d) => [d.id, d]))
  const current = f.current
  const currentDecision = current?.decisionId ? byId.get(current.decisionId) : undefined
  const blocked = f.decisions.filter((d) => d.status === 'OPEN' && !f.frontier.includes(d.id))

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-muted-foreground">
          {f.history.length} décision(s) tranchée(s) · {blocked.length} bloquée(s) · brouillard {f.fog.length}
        </p>
        <Button variant="outline" size="sm" onClick={() => setMapOpen(true)} disabled={f.phase === 'MAPPING'}>
          <MapIcon />Carte <Badge variant="secondary" className="ml-1">{f.frontier.length} sur la frontière</Badge>
        </Button>
      </div>

      <Card><CardContent><PhaseStepper phase={f.phase} /></CardContent></Card>

      {readOnly && (
        <div className="rounded-lg border border-amber-300 bg-amber-50 px-4 py-2.5 text-sm text-amber-950">
          Ronde en cours par <b>{f.lock!.ownerName}</b> : lecture seule jusqu'à {new Date(f.lock!.expiresAt).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' })}.
        </div>
      )}
      {f.lock?.mine && <p className="-mt-3 text-xs text-muted-foreground">Vous tenez la ronde.{' '}
        <button className="underline" onClick={() => run('/lock/release')}>Libérer</button></p>}

      <Card>
        <CardContent>
          {act.isPending ? (
            <p className="flex items-center justify-center gap-3 py-10 text-muted-foreground"><Spinner />Préparation de la ronde… (appel à l'agent, jusqu'à quelques minutes)</p>
          ) : (
            <fieldset disabled={readOnly} className="min-w-0">
              {act.error && <ActionError error={act.error} onRetry={() => act.variables && act.mutate(act.variables)} />}
              <Work projectId={projectId} f={f} current={current} decision={currentDecision} byId={byId} run={run} studio={studio} setStudio={setStudio} />
            </fieldset>
          )}
        </CardContent>
      </Card>

      {f.history.length > 0 && (
        <section>
          <h3 className="mb-3 text-sm font-semibold">Historique</h3>
          <div className="divide-y rounded-[14px] border">
            {f.history.map((h) => (
              <div key={h.decisionId} className="flex items-center justify-between gap-3 px-4 py-3 text-sm">
                <span className="flex items-center gap-2">
                  <span className="grid size-5 place-items-center rounded-full bg-primary text-primary-foreground"><Check className="size-3" /></span>
                  {h.title}
                </span>
                <span className="text-xs text-muted-foreground">{h.rounds} ronde(s) · {h.settledByName}</span>
              </div>
            ))}
          </div>
        </section>
      )}

      <Sheet open={mapOpen} onOpenChange={setMapOpen}>
        <SheetContent className="w-[460px] overflow-auto sm:max-w-[460px]">
          <SheetHeader><SheetTitle className="flex items-center gap-2"><MapIcon className="size-4" />Carte du cadrage</SheetTitle></SheetHeader>
          <div className="px-4 pb-6"><MapSections f={f} byId={byId} /></div>
        </SheetContent>
      </Sheet>
    </div>
  )
}

function ActionError({ error, onRetry }: { error: Error; onRetry: () => void }) {
  const retryable = error instanceof ApiError && error.status >= 500
  return (
    <div role="alert" className="mb-5 flex items-start justify-between gap-3 rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm">
      <p className="text-destructive">{error.message}</p>
      {retryable && <Button size="sm" variant="outline" onClick={onRetry}>Réessayer</Button>}
    </div>
  )
}

function PhaseStepper({ phase }: { phase: Framing['phase'] }) {
  const phases = ['MAPPING', 'RESOLVING', 'DESIGN', 'WRITING', 'DONE'] as const
  const cur = phases.indexOf(phase)
  return (
    <ol className="flex items-start" aria-label="Phases du cadrage">
      {phases.map((p, i) => {
        const done = i < cur, now = i === cur, last = i === phases.length - 1
        return (
          <li key={p} className={`flex items-start ${last ? '' : `flex-1 after:mx-2 after:mt-4 after:h-px after:flex-1 after:content-[''] ${done ? 'after:bg-primary' : 'after:bg-border'}`}`}>
            <div className="flex flex-col items-center gap-1.5">
              <span className={`flex size-8 items-center justify-center rounded-full border text-sm font-semibold ${done ? 'border-primary bg-primary text-primary-foreground' : now ? 'border-2 border-primary text-primary' : 'text-muted-foreground'}`}>
                {done ? <Check className="size-4" /> : i + 1}
              </span>
              <span className={`text-xs ${now ? 'font-semibold' : 'text-muted-foreground'}`}>{PHASE_LABEL[p]}</span>
            </div>
          </li>
        )
      })}
    </ol>
  )
}

function TypeBadge({ type }: { type: string }) {
  return <span className={`rounded px-1.5 py-0.5 text-[11px] font-medium ${TYPE_COLOR[type.toUpperCase()] ?? 'bg-muted'}`}>{TYPE_LABEL[type.toUpperCase()] ?? type}</span>
}

/** What the main card shows: start, a round, a proposal, a task, the frontier, or the writing phase. */
function Work({ projectId, f, current, decision, byId, run, studio, setStudio }: {
  projectId: number; f: Framing; current: Framing['current']; decision?: DecisionView; byId: Map<number, DecisionView>
  run: (path: string, body?: unknown) => void; studio: number | null; setStudio: (id: number | null) => void
}) {
  if (f.phase === 'DESIGN') return <Design projectId={projectId} f={f} run={run} studio={studio} setStudio={setStudio} />
  if (f.phase === 'WRITING' || f.phase === 'DONE') return <Writing f={f} run={run} />
  const crumb = decision && (
    <div className="mb-3 flex items-center gap-2 text-xs text-muted-foreground"><TypeBadge type={decision.type} />{decision.title}
      {current && <span>· échange {current.sequence}</span>}</div>
  )
  if (!current) {
    if (f.phase === 'MAPPING') {
      return (
        <div className="py-4 text-center">
          <h2 className="text-lg font-semibold">Cartographie</h2>
          <p className="mx-auto mt-1 max-w-md text-sm text-muted-foreground">Quelques rondes de questions pour nommer la destination, puis une carte des décisions à prendre.</p>
          <Button className="mt-4" onClick={() => run('/mapping')}>{f.mappingStarted ? 'Reprendre la cartographie' : 'Démarrer la cartographie'}</Button>
        </div>
      )
    }
    return <Frontier f={f} run={run} />
  }
  const reply = current.reply
  if (current.status === 'OPEN' && reply.questions) {
    return (
      <>
        {crumb}
        {reply.artifact && <div className="mb-5 rounded-xl border p-4"><Markdown text={reply.artifact} /></div>}
        <RoundForm key={current.id} intro={reply.intro} questions={reply.questions}
                   onSubmit={(answers) => run(`/rounds/${current.id}/answers`, { answers })} />
      </>
    )
  }
  if (current.status === 'UPDATE_PENDING' && reply.mapUpdate) {
    return <MapChecklist key={current.id} title="Mise à jour de la carte" text={`Proposée après « ${decision?.title} ». Décochez ce que vous ne gardez pas.`}
                         decisions={reply.mapUpdate.decisions ?? []} outOfScope={reply.mapUpdate.outOfScope ?? []} fog={reply.mapUpdate.fogCleared ?? []}
                         fogLabel="Brouillard dissipé" byId={byId} submit="Valider et mettre à jour la carte"
                         onSubmit={(keep) => run('/map-update', keep)} />
  }
  if (current.kind === 'MAPPING' && reply.map) {
    return (
      <>
        <div className="mb-5 space-y-1 text-sm">
          <p><span className="text-muted-foreground">Destination :</span> {reply.map.destination}</p>
          {reply.map.notes && <p><span className="text-muted-foreground">Notes :</span> {reply.map.notes}</p>}
        </div>
        <MapChecklist key={current.id} title="Carte proposée" text={reply.intro ?? 'Décochez ce que vous ne gardez pas.'}
                      decisions={reply.map.decisions} outOfScope={reply.map.outOfScope ?? []} fog={reply.map.fog ?? []} fogLabel="Brouillard"
                      byId={byId} submit="Valider la carte" onSubmit={(keep) => run('/map/validate', keep)}
                      onRevise={() => run('/map/revise')} />
      </>
    )
  }
  if (current.kind === 'TASK' && reply.checklist && decision) {
    return (
      <>
        {crumb}
        <h2 className="mb-2 text-lg font-semibold">À faire de votre côté</h2>
        {reply.intro && <p className="mb-3 text-sm text-muted-foreground">{reply.intro}</p>}
        <ol className="mb-6 list-decimal space-y-2 pl-5 text-[15px]">{reply.checklist.map((c, i) => <li key={i}>{c}</li>)}</ol>
        <div className="flex flex-wrap gap-2">
          <Button onClick={() => run(`/decisions/${decision.id}/task`, { outcome: 'DONE' })}>C'est fait</Button>
          <Button variant="outline" onClick={() => run(`/decisions/${decision.id}/task`, { outcome: 'LATER' })}>Pas encore</Button>
          <Button variant="destructive" onClick={() => run(`/decisions/${decision.id}/task`, { outcome: 'IMPOSSIBLE' })}>Impossible</Button>
        </div>
        <p className="mt-3 text-xs text-muted-foreground">« Pas encore » la remet sur la frontière ; « Impossible » l'écarte du périmètre.</p>
      </>
    )
  }
  if (reply.summary && decision) {
    const research = current.kind === 'RESEARCH'
    return (
      <>
        {crumb}
        <h2 className="mb-2 text-lg font-semibold">{research ? 'Constats' : 'Synthèse proposée'}</h2>
        <div className="mb-5 rounded-xl border p-4 text-[15px] leading-relaxed">{reply.summary}</div>
        {reply.artifact && <div className="mb-5 rounded-xl border p-4"><Markdown text={reply.artifact} /></div>}
        {reply.sources && reply.sources.length > 0 && (
          <div className="mb-5">
            <p className="mb-2 text-xs font-medium text-muted-foreground">Sources</p>
            <ul className="space-y-1.5 text-sm">{reply.sources.map((s, i) => (
              <li key={i}>{s.url ? <a className="font-medium text-primary hover:underline" href={s.url} target="_blank" rel="noreferrer">{s.title}</a> : s.title}
                {s.supports && <span className="text-muted-foreground"> · {s.supports}</span>}</li>))}
            </ul>
          </div>
        )}
        <div className="flex gap-2">
          <Button onClick={() => run(`/decisions/${decision.id}/summary/validate`)}>{research ? 'Valider les constats' : 'Valider la décision'}</Button>
          <Button variant="outline" onClick={() => run(`/decisions/${decision.id}/summary/revise`)}>{research ? 'Approfondir' : 'Revoir'}</Button>
        </div>
      </>
    )
  }
  return <p className="text-sm text-muted-foreground">État inattendu : rechargez la page.</p>
}

function Frontier({ f, run }: { f: Framing; run: (path: string) => void }) {
  const frontier = f.frontier.map((id) => f.decisions.find((d) => d.id === id)!).filter(Boolean)
  return (
    <>
      <h2 className="text-lg font-semibold">Décision suivante</h2>
      <p className="mb-4 text-sm text-muted-foreground">Décisions ouvertes dont les bloqueurs sont tranchés. La première est proposée.</p>
      <div className="space-y-2">
        {frontier.map((d, i) => (
          <button key={d.id} onClick={() => run(`/decisions/${d.id}/claim`)}
                  className={`flex w-full items-center gap-3 rounded-[12px] border px-4 py-3 text-left transition hover:bg-muted/50 ${i === 0 ? 'border-primary bg-primary/5 ring-1 ring-primary' : ''}`}>
            <TypeBadge type={d.type} /><span className="flex-1">{d.title}</span>
            {i === 0 && <span className="text-xs text-primary">proposée</span>}
          </button>
        ))}
        {frontier.length === 0 && <p className="text-sm text-muted-foreground">Aucune décision sur la frontière.</p>}
      </div>
      <div className="mt-6 flex items-center gap-3">
        <Button variant="outline" disabled={!f.canDesign} onClick={() => run('/design')}>Passer à la conception</Button>
        {!f.canDesign && <span className="text-xs text-muted-foreground">Quand plus aucune décision n'est ouverte et que le brouillard est vide.</span>}
      </div>
    </>
  )
}

/** A Map proposal or update: everything checked, the user unchecks what they don't keep. */
function MapChecklist({ title, text, decisions, outOfScope, fog, fogLabel, byId, submit, onSubmit, onRevise }: {
  title: string; text: string; decisions: NewDecision[]; outOfScope: { text: string; reason?: string | null }[]; fog: string[]; fogLabel: string
  byId: Map<number, DecisionView>; submit: string; onSubmit: (keep: { decisions: string[]; outOfScope: number[]; fog: number[] }) => void; onRevise?: () => void
}) {
  const [keptDecisions, setKeptDecisions] = useState(() => new Set(decisions.map((d) => d.ref)))
  const [keptOut, setKeptOut] = useState(() => new Set(outOfScope.map((_, i) => i)))
  const [keptFog, setKeptFog] = useState(() => new Set(fog.map((_, i) => i)))
  const titles = useMemo(() => new Map(decisions.map((d) => [d.ref, d.title])), [decisions])
  const blocker = (b: string) => titles.get(b) ?? (b.startsWith('#') ? byId.get(Number(b.slice(1)))?.title : undefined) ?? b
  const flip = <T,>(set: Set<T>, value: T) => { const next = new Set(set); if (next.has(value)) next.delete(value); else next.add(value); return next }
  const row = (checked: boolean, onChange: () => void, content: React.ReactNode, key: string | number) => (
    <label key={key} className={`flex cursor-pointer items-start gap-3 rounded-[12px] border px-4 py-3 ${checked ? 'border-primary bg-primary/5' : ''}`}>
      <Checkbox checked={checked} onCheckedChange={onChange} className="mt-0.5" /><span className="flex-1 text-sm">{content}</span>
    </label>
  )
  return (
    <div>
      <h2 className="text-lg font-semibold">{title}</h2>
      <p className="mb-5 text-sm text-muted-foreground">{text}</p>
      <div className="space-y-5">
        {decisions.length > 0 && <div><p className="mb-2 text-xs font-medium text-muted-foreground">Décisions</p><div className="space-y-1.5">
          {decisions.map((d) => row(keptDecisions.has(d.ref), () => setKeptDecisions(flip(keptDecisions, d.ref)), (
            <><span className="flex items-center gap-2"><TypeBadge type={d.type} />{d.title}</span>
              <span className="block text-xs text-muted-foreground">{d.question}{d.blockedBy?.length ? ` · bloquée par ${d.blockedBy.map(blocker).join(', ')}` : ''}</span></>
          ), d.ref))}</div></div>}
        {outOfScope.length > 0 && <div><p className="mb-2 text-xs font-medium text-muted-foreground">Hors périmètre</p><div className="space-y-1.5">
          {outOfScope.map((o, i) => row(keptOut.has(i), () => setKeptOut(flip(keptOut, i)), <>{o.text}{o.reason && <span className="block text-xs text-muted-foreground">{o.reason}</span>}</>, i))}</div></div>}
        {fog.length > 0 && <div><p className="mb-2 text-xs font-medium text-muted-foreground">{fogLabel}</p><div className="space-y-1.5">
          {fog.map((t, i) => row(keptFog.has(i), () => setKeptFog(flip(keptFog, i)), t, i))}</div></div>}
        <div className="flex gap-2">
          <Button onClick={() => onSubmit({ decisions: [...keptDecisions], outOfScope: [...keptOut], fog: [...keptFog] })}>{submit}</Button>
          {onRevise && <Button variant="outline" onClick={onRevise}>Revoir</Button>}
        </div>
      </div>
    </div>
  )
}

function MapSections({ f, byId }: { f: Framing; byId: Map<number, DecisionView> }) {
  const sec = (title: string, body: React.ReactNode) => <section className="mb-6"><h3 className="mb-2 text-xs font-medium text-muted-foreground">{title}</h3>{body}</section>
  const settled = f.decisions.filter((d) => d.status === 'SETTLED')
  const blocked = f.decisions.filter((d) => d.status === 'OPEN' && !f.frontier.includes(d.id))
  return (
    <>
      {sec('Destination', <p className="text-[15px]">{f.destination || '—'}</p>)}
      {f.notes && sec('Notes', <p className="text-sm">{f.notes}</p>)}
      {sec(`Décisions prises · ${settled.length}`, settled.map((d) => (
        <div key={d.id} className="mb-2.5"><p className="text-sm font-medium">{d.title}</p>
          <p className="text-sm text-muted-foreground">{d.summary} <span className="text-xs">— {d.settledByName}</span></p></div>)))}
      {sec(`Frontière · ${f.frontier.length}`, f.frontier.map((id) => <p key={id} className="mb-1.5 text-sm"><TypeBadge type={byId.get(id)!.type} /> {byId.get(id)!.title}</p>))}
      {sec(`Bloquées · ${blocked.length}`, blocked.map((d) => (
        <p key={d.id} className="mb-1.5 text-sm text-muted-foreground"><TypeBadge type={d.type} /> {d.title}
          <span className="text-xs"> ← {d.blockedBy.map((b) => byId.get(b)?.title).join(', ')}</span></p>)))}
      {sec('Brouillard', f.fog.length ? f.fog.map((i) => <p key={i.id} className="mb-1 text-sm italic text-muted-foreground">{i.text}</p>) : <p className="text-sm text-muted-foreground">vide</p>)}
      {sec('Hors périmètre', f.outOfScope.map((i) => <p key={i.id} className="mb-1 text-sm"><span className="line-through">{i.text}</span> <span className="text-xs text-muted-foreground">{i.reason}</span></p>))}
      {f.glossary.length > 0 && sec('Glossaire', f.glossary.map((t) => <p key={t.term} className="mb-1 text-sm"><b>{t.term}</b> : {t.definition}</p>))}
    </>
  )
}
