package com.tbl.lubricator.service;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;

/** Length matters more than symbols: 10+ characters, letters and digits, nothing guessable. BCrypt reads at most 72 bytes. */
public final class PasswordPolicy {
    private PasswordPolicy() {}

    private static final Set<String> GUESSABLE = Set.of(
            "password", "passw0rd", "qwerty", "letmein", "welcome", "admin", "changeme", "iloveyou",
            "railway", "lubricator", "indian", "123456", "abcdef", "monitor", "tbl");

    /** Returns the reason a password is not acceptable, or empty if it is fine. */
    public static Optional<String> violation(String pw, String username) {
        if (pw == null || pw.length() < 10) return Optional.of("Password must have at least 10 characters");
        if (pw.getBytes(StandardCharsets.UTF_8).length > 72) return Optional.of("Password is too long (72 bytes at most)");
        boolean letter = pw.chars().anyMatch(Character::isLetter);
        boolean digit = pw.chars().anyMatch(Character::isDigit);
        if (!letter || !digit) return Optional.of("Password must contain both letters and numbers");
        String low = pw.toLowerCase();
        if (username != null && username.length() >= 3 && low.contains(username.toLowerCase())) {
            return Optional.of("Password must not contain the username");
        }
        if (pw.length() < 16) {
            for (String g : GUESSABLE) {
                if (low.contains(g)) return Optional.of("Password is too easy to guess");
            }
        }
        return Optional.empty();
    }
}
