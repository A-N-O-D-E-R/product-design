package com.anode.designer.template;

import com.anode.designer.security.Users;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/template")
public class AdminTemplateController {

    private final TemplateService templates;
    private final Users users;

    public AdminTemplateController(TemplateService templates, Users users) {
        this.templates = templates;
        this.users = users;
    }

    @GetMapping
    public TemplateView get() {
        return templates.get();
    }

    @PutMapping
    public TemplateView save(@RequestBody TemplateView.Input input) {
        return templates.save(users.current(), input);
    }
}
