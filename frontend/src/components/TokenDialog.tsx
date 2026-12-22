import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { api, ApiError, type Tool } from '@/lib/api'
import { meQuery, TOOL_LABEL, type TokenState } from '@/lib/me'

/** The user's own Jira and Confluence tokens: written and checked, never shown back. */
export function TokenDialog({ open, onOpenChange, focus }: { open: boolean; onOpenChange: (open: boolean) => void; focus?: Tool }) {
  const { data: me } = useQuery(meQuery)
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Jetons Atlassian</DialogTitle>
          <DialogDescription>
            Vos jetons personnels, sans portée (scope) :{' '}
            <a className="text-primary hover:underline" href="https://id.atlassian.com/manage-profile/security/api-tokens" target="_blank" rel="noreferrer">
              créer un jeton
            </a>
            . Chaque action sur Jira ou Confluence est faite en votre nom. Un jeton n'est jamais réaffiché.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-5">
          {(me?.tokens ?? []).map((state) => (
            <TokenSection key={state.tool} state={state} highlighted={focus === state.tool} defaultEmail={me?.email ?? ''} />
          ))}
        </div>
      </DialogContent>
    </Dialog>
  )
}

function TokenSection({ state, highlighted, defaultEmail }: { state: TokenState; highlighted: boolean; defaultEmail: string }) {
  const queryClient = useQueryClient()
  const [email, setEmail] = useState(state.email ?? defaultEmail)
  const [token, setToken] = useState('')
  const [editing, setEditing] = useState(!state.present)
  const refresh = () => queryClient.invalidateQueries({ queryKey: meQuery.queryKey })
  const path = `/api/tokens/${state.tool.toLowerCase()}`
  const save = useMutation({
    mutationFn: () => api<TokenState>(path, { method: 'PUT', body: JSON.stringify({ email, token }) }),
    onSuccess: () => { setToken(''); setEditing(false); refresh() },
  })
  const check = useMutation({ mutationFn: () => api<TokenState>(`${path}/check`, { method: 'POST' }), onSuccess: refresh })
  const remove = useMutation({ mutationFn: () => api<void>(path, { method: 'DELETE' }), onSuccess: () => { setEditing(true); refresh() } })
  const error = [save.error, check.error, remove.error].find((e) => e) as ApiError | undefined

  return (
    <section className={`rounded-xl border p-4 ${highlighted ? 'border-primary ring-1 ring-primary' : ''}`}>
      <div className="mb-3 flex items-center justify-between">
        <h3 className="font-medium">{TOOL_LABEL[state.tool]}</h3>
        {state.present ? (
          state.valid ? <Badge variant="secondary">{state.displayName ?? state.email}</Badge> : <Badge variant="destructive">Refusé par Atlassian</Badge>
        ) : (
          <Badge variant="outline">Non renseigné</Badge>
        )}
      </div>
      {editing ? (
        <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
          <div className="space-y-1.5">
            <Label htmlFor={`${state.tool}-email`}>E-mail du compte Atlassian</Label>
            <Input id={`${state.tool}-email`} type="email" value={email} onChange={(e) => setEmail(e.target.value)} required />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor={`${state.tool}-token`}>Jeton</Label>
            <Input id={`${state.tool}-token`} type="password" autoComplete="off" value={token} onChange={(e) => setToken(e.target.value)} required />
          </div>
          <div className="flex gap-2">
            <Button type="submit" disabled={save.isPending || !email.trim() || !token.trim()}>
              {save.isPending ? 'Vérification…' : 'Enregistrer'}
            </Button>
            {state.present && <Button type="button" variant="ghost" onClick={() => setEditing(false)}>Annuler</Button>}
          </div>
        </form>
      ) : (
        <div className="flex flex-wrap gap-2">
          <Button variant="outline" size="sm" onClick={() => check.mutate()} disabled={check.isPending}>
            {check.isPending ? 'Vérification…' : 'Vérifier'}
          </Button>
          <Button variant="outline" size="sm" onClick={() => setEditing(true)}>Remplacer</Button>
          <Button variant="ghost" size="sm" onClick={() => remove.mutate()} disabled={remove.isPending}>Supprimer</Button>
        </div>
      )}
      {error && <p role="alert" className="mt-2 text-sm text-destructive">{error.message}</p>}
    </section>
  )
}
