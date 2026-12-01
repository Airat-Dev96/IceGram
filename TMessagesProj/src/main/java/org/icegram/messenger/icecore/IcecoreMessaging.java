package org.icegram.messenger.icecore;

import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.concurrent.atomic.AtomicBoolean;

public final class IcecoreMessaging {
    private static final IcecoreQueue QUEUE = new IcecoreQueue();
    private static final AtomicBoolean SCHEDULED = new AtomicBoolean();
    private static final java.util.concurrent.ConcurrentHashMap<String, Pending> PENDING = new java.util.concurrent.ConcurrentHashMap<>();

    private static final class Pending {
        final int account;
        volatile int guid;
        Pending(int account) { this.account = account; }
    }

    private IcecoreMessaging() {}

    public static void dispatch(int account, int token, TLObject request, Runnable action) {
        IcecoreLabDiagnostics.dispatched();
        Runnable measured = () -> { IcecoreLabDiagnostics.executed(); action.run(); };
        boolean priority = IcecoreConfig.enabled(IcecoreConfig.Option.PRIORITY_SEND);
        boolean optimized = IcecoreConfig.enabled(IcecoreConfig.Option.OPTIMIZED_QUEUE);
        if (!priority && !optimized && QUEUE.size() == 0 && !SCHEDULED.get()) {
            Utilities.stageQueue.postRunnable(measured);
            return;
        }
        String key = account + ":" + token;
        Pending pending = new Pending(account);
        PENDING.put(key, pending);
        String name = request.getClass().getSimpleName();
        String lane = lane(account, request);
        int rank = IcecoreQueue.priority(name, priority, optimized);
        if (priority && request instanceof TLRPC.TL_messages_sendMessage && ((TLRPC.TL_messages_sendMessage) request).reply_to != null) rank = 1;
        QUEUE.add(rank, lane, () -> {
            if (PENDING.remove(key, pending)) measured.run();
        });
        if (SCHEDULED.compareAndSet(false, true)) {
            if (priority || optimized) Utilities.stageQueue.postToFrontRunnable(IcecoreMessaging::drain);
            else Utilities.stageQueue.postRunnable(IcecoreMessaging::drain);
        }
    }

    private static String lane(int account, TLObject request) {
        if (request.getClass().getSimpleName().startsWith("TL_messages_sendEncrypted")) return account + ":secret";
        TLRPC.InputPeer peer = null;
        if (request instanceof TLRPC.TL_messages_sendMessage) peer = ((TLRPC.TL_messages_sendMessage) request).peer;
        else if (request instanceof TLRPC.TL_messages_sendMedia) peer = ((TLRPC.TL_messages_sendMedia) request).peer;
        else if (request instanceof TLRPC.TL_messages_sendMultiMedia) peer = ((TLRPC.TL_messages_sendMultiMedia) request).peer;
        else if (request instanceof TLRPC.TL_messages_forwardMessages) peer = ((TLRPC.TL_messages_forwardMessages) request).to_peer;
        if (peer == null) return null;
        return account + ":" + peer.user_id + ":" + peer.chat_id + ":" + peer.channel_id;
    }

    private static void drain() {
        try {
            for (int count = 0; count < 8; count++) {
                Runnable action = QUEUE.poll();
                if (action == null) break;
                action.run();
            }
        } finally {
            SCHEDULED.set(false);
            if (QUEUE.size() > 0 && SCHEDULED.compareAndSet(false, true)) Utilities.stageQueue.postRunnable(IcecoreMessaging::drain);
        }
    }

    public static boolean cancel(int account, int token) {
        boolean removed = PENDING.remove(account + ":" + token) != null;
        if (removed) IcecoreLabDiagnostics.cancelled();
        return removed;
    }

    public static void bind(int account, int token, int guid) {
        Pending pending = PENDING.get(account + ":" + token);
        if (pending != null) pending.guid = guid;
    }

    public static void cancelGuid(int account, int guid) {
        if (guid != 0) PENDING.entrySet().removeIf(entry -> entry.getValue().account == account && entry.getValue().guid == guid);
    }

    public static void cancelAccount(int account) {
        PENDING.entrySet().removeIf(entry -> entry.getValue().account == account);
    }

    public static int pendingTasks() { return QUEUE.size(); }
}
