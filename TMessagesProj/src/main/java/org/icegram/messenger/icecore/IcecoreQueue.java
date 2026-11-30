package org.icegram.messenger.icecore;

import java.util.ArrayList;
import java.util.HashSet;

public final class IcecoreQueue {
    private static final class Task {
        final int priority;
        final String lane;
        final Runnable runnable;

        Task(int priority, String lane, Runnable runnable) {
            this.priority = priority;
            this.lane = lane;
            this.runnable = runnable;
        }
    }

    private final ArrayList<Task> tasks = new ArrayList<>();

    public synchronized void add(int priority, String lane, Runnable runnable) {
        tasks.add(new Task(priority, lane, runnable));
    }

    public synchronized Runnable poll() {
        int best = -1;
        HashSet<String> blocked = new HashSet<>();
        for (int index = 0; index < tasks.size(); index++) {
            Task candidate = tasks.get(index);
            if (candidate.lane != null && !blocked.add(candidate.lane)) continue;
            if (best < 0 || candidate.priority < tasks.get(best).priority) best = index;
        }
        return best < 0 ? null : tasks.remove(best).runnable;
    }

    public synchronized int size() { return tasks.size(); }

    public static int priority(String type, boolean sending, boolean optimized) {
        if (sending && (type.equals("TL_messages_sendMessage") || type.equals("TL_messages_sendEncrypted"))) return 0;
        if (sending && (type.contains("sendReaction") || type.contains("editMessage"))) return 1;
        if (sending && (type.contains("upload_save") || type.contains("sendEncryptedService") || type.contains("getDhConfig") || type.contains("getState") || type.contains("getDifference"))) return 2;
        if ((sending || optimized) && (type.contains("sendMedia") || type.contains("sendEncryptedFile") || type.contains("sendEncryptedMultiMedia") || type.contains("sendMultiMedia") || type.contains("forwardMessages"))) return 3;
        if (optimized && (type.contains("getHistory") || type.contains("search"))) return 5;
        return 4;
    }
}
