package com.anode.designer.token;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AtlassianTokenRepository extends JpaRepository<AtlassianToken, Long> {

    Optional<AtlassianToken> findByUserSubAndTool(String userSub, Tool tool);

    List<AtlassianToken> findByUserSub(String userSub);
}
