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

/**
 * What the Design phase produces (the Product, a Surface and its brief, the design System) and what the Writing phase
 * produces (a Spec page, or a Backlog Epic and its Stories).
 */
@Entity
@Table(name = "deliverable")
@Getter
@Setter
@NoArgsConstructor
public class Deliverable {

    public enum Kind { PAGE, EPIC, STORY, PRODUCT, SURFACE, SYSTEM }

    public static final java.util.Set<Kind> DESIGN = java.util.EnumSet.of(Kind.PRODUCT, Kind.SURFACE, Kind.SYSTEM);

    public enum Status { PLANNED, DRAFTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String title;

    private String purpose;

    private String body;

    /** SURFACE: the visitor mode (operate, persuade, read, experience). */
    private String mode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PLANNED;

    @Column(name = "jira_key")
    private String jiraKey;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
