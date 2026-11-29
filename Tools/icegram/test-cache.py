"""Local policy/controller tests with explicit Android doubles, not device validation."""
import re
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "TMessagesProj/src/main/java"
STUBS = {
    "android/os/Process.java": """
package android.os;
public class Process {
    public static final int THREAD_PRIORITY_BACKGROUND = 10;
    public static int priority;
    public static int myTid() { return 1; }
    public static int getThreadPriority(int thread) { return priority; }
    public static void setThreadPriority(int value) { priority = value; }
}
""",
    "android/os/SystemClock.java": """
package android.os;
public class SystemClock { public static int sleeps; public static void sleep(long delay) { sleeps++; } }
""",
    "android/content/Context.java": """
package android.content;
import java.util.*;
import org.telegram.messenger.DispatchQueue;
public class Context {
    public static final int MODE_PRIVATE = 0;
    public static final Map<String, SharedPreferences> files = new HashMap<>();
    public SharedPreferences getSharedPreferences(String name, int mode) {
        DispatchQueue.assertBackground();
        return files.computeIfAbsent(name, key -> new SharedPreferences());
    }
}
""",
    "android/content/SharedPreferences.java": """
package android.content;
import java.util.*;
import org.telegram.messenger.DispatchQueue;
public class SharedPreferences {
    public final Map<String, Object> values = new HashMap<>();
    public int commits;
    public boolean fail;
    public Map<String, ?> getAll() { DispatchQueue.assertBackground(); return new HashMap<>(values); }
    public int getInt(String key, int fallback) { DispatchQueue.assertBackground(); return (int) values.getOrDefault(key, fallback); }
    public long getLong(String key, long fallback) { DispatchQueue.assertBackground(); return (long) values.getOrDefault(key, fallback); }
    public boolean getBoolean(String key, boolean fallback) { DispatchQueue.assertBackground(); return (boolean) values.getOrDefault(key, fallback); }
    @SuppressWarnings("unchecked")
    public Set<String> getStringSet(String key, Set<String> fallback) {
        DispatchQueue.assertBackground(); return (Set<String>) values.getOrDefault(key, fallback);
    }
    public Editor edit() { DispatchQueue.assertBackground(); return new Editor(); }
    public class Editor {
        final Map<String, Object> pending = new HashMap<>();
        public Editor putLong(String key, long value) { pending.put(key, value); return this; }
        public Editor putInt(String key, int value) { pending.put(key, value); return this; }
        public Editor putBoolean(String key, boolean value) { pending.put(key, value); return this; }
        public Editor putStringSet(String key, Set<String> value) { pending.put(key, new HashSet<>(value)); return this; }
        public boolean commit() {
            DispatchQueue.assertBackground(); commits++; if (fail) return false;
            values.putAll(pending); return true;
        }
    }
}
""",
    "org/telegram/messenger/DispatchQueue.java": """
package org.telegram.messenger;
import java.util.*;
public class DispatchQueue {
    static final Queue<Runnable> tasks = new ArrayDeque<>();
    static final Queue<Runnable> delayed = new ArrayDeque<>();
    static boolean background;
    public DispatchQueue(String name, boolean start, int priority) {
        if (priority != 10) throw new AssertionError("Worker must use background priority");
    }
    public void postRunnable(Runnable task) { tasks.add(task); }
    public void postRunnable(Runnable task, long delay) { delayed.add(task); }
    public static void assertBackground() { if (!background) throw new AssertionError("Preferences IO on UI thread"); }
    public static void drain() {
        background = true;
        try { while (!tasks.isEmpty()) tasks.remove().run(); } finally { background = false; }
    }
    public static void flushDelayed() { tasks.addAll(delayed); delayed.clear(); drain(); }
}
""",
    "org/telegram/messenger/AndroidUtilities.java": """
package org.telegram.messenger;
public class AndroidUtilities {
    public static void runOnUIThread(Runnable task) { task.run(); }
    public static void runOnUIThread(Runnable task, long delay) { task.run(); }
    public static java.io.File getLogsDir() { return new java.io.File("/logs"); }
}
""",
    "org/telegram/messenger/Utilities.java": """
package org.telegram.messenger;
public class Utilities {
    public interface Callback<T> { void run(T value); }
    public static final DispatchQueue cacheClearQueue = new DispatchQueue("cache-test", true, 10);
}
""",
    "org/telegram/messenger/BuildVars.java": """
package org.telegram.messenger;
public class BuildVars { public static final boolean DEBUG_VERSION = true; }
""",
    "org/telegram/messenger/FileLoader.java": """
package org.telegram.messenger;
public class FileLoader {
    public static final int MEDIA_DIR_CACHE = 4, MEDIA_DIR_IMAGE = 0, MEDIA_DIR_VIDEO = 2,
        MEDIA_DIR_DOCUMENT = 3, MEDIA_DIR_FILES = 5, MEDIA_DIR_AUDIO = 1,
        MEDIA_DIR_STORIES = 6, MEDIA_DIR_IMAGE_PUBLIC = 100, MEDIA_DIR_VIDEO_PUBLIC = 101;
    public static java.io.File checkDirectory(int type) { return new java.io.File("/cache-" + type); }
}
""",
    "org/telegram/messenger/ApplicationLoader.java": """
package org.telegram.messenger;
public class ApplicationLoader { public static final android.content.Context applicationContext = new android.content.Context(); }
""",
    "org/telegram/messenger/DialogObject.java": """
package org.telegram.messenger;
public class DialogObject { public static boolean isEncryptedDialog(long dialog) { return dialog > Integer.MAX_VALUE; } }
""",
    "org/telegram/messenger/UserConfig.java": """
package org.telegram.messenger;
public class UserConfig {
    public static final int MAX_ACCOUNT_COUNT = 3;
    static final UserConfig[] accounts = {new UserConfig(100), new UserConfig(101), new UserConfig(102)};
    public long owner;
    UserConfig(long owner) { this.owner = owner; }
    public static UserConfig getInstance(int account) { return accounts[account]; }
    public long getClientUserId() { return owner; }
    public boolean isClientActivated() { return owner > 0; }
}
""",
    "org/telegram/messenger/NotificationCenter.java": """
package org.telegram.messenger;
public class NotificationCenter {
    public static final int dialogsNeedReload = 1, dialogFiltersUpdated = 2;
    public interface NotificationCenterDelegate { void didReceivedNotification(int id, int account, Object... args); }
    public static NotificationCenter getInstance(int account) { return new NotificationCenter(); }
    public void addObserver(NotificationCenterDelegate delegate, int event) { }
    public void removeObserver(NotificationCenterDelegate delegate, int event) { }
}
""",
    "org/telegram/messenger/MessagesController.java": """
package org.telegram.messenger;
import java.util.*;
import org.telegram.tgnet.TLRPC;
public class MessagesController {
    static final MessagesController[] accounts = {new MessagesController(), new MessagesController(), new MessagesController()};
    public final ArrayList<TLRPC.Dialog> dialogs = new ArrayList<>();
    public final ArrayList<DialogFilter> dialogFilters = new ArrayList<>();
    public static MessagesController getInstance(int account) { return accounts[account]; }
    public ArrayList<TLRPC.Dialog> getAllDialogs() { return dialogs; }
    public static class DialogFilter { public final Pins pinnedDialogs = new Pins(); }
    public static class Pins {
        public final ArrayList<Long> keys = new ArrayList<>();
        public int size() { return keys.size(); }
        public long keyAt(int index) { return keys.get(index); }
    }
}
""",
    "org/telegram/messenger/MessageObject.java": """
package org.telegram.messenger;
import org.telegram.tgnet.TLRPC;
public class MessageObject {
    public TLRPC.Message messageOwner;
    public static boolean isVoiceMessage(TLRPC.Message message) { return message.voice; }
    public static long getDialogId(TLRPC.Message message) { return message.dialog_id; }
}
""",
    "org/telegram/tgnet/TLRPC.java": """
package org.telegram.tgnet;
public class TLRPC {
    public static class Dialog { public long id; public boolean pinned; }
    public static class Message {
        public Object peer_id = new Object(), reply_to;
        public boolean out, mentioned, voice;
        public int send_state;
        public long dialog_id;
    }
}
""",
    "SmartMediaControllerTest.java": """
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.icegram.messenger.*;
import org.telegram.messenger.*;
import org.telegram.tgnet.TLRPC;
public class SmartMediaControllerTest {
    static int checks;
    static void check(boolean value) { checks++; if (!value) throw new AssertionError("Controller assertion " + checks); }
    static TLRPC.Message message(long dialog) { TLRPC.Message value = new TLRPC.Message(); value.dialog_id = dialog; return value; }
    public static void main(String[] args) {
        long now = System.currentTimeMillis(), day = SmartMediaPolicy.DAY_MS;
        SharedPreferences prefs = new SharedPreferences();
        prefs.values.put("since", now - 90 * day);
        prefs.values.put("open_200", now - 60 * day);
        prefs.values.put("open_201", now - 60 * day);
        prefs.values.put("open_100", now - 60 * day);
        Context.files.put("icegram_smart_media_0_100", prefs);
        MessagesController messages = MessagesController.getInstance(0);
        for (long dialog : new long[]{100, 200, 201, 202}) {
            TLRPC.Dialog value = new TLRPC.Dialog(); value.id = dialog; messages.dialogs.add(value);
        }
        SmartMediaController controller = SmartMediaController.getInstance(0);
        check(!controller.shouldRestrict(message(200)));
        DispatchQueue.drain();
        check(controller.isReady());
        check(controller.shouldRestrict(message(200)));
        check(!controller.shouldRestrict(message(202)));
        check(!controller.shouldRestrict(message(999)));
        check(!controller.shouldRestrict(message(100)));
        controller.setExcluded(200, true);
        check(!controller.shouldRestrict(message(200)));
        controller.setExcluded(200, false);
        check(controller.shouldRestrict(message(200)));
        messages.dialogs.get(1).pinned = true;
        controller.didReceivedNotification(1, 0);
        check(!controller.shouldRestrict(message(200)));
        messages.dialogs.get(1).pinned = false;
        MessagesController.DialogFilter filter = new MessagesController.DialogFilter();
        filter.pinnedDialogs.keys.add(200L); messages.dialogFilters.add(filter);
        controller.didReceivedNotification(2, 0);
        check(!controller.shouldRestrict(message(200)));
        filter.pinnedDialogs.keys.clear(); controller.didReceivedNotification(2, 0);
        check(controller.shouldRestrict(message(200)));
        TLRPC.Message incoming = message(200);
        incoming.mentioned = true; check(!controller.shouldRestrict(incoming)); incoming.mentioned = false;
        incoming.reply_to = new Object(); check(!controller.shouldRestrict(incoming)); incoming.reply_to = null;
        incoming.voice = true; check(!controller.shouldRestrict(incoming)); incoming.voice = false;
        incoming.out = true; check(!controller.shouldRestrict(incoming)); incoming.out = false;
        incoming.send_state = 1; check(!controller.shouldRestrict(incoming)); incoming.send_state = 0;
        MessageObject object = new MessageObject(); object.messageOwner = incoming;
        check(controller.shouldRestrict(object));
        check(!controller.shouldRestrict((TLRPC.Message) null));
        Object token = new Object(); controller.setVisible(token, 200, true);
        check(!controller.shouldRestrict(incoming)); controller.setVisible(token, 200, false);
        check(!controller.shouldRestrict(incoming));
        DispatchQueue.drain();
        int before = prefs.commits;
        controller.recordOpened(200); controller.recordOpened(200); DispatchQueue.drain();
        check(prefs.commits == before);
        DispatchQueue.flushDelayed(); check(prefs.commits == before + 1);
        controller.recordOpened(200); DispatchQueue.flushDelayed(); check(prefs.commits == before + 1);
        controller.setEnabled(false); check(!controller.shouldRestrict(message(201)));
        controller.setEnabled(true); check(!controller.shouldRestrict(message(201)));
        check(controller.getStartedAt() >= now); controller.setDays(14); check(controller.getDays() == 14);
        controller.setDays(1); check(controller.getDays() == 14);
        DispatchQueue.drain();
        SmartMediaController another = SmartMediaController.getInstance(1); DispatchQueue.drain();
        check(!another.shouldRestrict(message(201))); check(another.getExceptions().isEmpty());
        UserConfig.getInstance(0).owner = 300;
        SmartMediaController replacement = SmartMediaController.getInstance(0); DispatchQueue.drain();
        check(replacement != controller); check(!controller.isReady());
        check(!replacement.shouldRestrict(message(201)));
        SharedPreferences broken = new SharedPreferences(); broken.fail = true;
        Context.files.put("icegram_smart_media_2_102", broken);
        SmartMediaController failed = SmartMediaController.getInstance(2); DispatchQueue.drain();
        check(!failed.isReady()); check(!failed.shouldRestrict(message(201)));
        System.out.println("SmartMediaController: " + checks + " assertions passed (Android doubles, no device)");
    }
}
""",
}

