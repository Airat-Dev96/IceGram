package org.icegram.messenger.gifts;

import java.util.Arrays;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.tl.TL_stars;

public final class ProfileGiftArchiveTl {
    public static final int FORMAT_VERSION = 1;
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private ProfileGiftArchiveTl() {
    }

    public static byte[] serialize(TL_stars.SavedStarGift gift) {
        SerializedData output = null;
        try {
            if (gift == null || gift.gift == null) return new byte[0];
            output = new SerializedData();
            gift.serializeToStream(output);
            return output.length() > MAX_BYTES ? new byte[0] : output.toByteArray();
        } catch (Exception invalid) {
            return new byte[0];
        } finally {
            if (output != null) output.cleanup();
        }
    }

    public static TL_stars.SavedStarGift deserialize(byte[] blob, int version) {
        if (version != FORMAT_VERSION || blob == null || blob.length < 8 || blob.length > MAX_BYTES) return null;
        SerializedData input = null;
        try {
            input = new SerializedData(blob);
            TL_stars.SavedStarGift gift = TL_stars.SavedStarGift.TLdeserialize(input, input.readInt32(true), true);
            if (gift == null || gift.gift == null || input.remaining() != 0) return null;
            return Arrays.equals(blob, serialize(gift)) ? gift : null;
        } catch (Exception invalid) {
            return null;
        } finally {
            if (input != null) input.cleanup();
        }
    }
}
