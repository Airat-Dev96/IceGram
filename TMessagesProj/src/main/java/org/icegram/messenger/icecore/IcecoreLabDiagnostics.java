package org.icegram.messenger.icecore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicLong;

public final class IcecoreLabDiagnostics {
    public static final int MAX_SAMPLES = 30;
    private static final ArrayDeque<String> routes = new ArrayDeque<>();
    private static final ArrayDeque<Long> memory = new ArrayDeque<>();
    private static final AtomicLong dispatched = new AtomicLong();
    private static final AtomicLong executed = new AtomicLong();
    private static final AtomicLong cancelled = new AtomicLong();
    private static final AtomicLong hits = new AtomicLong();
    private static final AtomicLong misses = new AtomicLong();
    private IcecoreLabDiagnostics() {}

    public static void route(String event) {
        if (!IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.ROUTE_JOURNAL)) return;
        if (!event.equals("manual") && !event.equals("changed") && !event.equals("recovery")) return;
        synchronized (routes) {
            routes.addLast(System.currentTimeMillis() + "|" + event);
            while (routes.size() > MAX_SAMPLES) routes.removeFirst();
        }
    }

    public static ArrayList<String> routes() { synchronized (routes) { return new ArrayList<>(routes); } }

    public static long[] sampleMemory(long bytes) {
        boolean enabled = IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.MEMORY_SAMPLES);
        synchronized (memory) {
        if (enabled) {
            memory.addLast(Math.max(0, bytes));
            while (memory.size() > MAX_SAMPLES) memory.removeFirst();
        }
        long min = Long.MAX_VALUE, max = 0;
        for (long sample : memory) { min = Math.min(min, sample); max = Math.max(max, sample); }
        return new long[]{memory.size(), memory.isEmpty() ? 0 : min, max};
        }
    }

    public static void dispatched() { if (IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.MESSAGE_METRICS)) dispatched.incrementAndGet(); }
    public static void executed() { if (IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.MESSAGE_METRICS)) executed.incrementAndGet(); }
    public static void cancelled() { if (IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.MESSAGE_METRICS)) cancelled.incrementAndGet(); }
    public static long[] messages() { return new long[]{dispatched.get(), executed.get(), cancelled.get()}; }
    public static void cacheLookup(boolean hit) {
        if (!IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.CACHE_LOOKUPS)) return;
        (hit ? hits : misses).incrementAndGet();
    }
    public static long[] cache() { return new long[]{hits.get(), misses.get()}; }
    public static void clear(IcecoreLabConfig.Flag flag) {
        switch (flag) {
            case ROUTE_JOURNAL -> { synchronized (routes) { routes.clear(); } }
            case MEMORY_SAMPLES -> { synchronized (memory) { memory.clear(); } }
            case MESSAGE_METRICS -> { dispatched.set(0); executed.set(0); cancelled.set(0); }
            case CACHE_LOOKUPS -> { hits.set(0); misses.set(0); }
            default -> { }
        }
    }
    public static void clear() { for (IcecoreLabConfig.Flag flag : IcecoreLabConfig.Flag.values()) clear(flag); }
}
