package com.anode.designer.publishing;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A Confluence page the app owns: the only place page ids live. Republishing updates it by version. */
@Entity
@Table(name = "published_page")
@Getter
@Setter
@NoArgsConstructor
public class PublishedPage {

    /**
     * MAP, GLOSSARY, PROTOTYPE (source: decision), SPEC (source: deliverable), SPEC_ROOT (parent of the spec pages),
     * DESIGN (source: the Product, a surface's brief or the design System), DESIGN_ROOT (parent of the design pages).
     */
    public enum Kind { MAP, GLOSSARY, PROTOTYPE, SPEC, SPEC_ROOT, DESIGN, DESIGN_ROOT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(name = "source_id")
    private Long sourceId;

    @Column(name = "page_id", nullable = false)
    private String pageId;

    private String url;

    @Column(name = "last_version", nullable = false)
    private int lastVersion;

    @Column(name = "published_by_name")
    private String publishedByName;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;
}
