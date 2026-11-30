package org.icegram.messenger.icecore;

public final class IcecoreRecovery {
    public static final long FAILURE_DELAY = 12_000;
    public static final long COOLDOWN = 60_000;
    private long failedSince = -1;
    private long lastAttempt = -1;
    private int attempts;
    private boolean manual;

    public void connected() { failedSince = -1; attempts = 0; lastAttempt = -1; }
    public void disconnected(long now) { if (failedSince < 0) failedSince = now; }
    public void manualChoice() { manual = true; }
    public void settingsChanged() { manual = false; attempts = 0; lastAttempt = -1; }

    public boolean begin(long now, boolean online, boolean anotherAccountConnected) {
        if (manual || !online || anotherAccountConnected || failedSince < 0 || now - failedSince < FAILURE_DELAY
                || attempts >= 3 || lastAttempt >= 0 && now - lastAttempt < COOLDOWN) return false;
        attempts++;
        lastAttempt = now;
        return true;
    }

    public long delay(long now) {
        if (manual || attempts >= 3 || failedSince < 0) return -1;
        return Math.max(Math.max(0, FAILURE_DELAY - (now - failedSince)), lastAttempt < 0 ? 0 : COOLDOWN - (now - lastAttempt));
    }

    public void finished(long now) { lastAttempt = now; }

    public int attempts() { return attempts; }
}
