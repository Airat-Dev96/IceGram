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
                || list.dialogId != owner || list.isCollection || !list.lastLoadSucceeded) return;
        int eligibility = eligibility(account, owner);
        if (eligibility < 0) {
            clearProfile(account, owner);
            return;
        }
        if (eligibility == 0) return;
        ArrayList<ProfileGiftArchiveReconciler.Entry> observed = new ArrayList<>();
        ArrayList<TLRPC.Document> previews = new ArrayList<>();
        boolean complete = list.isCompleteUnfilteredProfileSnapshot();
        for (TL_stars.SavedStarGift saved : list.gifts) {
            if (saved == null || saved.gift == null) {
                complete = false;
                continue;
            }
            if (!ProfileGiftArchivePolicy.shouldArchiveGift(!saved.unsaved, saved.refunded)) continue;
            String key;
            if (saved.saved_id > 0) key = "saved:" + saved.saved_id;
            else if (saved.msg_id > 0) key = "message:" + saved.msg_id;
            else if (saved.gift instanceof TL_stars.TL_starGiftUnique && saved.gift.id > 0) key = "unique:" + saved.gift.id;
            else {
                complete = false;
                continue;
            }
            long sender = saved.name_hidden || saved.from_id == null ? 0 : org.telegram.messenger.MessageObject.getPeerId(saved.from_id);
            observed.add(new ProfileGiftArchiveReconciler.Entry(key, saved.gift.title, "", saved.name_hidden,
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
        if (user == null || full == null || user.min || full.birthday == null) return 0;
        LocalDate today = LocalDate.now();
        if (ProfileGiftArchivePolicy.isEligible(true, true, true, full.birthday.year,
                full.birthday.month, full.birthday.day, true, false, today)) return 1;
        try {
            LocalDate birthday = LocalDate.of(full.birthday.year, full.birthday.month, full.birthday.day);
            if (full.birthday.year >= 1900 && !birthday.isAfter(today)
                    && birthday.plusYears(18).isAfter(today)) return -1;
        } catch (RuntimeException ignored) {
        }
        return 0;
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

    public static void clearProfile(int account, long owner) {
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            Runnable pending = PENDING.remove(account + ":" + owner);
            if (pending != null) QUEUE.cancelRunnable(pending);
            safely(() -> ProfileGiftArchiveStore.clearProfile(ApplicationLoader.applicationContext, identity, owner));
        });
    }

    public static void clearAccount(int account) {
        final long identity = UserConfig.getInstance(account).getClientUserId();
        QUEUE.postRunnable(() -> {
            cancelPending(account + ":");
            safely(() -> ProfileGiftArchiveStore.clearAccount(ApplicationLoader.applicationContext, identity));
        });
    }

    public static void clearAll() {
        QUEUE.postRunnable(() -> {
            cancelPending("");
            safely(() -> ProfileGiftArchiveStore.clearAll(ApplicationLoader.applicationContext));
        });
    }

    public static void trimToCurrentLimits() {
        QUEUE.postRunnable(() -> safely(() -> ProfileGiftArchiveStore.trim(ApplicationLoader.applicationContext,
                IcegramConfig.getProfileGiftArchiveDeleteAfterDays(), IcegramConfig.getProfileGiftArchiveLimit(),
                IcegramConfig.getProfileGiftArchiveTotalLimit(), System.currentTimeMillis() / 1000L)));
    }
}
