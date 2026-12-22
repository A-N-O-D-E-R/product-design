package com.anode.designer.security;

import java.util.List;

import com.anode.designer.token.TokenService;
import com.anode.designer.token.TokenState;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

    /** The signed-in user and the state of their Jira and Confluence tokens. */
    public record Me(String sub, String username, String name, String email, boolean admin, List<TokenState> tokens) {}

    private final Users users;
    private final TokenService tokens;

    public MeController(Users users, TokenService tokens) {
        this.users = users;
        this.tokens = tokens;
    }

    @GetMapping("/api/me")
    public Me me() {
        CurrentUser user = users.current();
        return new Me(user.sub(), user.username(), user.name(), user.email(), user.admin(), tokens.states(user.sub()));
    }
}
