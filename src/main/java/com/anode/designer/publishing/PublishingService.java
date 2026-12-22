package com.anode.designer.publishing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

import com.anode.designer.atlassian.AtlassianAdmin;
import com.anode.designer.framing.Decision;
import com.anode.designer.framing.DecisionRepository;
import com.anode.designer.framing.Deliverable;
import com.anode.designer.framing.DeliverableRepository;
import com.anode.designer.framing.MockupVersion;
import com.anode.designer.framing.MockupVersionRepository;
import com.anode.designer.framing.GlossaryRepository;
import com.anode.designer.framing.MapItem;
import com.anode.designer.framing.MapItemRepository;
import com.anode.designer.project.Project;
import com.anode.designer.project.ProjectRepository;
import com.anode.designer.security.CurrentUser;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Publishes the pages the app owns (Map, Glossaire, Prototypes, Spec pages) to the project's Confluence space, and the
 * Backlog to its Jira project, as the user who publishes. The database stays the source of truth: a page edited in
 * Confluence since the last publication is only overwritten after confirmation, and never read back.
 */
@Service
public class PublishingService {

    /** What one publication did. */
    public record Result(PublishedPage.Kind kind, Long sourceId, String url, List<String> warnings) {}

    public record PublicationView(PublishedPage.Kind kind, Long sourceId, String url, String publishedByName, Instant publishedAt) {}

    public record BacklogResult(int created, int updated) {}

    /**
     * Body of POST /publications: images are the PNGs (base64) of the page's Mermaid diagrams, in order, null when not
     * rendered; mockup is the PNG of a brief's mockup (null when none or not rendered).
     */
    public record Input(PublishedPage.Kind kind, Long sourceId, boolean overwrite, List<String> images, String mockup) {}

    /** mockupHtml: a surface's latest mockup, attached to its brief's page. */
    private record Content(String title, String markdown, PublishedPage.Kind parent, String mockupHtml) {

        Content(String title, String markdown, PublishedPage.Kind parent) {
            this(title, markdown, parent, null);
        }
    }

    static final String MOCKUP_PNG = "maquette.png";
    static final String MOCKUP_HTML = "maquette.html";

    static final int MAX_IMAGES = 20;
    static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    /** One publication at a time per project (pages and backlog): no duplicate pages or Jira issues from a double click. */
    private final java.util.Set<Long> publishing = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private final ProjectRepository projects;
    private final DecisionRepository decisions;
    private final MapItemRepository items;
    private final GlossaryRepository glossary;
    private final DeliverableRepository deliverables;
    private final MockupVersionRepository mockups;
    private final PublishedPageRepository published;
    private final AtlassianPublishing atlassian;
    private final AtlassianAdmin admin;
    private final TransactionTemplate tx;
    private final String siteUrl;

    public PublishingService(ProjectRepository projects, DecisionRepository decisions, MapItemRepository items, GlossaryRepository glossary,
                             DeliverableRepository deliverables, MockupVersionRepository mockups, PublishedPageRepository published, AtlassianPublishing atlassian,
                             AtlassianAdmin admin, PlatformTransactionManager transactions,
                             @Value("${designer.atlassian.site-url:}") String siteUrl) {
        this.projects = projects;
        this.decisions = decisions;
        this.items = items;
        this.glossary = glossary;
        this.deliverables = deliverables;
        this.mockups = mockups;
        this.published = published;
        this.atlassian = atlassian;
        this.admin = admin;
        this.tx = new TransactionTemplate(transactions);
        this.siteUrl = siteUrl.replaceAll("/+$", "");
    }

    public List<PublicationView> list(long projectId) {
        return tx.execute(s -> published.findByProjectId(projectId).stream()
                .map(p -> new PublicationView(p.getKind(), p.getSourceId(), p.getUrl(), p.getPublishedByName(), p.getPublishedAt())).toList());
    }

    public Result publish(long projectId, CurrentUser user, Input input) {
        if (input.kind() == null || input.kind() == PublishedPage.Kind.SPEC_ROOT || input.kind() == PublishedPage.Kind.DESIGN_ROOT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type de page inconnu");
        }
        List<byte[]> images = decode(input.images());
        byte[] mockup = input.mockup() == null ? null : decode(java.util.Arrays.asList(input.mockup())).getFirst();
        return exclusively(projectId, () -> write(projectId, user, input.kind(), input.sourceId(), input.overwrite(), images, mockup));
    }

