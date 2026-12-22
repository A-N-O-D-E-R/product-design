package com.anode.designer.framing;

import java.time.Instant;
import java.util.List;

import com.anode.designer.project.Project;

/** The whole state of a project's Framing, as the Framing page needs it. */
public record FramingView(Project.Phase phase, String destination, String notes, Lock lock, boolean canDesign, boolean mappingStarted,
                          List<DecisionView> decisions, List<Long> frontier, List<Item> fog, List<Item> outOfScope,
                          List<Term> glossary, RoundView current, List<DeliverableView> deliverables, List<History> history) {

    /** Who holds the round; mine is true for the signed-in user. Null when free. */
    public record Lock(String ownerName, boolean mine, Instant expiresAt) {}

    public record DecisionView(Long id, String title, Decision.Type type, Decision.Status status, String question, String summary,
                               String artifact, List<AgentReply.Source> sources, List<Long> blockedBy, String settledByName, Instant settledAt) {}

    public record Item(Long id, String text, String reason) {}

    public record Term(String term, String definition, String avoid) {}

    /** The round waiting for the user (questions or a proposal; pick: the element of a Variants round); null when none. */
    public record RoundView(Long id, Long decisionId, Long deliverableId, FramingRound.Kind kind, int sequence, FramingRound.Status status,
                            AgentReply reply, Pick pick) {}

    /**
     * A Design deliverable (Product, Surface with its mode and mockup versions, System) or a planned or written Spec
     * page, Epic or Story (parentId: the epic of a story).
     */
    public record DeliverableView(Long id, Deliverable.Kind kind, Long parentId, String title, String purpose, String body,
                                  Deliverable.Status status, String jiraKey, String mode, List<MockupView> mockups) {}

    /** One version of a mockup (its HTML is fetched apart). */
    public record MockupView(int version, String origin, String createdByName, Instant createdAt) {}

    public record History(Long decisionId, String title, Decision.Type type, int rounds, String settledByName, Instant settledAt) {}

    // ---------- request bodies ----------

    public record Answers(List<FramingPrompts.Answer> answers) {}

    /** What the user keeps of a Map proposal or a Map update: decision refs, and indexes of out-of-scope and fog entries. */
    public record Keep(List<String> decisions, List<Integer> outOfScope, List<Integer> fog) {}

    public enum TaskOutcome { DONE, LATER, IMPOSSIBLE }

    public record Task(TaskOutcome outcome) {}

    /** Live: the element picked in a mockup (CSS path and HTML), the action and the user's optional wording. */
    public record Pick(String path, String outerHtml, String action, String prompt) {}

    /** The variant kept, and the whole page with it in place. */
    public record KeepVariant(int choice, String html) {}
}
