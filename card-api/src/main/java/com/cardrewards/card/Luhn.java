package com.cardrewards.card;

/** The Luhn (mod 10) checksum that every real card number satisfies. Catches most typos. */
public final class Luhn {

    private Luhn() {
    }

    /** Strips the spaces and dashes people type in card numbers. */
    public static String normalize(String cardNumber) {
        return cardNumber.replaceAll("[\\s-]", "");
    }

    public static boolean isValid(String digits) {
        if (digits == null || digits.isEmpty() || !digits.chars().allMatch(Character::isDigit)) {
            return false;
        }
        int sum = 0;
        boolean doubleIt = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }
}
