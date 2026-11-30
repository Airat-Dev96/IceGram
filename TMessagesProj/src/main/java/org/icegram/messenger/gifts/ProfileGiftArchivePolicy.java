/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger.gifts;

import java.time.LocalDate;
import java.time.Period;

public final class ProfileGiftArchivePolicy {
    private ProfileGiftArchivePolicy() {
    }

    public static boolean shouldArchiveGift(boolean visibleInProfile, boolean refunded) {
        return visibleInProfile && !refunded;
    }

    public static boolean isEligible(
            boolean enabled,
            boolean userProfile,
            boolean fullProfileKnown,
            int birthYear,
            int birthMonth,
            int birthDay,
            boolean giftsVisible,
            boolean restricted,
            LocalDate today
    ) {
        return enabled && userProfile && giftsVisible && !restricted
                && !isKnownMinor(birthYear, birthMonth, birthDay, today);
    }

    public static boolean isFinalGiftPage(int responseCount, int pageLimit, String nextOffset) {
        return responseCount < pageLimit || nextOffset == null || nextOffset.isEmpty();
    }

    public static boolean canMarkEmptyFromUserFull(boolean enabled, boolean ageBlocked,
            boolean foreignProfile, boolean requestSucceeded, boolean cached, boolean emptyList,
            boolean staleCache, boolean hasVisibleArchive, long collectedAtSeconds, long nowSeconds) {
        return enabled && !ageBlocked && foreignProfile && requestSucceeded && !cached
                && emptyList && !staleCache && collectedAtSeconds > 0
                && nowSeconds >= collectedAtSeconds && nowSeconds - collectedAtSeconds <= 300
                && hasVisibleArchive;
    }

    public static boolean isProfileUnavailableError(String error) {
        return "USER_PRIVACY_RESTRICTED".equals(error) || "USER_NOT_ACCESSIBLE".equals(error);
    }

    public static boolean isKnownMinor(int birthYear, int birthMonth, int birthDay, LocalDate today) {
        if (birthYear <= 0 || today == null) return false;
        try {
            LocalDate birthday = LocalDate.of(birthYear, birthMonth, birthDay);
            return !birthday.isAfter(today) && Period.between(birthday, today).getYears() < 18;
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
