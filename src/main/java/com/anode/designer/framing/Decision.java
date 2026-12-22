package com.anode.designer.framing;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A point of the Framing settled across Rounds, closed by a Summary the user confirms. */
@Entity
@Table(name = "decision")
@Getter
@Setter
@NoArgsConstructor
public class Decision {

    public enum Type { GRILLING, RESEARCH, PROTOTYPE, TASK }

    public enum Status { OPEN, CLAIMED, SETTLED, RULED_OUT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OPEN;

    @Column(nullable = false)
    private String question;

    private String summary;

    /** Markdown of a prototype Decision (tables, mockups, Mermaid). */
    private String artifact;

    /** Sources of a research Decision, as a JSON array. */
    @JdbcTypeCode(SqlTypes.JSON)
    private String sources;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "decision_blocker", joinColumns = @JoinColumn(name = "decision_id"))
    @Column(name = "blocker_id")
    private Set<Long> blockedBy = new LinkedHashSet<>();

    @Column(name = "settled_by_sub")
    private String settledBySub;

    @Column(name = "settled_by_name")
    private String settledByName;

    @Column(name = "settled_at")
    private Instant settledAt;

    @Version
    private long version;

    /** Settled or ruled out: no longer blocks anything. */
    public boolean isResolved() {
        return status == Status.SETTLED || status == Status.RULED_OUT;
    }
}
