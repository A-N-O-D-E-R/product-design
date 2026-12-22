package com.anode.designer.template;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectTemplateRepository extends JpaRepository<ProjectTemplate, Long> {

    default ProjectTemplate active() {
        return findById(ProjectTemplate.ID).orElseThrow();
    }
}
