/* icegram additions. Licensed under GPL-3.0-or-later. */
package org.icegram.messenger.gifts;

import android.os.Process;
import org.icegram.messenger.IcegramConfig;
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
        if (!IcegramConfig.isProfileGiftArchiveEnabled() || list == null || owner <= 0
                || list.dialogId != owner || list.isCollection || !(list.lastLoadSucceeded || list.archiveProfileUnavailable)) return;
        int eligibility = eligibility(account, owner);
        if (eligibility < 0) {
            clearProfile(account, owner);
            return;
        }
        if (eligibility == 0) return;
        ArrayList<ProfileGiftArchiveReconciler.Entry> observed = new ArrayList<>();
        ArrayList<TLRPC.Document> previews = new ArrayList<>();
        boolean complete = list.canAppendArchivedGifts();
        for (TL_stars.SavedStarGift saved : list.archiveProfileUnavailable ? new ArrayList<TL_stars.SavedStarGift>() : list.gifts) {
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
            long sender = saved.name_hidden || saved.from_id == null ? 0 : org.telegram.messenger.MessageObject.getPeerId(saved.from_id);
            observed.add(new ProfileGiftArchiveReconciler.Entry(key, org.telegram.ui.Stars.StarGiftSheet.getGiftName(saved.gift), "", saved.name_hidden,
                    0, 0, saved.date, sender, "", 0));
            previews.add(saved.gift.sticker);
        }
        final boolean full = complete;
        final long identity = UserConfig.getInstance(account).getClientUserId();
        final long now = System.currentTimeMillis() / 1000L;
        final int days = IcegramConfig.getProfileGiftArchiveDeleteAfterDays();
        final int perProfile = IcegramConfig.getProfileGiftArchiveLimit();
        final int total = IcegramConfig.getProfileGiftArchiveTotalLimit();
        final String pendingKey = account + ":" + owner;
        QUEUE.postRunnable(() -> {
            Runnable old = PENDING.remove(pendingKey);
            if (old != null) QUEUE.cancelRunnable(old);
            Runnable batch = () -> {
                PENDING.remove(pendingKey);
                if (!IcegramConfig.isProfileGiftArchiveEnabled()
                        || identity == 0 || UserConfig.getInstance(account).getClientUserId() != identity) return;
                safely(() -> {
                    ArrayList<ProfileGiftArchiveReconciler.Entry> entries = new ArrayList<>();
                    for (int index = 0; index < observed.size(); index++) {
                        ProfileGiftArchiveReconciler.Entry entry = observed.get(index);
                        String path = "";
                        TLRPC.Document preview = previews.get(index);
                        if (preview != null) {
                            File cached = FileLoader.getInstance(account).getPathToAttach(preview, true);
                            if (cached.isFile()) path = cached.getAbsolutePath();
                        }
                        entries.add(new ProfileGiftArchiveReconciler.Entry(entry.giftKey, entry.title, "",
                                entry.senderHidden, 0, 0, entry.giftDate, entry.senderId, path, 0));
                    }
                    ProfileGiftArchiveStore.applySnapshot(ApplicationLoader.applicationContext, identity, owner,
                            entries, full, days, perProfile, total, now);
                    notifyChanged(account, owner);
                });
            };
            PENDING.put(pendingKey, batch);
            QUEUE.postRunnable(batch, 1500);
        });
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
