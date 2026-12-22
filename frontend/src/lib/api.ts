import { accessToken } from '@/lib/auth'

export type Tool = 'JIRA' | 'CONFLUENCE'

/** An API error, from the backend's problem details: detail is the message to show; tool is set on 428. */
export class ApiError extends Error {
  readonly status: number
  readonly tool?: Tool
  /** The whole problem detail, for errors that carry more (e.g. a page edited in Confluence). */
  readonly problem?: Record<string, unknown>

  constructor(status: number, message: string, tool?: Tool, problem?: Record<string, unknown>) {
    super(message)
    this.status = status
    this.tool = tool
    this.problem = problem
  }
}

type TokenRequiredListener = (tool: Tool) => void
const listeners = new Set<TokenRequiredListener>()

/** Called when an action needs a token the user has not entered (428): the layout opens the token dialog. */
export function onTokenRequired(listener: TokenRequiredListener): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await request(path, init)
  return (response.status === 204 ? undefined : await response.json()) as T
}

/** A text body (a mockup's HTML, a Markdown file). */
export async function apiText(path: string): Promise<string> {
  return (await request(path)).text()
}

/** Saves what the API answers as a file (downloads need the bearer token, so no plain link). */
export async function download(path: string, fileName: string): Promise<void> {
  const blob = await (await request(path)).blob()
  const url = URL.createObjectURL(blob)
  const a = Object.assign(document.createElement('a'), { href: url, download: fileName })
  a.click()
  URL.revokeObjectURL(url)
}

async function request(path: string, init: RequestInit = {}): Promise<Response> {
  const token = await accessToken()
  const headers = new Headers(init.headers)
  if (token) headers.set('Authorization', `Bearer ${token}`)
  if (init.body && !headers.has('Content-Type')) headers.set('Content-Type', 'application/json')
  const response = await fetch(path, { ...init, headers })
  if (response.ok) return response
  const problem = await response.json().catch(() => ({}))
  const error = new ApiError(response.status, problem.detail ?? response.statusText, problem.tool, problem)
  if (response.status === 428 && error.tool) listeners.forEach((l) => l(error.tool!))
  throw error
}
