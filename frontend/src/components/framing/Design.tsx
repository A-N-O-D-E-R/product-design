import { useState } from 'react'
import { ChevronDown, ChevronRight, Download, LayoutTemplate } from 'lucide-react'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Markdown } from '@/components/framing/Markdown'
import { MockupStudio } from '@/components/framing/Mockup'
import { RoundForm } from '@/components/framing/RoundForm'
import { download } from '@/lib/api'
import { MODE_LABEL, parseDesign } from '@/lib/design'
import type { Deliverable, Framing, Surface } from '@/lib/framing'

type Run = (path: string, body?: unknown) => void

const KIND_LABEL: Record<string, string> = { PRODUCT: 'Produit', SURFACE: 'Surface', SYSTEM: 'Système' }

/**
 * The Design phase (from impeccable): the Product (PRODUCT.md), the surfaces and their briefs, the design System
 * (DESIGN.md), and on demand a live mockup of each briefed surface. Optional: it can be skipped to Writing.
 */
export function Design({ projectId, f, run, studio, setStudio }: {
  projectId: number; f: Framing; run: Run; studio: number | null; setStudio: (id: number | null) => void
}) {
  const current = f.current
  const reply = current?.reply
  const byId = new Map(f.deliverables.map((d) => [d.id, d]))
  const target = current?.deliverableId ? byId.get(current.deliverableId) : undefined
  const product = f.deliverables.find((d) => d.kind === 'PRODUCT')
  const surfaces = f.deliverables.filter((d) => d.kind === 'SURFACE')
  const system = f.deliverables.find((d) => d.kind === 'SYSTEM')

  const studioSurface = current?.kind === 'VARIANTS' && target ? target : studio !== null ? byId.get(studio) : undefined
  if (studioSurface) {
    return <MockupStudio projectId={projectId} surface={studioSurface} current={current} run={run} onClose={() => setStudio(null)} />
  }
  const crumb = target && (
    <div className="mb-3 flex items-center gap-2 text-xs text-muted-foreground"><KindBadge d={target} />{target.title}
      {current && <span>· échange {current.sequence}</span>}</div>
  )
  if (current?.status === 'OPEN' && reply?.questions) {
    return <>{crumb}<RoundForm key={current.id} intro={reply.intro} questions={reply.questions}
                               onSubmit={(answers) => run(`/rounds/${current.id}/answers`, { answers })} /></>
  }
  if (current?.kind === 'SURFACES' && reply?.surfaces) {
    return <SurfacesChecklist key={current.id} intro={reply.intro} surfaces={reply.surfaces} run={run} />
  }
  if (current && target && reply?.markdown) {
    const label = target.kind === 'PRODUCT' ? 'le produit' : target.kind === 'SYSTEM' ? 'le système' : 'le brief'
    return (
      <>
        {crumb}
        <h2 className="mb-3 text-lg font-semibold">{target.kind === 'PRODUCT' ? 'PRODUCT.md proposé' : target.kind === 'SYSTEM' ? 'DESIGN.md proposé' : 'Brief proposé'}</h2>
        {target.kind === 'SYSTEM' ? <SystemView markdown={reply.markdown} /> : <div className="mb-5 rounded-xl border p-4"><Markdown text={reply.markdown} /></div>}
        <div className="mt-5 flex gap-2">
          <Button onClick={() => run(`/deliverables/${target.id}/validate`)}>Valider {label}</Button>
          <Button variant="outline" onClick={() => run(`/deliverables/${target.id}/revise`)}>Revoir</Button>
        </div>
      </>
    )
  }
  if (current) return <p className="text-sm text-muted-foreground">État inattendu : rechargez la page.</p>

  if (!product) {
    return (
      <div className="py-4 text-center">
        <h2 className="text-lg font-semibold">Conception</h2>
        <p className="mx-auto mt-1 max-w-lg text-sm text-muted-foreground">
          Le produit, puis un brief par écran principal, puis le système de design, avec des maquettes à affiner en direct.
          Spécifications et stories s'appuieront dessus. Sans interface, passez directement à la rédaction.
        </p>
        <div className="mt-4 flex justify-center gap-2">
          <Button onClick={() => run('/design/product')}>Démarrer la conception</Button>
          <Button variant="outline" onClick={() => run('/writing')}>Passer la conception</Button>
        </div>
      </div>
    )
  }

  const productDone = product.status === 'DRAFTED'
  const briefed = surfaces.filter((s) => s.status === 'DRAFTED')
  const next = !productDone ? product : surfaces.find((s) => s.status === 'PLANNED') ?? (system?.status === 'PLANNED' && briefed.length ? system : undefined)
  const file = (path: string, name: string) => download(`/api/projects/${projectId}/framing/design/${path}`, name)
  return (
    <>
      <h2 className="text-lg font-semibold">Conception</h2>
      <p className="mb-4 text-sm text-muted-foreground">
        {productDone ? `${briefed.length} brief(s) validé(s) sur ${surfaces.length}.` : 'Commencez par le produit.'}
        {next && ` Suivant proposé : « ${next.title} ».`}
      </p>
      <div className="space-y-2">
        <Row d={product} proposed={next?.id === product.id} action={productDone ? 'Reprendre' : 'Continuer'} onAction={() => run(`/deliverables/${product.id}/draft`)}
             extra={productDone && <Button size="sm" variant="ghost" onClick={() => file('product.md', 'PRODUCT.md')}><Download />PRODUCT.md</Button>} />
        {productDone && surfaces.length === 0 && (
          <div className="rounded-[12px] border border-dashed px-4 py-4 text-center">
            <p className="text-sm text-muted-foreground">Les écrans, pages ou parcours principaux, chacun avec son brief.</p>
            <Button className="mt-3" onClick={() => run('/design/surfaces')}>Proposer les surfaces</Button>
          </div>
        )}
        {surfaces.map((s) => (
          <Row key={s.id} d={s} proposed={next?.id === s.id} action={s.status === 'DRAFTED' ? 'Revoir le brief' : 'Concevoir'}
               onAction={() => run(`/deliverables/${s.id}/draft`)}
               extra={s.status === 'DRAFTED' && (
                 <Button size="sm" variant="outline" onClick={() => setStudio(s.id)}>
                   <LayoutTemplate />{s.mockups.length ? `Maquette v${s.mockups.at(-1)!.version}` : 'Voir la maquette'}
                 </Button>
               )} />
        ))}
        {system && (
          <Row d={system} proposed={next?.id === system.id} action={system.status === 'DRAFTED' ? 'Revoir' : 'Proposer'}
               disabled={briefed.length === 0} onAction={() => run(`/deliverables/${system.id}/draft`)}
               extra={system.status === 'DRAFTED' && <Button size="sm" variant="ghost" onClick={() => file('design.md', 'DESIGN.md')}><Download />DESIGN.md</Button>} />
        )}
      </div>
      <div className="mt-6 flex flex-wrap items-center gap-3">
        <Button variant="outline" onClick={() => run('/writing')}>Passer à la rédaction</Button>
        {surfaces.length > briefed.length && (
          <span className="text-xs text-muted-foreground">Sans brief : {surfaces.filter((s) => s.status !== 'DRAFTED').map((s) => s.title).join(', ')}.</span>
        )}
      </div>
    </>
  )
}

