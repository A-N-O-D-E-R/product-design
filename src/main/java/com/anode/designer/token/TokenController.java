package com.anode.designer.token;

import java.util.List;

import com.anode.designer.security.Users;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user's own tokens: written and checked, never read back. */
@RestController
@RequestMapping("/api/tokens")
public class TokenController {

    /** Body of PUT: the account email and the token. No toString with the token. */
    public record TokenInput(String email, String token) {
        @Override
        public String toString() {
            return "TokenInput[" + email + ", ***]";
        }
    }

    private final TokenService tokens;
    private final Users users;

    public TokenController(TokenService tokens, Users users) {
        this.tokens = tokens;
        this.users = users;
    }

    @GetMapping
    public List<TokenState> states() {
        return tokens.states(users.current().sub());
    }

    @PutMapping("/{tool}")
    public TokenState save(@PathVariable String tool, @RequestBody TokenInput input) {
        return tokens.save(users.current().sub(), Tool.of(tool), input.email(), input.token());
    }

    @PostMapping("/{tool}/check")
    public TokenState check(@PathVariable String tool) {
        return tokens.check(users.current().sub(), Tool.of(tool));
    }

    @DeleteMapping("/{tool}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String tool) {
        tokens.delete(users.current().sub(), Tool.of(tool));
    }
}
