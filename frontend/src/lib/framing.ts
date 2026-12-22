import { queryOptions } from '@tanstack/react-query'
import { api } from '@/lib/api'
import type { Phase } from '@/lib/projects'

export type DecisionType = 'GRILLING' | 'RESEARCH' | 'PROTOTYPE' | 'TASK'
export type DecisionStatus = 'OPEN' | 'CLAIMED' | 'SETTLED' | 'RULED_OUT'
export type RoundKind = 'MAPPING' | 'GRILLING' | 'RESEARCH' | 'PROTOTYPE' | 'TASK' | 'TASK_RESULT' | 'PLAN' | 'PAGE' | 'EPIC'
  | 'PRODUCT' | 'SURFACES' | 'BRIEF' | 'SYSTEM' | 'MOCKUP' | 'VARIANTS'
export type RoundStatus = 'OPEN' | 'ANSWERED' | 'PROPOSED' | 'UPDATE_PENDING' | 'ACCEPTED' | 'REVISED'

export type Option = { label: string; detail?: string | null; recommended?: boolean | null }
export type Question = { id: string; title: string; category?: string | null; multiple?: boolean | null; options: Option[] }
export type Source = { title: string; url?: string | null; supports?: string | null }
export type NewDecision = { ref: string; title: string; type: string; question: string; blockedBy?: string[] | null }
export type Excluded = { text: string; reason?: string | null }
export type Reply = {
  intro?: string | null
  questions?: Question[] | null
  summary?: string | null
  sources?: Source[] | null
  artifact?: string | null
  checklist?: string[] | null
  map?: { destination: string; notes?: string | null; decisions: NewDecision[]; fog?: string[] | null; outOfScope?: Excluded[] | null } | null
  mapUpdate?: { decisions?: NewDecision[] | null; outOfScope?: Excluded[] | null; fogCleared?: string[] | null } | null
  plan?: { pages?: PlanItem[] | null; epics?: PlanItem[] | null } | null
  markdown?: string | null
  stories?: { title: string; story: string; acceptance: string[] }[] | null
  surfaces?: Surface[] | null
  html?: string | null
  variants?: { label: string; html: string }[] | null
}
export type Mode = 'operate' | 'persuade' | 'read' | 'experience'
export type Surface = { ref: string; title: string; purpose?: string | null; mode: Mode }
/** The element picked in a mockup, and what to do with it. */
export type Pick = { path: string; outerHtml: string; action: string; prompt?: string | null }
export type MockupVersion = { version: number; origin: string | null; createdByName: string | null; createdAt: string }
export type DeliverableKind = 'PAGE' | 'EPIC' | 'STORY' | 'PRODUCT' | 'SURFACE' | 'SYSTEM'
export type Deliverable = {
  id: number; kind: DeliverableKind; parentId: number | null; title: string; purpose: string | null; body: string | null
  status: 'PLANNED' | 'DRAFTED'; jiraKey: string | null; mode: Mode | null; mockups: MockupVersion[]
}
export const DESIGN_KINDS: DeliverableKind[] = ['PRODUCT', 'SURFACE', 'SYSTEM']
export type PlanItem = { ref: string; title: string; purpose?: string | null }

export type DecisionView = {
  id: number
  title: string
  type: DecisionType
  status: DecisionStatus
  question: string
  summary: string | null
  artifact: string | null
  sources: Source[] | null
  blockedBy: number[]
  settledByName: string | null
  settledAt: string | null
}
export type Framing = {
  phase: Phase
  destination: string
  notes: string
  lock: { ownerName: string; mine: boolean; expiresAt: string } | null
  canDesign: boolean
  mappingStarted: boolean
  decisions: DecisionView[]
  frontier: number[]
  fog: { id: number; text: string; reason: string | null }[]
  outOfScope: { id: number; text: string; reason: string | null }[]
  glossary: { term: string; definition: string; avoid: string | null }[]
  current: {
    id: number; decisionId: number | null; deliverableId: number | null; kind: RoundKind; sequence: number; status: RoundStatus; reply: Reply
    pick: Pick | null
  } | null
  deliverables: Deliverable[]
  history: { decisionId: number; title: string; type: DecisionType; rounds: number; settledByName: string | null; settledAt: string }[]
}
export type Answer = { questionId: string; choices: number[]; other: string }

export const framingQuery = (projectId: number) =>
  queryOptions({ queryKey: ['projects', projectId, 'framing'], queryFn: () => api<Framing>(`/api/projects/${projectId}/framing`) })

export const TYPE_LABEL: Record<string, string> = { GRILLING: 'Entretien', RESEARCH: 'Recherche', PROTOTYPE: 'Ébauche', TASK: 'Tâche' }
export const TYPE_COLOR: Record<string, string> = {
  GRILLING: 'bg-violet-100 text-violet-800',
  RESEARCH: 'bg-emerald-100 text-emerald-800',
  PROTOTYPE: 'bg-amber-100 text-amber-800',
  TASK: 'bg-sky-100 text-sky-800',
}

/** The answers a round starts with: the agent's recommendations checked (one for a single-choice question). */
export function initialAnswers(questions: Question[]): Record<string, Answer> {
  return Object.fromEntries(questions.map((q) => {
    const recommended = q.options.flatMap((o, i) => (o.recommended ? [i] : []))
    return [q.id, { questionId: q.id, choices: q.multiple ? recommended : recommended.slice(0, 1), other: '' }]
  }))
}

/** Toggles an option: a single-choice question keeps one. */
export function toggle(answer: Answer, index: number, multiple: boolean): Answer {
  if (!multiple) return { ...answer, choices: [index] }
  const choices = answer.choices.includes(index) ? answer.choices.filter((c) => c !== index) : [...answer.choices, index].sort((a, b) => a - b)
  return { ...answer, choices }
}

export const isAnswered = (a: Answer | undefined) => !!a && (a.choices.length > 0 || a.other.trim().length > 0)
