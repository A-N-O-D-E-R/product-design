package com.anode.designer.framing;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One agent reply (questions, or a proposal) and, for questions, the user's answers. */
@Entity
@Table(name = "framing_round")
@Getter
@Setter
@NoArgsConstructor
public class FramingRound {

    /**
     * What the agent was asked: MAPPING (no decision yet), a decision type, TASK_RESULT after "C'est fait", or in the
     * Design phase PRODUCT (PRODUCT.md), SURFACES (the list), BRIEF (one surface), SYSTEM (DESIGN.md), MOCKUP (one surface's
     * HTML page) and VARIANTS (variants of one element of a mockup), or in the Writing phase PLAN (pages and epics to
     * write), PAGE (one spec page) and EPIC (one epic's stories).
     */
    public enum Kind { MAPPING, GRILLING, RESEARCH, PROTOTYPE, TASK, TASK_RESULT, PLAN, PAGE, EPIC, PRODUCT, SURFACES, BRIEF, SYSTEM, MOCKUP, VARIANTS }

    public enum Status { OPEN, ANSWERED, PROPOSED, UPDATE_PENDING, ACCEPTED, REVISED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "decision_id")
    private Long decisionId;

    /** The deliverable a PAGE, EPIC or Design round works on. */
    @Column(name = "deliverable_id")
    private Long deliverableId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(nullable = false)
    private int sequence;

    @Column(name = "run_id")
    private String runId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String reply;

    @JdbcTypeCode(SqlTypes.JSON)
    private String answers;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "answered_by_name")
    private String answeredByName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Waiting for the user: questions to answer or a proposal to validate. */
    public boolean isPending() {
        return status == Status.OPEN || status == Status.PROPOSED || status == Status.UPDATE_PENDING;
    }
}
