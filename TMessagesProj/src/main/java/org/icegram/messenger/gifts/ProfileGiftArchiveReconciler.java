/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger.gifts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ProfileGiftArchiveReconciler {
    private ProfileGiftArchiveReconciler() {
    }

    public static Result reconcile(Map<String, Entry> existing, boolean baselineComplete,
                                   List<Entry> observed, boolean successful, boolean completeSnapshot,
                                   long nowSeconds, int deleteAfterDays) {
        Map<String, Entry> next = new HashMap<>(existing);
        if (!successful) return new Result(next, baselineComplete);
        Set<String> seen = new HashSet<>();
        for (Entry incoming : observed) {
            if (incoming == null || incoming.giftKey.isEmpty()) {
                completeSnapshot = false;
                continue;
            }
            if (!seen.add(incoming.giftKey)) completeSnapshot = false;
            Entry previous = next.get(incoming.giftKey);
            if (previous == null) {
                Entry alias = null;
                for (Entry candidate : next.values()) {
                    if (!seen.contains(candidate.giftKey) && candidate.sameGift(incoming)) {
                        if (alias != null) { alias = null; completeSnapshot = false; break; }
                        alias = candidate;
                    }
                }
                previous = alias;
                if (previous != null) next.remove(previous.giftKey);
            }
            boolean hidden = incoming.senderHidden || previous != null && previous.senderHidden;
            ProfileGiftArchiveDetails details = incoming.details.forSender(hidden);
            if (!hidden && previous != null && incoming.senderId != 0 && incoming.senderId == previous.senderId) {
                if (details.senderName.isEmpty()) details.senderName = previous.details.senderName;
                if (details.senderUsername.isEmpty()) details.senderUsername = previous.details.senderUsername;
            }
            String title = incoming.title.isEmpty() && previous != null ? previous.title : incoming.title;
            String slug = incoming.slug.isEmpty() && previous != null ? previous.slug : incoming.slug;
            String preview = incoming.previewPath;
            if (preview.isEmpty() && previous != null
                    && details.previewDocumentId == previous.details.previewDocumentId) preview = previous.previewPath;
            next.put(incoming.giftKey, new Entry(incoming.giftKey, title, slug,
                    hidden, previous == null ? nowSeconds : previous.firstSeenAt, 0,
                    incoming.giftDate, hidden ? 0 : incoming.senderId, preview, nowSeconds, details));
        }
        if (completeSnapshot) {
            for (Map.Entry<String, Entry> row : new ArrayList<>(next.entrySet())) {
                Entry previous = row.getValue();
                if (!seen.contains(row.getKey()) && !previous.isMissing()) {
                    next.put(row.getKey(), new Entry(previous.giftKey, previous.title, previous.slug,
                            previous.senderHidden, previous.firstSeenAt, nowSeconds, previous.giftDate,
                            previous.senderId, previous.previewPath, previous.lastSeenAt, previous.details));
                }
            }
        }
        if (deleteAfterDays > 0) {
            long cutoff = nowSeconds - deleteAfterDays * 86400L;
            next.entrySet().removeIf(row -> row.getValue().lastSeenAt <= cutoff);
        }
        return new Result(next, baselineComplete || completeSnapshot);
    }

    public static final class Entry {
        public final String giftKey;
        public final String title;
        public final String slug;
        public final boolean senderHidden;
        public final long firstSeenAt;
        public final long missingAt;
        public final int giftDate;
        public final long senderId;
        public final String previewPath;
        public final long lastSeenAt;
        public final ProfileGiftArchiveDetails details;

        public Entry(String giftKey, String title, String slug, boolean senderHidden,
                     long firstSeenAt, long missingAt) {
            this(giftKey, title, slug, senderHidden, firstSeenAt, missingAt, 0, 0, "", firstSeenAt);
        }

        public Entry(String giftKey, String title, String slug, boolean senderHidden,
                     long firstSeenAt, long missingAt, int giftDate, long senderId,
                     String previewPath, long lastSeenAt) {
            this(giftKey, title, slug, senderHidden, firstSeenAt, missingAt, giftDate, senderId,
                    previewPath, lastSeenAt, new ProfileGiftArchiveDetails());
        }

        public Entry(String giftKey, String title, String slug, boolean senderHidden,
                     long firstSeenAt, long missingAt, int giftDate, long senderId,
                     String previewPath, long lastSeenAt, ProfileGiftArchiveDetails details) {
            this.giftKey = giftKey == null ? "" : giftKey;
            this.title = title == null ? "" : title;
            this.slug = slug == null ? "" : slug;
            this.senderHidden = senderHidden;
            this.firstSeenAt = firstSeenAt;
            this.missingAt = missingAt;
            this.giftDate = giftDate;
            this.senderId = this.senderHidden ? 0 : senderId;
            this.previewPath = previewPath == null ? "" : previewPath;
            this.lastSeenAt = lastSeenAt;
            this.details = details.forSender(this.senderHidden);
        }

        public boolean sameGift(Entry other) {
            return giftKey.equals(other.giftKey) || details.sameGift(other.details)
                    || "unique".equals(other.details.type) && other.details.giftId > 0
                    && giftKey.equals("unique:" + other.details.giftId);
        }

        public boolean isMissing() {
            return missingAt > 0;
        }
    }

    public static final class Result {
        public final Map<String, Entry> entries;
        public final boolean baselineComplete;
        private Result(Map<String, Entry> entries, boolean baselineComplete) {
            this.entries = Collections.unmodifiableMap(entries);
            this.baselineComplete = baselineComplete;
        }
    }
}
