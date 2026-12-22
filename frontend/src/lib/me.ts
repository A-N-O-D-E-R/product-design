import { queryOptions } from '@tanstack/react-query'
import { api, type Tool } from '@/lib/api'

export type TokenState = { tool: Tool; present: boolean; valid: boolean; email: string | null; displayName: string | null }
export type Me = { sub: string; username: string; name: string; email: string | null; admin: boolean; tokens: TokenState[] }

export const meQuery = queryOptions({ queryKey: ['me'], queryFn: () => api<Me>('/api/me') })

export const TOOL_LABEL: Record<Tool, string> = { JIRA: 'Jira', CONFLUENCE: 'Confluence' }
