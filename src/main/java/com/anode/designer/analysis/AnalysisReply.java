package com.anode.designer.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** The JSON the analysis agent ends its reply with; {@link #problems} lists what is wrong, in French. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AnalysisReply(String overview, List<Found> contradictions) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Found(String subject, String severity, String explanation, List<Quote> excerpts, String proposedRule) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Quote(String pageId, String quote) {}

    public List<String> problems(Set<String> pageIds) {
        List<String> problems = new ArrayList<>();
        if (blank(overview)) {
            problems.add("\"overview\" est vide");
        }
        if (contradictions == null) {
            problems.add("\"contradictions\" manque (liste vide s'il n'y en a pas)");
            return problems;
        }
        int n = 0;
        for (Found c : contradictions) {
            n++;
            if (blank(c.subject()) || blank(c.explanation()) || blank(c.proposedRule())) {
                problems.add("la contradiction " + n + " doit avoir \"subject\", \"explanation\" et \"proposedRule\"");
            }
            if (severity(c.severity()) == null) {
                problems.add("la contradiction " + n + " a une gravité inconnue « " + c.severity() + " » (blocking, major ou minor)");
            }
            if (c.excerpts() == null || c.excerpts().isEmpty()) {
                problems.add("la contradiction " + n + " ne cite aucun extrait");
            } else if (c.excerpts().stream().anyMatch(q -> blank(q.quote()) || !pageIds.contains(q.pageId()))) {
                problems.add("un extrait de la contradiction " + n + " est vide ou cite une page inconnue (ids : " + String.join(", ", pageIds) + ")");
            }
        }
        return problems;
    }

    static Analysis.Contradiction.Severity severity(String value) {
        try {
            return Analysis.Contradiction.Severity.valueOf(String.valueOf(value).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
