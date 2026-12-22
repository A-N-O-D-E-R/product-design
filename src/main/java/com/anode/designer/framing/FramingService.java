package com.anode.designer.framing;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.anode.designer.agent.AgentCaller;
import com.anode.designer.agent.AgentsProperties;
import com.anode.designer.atlassian.AtlassianClient;
import com.anode.designer.project.Project;
import com.anode.designer.project.ProjectRepository;
import com.anode.designer.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

/**
 * The round engine. The app owns the loop: it computes the frontier, holds the lock, decides what the agent is asked and
 * saves only valid rounds; the agent only proposes (questions, summaries, Map proposals and updates). An action that
 * calls the agent runs in three steps: check and take the lock (transaction), call the agent (no transaction), save the
 * result (transaction). If the call fails nothing is saved and the user repeats the action.
 */
@Service
public class FramingService {

    static final Duration LOCK = Duration.ofMinutes(30);
    static final int PAGE_MAX = 100_000;
    static final int PAGES_MAX = 600_000;

    private final ProjectRepository projects;
    private final DecisionRepository decisions;
    private final RoundRepository rounds;
    private final MapItemRepository items;
    private final GlossaryRepository glossary;
    private final DeliverableRepository deliverables;
    private final MockupVersionRepository mockups;
    private final AgentCaller agent;
    private final FramingPrompts prompts;
    private final AgentsProperties agents;
    private final AtlassianClient atlassian;
    private final JsonMapper json;
    private final TransactionTemplate tx;

    public FramingService(ProjectRepository projects, DecisionRepository decisions, RoundRepository rounds, MapItemRepository items,
                          GlossaryRepository glossary, DeliverableRepository deliverables, MockupVersionRepository mockups, AgentCaller agent, FramingPrompts prompts, AgentsProperties agents,
                          AtlassianClient atlassian, JsonMapper json, PlatformTransactionManager transactions) {
        this.projects = projects;
        this.decisions = decisions;
        this.rounds = rounds;
        this.items = items;
        this.glossary = glossary;
        this.deliverables = deliverables;
        this.mockups = mockups;
        this.agent = agent;
        this.prompts = prompts;
        this.agents = agents;
        this.atlassian = atlassian;
        this.json = json;
        this.tx = new TransactionTemplate(transactions);
    }

    /** An agent call prepared under the lock; pages (research) are fetched after the transaction. */
    private record Call(FramingRound.Kind kind, String agentName, String message, Set<Long> decisionIds, List<PageRef> pages) {}

    private record PageRef(String pageId, String title, String url) {}

    // ---------- reading ----------

    public FramingView view(long projectId, CurrentUser user) {
        return tx.execute(s -> view(project(projectId), user));
    }

    // ---------- Mapping ----------

    /** First (or next) Mapping round. */
    public FramingView startMapping(long projectId, CurrentUser user) {
        return act(projectId, user, p -> {
            phase(p, Project.Phase.MAPPING);
            noPending(p);
            List<FramingRound> earlier = context(p, null, null, FramingRound.Kind.MAPPING);
            return call(p, null, FramingRound.Kind.MAPPING, earlier, null,
                    earlier.isEmpty() ? "Commence la cartographie." : "Poursuis la cartographie.");
        }, (p, result) -> {
            noPending(p);
            newRound(p, null, FramingRound.Kind.MAPPING, result);
        });
    }

