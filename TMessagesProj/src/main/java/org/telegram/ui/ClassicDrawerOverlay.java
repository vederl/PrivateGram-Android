package org.telegram.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.Easings;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Classic slide-out left Navigation Drawer used in "Старый Telegram" mode.
 */
public class ClassicDrawerOverlay extends FrameLayout {

    private final LaunchActivity launchActivity;
    private final View scrimView;
    private final LinearLayout panelView;
    private final BackupImageView avatarView;
    private final TextView nameView;
    private final TextView phoneView;
    private final ImageView themeBtn;
    private final View headerView;
    private final View dividerView;
    private final LinearLayout menuContainer;

    private float progress = 0f;
    private boolean open = false;
    private ValueAnimator animator;

    public ClassicDrawerOverlay(LaunchActivity activity) {
        super(activity);
        this.launchActivity = activity;
        setVisibility(GONE);
        setClickable(true);

        scrimView = new View(activity);
        scrimView.setBackgroundColor(0x99000000);
        scrimView.setAlpha(0f);
        scrimView.setOnClickListener(v -> close(true));
        addView(scrimView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        int panelWidth = Math.min(AndroidUtilities.dp(304), Math.max(AndroidUtilities.dp(240), AndroidUtilities.displaySize.x - AndroidUtilities.dp(56)));
        panelView = new LinearLayout(activity);
        panelView.setOrientation(LinearLayout.VERTICAL);
        panelView.setClickable(true);
        panelView.setTranslationX(-panelWidth);
        addView(panelView, LayoutHelper.createFrame(panelWidth, LayoutHelper.MATCH_PARENT, Gravity.LEFT));

        headerView = new FrameLayout(activity);
        int topInset = AndroidUtilities.statusBarHeight;
        headerView.setPadding(AndroidUtilities.dp(18), topInset + AndroidUtilities.dp(18), AndroidUtilities.dp(14), AndroidUtilities.dp(16));

        LinearLayout headerInner = new LinearLayout(activity);
        headerInner.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topRow = new LinearLayout(activity);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        avatarView = new BackupImageView(activity);
        avatarView.setRoundRadius(AndroidUtilities.dp(32));
        topRow.addView(avatarView, LayoutHelper.createLinear(62, 62));

        topRow.addView(new View(activity), LayoutHelper.createLinear(0, 1, 1f));

        themeBtn = new ImageView(activity);
        themeBtn.setScaleType(ImageView.ScaleType.CENTER);
        themeBtn.setImageResource(R.drawable.msg_theme);
        themeBtn.setBackground(Theme.createSelectorDrawable(0x33FFFFFF, 1));
        themeBtn.setOnClickListener(v -> toggleDayNight());
        topRow.addView(themeBtn, LayoutHelper.createLinear(42, 42, Gravity.TOP | Gravity.END));

        headerInner.addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        nameView = new TextView(activity);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        nameView.setTypeface(AndroidUtilities.bold());
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        headerInner.addView(nameView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 0));

        phoneView = new TextView(activity);
        phoneView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        phoneView.setSingleLine(true);
        phoneView.setEllipsize(TextUtils.TruncateAt.END);
        headerInner.addView(phoneView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        ((FrameLayout) headerView).addView(headerInner, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panelView.addView(headerView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);

        menuContainer = new LinearLayout(activity);
        menuContainer.setOrientation(LinearLayout.VERTICAL);
        menuContainer.setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(16));

        dividerView = new View(activity);
        scroll.addView(menuContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        panelView.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        rebuildMenu();
    }

    public boolean isOpen() {
        return open;
    }

    public void open(boolean animated) {
        refreshHeaderAndColors();
        rebuildMenu();
        if (animator != null) {
            animator.cancel();
        }
        open = true;
        setVisibility(VISIBLE);
        bringToFront();
        if (!animated) {
            setProgress(1f);
            return;
        }
        animator = ValueAnimator.ofFloat(progress, 1f);
        animator.setDuration(220);
        animator.setInterpolator(Easings.easeOutQuad);
        animator.addUpdateListener(a -> setProgress((float) a.getAnimatedValue()));
        animator.start();
    }

    public void close(boolean animated) {
        if (animator != null) {
            animator.cancel();
        }
        open = false;
        if (!animated) {
            setProgress(0f);
            setVisibility(GONE);
            return;
        }
        animator = ValueAnimator.ofFloat(progress, 0f);
        animator.setDuration(190);
        animator.setInterpolator(Easings.easeInOutQuad);
        animator.addUpdateListener(a -> setProgress((float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!open) {
                    setVisibility(GONE);
                }
            }
        });
        animator.start();
    }

    private void setProgress(float value) {
        progress = value;
        int w = panelView.getLayoutParams().width;
        panelView.setTranslationX(-w * (1f - value));
        scrimView.setAlpha(value);
    }

    private void refreshHeaderAndColors() {
        int barBg = Theme.getColor(Theme.key_actionBarDefault);
        int barTitle = Theme.getColor(Theme.key_actionBarDefaultTitle);
        int barIcon = Theme.getColor(Theme.key_actionBarDefaultIcon);
        int bodyBg = Theme.getColor(Theme.key_windowBackgroundWhite);

        panelView.setBackgroundColor(bodyBg);
        headerView.setBackgroundColor(barBg);
        nameView.setTextColor(barTitle);
        phoneView.setTextColor(ColorUtils.setAlphaComponent(barTitle, 200));
        themeBtn.setColorFilter(new PorterDuffColorFilter(barIcon, PorterDuff.Mode.SRC_IN));

        int acc = UserConfig.selectedAccount;
        TLRPC.User user = UserConfig.getInstance(acc).getCurrentUser();
        if (user != null) {
            AvatarDrawable ad = new AvatarDrawable(user);
            ad.setColor(ColorUtils.blendARGB(barBg, Color.WHITE, 0.2f));
            avatarView.getImageReceiver().setCurrentAccount(acc);
            avatarView.setForUserOrChat(user, ad);
            nameView.setText(UserObject.getUserName(user));
            if (!TextUtils.isEmpty(user.phone)) {
                phoneView.setText(PhoneFormat.getInstance().format("+" + user.phone));
            } else if (!TextUtils.isEmpty(user.username)) {
                phoneView.setText("@" + user.username);
            } else {
                phoneView.setText("");
            }
        }
    }

    private void rebuildMenu() {
        menuContainer.removeAllViews();
        int acc = UserConfig.selectedAccount;
        long selfId = UserConfig.getInstance(acc).getClientUserId();

        addMenuItem(R.drawable.msg_openprofile, LocaleController.getString(R.string.MyProfile), () -> launchFragment(ProfileActivity.of(selfId)));
        addMenuItem(R.drawable.msg_groups, LocaleController.getString(R.string.NewGroup), () -> launchFragment(new GroupCreateActivity(new Bundle())));
        addMenuItem(R.drawable.msg_contacts, LocaleController.getString(R.string.Contacts), () -> {
            Bundle args = new Bundle();
            args.putBoolean("needPhonebook", true);
            launchFragment(new ContactsActivity(args));
        });
        addMenuItem(R.drawable.msg_calls, LocaleController.getString(R.string.Calls), () -> launchFragment(new CallLogActivity()));
        addMenuItem(R.drawable.msg_saved, LocaleController.getString(R.string.SavedMessages), () -> {
            Bundle args = new Bundle();
            args.putLong("user_id", selfId);
            launchFragment(new ChatActivity(args));
        });
        addMenuItem(R.drawable.margy_ic_library_music, LocaleController.getString(R.string.MargyMusic), () -> launchFragment(new MargyMusicActivity()));

        dividerView.setBackgroundColor(Theme.getColor(Theme.key_divider));
        if (dividerView.getParent() != null) {
            ((LinearLayout) dividerView.getParent()).removeView(dividerView);
        }
        menuContainer.addView(dividerView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 0, 6, 0, 6));

        addMenuItem(R.drawable.msg_settings_old, LocaleController.getString(R.string.Settings), () -> launchFragment(new SettingsActivity()));
        addMenuItem(R.drawable.settings_features, "Настройки PrivateGram", () -> launchFragment(new PrivateGramSettingsActivity()));
    }