SUMMARY_TEST = """
import java.io.File;
import org.telegram.messenger.*;
public class CacheSummaryTest {
    static Long lastTotalSizeCalculated;
    static long lastTotalSizeCalculatedTime;
    static boolean canceled, expectLow, throwOnSize;
    static int calls, callbacks, checks;
    static void check(boolean value) { checks++; if (!value) throw new AssertionError("Summary assertion " + checks); }
    static long getDirectorySize(File dir, int type) {
        DispatchQueue.assertBackground(); calls++;
        if (expectLow) check(android.os.Process.priority == 10);
        if (throwOnSize) throw new IllegalStateException("simulated read failure");
        return 10;
    }
    static void reset() {
        lastTotalSizeCalculated = null; calls = 0; callbacks = 0;
        android.os.Process.priority = 3; android.os.SystemClock.sleeps = 0;
        expectLow = true; throwOnSize = false;
    }
    public static void main(String[] args) {
        reset();
        calculateTotalSize(bytes -> { check(bytes == 150); callbacks++; }, () -> false);
        DispatchQueue.drain();
        check(calls == 15); check(callbacks == 1); check(android.os.Process.priority == 3);
        check(android.os.SystemClock.sleeps == 15);
        calculateTotalSize(bytes -> callbacks++, () -> false); DispatchQueue.drain();
        check(calls == 15); check(callbacks == 2);
        reset(); calculateTotalSize(bytes -> callbacks++, () -> true); DispatchQueue.drain();
        check(calls == 0 && callbacks == 0); check(lastTotalSizeCalculated == null);
        reset(); calculateTotalSize(bytes -> callbacks++, () -> calls >= 1); DispatchQueue.drain();
        check(calls == 1 && callbacks == 0); check(lastTotalSizeCalculated == null);
        check(android.os.Process.priority == 3);
        reset(); expectLow = false; calculateTotalSize(bytes -> callbacks++); DispatchQueue.drain();
        check(calls == 15 && callbacks == 1); check(android.os.Process.priority == 3);
        check(android.os.SystemClock.sleeps == 0);
        reset(); throwOnSize = true; calculateTotalSize(bytes -> callbacks++, () -> false);
        try { DispatchQueue.drain(); throw new AssertionError("Expected simulated failure"); }
        catch (IllegalStateException expected) { check(android.os.Process.priority == 3); }
        reset(); calculateTotalSize(null, () -> false); DispatchQueue.drain(); check(calls == 0);
        System.out.println("Native cache summary: " + checks + " assertions passed (extracted source, Android doubles)");
    }
__METHODS__
}
"""


