import { UserManager, WebStorageStateStore } from 'oidc-client-ts'

/** Public backend config: the Keycloak client to sign in with, or null when the backend runs the local fake user. */
export type AppConfig = { auth: { authority: string; clientId: string } | null }

let manager: UserManager | null = null

/**
 * Signs the user in before the app renders (Keycloak, authorization code + PKCE). Returns false while redirecting to
 * Keycloak. Without auth config (local profile) there is nothing to do.
 */
export async function signIn(): Promise<boolean> {
  const config: AppConfig = await fetch('/api/config').then((r) => r.json())
  if (!config.auth) return true
  manager = new UserManager({
    authority: config.auth.authority,
    client_id: config.auth.clientId,
    redirect_uri: `${window.location.origin}/`,
    post_logout_redirect_uri: `${window.location.origin}/`,
    response_type: 'code',
    scope: 'openid profile email',
    automaticSilentRenew: true,
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  })
  const params = new URLSearchParams(window.location.search)
  if (params.has('code') && params.has('state')) {
    const user = await manager.signinRedirectCallback()
    const back = typeof user.state === 'string' ? user.state : '/'
    window.history.replaceState(null, '', back)
    return true
  }
  const user = await manager.getUser()
  if (user && !user.expired) return true
  await manager.signinRedirect({ state: window.location.pathname + window.location.search })
  return false
}

/** The bearer token for API calls, or null without auth (local profile). */
export async function accessToken(): Promise<string | null> {
  if (!manager) return null
  const user = await manager.getUser()
  return user?.access_token ?? null
}

export async function signOut(): Promise<void> {
  if (manager) await manager.signoutRedirect()
}

export function canSignOut(): boolean {
  return manager !== null
}