    private <T> T exclusively(long projectId, java.util.function.Supplier<T> action) {
        if (!publishing.add(projectId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Une publication est déjà en cours pour ce projet : réessayez dans un instant");
        }
        try {
            return action.get();
        } finally {
            publishing.remove(projectId);
        }
    }

    /** The browser's PNGs, checked before any Atlassian call. */
    static List<byte[]> decode(List<String> images) {
        if (images == null) {
            return List.of();
        }
        if (images.size() > MAX_IMAGES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trop de diagrammes dans la page (" + MAX_IMAGES + " au plus)");
        }
        List<byte[]> decoded = new ArrayList<>();
        for (String image : images) {
            if (image == null || image.isBlank()) {
                decoded.add(null);
                continue;
            }
            byte[] bytes;
            try {
                bytes = Base64.getDecoder().decode(strip(image));
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image de diagramme illisible");
            }
            if (bytes.length > MAX_IMAGE_BYTES) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image de diagramme trop lourde (5 Mo au plus)");
            }
            decoded.add(bytes);
        }
        return decoded;
    }

    private Result write(long projectId, CurrentUser user, PublishedPage.Kind kind, Long sourceId, boolean overwrite, List<byte[]> images, byte[] mockup) {
        Project project = tx.execute(s -> {
            Project p = projects.findById(projectId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable"));
            if (p.getCreationStatus() != Project.CreationStatus.READY) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Le projet n'est pas encore créé dans Jira et Confluence");
            }
            return p;
        });
        Content content = tx.execute(s -> content(project, kind, sourceId));
        String parentId = content.parent() == null
                ? admin.spaceHome(user.sub(), project.getConfluenceSpaceKey())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Espace Confluence introuvable")).homepageId()
                : pageIdOf(projectId, user, content.parent());

        List<String> sources = ConfluenceStorage.mermaidSources(content.markdown());
        boolean[] rendered = new boolean[sources.size()];
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            rendered[i] = i < images.size() && images.get(i) != null;
            if (!rendered[i]) {
                warnings.add("Diagramme " + (i + 1) + " non rendu dans « " + content.title() + " » : seule sa source est publiée.");
            }
        }
        String notice = "Page générée par Designer depuis le projet " + project.getName()
                + " : les modifications faites ici seront écrasées à la prochaine publication.";
        String storage = ConfluenceStorage.page(notice, content.markdown(), rendered);
        if (content.mockupHtml() != null) {
            if (mockup == null) {
                warnings.add("Maquette non rendue en image dans « " + content.title() + " » : seul son fichier HTML est joint.");
            }
            storage += ConfluenceStorage.mockup(mockup != null ? MOCKUP_PNG : null, MOCKUP_HTML);
        }

        PublishedPage record = tx.execute(s -> published.findByProjectId(projectId).stream()
                .filter(p -> p.getKind() == kind && Objects.equals(p.getSourceId(), sourceId)).findFirst().orElse(null));
        AtlassianPublishing.PageVersion page;
        var current = record == null ? java.util.Optional.<AtlassianPublishing.PageVersion>empty() : atlassian.page(user.sub(), record.getPageId());
        if (current.isEmpty()) {
            // Never published, or deleted in Confluence: (re)created in its usual place.
            page = atlassian.createPage(user.sub(), project.getConfluenceSpaceId(), parentId, content.title(), storage);
        } else {
            AtlassianPublishing.PageVersion now = current.get();
            if (now.number() > record.getLastVersion() && !overwrite) {
                throw new EditedInConfluenceException(content.title(), atlassian.userName(user.sub(), now.authorId()), now.createdAt(), now.number(),
                        url(now), siteUrl + "/wiki/pages/diffpagesbyversion.action?pageId=" + now.id()
                                + "&selectedPageVersions=" + record.getLastVersion() + "&selectedPageVersions=" + now.number());
            }
            page = atlassian.updatePage(user.sub(), now.id(), now.number() + 1, content.title(), storage);
        }
        // Recorded at once: a failure in the attachments must not look like an edit in Confluence next time.
        Long recordId = save(projectId, user, kind, sourceId, record == null ? null : record.getId(), page);
        for (int i = 0; i < sources.size(); i++) {
            if (rendered[i]) {
                atlassian.attach(user.sub(), page.id(), ConfluenceStorage.attachmentName(i), images.get(i));
            }
        }
        if (content.mockupHtml() != null) {
            atlassian.attach(user.sub(), page.id(), MOCKUP_HTML, content.mockupHtml().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (mockup != null) {
                atlassian.attach(user.sub(), page.id(), MOCKUP_PNG, mockup);
            }
        }
        AtlassianPublishing.PageVersion after = atlassian.page(user.sub(), page.id()).orElse(page);
        save(projectId, user, kind, sourceId, recordId, after);
        return new Result(kind, sourceId, url(after), warnings);
    }

