package org.icegram.messenger.gifts;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class ProfileGiftArchiveIdentity {
    private ProfileGiftArchiveIdentity() {
    }

    public static String key(long owner, long savedId, int messageId, boolean unique, long giftId,
            int date, long sender, boolean hidden) {
        if (savedId > 0) return "saved:" + savedId;
        if (messageId > 0) return "message:" + messageId;
        if (unique && giftId > 0) return "unique:" + giftId;
        return fallback(owner, giftId, date, sender, hidden);
    }

    public static String fallback(long owner, long giftId, int date, long sender, boolean hidden) {
        if (giftId == 0) return "";
        String identity = owner + ":" + date + ":" + giftId + ":" + (hidden ? 0 : sender) + ":" + hidden;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(identity.getBytes(StandardCharsets.UTF_8));
            StringBuilder key = new StringBuilder("ordinary:");
            for (byte value : hash) {
                key.append(Character.forDigit((value >>> 4) & 15, 16));
                key.append(Character.forDigit(value & 15, 16));
            }
            return key.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
