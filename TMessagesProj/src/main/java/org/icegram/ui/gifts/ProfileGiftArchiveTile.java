package org.icegram.ui.gifts;

import android.content.Context;
import android.view.View;
import org.icegram.messenger.gifts.ProfileGiftArchiveReconciler;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.icegram.messenger.gifts.ProfileGiftArchivePresentation;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

public final class ProfileGiftArchiveTile extends UItem.UItemFactory<ProfileGiftArchiveTile.Cell> {
    static { setup(new ProfileGiftArchiveTile()); }

    @Override
    public Cell createView(Context context, RecyclerListView listView, int account, int guid,
            Theme.ResourcesProvider resourcesProvider) {
        return new Cell(context, account, resourcesProvider);
    }

    @Override
    public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
        ((Cell) view).bind((ProfileGiftArchiveReconciler.Entry) item.object, (BaseFragment) item.object2);
    }

    public static UItem of(ProfileGiftArchiveReconciler.Entry entry, long owner, BaseFragment fragment) {
        UItem item = UItem.ofFactory(ProfileGiftArchiveTile.class).setSpanCount(1);
        item.object = entry;
        item.object2 = fragment;
        item.longValue = owner;
        item.text = entry.giftKey;
        return item;
    }

    @Override
    public boolean equals(UItem first, UItem second) {
        return first.longValue == second.longValue && java.util.Objects.equals(first.text, second.text);
    }

    @Override
    public boolean contentsEquals(UItem first, UItem second) {
        return first.object == second.object;
    }

    public static final class Cell extends LinearLayout {
        private final int account;
        private final BackupImageView image;
        private final TextView caption;
        private final TextView sender;
        private final TextView badge;

        Cell(Context context, int account, Theme.ResourcesProvider resources) {
            super(context);
            this.account = account;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setPadding(dp(6), dp(8), dp(6), dp(8));
            setBackground(Theme.createRoundRectDrawable(dp(12), Theme.getColor(Theme.key_windowBackgroundWhite, resources)));
            image = new BackupImageView(context);
            addView(image, LayoutHelper.createLinear(72, 72, Gravity.CENTER_HORIZONTAL));
            caption = line(context, resources, 13);
            caption.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
            sender = line(context, resources, 11);
            badge = line(context, resources, 11);
        }

        private TextView line(Context context, Theme.ResourcesProvider resources, int size) {
            TextView text = ProfileGiftArchiveUi.text(context, resources, size);
            text.setGravity(Gravity.CENTER);
            text.setSingleLine(true);
            text.setEllipsize(TextUtils.TruncateAt.END);
            addView(text, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    0, 3, 0, 0));
            return text;
        }

        void bind(ProfileGiftArchiveReconciler.Entry entry, BaseFragment fragment) {
            ProfileGiftArchiveUi.preview(image, entry);
            caption.setText(ProfileGiftArchiveUi.caption(entry));
            sender.setText(ProfileGiftArchiveUi.sender(account, entry));
            boolean canOpen = ProfileGiftArchivePresentation.senderCanOpen(entry);
            sender.setOnClickListener(canOpen ? view -> ProfileGiftArchiveUi.openSender(fragment, account, entry) : null);
            sender.setClickable(canOpen);
            badge.setText(getString(entry.isMissing() ? R.string.IcegramProfileGiftArchiveHidden : R.string.IcegramGiftArchiveArchived));
            setContentDescription(caption.getText() + ", " + sender.getText() + ", " + badge.getText());
        }
    }
}
