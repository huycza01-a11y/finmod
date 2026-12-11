/*
 * KazeXor Patches — Copyright (C) 2026 k4z3x0r (https://github.com/k4z3x0r/kazexor-patches)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Subject to GPL-3.0 Section 7(b) & 7(c) additional terms in NOTICE:
 * Any redistribution, fork, or derivative work MUST preserve this notice
 * and visibly credit https://github.com/k4z3x0r/kazexor-patches.
 */
package app.zaxor.extension.zalo.navigation;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.zaxor.aurora.AuroraMotion;
import app.zaxor.extension.zalo.buglog.Patch;
import app.zaxor.extension.zalo.buglog.ZaxorLog;
import app.zaxor.extension.zalo.navigation.LiquidGlassNav.GlassConfig;
import app.zaxor.extension.zalo.settings.ZaxorPrefs;
import app.zaxor.extension.zalo.ui.ZaloUi;

/**
 * Translucent Liquid Glass message bubbles so custom chat wallpapers shine softly through outgoing
 * and incoming conversation bubbles with convex depth, Fresnel specular sheen, and Cauchy rim
 * dispersion.
 *
 * <p>Supports direct canvas drawing via {@link #drawLiquidGlassBubble} (intercepting Zalo's native
 * {@code ChatRow} bubble drawable at draw time) as well as fallback {@code Drawable} wrapping for
 * standard Android bubble containers.
 */
public final class ChatBubbleGlass {
    private static final String TAG = "ChatBubbleGlass";
    private static final int APPLIED_TAG = 0x7e0f0531;
    private static final int SHADER_CACHE_SLOTS = 24;
    private static final Map<Class<?>, Field[]> DRAWABLE_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Field[]> MODULE_CONTAINER_FIELDS = new ConcurrentHashMap<>();

    private static volatile boolean prefsRegistered;
    private static volatile boolean cachedEnabled = true;
    private static volatile boolean cachedSoftBlur;
    private static volatile int cachedTintDark = GlassConfig.DEFAULT_TINT_DARK;
    private static volatile int cachedTintLight = GlassConfig.DEFAULT_TINT_LIGHT;
    private static volatile int cachedDispersion = GlassConfig.DEFAULT_DISPERSION;

    private static final SharedPreferences.OnSharedPreferenceChangeListener PREF_LISTENER =
        (prefs, key) -> {
            if (key == null
                    || ZaxorPrefs.CHAT_BUBBLE_GLASS.equals(key)
                    || ZaxorPrefs.LIQUID_GLASS_NAV.equals(key)
                    || ZaxorPrefs.LIQUID_GLASS_SOFT_BLUR.equals(key)
                    || ZaxorPrefs.LIQUID_GLASS_TINT_DARK.equals(key)
                    || ZaxorPrefs.LIQUID_GLASS_TINT_LIGHT.equals(key)
                    || ZaxorPrefs.LIQUID_GLASS_DISPERSION.equals(key)
                    || ZaxorPrefs.MASTER_PAUSE.equals(key)) {
                syncCacheFrom(prefs);
            }
        };

    private static final ThreadLocal<RenderScratch> RENDER_SCRATCH = new ThreadLocal<RenderScratch>() {
        @Override
        protected RenderScratch initialValue() {
            return new RenderScratch();
        }
    };

    private ChatBubbleGlass() { }

    public static boolean isEnabled(Context context) {
        return ZaxorPrefs.bool(context, ZaxorPrefs.CHAT_BUBBLE_GLASS, true)
            && ZaxorPrefs.bool(context, ZaxorPrefs.LIQUID_GLASS_NAV, true);
    }

    /** Fast cached check safe for 120Hz {@code ChatRow} canvas draw paths. */
    public static boolean isEnabledCached(Context context) {
        if (context == null) return false;
        ensurePrefsCached(context);
        return cachedEnabled;
    }

    private static void ensurePrefsCached(Context context) {
        if (prefsRegistered) return;
        synchronized (ChatBubbleGlass.class) {
            if (prefsRegistered) return;
            Context appCtx = context.getApplicationContext();
            SharedPreferences prefs = ZaxorPrefs.of(appCtx != null ? appCtx : context);
            syncCacheFrom(prefs);
            prefs.registerOnSharedPreferenceChangeListener(PREF_LISTENER);
            prefsRegistered = true;
        }
    }

