package com.anode.designer.framing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.anode.designer.project.Project;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * The instructions (prompts/framing/*.md, in the repo) and the message of a round: a stateless snapshot of the project,
 * its Map, the glossary, the current Decision and its earlier rounds. Never the whole history of the Framing.
 */
@Component
public class FramingPrompts {

    /** An answer to one question: indexes of the checked options and the optional "autre" text. */
    public record Answer(String questionId, List<Integer> choices, String other) {}

    /** A Confluence page given to a research round. */
    public record PageText(String title, String url, String text) {}

    /** Passed as pages: the section is left as {@link #PAGES_MARK}, filled once the texts are fetched (outside the transaction). */
    public static final List<PageText> PAGES_LATER = java.util.Collections.unmodifiableList(new java.util.ArrayList<>());
    public static final String PAGES_MARK = "@@PAGES@@";

    public String pagesSection(List<PageText> pages) {
        StringBuilder m = new StringBuilder();
        if (pages.isEmpty()) {
            m.append("\nAucune page Confluence sélectionnée pour ce projet.\n");
        }
        pages.forEach(p -> m.append("\n### ").append(p.title()).append(" (").append(p.url()).append(")\n\n").append(p.text()).append('\n'));
        return m.toString();
    }

    private final Map<FramingRound.Kind, String> instructions = new EnumMap<>(FramingRound.Kind.class);
    private final JsonMapper json;

    public FramingPrompts(JsonMapper json) {
        this.json = json;
        String common = load("common");
        String format = load("format");
        for (FramingRound.Kind kind : FramingRound.Kind.values()) {
            instructions.put(kind, common + "\n\n" + load(kind.name().toLowerCase()) + "\n\n" + format);
        }
    }

    public String instructions(FramingRound.Kind kind) {
        return instructions.get(kind);
    }

    /** Everything the agent needs for one round, as Markdown. */
    public String message(Project project, List<Decision> decisions, List<MapItem> items, List<GlossaryTerm> glossary,
                          Decision current, List<FramingRound> earlier, List<PageText> pages, String request) {
        return message(project, decisions, items, glossary, current, earlier, pages, null, request);
    }

    /** With deliverables (Writing phase): the validated prototypes and the plan are added. */
    public String message(Project project, List<Decision> decisions, List<MapItem> items, List<GlossaryTerm> glossary,
                          Decision current, List<FramingRound> earlier, List<PageText> pages, List<Deliverable> deliverables, String request) {
        StringBuilder m = new StringBuilder();
        m.append("## Projet\n\n").append(project.getName()).append(project.getKind() == Project.Kind.LINKED ? " (projet lié)" : " (projet créé)")
                .append("\n\n").append(project.getDescription().isBlank() ? "Pas de description." : project.getDescription())
                .append("\n\nJira : ").append(project.getJiraProjectKey()).append(" · Confluence : ").append(project.getConfluenceSpaceKey()).append('\n');
        if (!project.getDestination().isBlank()) {
            m.append("\n## Destination\n\n").append(project.getDestination()).append('\n');
        }
        if (!project.getNotes().isBlank()) {
            m.append("\n## Notes\n\n").append(project.getNotes()).append('\n');
        }
        if (!glossary.isEmpty()) {
            m.append("\n## Glossaire\n\n");
            glossary.forEach(t -> m.append("- **").append(t.getTerm()).append("** : ").append(t.getDefinition())
                    .append(t.getAvoid() == null || t.getAvoid().isBlank() ? "" : " (à éviter : " + t.getAvoid() + ")").append('\n'));
        }
        List<Decision> settled = decisions.stream().filter(d -> d.getStatus() == Decision.Status.SETTLED).toList();
        if (!settled.isEmpty()) {
            m.append("\n## Décisions tranchées\n\n");
            settled.forEach(d -> m.append("- #").append(d.getId()).append(' ').append(d.getTitle()).append(" : ").append(d.getSummary()).append('\n'));
        }
        List<Decision> open = decisions.stream().filter(d -> !d.isResolved() && (current == null || !d.getId().equals(current.getId()))).toList();
        if (!open.isEmpty()) {
            m.append("\n## Décisions à prendre\n\n");
            open.forEach(d -> m.append("- #").append(d.getId()).append(' ').append(d.getTitle()).append(" (").append(d.getType().name().toLowerCase()).append(')')
                    .append(d.getBlockedBy().isEmpty() ? "" : " bloquée par " + String.join(", ", d.getBlockedBy().stream().map(b -> "#" + b).toList()))
                    .append('\n'));
        }
        if (deliverables != null) {
            List<Decision> prototypes = settled.stream().filter(d -> d.getArtifact() != null).toList();
            if (!prototypes.isEmpty()) {
                m.append("\n## Ébauches validées\n");
                prototypes.forEach(d -> m.append("\n### #").append(d.getId()).append(' ').append(d.getTitle()).append("\n\n").append(d.getArtifact()).append('\n'));
            }
            appendDesign(m, deliverables);
            List<Deliverable> plan = deliverables.stream().filter(d -> d.getKind() == Deliverable.Kind.PAGE || d.getKind() == Deliverable.Kind.EPIC).toList();
            if (!plan.isEmpty()) {
                m.append("\n## Plan de rédaction\n\n");
                plan.forEach(d -> m.append("- ")
                        .append(d.getKind() == Deliverable.Kind.PAGE ? "Page" : "Epic").append(" « ").append(d.getTitle()).append(" »")
                        .append(d.getPurpose() == null ? "" : " : " + d.getPurpose())
                        .append(d.getStatus() == Deliverable.Status.DRAFTED ? " (rédigée)" : "").append('\n'));
            }
        }
        appendItems(m, "Brouillard", items.stream().filter(i -> i.getKind() == MapItem.Kind.FOG && !i.isCleared()).toList());
        appendItems(m, "Hors périmètre", items.stream().filter(i -> i.getKind() == MapItem.Kind.OUT_OF_SCOPE).toList());
        if (current != null) {
            m.append("\n## Décision en cours : #").append(current.getId()).append(' ').append(current.getTitle()).append(" (")
                    .append(current.getType().name().toLowerCase()).append(")\n\n").append(current.getQuestion()).append('\n');
        }
        if (!earlier.isEmpty()) {
            m.append("\n## Échanges précédents\n");
            int n = 0;
            for (FramingRound round : earlier) {
                appendRound(m, ++n, round);
            }
        }
        if (pages != null) {
            m.append("\n## Pages Confluence du projet\n").append(pages == PAGES_LATER ? PAGES_MARK : pagesSection(pages));
        }
        m.append("\n## Demande\n\n").append(request).append('\n');
        return m.toString();
    }

    /** The Design phase's validated documents (PRODUCT.md, the briefs, DESIGN.md) and the surfaces still to design. */
    private static void appendDesign(StringBuilder m, List<Deliverable> deliverables) {
        List<Deliverable> design = deliverables.stream().filter(d -> Deliverable.DESIGN.contains(d.getKind())).toList();
        if (design.isEmpty()) {
            return;
        }
        m.append("\n## Conception\n");
        for (Deliverable d : design) {
            String title = switch (d.getKind()) {
                case PRODUCT -> "Produit (PRODUCT.md)";
                case SYSTEM -> "Système de design (DESIGN.md)";
                default -> "Surface « " + d.getTitle() + " »" + (d.getMode() == null ? "" : " (mode " + d.getMode() + ")");
            };
            m.append("\n### ").append(title).append("\n\n");
            if (d.getPurpose() != null) {
                m.append("Rôle : ").append(d.getPurpose()).append("\n\n");
            }
            m.append(d.getStatus() == Deliverable.Status.DRAFTED ? d.getBody() : "(pas encore validé)").append('\n');
        }
    }

    /** What a Variants round is asked: the picked element, the action, and the whole current page. */
    public String variantsRequest(Deliverable surface, String page, FramingView.Pick pick) {
        return "Propose 3 variantes de l'élément choisi dans la maquette de la surface « " + surface.getTitle() + " ».\n\n"
                + "Action : " + pick.action().strip() + "\n"
                + (AgentReply.blank(pick.prompt()) ? "" : "Consigne de l'utilisateur : " + pick.prompt().strip() + "\n")
                + (AgentReply.blank(pick.path()) ? "" : "Chemin CSS de l'élément : `" + pick.path().strip() + "`\n")
                + "\nÉlément choisi :\n\n```html\n" + pick.outerHtml().strip() + "\n```\n"
                + "\nPage complète actuelle :\n\n```html\n" + page + "\n```\n";
    }

    private void appendRound(StringBuilder m, int n, FramingRound round) {
        AgentReply reply = json.readValue(round.getReply(), AgentReply.class);
        m.append("\n### Échange ").append(n).append("\n\n");
        if (reply.intro() != null) {
            m.append(reply.intro()).append("\n\n");
        }
        if (reply.artifact() != null) {
            m.append("Ébauche proposée :\n\n").append(reply.artifact()).append("\n\n");
        }
        if (reply.checklist() != null) {
            m.append("Tâche demandée :\n");
            reply.checklist().forEach(c -> m.append("- ").append(c).append('\n'));
        }
        if (reply.summary() != null) {
            m.append("Synthèse proposée : ").append(reply.summary()).append('\n');
            if (round.getStatus() == FramingRound.Status.REVISED) {
                m.append("→ L'utilisateur a demandé de la revoir.\n");
            }
        }
        if (reply.map() != null) {
            m.append("Carte proposée (destination : ").append(reply.map().destination()).append(", ")
                    .append(AgentReply.size(reply.map().decisions())).append(" décisions)")
                    .append(round.getStatus() == FramingRound.Status.REVISED ? " → l'utilisateur a demandé de la revoir." : "").append('\n');
        }
        if (reply.plan() != null) {
            m.append("Plan proposé : ").append(String.join(", ", java.util.stream.Stream.concat(
                    reply.plan().pages() == null ? java.util.stream.Stream.empty() : reply.plan().pages().stream(),
                    reply.plan().epics() == null ? java.util.stream.Stream.empty() : reply.plan().epics().stream())
                    .map(AgentReply.PlanItem::title).toList())).append('\n');
        }
        if (reply.surfaces() != null) {
            m.append("Surfaces proposées : ").append(String.join(", ", reply.surfaces().stream()
                    .map(s -> s.title() + " (" + s.mode() + ")").toList())).append('\n');
        }
        if (reply.markdown() != null && reply.plan() == null) {
            m.append("Proposition :\n\n").append(reply.markdown()).append("\n\n");
        }
        if (reply.stories() != null) {
            m.append("Stories proposées : ").append(String.join(" ; ", reply.stories().stream().map(AgentReply.Story::title).toList())).append('\n');
        }
        if ((reply.plan() != null || reply.markdown() != null || reply.stories() != null || reply.surfaces() != null)
                && round.getStatus() == FramingRound.Status.REVISED) {
            m.append("→ L'utilisateur a demandé de la revoir.\n");
        }
        if (reply.hasQuestions()) {
            List<Answer> answers = round.getAnswers() == null ? List.of()
                    : List.of(json.readValue(round.getAnswers(), Answer[].class));
            for (AgentReply.Question q : reply.questions()) {
                Answer a = answers.stream().filter(x -> q.id().equals(x.questionId())).findFirst().orElse(null);
                m.append("• ").append(q.title()).append(" → ");
                if (a == null) {
                    m.append("(sans réponse)");
                } else {
                    m.append(String.join(" ; ", a.choices().stream().filter(i -> i >= 0 && i < q.options().size())
                            .map(i -> q.options().get(i).label()).toList()));
                    if (a.other() != null && !a.other().isBlank()) {
                        m.append(a.choices().isEmpty() ? "" : " ; ").append("autre : ").append(a.other().strip());
                    }
                }
                m.append('\n');
            }
        }
    }

    private static void appendItems(StringBuilder m, String title, List<MapItem> items) {
        if (items.isEmpty()) {
            return;
        }
        m.append("\n## ").append(title).append("\n\n");
        items.forEach(i -> m.append("- ").append(i.getText()).append(i.getReason() == null ? "" : " (" + i.getReason() + ")").append('\n'));
    }

    private static String load(String name) {
        try {
            return new ClassPathResource("prompts/framing/" + name + ".md").getContentAsString(StandardCharsets.UTF_8)
                    .replaceAll("(?s)<!--.*?-->", "").strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
