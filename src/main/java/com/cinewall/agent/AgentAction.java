package com.cinewall.agent;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Agent 的操作审计：每次提议 / 执行都留一条记录。
 *
 * <p>为什么要存：模型给的建议事后要能复盘（"它当时为什么选了这部"），
 * 出问题也能按 tmdbId 倒查。这也是简历里"可观测性"的落点。
 */
@Entity
@Table(name = "agent_action", indexes = @Index(name = "idx_agent_item", columnList = "itemId"))
public class AgentAction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long itemId;
    private Long tmdbId;

    @Column(length = 256)
    private String fromTitle;

    @Column(length = 256)
    private String toTitle;

    private Double confidence;

    @Column(length = 512)
    private String reason;

    /** PROPOSE / APPLY / APPLY_FAILED */
    @Column(length = 32)
    private String action;

    private Instant createdAt = Instant.now();

    public static AgentAction of(Long itemId, Long tmdbId, String fromTitle, String toTitle,
                                 Double confidence, String reason, String action) {
        AgentAction row = new AgentAction();
        row.itemId = itemId;
        row.tmdbId = tmdbId;
        row.fromTitle = fromTitle;
        row.toTitle = toTitle;
        row.confidence = confidence;
        row.reason = reason;
        row.action = action;
        return row;
    }

    public Long getId() {
        return id;
    }

    public Long getItemId() {
        return itemId;
    }

    public Long getTmdbId() {
        return tmdbId;
    }

    public String getFromTitle() {
        return fromTitle;
    }

    public String getToTitle() {
        return toTitle;
    }

    public Double getConfidence() {
        return confidence;
    }

    public String getReason() {
        return reason;
    }

    public String getAction() {
        return action;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}