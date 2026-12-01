package org.icegram.messenger;

import java.util.Map;

public final class UnifiedSettingsBackup {
    public static final String ICEGRAM = "icegram";
    public static final String ICECORE = "icecore";
    public static final Map<String, Class<?>> ICEGRAM_KEYS = Map.ofEntries(
            Map.entry("compact_image_cache", Boolean.class), Map.entry("lazy_widgets", Boolean.class),
            Map.entry("ayugram_ghost_mode", Boolean.class), Map.entry("icegram_hide_online", Boolean.class),
            Map.entry("icegram_hide_typing", Boolean.class), Map.entry("icegram_hide_read_receipts", Boolean.class),
            Map.entry("icegram_hide_story_views", Boolean.class), Map.entry("icegram_read_on_send", Boolean.class),
            Map.entry("icegram_silent_send", Boolean.class), Map.entry("ayugram_message_history", Boolean.class),
            Map.entry("icegram_deleted_message_marking", Boolean.class), Map.entry("icegram_deleted_projection", Boolean.class),
            Map.entry("hide_channel_sponsored_messages", Boolean.class), Map.entry("hide_proxy_sponsor", Boolean.class),
            Map.entry("profile_gift_archive_enabled", Boolean.class), Map.entry("profile_gift_archive_native_view", Boolean.class),
            Map.entry("profile_gift_archive_limit", Integer.class), Map.entry("profile_gift_archive_total_limit", Integer.class),
            Map.entry("profile_gift_archive_delete_after_days", Integer.class), Map.entry("statistics_enabled", Boolean.class)
    );
    private UnifiedSettingsBackup() {}

    public static boolean validInteger(String key, int value) {
        return switch (key) {
            case "profile_gift_archive_limit" -> value == 25 || value == 50 || value == 100 || value == 250 || value == 500;
            case "profile_gift_archive_total_limit" -> value == 100 || value == 250 || value == 500 || value == 1000 || value == 2500;
            case "profile_gift_archive_delete_after_days" -> value == 0 || value == 30 || value == 90 || value == 180 || value == 365;
            default -> false;
        };
    }
}
