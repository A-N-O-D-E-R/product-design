import { useMemo, useState } from 'react'
import { createFileRoute, useNavigate } from '@tanstack/react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Page, TopBar } from '@/components/PageHeader'
import { PageTree } from '@/components/PageTree'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Spinner } from '@/components/ui/spinner'
import { Textarea } from '@/components/ui/textarea'
import { api } from '@/lib/api'
import { pageTree, suggestKey, type JiraProject, type Page as ConfluencePage, type ProjectDetail, type Space } from '@/lib/projects'

export const Route = createFileRoute('/projets/nouveau')({ component: NewProject })

type CanCreate = { allowed: boolean; reasons: string[] }

function NewProject() {
  const canCreate = useQuery({ queryKey: ['projects', 'can-create'], queryFn: () => api<CanCreate>('/api/projects/can-create') })
  const [mode, setMode] = useState<'create' | 'link' | null>(null)
  const current = mode ?? (canCreate.data?.allowed ? 'create' : 'link')
  return (
    <>
      <TopBar trail={['Projets', 'Nouveau projet']} />
      <Page title="Nouveau projet">
        <div className="mb-6 grid gap-3 sm:grid-cols-2">
          <ModeCard active={current === 'create'} disabled={!canCreate.data?.allowed} onClick={() => setMode('create')}
                    title="Créer depuis le modèle" text="Un projet Jira et un espace Confluence neufs, configurés comme le modèle." />
          <ModeCard active={current === 'link'} onClick={() => setMode('link')}
                    title="Lier un projet existant" text="Un projet Jira et des pages Confluence existants : rien n'est créé." />
        </div>
        {canCreate.data && !canCreate.data.allowed && (
          <div className="mb-6 rounded-xl border border-amber-300 bg-amber-50 p-4 text-sm text-amber-950">
            <p className="font-medium">Votre compte ne peut pas créer de projet :</p>
            <ul className="mt-1 list-disc pl-5">{canCreate.data.reasons.map((r) => <li key={r}>{r}</li>)}</ul>
            <p className="mt-2">Vous pouvez lier un projet existant.</p>
          </div>
        )}
        {current === 'create' && canCreate.data?.allowed ? <CreateForm /> : <LinkForm />}
      </Page>
    </>
  )
}

function ModeCard({ active, disabled, onClick, title, text }: { active: boolean; disabled?: boolean; onClick: () => void; title: string; text: string }) {
  return (
    <button type="button" disabled={disabled} onClick={onClick}
            className={`rounded-xl border p-4 text-left transition ${active ? 'border-primary bg-primary/5 ring-1 ring-primary' : 'hover:bg-muted/50'} ${disabled ? 'cursor-not-allowed opacity-50' : ''}`}>
      <p className="font-medium">{title}</p>
      <p className="mt-1 text-sm text-muted-foreground">{text}</p>
    </button>
  )
}

function CreateForm() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [key, setKey] = useState('')
  const [keyEdited, setKeyEdited] = useState(false)
  const create = useMutation({
    mutationFn: () => api<ProjectDetail>('/api/projects', { method: 'POST', body: JSON.stringify({ name, description, key }) }),
    onSuccess: (project) => {
      queryClient.invalidateQueries({ queryKey: ['projects'] })
      navigate({ to: '/projets/$projectId', params: { projectId: String(project.id) } })
    },
  })
  return (
    <form className="space-y-6" onSubmit={(e) => { e.preventDefault(); create.mutate() }}>
      <Card>
        <CardContent className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="name">Nom</Label>
            <Input id="name" value={name} required onChange={(e) => { setName(e.target.value); if (!keyEdited) setKey(suggestKey(e.target.value)) }} />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="key">Clé</Label>
            <Input id="key" value={key} required maxLength={10} className="w-40 font-mono uppercase"
                   onChange={(e) => { setKeyEdited(true); setKey(e.target.value.toUpperCase()) }} />
            <p className="text-xs text-muted-foreground">Clé du projet Jira et de l'espace Confluence : 2 à 10 lettres ou chiffres.</p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="description">Description</Label>
            <Textarea id="description" value={description} onChange={(e) => setDescription(e.target.value)} rows={3}
                      placeholder="Le besoin en quelques phrases : il sert de point de départ au cadrage." />
          </div>
        </CardContent>
      </Card>
      {create.error && <p role="alert" className="text-sm text-destructive">{create.error.message}</p>}
      <Button type="submit" disabled={!name.trim() || key.length < 2 || create.isPending}>{create.isPending ? 'Vérification…' : 'Créer le projet'}</Button>
    </form>
  )
}

