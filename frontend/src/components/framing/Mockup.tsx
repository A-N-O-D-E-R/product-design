import { useEffect, useRef, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight, Crosshair, Download, Monitor, RefreshCw, Smartphone, X } from 'lucide-react'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { apiText, download } from '@/lib/api'
import { ACTIONS, cssPath, replaceAt } from '@/lib/design'
import type { Deliverable, Framing } from '@/lib/framing'

type Run = (path: string, body?: unknown) => void

const HIGHLIGHT = '[data-dz-hover]{outline:2px solid #06b6d4 !important;outline-offset:2px;cursor:crosshair !important}'
  + '[data-dz-picked]{outline:3px solid #0891b2 !important;outline-offset:2px}'

/**
 * A surface's mockup, live: the page in a sandboxed iframe (no script runs in it), element picking, variants of the
 * picked element cycled in place, and the versions.
 */
export function MockupStudio({ projectId, surface, current, run, onClose }: {
  projectId: number; surface: Deliverable; current: Framing['current']; run: Run; onClose: () => void
}) {
  const latest = surface.mockups.at(-1)?.version
  const [shown, setShown] = useState<number | undefined>(undefined)
  const version = shown ?? latest
  const base = `/api/projects/${projectId}/framing/deliverables/${surface.id}/mockup`
  const page = useQuery({
    queryKey: ['projects', projectId, 'mockup', surface.id, version],
    queryFn: () => apiText(`${base}?version=${version}`),
    enabled: version !== undefined,
    staleTime: Infinity,
  })
  const [mobile, setMobile] = useState(false)
  const variants = current?.kind === 'VARIANTS' && current.deliverableId === surface.id ? current : null

  if (latest === undefined) {
    return (
      <Shell title={surface.title} onClose={onClose}>
        <div className="py-10 text-center">
          <p className="mx-auto max-w-md text-sm text-muted-foreground">La maquette est une page construite à partir du brief et du système de design. Cliquez ensuite un élément pour en demander des variantes.</p>
          <Button className="mt-4" onClick={() => run(`/deliverables/${surface.id}/mockup`)}>Générer la maquette</Button>
        </div>
      </Shell>
    )
  }
  if (page.isPending) return <Shell title={surface.title} onClose={onClose}><p className="flex items-center gap-2 text-sm text-muted-foreground"><Spinner />Chargement de la maquette…</p></Shell>
  if (page.error) return <Shell title={surface.title} onClose={onClose}><p className="text-sm text-destructive">{page.error.message}</p></Shell>

  const widthToggle = (
    <div className="flex rounded-lg border p-0.5">
      <button type="button" aria-pressed={!mobile} onClick={() => setMobile(false)} className={`rounded-md px-2 py-1 ${!mobile ? 'bg-muted' : ''}`} aria-label="Bureau"><Monitor className="size-4" /></button>
      <button type="button" aria-pressed={mobile} onClick={() => setMobile(true)} className={`rounded-md px-2 py-1 ${mobile ? 'bg-muted' : ''}`} aria-label="Mobile"><Smartphone className="size-4" /></button>
    </div>
  )
  if (variants) {
    return <Variants key={variants.id} surface={surface} page={page.data} round={variants} mobile={mobile} widthToggle={widthToggle} run={run} />
  }
  return (
    <Live surface={surface} page={page.data} version={version!} latest={latest} mobile={mobile} widthToggle={widthToggle}
          onShow={setShown} run={run} onClose={onClose}
          onDownload={() => download(`${base}?download=true&version=${version}`, `maquette-${slug(surface.title)}-v${version}.html`)} />
  )
}

function Shell({ title, onClose, toolbar, children }: { title: string; onClose?: () => void; toolbar?: React.ReactNode; children: React.ReactNode }) {
  return (
    <div>
      <div className="mb-4 flex flex-wrap items-center gap-3">
        <h2 className="flex-1 text-lg font-semibold">Maquette · {title}</h2>
        {toolbar}
        {onClose && <Button size="sm" variant="ghost" onClick={onClose}><X />Fermer</Button>}
      </div>
      {children}
    </div>
  )
}

