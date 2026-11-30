package org.icegram.messenger;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;

public final class IcegramStatistics {
    public enum Event {
        BLOCKED_READS, BLOCKED_TYPING, BLOCKED_ONLINE, BLOCKED_STORIES,
        SAVED_DELETED, SAVED_EDITS, PROXY_SWITCHES, XRAY_SWITCHES, LADDER_SWITCHES,
        CACHE_BYTES, CACHE_FILES, SKIPPED_DOWNLOADS, XRAY_SECONDS,
        GIFT_ARCHIVE_INCOMPLETE_PAGINATION, GIFT_ARCHIVE_ERROR, GIFT_ARCHIVE_CACHED_RESPONSE,
        GIFT_ARCHIVE_TAB_NOT_LOADED, GIFT_ARCHIVE_OPTION_OFF, GIFT_ARCHIVE_AGE_BLOCKED,
        GIFT_ARCHIVE_NOT_VISITED_BEFORE, GIFT_ARCHIVE_NO_DIFF
    }
    private static final AtomicLongArray PENDING = new AtomicLongArray(Event.values().length);
    private static final AtomicLong runtimeTick = new AtomicLong();
    private static volatile boolean enabled;
    private IcegramStatistics() {
    }
    public static void increment(Event event) {
        if (enabled) PENDING.incrementAndGet(event.ordinal());
    }
    public static void add(Event event, long amount) {
        if (enabled && amount > 0) PENDING.getAndAdd(event.ordinal(), amount);
    }
    public static boolean isEnabled() {
        return enabled;
    }
    static void setEnabled(boolean value) {
        sampleRuntime();
        enabled = value;
        if (runtimeTick.get() != 0) runtimeTick.set(System.nanoTime());
    }
    static void xrayRunning(boolean value) {
        long now = System.nanoTime();
        if (value) runtimeTick.compareAndSet(0, now);
        else {
            long started = runtimeTick.getAndSet(0);
            if (started != 0) add(Event.XRAY_SECONDS, Math.max(0, now - started) / 1_000_000_000L);
        }
    }
    static void sampleRuntime() {
        long started = runtimeTick.get();
        if (started == 0) return;
        long seconds = Math.max(0, System.nanoTime() - started) / 1_000_000_000L;
        if (seconds > 0 && runtimeTick.compareAndSet(started, started + seconds * 1_000_000_000L)) {
            add(Event.XRAY_SECONDS, seconds);
        }
    }
    static long[] drain() {
        long[] result = new long[PENDING.length()];
        for (int index = 0; index < result.length; index++) result[index] = Math.max(0, PENDING.getAndSet(index, 0));
        return result;
    }
    static void reset() {
        drain();
        if (runtimeTick.get() != 0) runtimeTick.set(System.nanoTime());
    }
}