    private static void syncCacheFrom(SharedPreferences prefs) {
        boolean masterPaused = readBool(prefs, ZaxorPrefs.MASTER_PAUSE, false);
        boolean bubbleOn = readBool(prefs, ZaxorPrefs.CHAT_BUBBLE_GLASS, true);
        boolean navOn = readBool(prefs, ZaxorPrefs.LIQUID_GLASS_NAV, true);
        cachedEnabled = !masterPaused && bubbleOn && navOn;
        cachedSoftBlur = readBool(prefs, ZaxorPrefs.LIQUID_GLASS_SOFT_BLUR, false);
        cachedTintDark = clampInt(readInt(prefs, ZaxorPrefs.LIQUID_GLASS_TINT_DARK, GlassConfig.DEFAULT_TINT_DARK),
            GlassConfig.MAX_TINT);
        cachedTintLight = clampInt(readInt(prefs, ZaxorPrefs.LIQUID_GLASS_TINT_LIGHT, GlassConfig.DEFAULT_TINT_LIGHT),
            GlassConfig.MAX_TINT);
        cachedDispersion = clampInt(readInt(prefs, ZaxorPrefs.LIQUID_GLASS_DISPERSION, GlassConfig.DEFAULT_DISPERSION),
            GlassConfig.MAX_DISPERSION);
    }

    private static boolean readBool(SharedPreferences prefs, String key, boolean fallback) {
        try {
            return prefs.getBoolean(key, fallback);
        } catch (ClassCastException wrongType) {
            return fallback;
        }
    }

    private static int readInt(SharedPreferences prefs, String key, int fallback) {
        try {
            return prefs.getInt(key, fallback);
        } catch (ClassCastException wrongType) {
            return fallback;
        }
    }

