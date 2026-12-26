package com.cardrewards.rewards;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.Nationalized;

/** One immutable line in a card's points history. Points are positive for EARN, negative otherwise. */
@Entity
@Table(name = "reward_ledger")
public class RewardLedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "card_id", nullable = false, updatable = false)
    private Long cardId;

    @Column(name = "transaction_id", updatable = false)
    private Long transactionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, length = 20, updatable = false)
    private LedgerEntryType type;

    @Column(nullable = false, updatable = false)
    private long points;

    @Nationalized
    @Column(nullable = false, length = 200, updatable = false)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RewardLedgerEntry() {
        // for JPA
    }

    public RewardLedgerEntry(Long cardId, Long transactionId, LedgerEntryType type, long points,
                             String description, Instant createdAt) {
        this.cardId = cardId;
        this.transactionId = transactionId;
        this.type = type;
        this.points = points;
        this.description = description;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getCardId() {
        return cardId;
    }

    public Long getTransactionId() {
        return transactionId;
    }

    public LedgerEntryType getType() {
        return type;
    }

    public long getPoints() {
        return points;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
