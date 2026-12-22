package com.anode.designer.project;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One step of a Created project's creation saga. Steps run in order; a failed one is retried by "Reprendre". */
@Entity
@Table(name = "creation_step")
@Getter
@Setter
@NoArgsConstructor
public class CreationStep {

    public enum Kind {
        JIRA_PROJECT("Projet Jira"),
        JIRA_SCHEMES("Schémas Jira du projet de référence"),
        JIRA_ROLES("Rôles Jira du projet de référence"),
        CONFLUENCE_SPACE("Espace Confluence"),
        CONFLUENCE_PAGES("Pages de l'espace de référence"),
        CONFLUENCE_ROLES("Rôles de l'espace de référence"),
        SPEC_FOLDER("Dossier des spécifications"),
        MEMBERS("Membres du projet");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Status { PENDING, DONE, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id")
    private Project project;

    @Column(nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind step;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    private String error;

    /** What the step did worth telling (e.g. role assignments skipped). */
    private String note;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
