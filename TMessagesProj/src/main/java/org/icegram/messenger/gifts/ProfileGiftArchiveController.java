/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger.gifts;

import android.os.Process;
import org.icegram.messenger.IcegramConfig;
import org.icegram.messenger.IcegramStatistics;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.Stars.StarsController;
import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;

public final class ProfileGiftArchiveController {
    private static final DispatchQueue QUEUE = new DispatchQueue("gift-archive", true, Process.THREAD_PRIORITY_BACKGROUND);
    private static final HashMap<String, Runnable> PENDING = new HashMap<>();
    private static final HashMap<String, Long> LAST_FORCED_REFRESH = new HashMap<>();
    private static final long FORCED_REFRESH_INTERVAL_MS = 180_000L;
    public interface Listener {
        void onArchiveChanged(int account, long owner);
    }
    private static final ArrayList<Listener> LISTENERS = new ArrayList<>();

    public static void addListener(Listener listener) {
        if (!LISTENERS.contains(listener)) LISTENERS.add(listener);
    }

    public static void removeListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    private static void notifyChanged(int account, long owner) {
        AndroidUtilities.runOnUIThread(() -> {
            for (Listener listener : new ArrayList<>(LISTENERS)) listener.onArchiveChanged(account, owner);
        });
    }

    public static void onSettingsChanged() {
        if (!IcegramConfig.isProfileGiftArchiveEnabled()) QUEUE.postRunnable(() -> cancelPending(""));
        notifyChanged(-1, 0);
    }

    public static String giftKey(TL_stars.SavedStarGift saved) {
        if (saved == null || saved.gift == null) return "";
        if (saved.saved_id > 0) return "saved:" + saved.saved_id;
        if (saved.msg_id > 0) return "message:" + saved.msg_id;
        if (saved.gift instanceof TL_stars.TL_starGiftUnique && saved.gift.id > 0) return "unique:" + saved.gift.id;
        return "";
    }

    private ProfileGiftArchiveController() {
    }

    private static void safely(Runnable task) {
        try {
            if (ApplicationLoader.applicationContext != null) task.run();
        } catch (RuntimeException ignored) {
        }
    }

