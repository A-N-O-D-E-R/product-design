package com.anode.designer.agent;

/** Whether a configured agent can be called: FOUND (published, allowed for the key), MISSING, or UNREACHABLE (with the error). */
public record AgentStatus(String role, String name, State state, String model, String message) {

    public enum State { FOUND, MISSING, UNREACHABLE }
}
