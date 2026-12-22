# Designer

An app that guides a team from a vague need to specification pages and a backlog on Jira and Confluence, and that reviews existing specification pages for contradictions. Canonical terms are English (the code names); the French label shown in the UI follows on the `UI:` line.

## Projects

**Project**:
The app's unit of work. It links one Jira project and one Confluence space, and carries one Framing.
UI: projet
_Avoid_: bare "project" for the Jira or Confluence objects

**Jira project**, **Confluence space**:
The Atlassian objects a Project links to. Always named in full.
_Avoid_: project (alone), workspace

**Created project**:
A Project whose Jira project and Confluence space were created by the app from the Template.
UI: projet créé
_Avoid_: new project, mode "create"

**Linked project**:
A Project attached to an existing Jira project and to Confluence pages the user selected; nothing is created.
UI: projet lié
_Avoid_: existing project, mode "existing"

**Template**:
The reference an Admin configures for Created projects: a reference Jira project and Confluence space, the Jira template key, a name prefix, the specifications folder name and default members.
UI: modèle de projet
_Avoid_: blueprint, preset

## Framing

**Framing**:
The guided process, run as Rounds, that turns a vague need into Spec pages and a Backlog.
UI: cadrage
_Avoid_: chat, session, interview

**Round**:
One cycle of Framing: one agent call, then the user's answers.
UI: ronde
_Avoid_: turn, step, form

**Question**:
An item asked inside a Round, with two to six options, a recommendation and a category (functional or technical).
UI: question
_Avoid_: decision

**Decision**:
A point settled across one or more Rounds, of one type (grilling, research, prototype or task), closed by a Summary the user confirms.
UI: décision
_Avoid_: ticket, ruling

**Summary**:
The wording of a settled Decision, proposed by the agent and confirmed by the user.
UI: synthèse de la décision
_Avoid_: overview

**Map**:
The index of a Framing: Destination, Notes, one line per settled Decision, Fog, and Out of scope.
UI: carte
_Avoid_: plan

**Destination**:
What the Framing must end with; it fixes the scope.
UI: destination

**Frontier**:
The open Decisions whose blocking Decisions are all settled.
UI: frontière

**Fog**:
In-scope matters that cannot yet be phrased as a precise Decision.
UI: brouillard
_Avoid_: backlog, todo

**Out of scope**:
What is deliberately excluded from the Framing, with the reason.
UI: hors périmètre

**Phase**:
The stage of a Framing: Mapping (chart the Map), Resolving (settle the Decisions), Design (optional: Product, Briefs, Design system, Mockups), Writing (produce Spec pages and the Backlog), Done.
UI: cartographie, parcours, conception, rédaction, terminé
_Avoid_: step, state

**Product**:
The durable truth of the product (users, purpose, positioning, constraints, principles), settled first in the Design phase; downloadable as PRODUCT.md.
UI: produit
_Avoid_: vision

**Surface**:
A main screen, page or flow given its own Brief, with a mode: operate (a work tool), persuade, read or experience.
UI: surface
_Avoid_: page (alone), view

**Brief**:
What a Surface must be and do (audience, outcome, direction, scope, states, interaction, constraints), settled in Rounds; no code, no CSS values.
UI: brief
_Avoid_: spec, wireframe

**Design system**:
The visual system all Surfaces share: YAML tokens (colors, typography, radii, spacing, components) then prose; downloadable as DESIGN.md.
UI: système de design
_Avoid_: theme, style guide

**Mockup**:
A self-contained HTML page of a Surface built by the agent on demand from its Brief and the Design system, shown without scripts; versioned.
UI: maquette
_Avoid_: prototype, ébauche

**Variant**:
One of three replacements the agent proposes for an element the user picks in a Mockup, for an action (bolder, quieter, layout…); the kept one makes a new Mockup version.
UI: variante

**Prototype**:
The Markdown artifact (tables, sketches, example data, Diagrams) a prototype Decision produces, published as a child page of the Map. Not a Mockup.
UI: ébauche
_Avoid_: mockup (alone), draft

**Diagram**:
A Mermaid diagram inside a Prototype or a Spec page.
UI: diagramme

**Spec page**:
A Confluence page describing requirements, either reviewed by an Analysis or written during the Writing phase.
UI: page de spécification
_Avoid_: document, doc

**Backlog**:
The Epics and Stories the Writing phase creates in the Jira project.
UI: backlog

## Analysis

**Analysis**:
A review of selected Spec pages of a Confluence space that finds Contradictions.
UI: analyse

**Overview**:
The Analysis's short statement on the overall coherence of the pages reviewed.
UI: synthèse de l'analyse
_Avoid_: summary

**Contradiction**:
Two incompatible statements, across Spec pages or within one, with a subject, a Severity, an explanation, Excerpts and a Proposed rule.
UI: contradiction
_Avoid_: inconsistency, conflict

**Severity**:
How much a Contradiction matters: Blocking (both versions cannot be implemented), Major (real risk of a wrong implementation) or Minor (form or terminology).
UI: gravité (bloquante, majeure, mineure)
_Avoid_: priority

**Excerpt**:
A quoted passage of a Spec page that supports a Contradiction.
UI: extrait

**Proposed rule**:
The agent's suggested requirement text, one to three sentences, that would lift a Contradiction.
UI: proposition
_Avoid_: fix, suggestion

**Ruling**:
The user's verdict on a Contradiction: accepted, modified or refused; it holds the Retained text.
UI: arbitrage
_Avoid_: decision

**Retained text**:
The rule kept after a Ruling: the Proposed rule as is, or as modified by the user.
UI: règle retenue

## People and access

**Atlassian token**:
A user's personal API token, one for Jira and one for Confluence; every read or write on behalf of that user uses their own token.
UI: jeton Jira, jeton Confluence
_Avoid_: key, credential, shared account

**Admin**:
A user allowed to edit the Template.
UI: administrateur

**Agent**:
A configured AI actor the app calls for a Round or an Analysis: the framing agent, the research agent or the analysis agent.
UI: agent