    public static void onProfileGiftsLoaded(int account, long owner, StarsController.GiftsList list) {
        if (list == null || owner <= 0 || list.dialogId != owner || list.isCollection) return;
        final boolean enabledAtResponse = IcegramConfig.isProfileGiftArchiveEnabled();
        final boolean successful = list.lastLoadSucceeded;
        final boolean cacheKnown = list.lastResponseOriginKnown;
        final boolean cached = cacheKnown && list.lastResponseFromCache;
        boolean complete = list.canAppendArchivedGifts();
        final boolean completeBeforeValidation = complete;
        final boolean knownMinor = isKnownMinor(account, owner);
        final int responseGiftCount = list.lastResponseGiftCount;
        final long identity = UserConfig.getInstance(account).getClientUserId();
        if (!enabledAtResponse) {
            QUEUE.postRunnable(() -> safely(() -> saveDiagnostic(account, identity, owner, false,
                    ProfileGiftArchiveDiagnostic.Source.TAB_LIST, responseGiftCount, completeBeforeValidation,
                    cacheKnown ? (cached ? ProfileGiftArchiveDiagnostic.Cache.CLIENT : ProfileGiftArchiveDiagnostic.Cache.SERVER)
                            : ProfileGiftArchiveDiagnostic.Cache.UNKNOWN,
                    ProfileGiftArchiveDiagnostic.Reason.OPTION_OFF, false)));
            return;
        }
        ArrayList<ProfileGiftArchiveReconciler.Entry> observed = new ArrayList<>();
        ArrayList<TLRPC.Document> previews = new ArrayList<>();
        java.util.HashSet<String> observedKeys = new java.util.HashSet<>();
        if (successful && !cached) {
            for (TL_stars.SavedStarGift saved : list.gifts) {
                if (saved == null || saved.gift == null) {
                    complete = false;
                    continue;
                }
                if (!ProfileGiftArchivePolicy.shouldArchiveGift(!saved.unsaved, saved.refunded)) continue;
                String key = giftKey(saved);
                if (key.isEmpty()) {
                    complete = false;
                    continue;
                }
                if (!observedKeys.add(key)) complete = false;
                long sender = saved.name_hidden || saved.from_id == null ? 0 : org.telegram.messenger.MessageObject.getPeerId(saved.from_id);
                observed.add(new ProfileGiftArchiveReconciler.Entry(key, org.telegram.ui.Stars.StarGiftSheet.getGiftName(saved.gift), "", saved.name_hidden,
                        0, 0, saved.date, sender, "", 0));
                previews.add(saved.gift.sticker);
            }
        }
        final boolean full = complete;
        final String pendingKey = account + ":" + owner;
        QUEUE.postRunnable(() -> {
            Runnable old = PENDING.remove(pendingKey);
            if (old != null) QUEUE.cancelRunnable(old);
            Runnable batch = () -> {
                PENDING.remove(pendingKey);
                if (identity == 0 || UserConfig.getInstance(account).getClientUserId() != identity) return;
                safely(() -> {
                    boolean enabled = enabledAtResponse && IcegramConfig.isProfileGiftArchiveEnabled();
                    List<ProfileGiftArchiveReconciler.Entry> existing = ProfileGiftArchiveStore.loadEntries(
                            ApplicationLoader.applicationContext, identity, owner,
                            IcegramConfig.getProfileGiftArchiveDeleteAfterDays(), IcegramConfig.getProfileGiftArchiveLimit(),
                            IcegramConfig.getProfileGiftArchiveTotalLimit(), System.currentTimeMillis() / 1000L);
                    boolean previouslyVisited = !existing.isEmpty() || ProfileGiftArchiveStore.loadDiagnostic(
                            ApplicationLoader.applicationContext, identity, owner) != null;
                    if (enabled && successful && !cached && !existing.isEmpty()) {
                        synchronized (LAST_FORCED_REFRESH) {
                            LAST_FORCED_REFRESH.put(refreshKey(account, identity, owner), System.currentTimeMillis());
                        }
                    }
                    boolean missingDifference = hasMissingDifference(existing, observed);
                    ProfileGiftArchiveDiagnostic.Reason reason = ProfileGiftArchiveDiagnostic.decision(
                            enabled, knownMinor, cached, successful, true, full, previouslyVisited, missingDifference);
                    boolean missingMarked = false;
                    if (!enabled) {
                        reason = ProfileGiftArchiveDiagnostic.Reason.OPTION_OFF;
                    } else if (knownMinor) {
                        ProfileGiftArchiveStore.clearProfile(ApplicationLoader.applicationContext, identity, owner);
                        reason = ProfileGiftArchiveDiagnostic.Reason.AGE_BLOCKED;
                    } else if (eligibility(account, owner) < 0) {
                        ProfileGiftArchiveStore.clearProfile(ApplicationLoader.applicationContext, identity, owner);
                        return;
                    } else if (cached) {
                        reason = ProfileGiftArchiveDiagnostic.Reason.CACHED_RESPONSE;
                    } else if (!successful) {
                        reason = ProfileGiftArchiveDiagnostic.Reason.ERROR;
                    } else {
                        ArrayList<ProfileGiftArchiveReconciler.Entry> entries = new ArrayList<>();
                        for (int index = 0; index < observed.size(); index++) {
                            ProfileGiftArchiveReconciler.Entry entry = observed.get(index);
                            String path = "";
                            TLRPC.Document preview = previews.get(index);
                            if (preview != null) {
                                File cachedFile = FileLoader.getInstance(account).getPathToAttach(preview, true);
                                if (cachedFile.isFile()) path = cachedFile.getAbsolutePath();
                            }
                            entries.add(new ProfileGiftArchiveReconciler.Entry(entry.giftKey, entry.title, "",
                                    entry.senderHidden, 0, 0, entry.giftDate, entry.senderId, path, 0));
                        }
                        int days = IcegramConfig.getProfileGiftArchiveDeleteAfterDays();
                        ProfileGiftArchiveStore.applySnapshot(ApplicationLoader.applicationContext, identity, owner,
                                entries, full, days, IcegramConfig.getProfileGiftArchiveLimit(),
                                IcegramConfig.getProfileGiftArchiveTotalLimit(), System.currentTimeMillis() / 1000L);
                        if (!existing.isEmpty() || !entries.isEmpty()) {
                            synchronized (LAST_FORCED_REFRESH) {
                                LAST_FORCED_REFRESH.put(refreshKey(account, identity, owner), System.currentTimeMillis());
                            }
                        }
                        missingMarked = full && missingDifference;
                    }
                    ProfileGiftArchiveDiagnostic.Cache cache = !cacheKnown ? ProfileGiftArchiveDiagnostic.Cache.UNKNOWN
                            : cached ? ProfileGiftArchiveDiagnostic.Cache.CLIENT
                            : successful ? ProfileGiftArchiveDiagnostic.Cache.SERVER : ProfileGiftArchiveDiagnostic.Cache.UNKNOWN;
                    saveDiagnostic(account, identity, owner, enabledAtResponse, ProfileGiftArchiveDiagnostic.Source.TAB_LIST,
                            responseGiftCount, full, cache, reason, missingMarked);
                });
            };
            PENDING.put(pendingKey, batch);
            QUEUE.postRunnable(batch, 1500);
        });
    }

