package org.icegram.messenger.icecore;

public final class IcecoreProxyHealth {
    public enum Status { WORKING, UNSTABLE, UNAVAILABLE, UNKNOWN }
    public long checkedAt;
    public long elapsed;
    public int successes;
    public int failures;
    public boolean available;

    public void record(long time, long duration) {
        checkedAt = time;
        elapsed = duration;
        available = duration >= 0;
        if (available) successes = Math.min(32, successes + 1); else failures = Math.min(32, failures + 1);
        if (successes + failures > 32) { successes /= 2; failures /= 2; }
    }

    public Status status(long now) {
        if (checkedAt <= 0 || now - checkedAt > 30 * 60_000L || now < checkedAt) return Status.UNKNOWN;
        if (!available) return Status.UNAVAILABLE;
        return failures > 0 && failures * 4 > successes ? Status.UNSTABLE : Status.WORKING;
    }

    public long rank(long now) {
        Status status = status(now);
        int tier = status == Status.WORKING ? 0 : status == Status.UNSTABLE ? 1 : status == Status.UNKNOWN ? 2 : 3;
        return tier * 1_000_000_000L + failures * 100_000L + Math.max(0, Math.min(99_999, elapsed));
    }
}
