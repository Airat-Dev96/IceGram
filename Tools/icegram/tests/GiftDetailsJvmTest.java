import java.util.Arrays;
import org.icegram.messenger.gifts.*;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.*;
import org.telegram.tgnet.tl.TL_stars;

public final class GiftDetailsJvmTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static TL_stars.SavedStarGift roundTrip(TL_stars.SavedStarGift saved) {
        SerializedData output = new SerializedData();
        saved.serializeToStream(output);
        SerializedData input = new SerializedData(output.toByteArray());
        TL_stars.SavedStarGift copy = TL_stars.SavedStarGift.TLdeserialize(input, input.readInt32(true), true);
        check(input.remaining() == 0, "whole saved-gift TL consumed");
        return copy;
    }

    private static TL_stars.SavedStarGift fixture(boolean unique, int senderState) {
        TL_stars.TL_savedStarGift saved = new TL_stars.TL_savedStarGift();
        saved.gift = unique ? new TL_stars.TL_starGiftUnique() : new TL_stars.TL_starGift();
        TL_stars.StarGift gift = saved.gift;
        gift.id = unique ? 801 : 701;
        gift.title = unique ? "Collectible 🎁" : "Regular 🎁";
        gift.slug = unique ? "collectible-42" : null;
        gift.num = unique ? 42 : 0;
        gift.stars = 50;
        gift.convert_stars = 25;
        gift.limited = !unique;
        gift.can_upgrade = !unique;
        gift.upgrade_stars = 500;
        gift.availability_remains = 10;
        gift.availability_total = 100;
        gift.availability_issued = 90;
        if (!unique) gift.flags |= 32;
        TLRPC.Document document = new TLRPC.Document(); document.id = 778;
        if (unique) {
            TL_stars.starGiftAttributeModel model = new TL_stars.starGiftAttributeModel();
            model.document = document; model.name = "Model";
            model.rarity = new TL_stars.StarGiftAttributeRarity();
            gift.attributes.add(model);
        } else gift.sticker = document;
        saved.date = 1700000000;
        saved.flags = 4 | 16 | 64 | 2048;
        saved.saved_id = 500;
        saved.convert_stars = 23;
        saved.can_upgrade = true;
        saved.upgrade_stars = 100;
        saved.refunded = true; saved.unsaved = true;
        saved.message = new TLRPC.TL_textWithEntities();
        saved.message.text = "  Gift\nтекст 🎁  ";
        TLRPC.TL_messageEntityBold bold = new TLRPC.TL_messageEntityBold();
        bold.offset = 2; bold.length = 4; saved.message.entities.add(bold);
        saved.name_hidden = senderState == 1;
        if (senderState != 2) {
            saved.flags |= 2;
            TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser(); peer.user_id = 42;
            saved.from_id = peer;
        }
        return roundTrip(saved);
    }

    public static void main(String[] args) {
        MessagesController.user.first_name = "Local"; MessagesController.user.last_name = "Name";
        MessagesController.user.username = "local_user";
        int count = 0;
        for (boolean unique : new boolean[]{false, true}) {
            for (int state = 0; state < 3; state++) {
                TL_stars.SavedStarGift saved = fixture(unique, state);
                MessagesController.lookups = 0;
                ProfileGiftArchiveReconciler.Entry entry = ProfileGiftArchiveCapture.capture(0, 100, saved);
                ProfileGiftArchiveDetails details = entry.details;
                check(details.type.equals(unique ? "unique" : "ordinary"), "gift type");
                check(details.number == (unique ? 42 : 0), "unique instance number");
                check(details.stars == (unique ? -1 : 50), "price absent for unique is not fabricated");
                check(details.convertStars == 23, "saved conversion amount overrides catalog amount");
                check(details.canUpgrade && details.upgradeStars == 100, "upgrade fields");
                check(details.availabilityTotal == 100, "availability total");
                check(unique ? details.availabilityIssued == 90 : details.availabilityRemains == 10, "availability count");
                check(details.previewDocumentId == 778 && details.previewCacheKey.equals("778.tgs"), "preview document/cache reference");
                check(entry.giftDate == 1700000000, "date");
                check(details.text.equals(saved.message.text), "exact text including whitespace/emoji/newline");
                SerializedData textInput = new SerializedData(details.entities);
                TLRPC.TL_textWithEntities text = TLRPC.TL_textWithEntities.TLdeserialize(textInput, textInput.readInt32(true), true);
                check(text.text.equals(saved.message.text) && text.entities.size() == 1, "entities retained");
                check(text.entities.get(0).offset == 2 && text.entities.get(0).length == 4, "entity positions retained");
                check(details.snapshot.length > 0, "full TL snapshot retained");
                SerializedData snapshotInput = new SerializedData(details.snapshot);
                TL_stars.SavedStarGift snapshot = TL_stars.SavedStarGift.TLdeserialize(snapshotInput, snapshotInput.readInt32(true), true);
                check(snapshot.from_id == null && (snapshot.flags & 2) == 0, "raw snapshots never retain sender peer");
                check(snapshot.refunded && snapshot.unsaved && snapshot.message.text.equals(saved.message.text), "remaining server fields retained");
                check(saved.from_id != null || state == 2, "source response not mutated");
                check(entry.senderHidden == (state == 1), "hidden is not unknown");
                check(entry.senderId == (state == 0 ? 42 : 0), "sender id privacy");
                check(MessagesController.lookups == (state == 0 ? 1 : 0), "no hidden/unknown sender cache lookup");
                check(state == 0 ? details.senderUsername.equals("local_user") : details.senderUsername.isEmpty(), "sender snapshot privacy");
                check(entry.giftKey.equals("saved:500"), "stable saved key");
                check(Arrays.equals(details.entities, entry.details.forSender(true).entities), "privacy copy preserves gift text");
                count++;
            }
        }
        TL_stars.SavedStarGift regular = fixture(false, 2);
        regular.saved_id = 0; regular.flags &= ~(2048 | 32);
        regular.gift.flags &= ~32; regular.gift.title = null;
        regular = roundTrip(regular);
        ProfileGiftArchiveReconciler.Entry noIds = ProfileGiftArchiveCapture.capture(0, 100, regular);
        check(!noIds.giftKey.isEmpty() && noIds.title.isEmpty(), "regular gift with no ids/title/num/slug archived");
        check(noIds.giftKey.equals(ProfileGiftArchiveCapture.capture(0, 100, regular).giftKey), "repeat observation stable");
        TL_stars.StarGift legacy = new TL_stars.TL_starGift_layer219();
        legacy.id = 123; legacy.sticker = regular.gift.sticker; legacy.stars = 50; legacy.convert_stars = 25;
        regular.gift = legacy;
        check(ProfileGiftArchiveCapture.capture(0, 100, roundTrip(regular)).details.stars == 50, "legacy regular TL subclass");
        System.out.println("PASS: " + count + " production TL roundtrips (ordinary/unique × open/hidden/unknown), capture details/entities/privacy, id-free fallback and legacy subtype");
    }
}