    private static boolean hasMissingDifference(List<ProfileGiftArchiveReconciler.Entry> existing,
            List<ProfileGiftArchiveReconciler.Entry> observed) {
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (ProfileGiftArchiveReconciler.Entry entry : observed) seen.add(entry.giftKey);
        for (ProfileGiftArchiveReconciler.Entry entry : existing) {
            if (!entry.isMissing() && !seen.contains(entry.giftKey)) return true;
        }
        return false;
    }

    private static boolean isKnownMinor(int account, long owner) {
        TLRPC.UserFull full = MessagesController.getInstance(account).getUserFull(owner);
        return full != null && full.birthday != null && (full.birthday.flags & 1) != 0
                && ProfileGiftArchivePolicy.isKnownMinor(full.birthday.year, full.birthday.month,
                        full.birthday.day, LocalDate.now());
    }

    private static boolean isKnownMinor(TLRPC.UserFull full) {
        return full != null && full.birthday != null && (full.birthday.flags & 1) != 0
                && ProfileGiftArchivePolicy.isKnownMinor(full.birthday.year, full.birthday.month,
                        full.birthday.day, LocalDate.now());
    }

    public static void onUserFullLoaded(int account, TLRPC.UserFull full) {
        if (full == null || full.id <= 0) return;
        final long owner = full.id;
        final long identity = UserConfig.getInstance(account).getClientUserId();
        final boolean enabled = IcegramConfig.isProfileGiftArchiveEnabled();
        final boolean ageBlocked = isKnownMinor(full);
        TLRPC.User user = full.user != null ? full.user : MessagesController.getInstance(account).getUser(owner);
        final boolean restricted = user != null && (user.restricted || user.restriction_reason != null && !user.restriction_reason.isEmpty());
        final boolean hasGiftCount = (full.flags2 & (1 << 8)) != 0;
        final int count = hasGiftCount ? Math.max(0, full.stargifts_count) : 0;
        StarsController.GiftsList list = StarsController.getInstance(account).getProfileGiftsList(owner, false);
        final boolean tabLoaded = list != null && list.lastLoadSucceeded;
        final boolean cachedList = list != null && list.lastResponseFromCache;
        final boolean paginationComplete = list != null && list.canAppendArchivedGifts();
        QUEUE.postRunnable(() -> {
            if (identity == 0 || UserConfig.getInstance(account).getClientUserId() != identity) return;
            safely(() -> {
                long now = System.currentTimeMillis() / 1000L;
                List<ProfileGiftArchiveReconciler.Entry> existing = ProfileGiftArchiveStore.loadEntries(
                        ApplicationLoader.applicationContext, identity, owner,
                        IcegramConfig.getProfileGiftArchiveDeleteAfterDays(), IcegramConfig.getProfileGiftArchiveLimit(),
                        IcegramConfig.getProfileGiftArchiveTotalLimit(), now);
                ProfileGiftArchiveDiagnostic previous = ProfileGiftArchiveStore.loadDiagnostic(
                        ApplicationLoader.applicationContext, identity, owner);
                int visibleBefore = 0;
                for (ProfileGiftArchiveReconciler.Entry entry : existing) if (!entry.isMissing()) visibleBefore++;
                boolean visitedBefore = !existing.isEmpty() || previous != null;
                if (!visitedBefore) return;
                ProfileGiftArchiveDiagnostic.Reason reason;
                boolean missingMarked = false;
                boolean emptyList = !hasGiftCount || count == 0;
                StarsController.GiftsList currentList = StarsController.getInstance(account).getProfileGiftsList(owner, false);
                if (currentList != null) currentList.archiveEmptyConfirmedAt = 0;
                if (!enabled || !IcegramConfig.isProfileGiftArchiveEnabled()) {
                    reason = ProfileGiftArchiveDiagnostic.Reason.OPTION_OFF;
                } else if (ageBlocked) {
                    ProfileGiftArchiveStore.clearProfile(ApplicationLoader.applicationContext, identity, owner);
                    reason = ProfileGiftArchiveDiagnostic.Reason.AGE_BLOCKED;
                } else if (restricted) {
                    ProfileGiftArchiveStore.clearProfile(ApplicationLoader.applicationContext, identity, owner);
                    return;
                } else if (ProfileGiftArchivePolicy.canMarkEmptyFromUserFull(enabled, ageBlocked,
                        owner != identity, true, false, emptyList, false, visibleBefore > 0, now, now)) {
                    ProfileGiftArchiveStore.applySnapshot(ApplicationLoader.applicationContext, identity, owner,
                            new ArrayList<>(), true, IcegramConfig.getProfileGiftArchiveDeleteAfterDays(),
                            IcegramConfig.getProfileGiftArchiveLimit(), IcegramConfig.getProfileGiftArchiveTotalLimit(), now);
                    reason = null;
                    missingMarked = true;
                    if (currentList != null) currentList.archiveEmptyConfirmedAt = System.currentTimeMillis();
                } else if (!visitedBefore) {
                    reason = ProfileGiftArchiveDiagnostic.Reason.NOT_VISITED_BEFORE;
                } else if (!emptyList && !tabLoaded) {
                    reason = ProfileGiftArchiveDiagnostic.Reason.TAB_NOT_LOADED;
                } else if (!emptyList && cachedList) {
                    reason = ProfileGiftArchiveDiagnostic.Reason.CACHED_RESPONSE;
                } else if (!emptyList && !paginationComplete) {
                    reason = ProfileGiftArchiveDiagnostic.Reason.INCOMPLETE_PAGINATION;
                } else {
                    reason = ProfileGiftArchiveDiagnostic.Reason.NO_DIFF;
                }
                saveDiagnostic(account, identity, owner, enabled, ProfileGiftArchiveDiagnostic.Source.USER_FULL,
                        previous == null ? 0 : previous.responseGiftCount,
                        previous != null && previous.paginationComplete,
                        ProfileGiftArchiveDiagnostic.Cache.SERVER, reason, missingMarked);
                if (enabled && !ageBlocked && !restricted && owner != identity && visibleBefore > 0) {
                    AndroidUtilities.runOnUIThread(() -> forceFreshProfileGifts(account, owner, identity));
                }
            });
        });
    }

