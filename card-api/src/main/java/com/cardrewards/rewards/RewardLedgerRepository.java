package com.cardrewards.rewards;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RewardLedgerRepository extends JpaRepository<RewardLedgerEntry, Long> {

    Page<RewardLedgerEntry> findByCardId(Long cardId, Pageable pageable);
}
