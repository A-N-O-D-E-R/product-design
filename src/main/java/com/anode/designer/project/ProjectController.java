package com.anode.designer.project;

import java.util.List;

import com.anode.designer.security.Users;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projects;
    private final ProjectCreation creation;
    private final Users users;

    public ProjectController(ProjectService projects, ProjectCreation creation, Users users) {
        this.projects = projects;
        this.creation = creation;
        this.users = users;
    }

    @GetMapping("/can-create")
    public ProjectViews.CanCreate canCreate() {
        return creation.canCreate(users.current().sub());
    }

    /** A Created project: recorded at once, then its creation saga runs in the background (follow it with /creation). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectViews.Detail create(@RequestBody ProjectViews.CreateInput input) {
        String sub = users.current().sub();
        ProjectViews.Detail project = creation.create(users.current(), input);
        creation.start(project.id(), sub);
        return project;
    }

    @GetMapping("/{id}/creation")
    public ProjectViews.CreationView creation(@PathVariable long id) {
        return creation.view(id);
    }

    @PostMapping("/{id}/creation/resume")
    public ProjectViews.CreationView resume(@PathVariable long id) {
        creation.resume(id);
        creation.start(id, users.current().sub());
        return creation.view(id);
    }

    @GetMapping
    public List<ProjectViews.Summary> list() {
        return projects.list();
    }

    @GetMapping("/{id}")
    public ProjectViews.Detail get(@PathVariable long id) {
        return projects.get(id);
    }

    @PostMapping("/linked")
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectViews.Detail link(@RequestBody ProjectViews.LinkInput input) {
        return projects.link(users.current(), input);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        projects.delete(id);
    }
}