    private static int clampInt(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    /** Pure translucent fill color helper for JVM unit tests and bubble rendering. */
    public static int resolveBubbleFillColor(boolean outgoing, boolean darkMode) {
        if (darkMode) {
            return outgoing ? 0x7212468A : 0x621C2636;
        }
        return outgoing ? 0x7AC4E3FF : 0x78FFFFFF;
    }

    /** Pure glass rim stroke color helper for JVM unit tests and bubble rendering. */
    public static int resolveBubbleRimColor(boolean outgoing, boolean darkMode) {
        if (darkMode) {
            return outgoing ? 0x4E80C4FF : 0x38FFFFFF;
        }
        return outgoing ? 0xA6FFFFFF : 0x92FFFFFF;
    }

    /**
     * Pure GlassConfig-aware translucent bubble fill color helper: scales alpha with user's tint
     * setting, respects Soft Blur, and preserves optional custom bubble RGB tint.
     */
    public static int resolveConfiguredBubbleFillColor(boolean outgoing, boolean darkMode,
            boolean softBlur, GlassConfig config, int customOpaqueColor) {
        int rgb;
        if (customOpaqueColor != 0) {
            rgb = customOpaqueColor & 0x00FFFFFF;
        } else if (darkMode) {
            rgb = outgoing ? 0x164E96 : 0x1E2838;
        } else {
            rgb = outgoing ? 0xC4E3FF : 0xFFFFFF;
        }
        int minAlpha = darkMode ? 0x4C : 0x60;
        int maxAlpha = darkMode ? 0x90 : 0x9E;
        int defaultPct = darkMode ? GlassConfig.DEFAULT_TINT_DARK : GlassConfig.DEFAULT_TINT_LIGHT;
        int pct = config != null ? (darkMode ? config.tintDark : config.tintLight) : defaultPct;
        int clampedPct = clampInt(pct, GlassConfig.MAX_TINT);
        int alpha = minAlpha + Math.round((maxAlpha - minAlpha) * (clampedPct / (float) GlassConfig.MAX_TINT));
        if (softBlur) {
            alpha = Math.max(0x48, alpha - 0x08);
        }
        return (alpha << 24) | rgb;
    }

    /** Pure bounds classifier: true when bubble sits on the right half (outgoing). */
    public static boolean isOutgoingBounds(int left, int right, int rowWidth) {
        if (rowWidth <= 0) return false;
        return (left + right) > rowWidth;
    }

    /** Pure bounds guard: skips tiny icons (<44x28dp) and full-row highlights (>92% row width). */
    public static boolean isEligibleBubbleSize(int width, int height, int rowWidth, int minW, int minH) {
        if (width < minW || height < minH) return false;
        return rowWidth <= 0 || width <= Math.round(rowWidth * 0.92f);
    }

    /**
     * Zero-allocation Liquid Glass chat bubble renderer invoked directly by {@code ChatTextColor.drawBubble}
     * inside {@code ChatRow} on every frame.
     */
    public static void drawLiquidGlassBubble(Canvas canvas, View row, Rect bounds, boolean outgoing,
            int customOpaqueColor) {
        if (canvas == null || row == null || bounds == null || bounds.isEmpty()) return;
        Context context = row.getContext();
        if (context == null) return;
        ensurePrefsCached(context);

        int w = bounds.width();
        int h = bounds.height();
        if (w <= 0 || h <= 0) return;

        boolean darkMode = ZaloUi.isDarkMode(context, row);
        boolean softBlur = cachedSoftBlur;
        int tintPct = darkMode ? cachedTintDark : cachedTintLight;
        int dispersionPct = cachedDispersion;
        int minAlpha = darkMode ? 0x4C : 0x60;
        int maxAlpha = darkMode ? 0x90 : 0x9E;
        int alpha = minAlpha + Math.round((maxAlpha - minAlpha) * (tintPct / (float) GlassConfig.MAX_TINT));
        if (softBlur) alpha = Math.max(0x48, alpha - 0x08);
        int rgb = customOpaqueColor != 0
            ? (customOpaqueColor & 0x00FFFFFF)
            : (darkMode ? (outgoing ? 0x164E96 : 0x1E2838) : (outgoing ? 0xC4E3FF : 0xFFFFFF));
        int baseFill = (alpha << 24) | rgb;

        int rimTopLeft;
        int rimMid;
        int rimBotRight;
        if (darkMode) {
            rimTopLeft = outgoing ? 0x8C9FD8FF : 0x7AFFFFFF;
            rimMid = outgoing ? 0x286CB5FF : 0x22FFFFFF;
            rimBotRight = outgoing ? 0x5680C4FF : 0x46FFFFFF;
        } else {
            rimTopLeft = 0xD8FFFFFF;
            rimMid = outgoing ? 0x448CC8FF : 0x46000000;
            rimBotRight = outgoing ? 0x96FFFFFF : 0x8AFFFFFF;
        }

        float density = row.getResources().getDisplayMetrics().density;
        float strokePx = Math.max(1f, 1.1f * density);
        float radiusPx = Math.min(16f * density, Math.min(w, h) * 0.48f);

        RenderScratch scratch = RENDER_SCRATCH.get();
        CachedBubbleStyle style = scratch.obtain(
            w, h, baseFill, rimTopLeft, rimMid, rimBotRight, dispersionPct, darkMode, softBlur, strokePx);

        float inset = strokePx * 0.5f;
        scratch.rect.set(inset, inset, w - inset, h - inset);
        float r = Math.min(radiusPx, Math.min(scratch.rect.width(), scratch.rect.height()) * 0.5f);

        int save = canvas.save();
        canvas.translate(bounds.left, bounds.top);
        try {
            scratch.fillPaint.setShader(style.fillShader);
            canvas.drawRoundRect(scratch.rect, r, r, scratch.fillPaint);

            scratch.sheenPaint.setShader(style.sheenShader);
            canvas.drawRoundRect(scratch.rect, r, r, scratch.sheenPaint);

            scratch.innerRect.set(
                scratch.rect.left + strokePx,
                scratch.rect.top + strokePx,
                scratch.rect.right - strokePx,
                scratch.rect.bottom - strokePx);
            if (scratch.innerRect.width() > 2f && scratch.innerRect.height() > 2f) {
                float innerR = Math.max(0f, r - strokePx);
                scratch.causticPaint.setStrokeWidth(Math.max(1f, 0.9f * density));
                scratch.causticPaint.setShader(style.causticShader);
                canvas.drawRoundRect(scratch.innerRect, innerR, innerR, scratch.causticPaint);
                if (style.dispersionShader != null) {
                    scratch.dispersionPaint.setStrokeWidth(Math.max(1f, 0.85f * density));
                    scratch.dispersionPaint.setShader(style.dispersionShader);
                    canvas.drawRoundRect(scratch.innerRect, innerR, innerR, scratch.dispersionPaint);
                }
            }

            scratch.rimPaint.setStrokeWidth(strokePx);
            scratch.rimPaint.setShader(style.rimShader);
            canvas.drawRoundRect(scratch.rect, r, r, scratch.rimPaint);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    static void invalidateAllRows(ViewGroup list) {
        if (list == null) return;
        invalidateRecursive(list, 0);
    }

    private static void invalidateRecursive(View view, int depth) {
        if (view == null) return;
        view.invalidate();
        if (depth >= 2 || !(view instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) view;
        for (int i = 0; i < vg.getChildCount(); i++) {
            invalidateRecursive(vg.getChildAt(i), depth + 1);
        }
    }

    static void apply(ViewGroup messageList, boolean darkMode) {
        if (messageList == null) return;
        try {
            float density = messageList.getResources().getDisplayMetrics().density;
            int minW = Math.round(44f * density);
            int minH = Math.round(28f * density);
            int listW = messageList.getWidth();
            for (int i = 0; i < messageList.getChildCount(); i++) {
                View row = messageList.getChildAt(i);
                if (row == null || !row.isShown()) continue;
                int rowW = row.getWidth() > 0 ? row.getWidth() : listW;
                applyToRow(row, rowW, minW, minH, density, darkMode);
            }
        } catch (Throwable failure) {
            ZaxorLog.swallowedOnce(Patch.CHAT_SCREEN_GLASS, TAG, "bubble glass apply failed", failure);
        }
    }

    static void restore(ViewGroup messageList) {
        if (messageList == null) return;
        try {
            for (int i = 0; i < messageList.getChildCount(); i++) {
                View row = messageList.getChildAt(i);
                if (row == null) continue;
                if (!Boolean.TRUE.equals(row.getTag(APPLIED_TAG))) continue;
                restoreObject(row, 0);
                row.setTag(APPLIED_TAG, null);
                row.invalidate();
            }
        } catch (Throwable failure) {
            ZaxorLog.swallowedOnce(Patch.CHAT_SCREEN_GLASS, TAG, "bubble glass restore failed", failure);
        }
    }

    private static void applyToRow(View row, int rowW, int minW, int minH, float density, boolean darkMode) {
        boolean changed = wrapObjectDrawables(row, rowW, minW, minH, density, darkMode, 0);
        if (row instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) row;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child == null || !child.isShown()) continue;
                Drawable bg = child.getBackground();
                if (bg instanceof GlassBubbleDrawable) {
                    if (((GlassBubbleDrawable) bg).updateLook(darkMode)) changed = true;
                } else if (isBubbleDrawable(bg)
                        && isEligibleBubbleSize(child.getWidth(), child.getHeight(), rowW, minW, minH)) {
                    boolean outgoing = isOutgoingBounds(child.getLeft(), child.getRight(), rowW);
                    child.setBackground(new GlassBubbleDrawable(bg, outgoing, darkMode, density));
                    changed = true;
                }
            }
        }
        if (changed) {
            boolean firstApply = !Boolean.TRUE.equals(row.getTag(APPLIED_TAG));
            row.setTag(APPLIED_TAG, Boolean.TRUE);
            row.invalidate();
            if (firstApply && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())) {
                row.animate().cancel();
                row.setAlpha(0.80f);
                row.setScaleY(0.96f);
                row.animate()
                    .alpha(1f)
                    .scaleY(1f)
                    .setDuration(170L)
                    .setInterpolator(AuroraMotion.SPRING_GENTLE)
                    .start();
            }
        }
    }

