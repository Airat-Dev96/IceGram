package org.icegram.ui.gifts;

import static org.telegram.messenger.LocaleController.getString;
import org.icegram.messenger.gifts.ProfileGiftArchiveController;
import org.icegram.messenger.gifts.ProfileGiftArchiveReconciler;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

public final class ProfileGiftArchiveUi {
    private ProfileGiftArchiveUi() {
    }

    private static String title(ProfileGiftArchiveReconciler.Entry entry) {
        return entry.title.isEmpty() ? getString(R.string.IcegramProfileGiftArchiveGiftFallback) : entry.title;
    }

    public static void showEntry(BaseFragment fragment, int account, long owner, ProfileGiftArchiveReconciler.Entry entry) {
        if (fragment.getParentActivity() == null) return;
        String sender = entry.senderHidden ? getString(R.string.IcegramProfileGiftArchiveHiddenSender)
                : MessagesController.getInstance(account).getPeerName(entry.senderId);
        if (sender == null || sender.isEmpty()) sender = getString(R.string.IcegramProfileGiftArchiveSenderUnavailable);
        String giftDate = entry.giftDate > 0 ? LocaleController.formatDateTime(entry.giftDate, true)
                : getString(R.string.IcegramProfileGiftArchiveUnknownDate);
        String message = LocaleController.formatString(R.string.IcegramProfileGiftArchiveGiftDate, giftDate)
                + "\n" + LocaleController.formatString(R.string.IcegramProfileGiftArchiveObserved,
                        LocaleController.formatDateTime(entry.firstSeenAt, true))
                + "\n" + (entry.isMissing() ? LocaleController.formatString(R.string.IcegramProfileGiftArchiveMissingSince,
                        LocaleController.formatDateTime(entry.missingAt, true)) : getString(R.string.IcegramProfileGiftArchiveVisible))
                + "\n" + sender + "\n\n" + getString(R.string.IcegramProfileGiftArchiveInfo);
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(title(entry)).setMessage(message)
                .setPositiveButton(getString(R.string.Close), null)
                .setNeutralButton(getString(R.string.IcegramProfileGiftArchiveRemove), (dialog, which) ->
                        ProfileGiftArchiveController.removeEntry(account, owner, entry.giftKey)).create());
    }

    public static void showRemove(BaseFragment fragment, int account, long owner, ProfileGiftArchiveReconciler.Entry entry) {
        if (fragment.getParentActivity() == null) return;
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(getString(R.string.IcegramProfileGiftArchiveRemove)).setMessage(title(entry))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.IcegramProfileGiftArchiveRemove), (dialog, which) ->
                        ProfileGiftArchiveController.removeEntry(account, owner, entry.giftKey)).create());
    }
}
