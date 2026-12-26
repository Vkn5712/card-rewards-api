package com.cardrewards.card;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LuhnTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "378282246310005",   // Amex test number (15 digits)
            "371449635398431",   // Amex test number
            "4111111111111111",  // Visa test number
            "5555555555554444"   // Mastercard test number
    })
    void acceptsValidTestCardNumbers(String number) {
        assertThat(Luhn.isValid(number)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"378282246310006", "4111111111111112", "1234567812345678", "", "4111-1111"})
    void rejectsNumbersFailingTheChecksum(String number) {
        assertThat(Luhn.isValid(number)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"3782 822463 10005", "3782-822463-10005"})
    void normalizeStripsSpacesAndDashes(String formatted) {
        assertThat(Luhn.normalize(formatted)).isEqualTo("378282246310005");
    }
}
