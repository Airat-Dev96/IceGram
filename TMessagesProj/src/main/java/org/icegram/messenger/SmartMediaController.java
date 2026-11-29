package org.icegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class SmartMediaController implements NotificationCenter.NotificationCenterDelegate {
    private static final SmartMediaController[] instances = new SmartMediaController[UserConfig.MAX_ACCOUNT_COUNT];
    private static final DispatchQueue queue = new DispatchQueue("icegram-smart-media", true,
            Process.THREAD_PRIORITY_BACKGROUND);
    private final int account;
    private final long ownerId;
    private final Map<Long, Long> opened = new ConcurrentHashMap<>();
    private final Map<Object, Long> visible = new ConcurrentHashMap<>();
    private final Map<Long, Long> pending = new HashMap<>();
    private volatile Settings settings = new Settings(true, 30, 0, Collections.emptySet());
    private volatile Pins pins = new Pins(Collections.emptySet(), Collections.emptySet());
    private volatile boolean loaded;
    private volatile boolean disposed;
    private boolean flushScheduled;
    private boolean pinsScheduled;
    private SharedPreferences preferences;

    private SmartMediaController(int account, long ownerId) {
        this.account = account;
        this.ownerId = ownerId;
        queue.postRunnable(this::load);
        AndroidUtilities.runOnUIThread(() -> {
            if (disposed) return;
            NotificationCenter center = NotificationCenter.getInstance(account);
            center.addObserver(this, NotificationCenter.dialogsNeedReload);
            center.addObserver(this, NotificationCenter.dialogFiltersUpdated);
            refreshPins();
        });
    }

    public static synchronized SmartMediaController getInstance(int account) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        SmartMediaController instance = instances[account];
        if (instance == null || instance.ownerId != owner) {
            if (instance != null) instance.dispose();
            instances[account] = instance = new SmartMediaController(account, owner);
        }
        return instance;
    }

    public static void initialize() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (UserConfig.getInstance(account).isClientActivated()) getInstance(account);
        }
    }

    private void dispose() {
        disposed = true;
        visible.clear();
        AndroidUtilities.runOnUIThread(() -> {
            NotificationCenter center = NotificationCenter.getInstance(account);
            center.removeObserver(this, NotificationCenter.dialogsNeedReload);
            center.removeObserver(this, NotificationCenter.dialogFiltersUpdated);
        });
    }

    private void load() {
        if (disposed || ownerId <= 0) return;
        try {
            preferences = ApplicationLoader.applicationContext.getSharedPreferences(
                    "icegram_smart_media_" + account + "_" + ownerId, Context.MODE_PRIVATE);
            for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
                if (entry.getKey().startsWith("open_") && entry.getValue() instanceof Long) {
                    try {
                        long dialog = Long.parseLong(entry.getKey().substring(5));
                        long time = (Long) entry.getValue();
                        if (dialog != 0 && time > 0) opened.merge(dialog, time, Math::max);
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            int days = preferences.getInt("days", 30);
            boolean enabled = preferences.getBoolean("enabled", true);
            long since = preferences.getLong("since", 0);
            boolean needsInitialization = enabled && since <= 0;
            if (enabled && since <= 0) since = System.currentTimeMillis();
            Set<Long> exceptions = new HashSet<>();
            for (String value : preferences.getStringSet("exceptions", Collections.emptySet())) {
                try {
                    exceptions.add(Long.parseLong(value));
                } catch (NumberFormatException ignored) {
                    return;
                }
            }
            Settings initial = new Settings(enabled, SmartMediaPolicy.validDays(days) ? days : 30,
                    enabled ? since : 0, exceptions);
            if (needsInitialization && !persist(initial)) return;
            settings = initial;
            loaded = true;
        } catch (RuntimeException ignored) {
            loaded = false;
        }
    }

    public boolean isReady() {
        return loaded && !disposed;
    }

    public void whenReady(Runnable action) {
        queue.postRunnable(() -> AndroidUtilities.runOnUIThread(action));
    }

    public boolean isEnabled() {
        return settings.enabled;
    }

    public int getDays() {
        return settings.days;
    }

    public long getStartedAt() {
        return settings.startedAt;
    }

    public Set<Long> getExceptions() {
        return settings.exceptions;
    }

    public synchronized void setEnabled(boolean enabled) {
        if (!isReady() || settings.enabled == enabled) return;
        update(new Settings(enabled, settings.days, enabled ? System.currentTimeMillis() : 0,
                settings.exceptions));
    }

    public synchronized void setDays(int days) {
        if (isReady() && SmartMediaPolicy.validDays(days)) {
            update(new Settings(settings.enabled, days, settings.startedAt, settings.exceptions));
        }
    }

    public synchronized void setExcluded(long dialog, boolean excluded) {
        if (!isReady() || dialog == 0) return;
        Set<Long> exceptions = new HashSet<>(settings.exceptions);
        if (excluded) exceptions.add(dialog); else exceptions.remove(dialog);
        update(new Settings(settings.enabled, settings.days, settings.startedAt, exceptions));
    }

    private void update(Settings value) {
        settings = value;
        queue.postRunnable(() -> {
            if (!disposed && !persist(value)) loaded = false;
        });
    }

    private boolean persist(Settings value) {
        try {
            Set<String> exceptions = new HashSet<>();
            for (long dialog : value.exceptions) exceptions.add(Long.toString(dialog));
            return preferences.edit().putBoolean("enabled", value.enabled).putInt("days", value.days)
                    .putLong("since", value.startedAt).putStringSet("exceptions", exceptions).commit();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public void recordOpened(long dialog) {
        if (disposed || ownerId <= 0 || dialog == 0 || !settings.enabled) return;
        long now = System.currentTimeMillis();
        opened.compute(dialog, (key, previous) -> {
            if (!SmartMediaPolicy.shouldRecord(previous == null ? 0 : previous, now)) return previous;
            queue.postRunnable(() -> {
                if (disposed || !loaded) return;
                pending.put(dialog, now);
                if (!flushScheduled) {
                    flushScheduled = true;
                    queue.postRunnable(this::flush, 30_000);
                }
            });
            return now;
        });
    }

    public void setVisible(Object token, long dialog, boolean value) {
        if (value) {
            visible.put(token, dialog);
            recordOpened(dialog);
        } else {
            visible.remove(token);
        }
    }

    private void flush() {
        flushScheduled = false;
        if (disposed || !loaded || pending.isEmpty()) return;
        try {
            SharedPreferences.Editor editor = preferences.edit();
            for (Map.Entry<Long, Long> entry : pending.entrySet()) {
                editor.putLong("open_" + entry.getKey(), entry.getValue());
            }
            if (!editor.commit()) loaded = false;
        } catch (RuntimeException ignored) {
            loaded = false;
        }
        pending.clear();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        pins = new Pins(Collections.emptySet(), Collections.emptySet());
        if (!pinsScheduled) {
            pinsScheduled = true;
            AndroidUtilities.runOnUIThread(() -> {
                pinsScheduled = false;
                refreshPins();
            }, 1000);
        }
    }

    private void refreshPins() {
        if (disposed) return;
        MessagesController controller = MessagesController.getInstance(account);
        Set<Long> known = new HashSet<>();
        Set<Long> pinned = new HashSet<>();
        for (TLRPC.Dialog dialog : controller.getAllDialogs()) {
            known.add(dialog.id);
            if (dialog.pinned) pinned.add(dialog.id);
        }
        for (MessagesController.DialogFilter filter : controller.dialogFilters) {
            for (int index = 0; index < filter.pinnedDialogs.size(); index++) {
                pinned.add(filter.pinnedDialogs.keyAt(index));
            }
        }
        pins = new Pins(known, pinned);
    }

    public boolean shouldRestrict(MessageObject message) {
        return message != null && shouldRestrict(message.messageOwner);
    }

    public boolean shouldRestrict(TLRPC.Message message) {
        if (!isReady() || !settings.enabled || ownerId <= 0 || message == null || message.peer_id == null
                || SmartMediaPolicy.protectedMessage(message.out, message.send_state, message.mentioned,
                message.reply_to != null, MessageObject.isVoiceMessage(message))) return false;
        long dialog = MessageObject.getDialogId(message);
        Settings value = settings;
        Pins snapshot = pins;
        boolean protectedDialog = dialog == 0 || dialog == ownerId || DialogObject.isEncryptedDialog(dialog)
                || !snapshot.known.contains(dialog) || snapshot.pinned.contains(dialog)
                || value.exceptions.contains(dialog) || visible.containsValue(dialog);
        boolean restricted = SmartMediaPolicy.shouldRestrict(value.enabled, System.currentTimeMillis(), value.startedAt,
                opened.getOrDefault(dialog, 0L), value.days, protectedDialog);
        if (restricted) IcegramStatistics.increment(IcegramStatistics.Event.SKIPPED_DOWNLOADS);
        return restricted;
    }

    private static final class Settings {
        final boolean enabled;
        final int days;
        final long startedAt;
        final Set<Long> exceptions;

        Settings(boolean enabled, int days, long startedAt, Set<Long> exceptions) {
            this.enabled = enabled;
            this.days = days;
            this.startedAt = startedAt;
            this.exceptions = Collections.unmodifiableSet(new HashSet<>(exceptions));
        }
    }

    private static final class Pins {
        final Set<Long> known;
        final Set<Long> pinned;

        Pins(Set<Long> known, Set<Long> pinned) {
            this.known = Collections.unmodifiableSet(known);
            this.pinned = Collections.unmodifiableSet(pinned);
        }
    }
}