def main():
    native = (JAVA / "org/telegram/ui/CacheControlActivity.java").read_text()
    summary = native[native.index("    public static void calculateTotalSize("):
                     native.index("    public static void resetCalculatedTotalSIze(")]
    assert ".delete(" not in summary and "cleanupFolders" not in summary
    with tempfile.TemporaryDirectory(prefix="icegram-cache-tests-") as folder:
        root = Path(folder)
        sources = []
        for name, source in STUBS.items():
            target = root / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(source, encoding="utf-8")
            sources.append(str(target))
        sources += [str(JAVA / "org/icegram/messenger" / name)
                    for name in ("SmartMediaPolicy.java", "SmartMediaController.java", "IcegramStatistics.java")]
        sources.append(str(ROOT / "Tools/icegram/SmartMediaPolicyTest.java"))
        summary_test = root / "CacheSummaryTest.java"
        summary_test.write_text(SUMMARY_TEST.replace("__METHODS__", summary), encoding="utf-8")
        sources.append(str(summary_test))
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(root), *sources], check=True)
        for test in ("SmartMediaPolicyTest", "SmartMediaControllerTest", "CacheSummaryTest"):
            subprocess.run(["java", "-cp", str(root), test], check=True)
    source = (JAVA / "org/icegram/messenger/SmartMediaController.java").read_text()
    prohibited = (r"java\.net", r"okhttp", r"sendRequest\s*\(", r"startForeground",
                  r"setForeground", r"WakeLock", r"WAKE_LOCK", r"AlarmManager", r"setExact")
    for pattern in prohibited:
        assert not re.search(pattern, source), pattern
        assert not re.search(pattern, summary), pattern
    for name in ("MemoryDownloadsPreferencesActivity.kt", "SmartMediaExceptionsActivity.kt"):
        screen = (JAVA / "com/exteragram/messenger/preferences" / name).read_text()
        for pattern in (*prohibited, r"\.delete\s*\(", r"PeriodicWorkRequest", r"OneTimeWorkRequest"):
            assert not re.search(pattern, screen), (name, pattern)
    downloads = (JAVA / "org/telegram/messenger/DownloadController.java").read_text()
    assert downloads.count("SmartMediaController.getInstance(currentAccount).shouldRestrict(") == 5
    assert "Process.THREAD_PRIORITY_BACKGROUND" in source
    chat = (JAVA / "org/telegram/ui/ChatActivity.java").read_text()
    assert chat.count("SmartMediaController.getInstance(currentAccount).recordOpened(dialog_id)") == 1
    assert chat.count("SmartMediaController.getInstance(currentAccount).setVisible(this, dialog_id,") == 3
    print("Cache source checks: no new network/foreground/wake-lock/exact alarms; five native gates")
    print("Destructive auto-cleanup deliberately absent: no scheduler, no unverified deletion/report tests")


if __name__ == "__main__":
    main()
