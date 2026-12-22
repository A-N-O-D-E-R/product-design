package com.anode.designer.framing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The JSON the agent ends each reply with (one fenced ```json block). Which fields are expected depends on the round
 * kind; {@link #problems} lists what is wrong, in French, so the app can send it back to the agent once.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AgentReply(String intro, List<Question> questions, String summary, List<Source> sources, String artifact,
                         List<String> checklist, MapProposal map, MapUpdate mapUpdate, List<Term> glossary,
                         WritingPlan plan, String markdown, List<Story> stories, List<Surface> surfaces, String html,
                         List<Variant> variants) {

    static final int MOCKUP_MAX = 300_000;
    static final int VARIANT_MAX = 60_000;
    static final Set<String> MODES = Set.of("operate", "persuade", "read", "experience");

    /** A surface (screen, page or flow) the Design phase gives a brief; mode is how its visitors use it. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Surface(String ref, String title, String purpose, String mode) {}

    /** One variant of the element picked in a mockup: the HTML replacing that element. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Variant(String label, String html) {}

    /** The Writing plan: spec pages and backlog epics, each with what it covers. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WritingPlan(List<PlanItem> pages, List<PlanItem> epics) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PlanItem(String ref, String title, String purpose) {}

    /** A user story of an epic: "En tant que…, je veux…, afin de…" and its acceptance criteria. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Story(String title, String story, List<String> acceptance) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Question(String id, String title, String category, Boolean multiple, List<Option> options) {

        public boolean isMultiple() {
            return Boolean.TRUE.equals(multiple);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Option(String label, String detail, Boolean recommended) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Source(String title, String url, String supports) {}

    /** A Decision the agent proposes; ref names it within the proposal, blockedBy holds refs or "#<id>" of existing ones. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NewDecision(String ref, String title, String type, String question, List<String> blockedBy) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Excluded(String text, String reason) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MapProposal(String destination, String notes, List<NewDecision> decisions, List<String> fog, List<Excluded> outOfScope) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MapUpdate(List<NewDecision> decisions, List<Excluded> outOfScope, List<String> fogCleared) {

        public boolean isEmpty() {
            return size(decisions) + size(outOfScope) + size(fogCleared) == 0;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Term(String term, String definition, String avoid) {}

    public boolean hasQuestions() {
        return questions != null && !questions.isEmpty();
    }

    /** What is wrong with this reply for a round of this kind; empty when it can be used. */
    public List<String> problems(FramingRound.Kind kind, Set<Long> existingDecisionIds) {
        List<String> problems = new ArrayList<>();
        switch (kind) {
            case MAPPING -> {
                if (hasQuestions() == (map != null)) {
                    problems.add("donne soit \"questions\", soit \"map\" (la carte proposée), pas les deux ni aucun");
                } else if (map != null) {
                    if (blank(map.destination())) {
                        problems.add("map.destination est vide");
                    }
                    if (size(map.decisions()) == 0) {
                        problems.add("map.decisions est vide");
                    }
                    checkDecisions(map.decisions(), existingDecisionIds, problems, "map.decisions");
                }
            }
            case GRILLING, TASK_RESULT -> {
                if (hasQuestions() == !blank(summary)) {
                    problems.add("donne soit \"questions\" (nouvelle ronde), soit \"summary\" (synthèse de la décision), pas les deux ni aucun");
                }
            }
            case RESEARCH -> {
                if (blank(summary)) {
                    problems.add("\"summary\" (les constats) est vide");
                }
                if (size(sources) == 0) {
                    problems.add("\"sources\" est vide : cite au moins une source");
                }
            }
            case PROTOTYPE -> {
                if (blank(summary) && (blank(artifact) || !hasQuestions())) {
                    problems.add("donne \"artifact\" (l'ébauche en Markdown) avec \"questions\" pour y réagir, ou \"summary\" si la décision est prise");
                }
            }
            case TASK -> {
                if (size(checklist) == 0) {
                    problems.add("\"checklist\" (ce que l'utilisateur doit faire) est vide");
                }
            }
            case PLAN -> {
                if (plan == null || size(plan.pages()) + size(plan.epics()) == 0) {
                    problems.add("\"plan\" doit lister au moins une page ou une epic");
                } else {
                    Set<String> refs = new HashSet<>();
                    for (PlanItem item : concat(plan.pages(), plan.epics())) {
                        if (blank(item.ref()) || !refs.add(item.ref()) || blank(item.title())) {
                            problems.add("chaque élément du plan a un \"ref\" unique et un \"title\"");
                            break;
                        }
                    }
                }
            }
            case PRODUCT, BRIEF -> {
                if (hasQuestions() == !blank(markdown)) {
                    problems.add("donne soit \"questions\" (nouvelle ronde), soit \"markdown\" (le document proposé), pas les deux ni aucun");
                }
            }
            case SYSTEM -> {
                if (hasQuestions() == !blank(markdown)) {
                    problems.add("donne soit \"questions\" (nouvelle ronde), soit \"markdown\" (le DESIGN.md proposé), pas les deux ni aucun");
                } else if (!blank(markdown)) {
                    String error = DesignSystem.check(markdown);
                    if (error != null) {
                        problems.add(error);
                    }
                }
            }
            case SURFACES -> {
                if (hasQuestions() == (size(surfaces) > 0)) {
                    problems.add("donne soit \"questions\", soit \"surfaces\" (la liste proposée), pas les deux ni aucun");
                } else if (surfaces != null) {
                    Set<String> refs = new HashSet<>();
                    for (Surface s : surfaces) {
                        if (blank(s.ref()) || !refs.add(s.ref()) || blank(s.title()) || !MODES.contains(String.valueOf(s.mode()))) {
                            problems.add("chaque surface a un \"ref\" unique, un \"title\" et un \"mode\" (operate, persuade, read ou experience)");
                            break;
                        }
                    }
                }
            }
            case MOCKUP -> {
                if (hasQuestions()) {
                    problems.add("pas de \"questions\" pour une maquette");
                }
                if (blank(html) || !html.contains("<")) {
                    problems.add("\"html\" (la page complète de la maquette) est vide");
                } else if (html.length() > MOCKUP_MAX) {
                    problems.add("\"html\" dépasse " + MOCKUP_MAX + " caractères : simplifie la maquette");
                }
            }
            case VARIANTS -> {
                if (hasQuestions()) {
                    problems.add("pas de \"questions\" pour des variantes");
                }
                if (size(variants) < 2 || size(variants) > 4) {
                    problems.add("\"variants\" doit contenir 3 variantes");
                } else if (variants.stream().anyMatch(v -> blank(v.label()) || blank(v.html()) || v.html().length() > VARIANT_MAX)) {
                    problems.add("chaque variante a un \"label\" et un \"html\" (l'élément remplacé, " + VARIANT_MAX + " caractères au plus)");
                }
            }
            case PAGE -> {
                if (blank(markdown)) {
                    problems.add("\"markdown\" (le contenu de la page) est vide");
                }
            }
            case EPIC -> {
                if (size(stories) == 0) {
                    problems.add("\"stories\" est vide");
                } else if (stories.stream().anyMatch(s -> blank(s.title()) || blank(s.story()) || size(s.acceptance()) == 0
                        || s.acceptance().stream().anyMatch(AgentReply::blank))) {
                    problems.add("chaque story a un \"title\", un \"story\" et au moins un critère dans \"acceptance\"");
                }
            }
        }
        if (hasQuestions()) {
            checkQuestions(problems);
        }
        if (mapUpdate != null) {
            checkDecisions(mapUpdate.decisions(), existingDecisionIds, problems, "mapUpdate.decisions");
        }
        return problems;
    }

    private void checkQuestions(List<String> problems) {
        if (questions.size() > 6) {
            problems.add("6 questions au plus par ronde");
        }
        Set<String> ids = new HashSet<>();
        for (Question q : questions) {
            if (blank(q.id()) || !ids.add(q.id())) {
                problems.add("chaque question a un \"id\" unique");
            }
            if (blank(q.title())) {
                problems.add("la question " + q.id() + " n'a pas de \"title\"");
            }
            if (size(q.options()) < 2 || size(q.options()) > 6) {
                problems.add("la question " + q.id() + " doit avoir de 2 à 6 options");
            } else if (q.options().stream().anyMatch(o -> blank(o.label()))) {
                problems.add("une option de la question " + q.id() + " n'a pas de \"label\"");
            }
        }
    }

    private static void checkDecisions(List<NewDecision> decisions, Set<Long> existing, List<String> problems, String where) {
        if (decisions == null) {
            return;
        }
        Set<String> refs = new HashSet<>();
        if (hasCycle(decisions)) {
            problems.add(where + " : des décisions se bloquent mutuellement (cycle dans blockedBy)");
        }
        for (NewDecision d : decisions) {
            if (blank(d.ref()) || !refs.add(d.ref())) {
                problems.add(where + " : chaque décision a un \"ref\" unique");
            }
            if (blank(d.title()) || blank(d.question())) {
                problems.add(where + " : chaque décision a un \"title\" et une \"question\"");
            }
            try {
                Decision.Type.valueOf(String.valueOf(d.type()).toUpperCase());
            } catch (IllegalArgumentException e) {
                problems.add(where + " : type inconnu « " + d.type() + " » (grilling, research, prototype ou task)");
            }
        }
        for (NewDecision d : decisions) {
            for (String blocker : d.blockedBy() == null ? List.<String>of() : d.blockedBy()) {
                if (blocker == null) {
                    problems.add(where + " : « " + d.ref() + " » a un blocage vide");
                    continue;
                }
                boolean known = refs.contains(blocker) || (blocker.startsWith("#") && existing.contains(parseId(blocker)));
                if (!known || blocker.equals(d.ref())) {
                    problems.add(where + " : « " + d.ref() + " » est bloquée par « " + blocker + " », inconnue");
                }
            }
        }
    }

    private static <T> List<T> concat(List<T> a, List<T> b) {
        List<T> all = new ArrayList<>(a == null ? List.of() : a);
        all.addAll(b == null ? List.of() : b);
        return all;
    }

    /** True when the new decisions block each other in a loop (they would never reach the frontier). */
    static boolean hasCycle(List<NewDecision> decisions) {
        java.util.Map<String, List<String>> edges = new java.util.HashMap<>();
        for (NewDecision d : decisions) {
            edges.put(d.ref(), d.blockedBy() == null ? List.of() : d.blockedBy().stream().filter(java.util.Objects::nonNull).toList());
        }
        java.util.Map<String, Integer> state = new java.util.HashMap<>();
        for (String ref : edges.keySet()) {
            if (visit(ref, edges, state)) {
                return true;
            }
        }
        return false;
    }

    private static boolean visit(String ref, java.util.Map<String, List<String>> edges, java.util.Map<String, Integer> state) {
        Integer s = state.get(ref);
        if (s != null) {
            return s == 1;
        }
        state.put(ref, 1);
        for (String next : edges.getOrDefault(ref, List.of())) {
            if (edges.containsKey(next) && visit(next, edges, state)) {
                return true;
            }
        }
        state.put(ref, 2);
        return false;
    }

    static Long parseId(String ref) {
        try {
            return Long.parseLong(ref.substring(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static int size(List<?> list) {
        return list == null ? 0 : list.size();
    }

    static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
