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
public class Process { public static final int THREAD_PRIORITY_BACKGROUND = 10; }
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


def main():
    with tempfile.TemporaryDirectory(prefix="icegram-cache-tests-") as folder:
        root = Path(folder)
        sources = []
        for name, source in STUBS.items():
            target = root / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(source, encoding="utf-8")
            sources.append(str(target))
        sources += [str(JAVA / "org/icegram/messenger" / name)
                    for name in ("SmartMediaPolicy.java", "SmartMediaController.java")]
        sources.append(str(ROOT / "Tools/icegram/SmartMediaPolicyTest.java"))
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(root), *sources], check=True)
        for test in ("SmartMediaPolicyTest", "SmartMediaControllerTest"):
            subprocess.run(["java", "-cp", str(root), test], check=True)
    source = (JAVA / "org/icegram/messenger/SmartMediaController.java").read_text()
    prohibited = (r"java\.net", r"okhttp", r"sendRequest\s*\(", r"startForeground",
                  r"setForeground", r"WakeLock", r"WAKE_LOCK", r"AlarmManager", r"setExact")
    for pattern in prohibited:
        assert not re.search(pattern, source), pattern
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
