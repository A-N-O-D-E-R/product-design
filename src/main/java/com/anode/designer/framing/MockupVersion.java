package com.anode.designer.framing;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One version of a surface's mockup; the latest is the mockup. */
@Entity
@Table(name = "mockup_version")
@Getter
@Setter
@NoArgsConstructor
public class MockupVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deliverable_id", nullable = false)
    private Long deliverableId;

    @Column(nullable = false)
    private int version;

    @Column(nullable = false)
    private String html;

    private String origin;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
