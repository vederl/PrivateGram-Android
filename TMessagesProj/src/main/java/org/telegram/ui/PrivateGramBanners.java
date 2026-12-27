package org.telegram.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;
import android.util.LruCache;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Syncs custom profile banners with the PrivateGram server and caches them locally.
 */
public final class PrivateGramBanners {

    public static final int REQUEST_CODE_PICK_BANNER = 47210;
    private static final String BANNER_BASE_URL = "https://privategram.duckdns.org/v1/otp/banner";
    private static final String PREFS = "pg_banners_prefs";
    private static final long NEGATIVE_TTL_MS = 25_000L;
    private static final long REVALIDATE_MS = 15_000L;
    private static final int MAX_DIM_W = 1280;
    private static final int MAX_DIM_H = 720;

    private static final LruCache<Long, Bitmap> MEMORY_CACHE = new LruCache<Long, Bitmap>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(Long key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    private static final ConcurrentHashMap<Long, Long> NEGATIVE_UNTIL = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Long> LAST_CHECK_MS = new ConcurrentHashMap<>();

    private PrivateGramBanners() {}

    public static boolean hasCachedBanner(long userId) {
        if (userId <= 0) return false;
        Bitmap b = MEMORY_CACHE.get(userId);
        if (b != null && !b.isRecycled()) return true;
        File f = getCacheFile(userId);
        return f != null && f.exists() && f.length() > 16;
    }

    public static void loadBanner(long userId, Utilities.Callback<Bitmap> callback) {
        if (userId <= 0) {
            if (callback != null) callback.run(null);
            return;
        }
        Bitmap mem = MEMORY_CACHE.get(userId);
        if (mem != null && !mem.isRecycled()) {
            if (callback != null) callback.run(mem);
            long now = System.currentTimeMillis();
            Long last = LAST_CHECK_MS.get(userId);
            if (last != null && now - last < REVALIDATE_MS) {
                return;
            }
        }

        long now = System.currentTimeMillis();
        Long negUntil = NEGATIVE_UNTIL.get(userId);
        if (mem == null && negUntil != null && now < negUntil) {
            if (callback != null) callback.run(null);
            return;
        }

        Utilities.globalQueue.postRunnable(() -> {
            File cacheFile = getCacheFile(userId);
            Bitmap diskBmp = null;
            if (mem == null && cacheFile != null && cacheFile.exists() && cacheFile.length() > 16) {
                diskBmp = decodeSampledFile(cacheFile);
                if (diskBmp != null) {
                    MEMORY_CACHE.put(userId, diskBmp);
                    final Bitmap snap = diskBmp;
                    if (callback != null) {
                        AndroidUtilities.runOnUIThread(() -> callback.run(snap));
                    }
                }
            }

            LAST_CHECK_MS.put(userId, System.currentTimeMillis());
            HttpURLConnection conn = null;
            try {
                Context ctx = ApplicationLoader.applicationContext;
                SharedPreferences prefs = ctx != null ? ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE) : null;
                String etag = prefs != null ? prefs.getString("etag_" + userId, null) : null;

                conn = (HttpURLConnection) new URL(BANNER_BASE_URL + "/" + userId).openConnection();
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(12000);
                if (!TextUtils.isEmpty(etag) && (mem != null || diskBmp != null)) {
                    conn.setRequestProperty("If-None-Match", "\"" + etag + "\"");
                }
                int code = conn.getResponseCode();
                if (code == 304) {
                    NEGATIVE_UNTIL.remove(userId);
                    return;
                }
                if (code == 404) {
                    NEGATIVE_UNTIL.put(userId, System.currentTimeMillis() + NEGATIVE_TTL_MS);
                    MEMORY_CACHE.remove(userId);
                    if (cacheFile != null && cacheFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        cacheFile.delete();
                    }
                    if (prefs != null) prefs.edit().remove("etag_" + userId).apply();
                    if ((mem != null || diskBmp != null) && callback != null) {
                        AndroidUtilities.runOnUIThread(() -> callback.run(null));
                    }
                    return;
                }
                if (code == 200) {
                    NEGATIVE_UNTIL.remove(userId);
                    String newEtag = conn.getHeaderField("ETag");
                    if (newEtag != null) newEtag = newEtag.replace("\"", "").trim();
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    try (InputStream is = conn.getInputStream()) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = is.read(buf)) > 0 && out.size() <= 2 * 1024 * 1024) {
                            out.write(buf, 0, n);
                        }
                    }
                    byte[] bytes = out.toByteArray();
                    Bitmap remoteBmp = decodeSampledBytes(bytes);
                    if (remoteBmp != null) {
                        if (cacheFile != null) {
                            writeAtomically(cacheFile, bytes);
                        }
                        if (prefs != null && !TextUtils.isEmpty(newEtag)) {
                            prefs.edit().putString("etag_" + userId, newEtag).apply();
                        }
                        MEMORY_CACHE.put(userId, remoteBmp);
                        if (callback != null) {
                            AndroidUtilities.runOnUIThread(() -> callback.run(remoteBmp));
                        }
                    }
                }
            } catch (Throwable t) {
                FileLog.e(t);
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    public static Intent buildPickerIntent() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        return Intent.createChooser(intent, "Выберите баннер профиля");
    }

