package com.exteragram.messenger.preferences.components;

import android.content.Context;
import android.view.View;
import android.view.Gravity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

public final class UnifiedSettingsCell extends UItem.UItemFactory<UnifiedSettingsCell.Cell> {
    static { setup(new UnifiedSettingsCell()); }

    @Override
    public Cell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
        return new Cell(context, resourcesProvider);
    }

    @Override
    public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
        Cell cell = (Cell) view;
        cell.title.setText(item.text);
        cell.description.setText(item.subtext);
        cell.icon.setVisibility(item.iconResId == 0 ? View.GONE : View.VISIBLE);
        if (item.iconResId != 0) cell.icon.setImageResource(item.iconResId);
        cell.divider = divider;
        cell.setWillNotDraw(!divider);
        cell.setContentDescription(item.text + "\n" + item.subtext);
        cell.setEnabled(item.enabled);
        cell.setAlpha(item.enabled ? 1f : 0.5f);
    }

    public static UItem of(int id, int icon, CharSequence title, CharSequence description) {
        UItem item = UItem.ofFactory(UnifiedSettingsCell.class);
        item.id = id;
        item.iconResId = icon;
        item.text = title;
        item.subtext = description;
        return item;
    }

    public static final class Cell extends LinearLayout implements Theme.Colorable {
        private final Theme.ResourcesProvider resourcesProvider;
        private final TextView title;
        private final TextView description;
        private final ImageView icon;
        private boolean divider;

        Cell(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            setMinimumHeight(AndroidUtilities.dp(64));
            setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(12), AndroidUtilities.dp(18), AndroidUtilities.dp(12));
            icon = new ImageView(context);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(AndroidUtilities.dp(28), AndroidUtilities.dp(28));
            iconParams.setMarginEnd(AndroidUtilities.dp(14));
            addView(icon, iconParams);
            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(VERTICAL);
            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            title.setTypeface(AndroidUtilities.regular());
            title.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            texts.addView(title, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            description = new TextView(context);
            description.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            description.setTypeface(AndroidUtilities.regular());
            description.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
            description.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            descriptionParams.topMargin = AndroidUtilities.dp(3);
            texts.addView(description, descriptionParams);
            addView(texts, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            updateColors();
        }

        @Override
        public void updateColors() {
            title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            description.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider));
            icon.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!divider) return;
            Paint paint = resourcesProvider == null ? Theme.dividerPaint : resourcesProvider.getPaint(Theme.key_paint_divider);
            if (paint == null) paint = Theme.dividerPaint;
            canvas.drawLine(AndroidUtilities.dp(18), getHeight() - 1, getWidth() - AndroidUtilities.dp(18), getHeight() - 1, paint);
        }
    }
}
