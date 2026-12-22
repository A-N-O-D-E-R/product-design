import { useEffect, useState } from 'react'
import { createFileRoute } from '@tanstack/react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Page, TopBar } from '@/components/PageHeader'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { api } from '@/lib/api'

type AgentStatus = { role: string; name: string; state: 'FOUND' | 'MISSING' | 'UNREACHABLE'; model: string | null; message: string | null }
type Template = {
  referenceJiraProjectKey: string | null
  jiraTemplateKey: string
  referenceSpaceKey: string | null
  namePrefix: string
  specFolderName: string
  members: string[]
  complete: boolean
  updatedByName: string | null
  updatedAt: string | null
}
const ROLE: Record<string, string> = { framing: 'Cadrage', research: 'Recherche', analysis: 'Analyse' }

export const Route = createFileRoute('/admin')({ component: Admin })

function Admin() {
  return (
    <>
      <TopBar trail={['Administration']} />
      <Page title="Administration">
        <div className="space-y-6">
          <TemplateCard />
          <AgentsCard />
        </div>
      </Page>
    </>
  )
}

function TemplateCard() {
  const queryClient = useQueryClient()
  const template = useQuery({ queryKey: ['admin', 'template'], queryFn: () => api<Template>('/api/admin/template') })
  const [form, setForm] = useState({ referenceJiraProjectKey: '', jiraTemplateKey: '', referenceSpaceKey: '', namePrefix: '', specFolderName: '', members: '' })
  useEffect(() => {
    const t = template.data
    if (t) setForm({
      referenceJiraProjectKey: t.referenceJiraProjectKey ?? '', jiraTemplateKey: t.jiraTemplateKey, referenceSpaceKey: t.referenceSpaceKey ?? '',
      namePrefix: t.namePrefix, specFolderName: t.specFolderName, members: t.members.join('\n'),
    })
  }, [template.data])
  const save = useMutation({
    mutationFn: () => api<Template>('/api/admin/template', {
      method: 'PUT',
      body: JSON.stringify({ ...form, members: form.members.split(/[\n,;]+/) }),
    }),
    onSuccess: (t) => queryClient.setQueryData(['admin', 'template'], t),
  })
  const field = (key: keyof typeof form, label: string, hint?: string) => (
    <div className="space-y-1.5">
      <Label htmlFor={key}>{label}</Label>
      <Input id={key} value={form[key]} onChange={(e) => setForm({ ...form, [key]: e.target.value })} />
      {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
    </div>
  )

  return (
    <Card>
      <CardHeader>
        <CardTitle className="flex items-center gap-2">
          Modèle de projet {template.data && (template.data.complete ? <Badge variant="secondary">Prêt</Badge> : <Badge variant="outline">Incomplet</Badge>)}
        </CardTitle>
        <CardDescription>
          Les projets créés reprennent la configuration du projet Jira et de l'espace Confluence de référence (schémas, rôles, pages).
          Les références sont vérifiées avec vos jetons.
        </CardDescription>
      </CardHeader>
      <CardContent>
        <form className="grid gap-4 sm:grid-cols-2" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
          {field('referenceJiraProjectKey', 'Projet Jira de référence', 'Clé, par ex. TPL')}
          {field('referenceSpaceKey', 'Espace Confluence de référence', 'Clé, par ex. TP')}
          {field('jiraTemplateKey', 'Clé de modèle Jira', 'Modèle du tableau, par défaut Kanban')}
          {field('namePrefix', 'Préfixe des noms', 'Ajouté au nom du projet Jira et de l\'espace, par ex. « MED - »')}
          {field('specFolderName', 'Dossier des spécifications')}
          <div className="space-y-1.5 sm:col-span-2">
            <Label htmlFor="members">Membres ajoutés à chaque projet</Label>
            <Textarea id="members" rows={3} value={form.members} onChange={(e) => setForm({ ...form, members: e.target.value })}
                      placeholder="Un e-mail par ligne ; le créateur est toujours administrateur du projet" />
          </div>
          <div className="flex items-center gap-3 sm:col-span-2">
            <Button type="submit" disabled={save.isPending}>{save.isPending ? 'Vérification…' : 'Enregistrer'}</Button>
            {save.error && <p role="alert" className="text-sm text-destructive">{save.error.message}</p>}
            {save.isSuccess && <p className="text-sm text-muted-foreground">Enregistré.</p>}
            {template.data?.updatedByName && !save.isSuccess && (
              <p className="text-xs text-muted-foreground">Modifié par {template.data.updatedByName}</p>
            )}
          </div>
        </form>
      </CardContent>
    </Card>
  )
}

function AgentsCard() {
  const agents = useQuery({ queryKey: ['admin', 'agents'], queryFn: () => api<AgentStatus[]>('/api/admin/agents') })
  return (
    <Card>
      <CardHeader>
        <CardTitle>Agents AgentForge</CardTitle>
        <CardDescription>Les trois agents publiés que l'application appelle.</CardDescription>
      </CardHeader>
      <CardContent className="divide-y">
        {agents.isPending && <p className="py-2 text-sm text-muted-foreground">Vérification…</p>}
        {agents.error && <p className="py-2 text-sm text-destructive">{agents.error.message}</p>}
        {agents.data?.map((a) => (
          <div key={a.role} className="flex items-center justify-between gap-4 py-3 text-sm">
            <div>
              <p className="font-medium">{ROLE[a.role] ?? a.role} <span className="font-normal text-muted-foreground">· {a.name}</span></p>
              {a.message && <p className="text-muted-foreground">{a.message}</p>}
            </div>
            {a.state === 'FOUND' ? <Badge variant="secondary">{a.model ?? 'Publié'}</Badge>
              : <Badge variant="destructive">{a.state === 'MISSING' ? 'Introuvable' : 'Injoignable'}</Badge>}
          </div>
        ))}
      </CardContent>
    </Card>
  )
}
