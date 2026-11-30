package org.icegram.messenger;

import android.widget.VideoView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BackupImageView;

import java.io.File;
import java.util.ArrayList;

public final class DeletedProjectionActions {
    private DeletedProjectionActions() {
    }

    public static boolean show(BaseFragment fragment, MessageObject message, Runnable removed) {
        if (message == null || !message.isIceDeletedProjection || message.iceDeletedSnapshot == null) return false;
        if (fragment.getParentActivity() == null) return true;
        DeletedMessageEntry entry = message.iceDeletedSnapshot;
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        if (entry.text != null && !entry.text.isEmpty()) {
            labels.add(LocaleController.getString(R.string.IcegramDeletedCopy));
            actions.add(() -> AndroidUtilities.addToClipboard(entry.text));
        }
        String path = message.messageOwner.attachPath;
        if (path != null && !path.isEmpty()) {
            labels.add(LocaleController.getString(R.string.IcegramDeletedOpenLocal));
            actions.add(() -> openLocal(fragment, message, path));
        }
        labels.add(LocaleController.getString(R.string.IcegramDeletedSavedInfo));
        actions.add(() -> fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(LocaleController.getString(R.string.IcegramDeletedInChat))
                .setMessage(MessagesController.getInstance(message.currentAccount).getPeerName(entry.senderId) + "\n"
                        + LocaleController.formatString(R.string.IcegramDeletedDates,
                        LocaleController.formatDateTime(entry.messageDate, true), LocaleController.formatDateTime(entry.deletedAt, true))
                        + "\n" + (entry.mediaType == null ? "" : entry.mediaType) + "\n" + (entry.text == null ? "" : entry.text))
                .setPositiveButton(LocaleController.getString(R.string.Close), null).create()));
        labels.add(LocaleController.getString(R.string.IcegramDeletedRemove));
        actions.add(() -> MessagesStorage.getInstance(message.currentAccount).removeDeletedMessageSnapshot(entry.dialogId, entry.id, removed));
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(LocaleController.getString(R.string.IcegramDeletedMark))
                .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> actions.get(which).run()).create());
        return true;
    }

    private static void openLocal(BaseFragment fragment, MessageObject message, String path) {
        if (!new File(path).isFile()) {
            fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                    .setMessage(LocaleController.getString(R.string.IcegramDeletedMediaUnavailable))
                    .setPositiveButton(LocaleController.getString(R.string.Close), null).create());
            return;
        }
        if (message.isPhoto()) {
            BackupImageView image = new BackupImageView(fragment.getParentActivity());
            image.setImage(path, "1024_1024", null);
            fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                    .setView(image, AndroidUtilities.dp(320))
                    .setPositiveButton(LocaleController.getString(R.string.Close), null).create());
        } else if (message.isVideo() || message.isRoundVideo() || message.isGif()) {
            VideoView player = new VideoView(fragment.getParentActivity());
            player.setVideoPath(path);
            player.setOnPreparedListener(media -> player.start());
            AlertDialog dialog = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                    .setView(player, AndroidUtilities.dp(320))
                    .setPositiveButton(LocaleController.getString(R.string.Close), null).create();
            dialog.setOnDismissListener(ignored -> player.stopPlayback());
            fragment.showDialog(dialog);
        } else {
            AndroidUtilities.openForView(new File(path), new File(path).getName(), null,
                    fragment.getParentActivity(), fragment.getResourceProvider(), true);
        }
    }
}
