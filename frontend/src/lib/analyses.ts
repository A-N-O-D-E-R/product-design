import { queryOptions } from '@tanstack/react-query'
import { api } from '@/lib/api'

export type Severity = 'BLOCKING' | 'MAJOR' | 'MINOR'
export type Ruling = 'PENDING' | 'ACCEPTED' | 'MODIFIED' | 'REFUSED'

export type AnalysisSummary = {
  id: number
  spaceKey: string
  spaceName: string | null
  pageCount: number
  contradictionCount: number
  pendingCount: number
  createdByName: string | null
  createdAt: string
}
export type Contradiction = {
  id: number
  subject: string
  severity: Severity
  explanation: string
  proposedRule: string
  ruling: Ruling
  retainedText: string | null
  ruledByName: string | null
  ruledAt: string | null
  commentPostedAt: string | null
  excerpts: { pageId: string; quote: string }[]
}
export type AnalysisDetail = {
  id: number
  spaceKey: string
  spaceName: string | null
  overview: string
  createdByName: string | null
  createdAt: string
  pages: { pageId: string; title: string; url: string | null; truncated: boolean }[]
  contradictions: Contradiction[]
}

export const analysesQuery = queryOptions({ queryKey: ['analyses'], queryFn: () => api<AnalysisSummary[]>('/api/analyses') })
export const analysisQuery = (id: number) =>
  queryOptions({ queryKey: ['analyses', id], queryFn: () => api<AnalysisDetail>(`/api/analyses/${id}`) })

export const SEVERITY: Record<Severity, { label: string; className: string }> = {
  BLOCKING: { label: 'Bloquante', className: 'bg-red-100 text-red-800' },
  MAJOR: { label: 'Majeure', className: 'bg-orange-100 text-orange-800' },
  MINOR: { label: 'Mineure', className: 'bg-yellow-100 text-yellow-800' },
}
export const RULING_LABEL: Record<Ruling, string> = { PENDING: 'À arbitrer', ACCEPTED: 'Acceptée', MODIFIED: 'Modifiée', REFUSED: 'Refusée' }
