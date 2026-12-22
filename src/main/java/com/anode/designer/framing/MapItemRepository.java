package com.anode.designer.framing;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MapItemRepository extends JpaRepository<MapItem, Long> {

    List<MapItem> findByProjectIdOrderById(long projectId);
}
