import org.icegram.messenger.SmartMediaPolicy;

public final class SmartMediaPolicyTest {
    private static int checks;

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("SmartMediaPolicy assertion " + checks);
    }

    public static void main(String[] args) {
        long day = SmartMediaPolicy.DAY_MS;
        long since = 100 * day;
        for (int days : new int[]{7, 14, 30, 60}) {
            long now = since + (days + 1L) * day;
            check(SmartMediaPolicy.shouldRestrict(true, now, since, since, days, false));
            check(!SmartMediaPolicy.shouldRestrict(true, since + day, since, since - 90 * day, days, false));
            check(!SmartMediaPolicy.shouldRestrict(true, now, since, 0, days, false));
            check(!SmartMediaPolicy.shouldRestrict(false, now, since, since, days, false));
            check(!SmartMediaPolicy.shouldRestrict(true, now, since, since, days, true));
            check(!SmartMediaPolicy.shouldRestrict(true, now, since, now, days, false));
            check(!SmartMediaPolicy.shouldRestrict(true, now, now + day, since, days, false));
            check(!SmartMediaPolicy.shouldRestrict(true, now, since, now + day, days, false));
            check(!SmartMediaPolicy.shouldRestrict(true, now, since, now - days * day, days, false));
            check(SmartMediaPolicy.shouldRestrict(true, now, since, now - days * day - 1, days, false));
            check(!SmartMediaPolicy.shouldRestrict(true, now, 0, since, days, false));
        }
        for (int days : new int[]{Integer.MIN_VALUE, -1, 0, 1, 31, Integer.MAX_VALUE}) {
            check(!SmartMediaPolicy.shouldRestrict(true, 1000 * day, day, day, days, false));
        }
        check(!SmartMediaPolicy.shouldRestrict(true, 0, day, day, 30, false));
        check(SmartMediaPolicy.shouldRecord(0, 1));
        check(!SmartMediaPolicy.shouldRecord(day, day + 1));
        check(SmartMediaPolicy.shouldRecord(day, day + SmartMediaPolicy.OPEN_THROTTLE_MS));
        check(SmartMediaPolicy.shouldRecord(day, day - 1));
        check(!SmartMediaPolicy.shouldRecord(0, 0));
        check(!SmartMediaPolicy.protectedMessage(false, 0, false, false, false));
        check(SmartMediaPolicy.protectedMessage(true, 0, false, false, false));
        check(SmartMediaPolicy.protectedMessage(false, 1, false, false, false));
        check(SmartMediaPolicy.protectedMessage(false, 0, true, false, false));
        check(SmartMediaPolicy.protectedMessage(false, 0, false, true, false));
        check(SmartMediaPolicy.protectedMessage(false, 0, false, false, true));
        System.out.println("SmartMediaPolicy: " + checks + " assertions passed (JVM only)");
    }
}
