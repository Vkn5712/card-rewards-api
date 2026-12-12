package com.cardrewards.rewards;

import static org.assertj.core.api.Assertions.assertThat;

import com.cardrewards.transaction.MerchantCategory;
import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RewardCalculatorTest {

    private final RewardCalculator calculator = new RewardCalculator();

    @ParameterizedTest(name = "Rs {0} at {1} earns {2} points")
    @CsvSource({
            "2450.00, TRAVEL,   72",   // 24 full hundreds x 3
            "2450.00, DINING,   48",   // 24 x 2
            "2450.00, SHOPPING, 24",   // 24 x 1
            "99.99,   TRAVEL,    0",   // below Rs 100 earns nothing
            "100.00,  GROCERY,   2",
            "199.99,  OTHER,     1"    // partial hundreds round down
    })
    void pointsAreFullHundredsTimesCategoryMultiplier(String amount, MerchantCategory category, long expected) {
        assertThat(calculator.pointsFor(new BigDecimal(amount), category)).isEqualTo(expected);
    }
}
