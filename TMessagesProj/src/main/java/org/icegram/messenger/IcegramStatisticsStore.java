package org.icegram.messenger;

import android.os.Process;
import android.os.SystemClock;
import android.util.AtomicFile;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
import org.telegram.ui.Components.ForegroundDetector;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Consumer;

public final class IcegramStatisticsStore {
    private static final long INTERVAL = 180_000L;
    private static final DispatchQueue QUEUE = new DispatchQueue("icegram-statistics", true, Process.THREAD_PRIORITY_BACKGROUND);
    private static final Runnable TICK = () -> { flush(false); schedule(); };
    private static StatisticsLedger ledger = new StatisticsLedger();
    private static AtomicFile file;
    private static long pendingDay;
    private static long lastWrite;
    private static boolean dirty;
    private static boolean initialized;
    private IcegramStatisticsStore() {
    }
    public static synchronized void initialize() {
        if (initialized || ApplicationLoader.applicationContext == null) return;
        initialized = true;
        IcegramStatistics.setEnabled(IcegramConfig.isStatisticsEnabled());
        QUEUE.postRunnable(() -> {
            pendingDay = LocalDate.now().toEpochDay();
            file = new AtomicFile(new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(), "icegram_statistics.bin"));
            try (DataInputStream input = new DataInputStream(file.openRead())) {
                ledger = StatisticsLedger.read(input);
            } catch (Exception ignored) {
                ledger = new StatisticsLedger();
            }
            schedule();
        });
        ForegroundDetector detector = ForegroundDetector.getInstance();
        if (detector != null) detector.addListener(new ForegroundDetector.Listener() {
            @Override public void onBecameForeground() { QUEUE.postRunnable(() -> { flush(false); schedule(); }); }
            @Override public void onBecameBackground() { QUEUE.postRunnable(() -> flush(true)); }
        });
    }
    private static void schedule() {
        QUEUE.cancelRunnable(TICK);
        if (!IcegramStatistics.isEnabled()) return;
        long midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        QUEUE.postRunnable(TICK, Math.max(1000, Math.min(INTERVAL, midnight - System.currentTimeMillis())));
    }
    private static void flush(boolean force) {
        if (file == null) return;
        IcegramStatistics.sampleRuntime();
        dirty |= ledger.absorb(pendingDay, IcegramStatistics.drain());
        pendingDay = LocalDate.now().toEpochDay();
        if (dirty && (force || SystemClock.elapsedRealtime() - lastWrite >= INTERVAL)) write();
    }
    private static void write() {
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            DataOutputStream data = new DataOutputStream(output);
            ledger.write(data);
            data.flush();
            file.finishWrite(output);
            dirty = false;
            lastWrite = SystemClock.elapsedRealtime();
        } catch (Exception ignored) {
            if (output != null) file.failWrite(output);
        }
    }
    public static void setEnabled(boolean enabled) {
        IcegramStatistics.setEnabled(enabled);
        QUEUE.postRunnable(() -> { flush(true); schedule(); });
    }
    public static void setXrayRunning(boolean running) {
        IcegramStatistics.xrayRunning(running);
    }
    public static void snapshot(Consumer<long[][]> callback) {
        QUEUE.postRunnable(() -> {
            flush(false);
            long day = LocalDate.now().toEpochDay();
            long[][] result = {ledger.period(day, 1), ledger.period(day, 7), ledger.period(day, 0)};
            AndroidUtilities.runOnUIThread(() -> callback.accept(result));
        });
    }
    public static void reset(Runnable callback) {
        QUEUE.postRunnable(() -> {
            IcegramStatistics.reset();
            ledger.reset();
            pendingDay = LocalDate.now().toEpochDay();
            dirty = true;
            if (file != null) write();
            AndroidUtilities.runOnUIThread(callback);
        });
    }
}
