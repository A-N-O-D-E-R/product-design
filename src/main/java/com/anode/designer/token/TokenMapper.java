package com.anode.designer.token;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface TokenMapper {

    @Mapping(target = "present", constant = "true")
    @Mapping(target = "valid", expression = "java(token.getRejectedAt() == null)")
    @Mapping(target = "email", source = "accountEmail")
    TokenState toState(AtlassianToken token);
}
