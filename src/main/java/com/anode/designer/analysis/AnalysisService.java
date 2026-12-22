package com.anode.designer.analysis;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.anode.designer.agent.AgentCaller;
import com.anode.designer.agent.AgentsProperties;
import com.anode.designer.atlassian.AtlassianClient;
import com.anode.designer.security.CurrentUser;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Analyses: pages read with the user's Confluence token, one call to the analysis agent, saved only if its reply is
 * usable. Rulings are recorded here; a Ruling is posted to Confluence only on explicit request, as the user.
 */
@Service
public class AnalysisService {

    static final int PAGE_MAX = 100_000;
    static final int PAGES_MAX = 600_000;

    private final AnalysisRepository analyses;
    private final AnalysisMapper mapper;
    private final AtlassianClient atlassian;
    private final AgentCaller agent;
    private final AgentsProperties agents;
    private final TransactionTemplate tx;
    private final String instructions;

    public AnalysisService(AnalysisRepository analyses, AnalysisMapper mapper, AtlassianClient atlassian, AgentCaller agent,
                           AgentsProperties agents, PlatformTransactionManager transactions) throws IOException {
        this.analyses = analyses;
        this.mapper = mapper;
        this.atlassian = atlassian;
        this.agent = agent;
        this.agents = agents;
        this.tx = new TransactionTemplate(transactions);
        this.instructions = new ClassPathResource("prompts/analysis.md").getContentAsString(StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "").strip();
    }

    public List<AnalysisViews.Summary> list() {
        return tx.execute(s -> analyses.findAllByOrderByCreatedAtDesc().stream().map(mapper::toSummary).toList());
    }

    public AnalysisViews.Detail get(long id) {
        return tx.execute(s -> mapper.toDetail(find(id)));
    }

    /** Reads the pages, asks the agent, saves the Analysis. Synchronous: up to the agent's read timeout. */
    public AnalysisViews.Detail analyse(CurrentUser user, AnalysisViews.Input input) {
        List<String> pageIds = input.pageIds() == null ? List.of() : List.copyOf(new LinkedHashSet<>(input.pageIds()));
        if (pageIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sélectionnez au moins une page");
        }
        AtlassianClient.Space space = atlassian.space(user.sub(), input.spaceKey() == null ? "" : input.spaceKey().strip())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Espace Confluence introuvable : " + input.spaceKey()));
        Map<String, AtlassianClient.Page> inSpace = atlassian.pages(user.sub(), space.id()).stream()
                .collect(Collectors.toMap(AtlassianClient.Page::id, Function.identity(), (a, b) -> a));

        record Read(AtlassianClient.Page page, String text, boolean truncated) {}
        List<Read> read = new ArrayList<>();
        int total = 0;
        for (String id : pageIds) {
            AtlassianClient.Page page = inSpace.get(id);
            if (page == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page introuvable dans l'espace " + space.key() + " : " + id);
            }
            String text = atlassian.pageText(user.sub(), id);
            boolean truncated = text.length() > PAGE_MAX;
            text = truncated ? text.substring(0, PAGE_MAX) : text;
            total += text.length();
            if (total > PAGES_MAX) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trop de contenu à analyser en une fois : sélectionnez moins de pages");
            }
            read.add(new Read(page, text, truncated));
        }

        StringBuilder message = new StringBuilder("Espace Confluence : ").append(space.name()).append(" (").append(space.key()).append(")\n\n");
        read.forEach(r -> message.append("<page id=\"").append(r.page().id()).append("\" titre=\"").append(r.page().title().replace("\"", "'"))
                .append("\">\n").append(r.text()).append(r.truncated() ? "\n[… page tronquée]" : "").append("\n</page>\n\n"));
        message.append("Relève les contradictions de ces pages.");
        Set<String> ids = Set.copyOf(pageIds);
        AgentCaller.Result<AnalysisReply> result = agent.call(agents.analysis(), instructions, message.toString(), user.username(),
                AnalysisReply.class, reply -> reply.problems(ids));