    private static String refreshKey(int account, long identity, long owner) {
        return account + ":" + identity + ":" + owner;
    }

    public static boolean isForcedRefreshActive(int account, long owner) {
        if (!IcegramConfig.isProfileGiftArchiveEnabled()) return false;
        String key = refreshKey(account, UserConfig.getInstance(account).getClientUserId(), owner);
        synchronized (LAST_FORCED_REFRESH) {
            Long started = LAST_FORCED_REFRESH.get(key);
            return started != null && System.currentTimeMillis() - started < FORCED_REFRESH_INTERVAL_MS;
        }
    }

    public static void requestFreshProfileGifts(int account, long owner) {
        if (owner <= 0 || !IcegramConfig.isProfileGiftArchiveEnabled()) return;
        long identity = UserConfig.getInstance(account).getClientUserId();
        AndroidUtilities.runOnUIThread(() -> forceFreshProfileGifts(account, owner, identity));
    }

    private static void forceFreshProfileGifts(int account, long owner, long identity) {
        if (!IcegramConfig.isProfileGiftArchiveEnabled() || identity == 0
                || UserConfig.getInstance(account).getClientUserId() != identity) return;
        String key = refreshKey(account, identity, owner);
        long now = System.currentTimeMillis();
        synchronized (LAST_FORCED_REFRESH) {
            Long last = LAST_FORCED_REFRESH.get(key);
            if (last != null && now - last < FORCED_REFRESH_INTERVAL_MS) return;
        }
        StarsController.GiftsList list = StarsController.getInstance(account).getProfileGiftsList(owner, false);
        if (list != null && (list.loading || list.lastLoadSucceeded && now - list.lastLoadCompletedAt < FORCED_REFRESH_INTERVAL_MS)) {
            synchronized (LAST_FORCED_REFRESH) { LAST_FORCED_REFRESH.put(key, now); }
            return;
        }
        synchronized (LAST_FORCED_REFRESH) { LAST_FORCED_REFRESH.put(key, now); }
        if (list == null) StarsController.getInstance(account).getProfileGiftsList(owner, true);
        else list.invalidate(true);
    }

