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
    public void knownMinorsAndExplicitRestrictionsAreDenied() {
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 2010, 1, 1,
                true, false, today));
        assertTrue(ProfileGiftArchivePolicy.isEligible(true, true, true, 0, 0, 0,
                true, false, today));
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 1990, 1, 1,
                false, false, today));
        assertFalse(ProfileGiftArchivePolicy.isEligible(true, true, true, 1990, 1, 1,
                true, true, today));
    }

    @Test
    public void disabledOptInIsDeniedButIncompleteProfileIsAllowed() {
        assertFalse(ProfileGiftArchivePolicy.isEligible(false, true, true, 1990, 1, 1,
                true, false, today));
        assertTrue(ProfileGiftArchivePolicy.isEligible(true, true, false, 0, 0, 0,
                true, false, today));
    }

    @Test
    public void unknownPartialAndInvalidBirthdaysDoNotPretendToProveMinorAge() {
        assertFalse(ProfileGiftArchivePolicy.isKnownMinor(0, 1, 1, today));
        assertFalse(ProfileGiftArchivePolicy.isKnownMinor(2000, 2, 31, today));
        assertFalse(ProfileGiftArchivePolicy.isKnownMinor(2030, 1, 1, today));
        assertFalse(ProfileGiftArchivePolicy.isKnownMinor(1900, 1, 1, today));
        assertTrue(ProfileGiftArchivePolicy.isEligible(true, true, false, 0, 0, 0, true, false, today));
    }

    @Test
    public void eighteenthBirthdayIsTheExactBoundary() {
        assertTrue(ProfileGiftArchivePolicy.isKnownMinor(2008, 11, 30, today));
        assertFalse(ProfileGiftArchivePolicy.isKnownMinor(2008, 11, 29, today));
        assertFalse(ProfileGiftArchivePolicy.isKnownMinor(2008, 11, 28, today));
    }

    @Test
    public void giftPaginationEndsOnShortPageOrEmptyOffsetIncludingSinglePage() {
        assertTrue(ProfileGiftArchivePolicy.isFinalGiftPage(1, 15, null));
        assertTrue(ProfileGiftArchivePolicy.isFinalGiftPage(15, 15, ""));
        assertFalse(ProfileGiftArchivePolicy.isFinalGiftPage(15, 15, "next"));
        assertFalse(ProfileGiftArchivePolicy.isFinalGiftPage(30, 30, "next"));
    }

    @Test
    public void onlyFreshSuccessfulEmptyForeignUserFullCanMarkVisibleArchiveMissing() {
        assertTrue(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, true,
                true, false, true, false, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(false, false, true,
                true, false, true, false, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, true, true,
                true, false, true, false, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, false,
                true, false, true, false, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, true,
                false, false, true, false, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, true,
                true, true, true, false, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, true,
                true, false, false, false, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, true,
                true, false, true, true, true, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, true,
                true, false, true, false, false, 1000, 1300));
        assertFalse(ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(true, false, true,
                true, false, true, false, true, 1000, 1301));
    }

    @Test
    public void onlyExplicitUnavailableErrorsConfirmProfileAbsence() {
        assertTrue(ProfileGiftArchivePolicy.isProfileUnavailableError("USER_PRIVACY_RESTRICTED"));
        assertTrue(ProfileGiftArchivePolicy.isProfileUnavailableError("USER_NOT_ACCESSIBLE"));
        assertFalse(ProfileGiftArchivePolicy.isProfileUnavailableError("TIMEOUT"));
        assertFalse(ProfileGiftArchivePolicy.isProfileUnavailableError("FLOOD_WAIT_30"));
        assertFalse(ProfileGiftArchivePolicy.isProfileUnavailableError("INTERNAL_SERVER_ERROR"));
        assertFalse(ProfileGiftArchivePolicy.isProfileUnavailableError(null));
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
