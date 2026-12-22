package com.anode.designer.template;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The one active Template for Created projects (row id 1, created by Liquibase). */
@Entity
@Table(name = "project_template")
@Getter
@Setter
@NoArgsConstructor
public class ProjectTemplate {

    public static final long ID = 1L;

    @Id
    private Long id;

    @Column(name = "reference_jira_project_key")
    private String referenceJiraProjectKey;

    @Column(name = "jira_template_key", nullable = false)
    private String jiraTemplateKey;

    @Column(name = "reference_space_key")
    private String referenceSpaceKey;

    @Column(name = "name_prefix", nullable = false)
    private String namePrefix;

    @Column(name = "spec_folder_name", nullable = false)
    private String specFolderName;

    @ElementCollection
    @CollectionTable(name = "template_member", joinColumns = @JoinColumn(name = "template_id"))
    @OrderColumn(name = "position")
    @Column(name = "email")
    private List<String> members = new ArrayList<>();

    @Column(name = "updated_by_name")
    private String updatedByName;

    @Column(name = "updated_at")
    private Instant updatedAt;

    /** Usable for Created projects once both references are set. */
    public boolean isComplete() {
        return referenceJiraProjectKey != null && referenceSpaceKey != null;
    }
}
