package com.anode.designer.analysis;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A review of selected Spec pages of a Confluence space that finds Contradictions. Shared by all users. */
@Entity
@Table(name = "analysis")
@Getter
@Setter
@NoArgsConstructor
public class Analysis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "space_key", nullable = false)
    private String spaceKey;

    @Column(name = "space_name")
    private String spaceName;

    @Column(nullable = false)
    private String overview;

    @Column(name = "run_id")
    private String runId;

    @Column(name = "created_by_sub", nullable = false)
    private String createdBySub;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "analysis", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<Page> pages = new ArrayList<>();

    @OneToMany(mappedBy = "analysis", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<Contradiction> contradictions = new ArrayList<>();

    @Entity(name = "AnalysisPage")
    @Table(name = "analysis_page")
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Page {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "analysis_id")
        private Analysis analysis;

        @Column(nullable = false)
        private int position;

        @Column(name = "page_id", nullable = false)
        private String pageId;

        @Column(nullable = false)
        private String title;

        private String url;

        @Column(nullable = false)
        private boolean truncated;
    }

    @Entity(name = "Contradiction")
    @Table(name = "contradiction")
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Contradiction {

        public enum Severity { BLOCKING, MAJOR, MINOR }

        public enum Ruling { PENDING, ACCEPTED, MODIFIED, REFUSED }

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "analysis_id")
        private Analysis analysis;

        @Column(nullable = false)
        private int position;

        @Column(nullable = false)
        private String subject;

        @Enumerated(EnumType.STRING)
        @Column(nullable = false)
        private Severity severity;

        @Column(nullable = false)
        private String explanation;

        @Column(name = "proposed_rule", nullable = false)
        private String proposedRule;

        @Enumerated(EnumType.STRING)
        @Column(nullable = false)
        private Ruling ruling = Ruling.PENDING;

        @Column(name = "retained_text")
        private String retainedText;

        @Column(name = "ruled_by_name")
        private String ruledByName;

        @Column(name = "ruled_at")
        private Instant ruledAt;

        @Column(name = "comment_posted_at")
        private Instant commentPostedAt;

        @OneToMany(mappedBy = "contradiction", cascade = CascadeType.ALL, orphanRemoval = true)
        @OrderBy("position")
        private List<Excerpt> excerpts = new ArrayList<>();
    }

    @Entity(name = "Excerpt")
    @Table(name = "excerpt")
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Excerpt {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @ManyToOne(fetch = FetchType.LAZY, optional = false)
        @JoinColumn(name = "contradiction_id")
        private Contradiction contradiction;

        @Column(nullable = false)
        private int position;

        @Column(name = "page_id", nullable = false)
        private String pageId;

        @Column(nullable = false)
        private String quote;
    }
}
