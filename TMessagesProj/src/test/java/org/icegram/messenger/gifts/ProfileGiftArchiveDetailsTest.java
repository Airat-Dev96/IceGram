package org.icegram.messenger.gifts;

import org.junit.Test;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;

public class ProfileGiftArchiveDetailsTest {
    private static ProfileGiftArchiveReconciler.Entry entry(String key, ProfileGiftArchiveDetails details,
            boolean hidden, long sender) {
        return new ProfileGiftArchiveReconciler.Entry(key, "Gift", "", hidden, 10, 0, 123, sender, "", 20, details);
    }

    @Test public void legacyDetailsDefaultToTextOnly() {
        ProfileGiftArchiveDetails legacy = new ProfileGiftArchiveDetails();
        assertEquals(0, legacy.savedGiftVersion);
        assertEquals(0, legacy.savedGiftTl.length);
        legacy.snapshot = new byte[]{1, 2, 3};
        ProfileGiftArchiveDetails copy = legacy.forSender(false);
        assertEquals(0, copy.savedGiftVersion);
        assertEquals(0, copy.savedGiftTl.length);
        assertEquals(3, copy.snapshot.length);
    }

    @Test public void fullTlIsDefensivelyCopiedEvenForHiddenSender() {
        ProfileGiftArchiveDetails details = new ProfileGiftArchiveDetails();
        details.savedGiftVersion = 1;
        details.savedGiftTl = new byte[]{1, 2, 3};
        details.senderUsername = "public_before";
        ProfileGiftArchiveDetails hidden = details.forSender(true);
        details.savedGiftTl[0] = 9;
        assertEquals(1, hidden.savedGiftTl[0]);
        assertEquals(1, hidden.savedGiftVersion);
        assertEquals("", hidden.senderUsername);
    }

    @Test public void freshTlUpdatesWithoutLosingHistoryAndMissingRetainsIt() {
        ProfileGiftArchiveDetails previous = new ProfileGiftArchiveDetails();
        previous.savedGiftTl = new byte[]{1}; previous.savedGiftVersion = 1;
        ProfileGiftArchiveDetails observed = new ProfileGiftArchiveDetails();
        observed.savedGiftTl = new byte[]{2, 3}; observed.savedGiftVersion = 1;
        observed.text = "new exact text";
        ProfileGiftArchiveReconciler.Result refreshed = ProfileGiftArchiveReconciler.reconcile(
                Map.of("a", entry("a", previous, false, 4)), true,
                List.of(entry("a", observed, false, 4)), true, true, 100, 0);
        ProfileGiftArchiveReconciler.Entry value = refreshed.entries.get("a");
        assertEquals(10, value.firstSeenAt); assertEquals(100, value.lastSeenAt);
        assertEquals(2, value.details.savedGiftTl[0]); assertEquals(2, value.details.savedGiftTl.length);
        assertEquals(1, value.details.savedGiftVersion); assertEquals("new exact text", value.details.text);
        ProfileGiftArchiveReconciler.Result missing = ProfileGiftArchiveReconciler.reconcile(refreshed.entries,
                true, Collections.emptyList(), true, true, 200, 0);
        value = missing.entries.get("a");
        assertEquals(200, value.missingAt); assertEquals(100, value.lastSeenAt);
        assertEquals(2, value.details.savedGiftTl[0]); assertEquals(1, value.details.savedGiftVersion);
        assertEquals("new exact text", value.details.text);
    }

