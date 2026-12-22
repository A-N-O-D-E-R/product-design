package com.anode.designer.framing;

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

/** Fog (in scope, not yet specifiable) or an Out-of-scope item of the Map. */
@Entity
@Table(name = "map_item")
@Getter
@Setter
@NoArgsConstructor
public class MapItem {

    public enum Kind { FOG, OUT_OF_SCOPE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @Column(nullable = false)
    private String text;

    private String reason;

    /** Fog cleared by a settled Decision. */
    @Column(nullable = false)
    private boolean cleared;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    static MapItem of(long projectId, Kind kind, String text, String reason) {
        MapItem item = new MapItem();
        item.setProjectId(projectId);
        item.setKind(kind);
        item.setText(text);
        item.setReason(reason);
        item.setCreatedAt(Instant.now());
        return item;
    }
}
