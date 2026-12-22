package com.anode.designer.analysis;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AnalysisRepository extends JpaRepository<Analysis, Long> {

    List<Analysis> findAllByOrderByCreatedAtDesc();

    @Query("select c from Contradiction c where c.id = :id")
    Optional<Analysis.Contradiction> findContradiction(long id);
}
