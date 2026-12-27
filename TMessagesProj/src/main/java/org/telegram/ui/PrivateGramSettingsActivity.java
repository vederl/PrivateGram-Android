package org.telegram.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.graphics.ColorUtils;

import org.telegram.margelet.MargeletConfig;
import org.telegram.margelet.MargeletPlugins;
import org.telegram.margelet.MargyYou;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.AppIconsSelectorCell;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.Wallet.PrivateGramWalletHelper;

import java.util.ArrayList;

public class PrivateGramSettingsActivity extends UniversalFragment {

    private static final String PREFS_UI = "privategram_ui_prefs";
    private static final String KEY_UI_MODE = "ui_mode";
    public static final int UI_MODE_M3 = 0;
    public static final int UI_MODE_REGULAR = 1;
    public static final int UI_MODE_OLD = 2;

    private static final int ID_PLUGINS = 1;
    private static final int ID_SNOW = 2;
    private static final int ID_ICONS = 3;
    private static final int ID_CARD_STYLE = 4;
    private static final int ID_PROFILE_COLOR = 7;
    private static final int ID_UI_STYLE = 8;
    private static final int ID_MUSIC_PLAYER = 9;
    private static final int ID_THEMES = 10;
    private static final int ID_CHECK_UPDATE = 11;
    private static final int ID_SUPPORT = 5;
    private static final int ID_CHANNEL = 6;

    private UniversalAdapter lastAdapter;

