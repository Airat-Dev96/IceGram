/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger.gifts;

public final class ProfileGiftArchiveDiagnostic {
    public enum Source {
        TAB_LIST("TAB_LIST"), USER_FULL("USER_FULL"), OTHER("OTHER");
        public final String code;
        Source(String code) { this.code = code; }
        public static Source fromCode(String code) {
            for (Source value : values()) if (value.code.equals(code)) return value;
            return OTHER;
        }
    }

    public enum Cache {
        SERVER("SERVER"), CLIENT("CLIENT_CACHE"), UNKNOWN("UNKNOWN");
        public final String code;
        Cache(String code) { this.code = code; }
        public static Cache fromCode(String code) {
            for (Cache value : values()) if (value.code.equals(code)) return value;
            return UNKNOWN;
        }
    }

    public enum Reason {
        INCOMPLETE_PAGINATION("INCOMPLETE_PAGINATION"), ERROR("ERROR"),
        CACHED_RESPONSE("CACHED_RESPONSE"), TAB_NOT_LOADED("TAB_NOT_LOADED"),
        OPTION_OFF("OPTION_OFF"), AGE_BLOCKED("AGE_BLOCKED"),
        NOT_VISITED_BEFORE("NOT_VISITED_BEFORE"), NO_DIFF("NO_DIFF");
        public final String code;
        Reason(String code) { this.code = code; }
        public static Reason fromCode(String code) {
            for (Reason value : values()) if (value.code.equals(code)) return value;
            return null;
        }
    }

    public final boolean optionEnabled;
    public final long collectedAt;
    public final Source source;
    public final int responseGiftCount;
    public final boolean paginationComplete;
    public final Cache cache;
    public final Reason reason;
    public final boolean missingMarked;
    public final int visibleCount;
    public final int missingCount;

    public ProfileGiftArchiveDiagnostic(boolean optionEnabled, long collectedAt, Source source,
            int responseGiftCount, boolean paginationComplete, Cache cache, Reason reason,
            boolean missingMarked, int visibleCount, int missingCount) {
        this.optionEnabled = optionEnabled;
        this.collectedAt = Math.max(0, collectedAt);
        this.source = source == null ? Source.OTHER : source;
        this.responseGiftCount = Math.max(0, responseGiftCount);
        this.paginationComplete = paginationComplete;
        this.cache = cache == null ? Cache.UNKNOWN : cache;
        this.reason = reason;
        this.missingMarked = missingMarked;
        this.visibleCount = Math.max(0, visibleCount);
        this.missingCount = Math.max(0, missingCount);
    }

    public static Reason decision(boolean optionEnabled, boolean ageBlocked, boolean cached,
            boolean requestSucceeded, boolean tabLoaded, boolean paginationComplete,
            boolean previouslyVisited, boolean missingDifference) {
        if (!optionEnabled) return Reason.OPTION_OFF;
        if (ageBlocked) return Reason.AGE_BLOCKED;
        if (cached) return Reason.CACHED_RESPONSE;
        if (!requestSucceeded) return Reason.ERROR;
        if (!tabLoaded) return Reason.TAB_NOT_LOADED;
        if (!paginationComplete) return Reason.INCOMPLETE_PAGINATION;
        if (!previouslyVisited) return Reason.NOT_VISITED_BEFORE;
        return missingDifference ? null : Reason.NO_DIFF;
    }
}
