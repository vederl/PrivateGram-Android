package org.telegram.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Base64;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Stars.StarsController;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;
import java.util.TimeZone;

public final class PrivateGramPlugins {

    private static final String PREFS = "pg_plugins_prefs";
    private static final String KEY_PLUGINS = "plugins_json";
    private static final String KEY_SNOW = "snow_enabled";
    private static final String KEY_SEEDED = "pypy_seeded";
    private static final long BEAR_GIFT_ID = 9000000000000017L;
    private static final Random RNG = new Random();

    private static JSONArray cachedPlugins;

    private PrivateGramPlugins() {}

    public static boolean isSnowEnabled() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return true;
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SNOW, true);
    }

    public static void setSnowEnabled(Context ctx, boolean enabled) {
        if (ctx == null) ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SNOW, enabled).apply();
        PrivateGramSnowView.refreshGlobal();
    }

    public static synchronized JSONArray getPlugins(Context ctx) {
        if (cachedPlugins != null) {
            try {
                return new JSONArray(cachedPlugins.toString());
            } catch (Exception ignored) {}
        }
        if (ctx == null) ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return new JSONArray();
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_PLUGINS, "[]");
        JSONArray arr;
        try {
            arr = new JSONArray(raw);
        } catch (Exception e) {
            arr = new JSONArray();
        }
        if (!prefs.getBoolean(KEY_SEEDED, false)) {
            try {
                arr.put(makePreset("pypy_bears", ".pypy -> 5 мишек (ТЕСТ)", ".pypy", "send_gift", true, null));
                arr.put(makePreset("pg_calc", "Калькулятор (.calc 2^8+sqrt(16))", ".calc", "calc", false, null));
                arr.put(makePreset("pg_roll", "Рандом (.roll 100)", ".roll", "roll", false, null));
                arr.put(makePreset("pg_info", "Инфо о чате (.info)", ".info", "chat_info", false, null));
                arr.put(makePreset("pg_time", "Время и Unix (.time)", ".time", "time", false, null));
                prefs.edit()
                        .putString(KEY_PLUGINS, arr.toString())
                        .putBoolean(KEY_SEEDED, true)
                        .apply();
            } catch (Exception ignored) {}
        }
        cachedPlugins = arr;
        try {
            return new JSONArray(arr.toString());
        } catch (Exception e) {
            return arr;
        }
    }

    private static JSONObject makePreset(String id, String name, String cmd, String action, boolean dmOnly, String messageText) {
        JSONObject obj = new JSONObject();
        try {
            obj.put("id", id);
            obj.put("name", name);
            obj.put("author", "@vederl");
            obj.put("version", "1.2");
            obj.put("enabled", true);
            obj.put("command", cmd);
            obj.put("action", action);
            obj.put("dm_only", dmOnly);
            if ("send_gift".equals(action)) {
                obj.put("gift_id", BEAR_GIFT_ID);
                obj.put("count", 5);
                obj.put("caption", "ТЕСТ");
            }
            if (!TextUtils.isEmpty(messageText)) {
                obj.put("message_text", messageText);
            }
        } catch (Exception ignored) {}
        return obj;
    }

    public static synchronized void savePlugins(Context ctx, JSONArray arr) {
        if (ctx == null) ctx = ApplicationLoader.applicationContext;
        if (ctx == null || arr == null) return;
        cachedPlugins = arr;
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PLUGINS, arr.toString())
                .apply();
    }

    public static void applyPluginEffects(Context ctx, JSONObject obj) {
        if (ctx == null || obj == null) return;
        if (obj.has("snow_enabled")) {
            setSnowEnabled(ctx, obj.optBoolean("snow_enabled", true));
        }
        if (obj.has("card_theme")) {
            ctx.getSharedPreferences("gram_card_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putInt("card_theme", obj.optInt("card_theme", 0))
                    .apply();
        }
    }

    public static boolean handleOutgoingCommand(int account, long dialogId, String text) {
        if (TextUtils.isEmpty(text)) return false;
        String raw = text.trim();
        if (!raw.startsWith(".")) return false;
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return false;
        JSONArray arr = getPlugins(ctx);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject p = arr.optJSONObject(i);
            if (p == null || !p.optBoolean("enabled", true)) continue;
            String pCmd = p.optString("command", "").trim();
            if (pCmd.isEmpty()) continue;
            boolean exact = raw.equalsIgnoreCase(pCmd);
            boolean withArg = raw.length() > pCmd.length()
                    && raw.regionMatches(true, 0, pCmd, 0, pCmd.length())
                    && Character.isWhitespace(raw.charAt(pCmd.length()));
            if (!exact && !withArg) continue;

            String arg = withArg ? raw.substring(pCmd.length()).trim() : "";
            boolean dmOnly = p.optBoolean("dm_only", false);
            if (dmOnly && dialogId <= 0) {
                AndroidUtilities.runOnUIThread(() ->
                        Toast.makeText(ctx, "Команда " + pCmd + " работает только в ЛС", Toast.LENGTH_SHORT).show());
                return true;
            }
            String action = p.optString("action", "send_text");
            if ("send_gift".equalsIgnoreCase(action)) {
                long giftId = p.optLong("gift_id", BEAR_GIFT_ID);
                int count = Math.max(1, Math.min(20, p.optInt("count", 5)));
                String caption = TextUtils.isEmpty(arg) ? p.optString("caption", "ТЕСТ") : arg;
                sendGiftBatch(account, dialogId, giftId, count, caption);
                return true;
            } else if ("send_text".equalsIgnoreCase(action)) {
                String msg = p.optString("message_text", "");
                if (!arg.isEmpty()) {
                    msg = msg.isEmpty() ? arg : msg.replace("{arg}", arg);
                }
                if (!msg.isEmpty()) {
                    sendMessage(account, dialogId, msg);
                }
                return true;
            } else if ("toast".equalsIgnoreCase(action)) {
                String msg = arg.isEmpty() ? p.optString("message_text", p.optString("name", "Plugin executed")) : arg;
                AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show());
                return true;
            } else if ("calc".equalsIgnoreCase(action) || "eval".equalsIgnoreCase(action)) {
                if (arg.isEmpty()) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, "Пример: " + pCmd + " 2^8+sqrt(16)", Toast.LENGTH_SHORT).show());
                    return true;
                }
                try {
                    double res = evalMath(arg);
                    String formatted = new DecimalFormat("0.######").format(res);
                    sendMessage(account, dialogId, arg + " = " + formatted);
                } catch (Exception e) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, "Ошибка выражения: " + arg, Toast.LENGTH_SHORT).show());
                }
                return true;
            } else if ("roll".equalsIgnoreCase(action)) {
                int max = 100;
                if (!arg.isEmpty()) {
                    try {
                        max = Math.max(2, Math.min(1_000_000, Integer.parseInt(arg)));
                    } catch (Exception ignored) {}
                }
                int val = RNG.nextInt(max) + 1;
                sendMessage(account, dialogId, "🎲 Выпало: " + val + " (1–" + max + ")");
                return true;
            } else if ("flip".equalsIgnoreCase(action)) {
                if (!arg.isEmpty() && arg.contains("|")) {
                    String[] opts = arg.split("\\|");
                    String picked = opts[RNG.nextInt(opts.length)].trim();
                    sendMessage(account, dialogId, "🎯 Выбор: " + picked);
                } else {
                    sendMessage(account, dialogId, RNG.nextBoolean() ? "🪙 Орёл" : "🪙 Решка");
                }
                return true;
            } else if ("ping".equalsIgnoreCase(action)) {
                String timeStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
                sendMessage(account, dialogId, "PrivateGram v1.4.1 · privategram.duckdns.org (:8443 / :2398) · " + timeStr);
                return true;
            } else if ("time".equalsIgnoreCase(action)) {
                Date now = new Date();
                SimpleDateFormat localFmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                SimpleDateFormat utcFmt = new SimpleDateFormat("HH:mm:ss 'UTC'", Locale.US);
                utcFmt.setTimeZone(TimeZone.getTimeZone("UTC"));
                long unix = now.getTime() / 1000L;
                sendMessage(account, dialogId, "🕒 " + localFmt.format(now) + "\nUTC: " + utcFmt.format(now) + "\nUnix: " + unix);
                return true;
            } else if ("b64".equalsIgnoreCase(action)) {
                if (arg.isEmpty()) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, "Пример: " + pCmd + " привет", Toast.LENGTH_SHORT).show());
                    return true;
                }
                String encoded = Base64.encodeToString(arg.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
                sendMessage(account, dialogId, encoded);
                return true;
            } else if ("unb64".equalsIgnoreCase(action)) {
                if (arg.isEmpty()) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, "Пример: " + pCmd + " SGVsbG8=", Toast.LENGTH_SHORT).show());
                    return true;
                }
                try {
                    String decoded = new String(Base64.decode(arg, Base64.DEFAULT), StandardCharsets.UTF_8);
                    sendMessage(account, dialogId, decoded);
                } catch (Exception e) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, "Некорректный Base64", Toast.LENGTH_SHORT).show());
                }
                return true;
            } else if ("hash".equalsIgnoreCase(action)) {
                if (arg.isEmpty()) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, "Пример: " + pCmd + " текст", Toast.LENGTH_SHORT).show());
                    return true;
                }
                sendMessage(account, dialogId, "SHA-256: " + digestHex("SHA-256", arg) + "\nMD5: " + digestHex("MD5", arg));
                return true;
            } else if ("mono".equalsIgnoreCase(action)) {
                String src = arg.isEmpty() ? p.optString("message_text", "") : arg;
                if (!src.isEmpty()) {
                    sendMessage(account, dialogId, "```\n" + src + "\n```");
                }
                return true;
            } else if ("http_get".equalsIgnoreCase(action)) {
                String targetUrl = arg.isEmpty() ? p.optString("url", "") : arg;
                if (TextUtils.isEmpty(targetUrl) || (!targetUrl.startsWith("https://") && !targetUrl.startsWith("http://"))) {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, "Укажите URL: " + pCmd + " https://...", Toast.LENGTH_SHORT).show());
                    return true;
                }
                fetchAndSend(account, dialogId, targetUrl);
                return true;
            } else if ("chat_info".equalsIgnoreCase(action)) {
                String info = buildChatInfo(account, dialogId);
                if ("send".equalsIgnoreCase(arg)) {
                    sendMessage(account, dialogId, info);
                } else {
                    AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, info, Toast.LENGTH_LONG).show());
                }
                return true;
            } else if ("reverse".equalsIgnoreCase(action)) {
                String src = arg.isEmpty() ? p.optString("message_text", "PrivateGram") : arg;
                sendMessage(account, dialogId, new StringBuilder(src).reverse().toString());
                return true;
            }
        }
        return false;
    }

    private static void fetchAndSend(int account, long dialogId, String targetUrl) {
        Utilities.globalQueue.postRunnable(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(targetUrl).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("User-Agent", "PrivateGram-Plugin");
                int code = conn.getResponseCode();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream()) {
                    if (in != null) {
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) > 0 && out.size() < 4096) {
                            out.write(buf, 0, n);
                        }
                    }
                }
                String body = new String(out.toByteArray(), StandardCharsets.UTF_8).trim();
                if (body.length() > 800) {
                    body = body.substring(0, 800) + "…";
                }
                String msg = "HTTP " + code + " (" + targetUrl + ")\n" + body;
                AndroidUtilities.runOnUIThread(() -> sendMessage(account, dialogId, msg));
            } catch (Throwable t) {
                Context ctx = ApplicationLoader.applicationContext;
                if (ctx != null) {
                    AndroidUtilities.runOnUIThread(() ->
                            Toast.makeText(ctx, "Ошибка запроса: " + t.getMessage(), Toast.LENGTH_SHORT).show());
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private static String digestHex(String algo, String input) {
        try {
            MessageDigest md = MessageDigest.getInstance(algo);
            byte[] bytes = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return "error";
        }
    }

    private static void sendMessage(int account, long dialogId, String text) {
        SendMessagesHelper.getInstance(account).sendMessage(
                SendMessagesHelper.SendMessageParams.of(text, dialogId));
    }

    private static String buildChatInfo(int account, long dialogId) {
        MessagesController mc = MessagesController.getInstance(account);
        if (dialogId > 0) {
            TLRPC.User user = mc.getUser(dialogId);
            String name = user != null ? ((user.first_name != null ? user.first_name : "") + " " + (user.last_name != null ? user.last_name : "")).trim() : "Пользователь";
            String uname = (user != null && !TextUtils.isEmpty(user.username)) ? "@" + user.username : "без юзернейма";
            return name + " (" + uname + ") · ID: " + dialogId;
        } else {
            TLRPC.Chat chat = mc.getChat(-dialogId);
            String title = chat != null && !TextUtils.isEmpty(chat.title) ? chat.title : "Чат";
            String uname = (chat != null && !TextUtils.isEmpty(chat.username)) ? "@" + chat.username : "приватный";
            return title + " (" + uname + ") · ID: " + dialogId;
        }
    }

    // Recursive-descent math evaluator (+ - * / % ^ parentheses sqrt/abs/round)
    private static double evalMath(String expr) {
        final String s = expr.replaceAll("\\s+", "").toLowerCase(Locale.US);
        final int[] pos = {0};
        double val = parseExpr(s, pos);
        if (pos[0] != s.length()) throw new IllegalArgumentException("Unexpected char");
        return val;
    }

    private static double parseExpr(String s, int[] p) {
        double x = parseTerm(s, p);
        while (p[0] < s.length()) {
            char c = s.charAt(p[0]);
            if (c == '+') { p[0]++; x += parseTerm(s, p); }
            else if (c == '-') { p[0]++; x -= parseTerm(s, p); }
            else break;
        }
        return x;
    }

    private static double parseTerm(String s, int[] p) {
        double x = parsePower(s, p);
        while (p[0] < s.length()) {
            char c = s.charAt(p[0]);
            if (c == '*') { p[0]++; x *= parsePower(s, p); }
            else if (c == '/') { p[0]++; double d = parsePower(s, p); if (d == 0) throw new ArithmeticException(); x /= d; }
            else if (c == '%') { p[0]++; x %= parsePower(s, p); }
            else break;
        }
        return x;
    }

    private static double parsePower(String s, int[] p) {
        double base = parseFactor(s, p);
        if (p[0] < s.length() && s.charAt(p[0]) == '^') {
            p[0]++;
            return Math.pow(base, parsePower(s, p));
        }
        return base;
    }

    private static double parseFactor(String s, int[] p) {
        if (p[0] < s.length() && s.charAt(p[0]) == '+') { p[0]++; return parseFactor(s, p); }
        if (p[0] < s.length() && s.charAt(p[0]) == '-') { p[0]++; return -parseFactor(s, p); }
        if (p[0] < s.length() && s.charAt(p[0]) == '(') {
            p[0]++;
            double x = parseExpr(s, p);
            if (p[0] >= s.length() || s.charAt(p[0]) != ')') throw new IllegalArgumentException("Missing )");
            p[0]++;
            return x;
        }
        if (p[0] < s.length() && Character.isLetter(s.charAt(p[0]))) {
            int startFn = p[0];
            while (p[0] < s.length() && Character.isLetter(s.charAt(p[0]))) p[0]++;
            String fn = s.substring(startFn, p[0]);
            if ("pi".equals(fn)) return Math.PI;
            if ("e".equals(fn)) return Math.E;
            if (p[0] >= s.length() || s.charAt(p[0]) != '(') throw new IllegalArgumentException("Expected (");
            p[0]++;
            double arg = parseExpr(s, p);
            if (p[0] >= s.length() || s.charAt(p[0]) != ')') throw new IllegalArgumentException("Missing )");
            p[0]++;
            if ("sqrt".equals(fn)) return Math.sqrt(arg);
            if ("abs".equals(fn)) return Math.abs(arg);
            if ("round".equals(fn)) return Math.round(arg);
            throw new IllegalArgumentException("Unknown function: " + fn);
        }
        int start = p[0];
        while (p[0] < s.length() && (Character.isDigit(s.charAt(p[0])) || s.charAt(p[0]) == '.')) p[0]++;
        if (start == p[0]) throw new IllegalArgumentException("Number expected");
        return Double.parseDouble(s.substring(start, p[0]));
    }

    private static void sendGiftBatch(int account, long dialogId, long giftId, int count, String caption) {
        Context ctx = ApplicationLoader.applicationContext;
        StarsController stars = StarsController.getInstance(account);
        TL_stars.StarGift resolved = stars.getStarGift(giftId);
        if (resolved == null) {
            resolved = new TL_stars.TL_starGift();
            resolved.id = giftId;
        }
        final TL_stars.StarGift gift = resolved;
        final TLRPC.TL_textWithEntities msgText;
        if (!TextUtils.isEmpty(caption)) {
            msgText = new TLRPC.TL_textWithEntities();
            msgText.text = caption;
        } else {
            msgText = null;
        }
        for (int i = 0; i < count; i++) {
            final int idx = i;
            AndroidUtilities.runOnUIThread(() -> {
                stars.buyStarGift(gift, false, false, dialogId, msgText, (ok, err) -> {
                    if (idx == count - 1 && ctx != null) {
                        Toast.makeText(ctx, ok ? ("Отправлено подарков: " + count) : ("Ошибка: " + err), Toast.LENGTH_SHORT).show();
                    }
                });
            }, i * 250L);
        }
    }

    public static void showPresetPicker(Context ctx, Runnable onChanged) {
        if (ctx == null) return;
        final JSONObject[] presets = new JSONObject[]{
                makePreset("pg_calc", "Калькулятор (.calc 2^8+sqrt(16))", ".calc", "calc", false, null),
                makePreset("pg_roll", "Рандомайзер (.roll 100)", ".roll", "roll", false, null),
                makePreset("pg_flip", "Монетка / выбор (.flip да|нет)", ".flip", "flip", false, null),
                makePreset("pg_time", "Время и Unix (.time)", ".time", "time", false, null),
                makePreset("pg_b64", "Base64 шифр (.b64 текст)", ".b64", "b64", false, null),
                makePreset("pg_unb64", "Base64 декод (.unb64 код)", ".unb64", "unb64", false, null),
                makePreset("pg_hash", "Хеш SHA-256/MD5 (.hash текст)", ".hash", "hash", false, null),
                makePreset("pg_fetch", "HTTP GET запрос (.fetch url)", ".fetch", "http_get", false, null),
                makePreset("pg_ping", "Статус клиента (.ping)", ".ping", "ping", false, null),
                makePreset("pg_info", "ID и инфо чата (.info)", ".info", "chat_info", false, null),
                makePreset("pg_rev", "Текст наоборот (.rev текст)", ".rev", "reverse", false, null),
                makePreset("pypy_bears", "5 мишек в ЛС (.pypy)", ".pypy", "send_gift", true, null)
        };
        String[] titles = new String[presets.length];
        for (int i = 0; i < presets.length; i++) {
            titles[i] = presets[i].optString("name");
        }
        new AlertDialog.Builder(ctx)
                .setTitle("Установить готовый пресет")
                .setItems(titles, (d, which) -> {
                    JSONArray arr = getPlugins(ctx);
                    JSONObject picked = presets[which];
                    String cmd = picked.optString("command");
                    for (int i = arr.length() - 1; i >= 0; i--) {
                        JSONObject existing = arr.optJSONObject(i);
                        if (existing != null && cmd.equalsIgnoreCase(existing.optString("command"))) {
                            arr.remove(i);
                        }
                    }
                    arr.put(picked);
                    savePlugins(ctx, arr);
                    Toast.makeText(ctx, "Установлено: " + cmd, Toast.LENGTH_SHORT).show();
                    if (onChanged != null) onChanged.run();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    public static void showCommandDetailsDialog(Context ctx, int index, Runnable onChanged) {
        if (ctx == null) return;
        JSONArray arr = getPlugins(ctx);
        if (index < 0 || index >= arr.length()) return;
        JSONObject p = arr.optJSONObject(index);
        if (p == null) return;
        boolean on = p.optBoolean("enabled", true);
        String[] actions = new String[]{
                on ? "Выключить команду" : "Включить команду",
                "Редактировать JSON",
                "Удалить команду"
        };
        new AlertDialog.Builder(ctx)
                .setTitle(p.optString("name", p.optString("command", "Команда")))
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        try {
                            p.put("enabled", !on);
                            savePlugins(ctx, arr);
                            if (onChanged != null) onChanged.run();
                        } catch (Exception ignored) {}
                    } else if (which == 1) {
                        showEditJsonDialog(ctx, index, onChanged);
                    } else if (which == 2) {
                        arr.remove(index);
                        savePlugins(ctx, arr);
                        Toast.makeText(ctx, "Команда удалена", Toast.LENGTH_SHORT).show();
                        if (onChanged != null) onChanged.run();
                    }
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private static void showEditJsonDialog(Context ctx, int index, Runnable onChanged) {
        JSONArray arr = getPlugins(ctx);
        JSONObject cur = arr.optJSONObject(index);
        if (cur == null) return;
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(16);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText input = new EditText(ctx);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(6);
        try {
            input.setText(cur.toString(2));
        } catch (Exception e) {
            input.setText(cur.toString());
        }
        box.addView(input);

        new AlertDialog.Builder(ctx)
                .setTitle("Редактор .pgplug")
                .setView(box)
                .setPositiveButton("Сохранить", (d, w) -> {
                    try {
                        JSONObject updated = new JSONObject(input.getText().toString().trim());
                        arr.put(index, updated);
                        savePlugins(ctx, arr);
                        applyPluginEffects(ctx, updated);
                        Toast.makeText(ctx, "Сохранено", Toast.LENGTH_SHORT).show();
                        if (onChanged != null) onChanged.run();
                    } catch (Exception e) {
                        Toast.makeText(ctx, "Неверный JSON", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    public static void exportToClipboard(Context ctx) {
        if (ctx == null) return;
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("pgplug_commands", getPlugins(ctx).toString()));
            Toast.makeText(ctx, "JSON команд скопирован в буфер обмена", Toast.LENGTH_SHORT).show();
        }
    }

    public static void importFromClipboard(Context ctx, Runnable onChanged) {
        if (ctx == null) return;
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) {
            Toast.makeText(ctx, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence text = cm.getPrimaryClip().getItemAt(0).coerceToText(ctx);
        String raw = text != null ? text.toString().trim() : "";
        try {
            JSONArray cur = getPlugins(ctx);
            if (raw.startsWith("[")) {
                JSONArray incoming = new JSONArray(raw);
                for (int i = 0; i < incoming.length(); i++) {
                    JSONObject obj = incoming.optJSONObject(i);
                    if (obj != null) cur.put(obj);
                }
            } else {
                JSONObject obj = new JSONObject(raw);
                if (!obj.has("enabled")) obj.put("enabled", true);
                cur.put(obj);
            }
            savePlugins(ctx, cur);
            Toast.makeText(ctx, "Команды импортированы!", Toast.LENGTH_SHORT).show();
            if (onChanged != null) onChanged.run();
        } catch (Exception e) {
            Toast.makeText(ctx, "В буфере не найден валидный .pgplug JSON", Toast.LENGTH_SHORT).show();
        }
    }

    public static void showPluginManager(Context ctx) {
        if (ctx == null) return;
        JSONArray arr = getPlugins(ctx);
        String[] labels = new String[arr.length() + 1];
        for (int i = 0; i < arr.length(); i++) {
            JSONObject p = arr.optJSONObject(i);
            String name = p != null ? p.optString("name", "Plugin") : "Plugin";
            boolean on = p == null || p.optBoolean("enabled", true);
            labels[i] = (on ? "[ВКЛ] " : "[ВЫКЛ] ") + name;
        }
        labels[arr.length()] = "+ Добавить команду (.pgplug JSON)";

        AlertDialog.Builder b = new AlertDialog.Builder(ctx);
        b.setTitle("Команды PrivateGram (.pgplug)");
        b.setItems(labels, (d, which) -> {
            if (which == arr.length()) {
                showAddPluginDialog(ctx, null);
                return;
            }
            showCommandDetailsDialog(ctx, which, () -> showPluginManager(ctx));
        });
        b.setNegativeButton("Закрыть", null);
        b.show();
    }

    public static void showAddPluginDialog(Context ctx) {
        showAddPluginDialog(ctx, null);
    }

    public static void showAddPluginDialog(Context ctx, Runnable onChanged) {
        if (ctx == null) return;
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = AndroidUtilities.dp(16);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText input = new EditText(ctx);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(5);
        input.setText("{\"id\":\"custom_cmd\",\"name\":\"Мой шаблон\",\"command\":\".hi\",\"action\":\"send_text\",\"dm_only\":false,\"message_text\":\"Привет из PrivateGram!\",\"enabled\":true}");
        box.addView(input);

        AlertDialog.Builder b = new AlertDialog.Builder(ctx);
        b.setTitle("Новая команда .pgplug");
        b.setView(box);
        b.setPositiveButton("Добавить", (d, w) -> {
            try {
                JSONObject obj = new JSONObject(input.getText().toString().trim());
                if (!obj.has("enabled")) obj.put("enabled", true);
                if (!obj.has("name")) obj.put("name", obj.optString("command", "Custom .pgplug"));
                JSONArray arr = getPlugins(ctx);
                arr.put(obj);
                savePlugins(ctx, arr);
                applyPluginEffects(ctx, obj);
                Toast.makeText(ctx, "Команда добавлена!", Toast.LENGTH_SHORT).show();
                if (onChanged != null) onChanged.run();
            } catch (Exception e) {
                Toast.makeText(ctx, "Неверный JSON .pgplug", Toast.LENGTH_SHORT).show();
            }
        });
        b.setNegativeButton("Отмена", null);
        b.show();
    }
}
