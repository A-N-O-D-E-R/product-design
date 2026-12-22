package com.anode.designer.template;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import com.anode.designer.atlassian.AtlassianClient;
import com.anode.designer.security.CurrentUser;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** The Template, edited by Admins. Its references are checked with the admin's own tokens when set. */
@Service
public class TemplateService {

    private final ProjectTemplateRepository templates;
    private final TemplateMapper mapper;
    private final AtlassianClient atlassian;

    public TemplateService(ProjectTemplateRepository templates, TemplateMapper mapper, AtlassianClient atlassian) {
        this.templates = templates;
        this.mapper = mapper;
        this.atlassian = atlassian;
    }

    @Transactional(readOnly = true)
    public TemplateView get() {
        return mapper.toView(templates.active());
    }

    @Transactional
    public TemplateView save(CurrentUser admin, TemplateView.Input input) {
        String jiraKey = upper(input.referenceJiraProjectKey());
        String spaceKey = blankToNull(input.referenceSpaceKey());
        String templateKey = blankToNull(input.jiraTemplateKey());
        String folder = blankToNull(input.specFolderName());
        if (templateKey == null || folder == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La clé de modèle Jira et le nom du dossier des spécifications sont obligatoires");
        }
        if (jiraKey != null && atlassian.jiraProject(admin.sub(), jiraKey).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Projet Jira de référence introuvable : " + jiraKey);
        }
        if (spaceKey != null && atlassian.space(admin.sub(), spaceKey).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Espace Confluence de référence introuvable : " + spaceKey);
        }
        ProjectTemplate template = templates.active();
        template.setReferenceJiraProjectKey(jiraKey);
        template.setReferenceSpaceKey(spaceKey);
        template.setJiraTemplateKey(templateKey);
        template.setNamePrefix(input.namePrefix() == null ? "" : input.namePrefix().stripLeading());
        template.setSpecFolderName(folder);
        template.getMembers().clear();
        template.getMembers().addAll((input.members() == null ? List.<String>of() : input.members()).stream()
                .filter(Objects::nonNull).map(String::strip).filter(m -> !m.isEmpty()).distinct().toList());
        template.setUpdatedByName(admin.name());
        template.setUpdatedAt(Instant.now());
        return mapper.toView(template);
    }

    private static String upper(String value) {
        String v = blankToNull(value);
        return v == null ? null : v.toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