function Frame({ html, mobile, frameRef, onLoad }: { html: string; mobile: boolean; frameRef?: React.Ref<HTMLIFrameElement>; onLoad?: () => void }) {
  return (
    <div className="overflow-hidden rounded-xl border bg-muted/40">
      <iframe ref={frameRef} title="Maquette" srcDoc={html} sandbox="allow-same-origin" onLoad={onLoad}
              className={`mx-auto block h-[640px] bg-white ${mobile ? 'w-[390px] border-x' : 'w-full'}`} />
    </div>
  )
}

/** The current (or an earlier) version; pick an element, choose an action, ask for variants. */
function Live({ surface, page, version, latest, mobile, widthToggle, onShow, run, onClose, onDownload }: {
  surface: Deliverable; page: string; version: number; latest: number; mobile: boolean; widthToggle: React.ReactNode
  onShow: (v: number | undefined) => void; run: Run; onClose: () => void; onDownload: () => void
}) {
  const frame = useRef<HTMLIFrameElement>(null)
  const [loads, setLoads] = useState(0)
  const [picking, setPicking] = useState(false)
  const [picked, setPicked] = useState<{ path: string; outerHtml: string; label: string } | null>(null)
  const [action, setAction] = useState(ACTIONS[0])
  const [prompt, setPrompt] = useState('')
  const old = version !== latest

  useEffect(() => {
    const doc = frame.current?.contentDocument
    if (!doc || !picking) return
    const style = doc.createElement('style')
    style.textContent = HIGHLIGHT
    doc.head.appendChild(style)
    let hovered: Element | null = null
    const over = (e: MouseEvent) => {
      hovered?.removeAttribute('data-dz-hover')
      hovered = e.target instanceof doc.defaultView!.Element && e.target !== doc.body && e.target !== doc.documentElement ? e.target : null
      hovered?.setAttribute('data-dz-hover', '')
    }
    const click = (e: MouseEvent) => {
      e.preventDefault()
      e.stopPropagation()
      if (!hovered) return
      doc.querySelectorAll('[data-dz-picked]').forEach((x) => x.removeAttribute('data-dz-picked'))
      const clone = hovered.cloneNode(true) as Element
      clone.removeAttribute('data-dz-hover')
      hovered.setAttribute('data-dz-picked', '')
      const text = (hovered.textContent ?? '').trim().replace(/\s+/g, ' ')
      setPicked({ path: cssPath(hovered), outerHtml: clone.outerHTML, label: `<${hovered.tagName.toLowerCase()}>${text ? ` « ${text.slice(0, 50)}${text.length > 50 ? '…' : ''} »` : ''}` })
    }
    doc.addEventListener('mouseover', over)
    doc.addEventListener('click', click, true)
    return () => {
      doc.removeEventListener('mouseover', over)
      doc.removeEventListener('click', click, true)
      hovered?.removeAttribute('data-dz-hover')
      style.remove()
    }
  }, [picking, loads])

  const toolbar = (
    <>
      {widthToggle}
      <select aria-label="Version" value={version} onChange={(e) => { setPicked(null); onShow(Number(e.target.value) === latest ? undefined : Number(e.target.value)) }}
              className="h-8 rounded-lg border bg-background px-2 text-sm">
        {[...surface.mockups].reverse().map((m) => <option key={m.version} value={m.version}>v{m.version} · {m.origin ?? ''}</option>)}
      </select>
      <Button size="sm" variant="outline" onClick={onDownload}><Download />HTML</Button>
    </>
  )
  return (
    <Shell title={surface.title} onClose={onClose} toolbar={toolbar}>
      {old ? (
        <div className="mb-3 flex items-center justify-between gap-3 rounded-lg border border-amber-300 bg-amber-50 px-4 py-2 text-sm text-amber-950">
          Version {version}, antérieure à la version courante (v{latest}).
          <Button size="sm" onClick={() => { run(`/deliverables/${surface.id}/mockup/restore?version=${version}`); onShow(undefined) }}>Restaurer cette version</Button>
        </div>
      ) : (
        <div className="mb-3 flex flex-wrap items-center gap-2">
          <Button size="sm" variant={picking ? 'default' : 'outline'} onClick={() => { setPicking(!picking); if (picking) setPicked(null) }}>
            <Crosshair />{picking ? 'Sélection active' : 'Choisir un élément'}
          </Button>
          <span className="text-xs text-muted-foreground">{picking ? 'Survolez puis cliquez un élément de la maquette.' : 'Pour demander des variantes d\'une partie de la page.'}</span>
          <span className="flex-1" />
          <Button size="sm" variant="ghost" onClick={() => run(`/deliverables/${surface.id}/mockup`)}><RefreshCw />Régénérer</Button>
        </div>
      )}
      {picked && (
        <div className="mb-3 space-y-3 rounded-xl border border-primary/40 bg-primary/5 p-4">
          <p className="text-sm"><span className="text-muted-foreground">Élément :</span> <code className="text-[13px]">{picked.label}</code></p>
          <div className="flex flex-wrap gap-1.5" role="radiogroup" aria-label="Action">
            {ACTIONS.map((a) => (
              <button key={a} type="button" role="radio" aria-checked={action === a} onClick={() => setAction(a)}
                      className={`rounded-full border px-3 py-1 text-sm transition ${action === a ? 'border-primary bg-primary text-primary-foreground' : 'bg-background hover:bg-muted'}`}>{a}</button>
            ))}
          </div>
          <div className="flex gap-2">
            <Input placeholder={action === 'Libre' ? 'Ce que vous voulez (obligatoire)' : 'Précision (facultatif), ex. « garder le cyan »'} value={prompt} onChange={(e) => setPrompt(e.target.value)} />
            <Button disabled={action === 'Libre' && !prompt.trim()}
                    onClick={() => run(`/deliverables/${surface.id}/variants`, { path: picked.path, outerHtml: picked.outerHtml, action, prompt })}>
              Proposer 3 variantes
            </Button>
          </div>
        </div>
      )}
      <Frame html={page} mobile={mobile} frameRef={frame} onLoad={() => setLoads((n) => n + 1)} />
    </Shell>
  )
}

