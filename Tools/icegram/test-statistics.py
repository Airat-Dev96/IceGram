"""Actual statistics classes with Android IO/queue doubles; no device validation."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
STUBS = {
"android/os/Process.java": "package android.os; public class Process { public static final int THREAD_PRIORITY_BACKGROUND = 10; }",
"android/os/SystemClock.java": "package android.os; public class SystemClock { public static long now = 200000; public static long elapsedRealtime() { return now; } }",
"android/content/Context.java": """package android.content;
public class Context {
    public java.io.File directory;
    public java.io.File getNoBackupFilesDir() { org.telegram.messenger.DispatchQueue.assertWorker(); return directory; }
}""",
"android/util/AtomicFile.java": """package android.util;
import java.io.*;
import org.telegram.messenger.DispatchQueue;
public class AtomicFile {
    private final File file;
    public static int writes;
    public AtomicFile(File file) { this.file = file; }
    public FileInputStream openRead() throws IOException { DispatchQueue.assertWorker(); return new FileInputStream(file); }
    public FileOutputStream startWrite() throws IOException { DispatchQueue.assertWorker(); writes++; return new FileOutputStream(file); }
    public void finishWrite(FileOutputStream output) throws IOException { DispatchQueue.assertWorker(); output.close(); }
    public void failWrite(FileOutputStream output) { try { output.close(); } catch (IOException ignored) {} }
}""",
"org/telegram/messenger/DispatchQueue.java": """package org.telegram.messenger;
import java.util.*;
public class DispatchQueue {
    static final Queue<Runnable> tasks = new ArrayDeque<>();
    static final Map<Runnable, Long> delayed = new HashMap<>();
    static boolean worker;
    public DispatchQueue(String name, boolean start, int priority) { if (priority != 10) throw new AssertionError(); }
    public void postRunnable(Runnable task) { tasks.add(task); }
    public void postRunnable(Runnable task, long delay) { if (delay < 1000 || delay > 180000) throw new AssertionError(); delayed.put(task, delay); }
    public void cancelRunnable(Runnable task) { delayed.remove(task); tasks.remove(task); }
    public static void assertWorker() { if (!worker) throw new AssertionError("IO outside worker"); }
    public static void drain() { worker = true; try { while (!tasks.isEmpty()) tasks.remove().run(); } finally { worker = false; } }
    public static int scheduled() { return delayed.size(); }
    public static void tick() { tasks.addAll(delayed.keySet()); delayed.clear(); drain(); }
}""",
"org/telegram/messenger/AndroidUtilities.java": "package org.telegram.messenger; public class AndroidUtilities { public static void runOnUIThread(Runnable task) { task.run(); } }",
"org/telegram/messenger/ApplicationLoader.java": "package org.telegram.messenger; public class ApplicationLoader { public static android.content.Context applicationContext; }",
"org/telegram/ui/Components/ForegroundDetector.java": """package org.telegram.ui.Components;
public class ForegroundDetector {
    public interface Listener { void onBecameForeground(); void onBecameBackground(); }
    static final ForegroundDetector instance = new ForegroundDetector();
    Listener listener;
    public static ForegroundDetector getInstance() { return instance; }
    public void addListener(Listener value) { listener = value; }
    public static void background() { instance.listener.onBecameBackground(); }
}""",
"org/icegram/messenger/IcegramConfig.java": "package org.icegram.messenger; public class IcegramConfig { public static boolean isStatisticsEnabled() { return true; } }",
"org/icegram/messenger/StatisticsTest.java": """package org.icegram.messenger;
import java.io.*;
import java.util.concurrent.atomic.AtomicLong;
import org.telegram.messenger.*;
public class StatisticsTest {
    static int checks;
    static void check(boolean value) { checks++; if (!value) throw new AssertionError("Check " + checks); }
    static long[] values(long count) { long[] values = new long[IcegramStatistics.Event.values().length]; values[0] = count; return values; }
    public static void main(String[] args) throws Exception {
        StatisticsLedger ledger = new StatisticsLedger();
        for (int day = 1; day <= 10; day++) ledger.absorb(day, values(day));
        check(ledger.period(10, 1)[0] == 10);
        check(ledger.period(10, 7)[0] == 49);
        check(ledger.period(10, 0)[0] == 55);
        check(ledger.period(9, 1)[0] == 9);
        check(ledger.period(2, 7)[0] == 0);
        long[] copy = ledger.period(10, 0); copy[0] = 0;
        check(ledger.period(10, 0)[0] == 55);
        ledger.absorb(10, values(-2));
        check(ledger.period(10, 0)[0] == 55);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ledger.write(new DataOutputStream(bytes));
        check(bytes.size() < 1600);
        StatisticsLedger restored = StatisticsLedger.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        check(restored.period(10, 0)[0] == 55);
        check(restored.period(10, 7)[0] == 49);
        ByteArrayOutputStream legacyBytes = new ByteArrayOutputStream();
        DataOutputStream legacy = new DataOutputStream(legacyBytes);
        legacy.writeInt(1); legacy.writeInt(13);
        for (int index = 0; index < 13; index++) legacy.writeLong(index == 0 ? 9 : 0);
        legacy.writeInt(1); legacy.writeLong(10);
        for (int index = 0; index < 13; index++) legacy.writeLong(index == 0 ? 9 : 0);
        StatisticsLedger migrated = StatisticsLedger.read(new DataInputStream(new ByteArrayInputStream(legacyBytes.toByteArray())));
        check(migrated.period(10, 0)[0] == 9);
        check(migrated.period(10, 0)[IcegramStatistics.Event.GIFT_ARCHIVE_ERROR.ordinal()] == 0);
        try { StatisticsLedger.read(new DataInputStream(new ByteArrayInputStream(new byte[40]))); throw new AssertionError(); } catch (IOException expected) { checks++; }
        ledger.reset();
        check(ledger.period(10, 0)[0] == 0 && ledger.period(10, 7)[0] == 0);
        ledger.absorb(10, values(Long.MAX_VALUE)); ledger.absorb(10, values(1));
        check(ledger.period(10,0)[0] == Long.MAX_VALUE);
        IcegramStatistics.setEnabled(true); IcegramStatistics.reset();
        Thread[] threads = new Thread[4];
        for (int index=0; index<threads.length; index++) {
            threads[index] = new Thread(() -> { for (int count=0; count<5000; count++) IcegramStatistics.increment(IcegramStatistics.Event.BLOCKED_READS); });
            threads[index].start();
        }
        for (Thread thread : threads) thread.join();
        check(IcegramStatistics.drain()[0] == 20000);
        check(IcegramStatistics.drain()[0] == 0);
        IcegramStatistics.setEnabled(false);
        IcegramStatistics.increment(IcegramStatistics.Event.BLOCKED_READS);
        IcegramStatistics.add(IcegramStatistics.Event.CACHE_BYTES, 100);
        check(java.util.Arrays.stream(IcegramStatistics.drain()).sum() == 0);
        IcegramStatistics.setEnabled(true);
        IcegramStatistics.add(IcegramStatistics.Event.CACHE_BYTES, -1);
        check(java.util.Arrays.stream(IcegramStatistics.drain()).sum() == 0);
        java.lang.reflect.Field field = IcegramStatistics.class.getDeclaredField("runtimeTick");
        field.setAccessible(true);
        AtomicLong tick = (AtomicLong) field.get(null);
        IcegramStatistics.xrayRunning(true);
        tick.set(System.nanoTime() - 5_100_000_000L);
        IcegramStatistics.sampleRuntime();
        check(IcegramStatistics.drain()[IcegramStatistics.Event.XRAY_SECONDS.ordinal()] == 5);
        IcegramStatistics.setEnabled(false);
        tick.set(System.nanoTime() - 5_100_000_000L);
        IcegramStatistics.sampleRuntime();
        check(IcegramStatistics.drain()[IcegramStatistics.Event.XRAY_SECONDS.ordinal()] == 0);
        IcegramStatistics.xrayRunning(false);
        IcegramStatistics.setEnabled(true);
        IcegramStatistics.reset();
        android.content.Context context = new android.content.Context();
        context.directory = new File(args[0]);
        ApplicationLoader.applicationContext = context;
        IcegramStatisticsStore.initialize(); DispatchQueue.drain();
        check(DispatchQueue.scheduled() == 1);
        check(android.util.AtomicFile.writes == 0);
        IcegramStatistics.increment(IcegramStatistics.Event.BLOCKED_READS);
        check(android.util.AtomicFile.writes == 0);
        IcegramStatisticsStore.snapshot(result -> { check(result[0][0] == 1 && result[1][0] == 1 && result[2][0] == 1); });
        DispatchQueue.drain();
        check(android.util.AtomicFile.writes == 1);
        IcegramStatistics.increment(IcegramStatistics.Event.BLOCKED_READS);
        android.os.SystemClock.now += 1000;
        IcegramStatisticsStore.snapshot(result -> check(result[2][0] == 2)); DispatchQueue.drain();
        check(android.util.AtomicFile.writes == 1);
        org.telegram.ui.Components.ForegroundDetector.background(); DispatchQueue.drain();
        check(android.util.AtomicFile.writes == 2);
        IcegramStatistics.increment(IcegramStatistics.Event.BLOCKED_READS);
        android.os.SystemClock.now += 180000;
        DispatchQueue.tick();
        check(android.util.AtomicFile.writes == 3);
        check(DispatchQueue.scheduled() == 1);
        IcegramStatisticsStore.setEnabled(false); DispatchQueue.drain();
        check(DispatchQueue.scheduled() == 0);
        IcegramStatistics.increment(IcegramStatistics.Event.BLOCKED_READS);
        IcegramStatisticsStore.snapshot(result -> check(result[2][0] == 3)); DispatchQueue.drain();
        IcegramStatisticsStore.reset(() -> {}); DispatchQueue.drain();
        IcegramStatisticsStore.snapshot(result -> check(result[0][0] == 0 && result[1][0] == 0 && result[2][0] == 0)); DispatchQueue.drain();
        check(!IcegramStatistics.isEnabled());
        try (DataInputStream input = new DataInputStream(new FileInputStream(new File(context.directory, "icegram_statistics.bin")))) {
            check(StatisticsLedger.read(input).period(10,0)[0] == 0);
        }
        System.out.println("PASS: " + checks + " production statistics assertions; 20000 concurrent increments; Android IO/queue doubles, not device tests");
    }
}""",
}


def main():
    with tempfile.TemporaryDirectory(prefix="icegram-stats-") as directory:
        temp = Path(directory)
        sources = []
        for name, text in STUBS.items():
            target = temp / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(text)
            sources.append(str(target))
        sources += [str(JAVA / "org/icegram/messenger" / name) for name in
                    ("IcegramStatistics.java", "StatisticsLedger.java", "IcegramStatisticsStore.java")]
        subprocess.run(["javac", "-d", str(temp), *sources], check=True)
        subprocess.run(["java", "-cp", str(temp), "org.icegram.messenger.StatisticsTest", str(temp)], check=True)
    aggregator = (JAVA / "org/icegram/messenger/IcegramStatistics.java").read_text()
    store = (JAVA / "org/icegram/messenger/IcegramStatisticsStore.java").read_text()
    for forbidden in ("String", "TLRPC", "Context", "File", "Log.", "sendRequest", "ConnectionsManager"):
        assert forbidden not in aggregator, forbidden
    hot = aggregator.split("public static void increment(Event event)",1)[1].split("public static void add",1)[0]
    assert "incrementAndGet(event.ordinal())" in hot
    for forbidden in ("new ", "System.", "synchronized", "postRunnable", "for ("):
        assert forbidden not in hot
    for source in (store, aggregator):
        for forbidden in ("sendRequest", "ConnectionsManager", "HttpURLConnection", "startForeground", "WakeLock", "AlarmManager", "WorkManager"):
            assert forbidden not in source
    assert "getNoBackupFilesDir()" in store and "180_000L" in store
    assert 'getBoolean("statistics_enabled", true)' in (JAVA / "org/icegram/messenger/IcegramConfig.java").read_text()
    print("PASS: numeric-only fixed-event schema, hot-path atomic-only, opt-out, no-network/backup/service guards")


if __name__ == "__main__":
    main()