function KindBadge({ d }: { d: Deliverable }) {
  return (
    <span className="rounded bg-teal-100 px-1.5 py-0.5 text-[11px] font-medium text-teal-800">
      {KIND_LABEL[d.kind]}{d.mode ? ` · ${MODE_LABEL[d.mode] ?? d.mode}` : ''}
    </span>
  )
}

function Row({ d, proposed, action, onAction, disabled, extra }: {
  d: Deliverable; proposed: boolean; action: string; onAction: () => void; disabled?: boolean; extra?: React.ReactNode
}) {
  const [open, setOpen] = useState(false)
  const drafted = d.status === 'DRAFTED'
  return (
    <div className={`rounded-[12px] border ${proposed ? 'border-primary ring-1 ring-primary' : ''}`}>
      <div className="flex flex-wrap items-center gap-3 px-4 py-3">
        <button type="button" disabled={!drafted} onClick={() => setOpen(!open)} className="text-muted-foreground disabled:opacity-30" aria-label="Voir">
          {open ? <ChevronDown className="size-4" /> : <ChevronRight className="size-4" />}
        </button>
        <KindBadge d={d} />
        <div className="min-w-0 flex-1">
          <p className="truncate">{d.title}</p>
          {d.purpose && <p className="truncate text-xs text-muted-foreground">{d.purpose}</p>}
        </div>
        {drafted ? <Badge variant="secondary">Validé</Badge> : <Badge variant="outline">À faire</Badge>}
        {extra}
        <Button size="sm" variant={drafted ? 'ghost' : 'default'} disabled={disabled} onClick={onAction}>{action}</Button>
      </div>
      {open && d.body && (
        <div className="border-t px-4 py-3">{d.kind === 'SYSTEM' ? <SystemView markdown={d.body} /> : <Markdown text={d.body} />}</div>
      )}
    </div>
  )
}

