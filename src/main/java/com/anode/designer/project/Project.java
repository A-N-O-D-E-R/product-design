package com.anode.designer.project;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The app's unit of work: links one Jira project and one Confluence space, and carries one Framing. Shared by all users. */
@Entity
@Table(name = "project")
@Getter
@Setter
@NoArgsConstructor
public class Project {

    public enum Kind { CREATED, LINKED }

    public enum CreationStatus { READY, IN_PROGRESS, FAILED }

    public enum Phase { MAPPING, RESOLVING, DESIGN, WRITING, DONE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String description = "";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "creation_status", nullable = false)
    private CreationStatus creationStatus = CreationStatus.READY;

    @Column(name = "jira_project_key")
    private String jiraProjectKey;

    @Column(name = "confluence_space_key")
    private String confluenceSpaceKey;

    @Column(name = "confluence_space_id")
    private String confluenceSpaceId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Phase phase = Phase.MAPPING;

    @Column(nullable = false)
    private String destination = "";

    @Column(nullable = false)
    private String notes = "";

    @Column(name = "lock_owner")
    private String lockOwner;

    @Column(name = "lock_owner_name")
    private String lockOwnerName;

    @Column(name = "lock_expires_at")
    private Instant lockExpiresAt;

    @Column(name = "created_by_sub", nullable = false)
    private String createdBySub;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    private long version;

    @OneToMany(mappedBy = "project", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<ProjectPage> pages = new ArrayList<>();

    @OneToMany(mappedBy = "project", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<CreationStep> steps = new ArrayList<>();

    /** The creation saga of a Created project, all steps pending. */
    public void planCreation() {
        for (CreationStep.Kind kind : CreationStep.Kind.values()) {
            CreationStep step = new CreationStep();
            step.setProject(this);
            step.setPosition(steps.size());
            step.setStep(kind);
            steps.add(step);
        }
    }

    public void addPage(String pageId, String title, String url) {
        ProjectPage page = new ProjectPage();
        page.setProject(this);
        page.setPosition(pages.size());
        page.setPageId(pageId);
        page.setTitle(title);
        page.setUrl(url);
        pages.add(page);
    }
}
