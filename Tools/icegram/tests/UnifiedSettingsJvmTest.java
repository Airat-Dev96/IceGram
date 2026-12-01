import android.content.SharedPreferences;
import org.icegram.messenger.IcegramConfig;
import org.icegram.messenger.SettingsSearchMatcher;
import org.icegram.messenger.UnifiedSettingsBackup;
import org.icegram.messenger.icecore.IcecoreConfig;
import org.icegram.messenger.icecore.IcecoreLabConfig;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import java.util.HashSet;
import java.util.Set;

public final class UnifiedSettingsJvmTest {
    private static int assertions;
    private static void check(boolean value, String label) {
        assertions++;
        if (!value) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("icegram", 0);
        if (args[0].equals("seed")) {
            preferences.edit().putBoolean("ayugram_ghost_mode", true).putBoolean("ayugram_message_history", true)
                    .putBoolean("icegram_hide_typing", false).putBoolean("icegram_deleted_message_marking", true)
                    .putBoolean("icegram_deleted_projection", true).commit();
            IcegramConfig.setGhostModeExcluded(0, 42, true);
            IcegramConfig.setMessageHistoryExcluded(1, 42, true);
            IcecoreConfig.set(IcecoreConfig.Option.FORWARD_DATE, true);
            IcecoreLabConfig.set(IcecoreLabConfig.Flag.CACHE_LOOKUPS, true);
            System.out.println("PASS: legacy on-disk settings seeded by a separate JVM");
            return;
        }
        check(IcegramConfig.isOnlineHidden(), "legacy ghost fallback survives cold upgrade");
        check(!IcegramConfig.isTypingHidden(), "explicit false beats legacy true");
        check(IcegramConfig.areReadReceiptsHidden(), "read legacy fallback preserved");
        check(!IcegramConfig.areStoryViewsHidden(), "story default stays independent");
        check(IcegramConfig.isMessageHistoryEnabled(), "legacy history key preserved");
        check(IcegramConfig.isDeletedMessageMarkingEnabled() && IcegramConfig.isDeletedProjectionEnabled(), "deleted settings preserved");
        check(IcecoreConfig.enabled(IcecoreConfig.Option.FORWARD_DATE), "core cold restart preserved");
        check(IcecoreLabConfig.enabled(IcecoreLabConfig.Flag.CACHE_LOOKUPS), "lab cold restart preserved");
        check(IcegramConfig.isGhostModeDisabledForDialog(0, 42), "account zero ghost exception");
        check(!IcegramConfig.isGhostModeDisabledForDialog(1, 42), "other account ghost isolated");
        check(IcegramConfig.isMessageHistoryExcluded(1, 42), "account one history exception");
        check(!IcegramConfig.isMessageHistoryExcluded(0, 42), "account zero history isolated");
        UserConfig.getInstance(0).uid = 2000;
        check(!IcegramConfig.isGhostModeDisabledForDialog(0, 42), "different user in same slot isolated");
        UserConfig.getInstance(0).uid = 1000;
        IcegramConfig.setReadReceiptsHidden(false);
        check(!IcegramConfig.areReadReceiptsHidden(), "switch updates live cached value");
        IcegramConfig.reloadSettings();
        check(!IcegramConfig.areReadReceiptsHidden(), "switch persists after cache reload");
        IcegramConfig.setDeletedMessageMarkingEnabled(false);
        check(!IcegramConfig.isDeletedProjectionEnabled(), "projection dependency honored");
        IcegramConfig.setDeletedMessageMarkingEnabled(true);
        check(IcegramConfig.isDeletedProjectionEnabled(), "projection preference not erased by dependency");
        preferences.edit().putBoolean("icegram_hide_online", false).apply();
        IcegramConfig.reloadSettings();
        check(!IcegramConfig.isOnlineHidden(), "import reload sees stored values");
        for (String key : UnifiedSettingsBackup.ICEGRAM_KEYS.keySet()) {
            check(!key.contains("token") && !key.contains("subscription") && !key.startsWith("ghost_excluded")
                    && !key.startsWith("history_excluded") && !key.startsWith("ultra_"), "backup excludes secrets and account/snapshot state " + key);
        }
        check(UnifiedSettingsBackup.ICEGRAM_KEYS.containsKey("ayugram_message_history"), "backup keeps legacy history key");
        check(UnifiedSettingsBackup.ICEGRAM_KEYS.containsKey("icegram_deleted_projection"), "backup uses real deleted key");
        check(UnifiedSettingsBackup.validInteger("profile_gift_archive_limit", 250), "valid backup limit");
        check(!UnifiedSettingsBackup.validInteger("profile_gift_archive_limit", Integer.MAX_VALUE), "invalid backup limit rejected");
        Set<String> keys = new HashSet<>();
        for (IcecoreConfig.Option option : IcecoreConfig.Option.values()) check(keys.add(option.name()), "unique core key " + option);
        for (IcecoreLabConfig.Flag flag : IcecoreLabConfig.Flag.values()) check(keys.add(flag.key()), "unique lab key " + flag);
        check(SettingsSearchMatcher.matches("АЮГРАМ прочтение", "AyuGram Аюграм скрыть прочтение"), "Russian legacy search");
        check(SettingsSearchMatcher.matches("native heap", "Performance Lab Native Heap"), "English tokens");
        check(SettingsSearchMatcher.matches("счетчик", "Счётчик пересылок"), "Russian yo equivalence");
        check(SettingsSearchMatcher.matches("cache", "Cache Lab memory"), "cache keyword");
        check(!SettingsSearchMatcher.matches("xray cache", "Xray network diagnostics"), "all tokens required");
        check(SettingsSearchMatcher.matches("", "Privacy"), "blank category query");
        IcecoreConfig.reset();
        check(IcegramConfig.isMessageHistoryEnabled(), "only core reset preserves history");
        check(IcegramConfig.isGhostModeDisabledForDialog(0, 42), "only core reset preserves account exceptions");
        for (IcecoreLabConfig.Flag flag : IcecoreLabConfig.Flag.values()) check(!IcecoreLabConfig.enabled(flag), "core reset restores lab default " + flag);
        System.out.println("PASS: " + assertions + " unified settings assertions; actual Java config, disk restart, legacy migration, account isolation, search and backup schema");
    }
}
