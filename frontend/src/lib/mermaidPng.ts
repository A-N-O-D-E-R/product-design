/** The ```mermaid blocks of a Markdown text, in order (same rule as the backend's ConfluenceStorage). */
export function mermaidSources(markdown: string): string[] {
  return [...markdown.matchAll(/^```mermaid[ \t]*\n([\s\S]*?)\n```[ \t]*$/gm)].map((m) => m[1])
}

/**
 * Each diagram as a PNG (base64, no data: prefix), drawn by the browser at publication; null when it cannot be drawn
 * (the page is then published with the source and a warning). htmlLabels false keeps plain SVG text, so the canvas
 * is not tainted.
 */
export async function mermaidPngs(markdown: string): Promise<(string | null)[]> {
  const sources = mermaidSources(markdown)
  if (sources.length === 0) return []
  const { default: mermaid } = await import('mermaid')
  const config = { startOnLoad: false, theme: 'neutral' as const, htmlLabels: false }
  mermaid.initialize(config)
  const out: (string | null)[] = []
  for (const [i, source] of sources.entries()) {
    try {
      const { svg } = await mermaid.render(`export${Date.now()}${i}`, source)
      out.push(await svgToPng(svg))
    } catch {
      out.push(null)
    }
  }
  return out
}

async function svgToPng(svg: string): Promise<string> {
  const doc = new DOMParser().parseFromString(svg, 'image/svg+xml')
  const root = doc.documentElement
  const box = root.getAttribute('viewBox')?.split(/[\s,]+/).map(Number)
  const width = box?.[2] || Number.parseFloat(root.getAttribute('width') ?? '') || 800
  const height = box?.[3] || Number.parseFloat(root.getAttribute('height') ?? '') || 600
  root.setAttribute('width', String(width))
  root.setAttribute('height', String(height))
  const data = new XMLSerializer().serializeToString(root)
  const image = new Image()
  image.src = `data:image/svg+xml;base64,${btoa(unescape(encodeURIComponent(data)))}`
  await image.decode()
  const scale = 2
  const canvas = document.createElement('canvas')
  canvas.width = Math.ceil(width * scale)
  canvas.height = Math.ceil(height * scale)
  const ctx = canvas.getContext('2d')!
  ctx.fillStyle = '#ffffff'
  ctx.fillRect(0, 0, canvas.width, canvas.height)
  ctx.scale(scale, scale)
  ctx.drawImage(image, 0, 0, width, height)
  return canvas.toDataURL('image/png').split(',')[1]
}
