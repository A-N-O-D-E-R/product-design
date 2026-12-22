# Designer

Guides a team from a vague need to specification pages and a backlog on Jira and Confluence, and reviews existing
specification pages for contradictions. A simpler successor of Falcon.

- **Framing** (cadrage): rounds of questions driven by the app, one question at a time; the agent proposes, the user
  decides. Mapping (destination, decisions, fog), then the decisions one by one (entretien, recherche, ébauche, tâche),
  then an optional design step (conception, adapted from the impeccable skill: PRODUCT.md, a brief per surface,
  DESIGN.md, and on-demand HTML mockups refined live by picking an element and choosing among variants), then the
  writing of the spec pages and the backlog, then publication.
- **Analysis** (revue de specs): contradictions between selected Confluence pages, ruled (accepted, modified, refused)
  and optionally commented on the pages.
- **Projects** are created from an Admin-configured template (a new Jira project and Confluence space set up like
  reference ones) or linked to an existing Jira project and Confluence pages. Shared by all users.

Vocabulary: [GLOSSARY.md](GLOSSARY.md). Spec and decisions: [.scratch/designer-from-falcon/](.scratch/designer-from-falcon/)
(map, tickets, `spec.md`). Build slices: [.scratch/designer-build/issues/](.scratch/designer-build/issues/). Design step:
[.scratch/designer-design/](.scratch/designer-design/). The design prompts are adapted from impeccable (Apache 2.0):
[LICENSES/impeccable-APACHE-2.0.txt](LICENSES/impeccable-APACHE-2.0.txt).

## Stack

Spring Boot 4.2, Java 25, JPA + Liquibase, Postgres 17, Spring Security (Keycloak JWT); React 19, Vite, TanStack
Router/Query, shadcn (SAM look, cyan). LLM calls through [AgentForge](../AgentForge) (`spring-boot-agentforge-starter`).
Atlassian calls are made with each user's own Jira and Confluence tokens.

## Prerequisites

- Java 25 (`sdk env` picks it from `.sdkmanrc`), Maven 3.9, Docker. Node is installed by the Maven build.
- Installed in the local Maven repository (SNAPSHOTs): `spring-boot-agentforge-starter`
  (`mvn install` in `AgentForge/client/spring-boot-agentforge-starter`) and `springboot-starter-collection`.
- **Keycloak**: the AgentForge instance (`http://localhost:8180`, realm `agentforge`) with the public client `designer`
  (PKCE) and the realm role `designer-admin`. Setup script: [.scratch/designer-from-falcon/issues/05-keycloak-client.md](.scratch/designer-from-falcon/issues/05-keycloak-client.md)
  (to run again on a fresh AgentForge database).
- **AgentForge**: three published agents, without human approval on their tools:
  `designer-framing` (no tools), `designer-research` (knowledge base, web search), `designer-analysis` (no tools).
  Their detailed instructions are sent by the app ([src/main/resources/prompts](src/main/resources/prompts)).
- **Atlassian Cloud**: one site (Jira and Confluence). Each user enters their own **unscoped** API tokens in the app.

## Configuration

Secrets live out of the repo, in `~/.designer/application.yml` (imported at startup):

```yaml
agentforge:
  client:
    base-url: https://<agentforge>/w/<workspace>/v1
    api-key: af_…                 # Integrations > API access
designer:
  token-key: <long random string> # encrypts the users' Atlassian tokens; never change it afterwards
  atlassian:
    site-url: https://<site>.atlassian.net
  agents:                         # defaults shown
    framing: designer-framing
    research: designer-research
    analysis: designer-analysis
```

Environment equivalents: `AGENTFORGE_CLIENT_BASE_URL`, `AGENTFORGE_CLIENT_API_KEY`, `DESIGNER_TOKEN_KEY`,
`ATLASSIAN_SITE_URL`, `KEYCLOAK_ISSUER_URI`. Outside the `local` profile the app refuses to start without the token key.

## Run

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local   # Postgres from compose.yaml (port 5433), fake signed-in admin
```

http://localhost:8081. The `local` profile skips Keycloak (every request is a fixed admin user); without it, the front
signs in with Keycloak.

Front development: `npm run dev` in `frontend/` (http://localhost:5174, `/api` proxied to 8081).

The jar alone (`mvn package`, then `java -jar target/designer-0.1.0-SNAPSHOT.jar`) does not start Postgres: give it
`SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD`. On WSL, add `-Djava.net.preferIPv4Stack=true` so the Windows
browser reaches it.

## Tests

```bash
mvn test                                  # backend; Docker needed (Testcontainers Postgres)
cd frontend && npx vitest run             # front logic
```

The backend tests run against in-process fakes of AgentForge and of the Jira and Confluence REST APIs: no network.

## Not yet verified against real services

The app has only run against fakes. Before relying on it, check on a real site (details in each slice issue):
project creation from the template (schemes, roles, page copy order, space role assignments), Confluence page
publication and attachments, Jira issue types and descriptions, comment posting, and the agents' prompts with real
models.
