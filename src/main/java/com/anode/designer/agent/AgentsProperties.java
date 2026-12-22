package com.anode.designer.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Names (or ids) of the three published AgentForge agents the app calls. */
@ConfigurationProperties("designer.agents")
public record AgentsProperties(String framing, String research, String analysis) {}
