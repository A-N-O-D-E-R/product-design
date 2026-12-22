package com.anode.designer.project;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.anode.designer.atlassian.AtlassianClient;
import com.anode.designer.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Projects, shared by all users. Deleting one never touches its Jira project or Confluence space. */
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final ProjectMapper mapper;
    private final AtlassianClient atlassian;

    public ProjectService(ProjectRepository projects, ProjectMapper mapper, AtlassianClient atlassian) {
        this.projects = projects;
        this.mapper = mapper;
        this.atlassian = atlassian;
    }

    @Transactional(readOnly = true)
    public List<ProjectViews.Summary> list() {
        return projects.findAllByOrderByCreatedAtDesc().stream().map(mapper::toSummary).toList();
    }

    @Transactional(readOnly = true)
    public ProjectViews.Detail get(long id) {
        return mapper.toDetail(find(id));
    }

    /**
     * A Linked project: an existing Jira project (checked with the user's Jira token) and pages of one Confluence space
     * (titles and links read with the user's Confluence token). Nothing is created in Atlassian.
     */
    @Transactional
    public ProjectViews.Detail link(CurrentUser user, ProjectViews.LinkInput input) {
        String name = input.name() == null ? "" : input.name().strip();
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Donnez un nom au projet");
        }
        if (input.pageIds() == null || input.pageIds().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sélectionnez au moins une page Confluence");
        }
        String jiraKey = input.jiraProjectKey() == null ? "" : input.jiraProjectKey().strip().toUpperCase(Locale.ROOT);
        AtlassianClient.JiraProject jira = atlassian.jiraProject(user.sub(), jiraKey)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Projet Jira introuvable : " + jiraKey));
        AtlassianClient.Space space = atlassian.space(user.sub(), input.spaceKey() == null ? "" : input.spaceKey().strip())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Espace Confluence introuvable : " + input.spaceKey()));
        Map<String, AtlassianClient.Page> pages = atlassian.pages(user.sub(), space.id()).stream()
                .collect(Collectors.toMap(AtlassianClient.Page::id, Function.identity(), (a, b) -> a));

        Project project = new Project();
        project.setName(name);
        project.setDescription(input.description() == null ? "" : input.description().strip());
        project.setKind(Project.Kind.LINKED);
        project.setJiraProjectKey(jira.key());
        project.setConfluenceSpaceKey(space.key());
        project.setConfluenceSpaceId(space.id());
        project.setCreatedBySub(user.sub());
        project.setCreatedByName(user.name());
        project.setCreatedAt(Instant.now());
        for (String pageId : input.pageIds().stream().distinct().toList()) {
            AtlassianClient.Page page = pages.get(pageId);
            if (page == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page introuvable dans l'espace " + space.key() + " : " + pageId);
            }
            project.addPage(page.id(), page.title(), page.url());
        }
        return mapper.toDetail(projects.save(project));
    }

    @Transactional
    public void delete(long id) {
        Project project = find(id);
        if (project.getCreationStatus() == Project.CreationStatus.IN_PROGRESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Création en cours dans Jira et Confluence : attendez sa fin pour supprimer le projet");
        }
        projects.delete(project);
    }

    Project find(long id) {
        return projects.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable"));
    }
}
