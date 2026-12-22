package com.anode.designer.framing;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RoundRepository extends JpaRepository<FramingRound, Long> {

    List<FramingRound> findByProjectIdOrderById(long projectId);

    List<FramingRound> findByProjectIdAndDecisionIdIsNullOrderById(long projectId);

    List<FramingRound> findByDecisionIdOrderById(long decisionId);
}
