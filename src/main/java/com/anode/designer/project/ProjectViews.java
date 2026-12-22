package com.anode.designer.project;

import java.time.Instant;
import java.util.List;

/** What the API shows of Projects. */
public final class ProjectViews {

    private ProjectViews() {}

    public record Summary(Long id, String name, Project.Kind kind, Project.CreationStatus creationStatus, Project.Phase phase,
                          String jiraProjectKey, String confluenceSpaceKey, String createdByName, Instant createdAt) {}

    public record PageView(String pageId, String title, String url) {}

    public record Detail(Long id, String name, String description, Project.Kind kind, Project.CreationStatus creationStatus,
                         Project.Phase phase, String jiraProjectKey, String confluenceSpaceKey, String destination,
                         String createdByName, Instant createdAt, List<PageView> pages) {}

    /** Body of POST /api/projects: a Created project; key is both the Jira project key and the Confluence space key. */
    public record CreateInput(String name, String description, String key) {}

    /** Whether the signed-in user can create a project from the template, and why not. */
    public record CanCreate(boolean allowed, List<String> reasons) {}

    public record StepView(CreationStep.Kind step, String label, CreationStep.Status status, String error, String note) {}

    public record CreationView(Project.CreationStatus status, List<StepView> steps) {}

    /** Body of POST /api/projects/linked. */
    public record LinkInput(String name, String description, String jiraProjectKey, String spaceKey, List<String> pageIds) {}
}
