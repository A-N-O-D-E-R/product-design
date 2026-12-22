package com.anode.designer.project;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A Confluence page a Linked project selected: the corpus of its research Decisions. */
@Entity
@Table(name = "project_page")
@Getter
@Setter
@NoArgsConstructor
public class ProjectPage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id")
    private Project project;

    @Column(nullable = false)
    private int position;

    @Column(name = "page_id", nullable = false)
    private String pageId;

    @Column(nullable = false)
    private String title;

    private String url;
}