    private static void saveDiagnostic(int account, long identity, long owner, boolean optionEnabled,
            ProfileGiftArchiveDiagnostic.Source source, int responseGiftCount, boolean paginationComplete,
            ProfileGiftArchiveDiagnostic.Cache cache, ProfileGiftArchiveDiagnostic.Reason reason,
            boolean missingMarked) {
        if (identity == 0 || UserConfig.getInstance(account).getClientUserId() != identity) return;
        long now = System.currentTimeMillis() / 1000L;
        List<ProfileGiftArchiveReconciler.Entry> entries = ProfileGiftArchiveStore.loadEntries(
                ApplicationLoader.applicationContext, identity, owner, IcegramConfig.getProfileGiftArchiveDeleteAfterDays(),
                IcegramConfig.getProfileGiftArchiveLimit(), IcegramConfig.getProfileGiftArchiveTotalLimit(), now);
        int visible = 0;
        int missing = 0;
        for (ProfileGiftArchiveReconciler.Entry entry : entries) {
            if (entry.isMissing()) missing++;
            else visible++;
        }
        ProfileGiftArchiveStore.saveDiagnostic(ApplicationLoader.applicationContext, identity, owner,
                new ProfileGiftArchiveDiagnostic(optionEnabled, now, source, responseGiftCount,
                        paginationComplete, cache, reason, missingMarked, visible, missing));
        if (reason != null) incrementDiagnosticCounter(reason);
        notifyChanged(account, owner);
    }

    private static void incrementDiagnosticCounter(ProfileGiftArchiveDiagnostic.Reason reason) {
        IcegramStatistics.Event event;
        switch (reason) {
            case INCOMPLETE_PAGINATION: event = IcegramStatistics.Event.GIFT_ARCHIVE_INCOMPLETE_PAGINATION; break;
            case ERROR: event = IcegramStatistics.Event.GIFT_ARCHIVE_ERROR; break;
            case CACHED_RESPONSE: event = IcegramStatistics.Event.GIFT_ARCHIVE_CACHED_RESPONSE; break;
            case TAB_NOT_LOADED: event = IcegramStatistics.Event.GIFT_ARCHIVE_TAB_NOT_LOADED; break;
            case OPTION_OFF: event = IcegramStatistics.Event.GIFT_ARCHIVE_OPTION_OFF; break;
            case AGE_BLOCKED: event = IcegramStatistics.Event.GIFT_ARCHIVE_AGE_BLOCKED; break;
            case NOT_VISITED_BEFORE: event = IcegramStatistics.Event.GIFT_ARCHIVE_NOT_VISITED_BEFORE; break;
            case NO_DIFF: event = IcegramStatistics.Event.GIFT_ARCHIVE_NO_DIFF; break;
            default: return;
        }
        IcegramStatistics.increment(event);
    }

    public static boolean canShowProfileArchive(int account, long owner) {
        return owner > 0 && UserConfig.getInstance(account).getClientUserId() != 0 && eligibility(account, owner) >= 0;
    }

    public static boolean giftsNotDisplayed(int account, long owner) {
        TLRPC.UserFull full = MessagesController.getInstance(account).getUserFull(owner);
        return full != null && !full.display_gifts_button && full.stargifts_count == 0;
    }

    private static int eligibility(int account, long owner) {
        TLRPC.User user = MessagesController.getInstance(account).getUser(owner);
        TLRPC.UserFull full = MessagesController.getInstance(account).getUserFull(owner);
        if (user != null && (user.restricted || !user.restriction_reason.isEmpty())) return -1;
        if (full != null && full.birthday != null && ProfileGiftArchivePolicy.isKnownMinor(
                full.birthday.year, full.birthday.month, full.birthday.day, LocalDate.now())) return -1;
        return 1;
    }

