package com.anode.designer.project;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import com.anode.designer.atlassian.AtlassianAdmin;
import com.anode.designer.atlassian.AtlassianClient;
import com.anode.designer.security.CurrentUser;
import com.anode.designer.template.ProjectTemplate;
import com.anode.designer.template.ProjectTemplateRepository;
import com.anode.designer.token.TokenRequiredException;
import com.anode.designer.token.TokenService;
import com.anode.designer.token.Tool;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

/**
 * Created projects: a Jira project and a Confluence space set up like the Template's references, as a saga of steps
 * recorded in creation_step. Steps run in a background thread with the token of the user who started (or resumed) the
 * creation; a failed step stops the saga, and "Reprendre" restarts from it. Nothing is ever deleted automatically.
 */
@Service
public class ProjectCreation {

    private static final Logger log = LoggerFactory.getLogger(ProjectCreation.class);
    private static final Pattern KEY = Pattern.compile("[A-Z][A-Z0-9]{1,9}");

    private final ProjectRepository projects;
    private final ProjectTemplateRepository templates;
    private final ProjectMapper mapper;
    private final AtlassianAdmin admin;
    private final TokenService tokens;
    private final TransactionTemplate tx;

    public ProjectCreation(ProjectRepository projects, ProjectTemplateRepository templates, ProjectMapper mapper, AtlassianAdmin admin,
                           TokenService tokens, PlatformTransactionManager transactions) {
        this.projects = projects;
        this.templates = templates;
        this.mapper = mapper;
        this.admin = admin;
        this.tokens = tokens;
        this.tx = new TransactionTemplate(transactions);
    }

    /** Checked before offering "Créer un projet": template ready, both tokens valid, Jira admin, Confluence space creation. */
    public ProjectViews.CanCreate canCreate(String userSub) {
        List<String> reasons = new ArrayList<>();
        if (!tx.execute(s -> templates.active().isComplete())) {
            reasons.add("Le modèle de projet n'est pas encore configuré (page Administration)");
        }
        if (!tokens.state(userSub, Tool.JIRA).valid() || !tokens.state(userSub, Tool.CONFLUENCE).valid()) {
            reasons.add("Renseignez vos jetons Jira et Confluence");
            return new ProjectViews.CanCreate(false, reasons);
        }
        try {
            if (!admin.canAdministerJira(userSub)) {
                reasons.add("Votre compte Jira n'est pas administrateur de Jira : il ne peut pas créer de projet");
            }
            if (!admin.canCreateSpace(userSub)) {
                reasons.add("Votre compte Confluence ne peut pas créer d'espace");
            }
        } catch (TokenRequiredException e) {
            reasons.add(e.getMessage());
        }
        return new ProjectViews.CanCreate(reasons.isEmpty(), reasons);
    }

