package com.anode.designer.project;

import org.mapstruct.Mapper;

@Mapper
public interface ProjectMapper {

    ProjectViews.Summary toSummary(Project project);

    ProjectViews.Detail toDetail(Project project);

    ProjectViews.PageView toPageView(ProjectPage page);
}
