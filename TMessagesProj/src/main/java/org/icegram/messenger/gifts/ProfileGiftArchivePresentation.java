package org.icegram.messenger.gifts;

public final class ProfileGiftArchivePresentation {
    private ProfileGiftArchivePresentation() {
    }

    public static String price(long stars) {
        return stars < 0 ? "" : stars + " ⭐";
    }

    public static String title(ProfileGiftArchiveReconciler.Entry entry, String fallback) {
        String title = entry.title.isEmpty() ? fallback : entry.title;
        return "unique".equals(entry.details.type) && entry.details.number > 0
                ? title + " #" + entry.details.number : title;
    }

    public static String caption(ProfileGiftArchiveReconciler.Entry entry, String fallback) {
        String title = title(entry, fallback);
        String price = price(entry.details.stars);
        return price.isEmpty() || "unique".equals(entry.details.type) ? title : title + " · " + price;
    }

    public static boolean senderCanOpen(ProfileGiftArchiveReconciler.Entry entry) {
        return !entry.senderHidden && entry.senderId != 0;
    }

    public static String sender(ProfileGiftArchiveReconciler.Entry entry, String unknown, String hidden) {
        if (entry.senderHidden) return hidden;
        if (entry.senderId == 0) return unknown;
        if (!entry.details.senderUsername.isEmpty()) return "@" + entry.details.senderUsername;
        return entry.details.senderName.isEmpty() ? unknown : entry.details.senderName;
    }
}
