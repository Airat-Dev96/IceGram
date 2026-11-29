package org.icegram.messenger;

public final class DeletedArchiveAccessPolicy {
    public static final int READY = 0;
    public static final int DISABLED = 1;
    public static final int EXCLUDED = 2;
    public static final int EMPTY = 3;

    private DeletedArchiveAccessPolicy() {
    }

    public static boolean visible(long dialogId, boolean secret, boolean normalChat) {
        return dialogId != 0 && !secret && normalChat;
    }

    public static int reason(boolean enabled, boolean excluded, int count) {
        if (!enabled) return DISABLED;
        if (excluded) return EXCLUDED;
        return count > 0 ? READY : EMPTY;
    }
}
