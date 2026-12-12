package com.cardrewards.rewards;

import com.cardrewards.transaction.MerchantCategory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * 1 base point per full Rs 100 spent, times the merchant category's multiplier
 * (travel 3x, dining and grocery 2x, everything else 1x). Partial hundreds earn nothing.
 */
@Component
public class RewardCalculator {

    private static final BigDecimal SPEND_PER_POINT = BigDecimal.valueOf(100);

    public long pointsFor(BigDecimal amount, MerchantCategory category) {
        long basePoints = amount.divide(SPEND_PER_POINT, 0, RoundingMode.DOWN).longValueExact();
        return basePoints * category.pointsMultiplier();
    }
}