/** The variants of the picked element, each shown in place in the page; keep one or abandon. */
/** Shown while the Variants round waits: no closing, keep one or abandon. */
function Variants({ surface, page, round, mobile, widthToggle, run }: {
  surface: Deliverable; page: string; round: NonNullable<Framing['current']>; mobile: boolean; widthToggle: React.ReactNode; run: Run
}) {
  const variants = round.reply.variants ?? []
  const [index, setIndex] = useState(0)
  const composed = variants.map((v) => (round.pick ? replaceAt(page, round.pick.path, v.html) : null))
  const html = composed[index]
  const discard = <Button variant="outline" onClick={() => run(`/deliverables/${surface.id}/variants/discard`)}>Abandonner</Button>
  return (
    <Shell title={surface.title} toolbar={widthToggle}>
      {round.reply.intro && <p className="mb-3 text-sm text-muted-foreground">{round.reply.intro}</p>}
      <div className="mb-3 flex flex-wrap items-center gap-2">
        <span className="text-sm text-muted-foreground">{round.pick?.action}</span>
        <div className="flex items-center gap-1 rounded-lg border p-0.5">
          <button type="button" aria-label="Variante précédente" onClick={() => setIndex((index + variants.length - 1) % variants.length)} className="rounded-md p-1 hover:bg-muted"><ChevronLeft className="size-4" /></button>
          <span className="min-w-56 px-2 text-center text-sm" aria-live="polite"><b>{index + 1}/{variants.length}</b> · {variants[index]?.label}</span>
          <button type="button" aria-label="Variante suivante" onClick={() => setIndex((index + 1) % variants.length)} className="rounded-md p-1 hover:bg-muted"><ChevronRight className="size-4" /></button>
        </div>
        <span className="flex-1" />
        <Button disabled={!html} onClick={() => run(`/deliverables/${surface.id}/variants/keep`, { choice: index, html })}>Garder cette variante</Button>
        {discard}
      </div>
      {html
        ? <Frame key={index} html={html} mobile={mobile} />
        : <p className="rounded-lg border border-destructive/30 bg-destructive/5 p-3 text-sm text-destructive">L'élément choisi est introuvable dans la maquette : abandonnez ces variantes.</p>}
    </Shell>
  )
}

const slug = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
