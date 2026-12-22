package com.anode.designer.token;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Personal Atlassian tokens, one per user and tool. Stored only once Atlassian accepts them, re-checked on demand and
 * when Atlassian answers 401 (marked rejected). A token that cannot be decrypted counts as missing.
 */
@Service
public class TokenService {

    private final AtlassianTokenRepository tokens;
    private final TokenCipher cipher;
    private final AtlassianAccounts accounts;
    private final TokenMapper mapper;

    public TokenService(AtlassianTokenRepository tokens, TokenCipher cipher, AtlassianAccounts accounts, TokenMapper mapper) {
        this.tokens = tokens;
        this.cipher = cipher;
        this.accounts = accounts;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<TokenState> states(String userSub) {
        return Arrays.stream(Tool.values()).map(tool -> state(userSub, tool)).toList();
    }

    @Transactional(readOnly = true)
    public TokenState state(String userSub, Tool tool) {
        return usable(userSub, tool).map(mapper::toState).orElse(TokenState.absent(tool));
    }

    @Transactional
    public TokenState save(String userSub, Tool tool, String email, String token) {
        String cleanEmail = email == null ? "" : email.strip();
        String cleanToken = token == null ? "" : token.strip();
        if (cleanEmail.isEmpty() || cleanToken.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Renseignez l'e-mail du compte Atlassian et le jeton");
        }
        AtlassianAccounts.Account account = accounts.whoAmI(tool, cleanEmail, cleanToken)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Jeton " + tool.label()
                        + " refusé par Atlassian : vérifiez l'e-mail du compte, et utilisez un jeton sans portée (scope)"));
        Instant now = Instant.now();
        AtlassianToken entity = tokens.findByUserSubAndTool(userSub, tool).orElseGet(() -> {
            AtlassianToken fresh = new AtlassianToken();
            fresh.setUserSub(userSub);
            fresh.setTool(tool);
            fresh.setCreatedAt(now);
            return fresh;
        });
        entity.setAccountEmail(cleanEmail);
        entity.setTokenEncrypted(cipher.encrypt(cleanToken));
        entity.setAccountId(account.accountId());
        entity.setDisplayName(account.displayName());
        entity.setRejectedAt(null);
        entity.setUpdatedAt(now);
        return mapper.toState(tokens.save(entity));
    }

    /** "Vérifier": asks Atlassian again; a refusal marks the token rejected. */
    @Transactional
    public TokenState check(String userSub, Tool tool) {
        Optional<AtlassianToken> entity = usable(userSub, tool);
        if (entity.isEmpty()) {
            return TokenState.absent(tool);
        }
        String token = cipher.decrypt(entity.get().getTokenEncrypted()).orElseThrow();
        if (accounts.whoAmI(tool, entity.get().getAccountEmail(), token).isEmpty()) {
            entity.get().setRejectedAt(Instant.now());
        } else {
            entity.get().setRejectedAt(null);
        }
        return mapper.toState(entity.get());
    }

    @Transactional
    public void delete(String userSub, Tool tool) {
        tokens.findByUserSubAndTool(userSub, tool).ifPresent(tokens::delete);
    }

    /** For actions on Jira or Confluence: the user's credentials, or 428 naming the tool. */
    @Transactional(readOnly = true)
    public Credentials credentials(String userSub, Tool tool) {
        AtlassianToken entity = usable(userSub, tool).filter(t -> t.getRejectedAt() == null)
                .orElseThrow(() -> new TokenRequiredException(tool));
        return new Credentials(tool, entity.getAccountEmail(), cipher.decrypt(entity.getTokenEncrypted()).orElseThrow());
    }

    /** Call when Atlassian answers 401 to an action made with this user's token (own transaction: kept even if the caller rolls back). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markRejected(String userSub, Tool tool) {
        tokens.findByUserSubAndTool(userSub, tool).ifPresent(t -> t.setRejectedAt(Instant.now()));
    }

    /** The stored token, if it can still be decrypted. */
    private Optional<AtlassianToken> usable(String userSub, Tool tool) {
        return tokens.findByUserSubAndTool(userSub, tool).filter(t -> cipher.decrypt(t.getTokenEncrypted()).isPresent());
    }
}
