package io.github.djspiceroute.sceneandtype;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.PaintDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Scene & Type, "type only": Home is a list of app names in thin type on a darkened wallpaper. Up and Down choose,
 * OK opens. Up from the first name reaches a row at the top (the profile, Inputs, Wi-Fi, Settings, Wallpaper).
 * Right shows a small "Continue on" panel with what was last played in that app.
 *
 * One activity, plain views, no libraries. Every remote key is handled in {@link #dispatchKeyEvent} by a
 * four-state machine, so the D-pad can never be stranded.
 */
public final class MainActivity extends Activity {
    private static final int LIST = 0, TOP = 1, INPUTS = 2, PANEL = 3, PICKER = 4, MENU = 5, MUSIC = 6;
    /** How long OK is held before it opens an app's menu instead of the app. */
    private static final long HOLD_MS = 500;

    /** How long a wallpaper stays before the next one takes its place. */
    private static final int[] ROTATE_MINUTES = {60, 180, 360, 1440, 0};
    private static final String KEY_SET = "wallpaper_set";
    /** The first four of WALLPAPERS are drawn; the rest are photographs. */
    private static final int DRAWN = 4;
    private static final String KEY_ROTATE = "rotate_choice";

    /** How long a wallpaper stays, as chosen in Home settings; Long.MAX_VALUE for "only when I change it". */
    private long rotateMs() {
        int choice = Math.floorMod(Weather.prefs(this).getInt(KEY_ROTATE, 1), ROTATE_MINUTES.length);
        return ROTATE_MINUTES[choice] == 0 ? Long.MAX_VALUE : ROTATE_MINUTES[choice] * 60_000L;
    }

    private static final int GREY = 0xFFAEB4BF;
    private static final int DIM = 0xFF6F7580;

    private static final int[] WALLPAPERS = {
            R.drawable.wall_dawn, R.drawable.wall_blue_hour, R.drawable.wall_dusk, R.drawable.wall_moonlit,
            // Photographs, themes mixed; captions and credits in the same order in wallpaper_captions.
            R.drawable.photo_05, R.drawable.photo_14, R.drawable.photo_08, R.drawable.photo_01, R.drawable.photo_17, R.drawable.photo_11, R.drawable.photo_03, R.drawable.photo_19, R.drawable.photo_13, R.drawable.photo_06, R.drawable.photo_15, R.drawable.photo_09, R.drawable.photo_02, R.drawable.photo_18, R.drawable.photo_12, R.drawable.photo_07, R.drawable.photo_16, R.drawable.photo_10, R.drawable.photo_04, R.drawable.photo_20};

    /** A new profile's first apps, in this order where installed; every other TV app follows alphabetically. */
    private static final List<String> PINNED = Arrays.asList(
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.amazon.amazonvideo.livingroom",
            "com.spotify.tv.android",
            "com.crunchyroll.crunchyroid");

    /** The pictures in the everyday rotation, as places in WALLPAPERS: photos (the default), drawn, or both. */
    private int[] rotation() {
        int set = Math.floorMod(Weather.prefs(this).getInt(KEY_SET, 2), 3);
        int from = set == 0 ? DRAWN : 0, to = set == 1 ? DRAWN : WALLPAPERS.length;
        int[] places = new int[to - from];
        for (int i = 0; i < places.length; i++) places[i] = from + i;
        return places;
    }

    /** Photo credits page on show in the settings panel, -1 for the settings themselves. */
    private int creditsPage = -1;

    private static final String KEY_WALL_INDEX = "wall_index";
    private static final String KEY_WALL_SINCE = "wall_since";
    /** Prefix of this app's own record of when it last opened each app. No usage-stats permission involved. */
    private static final String KEY_OPENED = "opened_";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private float unit;
    private int state = LIST;
    private boolean resumed;

    private ImageView wallpaper;
    private Bitmap wallpaperBitmap;
    private int wallpaperShown = -1;

    private View strip;
    private TextView clock, date, day, month, lastOpened;
    private View cornerScrim, bottomFade;
    private TextView footHint;
    /** Barlow Condensed weights, bundled in assets/fonts. */
    private static final String LIGHT = "Light", REGULAR = "Regular", MEDIUM = "Medium", SEMIBOLD = "SemiBold";
    private ScrollView scroll;
    private LinearLayout list;
    private LinearLayout topRow;
    private View panel;
    private TextView panelTitle;

    private List<Profiles.Profile> profiles;
    private Profiles.Profile profile;
    private TextView greeting, panelLine, panelTime;
    private ImageView panelArt;
    private FrameLayout picker;
    private LinearLayout pickerRow;
    private int pickerIndex;

    /** The hold-OK menu for one app, and whether hidden apps are on show in the list. */
    private LinearLayout menu;
    private final List<Runnable> menuActions = new ArrayList<>();
    private int menuIndex;
    private App menuApp;
    private boolean showHidden;
    private boolean okDown, okHeld;
    /** Where Back from the menu panel returns to: the list for an app's menu, the top row for Scene & Type's settings. */
    private int menuReturn = LIST;
    private TextView weather;
    /** A festival look being tried out from Scene & Type's settings; forgotten when the home screen is left. */
    private Festivals.Look preview;
    private int previewIndex = -1;
    /** The key of the look on show, so a new day is noticed. */
    private String lookShown = "";
    private View wash;

    /** Every TV app installed (alphabetical), and the ones this profile shows, in its order. */
    private final List<App> all = new ArrayList<>();
    private final List<App> apps = new ArrayList<>();
    private String appsKey = "";
    private int appIndex;
    private final List<String[]> inputs = new ArrayList<>();
    private int inputIndex;
    private int topIndex;
    private long resumedAt;
    /** The row of the list that is drawn large, so a move restyles two rows and not all of them. */
    private int styledIndex = -1;

    private Typeface thin, light, regular;

    /** The settings panel: a title, and rows that scroll when there are more than fit. */
    private TextView menuTitle;
    private ScrollView menuScroll;
    private LinearLayout menuRows;
    private final List<View> menuViews = new ArrayList<>();
    private static final int PLAIN = 0, VALUE = 1, SWITCH_ON = 2, SWITCH_OFF = 3, OPENS = 4;
    /** Which group of Home settings is open, -1 for the four groups themselves. */
    private int optionsGroup = -1;
    private static final String KEY_NOTICES = "home_notices", KEY_MUSIC = "home_music";

    /** The music control, the notice line under the clock and the system update chip in the top bar. */
    private LinearLayout musicBox;
    private ImageView musicArt;
    private TextView musicSource, musicTitle, musicArtist, musicTime;
    private View musicFill;
    private final ImageView[] musicButtons = new ImageView[3];
    private int musicIndex = 1;
    private String musicArtKey = "";
    private TextView notice, chip;
    private long noticeSeen, noticeShownAt;

    private static final int G_PREVIOUS = 0, G_PLAY = 1, G_PAUSE = 2, G_NEXT = 3, G_SHIELD = 4, G_BELL = 5;

    /** The few small pictures this screen needs, drawn as shapes so no font or image has to carry them. */
    private static final class Glyph extends Drawable {
        private final int kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Glyph(int kind, int colour) {
            this.kind = kind;
            paint.setColor(colour);
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), h = b.height();
            canvas.save();
            canvas.translate(b.left, b.top);
            android.graphics.Path p = new android.graphics.Path();
            switch (kind) {
                case G_PLAY:
                    p.moveTo(.34f * w, .22f * h); p.lineTo(.80f * w, .5f * h); p.lineTo(.34f * w, .78f * h); p.close();
                    break;
                case G_PAUSE:
                    p.addRect(.28f * w, .24f * h, .44f * w, .76f * h, android.graphics.Path.Direction.CW);
                    p.addRect(.56f * w, .24f * h, .72f * w, .76f * h, android.graphics.Path.Direction.CW);
                    break;
                case G_NEXT:
                    p.moveTo(.24f * w, .26f * h); p.lineTo(.62f * w, .5f * h); p.lineTo(.24f * w, .74f * h); p.close();
                    p.addRect(.66f * w, .26f * h, .76f * w, .74f * h, android.graphics.Path.Direction.CW);
                    break;
                case G_PREVIOUS:
                    p.moveTo(.76f * w, .26f * h); p.lineTo(.38f * w, .5f * h); p.lineTo(.76f * w, .74f * h); p.close();
                    p.addRect(.24f * w, .26f * h, .34f * w, .74f * h, android.graphics.Path.Direction.CW);
                    break;
                case G_SHIELD:
                    p.moveTo(.5f * w, .06f * h); p.lineTo(.88f * w, .2f * h); p.lineTo(.88f * w, .5f * h);
                    p.quadTo(.86f * w, .8f * h, .5f * w, .96f * h); p.quadTo(.14f * w, .8f * h, .12f * w, .5f * h);
                    p.lineTo(.12f * w, .2f * h); p.close();
                    break;
                default:
                    p.moveTo(.14f * w, .74f * h); p.lineTo(.86f * w, .74f * h); p.lineTo(.72f * w, .58f * h);
                    p.lineTo(.72f * w, .4f * h); p.cubicTo(.72f * w, .08f * h, .28f * w, .08f * h, .28f * w, .4f * h);
                    p.lineTo(.28f * w, .58f * h); p.close();
                    p.addCircle(.5f * w, .86f * h, .08f * w, android.graphics.Path.Direction.CW);
            }
            canvas.drawPath(p, paint);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static final class App {
        String pkg;
        String label;
        int colour;
        Intent intent;
        /** Came with the TV (even if since updated): never offered for uninstalling. */
        boolean builtIn;
    }

    // ---------------------------------------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // Counted until the screen has stayed up a few seconds; see HomeKeyService's fallback.
        HomeKeyService.starting(this);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        // Every size below is written in pixels of a 1920x1080 screen and scaled by this.
        unit = Math.min(dm.widthPixels / 1920f, dm.heightPixels / 1080f);
        thin = getResources().getFont(R.font.outfit_thin);
        light = getResources().getFont(R.font.outfit_light);
        regular = getResources().getFont(R.font.outfit_regular);
        profiles = Profiles.shown(this, Profiles.load(this));
        profile = Profiles.active(this, profiles);
        setContentView(buildScreen());
        markTop();
    }

    /**
     * Test hook: {@code am start -n io.github.djspiceroute.sceneandtype/.MainActivity --ez next_wallpaper true} moves to the
     * next wallpaper at once, the same as OK on the word Wallpaper.
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra("next_wallpaper", false)) nextWallpaper(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        resumedAt = android.os.SystemClock.elapsedRealtime();
        tick.run();
        handler.postDelayed(() -> { if (resumed) HomeKeyService.started(this); }, 3000);
        scheduleWallpaper();
        loadApps();
        markTop();
        MediaWatchService.onChange = () -> handler.post(this::showLive);
        showLive();
    }

    @Override
    protected void onPause() {
        MediaWatchService.onChange = null;
        handler.removeCallbacks(musicTick);
        handler.removeCallbacks(hideNotice);
        notice.setVisibility(View.GONE);
        resumed = false;
        okDown = false;
        // Being left in the ordinary way is proof enough that this start worked.
        HomeKeyService.started(this);
        handler.removeCallbacks(tick);
        handler.removeCallbacks(rotate);
        super.onPause();
    }

    @Override
    protected void onStop() {
        // Coming back from an app or from Settings always lands on the app list.
        preview = null;
        previewIndex = -1;
        setState(LIST);
        super.onStop();
    }

    /** An app installed, removed or switched on or off while this screen is in front: read the list again. */
    private final android.content.BroadcastReceiver packages = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, Intent intent) {
            if (Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())
                    && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false) && intent.getData() != null) {
                forgetApp(intent.getData().getSchemeSpecificPart());
            }
            loadApps();
        }
    };

    private boolean packagesWatched;

    /** An uninstalled app leaves nothing behind: its place, its hidden mark and what it played, in every profile. */
    private void forgetApp(String pkg) {
        if (pkg == null) return;
        for (Profiles.Profile p : Profiles.load(this)) {
            android.content.SharedPreferences prefs = Profiles.prefs(this, p);
            if (prefs.getString(Profiles.KEY_ORDER, null) != null) {
                List<String> order = Profiles.order(this, p, PINNED);
                if (order.remove(pkg)) Profiles.setOrder(this, p, order);
            }
            for (String key : new String[] {Profiles.KEY_HIDDEN, Profiles.KEY_NO_RECENT}) {
                Set<String> set = Profiles.set(this, p, key);
                if (set.remove(pkg)) prefs.edit().putStringSet(key, set).apply();
            }
            Recents.forget(this, p, pkg);
        }
    }

    private static final int UNINSTALL = 8;
    private long uninstallStarted;
    private String uninstallPkg;

    /** Opens the TV's own "uninstall this app?" screen. The person answers there; nothing is removed from here. */
    private void askUninstall(App app) {
        uninstallPkg = app.pkg;
        uninstallStarted = android.os.SystemClock.elapsedRealtime();
        setState(LIST);
        try {
            startActivityForResult(new Intent(Intent.ACTION_UNINSTALL_PACKAGE, android.net.Uri.parse("package:" + app.pkg))
                    .putExtra(Intent.EXTRA_RETURN_RESULT, true), UNINSTALL);
        } catch (RuntimeException e) {
            android.util.Log.w("Home2", "uninstall screen failed: " + e.getClass().getSimpleName());
            Toast.makeText(this, R.string.no_uninstall_screen, Toast.LENGTH_LONG).show();
            openAppInfo(app.pkg);
        }
    }

    /** The TV's own details page for the app: storage, permissions, force stop, uninstall. */
    private void openAppInfo(String pkg) {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + pkg)));
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.no_app_info, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (packagesWatched) return;
        packagesWatched = true;
        android.content.IntentFilter filter = new android.content.IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        registerReceiver(packages, filter);
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(packages);
        } catch (IllegalArgumentException ignored) {
        }
        handler.removeCallbacksAndMessages(null);
        wallpaper.setImageDrawable(null);
        if (wallpaperBitmap != null) wallpaperBitmap.recycle();
        wallpaperBitmap = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------------------------------------------- screen

    private int u(float px) {
        return Math.round(px * unit);
    }

    /** The clock's condensed face; the screen's own font stands in if the file is not in the app. */
    private Typeface condensed(String weight) {
        try {
            return Typeface.createFromAsset(getAssets(), "fonts/BarlowCondensed-" + weight + ".ttf");
        } catch (RuntimeException missing) {
            return LIGHT.equals(weight) ? light : regular;
        }
    }

    /** Layout params that trim a one-line text's box to the given line height (a multiple of its size). */
    private LinearLayout.LayoutParams tight(TextView view, float size, float lineHeight) {
        Paint.FontMetrics metrics = view.getPaint().getFontMetrics();
        float spare = (metrics.descent - metrics.ascent) - u(size) * lineHeight;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = -Math.round(spare / 2);
        lp.bottomMargin = -Math.round(spare / 2);
        return lp;
    }

    private TextView text(Typeface face, float size, int colour) {
        TextView t = new TextView(this);
        t.setTypeface(face);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(size));
        t.setTextColor(colour);
        t.setIncludeFontPadding(false);
        return t;
    }

    private View buildScreen() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        wallpaper = new ImageView(this);
        wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(wallpaper, new FrameLayout.LayoutParams(-1, -1));
        // A faint colour over the picture on some festival days; clear otherwise.
        wash = new View(this);
        root.addView(wash, new FrameLayout.LayoutParams(-1, -1));

        // Dark where the names are, clearing to the right so the wallpaper shows: 82% black at the left edge,
        // 60% at two fifths of the width, 10% at the right edge. One static shader, drawn once per frame.
        View dark = new View(this);
        PaintDrawable shade = new PaintDrawable();
        shade.setShape(new RectShape());
        shade.setShaderFactory(new ShapeDrawable.ShaderFactory() {
            @Override
            public Shader resize(int width, int height) {
                return new LinearGradient(0, 0, width, 0,
                        new int[] {0xD1000000, 0x99000000, 0x1A000000}, new float[] {0f, 0.4f, 1f},
                        Shader.TileMode.CLAMP);
            }
        });
        dark.setBackground(shade);
        root.addView(dark, new FrameLayout.LayoutParams(-1, -1));
        // A soft fade behind the two small lines at the bottom: clear at 78% of the height, full from 90% down.
        // Its strength is set per picture in showWallpaper (see cornerOf).
        bottomFade = new View(this);
        PaintDrawable fade = new PaintDrawable();
        fade.setShape(new RectShape());
        fade.setShaderFactory(new ShapeDrawable.ShaderFactory() {
            @Override
            public Shader resize(int width, int height) {
                return new LinearGradient(0, 0, 0, height,
                        new int[] {0x00000000, 0x00000000, 0xD9000000, 0xD9000000}, new float[] {0f, 0.78f, 0.9f, 1f},
                        Shader.TileMode.CLAMP);
            }
        });
        bottomFade.setBackground(fade);
        bottomFade.setAlpha(0.55f / 0.85f);
        root.addView(bottomFade, new FrameLayout.LayoutParams(-1, -1));

        strip = new View(this);
        strip.setBackgroundColor(Color.WHITE);
        root.addView(strip, new FrameLayout.LayoutParams(u(10), -1, Gravity.START));

        // The names. A ScrollView only because it lets the column be taller than the screen; it is never
        // focusable and is moved by scrollTo so the chosen name always sits at the same height.
        scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(u(150));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        // Half a screen of room above and below, so the first and last names can reach the middle.
        list.setPadding(0, u(540), 0, u(540));
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> centre());
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams scrollLp = new FrameLayout.LayoutParams(u(1500), -1, Gravity.START);
        scrollLp.leftMargin = u(144);
        scrollLp.topMargin = u(130);
        scrollLp.bottomMargin = u(130);
        root.addView(scroll, scrollLp);

        topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        // The active profile's initial in a disc: the way to "Who is watching?".
        TextView avatar = text(regular, 26, Color.WHITE);
        avatar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(u(60), u(60));
        avatarLp.rightMargin = u(44);
        topRow.addView(avatar, avatarLp);
        for (int id : new int[] {R.string.inputs, R.string.wifi, R.string.settings, R.string.options}) {
            TextView word = text(regular, 30, DIM);
            word.setText(id);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = u(56);
            topRow.addView(word, lp);
        }
        // Shown only while the TV's system update has a notification up.
        chip = text(regular, 30, Color.WHITE);
        chip.setText(R.string.system_update);
        chip.setCompoundDrawablePadding(u(10));
        chip.setVisibility(View.GONE);
        topRow.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.TOP);
        topLp.leftMargin = u(144);
        topLp.topMargin = u(48);
        root.addView(topRow, topLp);

        // A soft dark patch behind the clock corner, shown only over a wallpaper too bright for white text there.
        cornerScrim = new View(this);
        GradientDrawable patch = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0x00000000, 0x8C000000});
        patch.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        patch.setColors(new int[] {0x8C000000, 0x00000000});
        patch.setGradientCenter(1f, 0f);
        patch.setGradientRadius(u(720));
        cornerScrim.setBackground(patch);
        cornerScrim.setVisibility(View.GONE);
        root.addView(cornerScrim, new FrameLayout.LayoutParams(u(760), u(460), Gravity.END | Gravity.TOP));

        // The clock corner. Sizes are the chosen mockup's 720p figures times 1.5.
        LinearLayout time = new LinearLayout(this);
        time.setOrientation(LinearLayout.VERTICAL);
        time.setGravity(Gravity.END);
        greeting = text(regular, 19.5f, 0xE0FFFFFF);
        greeting.setLetterSpacing(0.26f);
        greeting.setGravity(Gravity.END);
        greeting.setMaxLines(2);
        time.addView(greeting, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout clockRow = new LinearLayout(this);
        clockRow.setOrientation(LinearLayout.HORIZONTAL);
        clockRow.setGravity(Gravity.CENTER_VERTICAL);
        clock = text(condensed(MEDIUM), 150, Color.WHITE);
        clock.setSingleLine(true);
        clockRow.addView(clock, tight(clock, 150, 0.9f));
        View rule = new View(this);
        rule.setBackgroundColor(0x66FFFFFF);
        LinearLayout.LayoutParams ruleLp = new LinearLayout.LayoutParams(u(3), -1);
        ruleLp.leftMargin = u(21);
        ruleLp.rightMargin = u(21);
        clockRow.addView(rule, ruleLp);
        LinearLayout dayColumn = new LinearLayout(this);
        dayColumn.setOrientation(LinearLayout.VERTICAL);
        dayColumn.setGravity(Gravity.START);
        day = text(condensed(SEMIBOLD), 30, Color.WHITE);
        day.setLetterSpacing(0.16f);
        dayColumn.addView(day, tight(day, 30, 1f));
        date = text(condensed(LIGHT), 63, Color.WHITE);
        LinearLayout.LayoutParams dateLp = tight(date, 63, 1f);
        dateLp.topMargin += u(3);
        dateLp.bottomMargin += u(3);
        dayColumn.addView(date, dateLp);
        month = text(condensed(REGULAR), 30, Color.WHITE);
        month.setLetterSpacing(0.16f);
        dayColumn.addView(month, tight(month, 30, 1f));
        clockRow.addView(dayColumn);
        LinearLayout.LayoutParams clockRowLp = new LinearLayout.LayoutParams(-2, -2);
        clockRowLp.topMargin = u(18);
        time.addView(clockRow, clockRowLp);
        // Temperature and one word, shown only while Internet features are on.
        weather = text(condensed(REGULAR), 27, 0xE0FFFFFF);
        weather.setLetterSpacing(0.16f);
        weather.setSingleLine(true);
        weather.setVisibility(View.GONE);
        LinearLayout.LayoutParams weatherLp = new LinearLayout.LayoutParams(-2, -2);
        weatherLp.topMargin = u(14);
        time.addView(weather, weatherLp);
        // A notification that has just arrived: its title and app, for a few seconds. Never focusable.
        notice = text(regular, 22, Color.WHITE);
        notice.setSingleLine(true);
        notice.setEllipsize(TextUtils.TruncateAt.END);
        notice.setMaxWidth(u(520));
        GradientDrawable noticeBg = new GradientDrawable();
        noticeBg.setColor(0xD9141720);
        noticeBg.setCornerRadius(u(22));
        notice.setBackground(noticeBg);
        notice.setPadding(u(16), u(9), u(20), u(9));
        Glyph bell = new Glyph(G_BELL, Color.WHITE);
        bell.setBounds(0, 0, u(22), u(22));
        notice.setCompoundDrawables(bell, null, null, null);
        notice.setCompoundDrawablePadding(u(12));
        notice.setVisibility(View.GONE);
        LinearLayout.LayoutParams noticeLp = new LinearLayout.LayoutParams(-2, -2);
        noticeLp.topMargin = u(18);
        time.addView(notice, noticeLp);
        FrameLayout.LayoutParams timeLp = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
        timeLp.topMargin = u(66);
        timeLp.rightMargin = u(96);
        root.addView(time, timeLp);

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.END);
        // One weight step above the regular face, for both small lines at the bottom.
        Typeface strong = Typeface.create(regular, 600, false);
        lastOpened = text(strong, 26, Color.WHITE);
        lastOpened.setSingleLine(true);
        lastOpened.setGravity(Gravity.END);
        foot.addView(lastOpened, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = text(strong, 20, Color.WHITE);
        footHint = hint;
        hint.setText(R.string.hint);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(-2, -2);
        hintLp.topMargin = u(10);
        foot.addView(hint, hintLp);
        FrameLayout.LayoutParams footLp = new FrameLayout.LayoutParams(u(760), -2, Gravity.END | Gravity.BOTTOM);
        footLp.bottomMargin = u(56);
        footLp.rightMargin = u(96);
        root.addView(foot, footLp);

        musicBox = buildMusic();
        FrameLayout.LayoutParams musicLp = new FrameLayout.LayoutParams(u(630), -2, Gravity.END | Gravity.BOTTOM);
        // Above the two small lines at the bottom right, well below the clock corner.
        musicLp.rightMargin = u(96);
        musicLp.bottomMargin = u(176);
        root.addView(musicBox, musicLp);

        panel = buildPanel();
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(u(620), -2, Gravity.END | Gravity.CENTER_VERTICAL);
        // Sits a little below the middle, clear of the clock corner even when the greeting takes two lines.
        panelLp.topMargin = u(120);
        root.addView(panel, panelLp);

        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable menuBg = new GradientDrawable();
        menuBg.setColor(0xF0141720);
        float menuR = u(28);
        menuBg.setCornerRadii(new float[] {menuR, menuR, 0, 0, 0, 0, menuR, menuR});
        menu.setBackground(menuBg);
        menu.setPadding(u(28), u(40), u(28), u(36));
        menu.setVisibility(View.GONE);
        menuTitle = text(regular, 20, GREY);
        menuTitle.setLetterSpacing(0.3f);
        menuTitle.setSingleLine(true);
        menuTitle.setEllipsize(TextUtils.TruncateAt.END);
        menuTitle.setPadding(u(20), 0, u(20), u(18));
        menu.addView(menuTitle);
        menuScroll = new ScrollView(this);
        menuScroll.setFocusable(false);
        menuScroll.setVerticalScrollBarEnabled(false);
        menuScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        menuRows = new LinearLayout(this);
        menuRows.setOrientation(LinearLayout.VERTICAL);
        menuScroll.addView(menuRows, new FrameLayout.LayoutParams(-1, -2));
        menu.addView(menuScroll, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams menuLp = new FrameLayout.LayoutParams(u(760), -2, Gravity.END | Gravity.CENTER_VERTICAL);
        menuLp.topMargin = u(120);
        root.addView(menu, menuLp);

        picker = new FrameLayout(this);
        picker.setBackgroundColor(0xFF07080B);
        picker.setVisibility(View.GONE);
        LinearLayout pickerColumn = new LinearLayout(this);
        pickerColumn.setOrientation(LinearLayout.VERTICAL);
        pickerColumn.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView who = text(thin, 72, Color.WHITE);
        who.setText(R.string.who_is_watching);
        pickerColumn.addView(who);
        pickerRow = new LinearLayout(this);
        pickerRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-2, -2);
        rowLp.topMargin = u(70);
        pickerColumn.addView(pickerRow, rowLp);
        picker.addView(pickerColumn, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(picker, new FrameLayout.LayoutParams(-1, -1));
        return root;
    }

    private LinearLayout buildMusic() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6141720);
        bg.setCornerRadius(u(26));
        bg.setStroke(Math.max(1, u(1.5f)), 0x40FFFFFF);
        box.setBackground(bg);
        box.setPadding(u(24), u(24), u(24), u(22));
        box.setVisibility(View.GONE);
        musicArt = new ImageView(this);
        musicArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable artBg = new GradientDrawable();
        artBg.setColor(0x33FFFFFF);
        artBg.setCornerRadius(u(12));
        musicArt.setBackground(artBg);
        musicArt.setClipToOutline(true);
        box.addView(musicArt, new LinearLayout.LayoutParams(u(126), u(126)));
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        musicSource = text(regular, 17, Color.WHITE);
        musicSource.setLetterSpacing(0.2f);
        musicSource.setSingleLine(true);
        column.addView(musicSource);
        musicTitle = text(regular, 30, Color.WHITE);
        musicTitle.setSingleLine(true);
        musicTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
        titleLp.topMargin = u(4);
        column.addView(musicTitle, titleLp);
        musicArtist = text(light, 23, GREY);
        musicArtist.setSingleLine(true);
        musicArtist.setEllipsize(TextUtils.TruncateAt.END);
        column.addView(musicArtist, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout track = new FrameLayout(this);
        track.setBackgroundColor(0x33FFFFFF);
        musicFill = new View(this);
        track.addView(musicFill, new FrameLayout.LayoutParams(0, -1));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(-1, u(3));
        trackLp.topMargin = u(14);
        column.addView(track, trackLp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        musicTime = text(regular, 21, GREY);
        musicTime.setSingleLine(true);
        row.addView(musicTime, new LinearLayout.LayoutParams(0, -2, 1f));
        for (int i = 0; i < 3; i++) {
            ImageView button = new ImageView(this);
            button.setPadding(u(11), u(11), u(11), u(11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(u(50), u(50));
            lp.leftMargin = u(14);
            row.addView(button, lp);
            musicButtons[i] = button;
        }
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = u(10);
        column.addView(row, rowLp);
        LinearLayout.LayoutParams columnLp = new LinearLayout.LayoutParams(0, -2, 1f);
        columnLp.leftMargin = u(24);
        box.addView(column, columnLp);
        return box;
    }

    // ------------------------------------------------------------------------- music, notices, update chip

    private boolean musicOn() {
        return Weather.prefs(this).getBoolean(KEY_MUSIC, true);
    }

    private boolean noticesOn() {
        return Weather.prefs(this).getBoolean(KEY_NOTICES, true);
    }

    /** The wallpaper's own pale colour, as the day of the week wears it. */
    private int tint() {
        return day.getCurrentTextColor();
    }

    /** Everything the notification listener feeds: called when it says something changed, and on coming to the front. */
    private void showLive() {
        if (isDestroyed() || musicBox == null) return;
        showChip();
        showMusic();
        showNotice();
    }

    private final Runnable musicTick = this::showMusic;
    private boolean musicHidden, musicHiddenStopped;

    /** A hold of OK on the control: away until the music next starts. */
    private void dismissMusic() {
        android.media.session.MediaController c = musicSession();
        musicHidden = true;
        musicHiddenStopped = c == null
                || c.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PAUSED;
        setState(LIST);
    }

    /** The music app's session, when the control is switched on and there is something to control. */
    private android.media.session.MediaController musicSession() {
        android.media.session.MediaController c = musicOn() ? MediaWatchService.music : null;
        android.media.session.PlaybackState st = c == null ? null : c.getPlaybackState();
        int now = st == null ? android.media.session.PlaybackState.STATE_NONE : st.getState();
        boolean playing = now == android.media.session.PlaybackState.STATE_PLAYING
                || now == android.media.session.PlaybackState.STATE_BUFFERING;
        if (musicHidden) {
            // Put away with a hold of OK: it stays away until playing starts afresh.
            if (!playing) musicHiddenStopped = true;
            if (!playing || !musicHiddenStopped) return null;
            musicHidden = false;
        }
        if (st == null) return null;
        if (playing) return c;
        // Paused: kept for five minutes, then the control steps away.
        boolean recent = android.os.SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime() < 5 * 60_000L;
        return now == android.media.session.PlaybackState.STATE_PAUSED && recent ? c : null;
    }

    private void showMusic() {
        handler.removeCallbacks(musicTick);
        android.media.session.MediaController c = musicSession();
        boolean show = c != null && state != MENU && state != PANEL && state != PICKER;
        if (c == null && state == MUSIC) {
            state = LIST;
            markList();
        }
        musicBox.setVisibility(show ? View.VISIBLE : View.GONE);
        if (c == null) {
            // Nothing to control: let the album picture go.
            if (!musicArtKey.isEmpty() || musicArt.getDrawable() != null) {
                musicArt.setImageDrawable(null);
                musicArtKey = "";
            }
            return;
        }
        android.media.session.PlaybackState st = c.getPlaybackState();
        boolean playing = st.getState() != android.media.session.PlaybackState.STATE_PAUSED;
        android.media.MediaMetadata meta = c.getMetadata();
        CharSequence title = null, artist = null;
        long length = 0;
        if (meta != null) {
            title = meta.getText(android.media.MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            if (title == null || title.length() == 0) title = meta.getText(android.media.MediaMetadata.METADATA_KEY_TITLE);
            artist = meta.getText(android.media.MediaMetadata.METADATA_KEY_ARTIST);
            if (artist == null || artist.length() == 0) {
                artist = meta.getText(android.media.MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            }
            length = meta.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION);
        }
        String app = c.getPackageName();
        try {
            app = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app, 0)).toString();
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        int tint = tint();
        musicSource.setText((getString(playing ? R.string.now_playing : R.string.paused) + " \u00b7 " + app)
                .toUpperCase(Locale.getDefault()));
        musicSource.setTextColor(tint);
        musicTitle.setText(title != null && title.length() > 0 ? title : app);
        musicArtist.setText(artist != null ? artist : "");
        long at = st.getPosition();
        if (playing) {
            at += (long) ((android.os.SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        }
        if (length > 0) at = Math.min(at, length);
        at = Math.max(0, at);
        musicTime.setText(length > 0 ? clockOf(at) + " / " + clockOf(length) : clockOf(at));
        musicFill.setBackgroundColor(tint);
        ViewGroup.LayoutParams fillLp = musicFill.getLayoutParams();
        int full = ((View) musicFill.getParent()).getWidth();
        int wide = length > 0 ? (int) (full * at / length) : 0;
        if (fillLp.width != wide) {
            fillLp.width = wide;
            musicFill.setLayoutParams(fillLp);
        }
        String key = c.getPackageName() + "|" + title;
        if (!key.equals(musicArtKey)) {
            Bitmap art = null;
            if (meta != null) {
                art = meta.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART);
                if (art == null) art = meta.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (art == null) art = meta.getBitmap(android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            }
            Bitmap small = null;
            try {
                if (art != null && art.getWidth() > 0 && art.getHeight() > 0) {
                    int side = u(126) * 2;
                    small = art.getWidth() > side
                            ? Bitmap.createScaledBitmap(art, side, Math.max(1, art.getHeight() * side / art.getWidth()), true)
                            : art;
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {
            }
            musicArt.setImageBitmap(small);
            // A picture often arrives a moment after the title: keep asking until there is one.
            if (small != null) musicArtKey = key;
        }
        for (int i = 0; i < 3; i++) {
            boolean on = state == MUSIC && i == musicIndex;
            GradientDrawable round = new GradientDrawable();
            round.setShape(GradientDrawable.OVAL);
            round.setColor(on ? Color.WHITE : 0x26FFFFFF);
            musicButtons[i].setBackground(round);
            int kind = i == 0 ? G_PREVIOUS : i == 2 ? G_NEXT : playing ? G_PAUSE : G_PLAY;
            musicButtons[i].setImageDrawable(new Glyph(kind, on ? 0xFF10131A : Color.WHITE));
        }
        // The position moves on once a second while something plays and this screen is in front.
        if (resumed && show && playing) {
            handler.postDelayed(musicTick, 1000);
        } else if (resumed && !playing) {
            // Paused: look again when its five minutes are up, so the control steps away by itself.
            long left = 5 * 60_000L - (android.os.SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime());
            handler.postDelayed(musicTick, Math.max(500, left + 500));
        }
    }

    private static String clockOf(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** which: 0 previous, 1 play or pause, 2 next. */
    private void musicPress(int which) {
        android.media.session.MediaController c = musicSession();
        if (c == null) return;
        try {
            android.media.session.MediaController.TransportControls t = c.getTransportControls();
            if (which == 0) {
                t.skipToPrevious();
            } else if (which == 2) {
                t.skipToNext();
            } else if (c.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PAUSED) {
                t.play();
            } else {
                t.pause();
            }
        } catch (RuntimeException ignored) {
        }
    }

    private final Runnable hideNotice = () -> notice.animate().alpha(0f).setDuration(140)
            .withEndAction(() -> notice.setVisibility(View.GONE));

    /** One notice at a time, for ten seconds, and never more often than every thirty. */
    private void showNotice() {
        long at = MediaWatchService.noticeAt;
        if (at == 0 || at == noticeSeen) return;
        noticeSeen = at;
        long now = android.os.SystemClock.elapsedRealtime();
        if (!resumed || !noticesOn() || now - at > 5000) return;
        if (noticeShownAt != 0 && now - noticeShownAt < 30_000) return;
        noticeShownAt = now;
        notice.animate().cancel();
        notice.setText(MediaWatchService.noticeTitle + "  \u00b7  " + MediaWatchService.noticeApp);
        notice.setAlpha(1f);
        notice.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideNotice);
        handler.postDelayed(hideNotice, 10_000);
    }

    /** The last place in the top bar that can take focus. */
    private int topLast() {
        return chip.getVisibility() == View.VISIBLE ? topRow.getChildCount() - 1 : topRow.getChildCount() - 2;
    }

    private void showChip() {
        boolean waiting = MediaWatchService.updateWaiting;
        if ((chip.getVisibility() == View.VISIBLE) != waiting) {
            chip.setVisibility(waiting ? View.VISIBLE : View.GONE);
            // The words close up a little to make room for it beside the greeting.
            for (int i = 1; i < topRow.getChildCount() - 1; i++) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) topRow.getChildAt(i).getLayoutParams();
                lp.rightMargin = u(waiting ? 30 : 56);
                topRow.getChildAt(i).setLayoutParams(lp);
            }
            topIndex = Math.min(topIndex, topLast());
        }
        markTop();
    }

    /** OK on the chip: the update's own screen, as its notification would open it. Nothing is downloaded here. */
    private void openUpdate() {
        android.app.PendingIntent pending = MediaWatchService.updateIntent;
        try {
            if (pending != null) {
                pending.send();
                return;
            }
        } catch (android.app.PendingIntent.CanceledException | RuntimeException ignored) {
        }
        open(new Intent("android.settings.SYSTEM_UPDATE_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private View buildPanel() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0141720);
        float r = u(28);
        bg.setCornerRadii(new float[] {r, r, 0, 0, 0, 0, r, r});
        box.setBackground(bg);
        box.setPadding(u(48), u(44), u(48), u(52));
        box.setVisibility(View.GONE);
        panelTitle = text(light, 36, Color.WHITE);
        panelTitle.setSingleLine(true);
        panelTitle.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(panelTitle);
        panelArt = new ImageView(this);
        panelArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(u(320), u(180));
        artLp.topMargin = u(24);
        box.addView(panelArt, artLp);
        panelLine = text(regular, 28, GREY);
        panelLine.setMaxLines(2);
        panelLine.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = u(22);
        box.addView(panelLine, lp);
        panelTime = text(regular, 22, GREY);
        LinearLayout.LayoutParams timeLp = new LinearLayout.LayoutParams(-2, -2);
        timeLp.topMargin = u(8);
        box.addView(panelTime, timeLp);
        return box;
    }

    /** Fills the "Continue on" panel with what this profile last played in the app, where anything is known. */
    private void fillPanel(App app) {
        panelTitle.setText(getString(R.string.continue_on, app.label));
        Recents.Item found = null;
        for (Recents.Item item : Recents.list(this, profile)) {
            if (item.pkg.equals(app.pkg)) found = item;
        }
        java.io.File art = Recents.artFile(this, profile, app.pkg);
        Bitmap picture = found != null && art.exists() ? BitmapFactory.decodeFile(art.getPath()) : null;
        panelArt.setImageBitmap(picture);
        panelArt.setVisibility(picture != null ? View.VISIBLE : View.GONE);
        if (found == null) {
            panelLine.setText(R.string.recent_placeholder);
            panelLine.setTextColor(GREY);
            panelTime.setVisibility(View.GONE);
            return;
        }
        long now = System.currentTimeMillis();
        CharSequence ago = now - found.time < DateUtils.MINUTE_IN_MILLIS ? getString(R.string.just_now)
                : DateUtils.getRelativeTimeSpanString(found.time, now, DateUtils.MINUTE_IN_MILLIS);
        boolean titled = !found.title.isEmpty();
        panelLine.setText(titled ? found.title : getString(R.string.opened_ago, ago));
        panelLine.setTextColor(Color.WHITE);
        panelTime.setText(titled ? ago + " · " + getString(R.string.ok_opens) : getString(R.string.ok_opens));
        panelTime.setVisibility(View.VISIBLE);
    }

    private GradientDrawable disc(int fill, boolean ringed) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        if (ringed) g.setStroke(u(4), Color.WHITE);
        return g;
    }

    private App app(String pkg) {
        for (App app : all) {
            if (app.pkg.equals(pkg)) return app;
        }
        return null;
    }

    /** This profile's apps: the ones it has placed first, then the rest alphabetically, less the hidden ones. */
    private void arrange() {
        final List<String> order = Profiles.order(this, profile, PINNED);
        Set<String> hidden = Profiles.set(this, profile, Profiles.KEY_HIDDEN);
        List<App> list = new ArrayList<>();
        for (App app : all) {
            if (showHidden || !hidden.contains(app.pkg)) list.add(app);
        }
        // The sort is stable and `all` is alphabetical, so unplaced apps keep that order.
        list.sort((a, b) -> {
            int pa = order.indexOf(a.pkg), pb = order.indexOf(b.pkg);
            if (pa < 0 && pb < 0) return 0;
            if (pa < 0) return 1;
            if (pb < 0) return -1;
            return Integer.compare(pa, pb);
        });
        apps.clear();
        apps.addAll(list);
        if (!hidden.isEmpty()) {
            // A last row that is not an app: it brings this profile's hidden apps back into the list, or puts
            // them away again.
            App toggle = new App();
            toggle.label = getString(showHidden ? R.string.hide_hidden_apps : R.string.show_hidden_apps);
            toggle.colour = Color.WHITE;
            apps.add(toggle);
        } else {
            showHidden = false;
        }
        appIndex = Math.max(0, Math.min(appIndex, apps.size() - 1));
        if (state != INPUTS) fillList();
    }

    private void showGreeting() {
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        int id = hour >= 5 && hour < 12 ? R.string.good_morning : hour >= 12 && hour < 17 ? R.string.good_afternoon
                : hour >= 17 && hour < 22 ? R.string.good_evening : R.string.good_night;
        Festivals.Look festival = festival();
        // A name longer than this would not fit the corner even on a line of its own.
        // No name at all until a Google account is linked: the greeting then stands alone, without its comma.
        String shown = profile.named() ? profile.name : "";
        String name = shown.length() > 16 ? shown.substring(0, 15) + "\u2026" : shown;
        String first = (festival != null ? festival.greeting : getString(id)).toUpperCase(Locale.getDefault())
                + (name.isEmpty() ? "" : ",");
        String second = name.toUpperCase(Locale.getDefault());
        // The corner never grows past a quarter of the screen. A greeting too long for one line puts the name
        // on a second line; if a line is still too long the type steps down, to four fifths at the least.
        float cap = u(470), size = u(19.5f);
        android.text.TextPaint paint = greeting.getPaint();
        paint.setTextSize(size);
        String text = name.isEmpty() ? first : first + " " + second;
        if (!name.isEmpty() && paint.measureText(text) > cap) {
            text = first + "\n" + second;
            float widest = Math.max(paint.measureText(first), paint.measureText(second));
            if (widest > cap) size = Math.max(size * 0.8f, size * cap / widest);
        }
        greeting.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        float width = 0;
        for (String line : text.split("\n")) width = Math.max(width, paint.measureText(line));
        // The width is set outright: left to measure itself, letter-spaced text can come out a word short.
        ViewGroup.LayoutParams lp = greeting.getLayoutParams();
        int wanted = (int) Math.ceil(width) + u(12);
        if (lp.width != wanted) {
            lp.width = wanted;
            greeting.setLayoutParams(lp);
        }
        if (!text.contentEquals(greeting.getText())) greeting.setText(text);
    }

    /** The festival look in force: the one being previewed, else today's when festival looks are on. */
    private Festivals.Look festival() {
        if (preview != null) return preview;
        return Weather.festivals(this) ? Festivals.today(this) : null;
    }

    /** The weather line under the clock; a fetch starts here when one is due and Internet is on. */
    private void showWeather() {
        String line = Weather.line(this);
        // A festival's own small line ("DAY 3 · GREEN") shares the row.
        Festivals.Look festival = festival();
        if (festival != null && festival.note != null) line = line != null ? festival.note + "  \u00B7  " + line : festival.note;
        weather.setText(line != null ? line : "");
        weather.setVisibility(line != null ? View.VISIBLE : View.GONE);
        if (resumed) Weather.refresh(getApplicationContext(), () -> handler.post(() -> {
            if (!isDestroyed()) showWeather();
        }));
    }

    private void openPicker() {
        // Read again each time, so names pushed from a computer show without restarting the app.
        profiles = Profiles.shown(this, Profiles.load(this));
        profile = Profiles.active(this, profiles);
        pickerRow.removeAllViews();
        for (Profiles.Profile p : profiles) {
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView circle = text(light, 96, Color.WHITE);
            circle.setText(p.initial());
            circle.setGravity(Gravity.CENTER);
            column.addView(circle, new LinearLayout.LayoutParams(u(220), u(220)));
            TextView name = text(regular, 34, Color.WHITE);
            name.setSingleLine(true);
            name.setText(p.name);
            name.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(u(300), -2);
            nameLp.topMargin = u(26);
            column.addView(name, nameLp);
            int pinned = 0;
            for (String pkg : Profiles.order(this, p, PINNED)) {
                if (app(pkg) != null) pinned++;
            }
            TextView note = text(regular, 22, GREY);
            note.setText(getResources().getQuantityString(R.plurals.pinned_apps, pinned, pinned));
            note.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(u(300), -2);
            noteLp.topMargin = u(8);
            column.addView(note, noteLp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = u(30);
            lp.rightMargin = u(30);
            pickerRow.addView(column, lp);
        }
        pickerIndex = Math.max(0, profiles.indexOf(profile));
        markPicker();
        setState(PICKER);
    }

    private void markPicker() {
        for (int i = 0; i < pickerRow.getChildCount(); i++) {
            LinearLayout column = (LinearLayout) pickerRow.getChildAt(i);
            boolean on = i == pickerIndex;
            GradientDrawable d = disc(profiles.get(i).colour, on);
            column.getChildAt(0).setBackground(d);
            column.setAlpha(on ? 1f : 0.6f);
        }
    }

    private void switchTo(Profiles.Profile next) {
        profile = next;
        Profiles.setActive(this, next);
        appIndex = 0;
        showGreeting();
        scheduleWallpaper();
        arrange();
    }

    // ---------------------------------------------------------------------------------------------- clock

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            Date now = new Date();
            clock.setText(new SimpleDateFormat(DateFormat.is24HourFormat(MainActivity.this) ? "HH:mm" : "h:mm",
                    Locale.getDefault()).format(now));
            day.setText(new SimpleDateFormat("EEE", Locale.getDefault()).format(now).toUpperCase(Locale.getDefault()));
            date.setText(new SimpleDateFormat("d", Locale.getDefault()).format(now));
            month.setText(new SimpleDateFormat("MMM", Locale.getDefault()).format(now).toUpperCase(Locale.getDefault()));
            showGreeting();
            showFocusDetails();
            showWeather();
            // A festival day starts or ends at midnight: the minute's tick after it notices and redraws.
            Festivals.Look festival = festival();
            if (wallpaperShown != -1 && !lookShown.equals(festival != null ? festival.key : "")) scheduleWallpaper();
            handler.removeCallbacks(this);
            // Once a minute, just after the minute turns. Nothing runs between ticks.
            if (resumed) handler.postDelayed(this, 60_000 - now.getTime() % 60_000 + 40);
        }
    };

    // ------------------------------------------------------------------------------------------ wallpaper

    private final Runnable rotate = this::scheduleWallpaper;

    /** Shows the current wallpaper, moving to the next one first when the current one has had its three hours. */
    private void scheduleWallpaper() {
        SharedPreferences prefs = Profiles.prefs(this, profile);
        long now = System.currentTimeMillis();
        int[] rotation = rotation();
        int index = Math.floorMod(prefs.getInt(KEY_WALL_INDEX, Math.max(0, profiles.indexOf(profile))), rotation.length);
        long since = prefs.getLong(KEY_WALL_SINCE, 0);
        if (since == 0 || since > now) {
            // First run, or the TV's clock was set back.
            since = now;
            prefs.edit().putInt(KEY_WALL_INDEX, index).putLong(KEY_WALL_SINCE, since).apply();
        } else if (now - since >= rotateMs()) {
            index = (index + 1) % rotation.length;
            since = now;
            prefs.edit().putInt(KEY_WALL_INDEX, index).putLong(KEY_WALL_SINCE, since).apply();
        }
        Festivals.Look festival = festival();
        lookShown = festival != null ? festival.key : "";
        int picture = festival != null ? festival.wallpaper : WALLPAPERS[rotation[index]];
        if (festival != null && festival.key.equals(festivalPickKey) && now < festivalPickUntil) {
            // A picture of the festival chosen by hand: the day's greeting and colour stay as they are.
            int[] own = Festivals.pictures(festival);
            picture = own[Math.floorMod(festivalPick, own.length)];
        } else {
            festivalPickKey = null;
        }
        showWallpaper(picture, festival != null ? festival.tint : 0);
        // The same picture can serve several days with different colours, so these are set here as well.
        if (festival != null) day.setTextColor(festival.tint);
        wash.setBackgroundColor(festival != null ? festival.wash : 0);
        handler.removeCallbacks(rotate);
        long stay = rotateMs();
        if (resumed && stay != Long.MAX_VALUE) handler.postDelayed(rotate, stay - (now - since) + 500);
    }

    /** OK on the word Wallpaper: the next picture now, and three hours from now for the one after. */
    /** A festival picture chosen by hand: which one, for which day's look, and until when. */
    private int festivalPick;
    private String festivalPickKey;
    private long festivalPickUntil;

    private void nextWallpaper(boolean announce) {
        SharedPreferences prefs = Profiles.prefs(this, profile);
        Festivals.Look look = festival();
        if (look != null) {
            // On a festival: step through that festival's own pictures; the ordinary rotation is left where it is.
            int[] own = Festivals.pictures(look);
            if (own.length < 2) {
                if (announce) Toast.makeText(this, R.string.one_festival_picture, Toast.LENGTH_SHORT).show();
                return;
            }
            long now = System.currentTimeMillis();
            boolean held = look.key.equals(festivalPickKey) && now < festivalPickUntil;
            // Starts from the picture the day itself shows.
            int from = 0;
            for (int i = 0; i < own.length; i++) if (own[i] == look.wallpaper) from = i;
            festivalPick = ((held ? Math.floorMod(festivalPick, own.length) : from) + 1) % own.length;
            festivalPickKey = look.key;
            // It lasts until the next change the settings ask for, or midnight, whichever comes first.
            Calendar midnight = Calendar.getInstance();
            midnight.add(Calendar.DAY_OF_YEAR, 1);
            midnight.set(Calendar.HOUR_OF_DAY, 0);
            midnight.set(Calendar.MINUTE, 0);
            midnight.set(Calendar.SECOND, 0);
            long stay = rotateMs();
            festivalPickUntil = stay == Long.MAX_VALUE ? midnight.getTimeInMillis()
                    : Math.min(midnight.getTimeInMillis(), now + stay);
            prefs.edit().putLong(KEY_WALL_SINCE, now).apply();
            if (resumed) scheduleWallpaper();
            if (announce) {
                Toast.makeText(this, getString(R.string.festival_picture, look.name, festivalPick + 1, own.length),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        int[] rotation = rotation();
        int index = (Math.floorMod(prefs.getInt(KEY_WALL_INDEX, 0), rotation.length) + 1) % rotation.length;
        prefs.edit().putInt(KEY_WALL_INDEX, index).putLong(KEY_WALL_SINCE, System.currentTimeMillis()).apply();
        if (resumed) scheduleWallpaper();
        Festivals.Look festival = festival();
        if (announce) {
            Toast.makeText(this, festival != null ? festival.name
                    : getResources().getStringArray(R.array.wallpaper_captions)[rotation[index]], Toast.LENGTH_SHORT).show();
        }
    }

    /** id is the picture's drawable; festivalTint is the day's colour on a festival, 0 to take it from the picture. */
    private void showWallpaper(final int id, final int festivalTint) {
        if (id == wallpaperShown) return;
        wallpaperShown = id;
        final int index = id;
        final DisplayMetrics dm = getResources().getDisplayMetrics();
        new Thread(() -> {
            final Bitmap bitmap = decode(id, dm.widthPixels, dm.heightPixels);
            final int[] corner = cornerOf(id);
            if (festivalTint != 0) corner[0] = festivalTint;
            handler.post(() -> {
                if (bitmap == null) return;
                if (isDestroyed() || index != wallpaperShown) {
                    bitmap.recycle();
                    return;
                }
                Bitmap old = wallpaperBitmap;
                wallpaperBitmap = bitmap;
                wallpaper.setImageBitmap(bitmap);
                day.setTextColor(corner[0]);
                cornerScrim.setVisibility(corner[1] != 0 ? View.VISIBLE : View.GONE);
                bottomFade.setAlpha(corner[2] / 85f);
                lastOpened.setTextColor(corner[3]);
                // The hint is a paler step of the same tint: related to the line above, and never lower in contrast.
                footHint.setTextColor(Color.rgb((Color.red(corner[3]) + 255) / 2, (Color.green(corner[3]) + 255) / 2,
                        (Color.blue(corner[3]) + 255) / 2));
                if (old != null) old.recycle();
            });
        }, "wallpaper").start();
    }

    /**
     * A pale tint in the wallpaper's own hue, for the day of the week: a hint of colour, not a highlight.
     * White when the picture has no clear hue or the tint would not stand out. The second number is 1 when
     * the picture's top right corner is too bright for white text and wants the dark patch behind the clock.
     */
    private int[] cornerOf(int id) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        options.inSampleSize = 32;
        Bitmap small = BitmapFactory.decodeResource(getResources(), id, options);
        if (small == null) return new int[] {Color.WHITE, 1, 85, Color.WHITE};
        // Hue histogram weighted by how colourful and bright each pixel is.
        float[] weight = new float[36];
        float[] hsv = new float[3];
        long r = 0, g = 0, b = 0;
        int count = 0;
        int cornerLeft = small.getWidth() * 3 / 4, cornerBottom = small.getHeight() / 4;
        // Where the two small lines at the bottom right sit; its brighter pixels decide how strong the fade is.
        int footLeft = small.getWidth() * 55 / 100, footTop = small.getHeight() * 84 / 100;
        java.util.ArrayList<Double> footLight = new java.util.ArrayList<>();
        java.util.ArrayList<Double> cornerLight = new java.util.ArrayList<>();
        for (int y = 0; y < small.getHeight(); y += 2) {
            for (int x = 0; x < small.getWidth(); x += 2) {
                int c = small.getPixel(x, y);
                if (x >= footLeft && y >= footTop) {
                    footLight.add(luminance(Color.red(c), Color.green(c), Color.blue(c)));
                }
                if (x >= cornerLeft && y <= cornerBottom) {
                    cornerLight.add(luminance(Color.red(c), Color.green(c), Color.blue(c)));
                    r += Color.red(c);
                    g += Color.green(c);
                    b += Color.blue(c);
                    count++;
                }
                Color.colorToHSV(c, hsv);
                weight[Math.min(35, (int) (hsv[0] / 10))] += hsv[1] * hsv[2];
            }
        }
        int pixels = small.getWidth() * small.getHeight();
        small.recycle();
        int best = 0;
        float total = 0;
        for (int i = 0; i < 36; i++) {
            total += weight[i];
            if (weight[i] > weight[best]) best = i;
        }
        if (count == 0) return new int[] {Color.WHITE, 1, 85, Color.WHITE};
        // What the clock sits on: the corner's average colour under the last of the dark layer (about 12%).
        float under = 0.88f;
        double back = luminance((int) (r / count * under), (int) (g / count * under), (int) (b / count * under));
        // The patch also comes on when the corner's brighter pixels (90th percentile) would fall short, not only its average.
        java.util.Collections.sort(cornerLight);
        double cornerBright = cornerLight.get(Math.min(cornerLight.size() - 1, cornerLight.size() * 9 / 10)) * Math.pow(under, 2.2);
        boolean scrim = 1.05 / (back + 0.05) < 4.5 || 1.05 / (cornerBright + 0.05) < 4.5;
        // The patch is about 45% black where the text is.
        if (scrim) back = luminance((int) (r / count * under * 0.55f), (int) (g / count * under * 0.55f),
                (int) (b / count * under * 0.55f));
        int tint = Color.HSVToColor(new float[] {best * 10 + 5, 0.25f, 1f});
        double front = luminance(Color.red(tint), Color.green(tint), Color.blue(tint));
        boolean hue = total >= pixels / 4 * 0.04f;
        // Bottom lines: the 90th percentile of the picture there, under the side shade (about 12%) and the fade
        // (90% of its strength where the text is). The weakest fade that gives white text 4.5:1 is used.
        java.util.Collections.sort(footLight);
        double bright = footLight.isEmpty() ? 1 : footLight.get(Math.min(footLight.size() - 1, footLight.size() * 9 / 10));
        int strength = 85;
        double footBack = 0;
        for (int candidate : new int[] {55, 70, 85}) {
            // Darkening scales linear light, so the luminance scales by the same factor (gamma applied to the factor).
            double factor = Math.pow(0.88 * (1 - 0.9 * candidate / 100.0), 2.2);
            footBack = bright * factor;
            strength = candidate;
            if (1.05 / (footBack + 0.05) >= 4.5) break;
        }
        // A stronger step of the hue than the day's tint, so the paler hint line still reads as coloured.
        int deep = Color.HSVToColor(new float[] {best * 10 + 5, 0.45f, 1f});
        double deepFront = luminance(Color.red(deep), Color.green(deep), Color.blue(deep));
        int footTint = !hue ? Color.WHITE : (deepFront + 0.05) / (footBack + 0.05) >= 4.5 ? deep
                : (front + 0.05) / (footBack + 0.05) >= 4.5 ? tint : Color.WHITE;
        return new int[] {hue && (front + 0.05) / (back + 0.05) >= 4.5 ? tint : Color.WHITE, scrim ? 1 : 0, strength, footTint};
    }

    private static double luminance(int r, int g, int b) {
        double[] c = {r / 255.0, g / 255.0, b / 255.0};
        for (int i = 0; i < 3; i++) c[i] = c[i] <= 0.03928 ? c[i] / 12.92 : Math.pow((c[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
    }

    /** Decodes no larger than the screen, straight into graphics memory: one copy of the picture, not two. */
    private Bitmap decode(int id, int width, int height) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(getResources(), id, bounds);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        options.inSampleSize = 1;
        while (bounds.outWidth / (options.inSampleSize * 2) >= width
                && bounds.outHeight / (options.inSampleSize * 2) >= height) {
            options.inSampleSize *= 2;
        }
        options.inPreferredConfig = Bitmap.Config.HARDWARE;
        try {
            return BitmapFactory.decodeResource(getResources(), id, options);
        } catch (RuntimeException | OutOfMemoryError e) {
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            try {
                return BitmapFactory.decodeResource(getResources(), id, options);
            } catch (RuntimeException | OutOfMemoryError e2) {
                return null;
            }
        }
    }

    // ----------------------------------------------------------------------------------------------- apps

    /** Reads the TV apps off the main thread and rebuilds the list only when the set of apps changed. */
    private void loadApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
            List<ResolveInfo> found = pm.queryIntentActivities(query, 0);
            Set<String> seen = new HashSet<>();
            List<ResolveInfo> unique = new ArrayList<>();
            StringBuilder key = new StringBuilder();
            for (ResolveInfo ri : found) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                unique.add(ri);
                key.append(pkg).append(' ');
            }
            // Apps with no TV entry of their own (phone-style or sideloaded) come in by their ordinary entry.
            // Only ones somebody installed: the TV's built-in parts stay out of the list.
            Intent plain = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo ri : pm.queryIntentActivities(plain, 0)) {
                String pkg = ri.activityInfo.packageName;
                boolean builtIn = (ri.activityInfo.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                if (builtIn || pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
                unique.add(ri);
                key.append(pkg).append(' ');
            }
            if (key.toString().equals(appsKey)) return;
            final String newKey = key.toString();
            final List<App> loaded = new ArrayList<>();
            for (ResolveInfo ri : unique) {
                App app = new App();
                app.pkg = ri.activityInfo.packageName;
                app.builtIn = (ri.activityInfo.applicationInfo.flags & (android.content.pm.ApplicationInfo.FLAG_SYSTEM
                        | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                CharSequence label = ri.loadLabel(pm);
                app.label = label != null ? label.toString() : app.pkg;
                // The banner is read once for its colour and then let go: this screen never draws it.
                app.colour = dominantColour(loadBanner(pm, ri));
                Intent launch = pm.getLeanbackLaunchIntentForPackage(app.pkg);
                if (launch == null) {
                    // The very entry the query found, whichever kind it was.
                    launch = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(app.pkg, ri.activityInfo.name));
                }
                app.intent = launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                loaded.add(app);
            }
            loaded.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
            handler.post(() -> {
                if (isDestroyed()) return;
                appsKey = newKey;
                all.clear();
                all.addAll(loaded);
                arrange();
            });
        }, "apps").start();
    }

    private Drawable loadBanner(PackageManager pm, ResolveInfo ri) {
        int id = ri.activityInfo.banner;
        if (id == 0) id = ri.activityInfo.applicationInfo.banner;
        Drawable banner = null;
        if (id != 0) {
            try {
                Resources res = pm.getResourcesForApplication(ri.activityInfo.applicationInfo);
                // The lowest density is plenty: the picture is only sampled for its colour.
                banner = res.getDrawableForDensity(id, DisplayMetrics.DENSITY_MEDIUM, null);
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            }
        }
        if (banner == null) {
            try {
                banner = ri.activityInfo.loadBanner(pm);
            } catch (RuntimeException ignored) {
            }
        }
        if (banner == null) {
            try {
                banner = ri.loadIcon(pm);
            } catch (RuntimeException ignored) {
            }
        }
        return banner;
    }

    /**
     * The colour that stands out in a banner: the average of its pixels weighted by how colourful each is, so a
     * red wordmark on white comes out red, not pink. Lifted when too dark to read on black. White when the
     * picture has no colour to speak of, or cannot be drawn.
     */
    private static int dominantColour(Drawable drawable) {
        if (drawable == null) return Color.WHITE;
        try {
            int w = 32, h = 18;
            Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, w, h);
            drawable.draw(canvas);
            int[] pixels = new int[w * h];
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
            bitmap.recycle();
            float[] hsv = new float[3];
            double r = 0, g = 0, b = 0, total = 0;
            for (int p : pixels) {
                if (Color.alpha(p) < 128) continue;
                Color.colorToHSV(p, hsv);
                double weight = hsv[1] * hsv[1] * hsv[2];
                r += Color.red(p) * weight;
                g += Color.green(p) * weight;
                b += Color.blue(p) * weight;
                total += weight;
            }
            if (total < pixels.length * 0.004) return Color.WHITE;
            Color.colorToHSV(Color.rgb((int) (r / total), (int) (g / total), (int) (b / total)), hsv);
            if (hsv[1] < 0.18f) return Color.WHITE;
            hsv[2] = Math.max(hsv[2], 0.85f);
            hsv[1] = Math.min(hsv[1], 0.85f);
            return Color.HSVToColor(hsv);
        } catch (RuntimeException | OutOfMemoryError e) {
            return Color.WHITE;
        }
    }

    // ----------------------------------------------------------------------------------------------- list

    private int rowCount() {
        return state == INPUTS ? Math.max(1, inputs.size()) : apps.size();
    }

    private int rowIndex() {
        return state == INPUTS ? inputIndex : appIndex;
    }

    /** Rebuilds the column of names: the apps, or the TV's inputs while Inputs is open. */
    private void fillList() {
        list.removeAllViews();
        styledIndex = -1;
        List<String> names = new ArrayList<>();
        if (state == INPUTS) {
            for (String[] input : inputs) names.add(input[0]);
            if (names.isEmpty()) names.add(getString(R.string.no_inputs));
        } else {
            Set<String> hidden = Profiles.set(this, profile, Profiles.KEY_HIDDEN);
            for (App app : apps) {
                names.add(app.pkg != null && hidden.contains(app.pkg) ? getString(R.string.hidden_name, app.label)
                        : app.label);
            }
        }
        for (String name : names) {
            TextView row = text(light, 54, GREY);
            row.setText(name);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(0, u(9), 0, u(9));
            // A port with nothing connected stays in the list, stepped back.
            int at = list.getChildCount();
            if (state == INPUTS && at < inputs.size() && "0".equals(inputs.get(at)[2])) row.setAlpha(0.4f);
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        markList();
    }

    /** Draws the chosen name large and white. Only the row that lost focus and the one that gained it change. */
    private void markList() {
        int index = rowIndex();
        boolean lit = state == LIST || state == INPUTS || state == PANEL || state == MENU;
        if (styledIndex != index) {
            styleRow(styledIndex, false, lit);
            styledIndex = index;
        }
        styleRow(index, true, lit);
        showFocusDetails();
        centre();
    }

    private void styleRow(int index, boolean chosen, boolean lit) {
        if (index < 0 || index >= list.getChildCount()) return;
        TextView row = (TextView) list.getChildAt(index);
        row.setTypeface(chosen ? thin : light);
        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(chosen ? 151 : 54));
        // While the top row has focus the chosen name stays large but steps back to grey.
        row.setTextColor(chosen && lit ? Color.WHITE : GREY);
        row.setLetterSpacing(chosen ? -0.02f : 0f);
    }

    /** Keeps the chosen name at the middle of the screen, whatever its place in the column. */
    private void centre() {
        int index = rowIndex();
        if (index < 0 || index >= list.getChildCount() || scroll.getHeight() == 0) return;
        View row = list.getChildAt(index);
        scroll.scrollTo(0, row.getTop() + row.getHeight() / 2 - scroll.getHeight() / 2);
    }

    /** The left strip's colour and the "Last opened" line follow the chosen app. */
    private void showFocusDetails() {
        if (strip == null) return;
        App app = state != INPUTS && appIndex < apps.size() ? apps.get(appIndex) : null;
        int colour = app != null ? app.colour : Color.WHITE;
        strip.setBackgroundColor(colour);
        long opened = app != null && app.pkg != null ? Profiles.prefs(this, profile).getLong(KEY_OPENED + app.pkg, 0) : 0;
        long now = System.currentTimeMillis();
        if (opened <= 0 || opened > now) {
            lastOpened.setVisibility(View.INVISIBLE);
            return;
        }
        CharSequence ago = now - opened < DateUtils.MINUTE_IN_MILLIS ? getString(R.string.just_now)
                : DateUtils.getRelativeTimeSpanString(opened, now, DateUtils.MINUTE_IN_MILLIS);
        lastOpened.setText(getString(R.string.last_opened, ago.toString().toLowerCase(Locale.getDefault())));
        // Its colour follows the wallpaper (set in showWallpaper), not the app.
        lastOpened.setVisibility(View.VISIBLE);
    }

    private void markTop() {
        for (int i = 0; i < topRow.getChildCount(); i++) {
            TextView word = (TextView) topRow.getChildAt(i);
            boolean on = state == TOP && i == topIndex;
            if (word == chip) {
                int colour = on ? Color.WHITE : tint();
                Glyph shield = new Glyph(G_SHIELD, colour);
                shield.setBounds(0, 0, u(26), u(26));
                chip.setCompoundDrawables(shield, null, null, null);
                chip.setTextColor(colour);
                chip.setPaintFlags(on ? chip.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG
                        : chip.getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG);
                continue;
            }
            if (i == 0) {
                // No initial until a Google account is linked: a plain grey disc that leads to the Accounts rows.
                word.setText(profile.named() ? profile.initial() : "+");
                word.setBackground(disc(profile.named() ? profile.colour : 0xFF5A606B, on));
                word.setAlpha(state == TOP ? 1f : 0.6f);
                continue;
            }
            if (i == 2) {
                String name = Weather.wifiName(this);
                word.setText(name != null ? getString(R.string.wifi_named, name) : getString(R.string.wifi));
            }
            word.setTextColor(on ? Color.WHITE : state == TOP ? GREY : DIM);
            word.setPaintFlags(on ? word.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG
                    : word.getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG);
        }
    }

    private boolean open(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private void openApp(App app) {
        if (app.pkg == null) {
            showHidden = !showHidden;
            arrange();
            // Stay on the last row, which is this one again.
            appIndex = apps.size() - 1;
            markList();
            return;
        }
        if (open(app.intent)) {
            Profiles.prefs(this, profile).edit().putLong(KEY_OPENED + app.pkg, System.currentTimeMillis()).apply();
            Recents.record(this, app.pkg, null, null);
        }
    }

    // --------------------------------------------------------------------------------------------- inputs

    /** Opens the TV's own inputs (HDMI ports, AV) in place of the apps. */
    private void showInputs() {
        readInputs();
        inputIndex = 0;
        setState(INPUTS);
        watchInputs(true);
    }

    /**
     * Reads the ports from TvInputManager: {name, id, "1" when something is connected}. A device that gives its
     * name over HDMI (a child of its port) is shown with the port, "Apple TV \u00b7 HDMI 1"; the port itself is
     * what gets opened.
     */
    private void readInputs() {
        inputs.clear();
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim == null) return;
        try {
            List<TvInputInfo> all = tim.getTvInputList();
            final List<String> ports = new ArrayList<>();
            for (TvInputInfo info : all) {
                if (!info.isPassthroughInput() || info.getParentId() != null || info.isHidden(this)) continue;
                CharSequence custom = info.loadCustomLabel(this);
                CharSequence label = custom != null && custom.length() > 0 ? custom : info.loadLabel(this);
                String port = label != null ? label.toString() : info.getId();
                String name = port;
                // The TV's own custom label wins; otherwise the device's name goes in front of the port.
                if (custom == null || custom.length() == 0) {
                    for (TvInputInfo child : all) {
                        if (!info.getId().equals(child.getParentId()) || child.isHidden(this)) continue;
                        CharSequence device = child.loadLabel(this);
                        if (device != null && device.length() > 0 && !device.toString().equalsIgnoreCase(port)) {
                            name = device + " \u00b7 " + port;
                            break;
                        }
                    }
                }
                boolean connected = true;
                try {
                    connected = tim.getInputState(info.getId()) != TvInputManager.INPUT_STATE_DISCONNECTED;
                } catch (RuntimeException ignored) {
                }
                ports.add(port);
                inputs.add(new String[] {name, info.getId(), connected ? "1" : "0", port});
            }
        } catch (RuntimeException ignored) {
        }
        // In port order, whatever the devices are called.
        inputs.sort((x, y) -> x[3].compareToIgnoreCase(y[3]));
    }

    private boolean inputsWatched;
    private final TvInputManager.TvInputCallback inputWatcher = new TvInputManager.TvInputCallback() {
        @Override public void onInputStateChanged(String inputId, int state) { inputsChanged(); }
        @Override public void onInputAdded(String inputId) { inputsChanged(); }
        @Override public void onInputRemoved(String inputId) { inputsChanged(); }
        @Override public void onInputUpdated(String inputId) { inputsChanged(); }
        @Override public void onTvInputInfoUpdated(TvInputInfo info) { inputsChanged(); }
    };

    /** A device plugged in, unplugged, woken or renamed while the inputs are on show. */
    private void inputsChanged() {
        if (state != INPUTS) return;
        String chosen = inputIndex < inputs.size() ? inputs.get(inputIndex)[1] : null;
        readInputs();
        for (int i = 0; i < inputs.size(); i++) if (inputs.get(i)[1].equals(chosen)) inputIndex = i;
        inputIndex = Math.max(0, Math.min(inputIndex, inputs.size() - 1));
        fillList();
    }

    private void watchInputs(boolean on) {
        TvInputManager tim = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tim == null || on == inputsWatched) return;
        try {
            if (on) tim.registerCallback(inputWatcher, handler);
            else tim.unregisterCallback(inputWatcher);
            inputsWatched = on;
        } catch (RuntimeException ignored) {
        }
    }

    /** The standard way to switch input: view the port's channel URI, which the TV's own player answers. */
    private void openInput(String inputId) {
        Uri uri = TvContract.buildChannelUriForPassthroughInput(inputId);
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "vnd.android.cursor.item/channel")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // Aim at the TV's built-in player where several apps claim the URI, so no chooser appears.
        try {
            List<ResolveInfo> handlers = getPackageManager().queryIntentActivities(view, 0);
            if (handlers.size() > 1) {
                for (ResolveInfo ri : handlers) {
                    if ((ri.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                        view.setComponent(new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name));
                        break;
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
        open(view);
    }

    // ----------------------------------------------------------------------------------------------- state

    // ------------------------------------------------------------------------------------------------ menu

    /** Scene & Type's own settings, in the same panel as an app's menu. Nothing here is on until it is switched on. */
    private void openOptions() {
        creditsPage = -1;
        optionsGroup = -1;
        unlinkArmed = false;
        menuReturn = TOP;
        menuIndex = 0;
        fillOptions();
        setState(MENU);
    }

    /** Free storage on the TV, read when the settings open. */
    private String freeStorage() {
        try {
            android.os.StatFs fs = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            return getString(R.string.gb_free, fs.getAvailableBytes() / 1073741824.0);
        } catch (RuntimeException e) {
            return "";
        }
    }

    private String freeMemory() {
        try {
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
            return getString(R.string.gb_of, mi.availMem / 1073741824.0, mi.totalMem / 1073741824.0);
        } catch (RuntimeException e) {
            return "";
        }
    }

    private void beginMenu(String title) {
        menuRows.removeAllViews();
        menuActions.clear();
        menuViews.clear();
        menuTitle.setText(title.toUpperCase(Locale.getDefault()));
    }

    private void fillCredits() {
        String[] credits = getResources().getStringArray(R.array.photo_credits);
        final int perPage = 9, pages = (credits.length + perPage - 1) / perPage;
        beginMenu(getString(R.string.credits_title, creditsPage + 1, pages));
        addRow(getString(R.string.credits_next), null, null, OPENS, () -> {
            creditsPage = creditsPage + 1 < pages ? creditsPage + 1 : -1;
            menuIndex = creditsPage < 0 ? 5 : 0;
            fillOptions();
        });
        for (int i = creditsPage * perPage; i < Math.min(credits.length, (creditsPage + 1) * perPage); i++) {
            TextView line = text(light, 22, GREY);
            line.setText(credits[i]);
            line.setSingleLine(true);
            line.setEllipsize(TextUtils.TruncateAt.END);
            line.setPadding(u(20), u(7), u(20), u(7));
            menuRows.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        menuIndex = 0;
        markMenu();
    }

    private String onOff(boolean on) {
        return getString(on ? R.string.on : R.string.off);
    }

    /** Home settings: four groups, and inside each its rows. Back climbs one level. */
    private void fillOptions() {
        if (creditsPage >= 0) {
            fillCredits();
            return;
        }
        final String home = getString(R.string.options_title);
        final boolean internet = Weather.internet(this), location = Weather.location(this);
        final double[] position = Weather.position(this);
        String near = position != null ? Weather.nearest(position) : null;
        String place = position == null ? Weather.PLACES[Weather.place(this)]
                : near != null ? getString(R.string.place_auto, near) : getString(R.string.tv_position);
        final boolean festivals = Weather.festivals(this);
        final int set = Math.floorMod(Weather.prefs(this).getInt(KEY_SET, 2), 3);
        final int choice = Math.floorMod(Weather.prefs(this).getInt(KEY_ROTATE, 1), ROTATE_MINUTES.length);
        final String setName = getResources().getStringArray(R.array.set_names)[set];
        final String rotateName = getResources().getStringArray(R.array.rotate_names)[choice];
        final boolean twice = HomeKeyService.doublePress(this);
        final String[] groups = getResources().getStringArray(R.array.option_groups);
        if (optionsGroup < 0) {
            beginMenu(home);
            String[] summaries = {
                    setName + " \u00b7 " + rotateName + " \u00b7 " + getString(R.string.sum_festivals, onOff(festivals)),
                    onOff(internet) + " \u00b7 " + (position == null ? place : near != null ? near : place),
                    (profile.named() ? profile.name : getString(R.string.sum_no_name)) + " \u00b7 "
                            + getString(profile.account != null ? R.string.sum_linked : R.string.sum_not_linked),
                    getString(R.string.sum_double, onOff(twice)) + " \u00b7 " + freeStorage()};
            for (int g = 0; g < groups.length; g++) {
                final int group = g;
                addRow(groups[g], summaries[g], null, OPENS, () -> {
                    optionsGroup = group;
                    menuIndex = 0;
                    fillOptions();
                });
            }
        } else {
            beginMenu(home + " \u203a " + groups[optionsGroup]);
        }
        if (optionsGroup == 0) {
            // Stays open, so it can be pressed again until the right picture comes up.
            addRow(getString(R.string.row_next_wallpaper), null, null, PLAIN, () -> {
                nextWallpaper(true);
                fillOptions();
            });
            addRow(getString(R.string.row_set), null, setName, VALUE, () -> {
                Weather.prefs(this).edit().putInt(KEY_SET, (set + 1) % 3).apply();
                // A different list of pictures: start it from its first one.
                Profiles.prefs(this, profile).edit().putInt(KEY_WALL_INDEX, 0).putLong(KEY_WALL_SINCE, System.currentTimeMillis()).apply();
                applyOptions();
            });
            addRow(getString(R.string.row_rotate), null, rotateName, VALUE, () -> {
                Weather.prefs(this).edit().putInt(KEY_ROTATE, (choice + 1) % ROTATE_MINUTES.length).apply();
                applyOptions();
            });
            addRow(getString(R.string.row_festivals), null, null, festivals ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.setFestivals(this, !festivals);
                applyOptions();
            });
            addRow(getString(R.string.row_preview), null, preview != null ? preview.name : getString(R.string.off), VALUE, () -> {
                List<Festivals.Look> looks = Festivals.previews(this);
                previewIndex = previewIndex + 1 < looks.size() ? previewIndex + 1 : -1;
                preview = previewIndex >= 0 ? looks.get(previewIndex) : null;
                applyOptions();
            });
            addRow(getString(R.string.opt_credits), null, null, OPENS, () -> {
                creditsPage = 0;
                fillOptions();
            });
        } else if (optionsGroup == 1) {
            addRow(getString(R.string.row_internet), null, null, internet ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.setInternet(this, !internet);
                applyOptions();
            });
            addRow(getString(R.string.row_location), null, null, location ? SWITCH_ON : SWITCH_OFF, () -> {
                if (location) {
                    Weather.setLocation(this, false);
                    applyOptions();
                } else if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    Weather.setLocation(this, true);
                    applyOptions();
                } else {
                    // The system's own dialog; the answer arrives in onRequestPermissionsResult.
                    requestPermissions(new String[] {android.Manifest.permission.ACCESS_FINE_LOCATION,
                            android.Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                }
            });
            addRow(getString(R.string.row_place), null, place, VALUE, () -> {
                // With Location on the place follows the TV; the list is for when it is off.
                if (position == null) Weather.setPlace(this, Weather.place(this) + 1);
                applyOptions();
            });
        } else if (optionsGroup == 2) {
            addRow(getString(R.string.row_name), null, profile.named() ? profile.name : getString(R.string.profile_name_none),
                    VALUE, () -> askName(profile));
            addRow(getString(R.string.account_link), null, null, OPENS, () -> {
                // The system's own list; the choice is made there by the person holding the remote, never here.
                unlinkArmed = false;
                openAccountList(0);
            });
            if (profile.account != null) {
                addRow(getString(unlinkArmed ? R.string.account_unlink_sure : R.string.account_unlink, profile.name),
                        null, null, PLAIN, () -> {
                    if (!unlinkArmed) {
                        unlinkArmed = true;
                        fillOptions();
                        return;
                    }
                    unlinkArmed = false;
                    Profiles.unlink(this, profiles, profile);
                    if (!profiles.contains(profile)) switchTo(profiles.get(0));
                    applyOptions();
                });
            }
        } else if (optionsGroup == 3) {
            addRow(getString(R.string.row_double), getString(R.string.row_double_note), null,
                    twice ? SWITCH_ON : SWITCH_OFF, () -> {
                HomeKeyService.setDoublePress(this, !twice);
                fillOptions();
            });
            final boolean notices = noticesOn(), music = musicOn();
            addRow(getString(R.string.row_notices), null, null, notices ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.prefs(this).edit().putBoolean(KEY_NOTICES, !notices).apply();
                fillOptions();
            });
            addRow(getString(R.string.row_music), null, null, music ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.prefs(this).edit().putBoolean(KEY_MUSIC, !music).apply();
                fillOptions();
            });
            addRow(getString(R.string.row_space), getString(R.string.row_space_note, freeMemory()), freeStorage(), OPENS,
                    () -> open(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        }
        menuIndex = Math.max(0, Math.min(menuIndex, menuActions.size() - 1));
        markMenu();
    }

    /** Redraws everything a setting can change. */
    private void applyOptions() {
        fillOptions();
        markTop();
        showGreeting();
        showWeather();
        if (resumed) scheduleWallpaper();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        boolean granted = false;
        for (int result : results) granted |= result == android.content.pm.PackageManager.PERMISSION_GRANTED;
        Weather.setLocation(this, granted);
        if (!granted) Toast.makeText(this, R.string.location_denied, Toast.LENGTH_SHORT).show();
        if (state == MENU && menuReturn == TOP) applyOptions();
    }

    private static final int PICK_ACCOUNT = 7;
    /** Where the Accounts rows start in Home settings, and whether Unlink has been pressed once. */
    private int accountsRow;
    private boolean unlinkArmed;

    private int linkedCount() {
        int n = 0;
        for (Profiles.Profile p : profiles) if (p.account != null) n++;
        return n;
    }

    private int pickerStep;
    private long pickerStarted;

    /**
     * Opens a list of the TV's Google accounts for the person holding the remote to choose from. Step 0 asks Google
     * Play services by its own action, always showing the list; step 1 is Android's standard chooser. A list that
     * shuts by itself at once (seen on this TV) moves on to the next step, and after the last a message says so.
     */
    private void openAccountList(int step) {
        pickerStep = step;
        pickerStarted = android.os.SystemClock.elapsedRealtime();
        try {
            Intent intent;
            if (step == 0) {
                intent = new Intent("com.google.android.gms.common.account.CHOOSE_ACCOUNT")
                        .setPackage("com.google.android.gms")
                        .putExtra("allowableAccountTypes", new String[] {"com.google"})
                        .putExtra("alwaysPromptForAccount", true);
                if (intent.resolveActivity(getPackageManager()) == null) {
                    openAccountList(1);
                    return;
                }
            } else {
                intent = android.accounts.AccountManager.newChooseAccountIntent(null, null,
                        new String[] {"com.google"}, null, null, null, null);
            }
            android.util.Log.i("Home2", "account list: step " + step);
            startActivityForResult(intent, PICK_ACCOUNT);
        } catch (RuntimeException e) {
            android.util.Log.w("Home2", "account list: step " + step + " failed: " + e.getClass().getSimpleName());
            if (step == 0) openAccountList(1);
            else Toast.makeText(this, R.string.profile_no_chooser, Toast.LENGTH_LONG).show();
        }
    }

    /** A small box with the TV's own keyboard. An empty name takes the name off the home screen again. */
    private void askName(final Profiles.Profile target) {
        final android.widget.EditText field = new android.widget.EditText(this);
        field.setText(target.named() ? target.name : "");
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(18)});
        field.setSelection(field.getText().length());
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.profile_name_title)
                .setView(field)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String name = field.getText().toString().trim();
                    target.typed = !name.isEmpty();
                    if (!name.isEmpty()) target.name = name;
                    else if (target.account != null) target.name = Profiles.nameFrom(target.account);
                    Profiles.save(this, profiles);
                    if (state == MENU && menuReturn == TOP) fillOptions();
                    showGreeting();
                    markTop();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == UNINSTALL) {
            long open = android.os.SystemClock.elapsedRealtime() - uninstallStarted;
            boolean there = true;
            try {
                getPackageManager().getApplicationInfo(uninstallPkg, 0);
            } catch (PackageManager.NameNotFoundException e) {
                there = false;
            }
            android.util.Log.i("Home2", "uninstall screen closed after " + open + " ms, app still there: " + there);
            if (there && open < 1500) {
                // Shut by itself before anyone could have answered.
                Toast.makeText(this, R.string.no_uninstall_screen, Toast.LENGTH_LONG).show();
                openAppInfo(uninstallPkg);
            }
            loadApps();
            return;
        }
        if (requestCode != PICK_ACCOUNT) return;
        String account = resultCode == RESULT_OK && data != null
                ? data.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME) : null;
        if (account == null || account.isEmpty()) {
            long open = android.os.SystemClock.elapsedRealtime() - pickerStarted;
            android.util.Log.i("Home2", "account list: step " + pickerStep + " gave nothing after " + open + " ms");
            // Shut by itself before anyone could have pressed a key: not a decision by the person.
            if (open < 1500) {
                if (pickerStep == 0) openAccountList(1);
                else Toast.makeText(this, R.string.profile_no_chooser, Toast.LENGTH_LONG).show();
            }
            return;
        }
        Profiles.Profile linked = Profiles.link(this, profiles, profile, account);
        if (linked == null) {
            Toast.makeText(this, R.string.profile_full, Toast.LENGTH_LONG).show();
            return;
        }
        if (linked != profile) switchTo(linked);
        // The name made from the address is only a first guess: ask for the real one, once.
        askName(linked);
        if (state == MENU && menuReturn == TOP) fillOptions();
        showGreeting();
        markTop();
    }

    private void openMenu(App app) {
        menuApp = app;
        menuReturn = LIST;
        menuIndex = 0;
        fillMenu();
        setState(MENU);
    }

    private void fillMenu() {
        final App app = menuApp;
        beginMenu(app.label);

        addMenu(getString(R.string.move_up), () -> move(app, -1));
        addMenu(getString(R.string.move_down), () -> move(app, +1));
        boolean isHidden = Profiles.set(this, profile, Profiles.KEY_HIDDEN).contains(app.pkg);
        addMenu(getString(isHidden ? R.string.show_for_profile : R.string.hide_for_profile), () -> {
            Profiles.toggle(this, profile, Profiles.KEY_HIDDEN, app.pkg);
            arrange();
            setState(LIST);
        });
        if (!profile.guest) {
            boolean off = Profiles.set(this, profile, Profiles.KEY_NO_RECENT).contains(app.pkg);
            addMenu(getString(R.string.in_recently_played, getString(off ? R.string.off : R.string.on)), () -> {
                // Switching an app off also drops what it already left behind.
                if (Profiles.toggle(this, profile, Profiles.KEY_NO_RECENT, app.pkg)) Recents.forget(this, profile, app.pkg);
                fillMenu();
            });
            addMenu(getString(R.string.clear_recently_played), () -> {
                Recents.clear(this, profile);
                setState(LIST);
            });
        }
        addMenu(getString(R.string.app_info), () -> {
            setState(LIST);
            openAppInfo(app.pkg);
        });
        if (!app.builtIn && !"com.gathin.tvhome".equals(app.pkg) && !getPackageName().equals(app.pkg)) {
            addMenu(getString(R.string.uninstall), () -> askUninstall(app));
        }
        menuIndex = Math.max(0, Math.min(menuIndex, menuActions.size() - 1));
        markMenu();
    }

    private void addMenu(String label, Runnable action) {
        addRow(label, null, null, PLAIN, action);
    }

    /**
     * One row of the panel: its name at the left with an optional line under it, and at the right a value, a
     * switch or an arrow.
     */
    private void addRow(String label, String note, String value, int kind, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int gap = u(note != null ? 15 : 12);
        row.setPadding(u(20), gap, u(20), gap);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(light, 33, GREY);
        name.setText(label);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(name, new LinearLayout.LayoutParams(-1, -2));
        if (note != null) {
            TextView under = text(light, 22, DIM);
            under.setText(note);
            under.setSingleLine(true);
            under.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = u(3);
            words.addView(under, lp);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        if (kind == SWITCH_ON || kind == SWITCH_OFF) {
            boolean on = kind == SWITCH_ON;
            FrameLayout toggle = new FrameLayout(this);
            GradientDrawable trackBg = new GradientDrawable();
            trackBg.setCornerRadius(u(17));
            trackBg.setColor(on ? tint() : 0x40FFFFFF);
            toggle.setBackground(trackBg);
            View knob = new View(this);
            knob.setBackground(disc(on ? 0xFF10131A : Color.WHITE, false));
            FrameLayout.LayoutParams knobLp = new FrameLayout.LayoutParams(u(24), u(24),
                    (on ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL);
            knobLp.leftMargin = u(5);
            knobLp.rightMargin = u(5);
            toggle.addView(knob, knobLp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(u(62), u(34));
            lp.leftMargin = u(18);
            row.addView(toggle, lp);
        } else if (value != null && !value.isEmpty()) {
            TextView shown = text(light, 28, GREY);
            shown.setText(value);
            shown.setSingleLine(true);
            shown.setEllipsize(TextUtils.TruncateAt.END);
            shown.setMaxWidth(u(340));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = u(18);
            row.addView(shown, lp);
        }
        if (kind == OPENS) {
            TextView arrow = text(light, 34, GREY);
            arrow.setText("\u203a");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = u(14);
            row.addView(arrow, lp);
        }
        row.setTag(name);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = u(note != null ? 8 : 2);
        menuRows.addView(row, rowLp);
        menuActions.add(action);
        menuViews.add(row);
    }

    private void markMenu() {
        View chosen = null;
        for (int i = 0; i < menuViews.size(); i++) {
            View row = menuViews.get(i);
            boolean on = i == menuIndex;
            GradientDrawable box = null;
            if (on) {
                // The chosen row: a thin white outline over a faint white fill.
                box = new GradientDrawable();
                box.setColor(0x14FFFFFF);
                box.setStroke(u(2), Color.WHITE);
                box.setCornerRadius(u(16));
                chosen = row;
            }
            row.setBackground(box);
            TextView name = (TextView) row.getTag();
            name.setTypeface(on ? regular : light);
            name.setTextColor(on ? Color.WHITE : GREY);
        }
        final View target = chosen;
        // Once laid out: the rows scroll inside a height that fits the screen, keeping the chosen one in view.
        menuScroll.post(() -> {
            int most = u(800);
            ViewGroup.LayoutParams lp = menuScroll.getLayoutParams();
            int wanted = menuRows.getHeight() > most ? most : -2;
            if (lp.height != wanted) {
                lp.height = wanted;
                menuScroll.setLayoutParams(lp);
            }
            if (target == null) return;
            int top = menuScroll.getScrollY(), tall = wanted > 0 ? wanted : menuScroll.getHeight();
            if (target.getTop() < top) menuScroll.scrollTo(0, target.getTop());
            else if (target.getBottom() > top + tall) menuScroll.scrollTo(0, target.getBottom() - tall);
        });
    }

    /** Swaps the app with its neighbour in the list on show, and keeps the whole order for this profile. */
    private void move(App app, int by) {
        int from = apps.indexOf(app), to = from + by;
        if (from < 0 || to < 0 || to >= apps.size() || apps.get(to).pkg == null) return;
        App other = apps.get(to);
        // The whole order, hidden apps included, so a hidden app keeps its place for when it comes back.
        final List<String> order = Profiles.order(this, profile, PINNED);
        List<App> everything = new ArrayList<>(all);
        everything.sort((a, b) -> {
            int pa = order.indexOf(a.pkg), pb = order.indexOf(b.pkg);
            if (pa < 0 && pb < 0) return 0;
            if (pa < 0) return 1;
            if (pb < 0) return -1;
            return Integer.compare(pa, pb);
        });
        int a = everything.indexOf(app), b = everything.indexOf(other);
        if (a < 0 || b < 0) return;
        everything.set(a, other);
        everything.set(b, app);
        List<String> saved = new ArrayList<>();
        for (App each : everything) saved.add(each.pkg);
        Profiles.setOrder(this, profile, saved);
        arrange();
        appIndex = Math.max(0, apps.indexOf(app));
        markList();
    }

    private void setState(int next) {
        boolean wasInputs = state == INPUTS;
        state = next;
        if (wasInputs && next != INPUTS) watchInputs(false);
        if (wasInputs != (next == INPUTS)) fillList();
        if (next == PANEL && appIndex < apps.size()) fillPanel(apps.get(appIndex));
        panel.setVisibility(next == PANEL ? View.VISIBLE : View.GONE);
        menu.setVisibility(next == MENU ? View.VISIBLE : View.GONE);
        picker.setVisibility(next == PICKER ? View.VISIBLE : View.GONE);
        markTop();
        markList();
        showMusic();
    }

    // ------------------------------------------------------------------------------------------------ keys

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                        || key == KeyEvent.KEYCODE_NUMPAD_ENTER || key == KeyEvent.KEYCODE_BUTTON_A;
                if (!ok) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) onKey(key, event.getRepeatCount() == 0);
                    return true;
                }
                // OK acts when it is let go, so that holding it can mean something else: an app's menu.
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        okDown = true;
                        okHeld = false;
                    } else if (okDown && !okHeld
                            && (event.isLongPress() || event.getEventTime() - event.getDownTime() >= HOLD_MS)) {
                        okHeld = true;
                        if (state == LIST && appIndex < apps.size() && apps.get(appIndex).pkg != null) {
                            openMenu(apps.get(appIndex));
                        } else if (state == MUSIC) {
                            dismissMusic();
                        }
                    }
                } else if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (okDown && !okHeld) onKey(key, true);
                    okDown = false;
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                // The remote's own play keys work the music control from anywhere on this screen.
                android.media.session.MediaController session = musicSession();
                if (session == null) return super.dispatchKeyEvent(event);
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    boolean paused = session.getPlaybackState().getState()
                            == android.media.session.PlaybackState.STATE_PAUSED;
                    if (key == KeyEvent.KEYCODE_MEDIA_NEXT) musicPress(2);
                    else if (key == KeyEvent.KEYCODE_MEDIA_PREVIOUS) musicPress(0);
                    else if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || paused == (key == KeyEvent.KEYCODE_MEDIA_PLAY)) {
                        musicPress(1);
                    }
                }
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
    }

    /** first is false for the repeats of a held key: they move along a list but never change screen. */
    private void onKey(int key, boolean first) {
        boolean up = key == KeyEvent.KEYCODE_DPAD_UP, down = key == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean left = key == KeyEvent.KEYCODE_DPAD_LEFT, right = key == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean back = key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE || key == KeyEvent.KEYCODE_BUTTON_B;
        boolean ok = !up && !down && !left && !right && !back;
        switch (state) {
            case LIST:
                // Left does nothing on the bare Home. Back jumps to the top bar (and Back there comes back to this
                // app), except in the first second in front, when it is most likely a press left over from
                // backing out of an app.
                if (back && first) {
                    if (android.os.SystemClock.elapsedRealtime() - resumedAt >= 1000) {
                        topIndex = 0;
                        setState(TOP);
                    }
                } else if (up && appIndex > 0) {
                    appIndex--;
                    markList();
                } else if (up && first) {
                    topIndex = 0;
                    setState(TOP);
                } else if (down && appIndex < apps.size() - 1) {
                    appIndex++;
                    markList();
                } else if (ok && first && appIndex < apps.size()) {
                    openApp(apps.get(appIndex));
                } else if (right && first && musicBox.getVisibility() == View.VISIBLE) {
                    // While a music app plays, Right reaches its control; otherwise the "Continue on" panel.
                    musicIndex = 1;
                    setState(MUSIC);
                } else if (right && first && appIndex < apps.size() && apps.get(appIndex).pkg != null) {
                    setState(PANEL);
                }
                break;
            case MUSIC:
                if (back && first) {
                    setState(LIST);
                } else if (left && first) {
                    if (musicIndex > 0) {
                        musicIndex--;
                        showMusic();
                    } else {
                        setState(LIST);
                    }
                } else if (right && first && musicIndex < 2) {
                    musicIndex++;
                    showMusic();
                } else if (ok && first) {
                    musicPress(musicIndex);
                }
                break;
            case MENU:
                if ((back || left) && first) {
                    if (menuReturn == TOP && creditsPage >= 0) {
                        creditsPage = -1;
                        menuIndex = 5;
                        fillOptions();
                    } else if (menuReturn == TOP && optionsGroup >= 0) {
                        menuIndex = optionsGroup;
                        optionsGroup = -1;
                        unlinkArmed = false;
                        fillOptions();
                    } else {
                        setState(menuReturn);
                    }
                } else if (up || down) {
                    menuIndex = Math.max(0, Math.min(menuActions.size() - 1, menuIndex + (down ? 1 : -1)));
                    markMenu();
                } else if (ok && first && menuIndex < menuActions.size()) {
                    menuActions.get(menuIndex).run();
                }
                break;
            case TOP:
                if ((down || back) && first) {
                    setState(LIST);
                } else if (left || right) {
                    topIndex = Math.max(0, Math.min(topLast(), topIndex + (right ? 1 : -1)));
                    markTop();
                } else if (ok && first) {
                    if (topIndex == 0) {
                        // The switcher only when there is somebody to switch to; otherwise the Accounts rows.
                        if (linkedCount() >= 2) {
                            openPicker();
                        } else {
                            openOptions();
                            optionsGroup = 2;
                            menuIndex = 1;
                            fillOptions();
                        }
                    } else if (topIndex == 1) {
                        showInputs();
                    } else if (topIndex == 2) {
                        open(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } else if (topIndex == 3) {
                        open(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } else if (topIndex == 4) {
                        openOptions();
                    } else {
                        openUpdate();
                    }
                }
                break;
            case INPUTS:
                if (back && first) {
                    setState(LIST);
                } else if (up && inputIndex > 0) {
                    inputIndex--;
                    markList();
                } else if (down && inputIndex < inputs.size() - 1) {
                    inputIndex++;
                    markList();
                } else if (ok && first && inputIndex < inputs.size()) {
                    openInput(inputs.get(inputIndex)[1]);
                }
                break;
            case PANEL:
                if ((left || back) && first) {
                    setState(LIST);
                } else if (ok && first && appIndex < apps.size()) {
                    openApp(apps.get(appIndex));
                }
                break;
            case PICKER:
                if (back && first) {
                    setState(TOP);
                } else if (left || right) {
                    pickerIndex = Math.max(0, Math.min(profiles.size() - 1, pickerIndex + (right ? 1 : -1)));
                    markPicker();
                } else if (ok && first && pickerIndex < profiles.size()) {
                    switchTo(profiles.get(pickerIndex));
                    setState(LIST);
                }
                break;
            default:
                setState(LIST);
        }
    }
}
