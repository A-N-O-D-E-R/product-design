package com.anode.designer.token;

/**
 * What the API tells about a user's token for a tool: never the token itself. valid is false once Atlassian refused it
 * (re-entry needed).
 */
public record TokenState(Tool tool, boolean present, boolean valid, String email, String displayName) {

    static TokenState absent(Tool tool) {
        return new TokenState(tool, false, false, null, null);
    }
}
