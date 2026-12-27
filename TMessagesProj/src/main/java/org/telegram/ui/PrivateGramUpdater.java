package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;
import org.telegram.margelet.MargyYou;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class PrivateGramUpdater {

    private static final String VERSION_JSON_URL = "https://privategram.duckdns.org/apk/version.json";
    private static final String DEFAULT_APK_URL = "https://privategram.duckdns.org/apk/PrivateGram.apk";
    private static final String PREFS = "privategram_updater";
    private static final String KEY_LAST_CHECK = "last_check_ms";
    private static final String KEY_LAST_PROMPTED_CODE = "last_prompted_code";
    private static final String KEY_LAST_PROMPTED_AT = "last_prompted_at_ms";
    private static final long CHECK_COOLDOWN_MS = 60L * 60 * 1000;
    private static final long PROMPT_COOLDOWN_MS = 6L * 60 * 60 * 1000;

    private static volatile boolean checking;

    private PrivateGramUpdater() {
    }

    public static void check(Activity activity, boolean force) {
        if (activity == null || activity.isFinishing()) return;
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (!force && Math.abs(now - prefs.getLong(KEY_LAST_CHECK, 0)) < CHECK_COOLDOWN_MS) {
            return;
        }
        synchronized (PrivateGramUpdater.class) {
            if (checking) return;
            checking = true;
        }
        Utilities.globalQueue.postRunnable(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(VERSION_JSON_URL).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Cache-Control", "no-cache");
                if (conn.getResponseCode() == 200) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    try (InputStream is = conn.getInputStream()) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = is.read(buf)) > 0 && out.size() < 64 * 1024) {
                            out.write(buf, 0, n);
                        }
                    }
                    JSONObject obj = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                    int remoteCode = obj.optInt("versionCode", 0);
                    String remoteName = obj.optString("versionName", "1.2");
                    String apkUrl = obj.optString("url", DEFAULT_APK_URL);
                    String notes = obj.optString("changelog", "Доступна новая версия PrivateGram с улучшениями и исправлениями.");
                    prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();

                    int localCode = getLocalVersionCode(activity);
                    boolean newer = (remoteCode > 0 && localCode > 0)
                            ? (remoteCode > localCode)
                            : isNewerVersion(remoteName, BuildVars.BUILD_VERSION_STRING);
                    if (newer && !TextUtils.isEmpty(apkUrl)) {
                        int promptedCode = prefs.getInt(KEY_LAST_PROMPTED_CODE, 0);
                        long promptedAt = prefs.getLong(KEY_LAST_PROMPTED_AT, 0);
                        if (force || promptedCode != remoteCode || Math.abs(System.currentTimeMillis() - promptedAt) >= PROMPT_COOLDOWN_MS) {
                            prefs.edit()
                                    .putInt(KEY_LAST_PROMPTED_CODE, remoteCode)
                                    .putLong(KEY_LAST_PROMPTED_AT, System.currentTimeMillis())
                                    .apply();
                            AndroidUtilities.runOnUIThread(() -> {
                                if (!activity.isFinishing()) {
                                    showUpdatePrompt(activity, remoteName, notes, apkUrl);
                                }
                            });
                        }
                    } else if (force) {
                        AndroidUtilities.runOnUIThread(() -> {
                            if (!activity.isFinishing()) {
                                android.widget.Toast.makeText(activity, "У вас установлена последняя версия PrivateGram", android.widget.Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
                synchronized (PrivateGramUpdater.class) {
                    checking = false;
                }
            }
        });
    }

    private static int getLocalVersionCode(Context ctx) {
        try {
            int vc = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionCode;
            return vc > 500000 ? vc / 10 : vc;
        } catch (Throwable ignored) {
            return 72920;
        }
    }

    private static boolean isNewerVersion(String remote, String local) {
        if (TextUtils.isEmpty(remote) || TextUtils.isEmpty(local)) return false;
        String[] rp = remote.replaceAll("[^0-9.]", "").split("\\.");
        String[] lp = local.replaceAll("[^0-9.]", "").split("\\.");
        int n = Math.max(rp.length, lp.length);
        for (int i = 0; i < n; i++) {
            int r = i < rp.length && !rp[i].isEmpty() ? Integer.parseInt(rp[i]) : 0;
            int l = i < lp.length && !lp[i].isEmpty() ? Integer.parseInt(lp[i]) : 0;
            if (r != l) return r > l;
        }
        return false;
    }

    private static void showUpdatePrompt(Activity activity, String versionName, String notes, String url) {
        if (PrivateGramSettingsActivity.getUiMode() == PrivateGramSettingsActivity.UI_MODE_M3) {
            showM3UpdateSheet(activity, versionName, notes, url);
        } else {
            showClassicUpdateDialog(activity, versionName, notes, url);
        }
    }

    private static void showClassicUpdateDialog(Activity activity, String versionName, String notes, String url) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Обновление PrivateGram " + versionName);
        builder.setMessage(notes);
        builder.setPositiveButton("Обновить", (d, w) -> downloadAndInstall(activity, versionName, url));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.show();
    }

    private static void showM3UpdateSheet(Activity activity, String versionName, String notes, String url) {
        BottomSheet sheet = new BottomSheet(activity, false);
        MargyYou.ensureRoles();
        sheet.setApplyTopPadding(false);
        sheet.setApplyBottomPadding(false);
        sheet.fixNavigationBar();

        int text = Theme.getColor(Theme.key_dialogTextBlack);
        int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2);
        int card = MargyYou.surfaceContainerHigh;
        int accent = MargyYou.primaryColor != 0 ? MargyYou.primaryColor : Theme.getColor(Theme.key_featuredStickers_addButton);
        int onAccent = MargyYou.onPrimary != 0 ? MargyYou.onPrimary : Theme.getColor(Theme.key_featuredStickers_buttonText);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(10), dp(20), dp(20));

        View handle = new View(activity);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setCornerRadius(dp(2));
        handleBg.setColor(Theme.getColor(Theme.key_sheet_scrollUp));
        handle.setBackground(handleBg);
        root.addView(handle, LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 4, 0, 18));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.msg_download);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setColorFilter(new PorterDuffColorFilter(MargyYou.onPrimaryContainer != 0 ? MargyYou.onPrimaryContainer : text, PorterDuff.Mode.SRC_IN));
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setCornerRadius(dp(18));
        iconBg.setColor(MargyYou.primaryContainer != 0 ? MargyYou.primaryContainer : card);
        icon.setBackground(iconBg);
        head.addView(icon, LayoutHelper.createLinear(54, 54));

        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(activity);
        titleView.setText("Доступно обновление");
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(text);
        titles.addView(titleView);

        TextView versionView = new TextView(activity);
        versionView.setText("PrivateGram v" + versionName);
        versionView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        versionView.setTextColor(gray);
        titles.addView(versionView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        head.addView(titles, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 16, 0, 0, 0));
        root.addView(head);

        LinearLayout notesBox = new LinearLayout(activity);
        notesBox.setOrientation(LinearLayout.VERTICAL);
        notesBox.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable notesBg = new GradientDrawable();
        notesBg.setCornerRadius(dp(18));
        notesBg.setColor(card != 0 ? card : Theme.getColor(Theme.key_windowBackgroundGray));
        notesBox.setBackground(notesBg);

        TextView notesView = new TextView(activity);
        notesView.setText(notes);
        notesView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        notesView.setLineSpacing(dp(2), 1f);
        notesView.setTextColor(text);
        notesBox.addView(notesView);
        root.addView(notesBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 16, 0, 16));

        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        TextView laterBtn = new TextView(activity);
        laterBtn.setText("Позже");
        laterBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        laterBtn.setTypeface(AndroidUtilities.bold());
        laterBtn.setGravity(Gravity.CENTER);
        laterBtn.setTextColor(MargyYou.onSecondaryContainer != 0 ? MargyYou.onSecondaryContainer : text);
        GradientDrawable laterBg = new GradientDrawable();
        laterBg.setCornerRadius(dp(24));
        laterBg.setColor(MargyYou.secondaryContainer != 0 ? MargyYou.secondaryContainer : Theme.getColor(Theme.key_windowBackgroundGray));
        laterBtn.setBackground(laterBg);
        laterBtn.setOnClickListener(v -> sheet.dismiss());
        buttons.addView(laterBtn, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 8, 0));

        TextView downloadBtn = new TextView(activity);
        downloadBtn.setText("Обновить");
        downloadBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        downloadBtn.setTypeface(AndroidUtilities.bold());
        downloadBtn.setGravity(Gravity.CENTER);
        downloadBtn.setTextColor(onAccent);
        GradientDrawable dlBg = new GradientDrawable();
        dlBg.setCornerRadius(dp(24));
        dlBg.setColor(accent);
        downloadBtn.setBackground(dlBg);
        downloadBtn.setOnClickListener(v -> {
            sheet.dismiss();
            downloadAndInstall(activity, versionName, url);
        });
        buttons.addView(downloadBtn, LayoutHelper.createLinear(0, 48, 1.4f, 8, 0, 0, 0));

        root.addView(buttons, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
        sheet.setCustomView(root);
        sheet.show();
    }

    private static void downloadAndInstall(Activity activity, String versionName, String apkUrl) {
        if (activity == null || activity.isFinishing()) return;
        final boolean[] cancelled = {false};
        AlertDialog progressDialog = new AlertDialog(activity, AlertDialog.ALERT_TYPE_MESSAGE);
        progressDialog.setTitle("Обновление PrivateGram " + versionName);
        progressDialog.setMessage("Подготовка к загрузке...");
        progressDialog.setCancelable(false);
        progressDialog.setNegativeButton(LocaleController.getString(R.string.Cancel), (d, w) -> cancelled[0] = true);
        progressDialog.show();

        Utilities.globalQueue.postRunnable(() -> {
            HttpURLConnection conn = null;
            try {
                File cacheDir = new File(activity.getFilesDir(), "cache");
                if (!cacheDir.exists()) {
                    cacheDir.mkdirs();
                }
                File tmpFile = new File(cacheDir, "PrivateGram_update.apk.part");
                File apkFile = new File(cacheDir, "PrivateGram_update.apk");

                String curUrl = apkUrl;
                for (int redir = 0; redir < 6; redir++) {
                    conn = (HttpURLConnection) new URL(curUrl).openConnection();
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("User-Agent", "PrivateGram-Updater");
                    int code = conn.getResponseCode();
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        String loc = conn.getHeaderField("Location");
                        conn.disconnect();
                        if (TextUtils.isEmpty(loc)) {
                            throw new IllegalStateException("Empty redirect");
                        }
                        curUrl = new URL(new URL(curUrl), loc).toString();
                        continue;
                    }
                    break;
                }
                if (conn == null || conn.getResponseCode() != 200) {
                    throw new IllegalStateException("HTTP " + (conn == null ? 0 : conn.getResponseCode()));
                }

                long total = conn.getContentLengthLong();
                long downloaded = 0;
                long lastUiUpdate = 0;
                try (InputStream is = conn.getInputStream(); FileOutputStream fos = new FileOutputStream(tmpFile)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) > 0) {
                        if (cancelled[0]) {
                            tmpFile.delete();
                            AndroidUtilities.runOnUIThread(progressDialog::dismiss);
                            return;
                        }
                        fos.write(buf, 0, n);
                        downloaded += n;
                        long now = System.currentTimeMillis();
                        if (now - lastUiUpdate > 250) {
                            lastUiUpdate = now;
                            final long dlSnap = downloaded;
                            final long totSnap = total;
                            AndroidUtilities.runOnUIThread(() -> {
                                if (progressDialog.isShowing()) {
                                    String msg;
                                    if (totSnap > 0) {
                                        int pct = (int) Math.min(100, (dlSnap * 100L) / totSnap);
                                        msg = String.format(Locale.US, "Загрузка: %d%% (%.1f / %.1f МБ)", pct, dlSnap / 1048576f, totSnap / 1048576f);
                                    } else {
                                        msg = String.format(Locale.US, "Загрузка: %.1f МБ", dlSnap / 1048576f);
                                    }
                                    progressDialog.setMessage(msg);
                                }
                            });
                        }
                    }
                }
                if (apkFile.exists()) {
                    apkFile.delete();
                }
                if (!tmpFile.renameTo(apkFile)) {
                    throw new IllegalStateException("Rename failed");
                }
                AndroidUtilities.runOnUIThread(() -> {
                    if (progressDialog.isShowing()) {
                        progressDialog.dismiss();
                    }
                    if (!activity.isFinishing()) {
                        boolean opened = AndroidUtilities.openForView(apkFile, "PrivateGram.apk", "application/vnd.android.package-archive", activity, null, false);
                        if (!opened) {
                            Browser.openUrl(activity, apkUrl);
                        }
                    }
                });
            } catch (Throwable e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> {
                    if (progressDialog.isShowing()) {
                        progressDialog.dismiss();
                    }
                    if (!cancelled[0] && !activity.isFinishing()) {
                        android.widget.Toast.makeText(activity, "Ошибка загрузки, открываю браузер...", android.widget.Toast.LENGTH_SHORT).show();
                        Browser.openUrl(activity, apkUrl);
                    }
                });
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }
}
