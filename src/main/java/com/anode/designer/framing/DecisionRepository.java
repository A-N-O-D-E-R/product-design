package com.anode.designer.framing;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DecisionRepository extends JpaRepository<Decision, Long> {

    List<Decision> findByProjectIdOrderByPosition(long projectId);
}