    private void addMenuItem(int iconRes, CharSequence title, Runnable onClick) {
        Context ctx = getContext();
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AndroidUtilities.dp(18), 0, AndroidUtilities.dp(18), 0);
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_chats_menuItemIcon), PorterDuff.Mode.SRC_IN));
        row.addView(iv, LayoutHelper.createLinear(24, 24, Gravity.CENTER_VERTICAL, 0, 0, 24, 0));

        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(Theme.getColor(Theme.key_chats_menuItemText));
        row.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        row.setOnClickListener(v -> {
            close(true);
            AndroidUtilities.runOnUIThread(onClick, 120);
        });
        menuContainer.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
    }

    private void launchFragment(BaseFragment fragment) {
        if (launchActivity != null && fragment != null) {
            launchActivity.presentFragment(fragment);
        }
    }

    private void toggleDayNight() {
        SharedPreferences preferences = ApplicationLoader.applicationContext.getSharedPreferences("themeconfig", Activity.MODE_PRIVATE);
        String dayThemeName = preferences.getString("lastDayTheme", "Blue");
        if (Theme.getTheme(dayThemeName) == null || Theme.getTheme(dayThemeName).isDark()) {
            dayThemeName = "Blue";
        }
        String nightThemeName = preferences.getString("lastDarkTheme", "Dark Blue");
        if (Theme.getTheme(nightThemeName) == null || !Theme.getTheme(nightThemeName).isDark()) {
            nightThemeName = "Dark Blue";
        }
        Theme.ThemeInfo target = Theme.isCurrentThemeDark() ? Theme.getTheme(dayThemeName) : Theme.getTheme(nightThemeName);
        if (target != null) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needSetDayNightTheme, target, false, null, -1);
            AndroidUtilities.runOnUIThread(this::refreshHeaderAndColors, 120);
        }
    }
}
