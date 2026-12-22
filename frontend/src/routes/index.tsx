import { createFileRoute, Link } from '@tanstack/react-router'
import { useQuery } from '@tanstack/react-query'
import { FolderKanban, ScanSearch } from 'lucide-react'
import { Page, TopBar } from '@/components/PageHeader'
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { meQuery } from '@/lib/me'

export const Route = createFileRoute('/')({ component: Home })

function Home() {
  const { data: me } = useQuery(meQuery)
  return (
    <>
      <TopBar trail={['Accueil']} />
      <Page title={`Bonjour ${me?.name ?? ''}`} description="Cadrez un projet jusqu'aux specs et au backlog, ou relisez des specs existantes.">
        <div className="grid gap-4 sm:grid-cols-2">
          <Link to="/projets">
            <Card className="h-full transition hover:ring-primary">
              <CardHeader>
                <FolderKanban className="size-5 text-primary" />
                <CardTitle>Projets</CardTitle>
                <CardDescription>Créer ou lier un projet Jira et Confluence, puis le cadrer ronde par ronde.</CardDescription>
              </CardHeader>
            </Card>
          </Link>
          <Link to="/analyses">
            <Card className="h-full transition hover:ring-primary">
              <CardHeader>
                <ScanSearch className="size-5 text-primary" />
                <CardTitle>Analyses</CardTitle>
                <CardDescription>Trouver les contradictions entre des pages de spécification et les arbitrer.</CardDescription>
              </CardHeader>
            </Card>
          </Link>
        </div>
      </Page>
    </>
  )
}