    @Test public void keysAreStableAndOwnerScopedWithoutTitleNumberOrSlug() {
        String key = ProfileGiftArchiveIdentity.key(100, 0, 0, false, 8, 123, 4, false);
        assertFalse(key.isEmpty());
        assertEquals(key, ProfileGiftArchiveIdentity.key(100, 0, 0, false, 8, 123, 4, false));
        assertFalse(key.equals(ProfileGiftArchiveIdentity.key(101, 0, 0, false, 8, 123, 4, false)));
        assertFalse(key.equals(ProfileGiftArchiveIdentity.key(100, 0, 0, false, 9, 123, 4, false)));
        assertFalse(key.equals(ProfileGiftArchiveIdentity.key(100, 0, 0, false, 8, 124, 4, false)));
        assertEquals("saved:7", ProfileGiftArchiveIdentity.key(100, 7, 9, false, 8, 123, 4, false));
        assertEquals("message:9", ProfileGiftArchiveIdentity.key(100, 0, 9, false, 8, 123, 4, false));
        assertEquals("unique:8", ProfileGiftArchiveIdentity.key(100, 0, 0, true, 8, 123, 4, false));
        assertEquals(ProfileGiftArchiveIdentity.key(100, 0, 0, false, 8, 123, 4, true),
                ProfileGiftArchiveIdentity.key(100, 0, 0, false, 8, 123, 999, true));
    }

    @Test public void senderHiddenUnknownAndOpenAreDistinctAndPrivate() {
        ProfileGiftArchiveDetails details = new ProfileGiftArchiveDetails();
        details.senderName = "A Name"; details.senderUsername = "a_name";
        ProfileGiftArchiveReconciler.Entry open = entry("a", details, false, 4);
        assertEquals("@a_name", ProfileGiftArchivePresentation.sender(open, "unknown", "hidden"));
        assertTrue(ProfileGiftArchivePresentation.senderCanOpen(open));
        details.senderUsername = "";
        assertEquals("A Name", ProfileGiftArchivePresentation.sender(entry("a", details, false, 4), "unknown", "hidden"));
        ProfileGiftArchiveReconciler.Entry hidden = entry("a", details, true, 4);
        assertEquals("hidden", ProfileGiftArchivePresentation.sender(hidden, "unknown", "hidden"));
        assertEquals(0, hidden.senderId); assertEquals("", hidden.details.senderName);
        assertFalse(ProfileGiftArchivePresentation.senderCanOpen(hidden));
        ProfileGiftArchiveReconciler.Entry unknown = entry("a", details, false, 0);
        assertFalse(unknown.senderHidden);
        assertEquals("unknown", ProfileGiftArchivePresentation.sender(unknown, "unknown", "hidden"));
        assertFalse(ProfileGiftArchivePresentation.senderCanOpen(unknown));
    }

    @Test public void captionsHaveOnePriceAndNoFabricatedZeroForOldRecords() {
        ProfileGiftArchiveDetails details = new ProfileGiftArchiveDetails();
        assertEquals("Gift", ProfileGiftArchivePresentation.caption(entry("a", details, false, 0), "Fallback"));
        details.stars = 50; details.type = "ordinary";
        assertEquals("Gift · 50 ⭐", ProfileGiftArchivePresentation.caption(entry("a", details, false, 0), "Fallback"));
        assertEquals("0 ⭐", ProfileGiftArchivePresentation.price(0));
        assertEquals("", ProfileGiftArchivePresentation.price(-1));
        assertEquals("5000000000 ⭐", ProfileGiftArchivePresentation.price(5000000000L));
        details.type = "unique"; details.number = 7;
        assertEquals("Gift #7", ProfileGiftArchivePresentation.caption(entry("a", details, false, 0), "Fallback"));
    }

    @Test public void bothTypesHaveIdenticalMissingErrorPartialAndReturnRules() {
        Map<String, ProfileGiftArchiveReconciler.Entry> entries = new HashMap<>();
        for (String type : List.of("ordinary", "unique")) {
            ProfileGiftArchiveDetails details = new ProfileGiftArchiveDetails();
            details.type = type; details.text = "  Exact\n🎁 text  "; details.stars = 50;
            entries.put(type, entry(type, details, false, 4));
        }
        for (boolean successful : List.of(false, true)) {
            ProfileGiftArchiveReconciler.Result partial = ProfileGiftArchiveReconciler.reconcile(entries, true,
                    Collections.emptyList(), successful, false, 100, 0);
            for (ProfileGiftArchiveReconciler.Entry value : partial.entries.values()) assertFalse(value.isMissing());
        }
        ProfileGiftArchiveReconciler.Result missing = ProfileGiftArchiveReconciler.reconcile(entries, true,
                Collections.emptyList(), true, true, 100, 0);
        for (ProfileGiftArchiveReconciler.Entry value : missing.entries.values()) {
            assertTrue(value.isMissing()); assertEquals(100, value.missingAt);
            assertEquals("  Exact\n🎁 text  ", value.details.text); assertEquals(50, value.details.stars);
        }
        ProfileGiftArchiveReconciler.Result returned = ProfileGiftArchiveReconciler.reconcile(missing.entries, true,
                List.copyOf(entries.values()), true, true, 200, 0);
        assertEquals(2, returned.entries.size());
        for (ProfileGiftArchiveReconciler.Entry value : returned.entries.values()) {
            assertFalse(value.isMissing()); assertEquals(10, value.firstSeenAt); assertEquals(200, value.lastSeenAt);
        }
    }