/** DESIGN.md: a preview of the tokens (swatches, type samples, radii, spacing), then the prose. */
export function SystemView({ markdown }: { markdown: string }) {
  const { tokens, body } = parseDesign(markdown)
  const colors = Object.entries(tokens.colors ?? {})
  const type = Object.entries(tokens.typography ?? {})
  const scale = (name: string, values?: Record<string, string>) => values && Object.keys(values).length > 0 && (
    <div>
      <p className="mb-2 text-xs font-medium text-muted-foreground">{name}</p>
      <div className="flex flex-wrap items-end gap-3">
        {Object.entries(values).map(([k, v]) => (
          <div key={k} className="text-center text-[11px] text-muted-foreground">
            {name === 'Rayons'
              ? <div className="mb-1 size-10 border-2 border-foreground/40 bg-muted" style={{ borderRadius: v }} />
              : <div className="mb-1 h-3 bg-primary/60" style={{ width: v }} />}
            {k} · {v}
          </div>
        ))}
      </div>
    </div>
  )
  return (
    <div className="space-y-5">
      {colors.length > 0 && (
        <div>
          <p className="mb-2 text-xs font-medium text-muted-foreground">Couleurs</p>
          <div className="grid grid-cols-[repeat(auto-fill,minmax(110px,1fr))] gap-2">
            {colors.map(([k, v]) => (
              <div key={k} className="overflow-hidden rounded-lg border text-xs">
                <div className="h-12" style={{ background: v }} />
                <div className="px-2 py-1.5"><p className="truncate font-medium">{k}</p><p className="text-muted-foreground">{v}</p></div>
              </div>
            ))}
          </div>
        </div>
      )}
      {type.length > 0 && (
        <div>
          <p className="mb-2 text-xs font-medium text-muted-foreground">Typographie</p>
          <div className="divide-y rounded-lg border">
            {type.map(([k, t]) => (
              <div key={k} className="flex items-baseline gap-4 px-3 py-2">
                <span className="w-16 shrink-0 text-xs text-muted-foreground">{k}</span>
                <span className="min-w-0 flex-1 truncate" style={{
                  fontFamily: String(t.fontFamily ?? ''), fontWeight: t.fontWeight as number | undefined, letterSpacing: t.letterSpacing as string | undefined,
                  fontSize: `min(${t.fontSize ?? '1rem'}, 2.25rem)`, lineHeight: 1.2,
                }}>Le portail des fournisseurs</span>
                <span className="hidden shrink-0 text-[11px] text-muted-foreground sm:block">{String(t.fontFamily ?? '').split(',')[0]} {t.fontSize} {t.fontWeight}</span>
              </div>
            ))}
          </div>
        </div>
      )}
      {scale('Rayons', tokens.rounded)}
      {scale('Espacements', tokens.spacing)}
      <div className="rounded-xl border p-4"><Markdown text={body} /></div>
    </div>
  )
}

function SurfacesChecklist({ intro, surfaces, run }: { intro?: string | null; surfaces: Surface[]; run: Run }) {
  const [kept, setKept] = useState(() => new Set(surfaces.map((s) => s.ref)))
  const flip = (ref: string) => setKept((k) => { const n = new Set(k); if (n.has(ref)) n.delete(ref); else n.add(ref); return n })
  return (
    <div>
      <h2 className="text-lg font-semibold">Surfaces proposées</h2>
      <p className="mb-5 text-sm text-muted-foreground">{intro ?? 'Décochez ce que vous ne gardez pas.'}</p>
      <div className="space-y-1.5">
        {surfaces.map((s) => (
          <label key={s.ref} className={`flex cursor-pointer items-start gap-3 rounded-[12px] border px-4 py-3 ${kept.has(s.ref) ? 'border-primary bg-primary/5' : ''}`}>
            <Checkbox checked={kept.has(s.ref)} onCheckedChange={() => flip(s.ref)} className="mt-0.5" />
            <span className="flex-1 text-sm"><span className="flex items-center gap-2">
              <span className="rounded bg-teal-100 px-1.5 py-0.5 text-[11px] font-medium text-teal-800">{MODE_LABEL[s.mode] ?? s.mode}</span>{s.title}</span>
              {s.purpose && <span className="block text-xs text-muted-foreground">{s.purpose}</span>}</span>
          </label>
        ))}
      </div>
      <div className="mt-5 flex gap-2">
        <Button disabled={kept.size === 0} onClick={() => run('/design/surfaces/validate', { decisions: [...kept], outOfScope: [], fog: [] })}>Valider les surfaces</Button>
        <Button variant="outline" onClick={() => run('/design/surfaces/revise')}>Revoir</Button>
      </div>
    </div>
  )
}
