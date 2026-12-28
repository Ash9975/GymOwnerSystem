package com.gym.backend.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Rupee amounts come out of PostgreSQL as {@code numeric} with four decimal
 * places ({@code 2500.0000}), and printing that to a member reads like a
 * database leak. These two helpers keep the wire value precise while making
 * anything a human reads look like money.
 */
public final class Money {

    private Money() {
    }

    /**
     * Whole-rupee display, dropping the pointless trailing zeros a member
     * never asked to see: {@code 2500.0000 -> "2500"},
     * {@code 2500.50 -> "2500.50"}.
     */
    public static String display(BigDecimal amount) {
        if (amount == null) {
            return "0";
        }
        BigDecimal stripped = amount.stripTrailingZeros();
        // A scale below zero means something like 2.5E+3 — keep it plain.
        return stripped.scale() <= 0
                ? stripped.toBigInteger().toString()
                : stripped.toPlainString();
    }

    /**
     * The value stored in a response body: two decimal places, never
     * scientific notation, safe for the frontend's {@code Number()} parse.
     */
    public static BigDecimal normalize(BigDecimal amount) {
        if (amount == null) {
            return BigDecimal.ZERO.setScale(2);
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
