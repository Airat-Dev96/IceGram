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
        if (!enabled || !userProfile || !fullProfileKnown || !giftsVisible || restricted
                || birthYear < 1900 || birthMonth < 1 || birthDay < 1 || today == null) {
            return false;
        }
        try {
            LocalDate birthday = LocalDate.of(birthYear, birthMonth, birthDay);
            int age = Period.between(birthday, today).getYears();
            return !birthday.isAfter(today) && age >= 18 && age <= 120;
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
