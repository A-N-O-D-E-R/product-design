import { queryOptions } from '@tanstack/react-query'
import { api } from '@/lib/api'

export type Kind = 'CREATED' | 'LINKED'
export type CreationStatus = 'READY' | 'IN_PROGRESS' | 'FAILED'
export type Phase = 'MAPPING' | 'RESOLVING' | 'DESIGN' | 'WRITING' | 'DONE'

export type ProjectSummary = {
  id: number
  name: string
  kind: Kind
  creationStatus: CreationStatus
  phase: Phase
  jiraProjectKey: string | null
  confluenceSpaceKey: string | null
  createdByName: string | null
  createdAt: string
}
export type ProjectDetail = ProjectSummary & {
  description: string
  destination: string
  pages: { pageId: string; title: string; url: string | null }[]
}

export type JiraProject = { id: string; key: string; name: string }
export type Space = { id: string; key: string; name: string }
export type Page = { id: string; title: string; parentId: string | null; position: number | null; url: string }

export const projectsQuery = queryOptions({ queryKey: ['projects'], queryFn: () => api<ProjectSummary[]>('/api/projects') })
export const projectQuery = (id: number) =>
  queryOptions({ queryKey: ['projects', id], queryFn: () => api<ProjectDetail>(`/api/projects/${id}`) })

export const PHASE_LABEL: Record<Phase, string> = { MAPPING: 'Cartographie', RESOLVING: 'Parcours', DESIGN: 'Conception', WRITING: 'Rédaction', DONE: 'Terminé' }
export const KIND_LABEL: Record<Kind, string> = { CREATED: 'Projet créé', LINKED: 'Projet lié' }

export type PageNode = Page & { children: PageNode[] }

/** Builds the page tree from Confluence's flat list (parentId, position); a parent outside the list makes a root. */
export function pageTree(pages: Page[]): PageNode[] {
  const nodes = new Map(pages.map((p) => [p.id, { ...p, children: [] as PageNode[] }]))
  const roots: PageNode[] = []
  for (const node of nodes.values()) {
    const parent = node.parentId ? nodes.get(node.parentId) : undefined
    ;(parent ? parent.children : roots).push(node)
  }
  const sort = (list: PageNode[]) => {
    list.sort((a, b) => (a.position ?? 0) - (b.position ?? 0) || a.title.localeCompare(b.title))
    list.forEach((n) => sort(n.children))
  }
  sort(roots)
  return roots
}

/** Suggested Jira/Confluence key from a project name: initials of the words, else the word itself; 2 to 10 characters. */
export function suggestKey(name: string): string {
  const words = name.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toUpperCase().match(/[A-Z0-9]+/g) ?? []
  let key = words.length > 1 ? words.map((w) => w[0]).join('') : (words[0] ?? '')
  if (key.length < 2) key = words.join('')
  key = key.replace(/^[0-9]+/, '').slice(0, 10)
  return key.length >= 2 ? key : ''
}

