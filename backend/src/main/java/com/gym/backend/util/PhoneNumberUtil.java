package com.gym.backend.util;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Indian mobile numbers, normalised to E.164 ({@code +91XXXXXXXXXX}).
 *
 * <p>The members table holds whatever each entry path produced: the QR form
 * now stores E.164, but rows written before that started (and anything typed
 * by the owner) are bare 10 digits. {@link #lookupVariants} is what lets a
 * duplicate scan find those older rows instead of tripping the
 * {@code (phone_number, gym_id)} unique constraint with a second member.
 *
 * <p>Rejected numbers are rejected here rather than in the bean-validation
 * annotation on the request DTO: a regex can tell "ten digits" but not "an
 * Indian mobile", and the message the visitor sees has to say which it was.
 */
public final class PhoneNumberUtil {

    /** India country code, without the plus. */
    private static final String COUNTRY_CODE = "91";

    /** An Indian mobile is 10 digits starting 6-9; 2-5 are landlines. */
    private static final String NATIONAL_PATTERN = "[6-9][0-9]{9}";

    private PhoneNumberUtil() {
    }

    /**
     * Normalise any plausible Indian mobile input to {@code +91XXXXXXXXXX}.
     *
     * <p>Accepts {@code 9876543210}, {@code +919876543210},
     * {@code 919876543210}, {@code 09876543210} and the same with spaces,
     * dashes or parentheses — people write their number in every one of those
     * ways.
     *
     * @param raw the number as submitted
     * @return E.164 with a leading plus
     * @throws IllegalArgumentException when the value is blank, not Indian, or
     *                                  not a mobile — the message is written to
     *                                  be shown to the visitor as-is
     */
    public static String toE164(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Phone number is required");
        }

        String trimmed = raw.trim();
        String digits = trimmed.replaceAll("[^0-9]", "");
        String national;

        if (trimmed.startsWith("+")) {
            // Explicit country code: +91XXXXXXXXXX (or +910XXXXXXXXX typed
            // with a trunk prefix by muscle memory).
            if (digits.startsWith(COUNTRY_CODE) && digits.length() == 12) {
                national = digits.substring(2);
            } else if (digits.startsWith("0" + COUNTRY_CODE) && digits.length() == 13) {
                national = digits.substring(3);
            } else {
                throw new IllegalArgumentException(
                        "Enter an Indian mobile number, with or without the +91 country code");
            }
        } else if (digits.length() == 10) {
            national = digits;
        } else if (digits.startsWith(COUNTRY_CODE) && digits.length() == 12) {
            national = digits.substring(2);
        } else if (digits.startsWith("0") && digits.length() == 11) {
            national = digits.substring(1);
        } else {
            throw new IllegalArgumentException("Enter a valid 10-digit Indian mobile number");
        }

        if (!national.matches(NATIONAL_PATTERN)) {
            throw new IllegalArgumentException(
                    "Indian mobile numbers are 10 digits starting with 6, 7, 8 or 9");
        }

        return "+" + COUNTRY_CODE + national;
    }

    /** True when {@link #toE164} would succeed — for pre-checks and UI hints. */
    public static boolean isValidIndianMobile(String raw) {
        try {
            toE164(raw);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Every spelling of a number that could be stored in
     * {@code members.phone_number}, for duplicate lookup.
     *
     * <p>Deliberately forgiving: given anything at all it returns at least the
     * digits as submitted, so a legacy row with an odd format can still be
     * matched rather than being silently skipped by an exact-match query.
     *
     * @param raw a stored or submitted number, in any format
     * @return the candidate strings to compare against the column, never empty
     */
    public static List<String> lookupVariants(String raw) {
        Set<String> variants = new LinkedHashSet<>();
        if (raw == null || raw.isBlank()) {
            return List.of();
        }

        variants.add(raw.trim());
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return List.copyOf(variants);
        }
        variants.add(digits);

        String national = digits;
        if (digits.startsWith(COUNTRY_CODE) && digits.length() == 12) {
            national = digits.substring(2);
        } else if (digits.startsWith("0" + COUNTRY_CODE) && digits.length() == 13) {
            national = digits.substring(3);
        } else if (digits.startsWith("0") && digits.length() == 11) {
            national = digits.substring(1);
        }

        if (national.matches(NATIONAL_PATTERN)) {
            variants.add(national);
            variants.add(COUNTRY_CODE + national);
            variants.add("+" + COUNTRY_CODE + national);
            variants.add("0" + national);
        }

        return List.copyOf(variants);
    }
}
