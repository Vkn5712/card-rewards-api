package com.cardrewards.transaction;

import jakarta.persistence.LockModeType;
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

    /** Amount rule: the card's most recent approved purchases. */
    List<CardTransaction> findTop20ByCardIdAndStatusOrderByCreatedAtDesc(Long cardId, TransactionStatus status);
}
