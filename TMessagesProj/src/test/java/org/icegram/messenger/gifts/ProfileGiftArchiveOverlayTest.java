package org.icegram.messenger.gifts;

import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ProfileGiftArchiveOverlayTest {
    private ProfileGiftArchiveReconciler.Entry entry(String key, boolean missing) {
        return new ProfileGiftArchiveReconciler.Entry(key, "Gift", "", false, 1, missing ? 2 : 0);
    }

    @Test
    public void partialTraversalAndDisabledOptionNeverAppendTiles() {
        List<ProfileGiftArchiveReconciler.Entry> rows = List.of(entry("a", true));
        assertTrue(ProfileGiftArchiveOverlay.select(true, false, rows, Set.of()).isEmpty());
        assertTrue(ProfileGiftArchiveOverlay.select(false, true, rows, Set.of()).isEmpty());
    }

    @Test
    public void completeTraversalAppendsOnlyMissingNonduplicateRows() {
        List<ProfileGiftArchiveReconciler.Entry> rows = List.of(
                entry("a", true), entry("b", false), entry("c", true), entry("c", true));
        List<ProfileGiftArchiveReconciler.Entry> result = ProfileGiftArchiveOverlay.select(true, true, rows, Set.of("a"));
        assertEquals(1, result.size());
        assertEquals("c", result.get(0).giftKey);
    }

    @Test
    public void emptyServerAndReturningGiftCannotCauseDuplicates() {
        List<ProfileGiftArchiveReconciler.Entry> rows = List.of(entry("a", true));
        assertEquals(1, ProfileGiftArchiveOverlay.select(true, true, rows, Set.of()).size());
        assertTrue(ProfileGiftArchiveOverlay.select(true, true, rows, Set.of("a")).isEmpty());
    }
}
