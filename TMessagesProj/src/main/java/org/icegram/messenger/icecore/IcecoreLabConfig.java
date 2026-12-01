package org.icegram.messenger.icecore;

import org.telegram.messenger.R;
import java.util.EnumSet;

public final class IcecoreLabConfig {
    public enum Flag {
        MEMORY_SAMPLES("Performance", R.string.LabMemorySamples, R.string.LabMemorySamplesInfo),
        ROUTE_JOURNAL("Network", R.string.LabRouteJournal, R.string.LabRouteJournalInfo),
        MESSAGE_METRICS("Message", R.string.LabMessageMetrics, R.string.LabMessageMetricsInfo),
        CACHE_LOOKUPS("Cache", R.string.LabCacheLookups, R.string.LabCacheLookupsInfo),
        COMPACT_DIAGNOSTICS("UI", R.string.LabCompactDiagnostics, R.string.LabCompactDiagnosticsInfo);

        public final String category;
        public final int title;
        public final int description;
        public final boolean restartRequired = false;
        Flag(String category, int title, int description) {
            this.category = category;
            this.title = title;
            this.description = description;
        }
        public String key() { return "LAB_" + name(); }
    }

    private static volatile EnumSet<Flag> selected;
    private IcecoreLabConfig() {}

    public static synchronized void reload() {
        EnumSet<Flag> values = EnumSet.noneOf(Flag.class);
        for (Flag flag : Flag.values()) if (IcecoreConfig.preferences().getBoolean(flag.key(), false)) values.add(flag);
        selected = values;
        IcecoreLabDiagnostics.clear();
    }

    public static boolean enabled(Flag flag) {
        if (selected == null) reload();
        return selected.contains(flag);
    }

    public static synchronized void set(Flag flag, boolean value) {
        if (selected == null) reload();
        EnumSet<Flag> values = selected.clone();
        if (value) values.add(flag); else values.remove(flag);
        IcecoreConfig.preferences().edit().putBoolean(flag.key(), value).apply();
        selected = values;
        IcecoreLabDiagnostics.clear(flag);
    }

    public static void reset(Flag flag) { set(flag, false); }
}
