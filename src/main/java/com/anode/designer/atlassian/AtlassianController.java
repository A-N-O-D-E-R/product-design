package com.anode.designer.atlassian;

import java.util.List;

import com.anode.designer.security.Users;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** What the signed-in user can see in Jira and Confluence, with their own tokens. */
@RestController
public class AtlassianController {

    private final AtlassianClient atlassian;
    private final Users users;

    public AtlassianController(AtlassianClient atlassian, Users users) {
        this.atlassian = atlassian;
        this.users = users;
    }

    @GetMapping("/api/jira/projects")
    public List<AtlassianClient.JiraProject> jiraProjects() {
        return atlassian.jiraProjects(users.current().sub());
    }

    @GetMapping("/api/confluence/spaces")
    public List<AtlassianClient.Space> spaces() {
        return atlassian.spaces(users.current().sub());
    }

    @GetMapping("/api/confluence/spaces/{key}/pages")
    public List<AtlassianClient.Page> pages(@PathVariable String key) {
        String sub = users.current().sub();
        AtlassianClient.Space space = atlassian.space(sub, key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Espace Confluence introuvable : " + key));
        return atlassian.pages(sub, space.id());
    }
}
