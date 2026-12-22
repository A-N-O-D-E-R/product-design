package com.anode.designer.security;

/** The signed-in user, read from the Keycloak token: sub is the stable id, admin is the realm role designer-admin. */
public record CurrentUser(String sub, String username, String name, String email, boolean admin) {}
