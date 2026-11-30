package org.icegram.ui.gifts;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import org.icegram.messenger.IcegramConfig;
import org.icegram.messenger.gifts.ProfileGiftArchiveController;
import org.icegram.messenger.gifts.ProfileGiftArchiveDetails;
import org.icegram.messenger.gifts.ProfileGiftArchivePresentation;
import org.icegram.messenger.gifts.ProfileGiftArchiveReconciler;
import org.icegram.messenger.gifts.ProfileGiftArchiveTl;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ColoredImageSpan;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.Stars.StarGiftSheet;

public final class ProfileGiftArchiveUi {
    private ProfileGiftArchiveUi() {
    }

    public static String title(ProfileGiftArchiveReconciler.Entry entry) {
        return ProfileGiftArchivePresentation.title(entry, getString(R.string.IcegramProfileGiftArchiveGiftFallback));
    }

    public static String caption(ProfileGiftArchiveReconciler.Entry entry) {
        return ProfileGiftArchivePresentation.caption(entry, getString(R.string.IcegramProfileGiftArchiveGiftFallback));
    }

    public static CharSequence sender(int account, ProfileGiftArchiveReconciler.Entry entry) {
        if (entry.senderHidden) {
            SpannableStringBuilder label = new SpannableStringBuilder("\uFFFC " + getString(R.string.IcegramGiftArchiveHiddenSender));
            ColoredImageSpan eye = new ColoredImageSpan(R.drawable.msg_views);
            eye.setSize(dp(14));
            label.setSpan(eye, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return label;
        }
        if (entry.senderId != 0) {
            String name = "", username = "";
            if (entry.senderId > 0) {
                TLRPC.User user = MessagesController.getInstance(account).getUser(entry.senderId);
                if (user != null) {
                    name = ContactsController.formatName(user.first_name, user.last_name);
                    username = UserObject.getPublicUsername(user);
                }
            } else {
                TLRPC.Chat chat = MessagesController.getInstance(account).getChat(-entry.senderId);
                if (chat != null) { name = chat.title; username = chat.username; }
            }
            if (username != null && !username.isEmpty()) return "@" + username;
            if (!entry.details.senderUsername.isEmpty()) return "@" + entry.details.senderUsername;
            if (name != null && !name.isEmpty()) return name;
        }
        return ProfileGiftArchivePresentation.sender(entry, getString(R.string.IcegramGiftArchiveUnknownSender),
                getString(R.string.IcegramGiftArchiveHiddenSender));
    }

    public static void openSender(BaseFragment fragment, int account, ProfileGiftArchiveReconciler.Entry entry) {
        if (fragment == null || !ProfileGiftArchivePresentation.senderCanOpen(entry)) return;
        Bundle args = new Bundle();
        args.putLong(entry.senderId > 0 ? "user_id" : "chat_id", Math.abs(entry.senderId));
        ProfileActivity profile = new ProfileActivity(args);
        profile.setCurrentAccount(account);
        fragment.presentFragment(profile);
    }

    public static void preview(BackupImageView view, ProfileGiftArchiveReconciler.Entry entry) {
        view.getImageReceiver().setAllowStartAnimation(false);
        view.getImageReceiver().setAllowStartLottieAnimation(false);
        view.getImageReceiver().setAllowDecodeSingleFrame(true);
        view.getImageReceiver().stopAnimation();
        Drawable placeholder = new GiftPlaceholder();
        if (entry.previewPath.isEmpty() || !new File(entry.previewPath).isFile()) view.setImageDrawable(placeholder);
        else view.setImage(entry.previewPath, "80_80", placeholder);
    }

    static TextView text(Context context, Theme.ResourcesProvider resources, int size) {
        TextView text = new TextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        text.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resources));
        return text;
    }

    private static TextView field(LinearLayout content, BaseFragment fragment, CharSequence value) {
        TextView text = text(content.getContext(), fragment.getResourceProvider(), 15);
        text.setText(value);
        content.addView(text, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                0, 4, 0, 4));
        return text;
    }

    public static void showEntry(BaseFragment fragment, int account, long owner, ProfileGiftArchiveReconciler.Entry entry) {
        if (fragment.getParentActivity() == null) return;
        if (IcegramConfig.isProfileGiftArchiveNativeViewEnabled()) {
            TL_stars.SavedStarGift gift = ProfileGiftArchiveTl.deserialize(entry.details.savedGiftTl, entry.details.savedGiftVersion);
            if (gift != null) {
                try {
                    fragment.showDialog(StarGiftSheet.forArchive(fragment.getParentActivity(), account, owner,
                            fragment.getResourceProvider(), gift, entry, senderId -> {
                                if (MessagesController.getInstance(account).getUserOrChat(senderId) == null) return;
                                Bundle args = new Bundle();
                                args.putLong(senderId > 0 ? "user_id" : "chat_id", Math.abs(senderId));
                                ProfileActivity profile = new ProfileActivity(args);
                                profile.setCurrentAccount(account);
                                fragment.presentFragment(profile);
                            }, () -> ProfileGiftArchiveController.removeEntry(account, owner, entry.giftKey)));
                    return;
                } catch (RuntimeException invalid) {
                }
            }
        }
        showTextEntry(fragment, account, owner, entry);
    }

    private static void showTextEntry(BaseFragment fragment, int account, long owner, ProfileGiftArchiveReconciler.Entry entry) {
        Context context = fragment.getParentActivity();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(8), dp(24), dp(8));
        BackupImageView image = new BackupImageView(context);
        preview(image, entry);
        content.addView(image, LayoutHelper.createLinear(96, 96, Gravity.CENTER_HORIZONTAL));
        ProfileGiftArchiveDetails details = entry.details;
        int typeLabel = "unique".equals(details.type) ? R.string.IcegramGiftArchiveUnique : R.string.IcegramGiftArchiveOrdinary;
        if (!details.type.isEmpty()) field(content, fragment, getString(typeLabel));
        if (details.limited) field(content, fragment, getString(R.string.IcegramGiftArchiveLimited));
        if (details.stars >= 0) field(content, fragment, LocaleController.formatString(R.string.IcegramGiftArchivePrice,
                ProfileGiftArchivePresentation.price(details.stars)));
        if (details.convertStars >= 0) field(content, fragment, LocaleController.formatString(R.string.IcegramGiftArchiveConverted,
                ProfileGiftArchivePresentation.price(details.convertStars)));
        if (details.canUpgrade) field(content, fragment, details.upgradeStars >= 0
                ? LocaleController.formatString(R.string.IcegramGiftArchiveUpgradePrice, ProfileGiftArchivePresentation.price(details.upgradeStars))
                : getString(R.string.IcegramGiftArchiveUpgradeable));
        if (details.availabilityTotal >= 0) {
            int count = details.availabilityIssued >= 0 ? details.availabilityIssued : details.availabilityRemains;
            field(content, fragment, LocaleController.formatString(details.availabilityIssued >= 0
                    ? R.string.IcegramGiftArchiveIssued : R.string.IcegramGiftArchiveAvailability,
                    count + " / " + details.availabilityTotal));
        }
        String giftDate = entry.giftDate > 0 ? LocaleController.formatDateTime(entry.giftDate, true)
                : getString(R.string.IcegramProfileGiftArchiveUnknownDate);
        field(content, fragment, LocaleController.formatString(R.string.IcegramProfileGiftArchiveGiftDate, giftDate));
        TextView sender = field(content, fragment, sender(account, entry));
        if (!details.text.isEmpty()) {
            field(content, fragment, getString(R.string.IcegramGiftArchiveText));
            TextView message = field(content, fragment, details.text);
            message.setTextIsSelectable(true);
        }
        field(content, fragment, LocaleController.formatString(R.string.IcegramProfileGiftArchiveObserved,
                LocaleController.formatDateTime(entry.firstSeenAt, true)));
        field(content, fragment, entry.isMissing() ? LocaleController.formatString(R.string.IcegramProfileGiftArchiveMissingSince,
                LocaleController.formatDateTime(entry.missingAt, true)) : getString(R.string.IcegramProfileGiftArchiveVisible));
        field(content, fragment, getString(R.string.IcegramProfileGiftArchiveInfo));
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);
        AlertDialog.Builder builder = new AlertDialog.Builder(context, fragment.getResourceProvider())
                .setTitle(title(entry)).setView(scroll)
                .setPositiveButton(getString(R.string.Close), null)
                .setNeutralButton(getString(R.string.IcegramProfileGiftArchiveRemove), (dialog, which) ->
                        ProfileGiftArchiveController.removeEntry(account, owner, entry.giftKey));
        if (!details.text.isEmpty()) builder.setNegativeButton(getString(R.string.IcegramGiftArchiveCopyText),
                (dialog, which) -> AndroidUtilities.addToClipboard(details.text));
        AlertDialog dialog = builder.create();
        if (ProfileGiftArchivePresentation.senderCanOpen(entry)) {
            sender.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, fragment.getResourceProvider()));
            sender.setOnClickListener(view -> { dialog.dismiss(); openSender(fragment, account, entry); });
        }
        fragment.showDialog(dialog);
    }

    public static void showRemove(BaseFragment fragment, int account, long owner, ProfileGiftArchiveReconciler.Entry entry) {
        if (fragment.getParentActivity() == null) return;
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(getString(R.string.IcegramProfileGiftArchiveRemove)).setMessage(title(entry))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.IcegramProfileGiftArchiveRemove), (dialog, which) ->
                        ProfileGiftArchiveController.removeEntry(account, owner, entry.giftKey)).create());
    }

    public static Drawable placeholder() {
        return new GiftPlaceholder();
    }

    private static final class GiftPlaceholder extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas canvas) {
            paint.setTextSize(Math.min(getBounds().width(), getBounds().height()) * .6f);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("🎁", getBounds().exactCenterX(),
                    getBounds().exactCenterY() - (paint.ascent() + paint.descent()) / 2, paint);
        }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
