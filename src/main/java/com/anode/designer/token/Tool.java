package com.anode.designer.token;

import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The Atlassian product a token is for: each user has one token per tool. */
public enum Tool {
    JIRA("Jira"), CONFLUENCE("Confluence");

    private final String label;

    Tool(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** From a path segment: jira or confluence. */
    public static Tool of(String value) {
        try {
            return valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Outil inconnu : " + value);
        }
    }
}