    /** Keeps the checked parts of the proposed Map, and moves to the Resolving phase. */
    public FramingView validateMap(long projectId, CurrentUser user, FramingView.Keep keep) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            FramingRound round = pendingOrConflict(p);
            AgentReply reply = reply(round);
            if (round.getKind() != FramingRound.Kind.MAPPING || reply.map() == null) {
                throw conflict("Aucune carte n'attend de validation");
            }
            AgentReply.MapProposal map = reply.map();
            p.setDestination(map.destination().strip());
            p.setNotes(map.notes() == null ? "" : map.notes().strip());
            insertDecisions(p, map.decisions(), keep.decisions());
            keepItems(p, MapItem.Kind.FOG, map.fog() == null ? List.of() : map.fog().stream().map(f -> new AgentReply.Excluded(f, null)).toList(), keep.fog());
            keepItems(p, MapItem.Kind.OUT_OF_SCOPE, map.outOfScope(), keep.outOfScope());
            round.setStatus(FramingRound.Status.ACCEPTED);
            p.setPhase(Project.Phase.RESOLVING);
            release(p);
            return view(p, user);
        });
    }

    // ---------- Decisions ----------

    /** Takes a frontier Decision: lock, then its first round. */
    public FramingView claim(long projectId, long decisionId, CurrentUser user) {
        return act(projectId, user, p -> {
            phase(p, Project.Phase.RESOLVING);
            noPending(p);
            Decision d = decision(p, decisionId);
            if (!frontier(decisions.findByProjectIdOrderByPosition(p.getId())).contains(d.getId())) {
                throw conflict("Cette décision n'est pas sur la frontière");
            }
            FramingRound.Kind kind = FramingRound.Kind.valueOf(d.getType().name());
            return call(p, d, kind, List.of(), kind == FramingRound.Kind.RESEARCH ? pages(p, user) : null, "Traite la décision en cours.");
        }, (p, result) -> {
            noPending(p);
            Decision d = decision(p, decisionId);
            if (d.getStatus() != Decision.Status.OPEN) {
                throw conflict("Cette décision a déjà été prise en charge");
            }
            d.setStatus(Decision.Status.CLAIMED);
            newRound(p, d.getId(), FramingRound.Kind.valueOf(d.getType().name()), result);
        });
    }

    /** Answers the open round; the agent replies with the next round or a proposal. */
    public FramingView answer(long projectId, long roundId, CurrentUser user, List<FramingPrompts.Answer> answers) {
        return act(projectId, user, p -> {
            FramingRound round = pendingOrConflict(p);
            if (!round.getId().equals(roundId) || round.getStatus() != FramingRound.Status.OPEN) {
                throw conflict("Cette ronde n'attend plus de réponse");
            }
            String answered = checkAnswers(reply(round), answers);
            List<FramingRound> earlier = new ArrayList<>(context(p, round));
            earlier.set(earlier.size() - 1, copy(round, answered, FramingRound.Status.ANSWERED));
            Decision d = round.getDecisionId() == null ? null : decision(p, round.getDecisionId());
            return call(p, d, round.getKind(), earlier, round.getKind() == FramingRound.Kind.RESEARCH ? pages(p, user) : null,
                    "Poursuis à partir des réponses du dernier échange.");
        }, (p, result) -> {
            FramingRound round = rounds.findById(roundId).orElseThrow();
            if (round.getStatus() != FramingRound.Status.OPEN) {
                throw conflict("Cette ronde a déjà reçu ses réponses");
            }
            round.setAnswers(checkAnswers(reply(round), answers));
            round.setStatus(FramingRound.Status.ANSWERED);
            round.setAnsweredByName(user.name());
            newRound(p, round.getDecisionId(), round.getDeliverableId(), round.getKind(), result);
        });
    }

    /** "Revoir": the proposal (Summary, research findings or Map) is set aside and the agent asked again. */
    public FramingView revise(long projectId, Long decisionId, CurrentUser user) {
        long[] revised = {0};
        return act(projectId, user, p -> {
            FramingRound round = proposal(p, decisionId);
            revised[0] = round.getId();
            List<FramingRound> earlier = new ArrayList<>(context(p, round));
            earlier.set(earlier.size() - 1, copy(round, round.getAnswers(), FramingRound.Status.REVISED));
            Decision d = decisionId == null ? null : decision(p, decisionId);
            boolean research = round.getKind() == FramingRound.Kind.RESEARCH;
            return call(p, d, round.getKind(), earlier, research ? pages(p, user) : null, research
                    ? "L'utilisateur demande d'approfondir ces constats."
                    : "L'utilisateur demande de revoir la proposition du dernier échange : pose les questions nécessaires.");
        }, (p, result) -> {
            FramingRound round = proposal(p, decisionId);
            if (round.getId() != revised[0]) {
                throw conflict("Cette proposition a déjà été revue");
            }
            round.setStatus(FramingRound.Status.REVISED);
            newRound(p, decisionId, round.getKind(), result);
        });
    }

    /** "Valider la décision": the Summary settles it; a proposed Map update then waits for the user. */
    public FramingView validateSummary(long projectId, long decisionId, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            FramingRound round = proposal(p, decisionId);
            AgentReply reply = reply(round);
            if (AgentReply.blank(reply.summary())) {
                throw conflict("Aucune synthèse n'attend de validation");
            }
            Decision d = decision(p, decisionId);
            d.setStatus(Decision.Status.SETTLED);
            d.setSummary(reply.summary().strip());
            d.setArtifact(reply.artifact() != null ? reply.artifact() : lastArtifact(decisionId));
            d.setSources(reply.sources() == null ? null : json.writeValueAsString(reply.sources()));
            d.setSettledBySub(user.sub());
            d.setSettledByName(user.name());
            d.setSettledAt(Instant.now());
            addTerms(p, reply.glossary());
            if (reply.mapUpdate() != null && !reply.mapUpdate().isEmpty()) {
                round.setStatus(FramingRound.Status.UPDATE_PENDING);
            } else {
                round.setStatus(FramingRound.Status.ACCEPTED);
                release(p);
            }
            return view(p, user);
        });
    }

    /** Applies the checked parts of the Map update proposed with the last settled Decision. */
    public FramingView applyMapUpdate(long projectId, CurrentUser user, FramingView.Keep keep) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            FramingRound round = pendingOrConflict(p);
            if (round.getStatus() != FramingRound.Status.UPDATE_PENDING) {
                throw conflict("Aucune mise à jour de la carte n'attend de validation");
            }
            AgentReply.MapUpdate update = reply(round).mapUpdate();
            insertDecisions(p, update.decisions(), keep.decisions());
            keepItems(p, MapItem.Kind.OUT_OF_SCOPE, update.outOfScope(), keep.outOfScope());
            List<String> cleared = kept(update.fogCleared(), keep.fog());
            items.findByProjectIdOrderById(p.getId()).stream()
                    .filter(i -> i.getKind() == MapItem.Kind.FOG && cleared.stream().anyMatch(c -> c.strip().equalsIgnoreCase(i.getText().strip())))
                    .forEach(i -> i.setCleared(true));
            round.setStatus(FramingRound.Status.ACCEPTED);
            release(p);
            return view(p, user);
        });
    }

    /** A task Decision: "C'est fait" (collect the result), "Pas encore" (back to the frontier), "Impossible" (out of scope). */
    public FramingView task(long projectId, long decisionId, CurrentUser user, FramingView.TaskOutcome outcome) {
        if (outcome == FramingView.TaskOutcome.DONE) {
            return act(projectId, user, p -> {
                FramingRound round = taskRound(p, decisionId);
                return call(p, decision(p, decisionId), FramingRound.Kind.TASK_RESULT, List.of(round), null,
                        "La tâche est faite : recueille ce qui a été obtenu.");
            }, (p, result) -> {
                taskRound(p, decisionId).setStatus(FramingRound.Status.ACCEPTED);
                newRound(p, decisionId, FramingRound.Kind.TASK_RESULT, result);
            });
        }
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            taskRound(p, decisionId).setStatus(FramingRound.Status.ACCEPTED);
            Decision d = decision(p, decisionId);
            if (outcome == FramingView.TaskOutcome.LATER) {
                d.setStatus(Decision.Status.OPEN);
            } else {
                d.setStatus(Decision.Status.RULED_OUT);
                items.save(MapItem.of(p.getId(), MapItem.Kind.OUT_OF_SCOPE, d.getTitle(), "Tâche impossible"));
            }
            release(p);
            return view(p, user);
        });
    }

    /** Leaves the round to others (the pending round, if any, stays for whoever continues). */
    public FramingView releaseLock(long projectId, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            if (user.sub().equals(p.getLockOwner())) {
                release(p);
            }
            return view(p, user);
        });
    }

    /** "Passer à la conception": only once no Decision is open and the Fog is empty. */
    public FramingView toDesign(long projectId, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            if (!canDesign(p)) {
                throw conflict("Il reste des décisions ouvertes ou du brouillard");
            }
            p.setPhase(Project.Phase.DESIGN);
            release(p);
            return view(p, user);
        });
    }

    /** "Passer à la rédaction" (or "Passer la conception"): the Design phase is optional; only no round may be pending. */
    public FramingView toWriting(long projectId, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            phase(p, Project.Phase.DESIGN);
            noPending(p);
            p.setPhase(Project.Phase.WRITING);
            release(p);
            return view(p, user);
        });
    }

    // ---------- Design ----------

    /** "Démarrer la conception": the first Product round; the Product deliverable is created with it. */
    public FramingView startProduct(long projectId, CurrentUser user) {
        return act(projectId, user, p -> {
            phase(p, Project.Phase.DESIGN);
            noPending(p);
            if (design(p, Deliverable.Kind.PRODUCT).findAny().isPresent()) {
                throw conflict("La conception est déjà démarrée");
            }
            return call(p, null, FramingRound.Kind.PRODUCT, List.of(), null, "Commence le cadrage du produit (PRODUCT.md).");
        }, (p, result) -> {
            noPending(p);
            if (design(p, Deliverable.Kind.PRODUCT).findAny().isPresent()) {
                throw conflict("La conception est déjà démarrée");
            }
            Deliverable product = new Deliverable();
            product.setProjectId(p.getId());
            product.setKind(Deliverable.Kind.PRODUCT);
            product.setTitle("Produit");
            product.setPosition(nextPosition(p));
            deliverables.save(product);
            newRound(p, null, product.getId(), FramingRound.Kind.PRODUCT, result);
        });
    }

    /** The agent proposes the surfaces to give a brief, once the Product is validated. */
    public FramingView proposeSurfaces(long projectId, CurrentUser user) {
        return act(projectId, user, p -> {
            phase(p, Project.Phase.DESIGN);
            noPending(p);
            if (design(p, Deliverable.Kind.PRODUCT).noneMatch(d -> d.getStatus() == Deliverable.Status.DRAFTED)) {
                throw conflict("Validez d'abord le produit");
            }
            if (design(p, Deliverable.Kind.SURFACE).findAny().isPresent()) {
                throw conflict("Les surfaces sont déjà validées");
            }
            return call(p, null, FramingRound.Kind.SURFACES, context(p, null, null, FramingRound.Kind.SURFACES), null,
                    "Propose les surfaces à concevoir.");
        }, (p, result) -> {
            noPending(p);
            newRound(p, null, null, FramingRound.Kind.SURFACES, result);
        });
    }

    /** Keeps the checked surfaces (refs in keep.decisions); the design System comes with them. */
    public FramingView validateSurfaces(long projectId, CurrentUser user, FramingView.Keep keep) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            FramingRound round = writingProposal(p, null, FramingRound.Kind.SURFACES);
            List<String> kept = keep.decisions() == null ? List.of() : keep.decisions();
            int position = nextPosition(p);
            for (AgentReply.Surface surface : reply(round).surfaces()) {
                if (kept.contains(surface.ref())) {
                    Deliverable d = new Deliverable();
                    d.setProjectId(p.getId());
                    d.setKind(Deliverable.Kind.SURFACE);
                    d.setPosition(position++);
                    d.setTitle(surface.title().strip());
                    d.setPurpose(surface.purpose());
                    d.setMode(surface.mode());
                    deliverables.save(d);
                }
            }
            if (design(p, Deliverable.Kind.SURFACE).findAny().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Gardez au moins une surface");
            }
            Deliverable system = new Deliverable();
            system.setProjectId(p.getId());
            system.setKind(Deliverable.Kind.SYSTEM);
            system.setTitle("Système de design");
            system.setPosition(position);
            deliverables.save(system);
            round.setStatus(FramingRound.Status.ACCEPTED);
            release(p);
            return view(p, user);
        });
    }

    /** "Voir la maquette" (or "Régénérer"): the agent builds the surface's page; saved straight away as the next version. */
    public FramingView mockup(long projectId, long deliverableId, CurrentUser user) {
        return act(projectId, user, p -> {
            Deliverable d = briefed(p, deliverableId);
            noPending(p);
            return call(p, null, FramingRound.Kind.MOCKUP, List.of(), null, "Construis la maquette de la surface « " + d.getTitle() + " ».");
        }, (p, result) -> {
            noPending(p);
            Deliverable d = briefed(p, deliverableId);
            FramingRound round = newRound(p, null, d.getId(), FramingRound.Kind.MOCKUP, result);
            round.setStatus(FramingRound.Status.ACCEPTED);
            saveMockup(d, result.reply().html(), "Maquette générée", user);
            release(p);
        });
    }

    /** Live: the agent proposes variants of the element picked in the mockup. */
    public FramingView variants(long projectId, long deliverableId, CurrentUser user, FramingView.Pick pick) {
        if (pick == null || AgentReply.blank(pick.outerHtml()) || AgentReply.blank(pick.action())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez un élément et une action");
        }
        if (pick.outerHtml().length() > AgentReply.MOCKUP_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Élément trop grand : choisissez-en un plus petit");
        }
        return act(projectId, user, p -> {
            Deliverable d = briefed(p, deliverableId);
            noPending(p);
            MockupVersion current = latestMockup(d).orElseThrow(() -> conflict("Pas encore de maquette pour cette surface"));
            return call(p, null, FramingRound.Kind.VARIANTS, List.of(), null, prompts.variantsRequest(d, current.getHtml(), pick));
        }, (p, result) -> {
            noPending(p);
            newRound(p, null, briefed(p, deliverableId).getId(), FramingRound.Kind.VARIANTS, result).setAnswers(json.writeValueAsString(pick));
        });
    }

    /** "Garder": the page with the chosen variant in place becomes the next version. */
    public FramingView keepVariant(long projectId, long deliverableId, CurrentUser user, FramingView.KeepVariant keep) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            FramingRound round = variantsRound(p, deliverableId);
            List<AgentReply.Variant> variants = reply(round).variants();
            if (keep == null || keep.choice() < 0 || keep.choice() >= variants.size() || AgentReply.blank(keep.html())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Variante inconnue");
            }
            saveMockup(deliverable(p, deliverableId), keep.html(), "Variante « " + variants.get(keep.choice()).label() + " »", user);
            round.setStatus(FramingRound.Status.ACCEPTED);
            release(p);
            return view(p, user);
        });
    }

    /** "Abandonner": the variants are set aside, the mockup is unchanged. */
    public FramingView discardVariants(long projectId, long deliverableId, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            variantsRound(p, deliverableId).setStatus(FramingRound.Status.REVISED);
            release(p);
            return view(p, user);
        });
    }

    /** Makes an earlier version the current one again (as a new version: nothing is lost). */
    public FramingView restoreMockup(long projectId, long deliverableId, int version, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            noPending(p);
            Deliverable d = deliverable(p, deliverableId);
            MockupVersion old = mockups.findByDeliverableIdAndVersion(d.getId(), version)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Version introuvable"));
            saveMockup(d, old.getHtml(), "Version " + version + " restaurée", user);
            release(p);
            return view(p, user);
        });
    }

    /** A mockup's HTML: the given version, or the latest. */
    public String mockupHtml(long projectId, long deliverableId, Integer version) {
        return tx.execute(s -> {
            Deliverable d = deliverable(project(projectId), deliverableId);
            return (version == null ? latestMockup(d) : mockups.findByDeliverableIdAndVersion(d.getId(), version))
                    .map(MockupVersion::getHtml).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pas de maquette"));
        });
    }

    /** The validated PRODUCT.md or DESIGN.md. */
    public String designFile(long projectId, Deliverable.Kind kind) {
        return tx.execute(s -> design(project(projectId), kind).filter(d -> d.getStatus() == Deliverable.Status.DRAFTED)
                .map(Deliverable::getBody).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document pas encore validé")));
    }

    private void saveMockup(Deliverable d, String html, String origin, CurrentUser user) {
        String clean = MockupHtml.sanitize(html);
        if (clean.length() > AgentReply.MOCKUP_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Maquette trop grande");
        }
        MockupVersion v = new MockupVersion();
        v.setDeliverableId(d.getId());
        v.setVersion(latestMockup(d).map(MockupVersion::getVersion).orElse(0) + 1);
        v.setHtml(clean);
        v.setOrigin(origin);
        v.setCreatedByName(user.name());
        v.setCreatedAt(Instant.now());
        mockups.save(v);
    }

    private java.util.Optional<MockupVersion> latestMockup(Deliverable d) {
        return mockups.findFirstByDeliverableIdOrderByVersionDesc(d.getId());
    }

    /** A surface whose brief is validated: it may get a mockup. */
    private Deliverable briefed(Project p, long deliverableId) {
        if (p.getPhase().ordinal() < Project.Phase.DESIGN.ordinal()) {
            throw conflict("Action impossible dans cette phase du cadrage");
        }
        Deliverable d = deliverable(p, deliverableId);
        if (d.getKind() != Deliverable.Kind.SURFACE || d.getStatus() != Deliverable.Status.DRAFTED) {
            throw conflict("Validez d'abord le brief de cette surface");
        }
        return d;
    }

    private FramingRound variantsRound(Project p, long deliverableId) {
        FramingRound round = pendingOrConflict(p);
        if (round.getKind() != FramingRound.Kind.VARIANTS || !Objects.equals(round.getDeliverableId(), deliverableId)) {
            throw conflict("Aucune variante n'attend de choix pour cette maquette");
        }
        return round;
    }

    private java.util.stream.Stream<Deliverable> design(Project p, Deliverable.Kind kind) {
        return deliverables.findByProjectIdOrderByPosition(p.getId()).stream().filter(d -> d.getKind() == kind);
    }

    private int nextPosition(Project p) {
        return deliverables.findByProjectIdOrderByPosition(p.getId()).stream().mapToInt(Deliverable::getPosition).max().orElse(-1) + 1;
    }

    // ---------- Writing ----------

    /** The agent proposes the writing plan: spec pages and epics. */
    public FramingView proposePlan(long projectId, CurrentUser user) {
        return act(projectId, user, p -> {
            phase(p, Project.Phase.WRITING);
            noPending(p);
            if (deliverables.findByProjectIdOrderByPosition(p.getId()).stream().anyMatch(d -> !Deliverable.DESIGN.contains(d.getKind()))) {
                throw conflict("Le plan de rédaction est déjà validé");
            }
            return call(p, null, FramingRound.Kind.PLAN, context(p, null, null, FramingRound.Kind.PLAN), null, "Propose le plan de rédaction.");
        }, (p, result) -> {
            noPending(p);
            newRound(p, null, null, FramingRound.Kind.PLAN, result);
        });
    }

    /** Keeps the checked pages and epics of the proposed plan (refs in keep.decisions). */
    public FramingView validatePlan(long projectId, CurrentUser user, FramingView.Keep keep) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            FramingRound round = writingProposal(p, null, FramingRound.Kind.PLAN);
            AgentReply.WritingPlan plan = reply(round).plan();
            List<String> kept = keep.decisions() == null ? List.of() : keep.decisions();
            int start = nextPosition(p), position = start;
            for (Deliverable.Kind kind : List.of(Deliverable.Kind.PAGE, Deliverable.Kind.EPIC)) {
                List<AgentReply.PlanItem> items = kind == Deliverable.Kind.PAGE ? plan.pages() : plan.epics();
                for (AgentReply.PlanItem item : items == null ? List.<AgentReply.PlanItem>of() : items) {
                    if (kept.contains(item.ref())) {
                        Deliverable d = new Deliverable();
                        d.setProjectId(p.getId());
                        d.setKind(kind);
                        d.setPosition(position++);
                        d.setTitle(item.title().strip());
                        d.setPurpose(item.purpose());
                        deliverables.save(d);
                    }
                }
            }
            if (position == start) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Gardez au moins une page ou une epic");
            }
            round.setStatus(FramingRound.Status.ACCEPTED);
            release(p);
            return view(p, user);
        });
    }

    /**
     * The agent drafts (again if already drafted) one page or one epic's stories in the Writing phase; the Product, a
     * surface's brief or the design System in the Design phase (those start with rounds of questions).
     */
    public FramingView draft(long projectId, long deliverableId, CurrentUser user) {
        return act(projectId, user, p -> {
            noPending(p);
            Deliverable d = deliverable(p, deliverableId);
            phase(p, Deliverable.DESIGN.contains(d.getKind()) ? Project.Phase.DESIGN : Project.Phase.WRITING);
            if (d.getKind() == Deliverable.Kind.SURFACE && design(p, Deliverable.Kind.PRODUCT).noneMatch(x -> x.getStatus() == Deliverable.Status.DRAFTED)) {
                throw conflict("Validez d'abord le produit");
            }
            if (d.getKind() == Deliverable.Kind.SYSTEM && design(p, Deliverable.Kind.SURFACE).noneMatch(x -> x.getStatus() == Deliverable.Status.DRAFTED)) {
                throw conflict("Validez d'abord le brief d'au moins une surface");
            }
            String what = d.getTitle() + " »" + (d.getPurpose() == null ? "." : " : " + d.getPurpose());
            return call(p, null, roundKind(d), context(p, null, d.getId(), null), null, switch (d.getKind()) {
                case PAGE -> "Rédige la page « " + what;
                case EPIC -> "Découpe en stories l'epic « " + what;
                case PRODUCT -> "Reprends le cadrage du produit (PRODUCT.md).";
                case SURFACE -> "Conçois le brief de la surface « " + what + (d.getMode() == null ? "" : " (mode " + d.getMode() + ")");
                case SYSTEM -> "Propose le système de design (DESIGN.md).";
                case STORY -> throw new IllegalStateException();
            });
        }, (p, result) -> {
            noPending(p);
            Deliverable d = deliverable(p, deliverableId);
            newRound(p, null, d.getId(), roundKind(d), result);
        });
    }

    private static FramingRound.Kind roundKind(Deliverable d) {
        return switch (d.getKind()) {
            case PAGE -> FramingRound.Kind.PAGE;
            case EPIC -> FramingRound.Kind.EPIC;
            case PRODUCT -> FramingRound.Kind.PRODUCT;
            case SURFACE -> FramingRound.Kind.BRIEF;
            case SYSTEM -> FramingRound.Kind.SYSTEM;
            case STORY -> throw new IllegalStateException();
        };
    }

    /** Keeps the proposed page, or the proposed stories (replacing the epic's stories not yet in Jira). */
    public FramingView validateDraft(long projectId, long deliverableId, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            Deliverable d = deliverable(p, deliverableId);
            FramingRound round = writingProposal(p, d.getId(), roundKind(d));
            AgentReply reply = reply(round);
            d.setBody(reply.markdown() == null ? "" : reply.markdown().strip());
            d.setStatus(Deliverable.Status.DRAFTED);
            d.setUpdatedAt(Instant.now());
            if (d.getKind() == Deliverable.Kind.EPIC) {
                List<Deliverable> all = deliverables.findByProjectIdOrderByPosition(p.getId());
                all.stream().filter(x -> d.getId().equals(x.getParentId()) && x.getJiraKey() == null).forEach(deliverables::delete);
                int position = all.stream().mapToInt(Deliverable::getPosition).max().orElse(0);
                for (AgentReply.Story story : reply.stories()) {
                    Deliverable st = new Deliverable();
                    st.setProjectId(p.getId());
                    st.setKind(Deliverable.Kind.STORY);
                    st.setParentId(d.getId());
                    st.setPosition(++position);
                    st.setTitle(story.title().strip());
                    st.setBody(story.story().strip() + "\n\nCritères d'acceptation :\n"
                            + String.join("\n", story.acceptance().stream().map(a -> "- " + a.strip()).toList()));
                    st.setStatus(Deliverable.Status.DRAFTED);
                    st.setUpdatedAt(Instant.now());
                    deliverables.save(st);
                }
            }
            round.setStatus(FramingRound.Status.ACCEPTED);
            release(p);
            return view(p, user);
        });
    }

    /** "Revoir" a proposed list (deliverableId null: the plan or the surfaces, by listKind) or draft. */
    public FramingView reviseWriting(long projectId, Long deliverableId, FramingRound.Kind listKind, CurrentUser user) {
        long[] revised = {0};
        return act(projectId, user, p -> {
            FramingRound round = writingProposal(p, deliverableId, deliverableId == null ? listKind : null);
            if (round.getKind() == FramingRound.Kind.VARIANTS) {
                throw conflict("Aucune proposition de rédaction n'attend de réponse ici");
            }
            revised[0] = round.getId();
            List<FramingRound> earlier = new ArrayList<>(context(p, round));
            earlier.set(earlier.size() - 1, copy(round, null, FramingRound.Status.REVISED));
            Deliverable d = deliverableId == null ? null : deliverable(p, deliverableId);
            return call(p, null, round.getKind(), earlier, null, "L'utilisateur demande de revoir la proposition du dernier échange"
                    + (d != null ? " (« " + d.getTitle() + " »)." : listKind == FramingRound.Kind.PLAN ? " (le plan)." : " (les surfaces)."));
        }, (p, result) -> {
            FramingRound round = writingProposal(p, deliverableId, deliverableId == null ? listKind : null);
            if (round.getId() != revised[0]) {
                throw conflict("Cette proposition a déjà été revue");
            }
            round.setStatus(FramingRound.Status.REVISED);
            newRound(p, null, deliverableId, round.getKind(), result);
        });
    }

    /** "Terminer le cadrage": once something is written. */
    public FramingView finish(long projectId, CurrentUser user) {
        return tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            phase(p, Project.Phase.WRITING);
            noPending(p);
            if (deliverables.findByProjectIdOrderByPosition(p.getId()).stream().noneMatch(d -> !Deliverable.DESIGN.contains(d.getKind()) && d.getStatus() == Deliverable.Status.DRAFTED)) {
                throw conflict("Rédigez au moins une page ou une epic avant de terminer");
            }
            p.setPhase(Project.Phase.DONE);
            release(p);
            return view(p, user);
        });
    }

    private FramingRound writingProposal(Project p, Long deliverableId, FramingRound.Kind kind) {
        FramingRound round = pendingOrConflict(p);
        if (round.getStatus() != FramingRound.Status.PROPOSED || !Objects.equals(round.getDeliverableId(), deliverableId)
                || (kind != null && round.getKind() != kind)) {
            throw conflict("Aucune proposition de rédaction n'attend de réponse ici");
        }
        return round;
    }

    private Deliverable deliverable(Project p, long id) {
        return deliverables.findById(id).filter(d -> d.getProjectId().equals(p.getId()) && d.getKind() != Deliverable.Kind.STORY)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Élément du plan introuvable"));
    }

    // ---------- engine ----------

    private FramingView act(long projectId, CurrentUser user, Function<Project, Call> prepare, BiConsumer<Project, AgentCaller.Result<AgentReply>> apply) {
        Call call = tx.execute(s -> {
            Project p = project(projectId);
            ready(p);
            acquire(p, user);
            return prepare.apply(p);
        });
        String message = call.pages() == null ? call.message()
                : call.message().replace(FramingPrompts.PAGES_MARK, prompts.pagesSection(pageTexts(call.pages(), user)));
        AgentCaller.Result<AgentReply> result = agent.call(call.agentName(), prompts.instructions(call.kind()), message, user.username(),
                AgentReply.class, reply -> reply.problems(call.kind(), call.decisionIds()));
        return tx.execute(s -> {
            Project p = project(projectId);
            if (!user.sub().equals(p.getLockOwner())) {
                throw conflict("Le verrou de la ronde a été repris par " + p.getLockOwnerName());
            }
            apply.accept(p, result);
            return view(p, user);
        });
    }

    private Call call(Project p, Decision current, FramingRound.Kind kind, List<FramingRound> earlier, List<FramingPrompts.PageText> pages, String request) {
        List<Decision> all = decisions.findByProjectIdOrderByPosition(p.getId());
        boolean writing = p.getPhase().ordinal() >= Project.Phase.DESIGN.ordinal();
        String message = prompts.message(p, all, items.findByProjectIdOrderById(p.getId()), glossary.findByProjectIdOrderByTerm(p.getId()),
                current, earlier, pages == null ? null : FramingPrompts.PAGES_LATER, writing ? deliverables.findByProjectIdOrderByPosition(p.getId()) : null, request);
        String agentName = kind == FramingRound.Kind.RESEARCH ? agents.research() : agents.framing();
        List<PageRef> refs = pages == null ? null
                : p.getPages().stream().map(pg -> new PageRef(pg.getPageId(), pg.getTitle(), pg.getUrl())).toList();
        return new Call(kind, agentName, message, all.stream().map(Decision::getId).collect(Collectors.toSet()), refs);
    }

    private void newRound(Project p, Long decisionId, FramingRound.Kind kind, AgentCaller.Result<AgentReply> result) {
        newRound(p, decisionId, null, kind, result);
    }

    private FramingRound newRound(Project p, Long decisionId, Long deliverableId, FramingRound.Kind kind, AgentCaller.Result<AgentReply> result) {
        FramingRound round = new FramingRound();
        round.setProjectId(p.getId());
        round.setDecisionId(decisionId);
        round.setDeliverableId(deliverableId);
        round.setKind(kind);
        round.setSequence(context(p, decisionId, deliverableId, kind).size() + 1);
        round.setRunId(result.runId());
        round.setReply(result.json());
        round.setStatus(kind != FramingRound.Kind.TASK && result.reply().hasQuestions() ? FramingRound.Status.OPEN : FramingRound.Status.PROPOSED);
        round.setCreatedAt(Instant.now());
        rounds.save(round);
        p.setLockExpiresAt(Instant.now().plus(LOCK));
        return round;
    }

    /** Marks a research round: the project's pages are read later, outside the transaction (see {@link #pageTexts}). */
    private static List<FramingPrompts.PageText> pages(Project p, CurrentUser user) {
        return FramingPrompts.PAGES_LATER;
    }

    /** The selected Confluence pages' texts, read with the user's token, size-limited. No transaction held. */
    private List<FramingPrompts.PageText> pageTexts(List<PageRef> refs, CurrentUser user) {
        List<FramingPrompts.PageText> texts = new ArrayList<>();
        int total = 0;
        for (PageRef page : refs) {
            String text = atlassian.pageText(user.sub(), page.pageId());
            if (text.length() > PAGE_MAX) {
                text = text.substring(0, PAGE_MAX) + "\n[… page tronquée]";
            }
            if (total + text.length() > PAGES_MAX) {
                texts.add(new FramingPrompts.PageText(page.title(), page.url(), "[non incluse : limite de taille atteinte]"));
                continue;
            }
            total += text.length();
            texts.add(new FramingPrompts.PageText(page.title(), page.url(), text));
        }
        return texts;
    }

    private void insertDecisions(Project p, List<AgentReply.NewDecision> proposed, List<String> keep) {
        List<AgentReply.NewDecision> kept = proposed == null ? List.of()
                : proposed.stream().filter(d -> keep != null && keep.contains(d.ref())).toList();
        int position = decisions.findByProjectIdOrderByPosition(p.getId()).size();
        Map<String, Decision> byRef = new HashMap<>();
        for (AgentReply.NewDecision n : kept) {
            Decision d = new Decision();
            d.setProjectId(p.getId());
            d.setPosition(position++);
            d.setTitle(n.title().strip());
            d.setType(Decision.Type.valueOf(n.type().toUpperCase()));
            d.setQuestion(n.question().strip());
            byRef.put(n.ref(), decisions.save(d));
        }
        Set<Long> existing = decisions.findByProjectIdOrderByPosition(p.getId()).stream().map(Decision::getId).collect(Collectors.toSet());
        for (AgentReply.NewDecision n : kept) {
            for (String blocker : n.blockedBy() == null ? List.<String>of() : n.blockedBy()) {
                Long id = byRef.containsKey(blocker) ? byRef.get(blocker).getId()
                        : blocker.startsWith("#") ? AgentReply.parseId(blocker) : null;
                if (id != null && existing.contains(id)) {
                    byRef.get(n.ref()).getBlockedBy().add(id);
                }
            }
        }
    }

    private void keepItems(Project p, MapItem.Kind kind, List<AgentReply.Excluded> proposed, List<Integer> keep) {
        for (AgentReply.Excluded e : kept(proposed, keep)) {
            if (!AgentReply.blank(e.text())) {
                items.save(MapItem.of(p.getId(), kind, e.text().strip(), e.reason()));
            }
        }
    }

    private static <T> List<T> kept(List<T> proposed, List<Integer> keep) {
        if (proposed == null || keep == null) {
            return List.of();
        }
        return keep.stream().filter(i -> i != null && i >= 0 && i < proposed.size()).distinct().map(proposed::get).toList();
    }

    private void addTerms(Project p, List<AgentReply.Term> terms) {
        if (terms == null) {
            return;
        }
        List<GlossaryTerm> current = glossary.findByProjectIdOrderByTerm(p.getId());
        for (AgentReply.Term t : terms) {
            if (AgentReply.blank(t.term()) || AgentReply.blank(t.definition())) {
                continue;
            }
            GlossaryTerm term = current.stream().filter(g -> g.getTerm().equalsIgnoreCase(t.term().strip())).findFirst().orElseGet(() -> {
                GlossaryTerm fresh = new GlossaryTerm();
                fresh.setProjectId(p.getId());
                fresh.setTerm(t.term().strip());
                return fresh;
            });
            term.setDefinition(t.definition().strip());
            term.setAvoid(t.avoid());
            glossary.save(term);
        }
    }

    /** Checks the answers against the questions; returns them as JSON. */
    private String checkAnswers(AgentReply reply, List<FramingPrompts.Answer> answers) {
        List<FramingPrompts.Answer> given = answers == null ? List.of() : answers;
        for (AgentReply.Question q : reply.questions()) {
            FramingPrompts.Answer a = given.stream().filter(x -> q.id().equals(x.questionId())).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Répondez à « " + q.title() + " »"));
            List<Integer> choices = a.choices() == null ? List.of() : a.choices();
            if (choices.stream().anyMatch(i -> i == null || i < 0 || i >= q.options().size())
                    || (!q.isMultiple() && choices.size() > 1)
                    || (choices.isEmpty() && AgentReply.blank(a.other()))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Réponse invalide à « " + q.title() + " »");
            }
        }
        return json.writeValueAsString(given.stream()
                .map(a -> new FramingPrompts.Answer(a.questionId(), a.choices() == null ? List.of() : a.choices(), a.other())).toList());
    }

    // ---------- state ----------

    private FramingView view(Project p, CurrentUser user) {
        List<Decision> all = decisions.findByProjectIdOrderByPosition(p.getId());
        List<FramingRound> allRounds = rounds.findByProjectIdOrderById(p.getId());
        List<MapItem> mapItems = items.findByProjectIdOrderById(p.getId());
        FramingRound pending = allRounds.stream().filter(FramingRound::isPending).reduce((a, b) -> b).orElse(null);
        boolean locked = p.getLockOwner() != null && p.getLockExpiresAt() != null && p.getLockExpiresAt().isAfter(Instant.now());
        Map<Long, Long> roundCounts = allRounds.stream().filter(r -> r.getDecisionId() != null)
                .collect(Collectors.groupingBy(FramingRound::getDecisionId, Collectors.counting()));
        return new FramingView(p.getPhase(), p.getDestination(), p.getNotes(),
                locked ? new FramingView.Lock(p.getLockOwnerName(), user.sub().equals(p.getLockOwner()), p.getLockExpiresAt()) : null,
                canDesign(p), allRounds.stream().anyMatch(r -> r.getKind() == FramingRound.Kind.MAPPING),
                all.stream().map(this::decisionView).toList(), frontier(all),
                mapItems.stream().filter(i -> i.getKind() == MapItem.Kind.FOG && !i.isCleared()).map(i -> new FramingView.Item(i.getId(), i.getText(), i.getReason())).toList(),
                mapItems.stream().filter(i -> i.getKind() == MapItem.Kind.OUT_OF_SCOPE).map(i -> new FramingView.Item(i.getId(), i.getText(), i.getReason())).toList(),
                glossary.findByProjectIdOrderByTerm(p.getId()).stream().map(t -> new FramingView.Term(t.getTerm(), t.getDefinition(), t.getAvoid())).toList(),
                pending == null ? null : new FramingView.RoundView(pending.getId(), pending.getDecisionId(), pending.getDeliverableId(),
                        pending.getKind(), pending.getSequence(), pending.getStatus(), reply(pending),
                        pending.getKind() == FramingRound.Kind.VARIANTS ? json.readValue(pending.getAnswers(), FramingView.Pick.class) : null),
                deliverables.findByProjectIdOrderByPosition(p.getId()).stream().map(d -> new FramingView.DeliverableView(d.getId(), d.getKind(),
                        d.getParentId(), d.getTitle(), d.getPurpose(), d.getBody(), d.getStatus(), d.getJiraKey(), d.getMode(),
                        d.getKind() == Deliverable.Kind.SURFACE ? mockups.versions(d.getId()) : List.of())).toList(),
                all.stream().filter(d -> d.getStatus() == Decision.Status.SETTLED).sorted(Comparator.comparing(Decision::getSettledAt))
                        .map(d -> new FramingView.History(d.getId(), d.getTitle(), d.getType(), roundCounts.getOrDefault(d.getId(), 0L).intValue(),
                                d.getSettledByName(), d.getSettledAt())).toList());
    }

    private FramingView.DecisionView decisionView(Decision d) {
        return new FramingView.DecisionView(d.getId(), d.getTitle(), d.getType(), d.getStatus(), d.getQuestion(), d.getSummary(), d.getArtifact(),
                d.getSources() == null ? null : List.of(json.readValue(d.getSources(), AgentReply.Source[].class)),
                List.copyOf(d.getBlockedBy()), d.getSettledByName(), d.getSettledAt());
    }

    /** Open Decisions whose blockers are all settled or ruled out. */
    static List<Long> frontier(List<Decision> all) {
        Set<Long> resolved = all.stream().filter(Decision::isResolved).map(Decision::getId).collect(Collectors.toSet());
        return all.stream().filter(d -> d.getStatus() == Decision.Status.OPEN && resolved.containsAll(d.getBlockedBy()))
                .map(Decision::getId).toList();
    }

    private boolean canDesign(Project p) {
        return p.getPhase() == Project.Phase.RESOLVING
                && decisions.findByProjectIdOrderByPosition(p.getId()).stream().allMatch(Decision::isResolved)
                && items.findByProjectIdOrderById(p.getId()).stream().noneMatch(i -> i.getKind() == MapItem.Kind.FOG && !i.isCleared())
                && rounds.findByProjectIdOrderById(p.getId()).stream().noneMatch(FramingRound::isPending);
    }

    /**
     * The rounds of one context: a Decision, a Deliverable's drafting (its mockup and variants rounds left out), or
     * without either the Mapping, the plan or the surfaces, told apart by kind.
     */
    private List<FramingRound> context(Project p, Long decisionId, Long deliverableId, FramingRound.Kind kind) {
        return rounds.findByProjectIdOrderById(p.getId()).stream()
                .filter(r -> Objects.equals(r.getDecisionId(), decisionId) && Objects.equals(r.getDeliverableId(), deliverableId)
                        && (decisionId != null || (deliverableId == null ? r.getKind() == kind : !LIVE.contains(r.getKind()) || r.getKind() == kind)))
                .toList();
    }

    private static final Set<FramingRound.Kind> LIVE = java.util.EnumSet.of(FramingRound.Kind.MOCKUP, FramingRound.Kind.VARIANTS);

    private List<FramingRound> context(Project p, FramingRound round) {
        return context(p, round.getDecisionId(), round.getDeliverableId(), round.getKind());
    }


    private FramingRound pendingOrConflict(Project p) {
        return rounds.findByProjectIdOrderById(p.getId()).stream().filter(FramingRound::isPending).reduce((a, b) -> b)
                .orElseThrow(() -> conflict("Aucune ronde en attente"));
    }

    private void noPending(Project p) {
        if (rounds.findByProjectIdOrderById(p.getId()).stream().anyMatch(FramingRound::isPending)) {
            throw conflict("Une ronde est déjà en cours");
        }
    }

    /** The proposal waiting for validation in this context (a Decision, or the Mapping when decisionId is null). */
    private FramingRound proposal(Project p, Long decisionId) {
        FramingRound round = pendingOrConflict(p);
        if (round.getStatus() != FramingRound.Status.PROPOSED || !Objects.equals(round.getDecisionId(), decisionId)
                || round.getKind() == FramingRound.Kind.TASK || round.getDeliverableId() != null
                || (decisionId == null && round.getKind() != FramingRound.Kind.MAPPING)) {
            throw conflict("Aucune proposition n'attend de réponse pour cette décision");
        }
        return round;
    }

    private FramingRound taskRound(Project p, long decisionId) {
        FramingRound round = pendingOrConflict(p);
        if (round.getStatus() != FramingRound.Status.PROPOSED || round.getKind() != FramingRound.Kind.TASK || !round.getDecisionId().equals(decisionId)) {
            throw conflict("Cette tâche n'attend pas de réponse");
        }
        return round;
    }

    private String lastArtifact(long decisionId) {
        return rounds.findByDecisionIdOrderById(decisionId).stream().map(r -> reply(r).artifact()).filter(Objects::nonNull).reduce((a, b) -> b).orElse(null);
    }

    private AgentReply reply(FramingRound round) {
        return json.readValue(round.getReply(), AgentReply.class);
    }

    /** A detached copy, to describe a round as it will be saved without saving it yet. */
    private static FramingRound copy(FramingRound round, String answers, FramingRound.Status status) {
        FramingRound copy = new FramingRound();
        copy.setKind(round.getKind());
        copy.setReply(round.getReply());
        copy.setAnswers(answers);
        copy.setStatus(status);
        return copy;
    }

    private void acquire(Project p, CurrentUser user) {
        Instant now = Instant.now();
        if (p.getLockOwner() != null && !p.getLockOwner().equals(user.sub()) && p.getLockExpiresAt() != null && p.getLockExpiresAt().isAfter(now)) {
            throw conflict("Ronde en cours par " + p.getLockOwnerName() + " : le projet est en lecture seule pour vous");
        }
        p.setLockOwner(user.sub());
        p.setLockOwnerName(user.name());
        p.setLockExpiresAt(now.plus(LOCK));
    }

    private static void release(Project p) {
        p.setLockOwner(null);
        p.setLockOwnerName(null);
        p.setLockExpiresAt(null);
    }

    private Project project(long id) {
        return projects.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable"));
    }

    private Decision decision(Project p, long id) {
        return decisions.findById(id).filter(d -> d.getProjectId().equals(p.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Décision introuvable"));
    }

    private static void ready(Project p) {
        if (p.getCreationStatus() != Project.CreationStatus.READY) {
            throw conflict("Le projet n'est pas encore créé dans Jira et Confluence");
        }
    }

    private static void phase(Project p, Project.Phase expected) {
        if (p.getPhase() != expected) {
            throw conflict("Action impossible dans cette phase du cadrage");
        }
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