    private static boolean wrapObjectDrawables(Object target, int rowW, int minW, int minH,
            float density, boolean darkMode, int depth) {
        if (target == null || depth > 2) return false;
        boolean changed = false;
        for (Field f : drawableFieldsOf(target.getClass())) {
            try {
                Drawable d = (Drawable) f.get(target);
                if (d == null) continue;
                if (d instanceof GlassBubbleDrawable) {
                    if (((GlassBubbleDrawable) d).updateLook(darkMode)) changed = true;
                    continue;
                }
                if (!isBubbleDrawable(d)) continue;
                Rect b = d.getBounds();
                if (!isEligibleBubbleSize(b.width(), b.height(), rowW, minW, minH)) continue;
                boolean outgoing = isOutgoingBounds(b.left, b.right, rowW);
                GlassBubbleDrawable wrapped = new GlassBubbleDrawable(d, outgoing, darkMode, density);
                wrapped.setBounds(b);
                f.set(target, wrapped);
                changed = true;
            } catch (Throwable ignored) { }
        }
        if (depth < 2) {
            for (Field f : moduleContainerFieldsOf(target.getClass())) {
                try {
                    Object val = f.get(target);
                    if (val == null) continue;
                    if (val instanceof Collection) {
                        for (Object item : (Collection<?>) val) {
                            if (isModuleLike(item)) {
                                changed |= wrapObjectDrawables(item, rowW, minW, minH, density, darkMode, depth + 1);
                            }
                        }
                    } else if (val instanceof Object[]) {
                        for (Object item : (Object[]) val) {
                            if (isModuleLike(item)) {
                                changed |= wrapObjectDrawables(item, rowW, minW, minH, density, darkMode, depth + 1);
                            }
                        }
                    } else if (isModuleLike(val)) {
                        changed |= wrapObjectDrawables(val, rowW, minW, minH, density, darkMode, depth + 1);
                    }
                } catch (Throwable ignored) { }
            }
        }
        return changed;
    }

