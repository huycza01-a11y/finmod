/*
 * KazeXor Patches — Copyright (C) 2026 k4z3x0r (https://github.com/k4z3x0r/kazexor-patches)
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Subject to GPL-3.0 Section 7(b) & 7(c) additional terms in NOTICE:
 * Any redistribution, fork, or derivative work MUST preserve this notice
 * and visibly credit https://github.com/k4z3x0r/kazexor-patches.
 */
package app.zaxor.extension.zalo.navigation;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;

import app.zaxor.extension.zalo.buglog.Patch;
import app.zaxor.extension.zalo.buglog.ZaxorLog;
import app.zaxor.extension.zalo.navigation.LiquidGlassNav.GlassConfig;
import app.zaxor.extension.zalo.navigation.liquidglass.LiquidGlassView;
import app.zaxor.extension.zalo.settings.ZaxorPrefs;
import app.zaxor.extension.zalo.shared.ZaloEnv;
import app.zaxor.extension.zalo.ui.ZaloUi;

/**
 * Full iOS 26 Liquid Glass surface engine for Zalo's Chat screen header & composer bar (3-piece
 * floating capsule {@link GlassStrip}), Global Search screen ({@link SearchScreenGlass}),
 * Main top bar status sync, Inbox filter bar fallback, and Zaxor Glass dialogs.
 *
 * <p>On Android 12+ (API 31+), the chat header and composer each receive a 3-piece live GPU
 * {@link GlassStrip} (left circular glass button + center refractive pill + right circular glass
 * button) sampling the live scrolling chat message list via nearest-edge clamping, while older
 * API levels or non-standard layouts gracefully fall back to a multi-layer specular
 * {@link LiquidGlassSurfaceDrawable}.
 *
 * <p>When the Chat screen's header and composer are styled directly instead of with the glass
 * strips (below Android 12, or when the strips cannot be installed, for example when Zalo's view
 * ids do not resolve: a Clone package build keeps {@code com.zing.zalo} as its resource package,
 * and {@code find} looks ids up under {@code getPackageName()}), this class sets no elevation on
 * them. The composer is a direct child of Zalo's {@code ChatFrameLayout}, which inserts its
 * children by a fixed ranking of their ids: the compose panel with the gallery picker, the in-chat
 * search bar and some banners rank after the composer, and the bottom search toolbar is added
 * after it when a search starts. Android draws a child with a higher elevation above its siblings
 * with a lower one, whatever that order says, so a raised composer stayed on top of the
 * full-screen gallery. The header sits in a wrapper of its own, and Zalo gives it its own elevation
 * there, which this class leaves alone.
 */
public final class ChatScreenGlass {
    private static final String TAG = "ChatScreenGlass";
    private static final String TAG_GLASS_UNDERLAY = "zaxor-chat-glass-underlay";
    static final String TAG_CHAT_HEADER_GLASS = "zaxor_chat_header_glass";
    static final String TAG_CHAT_COMPOSER_GLASS = "zaxor_chat_composer_glass";
    static final String TAG_SEARCH_PAGE_GLASS = "zaxor_search_page_glass";
    private static final String CHAT_ACTION_BUTTON_CLASS = "com.zing.zalo.ui.chat.actionbar.ChatViewActionBarButton";
    private static final String ZDS_BUTTON_CLASS = "com.zing.zalo.zdesign.component.Button";
    private static final ColorFilter COMPOSER_DARK_ICON_FILTER =
        new PorterDuffColorFilter(0xFF11161F, PorterDuff.Mode.SRC_IN);

    private static final Object LOCK = new Object();
    private static final WeakHashMap<View, SurfaceRecord> SURFACES = new WeakHashMap<>();
    private static final WeakHashMap<ViewGroup, Boolean> CHAT_LISTS = new WeakHashMap<>();
    private static final WeakHashMap<Window, Integer> STATUS_BAR_STATE = new WeakHashMap<>();
    private static final WeakHashMap<View, int[]> HEADER_PADDED_VIEWS = new WeakHashMap<>();

    private ChatScreenGlass() { }

    public static boolean isChatScreenGlassEnabled(Context context) {
        return ZaxorPrefs.bool(context, ZaxorPrefs.CHAT_SCREEN_GLASS, true)
            && ZaxorPrefs.bool(context, ZaxorPrefs.LIQUID_GLASS_NAV, true);
    }

    public static boolean isSoftBlurEnabled(Context context) {
        return ZaxorPrefs.bool(context, ZaxorPrefs.LIQUID_GLASS_SOFT_BLUR, false);
    }

    public static boolean isStatusBarGlassEnabled(Context context) {
        return ZaxorPrefs.bool(context, ZaxorPrefs.LIQUID_GLASS_STATUS_BAR, true)
            && isChatScreenGlassEnabled(context);
    }

    /** Pure translucent surface color helper for unit tests and glass header/composer surfaces. */
    public static int resolveSurfaceColor(boolean dark, boolean softBlur) {
        if (dark) {
            return softBlur ? 0xC4161A22 : 0xD912161E;
        }
        return softBlur ? 0xCCF7F9FC : 0xE2FFFFFF;
    }

    /**
     * Pure GlassConfig-aware translucent surface color: maps the user's Liquid Glass tint slider
     * (0..80%) into a legible frosted surface alpha while preserving Soft Blur transparency.
     */
    public static int resolveSurfaceColor(boolean dark, boolean softBlur, GlassConfig config) {
        if (config == null) return resolveSurfaceColor(dark, softBlur);
        int baseRgb = dark ? (softBlur ? 0x161A22 : 0x12161E) : (softBlur ? 0xF7F9FC : 0xFFFFFF);
        int pct = dark ? config.tintDark : config.tintLight;
        int minAlpha = softBlur ? (dark ? 0x9E : 0xAE) : (dark ? 0xB8 : 0xC6);
        int maxAlpha = softBlur ? (dark ? 0xD8 : 0xE2) : (dark ? 0xEC : 0xF2);
        int clampedPct = Math.max(0, Math.min(GlassConfig.MAX_TINT, pct));
        int alpha = minAlpha + Math.round((maxAlpha - minAlpha) * (clampedPct / (float) GlassConfig.MAX_TINT));
        return (alpha << 24) | baseRgb;
    }

    /** Pure hairline stroke color helper for unit tests and glass borders. */
    public static int resolveHairlineColor(boolean dark, boolean softBlur) {
        if (dark) {
            return softBlur ? 0x2EFFFFFF : 0x20FFFFFF;
        }
        return softBlur ? 0x24000000 : 0x16000000;
    }

    /** Pure top specular rim highlight color for Liquid Glass sheen. */
    public static int resolveSpecularTopColor(boolean dark, boolean softBlur) {
        if (dark) {
            return softBlur ? 0x30FFFFFF : 0x24FFFFFF;
        }
        return softBlur ? 0x78FFFFFF : 0x5CFFFFFF;
    }

    /** Pure dialog blur radius (dp) for Android 12+ Window background & behind blur. */
    public static int resolveWindowBlurRadiusDp(GlassConfig config, boolean softBlur) {
        int base = config != null ? config.blurDp : GlassConfig.DEFAULT_BLUR_DP;
        int scaled = 12 + (base * 2) + (softBlur ? 4 : 0);
        return Math.max(10, Math.min(28, scaled));
    }

    /**
     * Pure horizontal pill bounds helper for the 3-piece composer strip (exposed for unit tests).
     * Returns {@code [left, right]} in strip coordinates.
     */
    public static int[] computeComposerPillBounds(int leftCenterX, int rightCenterX, int circleDiameter, int gapPx) {
        int half = circleDiameter / 2;
        int left = leftCenterX + half + gapPx + 3;
        int right = rightCenterX - half - gapPx - 3;
        return new int[] { left, Math.max(left, right) };
    }

    /** Clamps horizontal composer right-action alignment shift so rogue buttons never drag it over the text box. */
    public static int clampComposerRightShift(int rawShiftPx, int maxShiftPx) {
        int limit = Math.max(0, maxShiftPx);
        return Math.max(-limit, Math.min(limit, rawShiftPx));
    }