    /** Records the project and its pending steps; then {@link #run} does the work. */
    public ProjectViews.Detail create(CurrentUser user, ProjectViews.CreateInput input) {
        String name = input.name() == null ? "" : input.name().strip();
        String key = input.key() == null ? "" : input.key().strip().toUpperCase(Locale.ROOT);
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Donnez un nom au projet");
        }
        if (!KEY.matcher(key).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Clé invalide : 2 à 10 lettres majuscules ou chiffres, commençant par une lettre");
        }
        ProjectViews.CanCreate can = canCreate(user.sub());
        if (!can.allowed()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, String.join(" ; ", can.reasons()));
        }
        if (admin.jiraProject(user.sub(), key).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La clé " + key + " est déjà prise dans Jira");
        }
        if (admin.spaceHome(user.sub(), key).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La clé " + key + " est déjà prise dans Confluence");
        }
        return tx.execute(s -> {
            Project project = new Project();
            project.setName(name);
            project.setDescription(input.description() == null ? "" : input.description().strip());
            project.setKind(Project.Kind.CREATED);
            project.setCreationStatus(Project.CreationStatus.IN_PROGRESS);
            project.setJiraProjectKey(key);
            project.setConfluenceSpaceKey(key);
            project.setCreatedBySub(user.sub());
            project.setCreatedByName(user.name());
            project.setCreatedAt(Instant.now());
            project.planCreation();
            return mapper.toDetail(projects.save(project));
        });
    }

    /** "Reprendre": a failed creation restarts at its failed step, with the resuming user's tokens. */
    public void resume(long projectId) {
        tx.executeWithoutResult(s -> {
            Project project = projects.findById(projectId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable"));
            if (project.getCreationStatus() != Project.CreationStatus.FAILED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La création n'est pas en échec");
            }
            project.setCreationStatus(Project.CreationStatus.IN_PROGRESS);
            project.getSteps().stream().filter(step -> step.getStatus() == CreationStep.Status.FAILED).forEach(step -> {
                step.setStatus(CreationStep.Status.PENDING);
                step.setError(null);
            });
        });
    }

    public ProjectViews.CreationView view(long projectId) {
        return tx.execute(s -> {
            Project project = projects.findById(projectId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Projet introuvable"));
            return new ProjectViews.CreationView(project.getCreationStatus(), project.getSteps().stream()
                    .map(step -> new ProjectViews.StepView(step.getStep(), step.getStep().label(), step.getStatus(), step.getError(), step.getNote()))
                    .toList());
        });
    }

    /** Runs the pending steps in order, in a virtual thread. */
    public void start(long projectId, String userSub) {
        Thread.ofVirtual().name("creation-" + projectId).start(() -> run(projectId, userSub));
    }

    void run(long projectId, String userSub) {
        try {
            runSteps(projectId, userSub);
        } catch (RuntimeException e) {
            // Outside any step (template no longer complete, project deleted…): never leave the creation "in progress".
            log.warn("Création du projet {} interrompue : {}", projectId, message(e));
            try {
                tx.executeWithoutResult(s -> projects.findById(projectId).ifPresent(project -> {
                    project.setCreationStatus(Project.CreationStatus.FAILED);
                    project.getSteps().stream().filter(st -> st.getStatus() != CreationStep.Status.DONE).findFirst().ifPresent(st -> {
                        st.setStatus(CreationStep.Status.FAILED);
                        st.setError(message(e));
                        st.setUpdatedAt(Instant.now());
                    });
                }));
            } catch (RuntimeException ignored) {
                log.warn("Statut d'échec non enregistré pour le projet {}", projectId);
            }
        }
    }

    private void runSteps(long projectId, String userSub) {
        Context context = tx.execute(s -> context(projectId));
        for (CreationStep.Kind step : context.pending()) {
            String note;
            try {
                note = execute(step, context, userSub);
            } catch (RuntimeException e) {
                String message = message(e);
                log.warn("Création du projet {} : étape {} en échec : {}", projectId, step, message);
                tx.executeWithoutResult(s -> {
                    Project project = projects.findById(projectId).orElseThrow();
                    project.setCreationStatus(Project.CreationStatus.FAILED);
                    stepOf(project, step).setStatus(CreationStep.Status.FAILED);
                    stepOf(project, step).setError(message);
                    stepOf(project, step).setUpdatedAt(Instant.now());
                });
                return;
            }
            tx.executeWithoutResult(s -> {
                CreationStep done = stepOf(projects.findById(projectId).orElseThrow(), step);
                done.setStatus(CreationStep.Status.DONE);
                done.setNote(note);
                done.setUpdatedAt(Instant.now());
            });
        }
        tx.executeWithoutResult(s -> projects.findById(projectId).orElseThrow().setCreationStatus(Project.CreationStatus.READY));
    }

    /** What a run needs, read once: the project, the template, and the steps left to do. */
    private record Context(long projectId, String key, String fullName, String description, String referenceJiraKey, String jiraTemplateKey,
                           String referenceSpaceKey, String specFolderName, List<String> members, List<CreationStep.Kind> pending) {}

    private Context context(long projectId) {
        Project project = projects.findById(projectId).orElseThrow();
        ProjectTemplate template = templates.active();
        if (!template.isComplete()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Le modèle de projet n'est plus complet");
        }
        return new Context(projectId, project.getJiraProjectKey(), template.getNamePrefix() + project.getName(), project.getDescription(),
                template.getReferenceJiraProjectKey(), template.getJiraTemplateKey(), template.getReferenceSpaceKey(), template.getSpecFolderName(),
                List.copyOf(template.getMembers()),
                project.getSteps().stream().filter(s -> s.getStatus() != CreationStep.Status.DONE).map(CreationStep::getStep).toList());
    }

    /** One step; returns a note for the user, or null. Each step can run again after a failure. */
    private String execute(CreationStep.Kind step, Context c, String userSub) {
        switch (step) {
            case JIRA_PROJECT -> {
                var existing = admin.jiraProject(userSub, c.key());
                if (existing.isPresent()) {
                    if (!existing.get().name().equals(c.fullName())) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "La clé " + c.key() + " est déjà prise dans Jira par « " + existing.get().name() + " »");
                    }
                    return null;
                }
                admin.createJiraProject(userSub, c.key(), c.fullName(), c.jiraTemplateKey(), admin.myAccountId(userSub));
                return null;
            }
            case JIRA_SCHEMES -> {
                AtlassianClient.JiraProject reference = jira(userSub, c.referenceJiraKey());
                AtlassianClient.JiraProject created = jira(userSub, c.key());
                admin.copySchemes(userSub, reference.key(), reference.id(), created.key(), created.id());
                return null;
            }
            case JIRA_ROLES -> {
                List<AtlassianAdmin.RoleActors> current = admin.roles(userSub, c.key());
                for (AtlassianAdmin.RoleActors reference : admin.roles(userSub, c.referenceJiraKey())) {
                    current.stream().filter(r -> r.roleId().equals(reference.roleId())).findFirst()
                            .ifPresent(r -> admin.addRoleActors(userSub, c.key(), r, reference.groupIds(), reference.accountIds()));
                }
                return null;
            }
            case CONFLUENCE_SPACE -> {
                if (admin.spaceHome(userSub, c.key()).isEmpty()) {
                    admin.createSpace(userSub, c.key(), c.fullName(), c.description());
                }
                AtlassianAdmin.SpaceHome space = space(userSub, c.key());
                tx.executeWithoutResult(s -> projects.findById(c.projectId()).orElseThrow().setConfluenceSpaceId(space.id()));
                return null;
            }
            case CONFLUENCE_PAGES -> {
                AtlassianAdmin.SpaceHome reference = space(userSub, c.referenceSpaceKey());
                AtlassianAdmin.SpaceHome created = space(userSub, c.key());
                int copied = 0;
                for (AtlassianClient.Page page : admin.topLevelPages(userSub, reference.id(), reference.homepageId())) {
                    if (!admin.pageExists(userSub, c.key(), page.title())) {
                        admin.copyPageTree(userSub, page.id(), created.homepageId());
                        copied++;
                    }
                }
                return copied + " page(s) copiée(s) avec leurs sous-pages";
            }
            case CONFLUENCE_ROLES -> {
                List<JsonNode> assignments = admin.roleAssignments(userSub, space(userSub, c.referenceSpaceKey()).id());
                int refused = admin.assignRoles(userSub, space(userSub, c.key()).id(), assignments);
                return refused == 0 ? null : refused + " attribution(s) de rôle refusée(s) par Confluence (compte inactif ?)";
            }
            case SPEC_FOLDER -> {
                AtlassianAdmin.SpaceHome space = space(userSub, c.key());
                admin.createFolder(userSub, space.id(), space.homepageId(), c.specFolderName());
                return null;
            }
            case MEMBERS -> {
                // The creator administers the project; the template's members join the Members role (or Developers).
                List<AtlassianAdmin.RoleActors> roles = admin.roles(userSub, c.key());
                String me = admin.myAccountId(userSub);
                roleNamed(roles, "Administrators").ifPresent(r -> admin.addRoleActors(userSub, c.key(), r, List.of(), List.of(me)));
                List<String> members = new ArrayList<>();
                List<String> missing = new ArrayList<>();
                for (String email : c.members()) {
                    admin.accountIdByEmail(userSub, email).ifPresentOrElse(members::add, () -> missing.add(email));
                }
                if (!members.isEmpty()) {
                    roleNamed(roles, "Members").or(() -> roleNamed(roles, "Developers"))
                            .ifPresent(r -> admin.addRoleActors(userSub, c.key(), r, List.of(), members));
                }
                return missing.isEmpty() ? null : "Comptes Jira introuvables : " + String.join(", ", missing);
            }
        }
        throw new IllegalStateException(String.valueOf(step));
    }

    private AtlassianClient.JiraProject jira(String userSub, String key) {
        return admin.jiraProject(userSub, key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Projet Jira introuvable : " + key));
    }

    private AtlassianAdmin.SpaceHome space(String userSub, String key) {
        return admin.spaceHome(userSub, key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Espace Confluence introuvable : " + key));
    }

    private static java.util.Optional<AtlassianAdmin.RoleActors> roleNamed(List<AtlassianAdmin.RoleActors> roles, String name) {
        return roles.stream().filter(r -> r.name().equalsIgnoreCase(name)).findFirst();
    }

    private static CreationStep stepOf(Project project, CreationStep.Kind kind) {
        return project.getSteps().stream().filter(s -> s.getStep() == kind).findFirst().orElseThrow();
    }

    private static String message(RuntimeException e) {
        if (e instanceof ResponseStatusException r && r.getReason() != null) {
            return r.getReason();
        }
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
