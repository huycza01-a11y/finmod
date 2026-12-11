package app.zaxor.extension.zalo.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.zing.zalo.ui.chat.actionbar.ChatViewActionBarButton;

import app.zaxor.extension.zalo.navigation.liquidglass.LiquidGlassView;
import app.zaxor.extension.zalo.settings.ZaxorPrefs;
import app.zaxor.extension.zalo.ui.ZaloUi;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * When the chat header and composer are styled directly (the glass strips are not installed), the
 * glass sets no elevation on them: the composer is a direct child of Zalo's {@code ChatFrameLayout},
 * and a raised child draws above the compose panel with the gallery picker that comes after it.
 * The header keeps the elevation Zalo gives it, and the search bar is still raised. In a test,
 * Zalo's view ids do not resolve, so the strips are never installed and the direct styling always
 * runs.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ChatScreenGlassElevationRobolectricTest {
    /** Found by class-name suffix, like Zalo's header (a {@code LinearLayout}). */
    public static final class ZdsActionBar extends LinearLayout {
        int trailingGetterCalls;

        public ZdsActionBar(Context context) { super(context); }

        public View getTrailingButton() {
            trailingGetterCalls++;
            return new View(getContext());
        }
    }

    /** Found by class-name suffix, like Zalo's composer (a {@code FrameLayout}). */
    public static final class ChatInputBar extends FrameLayout {
        public ChatInputBar(Context context) { super(context); }
    }

    private ActivityController<Activity> controller;
    private Activity activity;
    private ViewGroup root;
    private ZdsActionBar header;
    private ChatInputBar composer;
    private Drawable headerBackground;
    private Drawable composerBackground;
    private float zaloHeaderElevation;

    @Before
    public void setUp() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
    }

    @After
    public void tearDown() {
        // Detaches this test's views, so later refreshes skip them.
        controller.pause().stop().destroy();
    }

    /** A chat root like Zalo's: the header in its own wrapper, raised by Zalo, then the composer. */
    private void buildChat(boolean withChatList) {
        root = new FrameLayout(activity);
        if (withChatList) {
            root.addView(new ScrollView(activity), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        FrameLayout headerWrapper = new FrameLayout(activity);
        header = new ZdsActionBar(activity);
        headerBackground = new ColorDrawable(0xFFFFFFFF);
        header.setBackground(headerBackground);
        // Zalo uses 3dp; 2dp is a value the glass never sets, so a raised header would show.
        zaloHeaderElevation = ZaloUi.px(activity, 2);
        header.setElevation(zaloHeaderElevation);
        headerWrapper.addView(header, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120));
        root.addView(headerWrapper);
        composer = new ChatInputBar(activity);
        composerBackground = new ColorDrawable(0xFFF0F0F0);
        composer.setBackground(composerBackground);
        root.addView(composer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 140));
        root.addView(new FrameLayout(activity)); // the compose panel that holds the gallery picker
        activity.setContentView(root);
    }

    private void attachChat() {
        ChatScreenGlass.attachChat(root);
        ShadowLooper.idleMainLooper();
    }

    private void refreshAll() {
        ChatScreenGlass.refreshAll(activity);
        ShadowLooper.idleMainLooper();
    }

    private void turnGlassOff() {
        ZaxorPrefs.of(activity).edit().putBoolean(ZaxorPrefs.CHAT_SCREEN_GLASS, false).commit();
    }

    private static boolean hasGlassUnderlay(ViewGroup parent) {
        return parent.getChildCount() > 0 && parent.getChildAt(0) instanceof LiquidGlassView;
    }

    @Test
    public void composerIsNotRaisedWhenStyledWithADrawable() {
        buildChat(false);
        attachChat();

        assertTrue(composer.getBackground() instanceof ChatScreenGlass.LiquidGlassSurfaceDrawable);
        assertFalse(hasGlassUnderlay(composer));
        assertTrue(header.getBackground() instanceof ChatScreenGlass.LiquidGlassSurfaceDrawable);
        assertEquals(0f, composer.getElevation(), 0f);
        assertEquals(zaloHeaderElevation, header.getElevation(), 0f);
    }

    @Test
    public void composerIsNotRaisedWhenStyledWithALiveGlassLayer() {
        buildChat(true);
        attachChat();

        assertTrue(hasGlassUnderlay(composer));
        assertEquals(0f, composer.getElevation(), 0f);
        assertEquals(zaloHeaderElevation, header.getElevation(), 0f);
    }

    @Test
    public void refreshingTheGlassKeepsTheComposerUnraised() {
        buildChat(false);
        attachChat();
        Drawable attached = composer.getBackground();
        refreshAll();

        assertNotSame(attached, composer.getBackground());
        assertEquals(0f, composer.getElevation(), 0f);
        assertEquals(zaloHeaderElevation, header.getElevation(), 0f);
    }

    @Test
    public void turningTheGlassOffGivesZaloItsHeaderBack() {
        buildChat(false);
        attachChat();
        turnGlassOff();
        refreshAll();

        assertSame(headerBackground, header.getBackground());
        assertSame(composerBackground, composer.getBackground());
        assertEquals(zaloHeaderElevation, header.getElevation(), 0f);
        assertEquals(0f, composer.getElevation(), 0f);
    }

    @Test
    public void searchBarIsStillRaised() {
        root = new FrameLayout(activity);
        ZdsActionBar bar = new ZdsActionBar(activity);
        Drawable barBackground = new ColorDrawable(0xFFFFFFFF);
        bar.setBackground(barBackground);
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120));
        activity.setContentView(root);

        ChatScreenGlass.attachSearch(root);
        ShadowLooper.idleMainLooper();
        assertNotSame(barBackground, bar.getBackground());
        assertTrue(bar.getElevation() > 0f);

        // A refresh raises it again.
        bar.setElevation(0f);
        refreshAll();
        assertTrue(bar.getElevation() > 0f);

        turnGlassOff();
        refreshAll();
        assertSame(barBackground, bar.getBackground());
        assertEquals(0f, bar.getElevation(), 0f);
    }

    @Test
    public void chatHeaderResolversNeverInvokeLazyZdsActionBarGettersAndTintCompoundCallButtons() {
        ZdsActionBar bar = new ZdsActionBar(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);

        ImageView backBtn = new ImageView(activity);
        backBtn.setClickable(true);
        backBtn.setImageDrawable(new ColorDrawable(0xFFFFFFFF));

        LinearLayout titleContainer = new LinearLayout(activity);
        titleContainer.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(activity);
        titleView.setText("Contact Name");
        TextView subtitleView = new TextView(activity);
        subtitleView.setText("Truy cập 5 phút trước");
        titleContainer.addView(titleView);
        titleContainer.addView(subtitleView);

        ChatViewActionBarButton audioBtn = new ChatViewActionBarButton(activity);
        ColorDrawable audioIcon = new ColorDrawable(0xFFFFFFFF);
        audioIcon.setBounds(0, 0, 48, 48);
        audioBtn.setCompoundDrawables(audioIcon, null, null, null);

        ChatViewActionBarButton videoBtn = new ChatViewActionBarButton(activity);
        ColorDrawable videoIcon = new ColorDrawable(0xFFFFFFFF);
        videoIcon.setBounds(0, 0, 48, 48);
        videoBtn.setCompoundDrawables(videoIcon, null, null, null);

        bar.addView(backBtn);
        bar.addView(titleContainer);
        bar.addView(audioBtn);
        bar.addView(videoBtn);
        activity.setContentView(bar);

        bar.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(140, View.MeasureSpec.EXACTLY));
        bar.layout(0, 0, 1080, 140);
        backBtn.layout(16, 26, 104, 114);
        titleContainer.layout(140, 16, 620, 124);
        titleView.layout(0, 8, 480, 58);
        subtitleView.layout(0, 60, 380, 100);
        audioBtn.layout(840, 26, 936, 114);
        videoBtn.layout(948, 26, 1044, 114);

        assertSame(backBtn, ChatScreenGlass.findChatHeaderBackButton(bar));
        assertSame(titleView, ChatScreenGlass.findChatHeaderTitle(bar));
        assertSame(subtitleView, ChatScreenGlass.findChatHeaderSubtitle(bar));
        assertSame(videoBtn, ChatScreenGlass.findHeaderRightButton(bar));
        assertEquals(0, bar.trailingGetterCalls);

        assertTrue(ChatScreenGlass.tintChatIcon(audioBtn, 0xFF11161F));
        assertNotNull(audioBtn.getCompoundDrawables()[0]);
    }
}