    public static void loadProfiles(int account, Consumer<List<ProfileGiftArchiveStore.ProfileSummary>> callback) {
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            ArrayList<ProfileGiftArchiveStore.ProfileSummary> stored = new ArrayList<>();
            safely(() -> stored.addAll(ProfileGiftArchiveStore.loadProfiles(ApplicationLoader.applicationContext, identity,
                    IcegramConfig.getProfileGiftArchiveDeleteAfterDays(), IcegramConfig.getProfileGiftArchiveLimit(),
                    IcegramConfig.getProfileGiftArchiveTotalLimit(), System.currentTimeMillis() / 1000L)));
            AndroidUtilities.runOnUIThread(() -> {
                stored.removeIf(profile -> {
                    if (eligibility(account, profile.profileId) < 0) clearProfile(account, profile.profileId);
                    return !canShowProfileArchive(account, profile.profileId);
                });
                if (UserConfig.getInstance(account).getClientUserId() != identity) stored.clear();
                callback.accept(stored);
            });
        });
    }

    public static void loadEntries(int account, long owner, Consumer<List<ProfileGiftArchiveReconciler.Entry>> callback) {
        if (!canShowProfileArchive(account, owner)) {
            callback.accept(new ArrayList<>());
            return;
        }
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            ArrayList<ProfileGiftArchiveReconciler.Entry> entries = new ArrayList<>();
            safely(() -> entries.addAll(ProfileGiftArchiveStore.loadEntries(ApplicationLoader.applicationContext, identity, owner,
                    IcegramConfig.getProfileGiftArchiveDeleteAfterDays(), IcegramConfig.getProfileGiftArchiveLimit(),
                    IcegramConfig.getProfileGiftArchiveTotalLimit(), System.currentTimeMillis() / 1000L)));
            AndroidUtilities.runOnUIThread(() -> callback.accept(UserConfig.getInstance(account).getClientUserId() == identity && canShowProfileArchive(account, owner) ? entries : new ArrayList<>()));
        });
    }

    public static void hasArchivedProfileGifts(int account, long owner, Consumer<Boolean> callback) {
        if (!IcegramConfig.isProfileGiftArchiveEnabled() || owner <= 0) {
            AndroidUtilities.runOnUIThread(() -> callback.accept(false));
            return;
        }
        loadEntries(account, owner, entries -> callback.accept(!entries.isEmpty()));
    }

    public static void loadDiagnostic(int account, long owner, Consumer<ProfileGiftArchiveDiagnostic> callback) {
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            ProfileGiftArchiveDiagnostic result = null;
            if (identity != 0 && ApplicationLoader.applicationContext != null) {
                try { result = ProfileGiftArchiveStore.loadDiagnostic(ApplicationLoader.applicationContext, identity, owner); }
                catch (RuntimeException ignored) { }
            }
            ProfileGiftArchiveDiagnostic delivered = result;
            AndroidUtilities.runOnUIThread(() -> callback.accept(
                    UserConfig.getInstance(account).getClientUserId() == identity ? delivered : null));
        });
    }

    private static void cancelPending(String prefix) {
        for (String key : new ArrayList<>(PENDING.keySet())) {
            if (key.startsWith(prefix)) QUEUE.cancelRunnable(PENDING.remove(key));
        }
    }

    public static void removeEntry(int account, long owner, String giftKey) {
        if (owner <= 0 || giftKey == null || giftKey.isEmpty()) return;
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            Runnable pending = PENDING.remove(account + ":" + owner);
            if (pending != null) QUEUE.cancelRunnable(pending);
            if (identity == 0 || UserConfig.getInstance(account).getClientUserId() != identity) return;
            safely(() -> {
                ProfileGiftArchiveStore.removeEntry(ApplicationLoader.applicationContext, identity, owner, giftKey);
                notifyChanged(account, owner);
            });
        });
    }

    public static void clearProfile(int account, long owner) {
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            Runnable pending = PENDING.remove(account + ":" + owner);
            if (pending != null) QUEUE.cancelRunnable(pending);
            safely(() -> {
                ProfileGiftArchiveStore.clearProfile(ApplicationLoader.applicationContext, identity, owner);
                notifyChanged(account, owner);
            });
        });
    }

    public static void clearAccount(int account) {
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            cancelPending(account + ":");
            safely(() -> {
                ProfileGiftArchiveStore.clearAccount(ApplicationLoader.applicationContext, identity);
                notifyChanged(account, 0);
            });
        });
    }

    public static void clearAll() {
        QUEUE.postRunnable(() -> {
            cancelPending("");
            safely(() -> {
                ProfileGiftArchiveStore.clearAll(ApplicationLoader.applicationContext);
                notifyChanged(-1, 0);
            });
        });
    }

    public static void trimToCurrentLimits() {
        QUEUE.postRunnable(() -> safely(() -> ProfileGiftArchiveStore.trim(ApplicationLoader.applicationContext,
                IcegramConfig.getProfileGiftArchiveDeleteAfterDays(), IcegramConfig.getProfileGiftArchiveLimit(),
                IcegramConfig.getProfileGiftArchiveTotalLimit(), System.currentTimeMillis() / 1000L)));
    }
}
