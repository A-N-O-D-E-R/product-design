import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, onTokenRequired } from '@/lib/api'

vi.mock('@/lib/auth', () => ({ accessToken: async () => 'tok' }))

function respond(status: number, body: unknown) {
  vi.stubGlobal('fetch', vi.fn(async () => new Response(body === undefined ? null : JSON.stringify(body), { status })))
}

describe('api', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('sends the bearer token and returns the JSON body', async () => {
    respond(200, { ok: true })
    await expect(api('/api/me')).resolves.toEqual({ ok: true })
    const [, init] = vi.mocked(fetch).mock.calls[0]
    expect(new Headers(init?.headers).get('Authorization')).toBe('Bearer tok')
  })

  it("throws the problem detail's message", async () => {
    respond(400, { detail: 'Jeton refusé' })
    await expect(api('/api/tokens/jira', { method: 'PUT', body: '{}' })).rejects.toThrow('Jeton refusé')
  })

  it('tells listeners which token is missing on 428', async () => {
    respond(428, { detail: 'Renseignez votre jeton Jira', tool: 'JIRA' })
    const listener = vi.fn()
    const off = onTokenRequired(listener)
    const error = (await api('/api/x').catch((e: unknown) => e)) as ApiError
    off()
    expect(error).toBeInstanceOf(ApiError)
    expect(error.tool).toBe('JIRA')
    expect(listener).toHaveBeenCalledWith('JIRA')
  })
})
