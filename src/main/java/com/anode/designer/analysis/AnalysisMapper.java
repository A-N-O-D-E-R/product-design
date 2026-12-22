package com.anode.designer.analysis;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface AnalysisMapper {

    AnalysisViews.Detail toDetail(Analysis analysis);

    AnalysisViews.PageView toPageView(Analysis.Page page);

    AnalysisViews.ContradictionView toContradictionView(Analysis.Contradiction contradiction);

    AnalysisViews.ExcerptView toExcerptView(Analysis.Excerpt excerpt);

    @Mapping(target = "pageCount", expression = "java(analysis.getPages().size())")
    @Mapping(target = "contradictionCount", expression = "java(analysis.getContradictions().size())")
    @Mapping(target = "pendingCount", expression = "java((int) analysis.getContradictions().stream().filter(c -> c.getRuling() == Analysis.Contradiction.Ruling.PENDING).count())")
    AnalysisViews.Summary toSummary(Analysis analysis);
}
