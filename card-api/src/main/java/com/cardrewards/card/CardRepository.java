package com.cardrewards.card;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardRepository extends JpaRepository<Card, Long> {

    Page<Card> findByOwnerId(String ownerId, Pageable pageable);

    boolean existsByIdAndOwnerId(Long id, String ownerId);

    /**
     * SELECT ... FOR UPDATE. Anything that changes a card's credit or points takes this row lock first,
     * so two parallel authorizations on one card run one after the other and can never overspend.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Card c where c.id = :id")
    Optional<Card> findByIdForUpdate(@Param("id") Long id);
}
