package com.anode.designer.publishing;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PublishedPageRepository extends JpaRepository<PublishedPage, Long> {

    List<PublishedPage> findByProjectId(long projectId);
}