        return tx.execute(s -> {
            Analysis analysis = new Analysis();
            analysis.setSpaceKey(space.key());
            analysis.setSpaceName(space.name());
            analysis.setOverview(result.reply().overview().strip());
            analysis.setRunId(result.runId());
            analysis.setCreatedBySub(user.sub());
            analysis.setCreatedByName(user.name());
            analysis.setCreatedAt(Instant.now());
            for (Read r : read) {
                Analysis.Page page = new Analysis.Page();
                page.setAnalysis(analysis);
                page.setPosition(analysis.getPages().size());
                page.setPageId(r.page().id());
                page.setTitle(r.page().title());
                page.setUrl(r.page().url());
                page.setTruncated(r.truncated());
                analysis.getPages().add(page);
            }
            // Most severe first, in the agent's order within a severity.
            List<AnalysisReply.Found> found = new ArrayList<>(result.reply().contradictions());
            found.sort((a, b) -> AnalysisReply.severity(a.severity()).compareTo(AnalysisReply.severity(b.severity())));
            for (AnalysisReply.Found f : found) {
                Analysis.Contradiction c = new Analysis.Contradiction();
                c.setAnalysis(analysis);
                c.setPosition(analysis.getContradictions().size());
                c.setSubject(f.subject().strip());
                c.setSeverity(AnalysisReply.severity(f.severity()));
                c.setExplanation(f.explanation().strip());
                c.setProposedRule(f.proposedRule().strip());
                for (AnalysisReply.Quote q : f.excerpts()) {
                    Analysis.Excerpt e = new Analysis.Excerpt();
                    e.setContradiction(c);
                    e.setPosition(c.getExcerpts().size());
                    e.setPageId(q.pageId());
                    e.setQuote(q.quote().strip());
                    c.getExcerpts().add(e);
                }
                analysis.getContradictions().add(c);
            }
            return mapper.toDetail(analyses.save(analysis));
        });
    }

    public void delete(long id) {
        tx.executeWithoutResult(s -> analyses.delete(find(id)));
    }

    /** Accepted (the proposed rule), modified (with the user's text) or refused. A posted comment is not withdrawn. */
    public AnalysisViews.ContradictionView rule(CurrentUser user, long contradictionId, AnalysisViews.RulingInput input) {
        return tx.execute(s -> {
            Analysis.Contradiction c = contradiction(contradictionId);
            if (input.ruling() == null || input.ruling() == Analysis.Contradiction.Ruling.PENDING) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Arbitrage attendu : accepter, modifier ou refuser");
            }
            String retained = switch (input.ruling()) {
                case ACCEPTED -> c.getProposedRule();
                case MODIFIED -> {
                    if (input.retainedText() == null || input.retainedText().isBlank()) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Écrivez la règle retenue");
                    }
                    yield input.retainedText().strip();
                }
                default -> null;
            };
            c.setRuling(input.ruling());
            c.setRetainedText(retained);
            c.setRuledByName(user.name());
            c.setRuledAt(Instant.now());
            return mapper.toContradictionView(c);
        });
    }

    /** Posts the Ruling as a footer comment on every page an Excerpt comes from, with the user's Confluence token. */
    public AnalysisViews.ContradictionView comment(CurrentUser user, long contradictionId) {
        record Target(String subject, String retained, String explanation, List<String> pageIds) {}
        Target target = tx.execute(s -> {
            Analysis.Contradiction c = contradiction(contradictionId);
            if (c.getRetainedText() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Acceptez ou modifiez la règle avant de la commenter dans Confluence");
            }
            if (c.getCommentPostedAt() != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Cet arbitrage est déjà commenté dans Confluence");
            }
            return new Target(c.getSubject(), c.getRetainedText(), c.getExplanation(),
                    c.getExcerpts().stream().map(Analysis.Excerpt::getPageId).distinct().toList());
        });
        String html = "<p><strong>Arbitrage (Designer) : " + escape(target.subject()) + "</strong></p>"
                + "<p>Règle retenue : " + escape(target.retained()) + "</p>"
                + "<p><em>Contradiction relevée : " + escape(target.explanation()) + "</em></p>";
        int posted = 0;
        RuntimeException failure = null;
        for (String pageId : target.pageIds()) {
            try {
                atlassian.footerComment(user.sub(), pageId, html);
                posted++;
            } catch (RuntimeException e) {
                failure = e;
                break;
            }
        }
        if (failure != null && posted == 0) {
            throw failure;
        }
        if (failure != null) {
            // Some pages have the comment: recorded, so a retry does not post it twice; the rest is to be done by hand.
            tx.executeWithoutResult(s -> contradiction(contradictionId).setCommentPostedAt(Instant.now()));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Commentaire publié sur " + posted + " page(s) sur " + target.pageIds().size()
                    + " ; ajoutez-le à la main sur les autres");
        }
        return tx.execute(s -> {
            Analysis.Contradiction c = contradiction(contradictionId);
            c.setCommentPostedAt(Instant.now());
            return mapper.toContradictionView(c);
        });
    }

    private Analysis find(long id) {
        return analyses.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Analyse introuvable"));
    }

    private Analysis.Contradiction contradiction(long id) {
        return analyses.findContradiction(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contradiction introuvable"));
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
