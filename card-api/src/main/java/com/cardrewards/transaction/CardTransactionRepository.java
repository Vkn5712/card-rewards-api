package com.cardrewards.transaction;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardTransactionRepository
        extends JpaRepository<CardTransaction, Long>, JpaSpecificationExecutor<CardTransaction> {

    /** Locks the transaction row so two simultaneous reversal requests cannot both refund it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from CardTransaction t where t.id = :id")
    Optional<CardTransaction> findByIdForUpdate(@Param("id") Long id);

    Optional<CardTransaction> findByCardIdAndIdempotencyKey(Long cardId, String idempotencyKey);

    /** Velocity rule: authorization attempts (approved or declined) on a card since a point in time. */
    long countByCardIdAndCreatedAtAfter(Long cardId, Instant since);

    /** Spending summary: approved purchases in [from, to), added up per merchant category. */
    @Query("""
            select t.merchantCategory as category, sum(t.amount) as total, count(t) as purchases
            from CardTransaction t
            where t.cardId = :cardId and t.status = com.cardrewards.transaction.TransactionStatus.APPROVED
              and t.createdAt >= :from and t.createdAt < :to
            group by t.merchantCategory""")
    List<CategoryTotal> sumApprovedByCategory(@Param("cardId") Long cardId, @Param("from") Instant from,
                                              @Param("to") Instant to);

    interface CategoryTotal {
        MerchantCategory getCategory();

        BigDecimal getTotal();

        long getPurchases();
    }

    /** Amount rule: the card's most recent approved purchases. */
    List<CardTransaction> findTop20ByCardIdAndStatusOrderByCreatedAtDesc(Long cardId, TransactionStatus status);
}
