import { useState } from 'react'
import { ChevronDown, ChevronRight } from 'lucide-react'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Markdown } from '@/components/framing/Markdown'
import { DESIGN_KINDS, type Deliverable, type Framing } from '@/lib/framing'
type Run = (path: string, body?: unknown) => void

/** The Writing phase: the plan, then each spec page or epic drafted by the agent and validated by the user. */
export function Writing({ f, run }: { f: Framing; run: Run }) {
  const current = f.current
  const reply = current?.reply
  const target = current?.deliverableId ? f.deliverables.find((d) => d.id === current.deliverableId) : undefined

  if (current?.kind === 'PLAN' && reply?.plan) {
    return <PlanChecklist key={current.id} intro={reply.intro} pages={reply.plan.pages ?? []} epics={reply.plan.epics ?? []} run={run} />
  }
  if (current && target && (current.kind === 'PAGE' || current.kind === 'EPIC')) {
    return (
      <>
        <div className="mb-3 flex items-center gap-2 text-xs text-muted-foreground"><KindBadge kind={target.kind} />{target.title}<span>· proposition {current.sequence}</span></div>
        {reply?.markdown && <div className="mb-5 rounded-xl border p-4"><Markdown text={reply.markdown} /></div>}
        {reply?.stories && (
          <ol className="mb-5 space-y-3">
            {reply.stories.map((s, i) => (
              <li key={i} className="rounded-xl border p-4 text-sm">
                <p className="font-medium">{s.title}</p>
                <p className="mt-1">{s.story}</p>
                <ul className="mt-2 list-disc pl-5 text-muted-foreground">{s.acceptance.map((a, j) => <li key={j}>{a}</li>)}</ul>
              </li>
            ))}
          </ol>
        )}
        <div className="flex gap-2">
          <Button onClick={() => run(`/deliverables/${target.id}/validate`)}>{target.kind === 'PAGE' ? 'Valider la page' : 'Valider les stories'}</Button>
          <Button variant="outline" onClick={() => run(`/deliverables/${target.id}/revise`)}>Revoir</Button>
        </div>
      </>
    )
  }
  const items = f.deliverables.filter((d) => d.kind !== 'STORY' && !DESIGN_KINDS.includes(d.kind))
  if (items.length === 0) {
    return (
      <div className="py-4 text-center">
        <h2 className="text-lg font-semibold">Rédaction</h2>
        <p className="mx-auto mt-1 max-w-md text-sm text-muted-foreground">Le cadrage est complet. Un plan propose les pages de spécification et les epics du backlog, à valider avant toute rédaction.</p>
        <Button className="mt-4" onClick={() => run('/writing/plan')}>Proposer le plan de rédaction</Button>
      </div>
    )
  }
  const next = items.find((d) => d.status === 'PLANNED')
  const done = f.phase === 'DONE'
  return (
    <>
      <h2 className="text-lg font-semibold">{done ? 'Cadrage terminé' : 'Rédaction'}</h2>
      <p className="mb-4 text-sm text-muted-foreground">
        {items.filter((d) => d.status === 'DRAFTED').length} rédigé(s) sur {items.length}.
        {!done && next && ` Suivant proposé : « ${next.title} ».`}
      </p>
      <div className="space-y-2">
        {items.map((d) => (
          <Item key={d.id} d={d} stories={f.deliverables.filter((s) => s.parentId === d.id)} proposed={d.id === next?.id && !done}
                onDraft={done ? undefined : () => run(`/deliverables/${d.id}/draft`)} />
        ))}
      </div>
      {!done && (
        <div className="mt-6 flex items-center gap-3">
          <Button variant="outline" disabled={!items.some((d) => d.status === 'DRAFTED')} onClick={() => run('/finish')}>Terminer le cadrage</Button>
          <span className="text-xs text-muted-foreground">La publication dans Confluence et Jira reste possible ensuite.</span>
        </div>
      )}
    </>
  )
}

function KindBadge({ kind }: { kind: Deliverable['kind'] }) {
  return <span className={`rounded px-1.5 py-0.5 text-[11px] font-medium ${kind === 'PAGE' ? 'bg-cyan-100 text-cyan-800' : 'bg-indigo-100 text-indigo-800'}`}>{kind === 'PAGE' ? 'Page' : 'Epic'}</span>
}

