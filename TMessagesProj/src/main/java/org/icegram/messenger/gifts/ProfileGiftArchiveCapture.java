package org.icegram.messenger.gifts;

import org.telegram.messenger.ContactsController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;

public final class ProfileGiftArchiveCapture {
    private ProfileGiftArchiveCapture() {
    }

    public static String key(long owner, TL_stars.SavedStarGift saved) {
        if (saved == null || saved.gift == null) return "";
        long sender = saved.name_hidden || saved.from_id == null ? 0 : MessageObject.getPeerId(saved.from_id);
        return ProfileGiftArchiveIdentity.key(owner, saved.saved_id, saved.msg_id,
                saved.gift instanceof TL_stars.TL_starGiftUnique, saved.gift.id, saved.date, sender, saved.name_hidden);
    }

    public static TLRPC.Document preview(TL_stars.StarGift gift) {
        if (gift.sticker != null) return gift.sticker;
        for (TL_stars.StarGiftAttribute attribute : gift.attributes) {
            if (attribute instanceof TL_stars.starGiftAttributeModel) {
                return ((TL_stars.starGiftAttributeModel) attribute).document;
            }
        }
        return null;
    }

    public static ProfileGiftArchiveReconciler.Entry capture(int account, long owner, TL_stars.SavedStarGift saved) {
        if (saved == null || saved.gift == null) return null;
        TL_stars.StarGift gift = saved.gift;
        ProfileGiftArchiveDetails details = new ProfileGiftArchiveDetails();
        boolean unique = gift instanceof TL_stars.TL_starGiftUnique;
        long sender = saved.name_hidden || saved.from_id == null ? 0 : MessageObject.getPeerId(saved.from_id);
        details.type = unique ? "unique" : "ordinary";
        details.giftId = gift.id;
        details.number = unique ? gift.num : 0;
        details.savedId = saved.saved_id;
        details.messageId = saved.msg_id;
        details.fallbackKey = ProfileGiftArchiveIdentity.fallback(owner, gift.id, saved.date, sender, saved.name_hidden);
        if (gift instanceof TL_stars.TL_starGift) {
            details.stars = gift.stars;
            details.convertStars = gift.convert_stars;
        }
        if ((saved.flags & 16) != 0) details.convertStars = saved.convert_stars;
        details.canUpgrade = saved.can_upgrade || gift.can_upgrade;
        if ((saved.flags & 64) != 0) details.upgradeStars = saved.upgrade_stars;
        else if (gift.can_upgrade) details.upgradeStars = gift.upgrade_stars;
        details.limited = gift.limited;
        if (gift.limited) {
            details.availabilityRemains = gift.availability_remains;
            details.availabilityTotal = gift.availability_total;
        }
        if (unique) {
            details.availabilityTotal = gift.availability_total;
            details.availabilityIssued = gift.availability_issued;
        }
        TLRPC.Document document = preview(gift);
        if (document != null) {
            details.previewDocumentId = document.id;
            details.previewCacheKey = FileLoader.getAttachFileName(document);
        }
        if (!saved.name_hidden && sender != 0) {
            if (sender > 0) {
                TLRPC.User user = MessagesController.getInstance(account).getUser(sender);
                if (user != null) {
                    details.senderName = ContactsController.formatName(user.first_name, user.last_name);
                    String username = UserObject.getPublicUsername(user);
                    details.senderUsername = username == null ? "" : username;
                }
            } else {
                TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-sender);
                if (chat != null) {
                    details.senderName = chat.title == null ? "" : chat.title;
                    details.senderUsername = chat.username == null ? "" : chat.username;
                }
            }
        }
        if (saved.message != null) {
            details.text = saved.message.text == null ? "" : saved.message.text;
            details.entities = serialize(saved.message);
        }
        details.snapshot = snapshot(saved);
        details.savedGiftTl = ProfileGiftArchiveTl.serialize(saved);
        details.savedGiftVersion = details.savedGiftTl.length == 0 ? 0 : ProfileGiftArchiveTl.FORMAT_VERSION;
        return new ProfileGiftArchiveReconciler.Entry(key(owner, saved), gift.title, gift.slug,
                saved.name_hidden, 0, 0, saved.date, sender, "", 0, details);
    }

    private static byte[] serialize(TLObject object) {
        SerializedData output = new SerializedData();
        try {
            object.serializeToStream(output);
            return output.toByteArray();
        } catch (RuntimeException invalid) {
            return new byte[0];
        } finally {
            output.cleanup();
        }
    }

    private static byte[] snapshot(TL_stars.SavedStarGift saved) {
        byte[] encoded = serialize(saved);
        if (encoded.length == 0) return encoded;
        SerializedData input = new SerializedData(encoded);
        try {
            TL_stars.SavedStarGift copy = TL_stars.SavedStarGift.TLdeserialize(input, input.readInt32(true), true);
            copy.from_id = null;
            copy.flags &= ~2;
            return serialize(copy);
        } catch (RuntimeException invalid) {
            return new byte[0];
        } finally {
            input.cleanup();
        }
    }
}
