package com.anode.designer.token;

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

/** A user's personal Atlassian token for one tool, encrypted at rest. No toString: the token must never be logged. */
@Entity
@Table(name = "atlassian_token")
@Getter
@Setter
@NoArgsConstructor
public class AtlassianToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_sub", nullable = false)
    private String userSub;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Tool tool;

    @Column(name = "account_email", nullable = false)
    private String accountEmail;

    @Column(name = "token_encrypted", nullable = false)
    private String tokenEncrypted;

    @Column(name = "account_id")
    private String accountId;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "rejected_at")
    private Instant rejectedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
