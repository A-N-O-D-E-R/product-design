import { parse } from 'yaml'

export type Tokens = {
  name?: string
  description?: string
  colors?: Record<string, string>
  typography?: Record<string, Record<string, string | number>>
  rounded?: Record<string, string>
  spacing?: Record<string, string>
}

/** DESIGN.md split into its YAML tokens (empty when unreadable) and the prose after them. */
export function parseDesign(markdown: string): { tokens: Tokens; body: string } {
  const m = /^---\r?\n([\s\S]*?)\r?\n---\r?\n?/.exec(markdown.trim() + '\n')
  if (!m) return { tokens: {}, body: markdown }
  let tokens: Tokens = {}
  try {
    const parsed = parse(m[1])
    if (parsed && typeof parsed === 'object') tokens = parsed as Tokens
  } catch {
    // shown as prose only
  }
  return { tokens, body: markdown.trim().slice(m[0].length).trim() }
}

export const MODE_LABEL: Record<string, string> = { operate: 'Outil', persuade: 'Convaincre', read: 'Lecture', experience: 'Expérience' }

/** The actions a picked element can get (impeccable's live vocabulary). */
export const ACTIONS = ['Plus affirmé', 'Plus sobre', 'Épurer', 'Peaufiner', 'Typographie', 'Couleur', 'Mise en page', 'Animation', 'Libre']

/** A CSS path that finds the element again in a fresh copy of the page: tag:nth-of-type steps from body. */
export function cssPath(el: Element): string {
  const steps: string[] = []
  for (let e: Element | null = el; e && e.tagName.toLowerCase() !== 'body' && e.tagName.toLowerCase() !== 'html'; e = e.parentElement) {
    const tag = e.tagName.toLowerCase()
    const index = e.parentElement ? [...e.parentElement.children].filter((c) => c.tagName === e!.tagName).indexOf(e) + 1 : 1
    steps.unshift(`${tag}:nth-of-type(${index})`)
  }
  return ['body', ...steps].join(' > ')
}

/** The page with the element at path replaced by html (a variant); null when the element is gone. */
export function replaceAt(page: string, path: string, html: string): string | null {
  const doc = new DOMParser().parseFromString(page, 'text/html')
  const el = doc.querySelector(path)
  if (!el) return null
  el.outerHTML = html
  return '<!doctype html>\n' + doc.documentElement.outerHTML
}
