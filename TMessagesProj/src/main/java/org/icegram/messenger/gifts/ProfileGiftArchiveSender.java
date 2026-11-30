package org.icegram.messenger.gifts;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;

public final class ProfileGiftArchiveSender {
    public final boolean hidden;
    public final long dialogId;
    public final TLRPC.User user;
    public final TLRPC.Chat chat;
    public final String username;

    private ProfileGiftArchiveSender(boolean hidden, long dialogId, TLRPC.User user, TLRPC.Chat chat, String username) {
        this.hidden = hidden;
        this.dialogId = dialogId;
        this.user = user;
        this.chat = chat;
        this.username = username;
    }

    public boolean canOpen() {
        return !hidden && dialogId != 0 && (user != null || chat != null);
    }

    public static ProfileGiftArchiveSender resolve(int account, TL_stars.SavedStarGift gift,
                                                   ProfileGiftArchiveReconciler.Entry entry) {
        if (entry.senderHidden || gift.name_hidden) {
            return new ProfileGiftArchiveSender(true, 0, null, null, "");
        }
        long sender = (gift.flags & 2) != 0 && gift.from_id != null ? MessageObject.getPeerId(gift.from_id) : 0;
        if (sender == 0 || sender != entry.senderId) {
            return new ProfileGiftArchiveSender(false, 0, null, null, "");
        }
        MessagesController cache = MessagesController.getInstance(account);
        return new ProfileGiftArchiveSender(false, sender, sender > 0 ? cache.getUser(sender) : null,
                sender < 0 ? cache.getChat(-sender) : null, entry.details.senderUsername);
    }
}
