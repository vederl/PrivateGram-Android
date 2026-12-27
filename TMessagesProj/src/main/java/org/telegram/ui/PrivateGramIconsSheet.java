package org.telegram.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.AppIconsSelectorCell;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Visual app icon picker showing adaptive icon previews in a 3-column grid.
 */
public final class PrivateGramIconsSheet {

    private PrivateGramIconsSheet() {}

    public static LauncherIconController.LauncherIcon getCurrentIcon() {
        for (LauncherIconController.LauncherIcon icon : LauncherIconController.LauncherIcon.values()) {
            if (LauncherIconController.isEnabled(icon)) {
                return icon;
            }
        }
        return LauncherIconController.LauncherIcon.DEFAULT;
    }

    public static String getCurrentIconTitle() {
        return LocaleController.getString(getCurrentIcon().title);
    }

    public static void show(Activity activity, Runnable onChanged) {
        if (activity == null) return;
        final BottomSheet sheet = new BottomSheet(activity, false);
        sheet.setTitle("Иконка приложения", true);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(4), AndroidUtilities.dp(14), AndroidUtilities.dp(14));

        // Top live preview strip showing the currently active icon
        LinearLayout previewBanner = new LinearLayout(activity);
        previewBanner.setOrientation(LinearLayout.HORIZONTAL);
        previewBanner.setGravity(Gravity.CENTER_VERTICAL);
        previewBanner.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(12), AndroidUtilities.dp(14), AndroidUtilities.dp(12));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setCornerRadius(AndroidUtilities.dp(16));
        bannerBg.setColor(ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_featuredStickers_addButton), 26));
        previewBanner.setBackground(bannerBg);

        AppIconsSelectorCell.AdaptiveIconImageView bigPreview = new AppIconsSelectorCell.AdaptiveIconImageView(activity);
        bigPreview.setPadding(AndroidUtilities.dp(6));
        GradientDrawable previewBg = new GradientDrawable();
        previewBg.setCornerRadius(AndroidUtilities.dp(16));
        previewBg.setColor(Color.WHITE);
        bigPreview.setBackground(previewBg);
        previewBanner.addView(bigPreview, LayoutHelper.createLinear(54, 54, Gravity.CENTER_VERTICAL, 0, 0, 14, 0));

        LinearLayout previewText = new LinearLayout(activity);
        previewText.setOrientation(LinearLayout.VERTICAL);
        TextView previewTitle = new TextView(activity);
        previewTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        previewTitle.setTypeface(AndroidUtilities.bold());
        previewTitle.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        TextView previewSub = new TextView(activity);
        previewSub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        previewSub.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
        previewSub.setText("Нажмите на любую иконку для мгновенной смены ярлыка");
        previewText.addView(previewTitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        previewText.addView(previewSub, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        previewBanner.addView(previewText, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        root.addView(previewBanner, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        LauncherIconController.LauncherIcon current = getCurrentIcon();
        bigPreview.setImageResource(current.background);
        bigPreview.setForeground(current.foreground);
        previewTitle.setText("Активна: " + LocaleController.getString(current.title));

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);

        GridLayout grid = new GridLayout(activity);
        grid.setColumnCount(3);
        grid.setUseDefaultMargins(false);

        LauncherIconController.LauncherIcon[] icons = LauncherIconController.LauncherIcon.values();
        IconTileView[] tiles = new IconTileView[icons.length];
        for (int i = 0; i < icons.length; i++) {
            final LauncherIconController.LauncherIcon icon = icons[i];
            IconTileView tile = new IconTileView(activity);
            tile.bind(icon, icon == current);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            int m = AndroidUtilities.dp(4);
            lp.setMargins(m, m, m, m);
            tile.setOnClickListener(v -> {
                LauncherIconController.setIcon(icon);
                for (int j = 0; j < tiles.length; j++) {
                    tiles[j].setSelected(icons[j] == icon);
                }
                bigPreview.setImageResource(icon.background);
                bigPreview.setForeground(icon.foreground);
                previewTitle.setText("Активна: " + LocaleController.getString(icon.title));
                Toast.makeText(activity, "Иконка: " + LocaleController.getString(icon.title), Toast.LENGTH_SHORT).show();
                if (onChanged != null) {
                    onChanged.run();
                }
            });
            tiles[i] = tile;
            grid.addView(tile, lp);
        }

        scroll.addView(grid, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        int maxGridHeight = Math.min(AndroidUtilities.dp(390), (int) (AndroidUtilities.displaySize.y * 0.56f));
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, maxGridHeight));

        sheet.setCustomView(root);
        sheet.show();
    }

    private static final class IconTileView extends LinearLayout {
        private final FrameLayout iconWrap;
        private final AppIconsSelectorCell.AdaptiveIconImageView iconView;
        private final TextView badgeView;
        private final TextView titleView;
        private final Paint cardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private boolean selected;

        IconTileView(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setWillNotDraw(false);
            setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(10), AndroidUtilities.dp(8), AndroidUtilities.dp(10));
            setBackground(Theme.createRadSelectorDrawable(Theme.getColor(Theme.key_listSelector), AndroidUtilities.dp(14), AndroidUtilities.dp(14)));

            iconWrap = new FrameLayout(context);

            iconView = new AppIconsSelectorCell.AdaptiveIconImageView(context);
            iconView.setPadding(AndroidUtilities.dp(4));
            GradientDrawable iconBg = new GradientDrawable();
            iconBg.setCornerRadius(AndroidUtilities.dp(16));
            iconBg.setColor(Color.WHITE);
            iconView.setBackground(iconBg);
            iconWrap.addView(iconView, LayoutHelper.createFrame(56, 56, Gravity.CENTER));

            badgeView = new TextView(context);
            badgeView.setGravity(Gravity.CENTER);
            badgeView.setText("✓");
            badgeView.setTextColor(Color.WHITE);
            badgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            badgeView.setTypeface(AndroidUtilities.bold());
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setShape(GradientDrawable.OVAL);
            badgeBg.setColor(Theme.getColor(Theme.key_featuredStickers_addButton));
            badgeBg.setStroke(AndroidUtilities.dp(1.5f), Color.WHITE);
            badgeView.setBackground(badgeBg);
            iconWrap.addView(badgeView, LayoutHelper.createFrame(20, 20, Gravity.TOP | Gravity.END));

            addView(iconWrap, LayoutHelper.createLinear(64, 60, Gravity.CENTER_HORIZONTAL));

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            titleView.setGravity(Gravity.CENTER);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 6, 0, 0));

            strokePaint.setStyle(Paint.Style.STROKE);
        }

        void bind(LauncherIconController.LauncherIcon icon, boolean isSelected) {
            iconView.setImageResource(icon.background);
            iconView.setForeground(icon.foreground);
            titleView.setText(LocaleController.getString(icon.title));
            setSelected(isSelected);
        }

        @Override
        public void setSelected(boolean isSelected) {
            super.setSelected(isSelected);
            this.selected = isSelected;
            int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
            int baseCard = Theme.getColor(Theme.key_windowBackgroundWhite);
            cardPaint.setColor(isSelected ? ColorUtils.setAlphaComponent(accent, 28) : ColorUtils.setAlphaComponent(baseCard, 190));
            strokePaint.setColor(isSelected ? accent : ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_divider), 120));
            strokePaint.setStrokeWidth(AndroidUtilities.dp(isSelected ? 2f : 0.8f));
            titleView.setTextColor(isSelected ? accent : Theme.getColor(Theme.key_dialogTextBlack));
            titleView.setTypeface(isSelected ? AndroidUtilities.bold() : null);
            badgeView.setVisibility(isSelected ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float inset = strokePaint.getStrokeWidth() / 2f + 1f;
            rect.set(inset, inset, getWidth() - inset, getHeight() - inset);
            float r = AndroidUtilities.dp(14);
            canvas.drawRoundRect(rect, r, r, cardPaint);
            canvas.drawRoundRect(rect, r, r, strokePaint);
            super.onDraw(canvas);
        }
    }
}
