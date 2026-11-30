package org.icegram.messenger.gifts;

public final class ProfileGiftArchiveDetails {
    public String type = "";
    public long giftId = 0;
    public int number = 0;
    public long savedId = 0;
    public int messageId = 0;
    public String fallbackKey = "";
    public long stars = -1;
    public long convertStars = -1;
    public boolean canUpgrade = false;
    public long upgradeStars = -1;
    public boolean limited = false;
    public int availabilityRemains = -1;
    public int availabilityTotal = -1;
    public int availabilityIssued = -1;
    public long previewDocumentId = 0;
    public String previewCacheKey = "";
    public String senderName = "";
    public String senderUsername = "";
    public String text = "";
    public byte[] entities = new byte[0];
    public byte[] snapshot = new byte[0];
    public byte[] savedGiftTl = new byte[0];
    public int savedGiftVersion = 0;

    public ProfileGiftArchiveDetails forSender(boolean hidden) {
        ProfileGiftArchiveDetails copy = new ProfileGiftArchiveDetails();
        copy.type = type;
        copy.giftId = giftId;
        copy.number = number;
        copy.savedId = savedId;
        copy.messageId = messageId;
        copy.fallbackKey = fallbackKey;
        copy.stars = stars;
        copy.convertStars = convertStars;
        copy.canUpgrade = canUpgrade;
        copy.upgradeStars = upgradeStars;
        copy.limited = limited;
        copy.availabilityRemains = availabilityRemains;
        copy.availabilityTotal = availabilityTotal;
        copy.availabilityIssued = availabilityIssued;
        copy.previewDocumentId = previewDocumentId;
        copy.previewCacheKey = previewCacheKey;
        copy.senderName = hidden ? "" : senderName;
        copy.senderUsername = hidden ? "" : senderUsername;
        copy.text = text;
        copy.entities = entities.clone();
        copy.snapshot = snapshot.clone();
        copy.savedGiftTl = savedGiftTl.clone();
        copy.savedGiftVersion = savedGiftVersion;
        return copy;
    }

    public boolean sameGift(ProfileGiftArchiveDetails other) {
        if ("unique".equals(type) && "unique".equals(other.type) && giftId > 0) return giftId == other.giftId;
        if (savedId > 0 && other.savedId > 0) return savedId == other.savedId;
        if (messageId > 0 && other.messageId > 0) return messageId == other.messageId;
        return !fallbackKey.isEmpty() && fallbackKey.equals(other.fallbackKey);
    }
}
