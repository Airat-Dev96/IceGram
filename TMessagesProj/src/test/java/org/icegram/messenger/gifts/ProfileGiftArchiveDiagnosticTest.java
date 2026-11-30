package org.icegram.messenger.gifts;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ProfileGiftArchiveDiagnosticTest {
    @Test
    public void everyNonMarkingDecisionHasStableCode() {
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.OPTION_OFF,
                decide(false, false, false, true, true, true, true, false));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.AGE_BLOCKED,
                decide(true, true, false, true, true, true, true, false));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.CACHED_RESPONSE,
                decide(true, false, true, true, true, true, true, false));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.ERROR,
                decide(true, false, false, false, true, true, true, false));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.TAB_NOT_LOADED,
                decide(true, false, false, true, false, true, true, false));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.INCOMPLETE_PAGINATION,
                decide(true, false, false, true, true, false, true, true));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.NOT_VISITED_BEFORE,
                decide(true, false, false, true, true, true, false, false));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.NO_DIFF,
                decide(true, false, false, true, true, true, true, false));
        assertNull(decide(true, false, false, true, true, true, true, true));
    }

    @Test
    public void diagnosticCodesRoundTripAndUnknownCacheIsExplicit() {
        for (ProfileGiftArchiveDiagnostic.Reason reason : ProfileGiftArchiveDiagnostic.Reason.values()) {
            assertEquals(reason, ProfileGiftArchiveDiagnostic.Reason.fromCode(reason.code));
        }
        assertEquals(ProfileGiftArchiveDiagnostic.Source.TAB_LIST,
                ProfileGiftArchiveDiagnostic.Source.fromCode("TAB_LIST"));
        assertEquals(ProfileGiftArchiveDiagnostic.Cache.UNKNOWN,
                ProfileGiftArchiveDiagnostic.Cache.fromCode("UNKNOWN"));
    }

    @Test
    public void cachedAndFailedSnapshotsNeverBecomeMissingDecisions() {
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.CACHED_RESPONSE,
                decide(true, false, true, true, true, true, true, true));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.ERROR,
                decide(true, false, false, false, true, true, true, true));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.INCOMPLETE_PAGINATION,
                decide(true, false, false, true, true, false, true, true));
    }

    @Test
    public void emptyFreshUserFullCanBeHandledWithoutTreatingErrorsAsEmpty() {
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.INCOMPLETE_PAGINATION,
                decide(true, false, false, true, true, false, true, true));
        assertEquals(ProfileGiftArchiveDiagnostic.Reason.ERROR,
                decide(true, false, false, false, true, true, true, true));
    }

    private static ProfileGiftArchiveDiagnostic.Reason decide(boolean enabled, boolean ageBlocked,
            boolean cached, boolean success, boolean tabLoaded, boolean complete,
            boolean visited, boolean differs) {
        return ProfileGiftArchiveDiagnostic.decision(enabled, ageBlocked, cached, success,
                tabLoaded, complete, visited, differs);
    }
}