    private static void restoreObject(Object target, int depth) {
        if (target == null || depth > 2) return;
        for (Field f : drawableFieldsOf(target.getClass())) {
            try {
                Drawable d = (Drawable) f.get(target);
                if (d instanceof GlassBubbleDrawable) {
                    f.set(target, ((GlassBubbleDrawable) d).original);
                }
            } catch (Throwable ignored) { }
        }
        if (target instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) target;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View ch = vg.getChildAt(i);
                if (ch != null && ch.getBackground() instanceof GlassBubbleDrawable) {
                    ch.setBackground(((GlassBubbleDrawable) ch.getBackground()).original);
                }
            }
        }
        if (depth < 2) {
            for (Field f : moduleContainerFieldsOf(target.getClass())) {
                try {
                    Object val = f.get(target);
                    if (val == null) continue;
                    if (val instanceof Collection) {
                        for (Object item : (Collection<?>) val) {
                            if (isModuleLike(item)) restoreObject(item, depth + 1);
                        }
                    } else if (val instanceof Object[]) {
                        for (Object item : (Object[]) val) {
                            if (isModuleLike(item)) restoreObject(item, depth + 1);
                        }
                    } else if (isModuleLike(val)) {
                        restoreObject(val, depth + 1);
                    }
                } catch (Throwable ignored) { }
            }
        }
    }

    private static boolean isBubbleDrawable(Drawable d) {
        return d instanceof NinePatchDrawable
            || d instanceof GradientDrawable
            || d instanceof StateListDrawable;
    }

    private static boolean isModuleLike(Object obj) {
        if (obj == null) return false;
        String name = obj.getClass().getName();
        return name.contains("uidrawing") || name.contains("chatrow") || name.contains("module");
    }

    private static Field[] drawableFieldsOf(Class<?> type) {
        return DRAWABLE_FIELDS.computeIfAbsent(type, cls -> {
            List<Field> found = new ArrayList<>();
            for (Class<?> c = cls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Drawable.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        found.add(f);
                    }
                }
            }
            return found.toArray(new Field[0]);
        });
    }

    private static Field[] moduleContainerFieldsOf(Class<?> type) {
        return MODULE_CONTAINER_FIELDS.computeIfAbsent(type, cls -> {
            List<Field> found = new ArrayList<>();
            for (Class<?> c = cls; c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    Class<?> ft = f.getType();
                    if (ft.isPrimitive() || ft == String.class || Drawable.class.isAssignableFrom(ft)) continue;
                    if (Collection.class.isAssignableFrom(ft) || ft.isArray()
                            || ft.getName().contains("uidrawing") || ft.getName().contains("chatrow")) {
                        f.setAccessible(true);
                        found.add(f);
                    }
                }
            }
            return found.toArray(new Field[0]);
        });
    }

    /** Frosted-glass bubble preserving original NinePatch/Drawable padding. */
    private static final class GlassBubbleDrawable extends Drawable {
        final Drawable original;
        private final boolean outgoing;
        private boolean darkMode;
        private final float radiusPx;
        private final float strokePx;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint topCausticPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF innerRect = new RectF();
        private int lastW = -1;
        private int lastH = -1;

        GlassBubbleDrawable(Drawable original, boolean outgoing, boolean darkMode, float density) {
            this.original = original;
            this.outgoing = outgoing;
            this.darkMode = darkMode;
            this.radiusPx = 16f * density;
            this.strokePx = Math.max(1f, 1.1f * density);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(strokePx);
            topCausticPaint.setStyle(Paint.Style.STROKE);
            topCausticPaint.setStrokeWidth(Math.max(1f, 0.9f * density));
            applyPalette();
        }

        boolean updateLook(boolean dark) {
            if (this.darkMode == dark) return false;
            this.darkMode = dark;
            applyPalette();
            lastW = -1;
            invalidateSelf();
            return true;
        }

        private void applyPalette() {
            fillPaint.setColor(resolveBubbleFillColor(outgoing, darkMode));
            rimPaint.setColor(resolveBubbleRimColor(outgoing, darkMode));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            int w = b.width();
            int h = b.height();
            float inset = strokePx * 0.5f;
            rect.set(inset, inset, w - inset, h - inset);
            float r = Math.min(radiusPx, Math.min(rect.width(), rect.height()) * 0.5f);

            if (w != lastW || h != lastH) {
                lastW = w;
                lastH = h;
                int baseFill = resolveBubbleFillColor(outgoing, darkMode);
                int topAlpha = Math.min(0xFF, Color.alpha(baseFill) + (darkMode ? 18 : 22));
                int topFill = (topAlpha << 24) | (baseFill & 0x00FFFFFF);
                fillPaint.setShader(new LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    topFill, baseFill, Shader.TileMode.CLAMP));
                int[] sheen = darkMode
                    ? new int[] { 0x34FFFFFF, 0x06FFFFFF, 0x18FFFFFF }
                    : new int[] { 0x5CFFFFFF, 0x0AFFFFFF, 0x2AFFFFFF };
                sheenPaint.setShader(new LinearGradient(
                    rect.left, rect.top, rect.right, rect.bottom,
                    sheen, new float[] { 0f, 0.48f, 1f }, Shader.TileMode.CLAMP));
                topCausticPaint.setShader(new LinearGradient(
                    rect.left, rect.top, rect.left, rect.top + Math.max(12f, rect.height() * 0.45f),
                    darkMode ? 0x50FFFFFF : 0x98FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            }
            int save = canvas.save();
            canvas.translate(b.left, b.top);
            try {
                canvas.drawRoundRect(rect, r, r, fillPaint);
                canvas.drawRoundRect(rect, r, r, sheenPaint);
                innerRect.set(rect.left + strokePx, rect.top + strokePx, rect.right - strokePx, rect.bottom - strokePx);
                if (innerRect.width() > 2f && innerRect.height() > 2f) {
                    canvas.drawRoundRect(innerRect, Math.max(0f, r - strokePx), Math.max(0f, r - strokePx), topCausticPaint);
                }
                canvas.drawRoundRect(rect, r, r, rimPaint);
            } finally {
                canvas.restoreToCount(save);
            }
        }

        @Override
        public boolean getPadding(Rect padding) {
            return original.getPadding(padding);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(Math.round(Color.alpha(fillPaint.getColor()) * (alpha / 255f)));
            rimPaint.setAlpha(Math.round(Color.alpha(rimPaint.getColor()) * (alpha / 255f)));
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class CachedBubbleStyle {
        int w;
        int h;
        int baseFill;
        int rimTopLeft;
        int rimMid;
        int rimBotRight;
        int dispersionPct;
        boolean darkMode;
        boolean softBlur;
        Shader fillShader;
        Shader sheenShader;
        Shader causticShader;
        Shader dispersionShader;
        Shader rimShader;

        boolean matches(int w, int h, int baseFill, int rimTopLeft, int rimMid, int rimBotRight,
                int dispersionPct, boolean darkMode, boolean softBlur) {
            return this.w == w
                && this.h == h
                && this.baseFill == baseFill
                && this.rimTopLeft == rimTopLeft
                && this.rimMid == rimMid
                && this.rimBotRight == rimBotRight
                && this.dispersionPct == dispersionPct
                && this.darkMode == darkMode
                && this.softBlur == softBlur;
        }
    }

    private static final class RenderScratch {
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint causticPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint dispersionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rect = new RectF();
        final RectF innerRect = new RectF();
        final CachedBubbleStyle[] cache = new CachedBubbleStyle[SHADER_CACHE_SLOTS];
        int nextSlot;

        RenderScratch() {
            causticPaint.setStyle(Paint.Style.STROKE);
            dispersionPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStyle(Paint.Style.STROKE);
        }

        CachedBubbleStyle obtain(int w, int h, int baseFill, int rimTopLeft, int rimMid, int rimBotRight,
                int dispersionPct, boolean darkMode, boolean softBlur, float strokePx) {
            for (int i = 0; i < SHADER_CACHE_SLOTS; i++) {
                CachedBubbleStyle entry = cache[i];
                if (entry != null && entry.matches(w, h, baseFill, rimTopLeft, rimMid, rimBotRight,
                        dispersionPct, darkMode, softBlur)) {
                    return entry;
                }
            }
            CachedBubbleStyle entry = cache[nextSlot];
            if (entry == null) {
                entry = new CachedBubbleStyle();
                cache[nextSlot] = entry;
            }
            nextSlot = (nextSlot + 1) % SHADER_CACHE_SLOTS;

            entry.w = w;
            entry.h = h;
            entry.baseFill = baseFill;
            entry.rimTopLeft = rimTopLeft;
            entry.rimMid = rimMid;
            entry.rimBotRight = rimBotRight;
            entry.dispersionPct = dispersionPct;
            entry.darkMode = darkMode;
            entry.softBlur = softBlur;

            float inset = strokePx * 0.5f;
            float endX = Math.max(inset + 1f, w - inset);
            float endY = Math.max(inset + 1f, h - inset);

            int topAlpha = Math.min(0xFF, Color.alpha(baseFill) + (darkMode ? 20 : 24));
            int topFill = (topAlpha << 24) | (baseFill & 0x00FFFFFF);
            entry.fillShader = new LinearGradient(
                0f, inset, 0f, endY, topFill, baseFill, Shader.TileMode.CLAMP);

            int[] sheenColors = darkMode
                ? new int[] { 0x38FFFFFF, 0x05FFFFFF, 0x1AFFFFFF }
                : new int[] { 0x62FFFFFF, 0x08FFFFFF, 0x2CFFFFFF };
            entry.sheenShader = new LinearGradient(
                inset, inset, endX, endY,
                sheenColors, new float[] { 0f, 0.46f, 1f }, Shader.TileMode.CLAMP);

            float causticEnd = inset + Math.max(12f, (h - strokePx) * 0.45f);
            entry.causticShader = new LinearGradient(
                inset, inset, inset, causticEnd,
                darkMode ? 0x5AFFFFFF : 0x9EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);

            if (softBlur || dispersionPct <= 10) {
                entry.dispersionShader = null;
            } else {
                int cyanA = Math.round((darkMode ? 0x42 : 0x34) * (dispersionPct / 100f));
                int violetA = Math.round((darkMode ? 0x36 : 0x2A) * (dispersionPct / 100f));
                entry.dispersionShader = new LinearGradient(
                    inset, inset, endX, endY,
                    new int[] { (cyanA << 24) | 0x7DD3FC, 0x00FFFFFF, (violetA << 24) | 0xA78BFA },
                    new float[] { 0f, 0.5f, 1f },
                    Shader.TileMode.CLAMP);
            }

            entry.rimShader = new LinearGradient(
                inset, inset, endX, endY,
                new int[] { rimTopLeft, rimMid, rimBotRight },
                new float[] { 0f, 0.52f, 1f },
                Shader.TileMode.CLAMP);
            return entry;
        }
    }
}
