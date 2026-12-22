/**
 * A mockup page as a PNG (base64, no data: prefix), drawn by the browser at publication: the page is laid out in a
 * hidden sandboxed iframe to measure it, then drawn through an SVG foreignObject. External resources (web fonts) are
 * not loaded in that image: fallback fonts are used. Null when it cannot be drawn (the page is published with the HTML
 * attached and a warning).
 */
export async function mockupPng(html: string, width = 1280): Promise<string | null> {
  const frame = document.createElement('iframe')
  frame.setAttribute('sandbox', 'allow-same-origin')
  frame.style.cssText = `position:fixed;left:-20000px;top:0;width:${width}px;height:50px;border:0`
  try {
    const loaded = new Promise((resolve) => { frame.onload = resolve })
    frame.srcdoc = html
    document.body.appendChild(frame)
    await loaded
    const doc = frame.contentDocument
    if (!doc) return null
    // A short frame, so scrollHeight is the content's height and not the viewport's.
    const height = Math.min(Math.max(doc.documentElement.scrollHeight, 400), 4000)
    const view = doc.defaultView!
    const transparent = (c: string) => c === 'transparent' || c === 'rgba(0, 0, 0, 0)'
    const bodyBg = view.getComputedStyle(doc.body).backgroundColor
    const htmlBg = view.getComputedStyle(doc.documentElement).backgroundColor
    const background = !transparent(htmlBg) ? htmlBg : !transparent(bodyBg) ? bodyBg : '#ffffff'
    const xhtml = new XMLSerializer().serializeToString(doc.documentElement)
    const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}"><foreignObject x="0" y="0" width="100%" height="100%">${xhtml}</foreignObject></svg>`
    const image = new Image()
    image.src = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`
    await image.decode()
    const canvas = document.createElement('canvas')
    canvas.width = width
    canvas.height = height
    const ctx = canvas.getContext('2d')!
    ctx.fillStyle = background
    ctx.fillRect(0, 0, width, height)
    ctx.drawImage(image, 0, 0, width, height)
    return canvas.toDataURL('image/png').split(',')[1]
  } catch {
    return null
  } finally {
    frame.remove()
  }
}