const SELECT = 'h-9 w-full rounded-md border border-input bg-transparent px-2.5 text-sm shadow-xs focus-visible:ring-[3px] focus-visible:ring-ring/50 focus-visible:outline-none'

/** Link an existing Jira project and pages of a Confluence space. */
function LinkForm() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [jiraKey, setJiraKey] = useState('')
  const [spaceKey, setSpaceKey] = useState('')
  const [selected, setSelected] = useState<Set<string>>(new Set())

  const jiraProjects = useQuery({ queryKey: ['jira', 'projects'], queryFn: () => api<JiraProject[]>('/api/jira/projects') })
  const spaces = useQuery({ queryKey: ['confluence', 'spaces'], queryFn: () => api<Space[]>('/api/confluence/spaces') })
  const pages = useQuery({
    queryKey: ['confluence', 'pages', spaceKey],
    queryFn: () => api<ConfluencePage[]>(`/api/confluence/spaces/${encodeURIComponent(spaceKey)}/pages`),
    enabled: !!spaceKey,
  })
  const tree = useMemo(() => pageTree(pages.data ?? []), [pages.data])

  const link = useMutation({
    mutationFn: () => api<ProjectDetail>('/api/projects/linked', {
      method: 'POST',
      body: JSON.stringify({ name, description, jiraProjectKey: jiraKey, spaceKey, pageIds: [...selected] }),
    }),
    onSuccess: (project) => {
      queryClient.invalidateQueries({ queryKey: ['projects'] })
      navigate({ to: '/projets/$projectId', params: { projectId: String(project.id) } })
    },
  })

  const toggle = (id: string) => setSelected((s) => {
    const next = new Set(s)
    if (next.has(id)) next.delete(id)
    else next.add(id)
    return next
  })
  const ready = name.trim() && jiraKey && spaceKey && selected.size > 0

  return (
        <form className="space-y-6" onSubmit={(e) => { e.preventDefault(); link.mutate() }}>
          <Card>
            <CardContent className="space-y-4">
              <div className="space-y-1.5">
                <Label htmlFor="name">Nom</Label>
                <Input id="name" value={name} onChange={(e) => setName(e.target.value)} required />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="description">Description</Label>
                <Textarea id="description" value={description} onChange={(e) => setDescription(e.target.value)} rows={3}
                          placeholder="Le besoin en quelques phrases : il sert de point de départ au cadrage." />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="jira">Projet Jira</Label>
                <select id="jira" className={SELECT} value={jiraKey} onChange={(e) => setJiraKey(e.target.value)} required>
                  <option value="">{jiraProjects.isPending ? 'Chargement…' : 'Choisir un projet'}</option>
                  {jiraProjects.data?.map((p) => <option key={p.key} value={p.key}>{p.name} ({p.key})</option>)}
                </select>
                {jiraProjects.error && <p className="text-sm text-destructive">{jiraProjects.error.message}</p>}
              </div>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle>Pages Confluence</CardTitle>
              <CardDescription>Les pages qui décrivent le besoin : elles servent de sources aux décisions de recherche.</CardDescription>
            </CardHeader>
            <CardContent className="space-y-3">
              <select aria-label="Espace Confluence" className={SELECT} value={spaceKey}
                      onChange={(e) => { setSpaceKey(e.target.value); setSelected(new Set()) }} required>
                <option value="">{spaces.isPending ? 'Chargement…' : 'Choisir un espace'}</option>
                {spaces.data?.map((s) => <option key={s.key} value={s.key}>{s.name} ({s.key})</option>)}
              </select>
              {spaces.error && <p className="text-sm text-destructive">{spaces.error.message}</p>}
              {pages.isFetching && <p className="flex items-center gap-2 text-sm text-muted-foreground"><Spinner />Chargement des pages…</p>}
              {pages.error && <p className="text-sm text-destructive">{pages.error.message}</p>}
              {pages.data && (tree.length
                ? <div className="max-h-96 overflow-auto rounded-lg border p-2"><PageTree nodes={tree} selected={selected} onToggle={toggle} /></div>
                : <p className="text-sm text-muted-foreground">Aucune page dans cet espace.</p>)}
              {selected.size > 0 && <p className="text-xs text-muted-foreground">{selected.size} page(s) sélectionnée(s)</p>}
            </CardContent>
          </Card>

          {link.error && <p role="alert" className="text-sm text-destructive">{link.error.message}</p>}
          <Button type="submit" disabled={!ready || link.isPending}>{link.isPending ? 'Création…' : 'Lier le projet'}</Button>
        </form>
  )
}
