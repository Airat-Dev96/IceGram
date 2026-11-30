package org.icegram.messenger;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

public final class StatisticsLedger {
    private static final int COUNT = IcegramStatistics.Event.values().length;
    private static final int LEGACY_VERSION = 1;
    private static final int LEGACY_COUNT = 13;
    private final long[] total = new long[COUNT];
    private final TreeMap<Long, long[]> days = new TreeMap<>();

    private static long sum(long first, long second) {
        return second > Long.MAX_VALUE - first ? Long.MAX_VALUE : first + second;
    }
    public boolean absorb(long day, long[] values) {
        if (values.length != COUNT) throw new IllegalArgumentException("Invalid statistics dimensions");
        boolean changed = false;
        for (long value : values) if (value > 0) changed = true;
        if (!changed) return false;
        long[] bucket = days.computeIfAbsent(day, ignored -> new long[COUNT]);
        for (int index = 0; index < COUNT; index++) {
            long value = Math.max(0, values[index]);
            total[index] = sum(total[index], value);
            bucket[index] = sum(bucket[index], value);
        }
        while (days.size() > 7) days.pollFirstEntry();
        return true;
    }
    public long[] period(long today, int length) {
        if (length == 0) return total.clone();
        if (length != 1 && length != 7) throw new IllegalArgumentException("Invalid statistics period");
        long[] result = new long[COUNT];
        for (long[] bucket : days.subMap(today - length + 1, true, today, true).values()) {
            for (int index = 0; index < COUNT; index++) result[index] = sum(result[index], bucket[index]);
        }
        return result;
    }
    public void reset() {
        Arrays.fill(total, 0);
        days.clear();
    }
    public void write(DataOutputStream output) throws IOException {
        output.writeInt(2);
        output.writeInt(COUNT);
        for (long value : total) output.writeLong(value);
        output.writeInt(days.size());
        for (Map.Entry<Long, long[]> day : days.entrySet()) {
            output.writeLong(day.getKey());
            for (long value : day.getValue()) output.writeLong(value);
        }
    }
    public static StatisticsLedger read(DataInputStream input) throws IOException {
        int version = input.readInt();
        int serializedCount = input.readInt();
        if (!(version == 2 && serializedCount == COUNT)
                && !(version == LEGACY_VERSION && serializedCount == LEGACY_COUNT)) {
            throw new IOException("Invalid statistics version");
        }
        StatisticsLedger ledger = new StatisticsLedger();
        for (int index = 0; index < serializedCount; index++) ledger.total[index] = nonnegative(input.readLong());
        int size = input.readInt();
        if (size < 0 || size > 7) throw new IOException("Invalid statistics size");
        for (int row = 0; row < size; row++) {
            long day = input.readLong();
            long[] bucket = new long[COUNT];
            for (int index = 0; index < serializedCount; index++) {
                bucket[index] = nonnegative(input.readLong());
                if (bucket[index] > ledger.total[index]) throw new IOException("Invalid statistics total");
            }
            if (ledger.days.put(day, bucket) != null) throw new IOException("Duplicate statistics day");
        }
        return ledger;
    }
    private static long nonnegative(long value) throws IOException {
        if (value < 0) throw new IOException("Invalid statistics value");
        return value;
    }
}