    public static void uploadBanner(int account, Uri uri, Utilities.Callback<Boolean> callback) {
        Context ctx = ApplicationLoader.applicationContext;
        TLRPC.User self = UserConfig.getInstance(account).getCurrentUser();
        if (ctx == null || uri == null || self == null) {
            if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(false));
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            HttpURLConnection conn = null;
            try {
                byte[] jpeg = encodeBannerJpeg(ctx, uri);
                if (jpeg == null || jpeg.length < 32) {
                    if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(false));
                    return;
                }
                conn = (HttpURLConnection) new URL(BANNER_BASE_URL).openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("Content-Type", "image/jpeg");
                conn.setRequestProperty("X-PG-User-Id", String.valueOf(self.id));
                conn.setRequestProperty("X-PG-Access-Hash", String.valueOf(self.access_hash));
                conn.setRequestProperty("X-PG-Phone", self.phone == null ? "" : self.phone);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(jpeg);
                }
                int code = conn.getResponseCode();
                if (code == 200) {
                    ByteArrayOutputStream respOut = new ByteArrayOutputStream();
                    try (InputStream is = conn.getInputStream()) {
                        byte[] buf = new byte[2048];
                        int n;
                        while ((n = is.read(buf)) > 0) respOut.write(buf, 0, n);
                    }
                    String ver = "";
                    try {
                        ver = new JSONObject(new String(respOut.toByteArray(), StandardCharsets.UTF_8)).optString("version", "");
                    } catch (Throwable ignored) {}

                    File cacheFile = getCacheFile(self.id);
                    if (cacheFile != null) writeAtomically(cacheFile, jpeg);
                    Bitmap bmp = decodeSampledBytes(jpeg);
                    if (bmp != null) MEMORY_CACHE.put(self.id, bmp);
                    NEGATIVE_UNTIL.remove(self.id);
                    LAST_CHECK_MS.put(self.id, System.currentTimeMillis());
                    if (!TextUtils.isEmpty(ver)) {
                        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("etag_" + self.id, ver).apply();
                    }
                    if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(true));
                    return;
                }
            } catch (Throwable t) {
                FileLog.e(t);
            } finally {
                if (conn != null) conn.disconnect();
            }
            if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(false));
        });
    }

    public static void deleteBanner(int account, Utilities.Callback<Boolean> callback) {
        Context ctx = ApplicationLoader.applicationContext;
        TLRPC.User self = UserConfig.getInstance(account).getCurrentUser();
        if (ctx == null || self == null) {
            if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(false));
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(BANNER_BASE_URL).openConnection();
                conn.setRequestMethod("DELETE");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("X-PG-User-Id", String.valueOf(self.id));
                conn.setRequestProperty("X-PG-Access-Hash", String.valueOf(self.access_hash));
                conn.setRequestProperty("X-PG-Phone", self.phone == null ? "" : self.phone);
                int code = conn.getResponseCode();
                if (code == 200) {
                    MEMORY_CACHE.remove(self.id);
                    NEGATIVE_UNTIL.put(self.id, System.currentTimeMillis() + NEGATIVE_TTL_MS);
                    File f = getCacheFile(self.id);
                    if (f != null && f.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        f.delete();
                    }
                    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("etag_" + self.id).apply();
                    if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(true));
                    return;
                }
            } catch (Throwable t) {
                FileLog.e(t);
            } finally {
                if (conn != null) conn.disconnect();
            }
            if (callback != null) AndroidUtilities.runOnUIThread(() -> callback.run(false));
        });
    }

    private static byte[] encodeBannerJpeg(Context ctx, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            while (w / sample > MAX_DIM_W * 2 || h / sample > MAX_DIM_H * 2) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap decoded;
            try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                decoded = BitmapFactory.decodeStream(is, null, opts);
            }
            if (decoded == null) return null;

            int rot = readExifRotation(ctx, uri);
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                Bitmap rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.getWidth(), decoded.getHeight(), m, true);
                if (rotated != decoded) decoded.recycle();
                decoded = rotated;
            }

            float scale = Math.min(1f, Math.min(MAX_DIM_W / (float) decoded.getWidth(), MAX_DIM_H / (float) decoded.getHeight()));
            if (scale < 0.99f) {
                int nw = Math.max(1, Math.round(decoded.getWidth() * scale));
                int nh = Math.max(1, Math.round(decoded.getHeight() * scale));
                Bitmap scaled = Bitmap.createScaledBitmap(decoded, nw, nh, true);
                if (scaled != decoded) decoded.recycle();
                decoded = scaled;
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            decoded.compress(Bitmap.CompressFormat.JPEG, 86, out);
            decoded.recycle();
            return out.toByteArray();
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    private static int readExifRotation(Context ctx, Uri uri) {
        if (Build.VERSION.SDK_INT < 24) return 0;
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            if (is == null) return 0;
            ExifInterface exif = new ExifInterface(is);
            int ori = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (ori == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (ori == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (ori == ExifInterface.ORIENTATION_ROTATE_270) return 270;
        } catch (Throwable ignored) {}
        return 0;
    }

    private static Bitmap decodeSampledFile(File f) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap decodeSampledBytes(byte[] bytes) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    private static File getCacheFile(long userId) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        File dir = new File(ctx.getFilesDir(), "pg_banners");
        if (!dir.exists() && !dir.mkdirs()) return null;
        return new File(dir, userId + ".jpg");
    }

    private static void writeAtomically(File target, byte[] data) {
        File tmp = new File(target.getAbsolutePath() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            fos.write(data);
        } catch (Throwable t) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(target);
    }
}
