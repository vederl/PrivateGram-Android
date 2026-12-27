package org.telegram.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.ui.ActionBar.Theme;

import java.lang.ref.WeakReference;
import java.util.Random;

/**
 * Lightweight cached-sprite snow overlay with minimal per-frame CPU/GPU cost.
 */
public class PrivateGramSnowView extends View {

    private static final int FLAKE_COUNT = 30;
    private static final int SPRITE_COUNT = 3;
    private static WeakReference<PrivateGramSnowView> instanceRef = new WeakReference<>(null);

    private final float[] x = new float[FLAKE_COUNT];
    private final float[] y = new float[FLAKE_COUNT];
    private final float[] speedY = new float[FLAKE_COUNT];
    private final float[] speedX = new float[FLAKE_COUNT];
    private final float[] angle = new float[FLAKE_COUNT];
    private final float[] rotSpeed = new float[FLAKE_COUNT];
    private final int[] alpha = new int[FLAKE_COUNT];
    private final int[] spriteIdx = new int[FLAKE_COUNT];

    private final Paint spritePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Bitmap[] sprites = new Bitmap[SPRITE_COUNT];
    private final Random rnd = new Random();

    private boolean initialized;
    private boolean cachedLightBg;
    private int lastColorTint = 0;
    private long lastThemeCheckMs = 0L;

    public PrivateGramSnowView(Context context) {
        super(context);
        instanceRef = new WeakReference<>(this);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        updateVisibility();
    }

    public static void refreshGlobal() {
        PrivateGramSnowView view = instanceRef.get();
        if (view != null) {
            view.post(view::updateVisibility);
        }
    }

    public void updateVisibility() {
        boolean enabled = PrivateGramPlugins.isSnowEnabled();
        setVisibility(enabled ? VISIBLE : GONE);
        if (enabled) {
            lastThemeCheckMs = 0L;
            invalidate();
        }
    }

    private void ensureSprites(float density) {
        if (sprites[0] != null && !sprites[0].isRecycled()) {
            return;
        }
        float[] radii = new float[]{3.6f * density, 5.2f * density, 7.0f * density};
        Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        drawPaint.setStyle(Paint.Style.STROKE);
        drawPaint.setStrokeCap(Paint.Cap.ROUND);
        drawPaint.setColor(0xFFFFFFFF);

        for (int s = 0; s < SPRITE_COUNT; s++) {
            float rad = radii[s];
            int size = Math.max(16, (int) Math.ceil(rad * 2.5f));
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.translate(size / 2f, size / 2f);
            float stroke = Math.max(1.0f * density, rad * 0.14f);
            float branchStart = rad * 0.52f;
            float branchLen = rad * 0.34f;

            drawPaint.setStrokeWidth(stroke * 2.1f);
            drawPaint.setAlpha(68);
            drawCrystalPaths(c, rad, branchStart, branchLen, drawPaint);

            drawPaint.setStrokeWidth(stroke);
            drawPaint.setAlpha(255);
            drawCrystalPaths(c, rad, branchStart, branchLen, drawPaint);

            sprites[s] = bmp;
        }
    }

    private static void drawCrystalPaths(Canvas c, float radius, float branchStart, float branchLen, Paint p) {
        for (int k = 0; k < 6; k++) {
            c.drawLine(0, 0, 0, -radius, p);
            c.drawLine(0, -branchStart, -branchLen * 0.72f, -(branchStart + branchLen * 0.72f), p);
            c.drawLine(0, -branchStart, branchLen * 0.72f, -(branchStart + branchLen * 0.72f), p);
            c.rotate(60f);
        }
    }

    private void initFlakes(int w, int h, float density) {
        ensureSprites(density);
        for (int i = 0; i < FLAKE_COUNT; i++) {
            x[i] = rnd.nextFloat() * w;
            y[i] = rnd.nextFloat() * h;
            speedY[i] = (0.45f + rnd.nextFloat() * 0.85f) * density;
            speedX[i] = (-0.25f + rnd.nextFloat() * 0.50f) * density;
            angle[i] = rnd.nextFloat() * 360f;
            rotSpeed[i] = -0.65f + rnd.nextFloat() * 1.3f;
            alpha[i] = 74 + rnd.nextInt(56);
            spriteIdx[i] = i % SPRITE_COUNT;
        }
        initialized = true;
    }

    private void refreshThemeColorIfNeeded() {
        long now = SystemClock.uptimeMillis();
        if (now - lastThemeCheckMs < 1500L) {
            return;
        }
        lastThemeCheckMs = now;
        boolean light;
        try {
            int bg = Theme.getColor(Theme.key_windowBackgroundWhite);
            light = ColorUtils.calculateLuminance(bg) > 0.52;
        } catch (Throwable ignored) {
            light = !Theme.isCurrentThemeDark();
        }
        cachedLightBg = light;
        int tint = light ? 0xFF5FA3F5 : 0xFFEAF3FF;
        if (tint != lastColorTint) {
            lastColorTint = tint;
            spritePaint.setColorFilter(new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN));
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        for (int i = 0; i < SPRITE_COUNT; i++) {
            if (sprites[i] != null && !sprites[i].isRecycled()) {
                sprites[i].recycle();
                sprites[i] = null;
            }
        }
        initialized = false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getVisibility() != VISIBLE) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        if (!initialized) {
            initFlakes(w, h, density);
        }
        refreshThemeColorIfNeeded();

        for (int i = 0; i < FLAKE_COUNT; i++) {
            Bitmap bmp = sprites[spriteIdx[i]];
            if (bmp == null || bmp.isRecycled()) {
                continue;
            }
            float half = bmp.getWidth() * 0.5f;
            int a = cachedLightBg ? Math.min(155, alpha[i] + 24) : alpha[i];
            spritePaint.setAlpha(a);

            canvas.save();
            canvas.translate(x[i], y[i]);
            canvas.rotate(angle[i]);
            canvas.drawBitmap(bmp, -half, -half, spritePaint);
            canvas.restore();

            y[i] += speedY[i];
            x[i] += speedX[i];
            angle[i] = (angle[i] + rotSpeed[i]) % 360f;
            if (y[i] > h + half * 2f) {
                y[i] = -half * 2f;
                x[i] = rnd.nextFloat() * w;
            }
            if (x[i] < -half * 2f) {
                x[i] = w + half * 2f;
            } else if (x[i] > w + half * 2f) {
                x[i] = -half * 2f;
            }
        }
        postInvalidateOnAnimation();
    }
}
