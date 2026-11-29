package org.icegram.messenger.gifts;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ProfileGiftArchiveOverlay {
    private ProfileGiftArchiveOverlay() {
    }

    public static List<ProfileGiftArchiveReconciler.Entry> select(boolean enabled, boolean traversalComplete,
            List<ProfileGiftArchiveReconciler.Entry> archived, Set<String> serverKeys) {
        ArrayList<ProfileGiftArchiveReconciler.Entry> result = new ArrayList<>();
        if (!enabled || !traversalComplete) return result;
        HashSet<String> seen = new HashSet<>(serverKeys);
        for (ProfileGiftArchiveReconciler.Entry entry : archived) {
            if (entry.isMissing() && !entry.giftKey.isEmpty() && seen.add(entry.giftKey)) result.add(entry);
        }
        return result;
    }
}