    private Long save(long projectId, CurrentUser user, PublishedPage.Kind kind, Long sourceId, Long recordId, AtlassianPublishing.PageVersion page) {
        String url = url(page);
        return tx.execute(s -> {
            PublishedPage p = recordId == null ? new PublishedPage() : published.findById(recordId).orElseThrow();
            p.setProjectId(projectId);
            p.setKind(kind);
            p.setSourceId(sourceId);
            p.setPageId(page.id());
            p.setUrl(url);
            p.setLastVersion(page.number());
            p.setPublishedByName(user.name());
            p.setPublishedAt(Instant.now());
            return published.save(p).getId();
        });
    }

    /** The page id of a parent page (Map or specifications root), published first if needed. */
    private String pageIdOf(long projectId, CurrentUser user, PublishedPage.Kind kind) {
        PublishedPage record = tx.execute(s -> published.findByProjectId(projectId).stream().filter(p -> p.getKind() == kind).findFirst().orElse(null));
        if (record != null && atlassian.page(user.sub(), record.getPageId()).isPresent()) {
            return record.getPageId();
        }
        write(projectId, user, kind, null, false, List.of(), null);
        return tx.execute(s -> published.findByProjectId(projectId).stream().filter(p -> p.getKind() == kind).findFirst().orElseThrow().getPageId());
    }

    private Content content(Project p, PublishedPage.Kind kind, Long sourceId) {
        String name = p.getName();
        return switch (kind) {
            case MAP -> new Content("Carte du cadrage — " + name, mapMarkdown(p), null);
            case GLOSSARY -> {
                StringBuilder m = new StringBuilder("| Terme | Définition | À éviter |\n|---|---|---|\n");
                glossary.findByProjectIdOrderByTerm(p.getId()).forEach(t -> m.append("| ").append(cell(t.getTerm())).append(" | ")
                        .append(cell(t.getDefinition())).append(" | ").append(cell(t.getAvoid())).append(" |\n"));
                yield new Content("Glossaire — " + name, m.toString(), PublishedPage.Kind.MAP);
            }
            case PROTOTYPE -> {
                Decision d = decisions.findById(sourceId == null ? -1 : sourceId).filter(x -> x.getProjectId().equals(p.getId())
                        && x.getType() == Decision.Type.PROTOTYPE && x.getArtifact() != null)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ébauche introuvable"));
                yield new Content("Ébauche — " + d.getTitle() + " — " + name,
                        (d.getSummary() == null ? "" : "**Décision :** " + d.getSummary() + "\n\n") + d.getArtifact(), PublishedPage.Kind.MAP);
            }
            case SPEC -> {
                Deliverable d = deliverables.findById(sourceId == null ? -1 : sourceId).filter(x -> x.getProjectId().equals(p.getId())
                        && x.getKind() == Deliverable.Kind.PAGE && x.getStatus() == Deliverable.Status.DRAFTED)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Page de spécification introuvable ou pas encore rédigée"));
                yield new Content(d.getTitle() + " — " + name, d.getBody(), PublishedPage.Kind.SPEC_ROOT);
            }
            case SPEC_ROOT -> new Content("Spécifications — " + name, "Pages de spécification du projet, rédigées avec Designer.", null);
            case DESIGN -> {
                Deliverable d = deliverables.findById(sourceId == null ? -1 : sourceId).filter(x -> x.getProjectId().equals(p.getId())
                        && Deliverable.DESIGN.contains(x.getKind()) && x.getStatus() == Deliverable.Status.DRAFTED)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document de conception introuvable ou pas encore validé"));
                yield switch (d.getKind()) {
                    case PRODUCT -> new Content("Produit — " + name, d.getBody(), PublishedPage.Kind.DESIGN_ROOT);
                    case SYSTEM -> new Content("Système de design — " + name, designMarkdown(d.getBody()), PublishedPage.Kind.DESIGN_ROOT);
                    default -> new Content("Brief — " + d.getTitle() + " — " + name,
                            (d.getPurpose() == null ? "" : "**Rôle :** " + d.getPurpose() + "\n\n") + d.getBody(), PublishedPage.Kind.DESIGN_ROOT,
                            mockups.findFirstByDeliverableIdOrderByVersionDesc(d.getId()).map(MockupVersion::getHtml).orElse(null));
                };
            }
            case DESIGN_ROOT -> new Content("Conception — " + name,
                    "Conception du projet, faite avec Designer : le produit, le brief de chaque surface avec sa maquette, le système de design.", null);
        };
    }

