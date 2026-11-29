package org.icegram.messenger;

public final class SmartMediaPolicy {
    public static final long DAY_MS = 24L * 60 * 60 * 1000;
    public static final long OPEN_THROTTLE_MS = 5L * 60 * 1000;

    private SmartMediaPolicy() {
    }

    public static boolean validDays(int days) {
        return days == 7 || days == 14 || days == 30 || days == 60;
    }

    public static boolean shouldRecord(long previous, long now) {
        return now > 0 && (previous <= 0 || now < previous || now - previous >= OPEN_THROTTLE_MS);
    }

    public static boolean protectedMessage(boolean outgoing, int sendState, boolean mentioned,
                                           boolean reply, boolean voice) {
        return outgoing || sendState != 0 || mentioned || reply || voice;
    }

    public static boolean shouldRestrict(boolean enabled, long now, long startedAt, long openedAt,
                                         int days, boolean protectedDialog) {
        if (!enabled || protectedDialog || !validDays(days) || now <= 0 || startedAt <= 0
                || openedAt <= 0 || now < startedAt || now < openedAt) {
            return false;
        }
        long threshold = days * DAY_MS;
        return now - startedAt >= threshold && now - openedAt > threshold;
    }
}
