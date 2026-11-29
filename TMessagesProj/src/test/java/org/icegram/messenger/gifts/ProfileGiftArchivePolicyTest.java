package org.icegram.messenger.gifts;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ProfileGiftArchivePolicyTest {
    private final LocalDate today = LocalDate.of(2026, 11, 29);

    @Test
    public void openKnownAdultProfileCanBeArchived() {
        assertTrue(ProfileGiftArchivePolicy.isEligible(true, true, true, 1990, 1, 1,
                true, false, today));
    }

    @Test
    public void minorsUnknownAgeAndHiddenProfilesAreDenied() {
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 2010, 1, 1,
                true, false, today));
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 0, 0, 0,
                true, false, today));
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 1990, 1, 1,
                false, false, today));
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 1990, 1, 1,
                true, true, today));
    }

    @Test
    public void disabledOptInAndIncompleteProfileAreDenied() {
        assertFalse(ProfileGiftArchivePolicy.isEligible(false, true, true, 1990, 1, 1,
                true, false, today));
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, false, 1990, 1, 1,
                true, false, today));
    }

    @Test
    public void giftsHiddenByOwnerAreNotArchivedAndNoRevealIsImplied() {
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 1990, 1, 1,
                false, false, today));
        assertTrue(ProfileGiftArchivePolicy.shouldArchiveGift(true, false));
        assertFalse(ProfileGiftArchivePolicy.shouldArchiveGift(false, false));
        assertFalse(ProfileGiftArchivePolicy.shouldArchiveGift(true, true));
    }
}
