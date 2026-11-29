package org.icegram.messenger.gifts;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProfileGiftArchiveReconcilerTest {
    private static final long NOW = 1_800_000_000L;

    @Test
    public void firstVisitCreatesBaselineWithoutMarkingAnythingMissing() {
        ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                Collections.emptyMap(), false, List.of(entry("a", false)), true, true, NOW, 0);

        assertTrue(result.baselineComplete);
        assertFalse(result.entries.get("a").isMissing());
    }

    @Test
    public void incompleteTraversalAndNetworkFailureNeverMarkUnseenRowsMissing() {
        Map<String, ProfileGiftArchiveReconciler.Entry> existing = map(entry("a", false), entry("b", false));
        ProfileGiftArchiveReconciler.Result partial = ProfileGiftArchiveReconciler.reconcile(
                existing, true, List.of(entry("a", false)), true, false, NOW, 0);
        assertFalse(partial.entries.get("b").isMissing());

        ProfileGiftArchiveReconciler.Result failed = ProfileGiftArchiveReconciler.reconcile(
                existing, true, Collections.emptyList(), false, true, NOW, 0);
        assertFalse(failed.entries.get("a").isMissing());
        assertFalse(failed.entries.get("b").isMissing());
    }

    @Test
    public void fullTraversalAndEmptyResponseCanMarkRemovedGiftsMissing() {
        Map<String, ProfileGiftArchiveReconciler.Entry> existing = map(entry("a", false), entry("b", false));
        ProfileGiftArchiveReconciler.Result partial = ProfileGiftArchiveReconciler.reconcile(
                existing, true, List.of(entry("a", false)), true, true, NOW, 0);
        assertTrue(partial.entries.get("b").isMissing());

        ProfileGiftArchiveReconciler.Result empty = ProfileGiftArchiveReconciler.reconcile(
                existing, true, Collections.emptyList(), true, true, NOW, 0);
        assertTrue(empty.entries.get("a").isMissing());
        assertTrue(empty.entries.get("b").isMissing());
    }

    @Test
    public void giftReturningToListClearsMissingState() {
        Map<String, ProfileGiftArchiveReconciler.Entry> existing = map(
                new ProfileGiftArchiveReconciler.Entry("a", "Gift", "", false, NOW - 20, NOW - 10));
        ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                existing, true, List.of(entry("a", false)), true, false, NOW, 0);

        assertFalse(result.entries.get("a").isMissing());
        assertEquals(0, result.entries.get("a").missingAt);
    }

    @Test
    public void senderHiddenFlagIsPreservedAndRetentionRemovesOldMissingRows() {
        Map<String, ProfileGiftArchiveReconciler.Entry> existing = map(entry("a", true));
        ProfileGiftArchiveReconciler.Result archived = ProfileGiftArchiveReconciler.reconcile(
                existing, true, Collections.emptyList(), true, true, NOW, 0);
        assertTrue(archived.entries.get("a").senderHidden);

        ProfileGiftArchiveReconciler.Result expired = ProfileGiftArchiveReconciler.reconcile(
                archived.entries, true, Collections.emptyList(), true, true,
                NOW + 31L * 24L * 60L * 60L, 30);
        assertTrue(expired.entries.isEmpty());
    }

    @Test
    public void completeScanAfterPartialBaselineMarksUnseenMissing() {
        Map<String, ProfileGiftArchiveReconciler.Entry> existing = map(entry("a", true));
        ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                existing, false, Collections.emptyList(), true, true, NOW, 0);
        assertTrue(result.entries.get("a").isMissing());
    }

    @Test
    public void hiddenSenderCannotBeUnhiddenByLaterObservation() {
        Map<String, ProfileGiftArchiveReconciler.Entry> existing = map(entry("a", true));
        ProfileGiftArchiveReconciler.Entry shown = new ProfileGiftArchiveReconciler.Entry(
                "a", "Title", "", false, 0, 0, 123, 456, "", 0);
        ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                existing, false, List.of(shown), true, true, NOW, 0);
        assertTrue(result.entries.get("a").senderHidden);
        assertEquals(0, result.entries.get("a").senderId);
        assertEquals(123, result.entries.get("a").giftDate);
        assertEquals(NOW, result.entries.get("a").lastSeenAt);
        assertEquals("Title", result.entries.get("a").title);
    }

    @Test
    public void duplicateOrUnkeyedSnapshotCannotMarkMissing() {
        Map<String, ProfileGiftArchiveReconciler.Entry> existing = map(entry("a", true));
        for (List<ProfileGiftArchiveReconciler.Entry> rows : List.of(
                List.of(entry("b", true), entry("b", true)), List.of(entry("", true)))) {
            ProfileGiftArchiveReconciler.Result result = ProfileGiftArchiveReconciler.reconcile(
                    existing, true, rows, true, true, NOW, 0);
            assertFalse(result.entries.get("a").isMissing());
        }
    }

    private static ProfileGiftArchiveReconciler.Entry entry(String key, boolean senderHidden) {
        return new ProfileGiftArchiveReconciler.Entry(key, "Gift", "", senderHidden, NOW, 0);
    }

    private static Map<String, ProfileGiftArchiveReconciler.Entry> map(ProfileGiftArchiveReconciler.Entry... entries) {
        HashMap<String, ProfileGiftArchiveReconciler.Entry> result = new HashMap<>();
        for (ProfileGiftArchiveReconciler.Entry entry : entries) result.put(entry.giftKey, entry);
        return result;
    }
}
