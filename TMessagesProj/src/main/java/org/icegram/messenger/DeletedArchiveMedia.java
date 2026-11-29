package org.icegram.messenger;

import java.util.Locale;

public final class DeletedArchiveMedia {
    public static final int NONE = 0;
    public static final int PHOTO = 1;
    public static final int VIDEO = 2;
    public static final int FILE = 3;
    private DeletedArchiveMedia() {
    }
    public static int type(String storedType, String path) {
        String kind = storedType == null ? "" : storedType.toLowerCase(Locale.ROOT);
        String name = path == null ? "" : path.toLowerCase(Locale.ROOT);
        if (kind.contains("photo") || name.matches(".*\\.(jpg|jpeg|png|webp|heic)$")) return PHOTO;
        if (kind.contains("video") || name.matches(".*\\.(mp4|mkv|webm|mov)$")) return VIDEO;
        if (kind.isEmpty() || kind.contains("empty")) return NONE;
        return FILE;
    }
}
