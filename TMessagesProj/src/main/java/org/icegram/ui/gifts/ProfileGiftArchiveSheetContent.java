package org.icegram.ui.gifts;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TableRow;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import org.icegram.messenger.gifts.ProfileGiftArchiveCapture;
import org.icegram.messenger.gifts.ProfileGiftArchiveReconciler;
import org.icegram.messenger.gifts.ProfileGiftArchiveSender;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.AvatarSpan;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.TableView;

public final class ProfileGiftArchiveSheetContent {
    private ProfileGiftArchiveSheetContent() {
    }

    public static void fill(TableView table, int account, TL_stars.SavedStarGift gift,
                            ProfileGiftArchiveReconciler.Entry entry, Utilities.Callback<Long> openSender) {
        ProfileGiftArchiveSender sender = ProfileGiftArchiveSender.resolve(account, gift, entry);
        if (sender.hidden) {
            table.addRow(getString(R.string.Gift2From), getString(R.string.StarsTransactionHidden) + "\n"
                    + getString(R.string.IcegramGiftArchiveSenderChoice));
        } else if (sender.canOpen()) {
            String name = sender.user != null ? UserObject.getUserName(sender.user) : sender.chat.title;
            TableRow row = table.addRowLink(getString(R.string.Gift2From), name, () -> {
                if (ProfileGiftArchiveSender.resolve(account, gift, entry).canOpen()) openSender.run(sender.dialogId);
            }, null, null);
            TextView text = (TextView) ((ViewGroup) row.getChildAt(1)).getChildAt(0);
            AvatarSpan avatar = new AvatarSpan(text, account, 24);
            avatar.setImageDrawable(sender.user != null ? new AvatarDrawable(sender.user) : new AvatarDrawable(sender.chat));
            SpannableStringBuilder label = new SpannableStringBuilder("x  ");
            label.setSpan(avatar, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            label.append(text.getText());
            text.setText(label);
        } else {
            table.addRow(getString(R.string.Gift2From), sender.username.isEmpty()
                    ? getString(R.string.IcegramGiftArchiveUnknownSender) : "@" + sender.username);
        }
        if (gift.date > 0) table.addRowDateTime(getString(R.string.StarsTransactionDate), gift.date);
        else table.addRow(getString(R.string.StarsTransactionDate), getString(R.string.IcegramProfileGiftArchiveUnknownDate));
        long stars = gift.gift instanceof TL_stars.TL_starGift ? gift.gift.stars : entry.details.stars;
        if (stars >= 0 && (gift.flags & 64) != 0 && gift.upgrade_stars > 0 && stars <= Long.MAX_VALUE - gift.upgrade_stars) {
            stars += gift.upgrade_stars;
        }
        table.addRow(getString(R.string.Gift2Value), stars >= 0 ? "⭐️ " + LocaleController.formatNumber(stars, ',')
                : getString(R.string.IcegramGiftArchiveUnknownSender));
        if (gift.gift instanceof TL_stars.TL_starGiftUnique) {
            for (TL_stars.StarGiftAttribute attribute : gift.gift.attributes) {
                if (attribute instanceof TL_stars.starGiftAttributeModel) {
                    table.addRow(getString(R.string.Gift2AttributeModel), attribute.name);
                } else if (attribute instanceof TL_stars.starGiftAttributePattern) {
                    table.addRow(getString(R.string.Gift2AttributeSymbol), attribute.name);
                } else if (attribute instanceof TL_stars.starGiftAttributeBackdrop) {
                    table.addRow(getString(R.string.Gift2AttributeBackdrop), attribute.name);
                }
            }
        }
        if (gift.message != null && gift.message.text != null && !gift.message.text.isEmpty()) {
            SpannableStringBuilder message = new SpannableStringBuilder(gift.message.text);
            ArrayList<TLRPC.MessageEntity> formatting = new ArrayList<>();
            for (TLRPC.MessageEntity entity : gift.message.entities) {
                if (entity instanceof TLRPC.TL_messageEntityBold || entity instanceof TLRPC.TL_messageEntityItalic
                        || entity instanceof TLRPC.TL_messageEntityUnderline || entity instanceof TLRPC.TL_messageEntityStrike
                        || entity instanceof TLRPC.TL_messageEntityCode || entity instanceof TLRPC.TL_messageEntityPre
                        || entity instanceof TLRPC.TL_messageEntitySpoiler || entity instanceof TLRPC.TL_messageEntityBlockquote) {
                    formatting.add(entity);
                }
            }
            MessageObject.addEntitiesToText(message, formatting, false, false, false, false);
            table.addFullRow(message);
        }
    }

    public static void image(BackupImageView view, int account, TL_stars.StarGift gift) {
        view.getImageReceiver().setAllowStartAnimation(true);
        view.getImageReceiver().setAllowStartLottieAnimation(true);
        view.getImageReceiver().setAllowDecodeSingleFrame(true);
        TLRPC.Document document = ProfileGiftArchiveCapture.preview(gift);
        File cached = document == null ? null : FileLoader.getInstance(account).getPathToAttach(document, true);
        if (cached != null && !cached.isFile()) cached = FileLoader.getInstance(account).getPathToAttach(document, false);
        if (cached == null || !cached.isFile()) {
            view.setImageDrawable(ProfileGiftArchiveUi.placeholder());
            return;
        }
        String extension = "application/x-tgsticker".equals(document.mime_type) ? "tgs" : null;
        ImageLocation location = ImageLocation.getForPath(cached.getAbsolutePath());
        view.getImageReceiver().setImage(location, "160_160", ProfileGiftArchiveUi.placeholder(), extension, null, 0);
    }

    public static String notice(ProfileGiftArchiveReconciler.Entry entry) {
        long noticed = entry.isMissing() ? entry.missingAt : entry.lastSeenAt;
        return LocaleController.formatString(entry.isMissing() ? R.string.IcegramGiftArchiveNativeNotice
                        : R.string.IcegramGiftArchiveNativeVisibleNotice, LocaleController.formatDateTime(noticed, true));
    }

    public static void action(LinearLayout content, String label, Runnable action, boolean enabled,
                              Theme.ResourcesProvider resources) {
        TextView button = new TextView(content.getContext());
        button.setText(label);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        button.setTextColor(Theme.getColor(Theme.key_featuredStickers_addButton, resources));
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        button.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resources), 2));
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1.0f : 0.5f);
        button.setOnClickListener(view -> action.run());
        content.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }
}
