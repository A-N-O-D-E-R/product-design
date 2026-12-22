package com.anode.designer.token;

/** A user's decrypted credentials for one tool, for the duration of one action. No toString with the token. */
public record Credentials(Tool tool, String email, String token) {

    @Override
    public String toString() {
        return "Credentials[" + tool + ", " + email + ", ***]";
    }
}
