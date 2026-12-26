package com.cardrewards.card;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.Nationalized;

@Entity
@Table(name = "cards")
public class Card {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** User id of the cardholder. Null on cards issued before logins existed. */
    @Column(name = "owner_id", length = 100, updatable = false)
    private String ownerId;

    @Nationalized // NVARCHAR on SQL Server; names are not always Latin
    @Column(name = "holder_name", nullable = false, length = 100)
    private String holderName;

    @Column(nullable = false, length = 4)
    private String last4;

    @Column(name = "credit_limit", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditLimit;

    @Column(name = "available_credit", nullable = false, precision = 12, scale = 2)
    private BigDecimal availableCredit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CardStatus status;

    @Column(name = "reward_points", nullable = false)
    private long rewardPoints;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Card() {
        // for JPA
    }

    public Card(String ownerId, String holderName, String last4, BigDecimal creditLimit, Instant createdAt) {
        this.ownerId = ownerId;
        this.holderName = holderName;
        this.last4 = last4;
        this.creditLimit = creditLimit;
        this.availableCredit = creditLimit;
        this.status = CardStatus.ACTIVE;
        this.rewardPoints = 0;
        this.createdAt = createdAt;
    }

    public boolean isActive() {
        return status == CardStatus.ACTIVE;
    }

    public boolean hasAvailableCredit(BigDecimal amount) {
        return availableCredit.compareTo(amount) >= 0;
    }

    public void debit(BigDecimal amount) {
        if (!hasAvailableCredit(amount)) {
            throw new IllegalStateException("Debit of " + amount + " exceeds available credit " + availableCredit);
        }
        availableCredit = availableCredit.subtract(amount);
    }

    /** Restores credit, e.g. after a reversal. Never goes above the credit limit. */
    public void credit(BigDecimal amount) {
        availableCredit = availableCredit.add(amount).min(creditLimit);
    }

    public void addPoints(long points) {
        rewardPoints += points;
    }

    public void deductPoints(long points) {
        if (points > rewardPoints) {
            throw new IllegalStateException("Cannot deduct " + points + " points from a balance of " + rewardPoints);
        }
        rewardPoints -= points;
    }

    public void changeStatus(CardStatus newStatus) {
        this.status = newStatus;
    }

    public Long getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    /** Goes up on every change to the card, including each approved purchase and reversal. */
    public long getVersion() {
        return version;
    }

    public String getHolderName() {
        return holderName;
    }

    public String getLast4() {
        return last4;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public BigDecimal getAvailableCredit() {
        return availableCredit;
    }

    public CardStatus getStatus() {
        return status;
    }

    public long getRewardPoints() {
        return rewardPoints;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