    /** Creates a multi-layer specular Liquid Glass drawable usable on bars, chips, and sheets. */
    public static Drawable createSurfaceDrawable(Context context, boolean dark, boolean softBlur,
            GlassConfig config, float cornerRadiusDp, boolean highLegibility) {
        int surfaceColor = resolveSurfaceColor(dark, softBlur, config);
        if (highLegibility) {
            int minA = dark ? 0xDC : 0xE8;
            int a = Math.max(minA, Color.alpha(surfaceColor));
            surfaceColor = (a << 24) | (surfaceColor & 0x00FFFFFF);
        }
        int hairlineColor = resolveHairlineColor(dark, softBlur);
        int specularTop = resolveSpecularTopColor(dark, softBlur);
        int dispersionPct = config != null ? config.dispersion : GlassConfig.DEFAULT_DISPERSION;
        float radiusPx = cornerRadiusDp > 0f ? ZaloUi.px(context, cornerRadiusDp) : 0f;
        float strokePx = Math.max(1f, ZaloUi.px(context, 0.9f));
        return new LiquidGlassSurfaceDrawable(surfaceColor, hairlineColor, specularTop,
            dispersionPct, radiusPx, strokePx, dark);
    }

    /**
     * Applies glossy Liquid Glass styling and Android 12+ hardware window blur-behind to a Zaxor
     * dialog container while preserving crisp readability on every Android version.
     */
    public static void applyDialogGlass(Dialog dialog, View box, Context context, boolean dark) {
        if (dialog == null || box == null || context == null) return;
        if (!ZaxorPrefs.bool(context, ZaxorPrefs.LIQUID_GLASS_NAV, true)) return;
        try {
            GlassConfig config = GlassConfig.fromPrefs(context);
            boolean softBlur = isSoftBlurEnabled(context);
            box.setBackground(createSurfaceDrawable(context, dark, softBlur, config, 18f, true));
            if (Build.VERSION.SDK_INT >= 21) {
                box.setClipToOutline(true);
                box.setElevation(ZaloUi.px(context, 10));
            }
            Window window = dialog.getWindow();
            if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                int blurPx = ZaloUi.px(context, resolveWindowBlurRadiusDp(config, softBlur));
                try {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                    WindowManager.LayoutParams lp = window.getAttributes();
                    if (lp != null) {
                        lp.setBlurBehindRadius(blurPx);
                        window.setAttributes(lp);
                    }
                    window.setBackgroundBlurRadius(blurPx);
                } catch (RuntimeException | LinkageError ignored) {
                    // OEM disabled cross-window hardware blur; specular drawable still renders cleanly.
                }
            }
        } catch (Throwable failure) {
            ZaxorLog.swallowedOnce(Patch.CHAT_SCREEN_GLASS, TAG, "applyDialogGlass failed", failure);
        }
    }

    /** Hooked on {@code ChatView.o5} root view return. */
    public static void attachChat(View root) {
        if (root == null) return;
        try {
            Context context = root.getContext();
            if (!isChatScreenGlassEnabled(context) && !ChatBubbleGlass.isEnabled(context)) return;
            root.post(() -> styleChatRoot(root));
        } catch (Throwable failure) {
            ZaxorLog.swallowedOnce(Patch.CHAT_SCREEN_GLASS, TAG, "attachChat failed", failure);
        }
    }

    /** Hooked on {@code SearchGlobalView.o5} & {@code GlobalSearchViewV3.o5} root view return. */
    public static void attachSearch(View root) {
        if (root == null) return;
        try {
            Context context = root.getContext();
            if (!isChatScreenGlassEnabled(context)) return;
            root.post(() -> {
                if (!root.isAttachedToWindow()) return;
                if (!SearchScreenGlass.attach(root)) {
                    styleSearchRoot(root);
                }
            });
        } catch (Throwable failure) {
            ZaxorLog.swallowedOnce(Patch.CHAT_SCREEN_GLASS, TAG, "attachSearch failed", failure);
        }
    }

    /** Called by {@link LiquidGlassNav} to keep the main status bar transparent & themed. */
    public static void attachMainTopBar(View mainFrame, View pager) {
        if (mainFrame == null) return;
        try {
            Context context = mainFrame.getContext();
            if (!isChatScreenGlassEnabled(context)) return;
            mainFrame.post(() -> {
                if (!mainFrame.isAttachedToWindow()) return;
                if (mainFrame.findViewWithTag(LiquidGlassNav.TAG_SEARCH_GLASS) == null) {
                    View actionBar = findViewByClassSuffix(mainFrame, "ZdsActionBar");
                    if (actionBar != null) {
                        applyGlassToTarget(actionBar, pager, false, true);
                    }
                }
                applyTransparentStatusBar(mainFrame);
            });
        } catch (Throwable failure) {
            ZaxorLog.swallowedOnce(Patch.CHAT_SCREEN_GLASS, TAG, "attachMainTopBar failed", failure);
        }
    }

    /** Live-refreshes every active glass surface, glass chat bubbles, and status bar after settings changes. */
    public static void refreshAll(Context context) {
        if (context == null) return;
        List<SurfaceRecord> snapshot = new ArrayList<>();
        List<ViewGroup> chatLists = new ArrayList<>();
        synchronized (LOCK) {
            for (SurfaceRecord record : SURFACES.values()) {
                if (record != null && record.target.get() != null) {
                    snapshot.add(record);
                }
            }
            for (ViewGroup vg : CHAT_LISTS.keySet()) {
                if (vg != null) chatLists.add(vg);
            }
        }
        if (snapshot.isEmpty() && chatLists.isEmpty()) return;
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            boolean enabled = isChatScreenGlassEnabled(context);
            for (SurfaceRecord record : snapshot) {
                View target = record.target.get();
                if (target == null || !target.isAttachedToWindow()) continue;
                try {
                    if (!enabled) {
                        revertSurface(target, record);
                    } else {
                        View backdrop = record.backdrop != null ? record.backdrop.get() : null;
                        applyGlassToTarget(target, backdrop, record.rounded, record.raised);
                        applyTransparentStatusBar(target);
                    }
                } catch (Throwable failure) {
                    ZaxorLog.swallowedOnce(Patch.CHAT_SCREEN_GLASS, TAG, "refreshAll surface failed", failure);
                }
            }
            boolean bubbleOn = ChatBubbleGlass.isEnabled(context);
            for (ViewGroup list : chatLists) {
                if (list == null || !list.isAttachedToWindow()) continue;
                if (bubbleOn) {
                    ChatBubbleGlass.apply(list, ZaloUi.isDarkMode(list.getContext(), list));
                } else {
                    ChatBubbleGlass.restore(list);
                }
                ChatBubbleGlass.invalidateAllRows(list);
            }
        });
    }

    /**
     * Applies a flicker-free transparent status bar matching the active Light/Dark theme
     * when Liquid Glass is enabled, eliminating solid-bar seams above glass headers.
     */
    public static void applyTransparentStatusBar(View anchor) {
        if (anchor == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        Context context = anchor.getContext();
        if (!isStatusBarGlassEnabled(context)) return;
        Activity activity = ZaloEnv.activityOf(context);
        if (activity == null || activity.isFinishing()) return;
        Window window = activity.getWindow();
        if (window == null) return;
        boolean dark = ZaloUi.isDarkMode(context, anchor);
        int desiredState = dark ? 1 : 2;
        synchronized (LOCK) {
            Integer prev = STATUS_BAR_STATE.get(window);
            if (prev != null && prev == desiredState && window.getStatusBarColor() == Color.TRANSPARENT) {
                return;
            }
            STATUS_BAR_STATE.put(window, desiredState);
        }
        try {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    int lightFlag = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                    controller.setSystemBarsAppearance(dark ? 0 : lightFlag, lightFlag);
                }
            } else {
                View decor = window.getDecorView();
                int flags = decor.getSystemUiVisibility();
                if (dark) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                } else {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                }
                decor.setSystemUiVisibility(flags);
            }
        } catch (RuntimeException | LinkageError ignored) { }
    }

    // ==================== shared view helpers (package-private for SearchScreenGlass) ====================

    static View find(View root, String idName) {
        if (root == null || idName == null) return null;
        Context ctx = root.getContext();
        int id = root.getResources().getIdentifier(idName, "id", ctx.getPackageName());
        if (id == 0 && !"com.zing.zalo".equals(ctx.getPackageName())) {
            id = root.getResources().getIdentifier(idName, "id", "com.zing.zalo");
        }
        return id == 0 ? null : root.findViewById(id);
    }

    static void clearBackground(View view) {
        if (view == null || view.getBackground() == null) return;
        int l = view.getPaddingLeft();
        int t = view.getPaddingTop();
        int r = view.getPaddingRight();
        int b = view.getPaddingBottom();
        view.setBackground(null);
        view.setPadding(l, t, r, b);
    }

    static View headerButton(View header, String methodName) {
        if (header == null || methodName == null) return null;
        try {
            Method method = header.getClass().getMethod(methodName);
            Object result = method.invoke(header);
            return result instanceof View ? (View) result : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    // ==================== 3-piece Chat Screen GlassStrip ====================

    private static void styleChatRoot(View root) {
        if (root == null || !root.isAttachedToWindow()) return;
        Context context = root.getContext();
        View chatList = find(root, "chatlinelist");
        View scroller = chatList != null ? chatList : findFirstScroller(root);
        if (isChatScreenGlassEnabled(context)) {
            boolean stripInstalled = installChatGlassStrips(root, scroller);
            if (!stripInstalled) {
                View actionBar = find(root, "zds_action_bar");
                if (actionBar == null) actionBar = findViewByClassSuffix(root, "ZdsActionBar");
                View composer = find(root, "chat_input_bar_container");
                if (composer == null) composer = findViewByClassSuffix(root, "ChatInputBar");
                if (actionBar != null) {
                    View backdrop = isValidBackdrop(actionBar, scroller) ? scroller : null;
                    applyGlassToTarget(actionBar, backdrop, false, false);
                }
                if (composer != null) {
                    View backdrop = isValidBackdrop(composer, scroller) ? scroller : null;
                    applyGlassToTarget(composer, backdrop, true, false);
                }
            }
            applyTransparentStatusBar(root);
        }
        if (scroller instanceof ViewGroup) {
            attachBubbleGlassObserver((ViewGroup) scroller);
        }
    }

    private static boolean installChatGlassStrips(View root, View scroller) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || scroller == null) return false;
        View header = find(root, "zds_action_bar");
        if (header == null) header = findViewByClassSuffix(root, "ZdsActionBar");
        View composerView = find(root, "chat_input_bar_container");
        if (header == null || !(header.getParent() instanceof ViewGroup) || !(composerView instanceof FrameLayout)) {
            return false;
        }
        ViewGroup headerParent = (ViewGroup) header.getParent();
        if (!(headerParent instanceof FrameLayout) && !(headerParent instanceof RelativeLayout)) {
            return false;
        }
        if (!isValidBackdrop(header, scroller) || !isValidBackdrop(composerView, scroller)) {
            return false;
        }
        if (headerParent.findViewWithTag(TAG_CHAT_HEADER_GLASS) != null) {
            return true;
        }

        final View emojiBtn = find(composerView, "new_chat_input_btn_chat_emoji");
        final View galleryBtn = find(composerView, "new_chat_input_btn_show_gallery");
        final View sendBtn = find(composerView, "new_chat_input_btn_chat_send");
        final View inputView = find(composerView, "chatinput_text");
        if (emojiBtn == null || inputView == null || (galleryBtn == null && sendBtn == null)) {
            return false;
        }

        final FrameLayout composerHost = (FrameLayout) composerView;
        final GlassStrip headerStrip = new GlassStrip(headerParent, scroller, TAG_CHAT_HEADER_GLASS);
        final GlassStrip composerStrip = new GlassStrip(composerHost, scroller, TAG_CHAT_COMPOSER_GLASS);
        scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);

        if (inputView instanceof TextView) {
            ((TextView) inputView).setCursorVisible(true);
            int extraStart = Math.round(9f * inputView.getResources().getDisplayMetrics().density) + 8;
            inputView.setPaddingRelative(
                inputView.getPaddingStart() + extraStart,
                inputView.getPaddingTop(),
                inputView.getPaddingEnd(),
                inputView.getPaddingBottom());
        }

        final View attachBtn = find(composerView, "new_chat_input_btn_attach");
        final View voiceBtn = find(composerView, "new_chat_input_btn_show_voice");
        final View headerRef = header;
        final float density = composerView.getResources().getDisplayMetrics().density;
        final int[] rightBtnLoc = new int[2];
        final int[] actionBtnLoc = new int[2];
        final List<View> headerActions = new ArrayList<>(6);
        final WeakHashMap<View, Drawable> tintedDrawables = new WeakHashMap<>();
        final WeakHashMap<View, Integer> tintedColors = new WeakHashMap<>();
        final Boolean[] lastLightApplied = new Boolean[1];
        final int[][] savedInputColors = new int[1][];

        final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
            Context ctx = root.getContext();
            if (!isChatScreenGlassEnabled(ctx)) {
                headerStrip.hide();
                composerStrip.hide();
                restoreHeaderInsets(headerRef);
                if (Boolean.TRUE.equals(lastLightApplied[0])) {
                    View backBtn = findChatHeaderBackButton(headerRef);
                    View title = findChatHeaderTitle(headerRef);
                    View subtitle = findChatHeaderSubtitle(headerRef);
                    collectChatHeaderActions(headerRef, headerActions);
                    styleHeaderForegrounds(backBtn, title, subtitle, headerActions, true, tintedDrawables, tintedColors);
                    lastLightApplied[0] = Boolean.FALSE;
                }
                tintComposerButton(emojiBtn, false);
                tintComposerButton(attachBtn, false);
                tintComposerButton(voiceBtn, false);
                if (inputView instanceof TextView && savedInputColors[0] != null) {
                    TextView tv = (TextView) inputView;
                    tv.setTextColor(savedInputColors[0][0]);
                    tv.setHintTextColor(savedInputColors[0][1]);
                    savedInputColors[0] = null;
                }
                return true;
            }
            boolean dark = ZaloUi.isDarkMode(ctx, root);
            collectChatHeaderActions(headerRef, headerActions);
            View rightHeaderBtn = pickHeaderRightButton(headerRef, headerActions);

            if (headerRef.isShown() && headerRef.getWidth() > 0 && headerRef.getHeight() > 0) {
                View backBtn = findChatHeaderBackButton(headerRef);
                View title = findChatHeaderTitle(headerRef);
                View subtitle = findChatHeaderSubtitle(headerRef);
                applyHeaderTitleInset(headerRef, backBtn, title, subtitle, headerActions, density);
                headerStrip.header(backBtn, title, rightHeaderBtn);
                clearBackground(headerRef);
                clearBackground(headerParent);
                if (root.hasWindowFocus()) {
                    LiquidGlassNav.applySearchStatusBar(headerRef);
                }
                if (!dark) {
                    styleHeaderForegrounds(backBtn, title, subtitle, headerActions, false, tintedDrawables, tintedColors);
                    lastLightApplied[0] = Boolean.TRUE;
                } else if (Boolean.TRUE.equals(lastLightApplied[0])) {
                    styleHeaderForegrounds(backBtn, title, subtitle, headerActions, true, tintedDrawables, tintedColors);
                    lastLightApplied[0] = Boolean.FALSE;
                }
            } else {
                headerStrip.hide();
            }

            if (inputView.isShown() && emojiBtn.isShown() && inputView.getHeight() > 0) {
                View rightAction = pickActiveRightAction(sendBtn, galleryBtn, voiceBtn);
                if (rightAction != null && rightAction.isShown() && rightAction.getWidth() > 0) {
                    View richTextBtn = composerHost.findViewWithTag("zaxor_rich_text_aa");
                    compactActions(attachBtn, richTextBtn, voiceBtn, galleryBtn, sendBtn);
                    restoreMicrophone(voiceBtn, Math.round(24f * density));

                    int rawShift = Math.round(4f * density);
                    if (rightHeaderBtn != null && rightHeaderBtn.isShown() && rightHeaderBtn.getWidth() > 0) {
                        rightHeaderBtn.getLocationInWindow(rightBtnLoc);
                        rightAction.getLocationInWindow(actionBtnLoc);
                        int headerCenterX = rightBtnLoc[0] + rightHeaderBtn.getWidth() / 2;
                        int baseActionCenterX = actionBtnLoc[0] + rightAction.getWidth() / 2
                            - Math.round(rightAction.getTranslationX());
                        rawShift = headerCenterX - baseActionCenterX;
                    }
                    float shiftX = clampComposerRightShift(rawShift, Math.round(12f * density));
                    if (rightAction.getTranslationX() != shiftX) {
                        rightAction.setTranslationX(shiftX);
                    }

                    composerStrip.composer(emojiBtn, inputView, rightAction);
                    clearBackground(composerHost);
                    clearComposerSeparator(composerHost);
                    tintComposerButton(emojiBtn, !dark);
                    tintComposerButton(attachBtn, !dark);
                    tintComposerButton(voiceBtn, !dark);
                    if (inputView instanceof TextView) {
                        TextView tv = (TextView) inputView;
                        if (!dark) {
                            if (savedInputColors[0] == null) {
                                savedInputColors[0] = new int[] {
                                    tv.getCurrentTextColor(), tv.getCurrentHintTextColor()
                                };
                            }
                            if (tv.getCurrentTextColor() != 0xFF11161F) tv.setTextColor(0xFF11161F);
                            if (tv.getCurrentHintTextColor() != 0xFF5A6577) tv.setHintTextColor(0xFF5A6577);
                        } else if (savedInputColors[0] != null) {
                            tv.setTextColor(savedInputColors[0][0]);
                            tv.setHintTextColor(savedInputColors[0][1]);
                            savedInputColors[0] = null;
                        }
                    }
                    if (composerHost.getParent() instanceof FrameLayout) {
                        FrameLayout outer = (FrameLayout) composerHost.getParent();
                        if (outer.getChildCount() == 1) {
                            clearBackground(outer);
                        }
                    }
                    View walk = inputView;
                    while (walk != null && walk != composerHost) {
                        clearBackground(walk);
                        ViewParent p = walk.getParent();
                        walk = p instanceof View ? (View) p : null;
                    }
                } else {
                    composerStrip.hide();
                }
            } else {
                composerStrip.hide();
            }
            return true;
        };

        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                ViewTreeObserver vto = v.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(preDraw);
                    vto.addOnPreDrawListener(preDraw);
                }
            }

            @Override public void onViewDetachedFromWindow(View v) {
                ViewTreeObserver vto = v.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(preDraw);
                }
            }
        });
        if (root.isAttachedToWindow()) {
            ViewTreeObserver vto = root.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnPreDrawListener(preDraw);
            }
        }
        return true;
    }

    private static View pickActiveRightAction(View sendBtn, View galleryBtn, View voiceBtn) {
        if (sendBtn != null && sendBtn.isShown() && sendBtn.getWidth() > 0) return sendBtn;
        if (galleryBtn != null && galleryBtn.isShown() && galleryBtn.getWidth() > 0) return galleryBtn;
        if (voiceBtn != null && voiceBtn.isShown() && voiceBtn.getWidth() > 0) return voiceBtn;
        return null;
    }

    /**
     * Resolves the leading Back button in {@code ZdsActionBar} without calling lazy getter methods
     * (which create unused child views and squeeze the header).
     */
    static View findChatHeaderBackButton(View header) {
        if (header == null) return null;
        String[] idNames = { "actionbar_btnBack", "zds_action_bar_leading_button", "leading_button" };
        for (String name : idNames) {
            View candidate = find(header, name);
            if (candidate != null && candidate.isShown() && candidate.getWidth() > 0) {
                return candidate;
            }
        }
        if (!(header instanceof ViewGroup) || header.getWidth() <= 0) return null;
        int[] headerLoc = new int[2];
        header.getLocationInWindow(headerLoc);
        int quarterRight = headerLoc[0] + header.getWidth() / 4;
        int titleId = resolveViewId(header, "actionbar_txtTitle");
        int subId = resolveViewId(header, "actionbar_txtSubTitle");
        View[] best = new View[1];
        int[] bestLeft = new int[] { Integer.MAX_VALUE };
        int[] loc = new int[2];
        findLeftmostBackCandidate((ViewGroup) header, quarterRight, titleId, subId, loc, bestLeft, best);
        return best[0];
    }

    private static void findLeftmostBackCandidate(ViewGroup group, int quarterRight, int titleId, int subId,
            int[] loc, int[] bestLeft, View[] best) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            int id = child.getId();
            if ((titleId != 0 && id == titleId) || (subId != 0 && id == subId)) continue;
            String cls = child.getClass().getName();
            if (CHAT_ACTION_BUTTON_CLASS.equals(cls)) continue;
            boolean candidate = ZDS_BUTTON_CLASS.equals(cls)
                || (child.isClickable() && (child instanceof ImageView || child instanceof TextView));
            if (candidate) {
                child.getLocationInWindow(loc);
                int centerX = loc[0] + child.getWidth() / 2;
                if (centerX <= quarterRight && loc[0] < bestLeft[0]) {
                    bestLeft[0] = loc[0];
                    best[0] = child;
                }
                continue;
            }
            if (child instanceof ViewGroup) {
                findLeftmostBackCandidate((ViewGroup) child, quarterRight, titleId, subId, loc, bestLeft, best);
            }
        }
    }

    static View findChatHeaderTitle(View header) {
        View byId = find(header, "actionbar_txtTitle");
        if (byId != null) return byId;
        return findHeaderMiddleText(header, false);
    }

    static View findChatHeaderSubtitle(View header) {
        View byId = find(header, "actionbar_txtSubTitle");
        if (byId != null) return byId;
        return findHeaderMiddleText(header, true);
    }

    private static View findHeaderMiddleText(View header, boolean subtitle) {
        if (!(header instanceof ViewGroup) || header.getWidth() <= 0) return null;
        int[] headerLoc = new int[2];
        header.getLocationInWindow(headerLoc);
        int minX = headerLoc[0] + Math.round(header.getWidth() * 0.12f);
        int maxX = headerLoc[0] + Math.round(header.getWidth() * 0.78f);
        List<TextView> middleTexts = new ArrayList<>(4);
        int[] loc = new int[2];
        collectMiddleTextViews((ViewGroup) header, minX, maxX, loc, middleTexts);
        if (middleTexts.isEmpty()) return null;
        Collections.sort(middleTexts, (a, b) -> {
            int[] la = new int[2];
            int[] lb = new int[2];
            a.getLocationInWindow(la);
            b.getLocationInWindow(lb);
            return Integer.compare(la[1], lb[1]);
        });
        if (!subtitle) return middleTexts.get(0);
        return middleTexts.size() > 1 ? middleTexts.get(1) : null;
    }

    private static void collectMiddleTextViews(ViewGroup group, int minX, int maxX,
            int[] loc, List<TextView> out) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            String cls = child.getClass().getName();
            if (ZDS_BUTTON_CLASS.equals(cls) || CHAT_ACTION_BUTTON_CLASS.equals(cls)) continue;
            if (child instanceof TextView) {
                child.getLocationInWindow(loc);
                int centerX = loc[0] + child.getWidth() / 2;
                if (centerX >= minX && centerX <= maxX) {
                    out.add((TextView) child);
                }
            } else if (child instanceof ViewGroup) {
                collectMiddleTextViews((ViewGroup) child, minX, maxX, loc, out);
            }
        }
    }

    /** Collects visible chat header action buttons sorted left-to-right without mutating {@code ZdsActionBar}. */
    static void collectChatHeaderActions(View header, List<View> out) {
        out.clear();
        if (!(header instanceof ViewGroup) || header.getWidth() <= 0) return;
        int[] headerLoc = new int[2];
        header.getLocationInWindow(headerLoc);
        int actionZoneLeft = headerLoc[0] + (header.getWidth() * 2) / 5;
        int[] loc = new int[2];
        collectChatHeaderActionsRecursive((ViewGroup) header, actionZoneLeft, loc, out);
        if (out.size() > 1) {
            Collections.sort(out, (a, b) -> {
                int[] la = new int[2];
                int[] lb = new int[2];
                a.getLocationInWindow(la);
                b.getLocationInWindow(lb);
                return Integer.compare(la[0], lb[0]);
            });
        }
    }

    private static void collectChatHeaderActionsRecursive(ViewGroup group, int actionZoneLeft,
            int[] loc, List<View> out) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            String cls = child.getClass().getName();
            if (CHAT_ACTION_BUTTON_CLASS.equals(cls)) {
                out.add(child);
            } else if (ZDS_BUTTON_CLASS.equals(cls)) {
                child.getLocationInWindow(loc);
                int centerX = loc[0] + child.getWidth() / 2;
                if (centerX >= actionZoneLeft && hasVisibleButtonContent(child)) {
                    out.add(child);
                }
            } else if (child instanceof ViewGroup) {
                collectChatHeaderActionsRecursive((ViewGroup) child, actionZoneLeft, loc, out);
            }
        }
    }

    private static boolean hasVisibleButtonContent(View btn) {
        if (btn instanceof TextView) {
            TextView tv = (TextView) btn;
            if (!TextUtils.isEmpty(tv.getText())) return true;
            for (Drawable d : tv.getCompoundDrawables()) {
                if (d != null) return true;
            }
            for (Drawable d : tv.getCompoundDrawablesRelative()) {
                if (d != null) return true;
            }
        }
        if (btn instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) btn;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View ch = vg.getChildAt(i);
                if (!ch.isShown()) continue;
                if (ch instanceof ImageView && ((ImageView) ch).getDrawable() != null) return true;
                if (hasVisibleButtonContent(ch)) return true;
            }
        }
        return false;
    }

    /**
     * Resolves the rightmost trailing action button in Zalo's chat {@code ZdsActionBar} without
     * calling {@code ZdsActionBar.getTrailingButton()} (which lazily attaches phantom buttons).
     */
    static View findHeaderRightButton(View header) {
        if (!(header instanceof ViewGroup) || header.getWidth() <= 0) return null;
        List<View> actions = new ArrayList<>(6);
        collectChatHeaderActions(header, actions);
        return pickHeaderRightButton(header, actions);
    }

    private static View pickHeaderRightButton(View header, List<View> actions) {
        if (header == null || actions == null || actions.isEmpty() || header.getWidth() <= 0) return null;
        int[] headerLoc = new int[2];
        int[] btnLoc = new int[2];
        header.getLocationInWindow(headerLoc);
        View last = actions.get(actions.size() - 1);
        last.getLocationInWindow(btnLoc);
        int centerX = btnLoc[0] + last.getWidth() / 2;
        int rightThirdLeft = headerLoc[0] + (header.getWidth() * 2) / 3;
        return centerX >= rightThirdLeft ? last : null;
    }

    private static int resolveViewId(View root, String idName) {
        if (root == null || idName == null) return 0;
        Context ctx = root.getContext();
        int id = root.getResources().getIdentifier(idName, "id", ctx.getPackageName());
        if (id == 0 && !"com.zing.zalo".equals(ctx.getPackageName())) {
            id = root.getResources().getIdentifier(idName, "id", "com.zing.zalo");
        }
        return id;
    }

    private static void applyHeaderTitleInset(View header, View backBtn, View title, View subtitle,
            List<View> actions, float density) {
        if (header == null || title == null) return;
        int extraStart = Math.round(14f * density);
        int extraEnd = Math.round(4f * density);
        View target = title;
        ViewParent p = title.getParent();
        while (p instanceof View && p != header) {
            View candidate = (View) p;
            if ((backBtn != null && isAncestorOrSame(candidate, backBtn))
                    || containsAnyAction(candidate, actions)
                    || containsButtonSubtree(candidate)) {
                break;
            }
            target = candidate;
            p = candidate.getParent();
        }
        padHeaderViewOnce(target, extraStart, extraEnd);
        if (subtitle != null && !isAncestorOrSame(target, subtitle)) {
            padHeaderViewOnce(subtitle, extraStart, extraEnd);
        }
    }

    private static boolean containsAnyAction(View container, List<View> actions) {
        if (actions == null) return false;
        for (int i = 0; i < actions.size(); i++) {
            if (isAncestorOrSame(container, actions.get(i))) return true;
        }
        return false;
    }

    private static boolean containsButtonSubtree(View node) {
        String cls = node.getClass().getName();
        if (ZDS_BUTTON_CLASS.equals(cls) || CHAT_ACTION_BUTTON_CLASS.equals(cls)) return true;
        if (!(node instanceof ViewGroup)) return false;
        ViewGroup vg = (ViewGroup) node;
        for (int i = 0; i < vg.getChildCount(); i++) {
            if (containsButtonSubtree(vg.getChildAt(i))) return true;
        }
        return false;
    }

    private static boolean isAncestorOrSame(View ancestor, View target) {
        if (ancestor == null || target == null) return false;
        if (ancestor == target) return true;
        return isAncestorOf(ancestor, target);
    }

    private static void padHeaderViewOnce(View view, int extraStart, int extraEnd) {
        if (view == null) return;
        int[] state = HEADER_PADDED_VIEWS.get(view);
        if (state == null) {
            int origStart = view.getPaddingStart();
            int origTop = view.getPaddingTop();
            int origEnd = view.getPaddingEnd();
            int origBot = view.getPaddingBottom();
            int wantStart = origStart + extraStart;
            int wantEnd = origEnd + extraEnd;
            HEADER_PADDED_VIEWS.put(view, new int[] { origStart, origTop, origEnd, origBot, wantStart, wantEnd });
            view.setPaddingRelative(wantStart, origTop, wantEnd, origBot);
        } else if (view.getPaddingStart() == state[0] && view.getPaddingEnd() == state[2]) {
            view.setPaddingRelative(state[4], view.getPaddingTop(), state[5], view.getPaddingBottom());
        }
    }

    private static void restoreHeaderInsets(View node) {
        if (node == null) return;
        int[] state = HEADER_PADDED_VIEWS.remove(node);
        if (state != null) {
            node.setPaddingRelative(state[0], state[1], state[2], state[3]);
        }
        if (node instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) node;
            for (int i = 0; i < vg.getChildCount(); i++) {
                restoreHeaderInsets(vg.getChildAt(i));
            }
        }
    }

    private static void styleHeaderForegrounds(View backBtn, View title, View subtitle, List<View> actions,
            boolean dark, WeakHashMap<View, Drawable> tintedDrawables, WeakHashMap<View, Integer> tintedColors) {
        int primary = dark ? 0xFFF3F7FD : 0xFF11161F;
        int secondary = dark ? 0xFFB8C2D0 : 0xFF4A5568;
        applyCleanHeaderText(title, primary);
        if (subtitle instanceof TextView && isPlainSubtitle((TextView) subtitle)) {
            applyCleanHeaderText(subtitle, secondary);
        }
        if (backBtn != null) {
            if (backBtn instanceof ImageView) {
                ImageView iv = (ImageView) backBtn;
                ColorFilter wanted = dark ? null : COMPOSER_DARK_ICON_FILTER;
                if (iv.getColorFilter() != wanted) iv.setColorFilter(wanted);
            } else if (!Integer.valueOf(primary).equals(tintedColors.get(backBtn))) {
                SearchScreenGlass.tintButton(backBtn, primary);
                tintedColors.put(backBtn, primary);
            }
        }
        if (actions != null) {
            for (int i = 0; i < actions.size(); i++) {
                View action = actions.get(i);
                if (action == null) continue;
                String cls = action.getClass().getName();
                if (CHAT_ACTION_BUTTON_CLASS.equals(cls)) {
                    tintChatIconTracked(action, primary, tintedDrawables, tintedColors);
                } else if (ZDS_BUTTON_CLASS.equals(cls) && !Integer.valueOf(primary).equals(tintedColors.get(action))) {
                    SearchScreenGlass.tintButton(action, primary);
                    tintedColors.put(action, primary);
                }
            }
        }
    }

    private static boolean isPlainSubtitle(TextView tv) {
        Drawable bg = tv.getBackground();
        if (bg == null) return true;
        return bg instanceof ColorDrawable && (((ColorDrawable) bg).getColor() >>> 24) == 0;
    }

    private static void applyCleanHeaderText(View view, int color) {
        if (!(view instanceof TextView)) return;
        TextView tv = (TextView) view;
        if (tv.getCurrentTextColor() != color) {
            tv.setTextColor(color);
        }
        if (tv.getShadowRadius() != 0f || tv.getShadowColor() != 0
                || tv.getShadowDx() != 0f || tv.getShadowDy() != 0f) {
            tv.setShadowLayer(0f, 0f, 0f, 0);
        }
    }

    static boolean tintChatIcon(View view, int color) {
        if (view == null || !CHAT_ACTION_BUTTON_CLASS.equals(view.getClass().getName())) {
            return false;
        }
        if (!(view instanceof TextView)) return false;
        TextView tv = (TextView) view;
        Drawable[] rel = tv.getCompoundDrawablesRelative();
        Drawable[] abs = tv.getCompoundDrawables();
        boolean useRel = rel[0] != null;
        Drawable icon = useRel ? rel[0] : abs[0];
        if (icon == null) return false;
        Drawable mutated = icon.mutate();
        mutated.setTint(color);
        if (mutated != icon) {
            if (useRel) {
                tv.setCompoundDrawablesRelative(mutated, rel[1], rel[2], rel[3]);
            } else {
                tv.setCompoundDrawables(mutated, abs[1], abs[2], abs[3]);
            }
        }
        return true;
    }

    private static void tintChatIconTracked(View view, int color,
            WeakHashMap<View, Drawable> tintedDrawables, WeakHashMap<View, Integer> tintedColors) {
        if (!(view instanceof TextView)) return;
        TextView tv = (TextView) view;
        Drawable[] rel = tv.getCompoundDrawablesRelative();
        Drawable[] abs = tv.getCompoundDrawables();
        Drawable icon = rel[0] != null ? rel[0] : abs[0];
        if (icon == null) return;
        if (tintedDrawables.get(view) == icon && Integer.valueOf(color).equals(tintedColors.get(view))) {
            return;
        }
        if (tintChatIcon(view, color)) {
            Drawable[] nextRel = tv.getCompoundDrawablesRelative();
            Drawable[] nextAbs = tv.getCompoundDrawables();
            tintedDrawables.put(view, nextRel[0] != null ? nextRel[0] : nextAbs[0]);
            tintedColors.put(view, color);
        }
    }

    private static void tintComposerButton(View btn, boolean applyDarkTint) {
        if (!(btn instanceof ImageView)) return;
        ImageView iv = (ImageView) btn;
        ColorFilter wanted = applyDarkTint ? COMPOSER_DARK_ICON_FILTER : null;
        if (iv.getColorFilter() != wanted) {
            iv.setColorFilter(wanted);
        }
    }

    private static void clearComposerSeparator(FrameLayout composer) {
        for (int i = 0; i < composer.getChildCount(); i++) {
            View child = composer.getChildAt(i);
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (child.getClass() == View.class && lp != null
                    && lp.width == ViewGroup.LayoutParams.MATCH_PARENT && lp.height == 1) {
                clearBackground(child);
            }
        }
    }

    private static void restoreMicrophone(View view, int iconSizePx) {
        if (!(view instanceof ImageView) || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        ImageView iv = (ImageView) view;
        int padH = Math.max(0, (iv.getWidth() - iconSizePx) / 2);
        int padV = Math.max(0, (iv.getHeight() - iconSizePx) / 2);
        if (iv.getScaleType() != ImageView.ScaleType.FIT_CENTER) {
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        }
        if (iv.getPaddingLeft() != padH || iv.getPaddingRight() != padH
                || iv.getPaddingTop() != padV || iv.getPaddingBottom() != padV) {
            iv.setPadding(padH, padV, padH, padV);
        }
    }

    private static void compactActions(View... views) {
        for (View view : views) {
            if (view == null || !(view.getLayoutParams() instanceof LinearLayout.LayoutParams)) continue;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) view.getLayoutParams();
            int compactW = Math.round(40f * view.getResources().getDisplayMetrics().density);
            if (lp.width == compactW && lp.getMarginStart() == 0 && lp.getMarginEnd() == 0) continue;
            lp.width = compactW;
            lp.setMarginStart(0);
            lp.setMarginEnd(0);
            view.setLayoutParams(lp);
        }
    }

    /**
     * 3-piece floating Liquid Glass overlay (left circle + center capsule + right circle) added at
     * index 0 behind a header, composer, or global search bar. Each piece refracts live scrolling
     * content beneath via nearest-edge clamping and synchronises live with {@link LiquidGlassNav}.
     */
    static final class GlassStrip extends FrameLayout {
        private final LiquidGlassView[] pieces = new LiquidGlassView[3];
        private final int[] origin = new int[2];
        private final int[] position = new int[2];

        GlassStrip(ViewGroup parent, View backdropSource, String tag) {
            super(parent.getContext());
            setTag(tag);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            boolean dark = ZaloUi.isDarkMode(getContext(), parent);
            for (int i = 0; i < pieces.length; i++) {
                LiquidGlassView piece = new LiquidGlassView(getContext());
                piece.setBackdropSource(backdropSource);
                piece.setSampleNearestSourceEdge(true);
                piece.setDynamicBackground(true);
                piece.setCornerRadius(dp(24));
                piece.setVisibility(View.INVISIBLE);
                pieces[i] = piece;
                addView(piece, new FrameLayout.LayoutParams(0, 0));
                LiquidGlassNav.registerHeader(piece);
                piece.setAdaptiveLens(true);
                LiquidGlassNav.applyThemeEdge(piece, dark);
                if (!ChatScreenGlass.isSoftBlurEnabled(getContext())) {
                    GradientDrawable rim = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        dark ? new int[] { 0x1AFFFFFF, 0x04FFFFFF, 0x0BFFFFFF }
                             : new int[] { 0x36FFFFFF, 0x08FFFFFF, 0x14FFFFFF });
                    rim.setCornerRadius(dp(20));
                    rim.setStroke(Math.max(1, dp(1)), dark ? 0x54FFFFFF : 0x4E25374D);
                    piece.setForeground(rim);
                }
            }
            ViewGroup.LayoutParams lp = parent instanceof RelativeLayout
                ? new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                : new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            parent.addView(this, 0, lp);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            // Pieces are positioned explicitly on pre-draw so parent layout passes never reset them.
        }

        void header(View back, View titleAnchor, View rightBtn) {
            getLocationInWindow(origin);
            int circleSize = dp(40);
            circle(0, back, circleSize);
            circle(2, rightBtn, circleSize);
            if (titleAnchor == null || !titleAnchor.isShown()) {
                place(1, 0, 0, 0, 0);
                return;
            }
            int gap = dp(5);
            int left;
            if (back != null && back.isShown() && pieces[0].getVisibility() == View.VISIBLE) {
                left = pieces[0].getRight() + gap;
            } else {
                titleAnchor.getLocationInWindow(position);
                left = Math.max(dp(12), (position[0] - origin[0]) - dp(10));
            }
            int right;
            int centerY;
            if (rightBtn != null && rightBtn.isShown() && pieces[2].getVisibility() == View.VISIBLE) {
                right = pieces[2].getLeft() - gap;
                rightBtn.getLocationInWindow(position);
                centerY = (position[1] - origin[1]) + rightBtn.getHeight() / 2;
                if (rightBtn.getParent() instanceof ViewGroup) {
                    int rightBtnLeft = position[0] - origin[0];
                    ViewGroup actionGroup = (ViewGroup) rightBtn.getParent();
                    for (int i = 0; i < actionGroup.getChildCount(); i++) {
                        View sibling = actionGroup.getChildAt(i);
                        if (sibling == rightBtn || !sibling.isShown() || sibling.getWidth() == 0) continue;
                        sibling.getLocationInWindow(position);
                        int sibCenterX = (position[0] - origin[0]) + sibling.getWidth() / 2;
                        if (sibCenterX >= left && sibCenterX < rightBtnLeft) {
                            centerY = (position[1] - origin[1]) + sibling.getHeight() / 2;
                            break;
                        }
                    }
                }
            } else {
                right = getWidth() - dp(12);
                if (back != null && back.isShown() && back.getHeight() > 0) {
                    back.getLocationInWindow(position);
                    centerY = (position[1] - origin[1]) + back.getHeight() / 2;
                } else {
                    titleAnchor.getLocationInWindow(position);
                    centerY = (position[1] - origin[1]) + titleAnchor.getHeight() / 2;
                }
            }
            if (right <= left) {
                place(1, 0, 0, 0, 0);
                return;
            }
            int pillHeight = dp(42);
            place(1, left, centerY - pillHeight / 2, right - left, pillHeight);
        }

        void composer(View leftBtn, View input, View rightBtn) {
            getLocationInWindow(origin);
            leftBtn.getLocationInWindow(position);
            int leftCenterX = (position[0] - origin[0]) + leftBtn.getWidth() / 2;
            int leftCenterY = (position[1] - origin[1]) + leftBtn.getHeight() / 2;

            rightBtn.getLocationInWindow(position);
            int rightCenterX = (position[0] - origin[0]) + rightBtn.getWidth() / 2;
            int rightCenterY = (position[1] - origin[1]) + rightBtn.getHeight() / 2;

            int circleSize = Math.min(dp(38), Math.min(leftBtn.getWidth(), rightBtn.getWidth()));
            int baseHeight = dp(36);
            if (input instanceof TextView && ((TextView) input).getLineCount() > 1) {
                baseHeight = Math.max(baseHeight, input.getHeight());
            }
            int pillHeight = baseHeight + 4;
            input.getLocationInWindow(position);
            int pillTop = (position[1] - origin[1]) + (input.getHeight() - pillHeight) / 2;

            int half = circleSize / 2;
            int[] bounds = computeComposerPillBounds(leftCenterX, rightCenterX, circleSize, dp(4));
            place(0, leftCenterX - half, leftCenterY - half, circleSize, circleSize);
            place(1, bounds[0], pillTop, bounds[1] - bounds[0], pillHeight);
            place(2, rightCenterX - half, rightCenterY - half, circleSize, circleSize);
        }

        void search(View back, View input, View qr) {
            getLocationInWindow(origin);
            int diameter = dp(36) + 4;
            input.getLocationInWindow(position);
            int pillLeft = position[0] - origin[0];
            int pillCenterY = (position[1] - origin[1]) + input.getHeight() / 2;
            int pillWidth = input.getWidth();

            if (back != null && qr != null && back.isShown() && qr.isShown()
                    && back.getWidth() > 0 && qr.getWidth() > 0) {
                back.getLocationInWindow(position);
                int backCenterX = (position[0] - origin[0]) + back.getWidth() / 2;
                int backCenterY = (position[1] - origin[1]) + back.getHeight() / 2;
                qr.getLocationInWindow(position);
                int qrCenterX = (position[0] - origin[0]) + qr.getWidth() / 2;
                int qrCenterY = (position[1] - origin[1]) + qr.getHeight() / 2;

                int gap = dp(5);
                int available = (qrCenterX - backCenterX) - diameter - gap * 2;
                if (available > 0) {
                    pillWidth = Math.min(pillWidth, available);
                    int centeredLeft = (backCenterX + qrCenterX - pillWidth) / 2;
                    int centeredY = (backCenterY + qrCenterY) / 2;
                    float wantTx = centeredLeft - (pillLeft - Math.round(input.getTranslationX()));
                    float wantTy = centeredY - (pillCenterY - Math.round(input.getTranslationY()));
                    if (input.getTranslationX() != wantTx) input.setTranslationX(wantTx);
                    if (input.getTranslationY() != wantTy) input.setTranslationY(wantTy);
                    pillLeft = centeredLeft;
                    pillCenterY = centeredY;
                }
            }
            place(1, pillLeft, pillCenterY - diameter / 2, pillWidth, diameter);
            circle(0, back, diameter);
            circle(2, qr, diameter);
        }

        void hide() {
            for (LiquidGlassView piece : pieces) {
                if (piece.getVisibility() != View.INVISIBLE) {
                    piece.setVisibility(View.INVISIBLE);
                }
            }
        }

        private void circle(int index, View anchor, int diameter) {
            if (anchor == null || !anchor.isShown() || anchor.getWidth() == 0) {
                place(index, 0, 0, 0, 0);
                return;
            }
            anchor.getLocationInWindow(position);
            int x = (position[0] - origin[0]) + (anchor.getWidth() - diameter) / 2;
            int y = (position[1] - origin[1]) + (anchor.getHeight() - diameter) / 2;
            place(index, x, y, diameter, diameter);
        }

        private void place(int index, int x, int y, int width, int height) {
            LiquidGlassView piece = pieces[index];
            if (width <= 0 || height <= 0) {
                if (piece.getVisibility() != View.INVISIBLE) {
                    piece.setVisibility(View.INVISIBLE);
                }
                return;
            }
            if (piece.getVisibility() != View.VISIBLE) {
                piece.setVisibility(View.VISIBLE);
            }
            if (piece.getLeft() == x && piece.getTop() == y
                    && piece.getWidth() == width && piece.getHeight() == height
                    && piece.getMeasuredWidth() == width && piece.getMeasuredHeight() == height) {
                return;
            }
            float radius = height / 2f;
            piece.setCornerRadius(radius);
            if (piece.getForeground() instanceof GradientDrawable) {
                ((GradientDrawable) piece.getForeground()).setCornerRadius(radius);
            }
            piece.measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            piece.layout(x, y, x + width, y + height);
        }

        private int dp(int value) {
            return Math.round(value * getResources().getDisplayMetrics().density);
        }
    }

    // ==================== bubble glass + fallback surfaces ====================

    private static void attachBubbleGlassObserver(ViewGroup messageList) {
        if (messageList == null) return;
        boolean newlyRegistered;
        synchronized (LOCK) {
            newlyRegistered = !CHAT_LISTS.containsKey(messageList);
            CHAT_LISTS.put(messageList, Boolean.TRUE);
        }
        Context context = messageList.getContext();
        if (ChatBubbleGlass.isEnabled(context)) {
            ChatBubbleGlass.apply(messageList, ZaloUi.isDarkMode(context, messageList));
        }
        if (!newlyRegistered) return;
        Runnable pass = () -> {
            if (!messageList.isAttachedToWindow()) return;
            Context ctx = messageList.getContext();
            if (ChatBubbleGlass.isEnabled(ctx)) {
                ChatBubbleGlass.apply(messageList, ZaloUi.isDarkMode(ctx, messageList));
            }
        };
        messageList.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (ChatBubbleGlass.isEnabled(v.getContext())) v.post(pass);
        });
        final ViewTreeObserver.OnScrollChangedListener scrollObserver = () -> {
            if (ChatBubbleGlass.isEnabled(messageList.getContext())) pass.run();
        };
        ViewTreeObserver vto = messageList.getViewTreeObserver();
        if (vto != null && vto.isAlive()) {
            vto.addOnScrollChangedListener(scrollObserver);
        }
        messageList.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                ViewTreeObserver cur = v.getViewTreeObserver();
                if (cur != null && cur.isAlive()) cur.addOnScrollChangedListener(scrollObserver);
            }

            @Override public void onViewDetachedFromWindow(View v) {
                ViewTreeObserver cur = v.getViewTreeObserver();
                if (cur != null && cur.isAlive()) cur.removeOnScrollChangedListener(scrollObserver);
            }
        });
    }

    private static void styleSearchRoot(View root) {
        if (root == null || !root.isAttachedToWindow()) return;
        View bar = find(root, "search_bar_container");
        if (bar == null) bar = findViewByClassSuffix(root, "ZdsActionBar");
        if (bar != null) {
            View scroller = findFirstScroller(root);
            View backdrop = isValidBackdrop(bar, scroller) ? scroller : null;
            applyGlassToTarget(bar, backdrop, true, true);
        }
    }

    private static void applyGlassToTarget(View target, View backdropSource, boolean rounded,
            boolean raised) {
        if (target == null) return;
        Context context = target.getContext();
        if (context == null) return;
        boolean dark = ZaloUi.isDarkMode(context, target);
        boolean softBlur = isSoftBlurEnabled(context);
        GlassConfig config = GlassConfig.fromPrefs(context);

        SurfaceRecord record;
        synchronized (LOCK) {
            record = SURFACES.get(target);
            if (record == null) {
                record = new SurfaceRecord(target, backdropSource, target.getBackground(), rounded, raised);
                SURFACES.put(target, record);
            } else if (backdropSource != null && (record.backdrop == null || record.backdrop.get() == null)) {
                record.backdrop = new WeakReference<>(backdropSource);
            }
        }

        boolean canUseLiveUnderlay = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            && (target instanceof FrameLayout || target instanceof RelativeLayout)
            && isValidBackdrop(target, backdropSource);

        if (canUseLiveUnderlay) {
            ViewGroup vg = (ViewGroup) target;
            LiquidGlassView underlay = findUnderlay(vg);
            if (underlay == null) {
                underlay = new LiquidGlassView(context);
                underlay.setTag(TAG_GLASS_UNDERLAY);
                underlay.setClickable(false);
                underlay.setFocusable(false);
                underlay.setPressEffect(false);
                underlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                ViewGroup.LayoutParams lp = target instanceof RelativeLayout
                    ? buildRelativeMatchParams()
                    : new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                vg.addView(underlay, 0, lp);
            }
            underlay.setCornerRadius(rounded ? ZaloUi.px(context, 18) : 0f);
            underlay.setBackdropSource(backdropSource);
            underlay.setSampleNearestSourceEdge(true);
            underlay.setBackdropBaseColor(LiquidGlassNav.resolveBackdropBaseColor(target, context));
            underlay.setDynamicBackground(true);
            LiquidGlassNav.styleSurface(underlay, context, dark, softBlur);
            target.setBackground(null);
            if (raised && Build.VERSION.SDK_INT >= 21) {
                target.setElevation(ZaloUi.px(context, softBlur ? 6 : 3));
            }
            return;
        }

        // Fallback: multi-layer specular Liquid Glass drawable synced to user's GlassConfig.
        removeUnderlayIfPresent(target);
        Drawable surface = createSurfaceDrawable(context, dark, softBlur, config, rounded ? 18f : 0f, false);
        target.setBackground(surface);
        if (raised && Build.VERSION.SDK_INT >= 21) {
            target.setElevation(ZaloUi.px(context, softBlur ? 6 : 3));
        }
    }

    private static void revertSurface(View target, SurfaceRecord record) {
        removeUnderlayIfPresent(target);
        target.setBackground(record.originalBackground);
        // An unraised target keeps its own elevation (Zalo raises the chat header itself).
        if (record.raised && Build.VERSION.SDK_INT >= 21) {
            target.setElevation(0f);
        }
    }

    private static LiquidGlassView findUnderlay(ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof LiquidGlassView && TAG_GLASS_UNDERLAY.equals(child.getTag())) {
                return (LiquidGlassView) child;
            }
        }
        return null;
    }

    private static void removeUnderlayIfPresent(View target) {
        if (!(target instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) target;
        LiquidGlassView existing = findUnderlay(vg);
        if (existing != null) {
            existing.setBackdropSource(null);
            vg.removeView(existing);
        }
    }

    private static RelativeLayout.LayoutParams buildRelativeMatchParams() {
        RelativeLayout.LayoutParams rlp = new RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        rlp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        rlp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
        rlp.addRule(RelativeLayout.ALIGN_PARENT_START);
        rlp.addRule(RelativeLayout.ALIGN_PARENT_END);
        return rlp;
    }

    /** Ensures backdropSource is neither an ancestor nor descendant of target (prevents draw loops). */
    static boolean isValidBackdrop(View target, View backdropSource) {
        if (target == null || backdropSource == null || target == backdropSource) return false;
        return !isAncestorOf(backdropSource, target) && !isAncestorOf(target, backdropSource);
    }

    private static boolean isAncestorOf(View maybeAncestor, View node) {
        ViewParent cur = node.getParent();
        while (cur != null) {
            if (cur == maybeAncestor) return true;
            cur = cur.getParent();
        }
        return false;
    }

    private static View findFirstScroller(View node) {
        if (node == null) return null;
        if (isScrollableView(node)) return node;
        if (node instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) node;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View hit = findFirstScroller(vg.getChildAt(i));
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static boolean isScrollableView(View view) {
        if (view instanceof AbsListView || view instanceof ScrollView) return true;
        for (Class<?> c = view.getClass(); c != null && c != View.class; c = c.getSuperclass()) {
            String name = c.getName();
            if ("androidx.recyclerview.widget.RecyclerView".equals(name)
                    || "androidx.core.widget.NestedScrollView".equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static View findViewByClassSuffix(View node, String suffix) {
        if (node == null) return null;
        if (node.getClass().getName().endsWith(suffix)) return node;
        if (node instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) node;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View hit = findViewByClassSuffix(vg.getChildAt(i), suffix);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static final class SurfaceRecord {
        final WeakReference<View> target;
        WeakReference<View> backdrop;
        final Drawable originalBackground;
        final boolean rounded;
        final boolean raised;

        SurfaceRecord(View target, View backdrop, Drawable originalBackground, boolean rounded,
                boolean raised) {
            this.target = new WeakReference<>(target);
            this.backdrop = backdrop != null ? new WeakReference<>(backdrop) : null;
            this.originalBackground = originalBackground;
            this.rounded = rounded;
            this.raised = raised;
        }
    }

    /**
     * Multi-layer specular glass drawable: translucent tint + top bevel light sheen + subtle
     * chromatic dispersion rim + crisp 1dp border. Zero allocations on draw after bounds layout.
     */
    static final class LiquidGlassSurfaceDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint topHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF fillRect = new RectF();
        private final RectF strokeRect = new RectF();
        private final int specularTopColor;
        private final int dispersionPct;
        private final float cornerRadius;
        private final float strokeWidth;
        private final boolean dark;

        LiquidGlassSurfaceDrawable(int surfaceColor, int hairlineColor, int specularTopColor,
                int dispersionPct, float cornerRadius, float strokeWidth, boolean dark) {
            this.specularTopColor = specularTopColor;
            this.dispersionPct = Math.max(0, Math.min(100, dispersionPct));
            this.cornerRadius = Math.max(0f, cornerRadius);
            this.strokeWidth = Math.max(1f, strokeWidth);
            this.dark = dark;

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(surfaceColor);

            sheenPaint.setStyle(Paint.Style.FILL);

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(this.strokeWidth);
            borderPaint.setColor(hairlineColor);

            topHighlightPaint.setStyle(Paint.Style.STROKE);
            topHighlightPaint.setStrokeWidth(this.strokeWidth);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            fillRect.set(bounds);
            float inset = strokeWidth * 0.5f;
            strokeRect.set(bounds.left + inset, bounds.top + inset,
                bounds.right - inset, bounds.bottom - inset);
            if (bounds.height() > 0) {
                int midTint = 0x00FFFFFF;
                int bottomTint = dispersionPct > 15
                    ? ((Math.round((dark ? 0x16 : 0x10) * (dispersionPct / 100f)) << 24) | (dark ? 0x60A5FA : 0x38BDF8))
                    : 0x00000000;
                sheenPaint.setShader(new LinearGradient(
                    bounds.left, bounds.top, bounds.left, bounds.bottom,
                    new int[] { specularTopColor, midTint, bottomTint },
                    new float[] { 0f, 0.42f, 1f },
                    Shader.TileMode.CLAMP));
                int topEdge = dark ? 0x42FFFFFF : 0x90FFFFFF;
                topHighlightPaint.setShader(new LinearGradient(
                    bounds.left, bounds.top, bounds.right, bounds.bottom,
                    new int[] { topEdge, 0x00FFFFFF, topEdge & 0x22FFFFFF },
                    new float[] { 0f, 0.5f, 1f },
                    Shader.TileMode.CLAMP));
            }
        }

        @Override
        public void draw(Canvas canvas) {
            if (fillRect.isEmpty()) return;
            float r = Math.min(cornerRadius, Math.min(fillRect.width(), fillRect.height()) * 0.5f);
            float sr = Math.max(0f, r - strokeWidth * 0.5f);
            if (r > 0f) {
                canvas.drawRoundRect(fillRect, r, r, fillPaint);
                canvas.drawRoundRect(fillRect, r, r, sheenPaint);
                canvas.drawRoundRect(strokeRect, sr, sr, borderPaint);
                canvas.drawRoundRect(strokeRect, sr, sr, topHighlightPaint);
            } else {
                canvas.drawRect(fillRect, fillPaint);
                canvas.drawRect(fillRect, sheenPaint);
                canvas.drawLine(strokeRect.left, strokeRect.top, strokeRect.right, strokeRect.top, topHighlightPaint);
                canvas.drawLine(strokeRect.left, strokeRect.bottom, strokeRect.right, strokeRect.bottom, borderPaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            sheenPaint.setAlpha(alpha);
            borderPaint.setAlpha(alpha);
            topHighlightPaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            sheenPaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
