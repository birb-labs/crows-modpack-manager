package com.birblabs.crows.account;

import java.util.List;
import java.util.Map;

public record Account(
        String id,
        String username,
        String email,
        Role role,
        boolean totp,
        int recoveryCodesLeft,
        long passwordChangedAt,
        List<Passkey> passkeys,
        Profile profile,
        Map<String, Visibility> visibility,
        int pendingRequests,
        String avatarVersion,
        Kdf.Params kdf,
        boolean mfaRequired) {
    public record Passkey(String id, String name, long createdAt, Long lastUsedAt) {}

    /** The server answers this account almost nothing until it sets up two-step verification. */
    public boolean mustEnroll() {
        return mfaRequired && !totp && passkeys.isEmpty();
    }

    public Visibility visibilityOf(ProfileField field) {
        return visibility.getOrDefault(field.key(), Visibility.ME);
    }
}
