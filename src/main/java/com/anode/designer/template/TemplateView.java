package com.anode.designer.template;

import java.time.Instant;
import java.util.List;

/** The Template as shown and edited on the Admin page. */
public record TemplateView(String referenceJiraProjectKey, String jiraTemplateKey, String referenceSpaceKey, String namePrefix,
                           String specFolderName, List<String> members, boolean complete, String updatedByName, Instant updatedAt) {

    /** Body of PUT /api/admin/template. */
    public record Input(String referenceJiraProjectKey, String jiraTemplateKey, String referenceSpaceKey, String namePrefix,
                        String specFolderName, List<String> members) {}
}
