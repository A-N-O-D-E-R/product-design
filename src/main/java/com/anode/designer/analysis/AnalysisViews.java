package com.anode.designer.analysis;

import java.time.Instant;
import java.util.List;

/** What the API shows of Analyses, and its request bodies. */
public final class AnalysisViews {

    private AnalysisViews() {}

    public record Summary(Long id, String spaceKey, String spaceName, int pageCount, int contradictionCount, int pendingCount,
                          String createdByName, Instant createdAt) {}

    public record PageView(String pageId, String title, String url, boolean truncated) {}

    public record ExcerptView(String pageId, String quote) {}

    public record ContradictionView(Long id, String subject, Analysis.Contradiction.Severity severity, String explanation,
                                    String proposedRule, Analysis.Contradiction.Ruling ruling, String retainedText,
                                    String ruledByName, Instant ruledAt, Instant commentPostedAt, List<ExcerptView> excerpts) {}

    public record Detail(Long id, String spaceKey, String spaceName, String overview, String createdByName, Instant createdAt,
                         List<PageView> pages, List<ContradictionView> contradictions) {}

    /** Body of POST /api/analyses. */
    public record Input(String spaceKey, List<String> pageIds) {}

    /** Body of PUT /api/contradictions/{id}/ruling: ACCEPTED (proposed rule), MODIFIED (with the text) or REFUSED. */
    public record RulingInput(Analysis.Contradiction.Ruling ruling, String retainedText) {}
}
