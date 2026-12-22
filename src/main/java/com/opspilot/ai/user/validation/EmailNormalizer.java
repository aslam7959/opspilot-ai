package com.opspilot.ai.user.validation;

import java.util.Locale;

public final class EmailNormalizer {

    private EmailNormalizer() {
        // Utility class
    }

    public static String normalizeAndValidate(String email) {

        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException(
                    "User email cannot be blank"
            );
        }

        String normalizedEmail =
                email.trim().toLowerCase(Locale.ROOT);

        if (normalizedEmail.length() > 254) {
            throw new IllegalArgumentException(
                    "Email cannot exceed 254 characters"
            );
        }

        int atIndex = normalizedEmail.indexOf('@');

        if (atIndex != normalizedEmail.lastIndexOf('@')) {
            throw new IllegalArgumentException(
                    "Invalid email address"
            );
        }

        if (atIndex <= 0 ||
                atIndex == normalizedEmail.length() - 1) {
            throw new IllegalArgumentException(
                    "Invalid email address"
            );
        }

        if (normalizedEmail.chars().anyMatch(
                c -> Character.isWhitespace(c)
                        || Character.isSpaceChar(c)
                        || Character.isISOControl(c)
        )) {
            throw new IllegalArgumentException(
                    "Email cannot contain whitespace"
            );
        }

        return normalizedEmail;
    }
}