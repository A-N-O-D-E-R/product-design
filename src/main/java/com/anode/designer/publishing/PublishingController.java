package com.anode.designer.publishing;

import java.util.List;

import com.anode.designer.security.Users;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects/{projectId}")
public class PublishingController {

    private final PublishingService publishing;
    private final Users users;

    public PublishingController(PublishingService publishing, Users users) {
        this.publishing = publishing;
        this.users = users;
    }

    @GetMapping("/publications")
    public List<PublishingService.PublicationView> list(@PathVariable long projectId) {
        return publishing.list(projectId);
    }

    /** 409 with editedInConfluence when the page changed in Confluence since: send again with overwrite true to confirm. */
    @PostMapping("/publications")
    public PublishingService.Result publish(@PathVariable long projectId, @RequestBody PublishingService.Input input) {
        return publishing.publish(projectId, users.current(), input);
    }

    @PostMapping("/backlog/publish")
    public PublishingService.BacklogResult publishBacklog(@PathVariable long projectId) {
        return publishing.publishBacklog(projectId, users.current());
    }
}
