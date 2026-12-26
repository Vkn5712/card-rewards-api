package com.cardrewards.transaction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.Nationalized;

@Entity
@Table(name = "card_transactions")
public class CardTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "card_id", nullable = false)
    private Long cardId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Nationalized
    @Column(name = "merchant_name", nullable = false, length = 100)
    private String merchantName;

    @Enumerated(EnumType.STRING)
    @Column(name = "merchant_category", nullable = false, length = 20)
    private MerchantCategory merchantCategory;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "decline_reason", length = 40)
    private DeclineReason declineReason;

    @Column(name = "points_earned", nullable = false)
    private long pointsEarned;

    @Column(name = "idempotency_key", length = 64)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    protected CardTransaction() {
        // for JPA
    }

    private CardTransaction(Long cardId, BigDecimal amount, String merchantName, MerchantCategory category,
                            TransactionStatus status, DeclineReason declineReason, long pointsEarned,
                            String idempotencyKey, Instant createdAt) {
        this.cardId = cardId;
        this.amount = amount;
        this.merchantName = merchantName;
        this.merchantCategory = category;
        this.status = status;
        this.declineReason = declineReason;
        this.pointsEarned = pointsEarned;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
    }

    public static CardTransaction approved(Long cardId, BigDecimal amount, String merchantName,
                                           MerchantCategory category, long pointsEarned,
                                           String idempotencyKey, Instant createdAt) {
        return new CardTransaction(cardId, amount, merchantName, category, TransactionStatus.APPROVED,
                null, pointsEarned, idempotencyKey, createdAt);
    }

    public static CardTransaction declined(Long cardId, BigDecimal amount, String merchantName,
                                           MerchantCategory category, DeclineReason reason,
                                           String idempotencyKey, Instant createdAt) {
        return new CardTransaction(cardId, amount, merchantName, category, TransactionStatus.DECLINED,
                reason, 0, idempotencyKey, createdAt);
    }

    public void markReversed(Instant at) {
        if (status != TransactionStatus.APPROVED) {
            throw new IllegalStateException("Only an approved transaction can be reversed; this one is " + status);
        }
        this.status = TransactionStatus.REVERSED;
        this.reversedAt = at;
    }

    /** True when a retried request with the same idempotency key describes the same purchase. */
    public boolean matches(BigDecimal otherAmount, String otherMerchant, MerchantCategory otherCategory) {
        return amount.compareTo(otherAmount) == 0
                && merchantName.equals(otherMerchant)
                && merchantCategory == otherCategory;
    }

    public Long getId() {
        return id;
    }

    public Long getCardId() {
        return cardId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getMerchantName() {
        return merchantName;
    }

    public MerchantCategory getMerchantCategory() {
        return merchantCategory;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public DeclineReason getDeclineReason() {
        return declineReason;
    }

    public long getPointsEarned() {
        return pointsEarned;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReversedAt() {
        return reversedAt;
    }
}
