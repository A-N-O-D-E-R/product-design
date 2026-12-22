package com.anode.designer.agent;

import java.util.List;
import java.util.function.Function;

import com.agentforge.client.spring.AgentForgeApiException;
import com.agentforge.client.spring.AgentForgeClient;
import com.agentforge.client.spring.AgentForgeModels.Run;
import com.agentforge.client.spring.AgentForgeModels.RunRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * One stateless, non-streaming AgentForge run. The reply must end with a fenced ```json block, read as {@code T} and
 * checked by the caller's function (French problems); on a bad reply the agent gets one more try with the problems
 * listed, then the call fails with 502 and nothing is saved (the user repeats the action: "Réessayer").
 */
@Component
public class AgentCaller {

    private static final Logger log = LoggerFactory.getLogger(AgentCaller.class);

    /** A usable reply, as read and as JSON, and its AgentForge run id. */
    public record Result<T>(T reply, String json, String runId) {}

    private final AgentForgeClient client;
    private final JsonMapper json;

    public AgentCaller(AgentForgeClient client, JsonMapper json) {
        this.client = client;
        this.json = json;
    }

    public <T> Result<T> call(String agent, String instructions, String message, String user, Class<T> type,
                              Function<T, List<String>> problemsOf) {
        String attempt = message;
        List<String> problems = List.of();
        for (int i = 0; i < 2; i++) {
            Run run = run(agent, RunRequest.of(attempt).withInstructions(instructions).withUser(user));
            String text = run.responseText() == null ? "" : run.responseText();
            String block = lastJsonBlock(text);
            T reply;
            try {
                reply = json.readValue(block, type);
                problems = problemsOf.apply(reply);
            } catch (JacksonException e) {
                reply = null;
                problems = List.of("le bloc JSON est illisible : " + e.getOriginalMessage());
            }
            if (problems.isEmpty()) {
                return new Result<>(reply, json.writeValueAsString(reply), run.id());
            }
            log.warn("Réponse inutilisable de l'agent {} (essai {}) : {}", agent, i + 1, problems);
            attempt = message + "\n\n---\nTa réponse précédente n'était pas utilisable : " + String.join(" ; ", problems)
                    + ". Réponds à nouveau, en terminant par un unique bloc ```json conforme au format demandé.";
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "L'agent n'a pas répondu dans le format attendu (" + String.join(" ; ", problems) + "). Réessayez.");
    }

    private Run run(String agent, RunRequest request) {
        Run run;
        try {
            run = client.run(agent, request);
        } catch (AgentForgeApiException e) {
            String why = switch (e.status()) {
                case 401 -> "clé AgentForge refusée";
                case 403 -> "la clé AgentForge ne peut pas appeler cet agent";
                case 404 -> "agent introuvable ou non publié";
                case 429 -> "limite ou budget AgentForge atteint";
                default -> e.getMessage();
            };
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Agent « " + agent + " » : " + why + ". Réessayez.");
        } catch (ResourceAccessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AgentForge injoignable ou trop lent. Réessayez.");
        }
        if (run.awaitingApproval()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "L'agent « " + agent
                    + " » attend l'approbation d'un outil : retirez l'approbation humaine de ses outils dans AgentForge.");
        }
        if (!run.completed()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "L'agent « " + agent + " » a échoué (" + run.status() + "). Réessayez.");
        }
        return run;
    }

    /**
     * The JSON block: from the last "```json" to the last fence of the reply. Not a lazy regex: an artifact may contain
     * fenced blocks (```mermaid) inside the JSON strings. Without a json fence, the whole text (bare JSON).
     */
    static String lastJsonBlock(String text) {
        int start = text.lastIndexOf("```json");
        if (start < 0) {
            return text.strip();
        }
        int from = text.indexOf('\n', start);
        int end = text.lastIndexOf("```");
        if (from < 0 || end <= from) {
            return text.substring(start + 7).strip();
        }
        return text.substring(from + 1, end).strip();
    }
}
