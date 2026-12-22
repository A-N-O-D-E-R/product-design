package com.anode.designer.template;

import org.mapstruct.Mapper;

@Mapper
public interface TemplateMapper {

    TemplateView toView(ProjectTemplate template);
}
