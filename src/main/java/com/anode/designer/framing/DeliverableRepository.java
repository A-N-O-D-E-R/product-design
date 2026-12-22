package com.anode.designer.framing;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliverableRepository extends JpaRepository<Deliverable, Long> {

    List<Deliverable> findByProjectIdOrderByPosition(long projectId);
}