    /** DESIGN.md: its YAML tokens shown as a code block (Confluence has no front matter), then the prose. */
    static String designMarkdown(String markdown) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\A---\\r?\\n(.*?)\\r?\\n---\\r?\\n", java.util.regex.Pattern.DOTALL)
                .matcher(markdown.strip() + "\n");
        return m.find() ? "## Jetons\n\n```yaml\n" + m.group(1) + "\n```\n\n" + (markdown.strip() + "\n").substring(m.end()) : markdown;
    }

    private String mapMarkdown(Project p) {
        List<Decision> all = decisions.findByProjectIdOrderByPosition(p.getId());
        List<MapItem> mapItems = items.findByProjectIdOrderById(p.getId());
        StringBuilder m = new StringBuilder("## Destination\n\n").append(p.getDestination().isBlank() ? "—" : p.getDestination()).append("\n\n");
        if (!p.getNotes().isBlank()) {
            m.append("## Notes\n\n").append(p.getNotes()).append("\n\n");
        }
        m.append("## Décisions prises\n\n");
        all.stream().filter(d -> d.getStatus() == Decision.Status.SETTLED)
                .forEach(d -> m.append("- **").append(d.getTitle()).append("** : ").append(d.getSummary()).append('\n'));
        List<Decision> open = all.stream().filter(d -> !d.isResolved()).toList();
        if (!open.isEmpty()) {
            m.append("\n## Décisions à prendre\n\n");
            open.forEach(d -> m.append("- ").append(d.getTitle()).append('\n'));
        }
        List<MapItem> fog = mapItems.stream().filter(i -> i.getKind() == MapItem.Kind.FOG && !i.isCleared()).toList();
        if (!fog.isEmpty()) {
            m.append("\n## Pas encore spécifié\n\n");
            fog.forEach(i -> m.append("- ").append(i.getText()).append('\n'));
        }
        List<MapItem> out = mapItems.stream().filter(i -> i.getKind() == MapItem.Kind.OUT_OF_SCOPE).toList();
        if (!out.isEmpty()) {
            m.append("\n## Hors périmètre\n\n");
            out.forEach(i -> m.append("- ").append(i.getText()).append(i.getReason() == null ? "" : " : " + i.getReason()).append('\n'));
        }
        return m.toString();
    }

    /** Creates the drafted epics and stories in the project's Jira project, or updates those already there. */
    public BacklogResult publishBacklog(long projectId, CurrentUser user) {
        return exclusively(projectId, () -> backlog(projectId, user));
    }

    private BacklogResult backlog(long projectId, CurrentUser user) {
        Project project = tx.execute(s -> projects.findById(projectId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable")));
        if (project.getCreationStatus() != Project.CreationStatus.READY) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le projet n'est pas encore créé dans Jira et Confluence");
        }
        List<Deliverable> all = tx.execute(s -> deliverables.findByProjectIdOrderByPosition(projectId));
        List<Deliverable> epics = all.stream().filter(d -> d.getKind() == Deliverable.Kind.EPIC && d.getStatus() == Deliverable.Status.DRAFTED).toList();
        if (epics.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Aucune epic rédigée à publier");
        }
        AtlassianPublishing.IssueTypes types = atlassian.issueTypes(user.sub(), project.getJiraProjectKey());
        int created = 0, updated = 0;
        for (Deliverable epic : epics) {
            String epicKey = epic.getJiraKey();
            if (epicKey == null) {
                epicKey = atlassian.createIssue(user.sub(), project.getJiraProjectKey(), types.epicId(), epic.getTitle(), body(epic), null);
                saveKey(epic.getId(), epicKey);
                created++;
            } else {
                atlassian.updateIssue(user.sub(), epicKey, epic.getTitle(), body(epic));
                updated++;
            }
            for (Deliverable story : all.stream().filter(d -> epic.getId().equals(d.getParentId())).toList()) {
                if (story.getJiraKey() == null) {
                    saveKey(story.getId(), atlassian.createIssue(user.sub(), project.getJiraProjectKey(), types.storyId(), story.getTitle(), story.getBody(), epicKey));
                    created++;
                } else {
                    atlassian.updateIssue(user.sub(), story.getJiraKey(), story.getTitle(), story.getBody());
                    updated++;
                }
            }
        }
        return new BacklogResult(created, updated);
    }

    private static String body(Deliverable epic) {
        return epic.getBody() == null || epic.getBody().isBlank() ? (epic.getPurpose() == null ? "" : epic.getPurpose()) : epic.getBody();
    }

    /** Each key saved at once: a failure halfway leaves the issues already created known, and a retry continues. */
    private void saveKey(long deliverableId, String key) {
        tx.executeWithoutResult(s -> deliverables.findById(deliverableId).orElseThrow().setJiraKey(key));
    }

    private String url(AtlassianPublishing.PageVersion page) {
        return siteUrl + "/wiki" + page.webui();
    }

    private static String cell(String text) {
        return text == null ? "" : text.replace("|", "\\|").replace("\n", " ");
    }

    private static String strip(String base64) {
        int comma = base64.indexOf(',');
        return base64.startsWith("data:") && comma > 0 ? base64.substring(comma + 1) : base64;
    }
}
