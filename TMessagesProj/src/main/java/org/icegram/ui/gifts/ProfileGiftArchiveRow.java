package org.icegram.ui.gifts;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.icegram.messenger.gifts.ProfileGiftArchivePresentation;
import org.icegram.messenger.gifts.ProfileGiftArchiveReconciler;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

public final class ProfileGiftArchiveRow extends UItem.UItemFactory<ProfileGiftArchiveRow.Cell> {
    static { setup(new ProfileGiftArchiveRow()); }

    @Override public Cell createView(Context context, RecyclerListView list, int account, int guid,
            Theme.ResourcesProvider resources) {
        return new Cell(context, account, resources);
    }

    @Override public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView list) {
        ((Cell) view).bind((ProfileGiftArchiveReconciler.Entry) item.object, (BaseFragment) item.object2);
    }

    public static UItem of(int id, ProfileGiftArchiveReconciler.Entry entry, BaseFragment fragment) {
        UItem item = UItem.ofFactory(ProfileGiftArchiveRow.class);
        item.id = id;
        item.object = entry;
        item.object2 = fragment;
        item.text = entry.giftKey;
        return item;
    }

    @Override public boolean contentsEquals(UItem first, UItem second) { return first.object == second.object; }

    public static final class Cell extends LinearLayout {
        private final int account;
        private final TextView title, price, date, sender, message;

        Cell(Context context, int account, Theme.ResourcesProvider resources) {
            super(context);
            this.account = account;
            setOrientation(VERTICAL);
            setPadding(dp(20), dp(12), dp(20), dp(12));
            title = line(context, resources, 16);
            title.setTypeface(org.telegram.messenger.AndroidUtilities.bold());
            price = line(context, resources, 14);
            date = line(context, resources, 14);
            sender = line(context, resources, 14);
            message = line(context, resources, 14);
            message.setMaxLines(2);
            message.setEllipsize(TextUtils.TruncateAt.END);
        }

        private TextView line(Context context, Theme.ResourcesProvider resources, int size) {
            TextView text = ProfileGiftArchiveUi.text(context, resources, size);
            addView(text, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    0, 2, 0, 2));
            return text;
        }

        void bind(ProfileGiftArchiveReconciler.Entry entry, BaseFragment fragment) {
            title.setText(ProfileGiftArchiveUi.title(entry));
            String stars = ProfileGiftArchivePresentation.price(entry.details.stars);
            price.setText(stars);
            price.setVisibility(stars.isEmpty() ? GONE : VISIBLE);
            String giftDate = entry.giftDate > 0 ? LocaleController.formatDateTime(entry.giftDate, true)
                    : getString(R.string.IcegramProfileGiftArchiveUnknownDate);
            date.setText(LocaleController.formatString(R.string.IcegramProfileGiftArchiveGiftDate, giftDate)
                    + (entry.isMissing() ? "\n" + LocaleController.formatString(R.string.IcegramProfileGiftArchiveMissingSince,
                            LocaleController.formatDateTime(entry.missingAt, true)) : ""));
            sender.setText(ProfileGiftArchiveUi.sender(account, entry));
            boolean canOpen = ProfileGiftArchivePresentation.senderCanOpen(entry);
            sender.setOnClickListener(canOpen ? view -> ProfileGiftArchiveUi.openSender(fragment, account, entry) : null);
            sender.setClickable(canOpen);
            message.setText(getString(R.string.IcegramGiftArchiveText) + "\n" + entry.details.text);
            message.setVisibility(entry.details.text.isEmpty() ? GONE : VISIBLE);
        }
    }
}
