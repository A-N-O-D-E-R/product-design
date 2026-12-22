import { useEffect, useId, useState } from 'react'
import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'

/** Markdown of the agent (tables, lists) with ```mermaid blocks drawn as diagrams. */
export function Markdown({ text }: { text: string }) {
  return (
    <div className="prose-sm max-w-none text-sm leading-relaxed [&_h1]:text-base [&_h1]:font-semibold [&_h2]:font-semibold [&_li]:ml-5 [&_ol]:list-decimal [&_p]:my-2 [&_table]:my-3 [&_table]:w-full [&_table]:text-[13px] [&_td]:border-b [&_td]:px-2 [&_td]:py-1.5 [&_th]:border-b [&_th]:px-2 [&_th]:py-1.5 [&_th]:text-left [&_th]:font-medium [&_th]:text-muted-foreground [&_ul]:list-disc">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        components={{
          code({ className, children }) {
            const source = String(children).replace(/\n$/, '')
            if (className === 'language-mermaid') return <Mermaid source={source} />
            return <code className="rounded bg-muted px-1 py-0.5 text-[12px]">{children}</code>
          },
          pre: ({ children }) => <>{children}</>,
        }}
      >
        {text}
      </ReactMarkdown>
    </div>
  )
}

/** A Mermaid diagram, checked with mermaid.parse; an invalid one is shown as source ("diagramme invalide"). */
export function Mermaid({ source }: { source: string }) {
  const id = useId().replace(/[^a-zA-Z0-9]/g, '')
  const [svg, setSvg] = useState<string>()
  const [invalid, setInvalid] = useState(false)
  useEffect(() => {
    let cancelled = false
    import('mermaid').then(async ({ default: mermaid }) => {
      // htmlLabels false: plain SVG text, which the PNG export for Confluence needs. Mermaid 13 keeps htmlLabels as an
      // alias (of "html") but no longer types it: passed through a variable.
      const config = { startOnLoad: false, theme: 'neutral' as const, htmlLabels: false }
      mermaid.initialize(config)
      try {
        await mermaid.parse(source)
        const { svg } = await mermaid.render(`m${id}`, source)
        if (!cancelled) setSvg(svg)
      } catch {
        if (!cancelled) setInvalid(true)
      }
    }).catch(() => { if (!cancelled) setInvalid(true) })
    return () => { cancelled = true }
  }, [id, source])
  if (invalid) {
    return (
      <div className="my-3 rounded-lg border border-amber-300 bg-amber-50 p-3">
        <p className="mb-1 text-xs font-medium text-amber-900">Diagramme invalide : demandez une correction avec « Revoir ».</p>
        <pre className="overflow-auto text-xs">{source}</pre>
      </div>
    )
  }
  return svg
    ? <div className="my-3 flex justify-center [&_svg]:max-h-96 [&_svg]:max-w-full" dangerouslySetInnerHTML={{ __html: svg }} />
    : <p className="my-3 text-xs text-muted-foreground">Diagramme…</p>
}
