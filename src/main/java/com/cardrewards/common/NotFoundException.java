package com.cardrewards.common;

public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }

    public static NotFoundException card(Long id) {
        return new NotFoundException("Card " + id + " was not found");
    }

    public static NotFoundException transaction(Long id) {
        return new NotFoundException("Transaction " + id + " was not found");
    }
}
