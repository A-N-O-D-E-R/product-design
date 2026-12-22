import { describe, expect, it } from 'vitest'
import { cssPath, parseDesign, replaceAt } from '@/lib/design'

describe('parseDesign', () => {
  it('splits the YAML tokens from the prose', () => {
    const { tokens, body } = parseDesign('---\nname: Portail\ncolors:\n  primary: "#0e7490"\n---\n\n# Système\n\nTexte.')
    expect(tokens.colors).toEqual({ primary: '#0e7490' })
    expect(body).toBe('# Système\n\nTexte.')
  })

  it('keeps everything as prose without front matter or when it is unreadable', () => {
    expect(parseDesign('# Rien').tokens).toEqual({})
    expect(parseDesign('---\ncolors: [\n---\nx').tokens).toEqual({})
  })
})

describe('mockup elements', () => {
  const page = '<!doctype html><html><body><main><p>a</p><form><p>b</p></form><p>c</p></main></body></html>'

  it('finds a picked element again in a fresh copy of the page', () => {
    const doc = new DOMParser().parseFromString(page, 'text/html')
    const c = doc.querySelectorAll('p')[2]
    const path = cssPath(c)
    expect(path).toBe('body > main:nth-of-type(1) > p:nth-of-type(2)')
    expect(new DOMParser().parseFromString(page, 'text/html').querySelector(path)?.textContent).toBe('c')
  })

  it('puts a variant in place of the element', () => {
    const next = replaceAt(page, 'body > main:nth-of-type(1) > form:nth-of-type(1)', '<style>.v1{}</style><form class="v1">B</form>')
    expect(next).toContain('<p>a</p><style>.v1{}</style><form class="v1">B</form><p>c</p>')
    expect(next!.startsWith('<!doctype html>')).toBe(true)
    expect(replaceAt(page, 'body > nav:nth-of-type(1)', '<nav/>')).toBeNull()
  })
})
