package org.icegram.ui.gifts;

import android.content.Context;
import android.view.View;
import org.icegram.messenger.gifts.ProfileGiftArchiveReconciler;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Gifts.GiftSheet;

public final class ProfileGiftArchiveTile extends UItem.UItemFactory<GiftSheet.GiftCell> {
    static { setup(new ProfileGiftArchiveTile()); }

    @Override
    public GiftSheet.GiftCell createView(Context context, RecyclerListView listView, int account, int guid,
            Theme.ResourcesProvider resourcesProvider) {
        return new GiftSheet.GiftCell(context, account, resourcesProvider);
    }

    @Override
    public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
        ((GiftSheet.GiftCell) view).setArchivedGift((ProfileGiftArchiveReconciler.Entry) item.object);
    }

    public static UItem of(ProfileGiftArchiveReconciler.Entry entry, long owner) {
        UItem item = UItem.ofFactory(ProfileGiftArchiveTile.class).setSpanCount(1);
        item.object = entry;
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
}