    @Test public void newServerIdAliasesFallbackWithoutDuplicatesOrLosingFirstSeen() {
        ProfileGiftArchiveDetails before = new ProfileGiftArchiveDetails();
        before.type = "ordinary"; before.giftId = 8; before.fallbackKey = "ordinary:hash";
        ProfileGiftArchiveDetails after = before.forSender(false); after.savedId = 9;
        ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                Map.of(before.fallbackKey, entry(before.fallbackKey, before, false, 4)), true,
                List.of(entry("saved:9", after, false, 4)), true, true, 100, 0);
        assertEquals(1, result.entries.size()); assertEquals(10, result.entries.get("saved:9").firstSeenAt);
        assertFalse(result.entries.get("saved:9").isMissing());
        result = ProfileGiftArchiveReconciler.reconcile(result.entries, true,
                List.of(entry("saved:9", after, false, 4)), true, true, 200, 0);
        assertEquals(1, result.entries.size());
        ProfileGiftArchiveDetails other = after.forSender(false); other.savedId = 10;
        assertFalse(after.sameGift(other));
    }

    @Test public void legacyUniqueAliasPreservesRecordAndHiddenNeverBecomesOpen() {
        ProfileGiftArchiveDetails details = new ProfileGiftArchiveDetails();
        details.type = "unique"; details.giftId = 8; details.savedId = 9;
        details.senderName = "Visible later"; details.senderUsername = "later";
        ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                Map.of("unique:8", entry("unique:8", new ProfileGiftArchiveDetails(), true, 0)), true,
                List.of(entry("saved:9", details, false, 4)), true, true, 100, 0);
        assertEquals(1, result.entries.size());
        ProfileGiftArchiveReconciler.Entry value = result.entries.get("saved:9");
        assertTrue(value.senderHidden); assertEquals(0, value.senderId);
        assertEquals("", value.details.senderName); assertEquals("", value.details.senderUsername);
    }

    @Test public void sparseCacheKeepsKnownPublicNameButChangedDocumentDropsOldPreview() {
        ProfileGiftArchiveDetails before = new ProfileGiftArchiveDetails();
        before.senderName = "Known"; before.senderUsername = "known"; before.previewDocumentId = 7;
        ProfileGiftArchiveReconciler.Entry previous = new ProfileGiftArchiveReconciler.Entry("a", "Old title", "slug",
                false, 10, 0, 123, 4, "/cached/old.tgs", 20, before);
        ProfileGiftArchiveDetails after = new ProfileGiftArchiveDetails(); after.previewDocumentId = 8;
        ProfileGiftArchiveReconciler.Entry incoming = new ProfileGiftArchiveReconciler.Entry("a", "", "",
                false, 0, 0, 123, 4, "", 0, after);
        ProfileGiftArchiveReconciler.Entry value = ProfileGiftArchiveReconciler.reconcile(Map.of("a", previous), true,
                List.of(incoming), true, true, 100, 0).entries.get("a");
        assertEquals("Known", value.details.senderName); assertEquals("known", value.details.senderUsername);
        assertEquals("Old title", value.title); assertEquals("slug", value.slug); assertEquals("", value.previewPath);
    }
}
