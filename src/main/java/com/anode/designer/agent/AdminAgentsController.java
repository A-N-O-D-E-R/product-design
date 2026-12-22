package com.anode.designer.agent;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminAgentsController {

    private final AgentsCheck check;

    public AdminAgentsController(AgentsCheck check) {
        this.check = check;
    }

    @GetMapping("/api/admin/agents")
    public List<AgentStatus> agents() {
        return check.statuses();
    }
}