    public static int getUiMode() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return MargyYou.on() ? UI_MODE_M3 : UI_MODE_REGULAR;
        }
        int saved = ctx.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE).getInt(KEY_UI_MODE, -1);
        if (saved >= UI_MODE_M3 && saved <= UI_MODE_OLD) {
            return saved;
        }
        return MargyYou.on() ? UI_MODE_M3 : UI_MODE_REGULAR;
    }

    public static void setUiMode(int mode) {
        if (mode < UI_MODE_M3 || mode > UI_MODE_OLD) {
            mode = UI_MODE_M3;
        }
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            ctx.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
                    .edit()
                    .putInt(KEY_UI_MODE, mode)
                    .apply();
        }
        MargyYou.setEnabled(mode == UI_MODE_M3);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
    }

    public static boolean isOldTelegramUi() {
        return getUiMode() == UI_MODE_OLD;
    }

    private static String uiModeTitle(int mode) {
        if (mode == UI_MODE_REGULAR) return "Обычный интерфейс";
        if (mode == UI_MODE_OLD) return "Классический интерфейс";
        return "M3 Expressive";
    }

    @Override
    protected CharSequence getTitle() {
        return "PrivateGram";
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        lastAdapter = adapter;
        Context ctx = getContext();
        if (ctx != null) {
            items.add(UItem.asCustom(buildBrandCard(ctx)));
        }

        int pyCount = MargeletPlugins.installed().size();
        items.add(UItem.asHeader("Плагины и автоматизация"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_PLUGINS, 0xFFF09F1B, 0xFFE18A11, R.drawable.settings_features,
                "Плагины (.plugin)",
                "Установлено: " + pyCount + (MargeletConfig.pluginsEnabled() ? " · движок включён" : " · выключен")));

        items.add(UItem.asHeader("Внешний вид и темы"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_THEMES, 0xFF2B6CB0, 0xFF1A4971, R.drawable.msg_colors,
                "Темы с предпросмотром",
                currentThemeLabel() + " · живое превью"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_UI_STYLE, 0xFF7E57C2, 0xFF5E35B1, R.drawable.margy_ic_palette,
                "Стиль интерфейса", uiModeTitle(getUiMode())));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_ICONS, 0xFF55CA47, 0xFF27B434, R.drawable.settings_account,
                "Иконка приложения",
                "Выбрана: " + PrivateGramIconsSheet.getCurrentIconTitle()));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_CARD_STYLE, 0xFF75A5E8, 0xFF5887CE, R.drawable.settings_gram_24,
                "Стиль карточки Gram", "Цвет и стикеры из наборов"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_PROFILE_COLOR, 0xFFE95C8F, 0xFFC43B74, R.drawable.settings_account,
                "Кастомизация профиля", "Цвет, фон, статус"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_SNOW, 0xFF3095F5, 0xFF1D7CE0, R.drawable.settings_chat,
                "Снежинки в интерфейсе", PrivateGramPlugins.isSnowEnabled() ? "Включены" : "Выключены"));

        items.add(UItem.asShadow(null));
        items.add(UItem.asHeader("Инструменты и PrivateGram"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_MUSIC_PLAYER, 0xFF009688, 0xFF00796B, R.drawable.margy_ic_library_music,
                "Музыкальный плеер", "Локальная музыка, плейлисты и текст"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_CHECK_UPDATE, 0xFF3095F5, 0xFF1D7CE0, R.drawable.msg_download,
                "Проверить обновление", "Текущая версия v1.4.1"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_SUPPORT, 0xFF1EA362, 0xFF0B8548, R.drawable.settings_ask,
                "Поддержка", "@vederl"));
        items.add(SettingsActivity.SettingCell.Factory.of(
                ID_CHANNEL, 0xFF3095F5, 0xFF1D7CE0, R.drawable.settings_channel,
                "Официальный канал", "@privategram_officiall"));
        items.add(UItem.asShadow("PrivateGram v1.4.1 — FakeTLS :8443 / :2398, живые темы, плагины .plugin и классический режим"));
    }

    private View buildBrandCard(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(AndroidUtilities.dp(18), AndroidUtilities.dp(14), AndroidUtilities.dp(18), AndroidUtilities.dp(14));
        card.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

        LauncherIconController.LauncherIcon activeIcon = PrivateGramIconsSheet.getCurrentIcon();
        AppIconsSelectorCell.AdaptiveIconImageView iconView = new AppIconsSelectorCell.AdaptiveIconImageView(ctx);
        iconView.setPadding(AndroidUtilities.dp(4));
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setCornerRadius(AndroidUtilities.dp(14));
        iconBg.setColor(Color.WHITE);
        iconView.setBackground(iconBg);
        iconView.setImageResource(activeIcon.background);
        iconView.setForeground(activeIcon.foreground);
        card.addView(iconView, LayoutHelper.createLinear(52, 52, Gravity.CENTER_VERTICAL, 0, 0, 14, 0));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(ctx);
        title.setText("PrivateGram v1.4.1");
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));

        TextView sub = new TextView(ctx);
        sub.setText(uiModeTitle(getUiMode()) + " · " + currentThemeLabel());
        sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        sub.setTextColor(ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText3), 230));

        col.addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        col.addView(sub, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        card.addView(col, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        return card;
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item == null) return;
        Activity act = getParentActivity();
        switch (item.id) {
            case ID_PLUGINS:
                presentFragment(new MargeletPluginsActivity());
                break;
            case ID_UI_STYLE:
                if (act != null) showUiModePicker(act);
                break;
            case ID_THEMES:
                presentFragment(new ThemeActivity(ThemeActivity.THEME_TYPE_THEMES_BROWSER));
                break;
            case ID_CHECK_UPDATE:
                if (act != null) {
                    Toast.makeText(act, "Проверка обновлений...", Toast.LENGTH_SHORT).show();
                    PrivateGramUpdater.check(act, true);
                }
                break;
            case ID_MUSIC_PLAYER:
                presentFragment(new MargyMusicActivity());
                break;
            case ID_SNOW:
                if (act != null) {
                    boolean next = !PrivateGramPlugins.isSnowEnabled();
                    PrivateGramPlugins.setSnowEnabled(act, next);
                    Toast.makeText(act, next ? "Снежинки включены" : "Снежинки выключены", Toast.LENGTH_SHORT).show();
                    if (lastAdapter != null) lastAdapter.update(true);
                }
                break;
            case ID_ICONS:
                if (act != null) {
                    PrivateGramIconsSheet.show(act, () -> {
                        if (lastAdapter != null) lastAdapter.update(true);
                    });
                }
                break;
            case ID_CARD_STYLE:
                if (act != null) PrivateGramWalletHelper.showCustomizeDialog(act, null);
                break;
            case ID_PROFILE_COLOR:
                presentFragment(new PeerColorActivity(0).startOnProfile());
                break;
            case ID_SUPPORT:
                getMessagesController().openByUserName("vederl", this, 0);
                break;
            case ID_CHANNEL:
                getMessagesController().openByUserName("privategram_officiall", this, 0);
                break;
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private static String currentThemeLabel() {
        Theme.ThemeInfo cur = Theme.getCurrentTheme();
        return cur != null ? cur.getName() : "Classic";
    }

    private void showUiModePicker(Activity act) {
        int cur = getUiMode();
        String[] options = new String[]{
                (cur == UI_MODE_M3 ? "[Активен] " : "") + "M3 Expressive (Material You)",
                (cur == UI_MODE_REGULAR ? "[Активен] " : "") + "Обычный интерфейс (нижние вкладки)",
                (cur == UI_MODE_OLD ? "[Активен] " : "") + "Классический интерфейс (цветная шапка и меню слева)"
        };
        AlertDialog.Builder b = new AlertDialog.Builder(act);
        b.setTitle("Стиль интерфейса");
        b.setItems(options, (d, which) -> {
            setUiMode(which);
            Toast.makeText(act, "Режим: " + uiModeTitle(which), Toast.LENGTH_SHORT).show();
            if (lastAdapter != null) lastAdapter.update(true);
        });
        b.setNegativeButton(LocaleController.getString(R.string.Close), null);
        b.show();
    }
}
