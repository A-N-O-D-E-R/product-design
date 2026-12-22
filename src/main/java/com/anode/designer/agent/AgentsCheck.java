package com.anode.designer.agent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.agentforge.client.spring.AgentForgeClient;
import com.agentforge.client.spring.AgentForgeModels.Agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/** Checks that the three configured agents exist and are published: at startup (logged) and on the Admin page. */
@Service
public class AgentsCheck {

    private static final Logger log = LoggerFactory.getLogger(AgentsCheck.class);

    private final AgentForgeClient client;
    private final AgentsProperties agents;

    public AgentsCheck(AgentForgeClient client, AgentsProperties agents) {
        this.client = client;
        this.agents = agents;
    }

    public List<AgentStatus> statuses() {
        Map<String, String> wanted = new LinkedHashMap<>();
        wanted.put("framing", agents.framing());
        wanted.put("research", agents.research());
        wanted.put("analysis", agents.analysis());
        List<Agent> published;
        try {
            published = client.listAgents();
        } catch (RuntimeException e) {
            return wanted.entrySet().stream()
                    .map(w -> new AgentStatus(w.getKey(), w.getValue(), AgentStatus.State.UNREACHABLE, null, e.getMessage()))
                    .toList();
        }
        return wanted.entrySet().stream().map(w -> published.stream()
                .filter(a -> w.getValue().equals(a.id()) || w.getValue().equals(a.name())).findFirst()
                .map(a -> new AgentStatus(w.getKey(), w.getValue(), AgentStatus.State.FOUND, a.model(), null))
                .orElse(new AgentStatus(w.getKey(), w.getValue(), AgentStatus.State.MISSING, null,
                        "Agent « " + w.getValue() + " » introuvable ou non publié pour cette clé"))).toList();
    }

    @EventListener(ApplicationReadyEvent.class)
    void atStartup() {
        statuses().stream().filter(s -> s.state() != AgentStatus.State.FOUND)
                .forEach(s -> log.warn("Agent {} ({}) : {} {}", s.role(), s.name(), s.state(), s.message()));
    }
}