function Item({ d, stories, proposed, onDraft }: { d: Deliverable; stories: Deliverable[]; proposed: boolean; onDraft?: () => void }) {
  const [open, setOpen] = useState(false)
  const drafted = d.status === 'DRAFTED'
  return (
    <div className={`rounded-[12px] border ${proposed ? 'border-primary ring-1 ring-primary' : ''}`}>
      <div className="flex items-center gap-3 px-4 py-3">
        <button type="button" disabled={!drafted} onClick={() => setOpen(!open)} className="text-muted-foreground disabled:opacity-30" aria-label="Voir">
          {open ? <ChevronDown className="size-4" /> : <ChevronRight className="size-4" />}
        </button>
        <KindBadge kind={d.kind} />
        <div className="min-w-0 flex-1">
          <p className="truncate">{d.title}</p>
          {d.purpose && <p className="truncate text-xs text-muted-foreground">{d.purpose}</p>}
        </div>
        {drafted ? <Badge variant="secondary">{d.kind === 'EPIC' ? `${stories.length} stories` : 'Rédigée'}</Badge> : <Badge variant="outline">À rédiger</Badge>}
        {onDraft && <Button size="sm" variant={drafted ? 'ghost' : 'default'} onClick={onDraft}>{drafted ? 'Réécrire' : 'Rédiger'}</Button>}
      </div>
      {open && (
        <div className="border-t px-4 py-3">
          {d.body && <Markdown text={d.body} />}
          {stories.map((s) => (
            <div key={s.id} className="mt-3 rounded-lg border p-3 text-sm">
              <p className="font-medium">{s.title}{s.jiraKey && <span className="ml-2 text-xs text-muted-foreground">{s.jiraKey}</span>}</p>
              <div className="mt-1 text-muted-foreground"><Markdown text={s.body ?? ''} /></div>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

function PlanChecklist({ intro, pages, epics, run }: {
  intro?: string | null; pages: { ref: string; title: string; purpose?: string | null }[]; epics: { ref: string; title: string; purpose?: string | null }[]; run: Run
}) {
  const [kept, setKept] = useState(() => new Set([...pages, ...epics].map((i) => i.ref)))
  const flip = (ref: string) => setKept((k) => { const n = new Set(k); if (n.has(ref)) n.delete(ref); else n.add(ref); return n })
  const group = (label: string, list: typeof pages, kind: Deliverable['kind']) => list.length > 0 && (
    <div>
      <p className="mb-2 text-xs font-medium text-muted-foreground">{label}</p>
      <div className="space-y-1.5">
        {list.map((i) => (
          <label key={i.ref} className={`flex cursor-pointer items-start gap-3 rounded-[12px] border px-4 py-3 ${kept.has(i.ref) ? 'border-primary bg-primary/5' : ''}`}>
            <Checkbox checked={kept.has(i.ref)} onCheckedChange={() => flip(i.ref)} className="mt-0.5" />
            <span className="flex-1 text-sm"><span className="flex items-center gap-2"><KindBadge kind={kind} />{i.title}</span>
              {i.purpose && <span className="block text-xs text-muted-foreground">{i.purpose}</span>}</span>
          </label>
        ))}
      </div>
    </div>
  )
  return (
    <div>
      <h2 className="text-lg font-semibold">Plan de rédaction</h2>
      <p className="mb-5 text-sm text-muted-foreground">{intro ?? 'Décochez ce que vous ne gardez pas.'}</p>
      <div className="space-y-5">
        {group('Pages de spécification', pages, 'PAGE')}
        {group('Epics du backlog', epics, 'EPIC')}
        <div className="flex gap-2">
          <Button disabled={kept.size === 0} onClick={() => run('/writing/plan/validate', { decisions: [...kept], outOfScope: [], fog: [] })}>Valider le plan</Button>
          <Button variant="outline" onClick={() => run('/writing/plan/revise')}>Revoir</Button>
        </div>
      </div>
    </div>
  )
}
