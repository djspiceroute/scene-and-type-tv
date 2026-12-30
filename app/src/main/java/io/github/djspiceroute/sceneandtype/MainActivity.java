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
 * Scene & Type, "type only": Home is a list of app names in thin type on the wallpaper. Up and Down choose, OK opens.
 * Up from the first name reaches a row of icons at the top (the profile, Inputs, Wi-Fi, TV settings, Home
 * settings). Right shows a small "Continue on" panel with what was last played in that app.
 *
 * The colour of the text and the strength of the shade behind it follow the wallpaper (see {@link Tone}).
 * Left alone for a few minutes, the screen steps back to a dimmed picture and a still clock.
 *
 * One activity, plain views, no libraries. Every remote key is handled in {@link #dispatchKeyEvent} by a small
 * state machine, so the D-pad can never be stranded.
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
    /** The paler grey of values and help lines in the settings panel. */
    private static final int SOFT = 0xFFC9CED8;

    /** The top bar's icons, at rest and chosen, and their names: Material Symbols Outlined. */
    private static final int[] TOP_ICONS = {R.drawable.ic_input, R.drawable.ic_wifi, R.drawable.ic_settings, R.drawable.ic_tune};
    private static final int[] TOP_ICONS_ON = {R.drawable.ic_input_on, R.drawable.ic_wifi_on, R.drawable.ic_settings_on,
            R.drawable.ic_tune_on};
    private static final int[] TOP_NAMES = {R.string.inputs, R.string.wifi, R.string.settings, R.string.options};

    /**
     * The clock corner at its three sizes (compact, original, large): the clock, the day and month, the date,
     * the gap either side of the rule, the date's extra room, the weather line and its icon.
     */
    private static final float[][] CLOCK_SIZES = {
            {108, 21, 45, 15, 2, 24, 31.5f}, {150, 30, 63, 21, 3, 27, 34}, {195, 39, 82.5f, 27, 4, 34.5f, 45}};
    private static final String KEY_CLOCK_SIZE = "clock_size", KEY_GREETING = "greeting_on", KEY_IDLE = "idle_choice";
    /** Minutes without a key press before the idle screen; 0 for never. */
    private static final int[] IDLE_MINUTES = {0, 1, 5, 10};

    private int clockSize() {
        return Math.floorMod(Weather.prefs(this).getInt(KEY_CLOCK_SIZE, 1), CLOCK_SIZES.length);
    }

    private boolean greetingOn() {
        return Weather.prefs(this).getBoolean(KEY_GREETING, true);
    }

    private int idleChoice() {
        return Math.floorMod(Weather.prefs(this).getInt(KEY_IDLE, 2), IDLE_MINUTES.length);
    }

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
    private volatile int wallpaperShown = -1;
    /** One worker for everything read off the main thread (the app list, a wallpaper), so loads never overlap. */
    private final java.util.concurrent.ExecutorService loader =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "loader");
                t.setDaemon(true);
                return t;
            });

    private View strip;
    private TextView clock, date, day, month, lastOpened;
    private View dark, cornerScrim, barScrim, bottomFade, rule;
    private LinearLayout clockRow;
    /** The whole clock corner: greeting, clock, weather and the notice line. */
    private View corner;
    /** What the wallpaper on show asks of the text over it, and the day's own colour on a festival (0 otherwise). */
    private Tone tone = new Tone();
    private int festivalTint;
    /** The home screen itself, and the idle screen that takes its place when nobody has pressed a key for a while. */
    private FrameLayout content, idleLayer;
    private TextView idleClock, idleDate, idleWeather, idleCredit;
    private boolean idle;
    /** A key whose whole press was used up waking the screen. */
    private int swallowKey = -1;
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
    /** One step heavier than thin: the chosen name when it is drawn small beside a panel. */
    private Typeface thinPlus;

    /** The settings panel: a title, and rows that scroll when there are more than fit. */
    private TextView menuTitle;
    private ScrollView menuScroll;
    private LinearLayout menuRows;
    private final List<View> menuViews = new ArrayList<>();
    /** For each row, what Left and Right do on it (null for most rows) and the value it shows. */
    private final List<Runnable> menuLeft = new ArrayList<>(), menuRight = new ArrayList<>();
    private final List<TextView> menuValues = new ArrayList<>();
    private final List<String> menuValueText = new ArrayList<>();
    private TextView menuHelp;
    private static final int PLAIN = 0, VALUE = 1, SWITCH_ON = 2, SWITCH_OFF = 3, OPENS = 4;
    /** The pages of Home settings. The first six are the rows of its first page, in order. */
    private static final int P_ROOT = -1, P_WALL = 0, P_CLOCK = 1, P_WEATHER = 2, P_PROFILE = 3, P_TV = 4, P_GUIDE = 5,
            P_PLACE = 6, P_PHOTO = 7;
    /** Where rows that open a further page sit on their own page, so Back lands on them again. */
    private static final int ROW_PHOTO = 1, ROW_CREDITS = 6, ROW_PLACE = 3;
    /** Which page of Home settings is open. */
    private int optionsGroup = P_ROOT;
    /** The city search: what it found (null before a search), a line to show in its place, and which search is current. */
    private List<Weather.City> cityResults;
    private String cityStatus;
    private int citySearch;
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
        thinPlus = getResources().getFont(R.font.outfit_extralight);
        profiles = Profiles.shown(this, Profiles.load(this));
        profile = Profiles.active(this, profiles);
        setContentView(buildScreen());
        markTop();
        // Before the first frame: the picture (ready-made after a restart) and the app list as it last was, so
        // that neither has to be waited for. Both are read afresh in the background as before.
        scheduleWallpaper();
        if (restoreApps()) handler.postDelayed(() -> loadApps(true), 12_000);
        current = new java.lang.ref.WeakReference<>(this);
        watchSleep(getApplicationContext());
        // The first start since the TV booted opens with the animation chosen in Home settings.
        introBoot = firstSinceBoot();
        if (introBoot) introArm(introStyle());
    }

    /**
     * Test hook: {@code am start -n io.github.djspiceroute.sceneandtype/.MainActivity --ez next_wallpaper true} moves to the
     * next wallpaper at once, the same as OK on the word Wallpaper.
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        wake();
        if (intent != null && intent.getBooleanExtra("next_wallpaper", false)) nextWallpaper(false);
        // Test hooks: --ei intro 0 (Type in Motion) or 1 (Scene Reveal) plays that opening now;
        // --ez intro_buffers false draws the moving names without buffers of their own.
        if (intent != null && intent.hasExtra("intro_buffers")) introLayers = intent.getBooleanExtra("intro_buffers", true);
        if (intent != null && intent.hasExtra("intro")) {
            final int kind = Math.floorMod(intent.getIntExtra("intro", 0), 2);
            // After onResume, which follows this call.
            handler.post(() -> introPlay(kind));
        }
    }

    /** This screen has drawn at least once since it was created. */
    private boolean drawn;

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        resumedAt = android.os.SystemClock.elapsedRealtime();
        // Always the home screen itself on coming to the front, never the idle screen.
        handler.removeCallbacks(goIdle);
        idle = false;
        swallowKey = -1;
        content.animate().cancel();
        idleLayer.animate().cancel();
        content.setAlpha(1f);
        content.setVisibility(View.VISIBLE);
        idleLayer.setVisibility(View.GONE);
        restartIdle();
        tick.run();
        handler.postDelayed(() -> { if (resumed) HomeKeyService.started(this); }, 3000);
        if (!drawn) {
            // Proof for onPause that this start put a picture on the screen.
            final View decor = getWindow().getDecorView();
            decor.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    decor.getViewTreeObserver().removeOnPreDrawListener(this);
                    drawn = true;
                    return true;
                }
            });
        }
        scheduleWallpaper();
        introResume();
        loadApps();
        markTop();
        // "Last opened" shows afresh each time this screen comes to the front.
        lastOpenedFor = null;
        showFocusDetails();
        MediaWatchService.onChange = () -> handler.post(this::showLive);
        showLive();
    }

    @Override
    protected void onPause() {
        MediaWatchService.onChange = null;
        handler.removeCallbacks(musicTick);
        handler.removeCallbacks(hideNotice);
        handler.removeCallbacks(goIdle);
        handler.removeCallbacks(fadeLastOpened);
        citySearch++;
        if (cityStatus != null && cityResults == null) cityStatus = null;
        notice.setVisibility(View.GONE);
        // Another screen came in front of an opening that was still playing (Google's home does, for a moment,
        // as the TV starts): hidden again, so it plays from the start when this screen is back.
        if (intro != null) {
            int kind = introKind;
            introFinish();
            introCutAt = android.os.SystemClock.elapsedRealtime();
            introArm(kind);
        }
        handler.removeCallbacks(introGo);
        handler.removeCallbacks(introWatch);
        resumed = false;
        okDown = false;
        // Being left in the ordinary way, after the screen has drawn, is proof enough that this start worked.
        if (drawn) HomeKeyService.started(this);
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
            android.util.Log.w("SceneType", "uninstall screen failed: " + e.getClass().getSimpleName());
            say(this, R.string.no_uninstall_screen, Toast.LENGTH_LONG).show();
            openAppInfo(app.pkg);
        }
    }

    /** The TV's own details page for the app: storage, permissions, force stop, uninstall. */
    private void openAppInfo(String pkg) {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + pkg)));
        } catch (RuntimeException e) {
            say(this, R.string.no_app_info, Toast.LENGTH_LONG).show();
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
        stopIntroClock();
        handler.removeCallbacksAndMessages(null);
        loader.shutdown();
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

    /** A shade that runs across or down a view through the given stops. One static shader, drawn once per frame. */
    private static PaintDrawable linear(final boolean across, final int[] colours, final float[] stops) {
        PaintDrawable shade = new PaintDrawable();
        shade.setShape(new RectShape());
        shade.setShaderFactory(new ShapeDrawable.ShaderFactory() {
            @Override
            public Shader resize(int width, int height) {
                return new LinearGradient(0, 0, across ? width : 0, across ? 0 : height, colours, stops,
                        Shader.TileMode.CLAMP);
            }
        });
        return shade;
    }

    /**
     * A soft patch of shade that spreads from a top corner of its view: full at the corner, still strong part of
     * the way out, and clear by the time it reaches the view's far edges, so that it never ends in a line.
     */
    private static PaintDrawable patch(final boolean right, final float middle) {
        PaintDrawable shade = new PaintDrawable();
        shade.setShape(new RectShape());
        shade.setShaderFactory(new ShapeDrawable.ShaderFactory() {
            @Override
            public Shader resize(int width, int height) {
                android.graphics.RadialGradient spread = new android.graphics.RadialGradient(0, 0, 1f,
                        new int[] {0xFF000000, 0xD9000000, 0x70000000, 0x24000000, 0x00000000},
                        new float[] {0f, middle, middle + (1f - middle) * 0.5f, middle + (1f - middle) * 0.8f, 1f},
                        Shader.TileMode.CLAMP);
                android.graphics.Matrix shape = new android.graphics.Matrix();
                // The ellipse just touches the view's far edges, where the shade has reached nothing.
                shape.setScale(Math.max(1, width), Math.max(1, height));
                shape.postTranslate(right ? width : 0, 0);
                spread.setLocalMatrix(shape);
                return spread;
            }
        });
        return shade;
    }

    private static int faded(int colour, float alpha) {
        return colour & 0x00FFFFFF | Math.round(Color.alpha(colour) * alpha) << 24;
    }

    /** A small soft shadow under light text, so it holds against a busy picture; none under deep text. */
    private void shadow(TextView view, boolean on) {
        if (on) view.setShadowLayer(u(3), 0, u(1), 0x8C000000);
        else view.setShadowLayer(0, 0, 0, 0);
    }

    /**
     * A shade behind the text. It is one flat piece of paint, and says so, so that showing it part-strength (as
     * every shade is) costs the TV no extra buffer on each frame.
     */
    private View shade() {
        return new View(this) {
            @Override
            public boolean hasOverlappingRendering() {
                return false;
            }
        };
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

        // Everything of the home screen itself sits in one layer, so the idle screen can put it all away at once.
        content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));

        // The shades behind the text. Each is built at full strength; applyTone sets how much of it this
        // wallpaper needs. Behind the names: full at the left edge, clear where the longest name can end.
        dark = shade();
        dark.setBackground(linear(true, new int[] {0xFF000000, 0xD9000000, 0x66000000, 0x00000000},
                new float[] {0f, 0.34f, 0.62f, 1f}));
        content.addView(dark, new FrameLayout.LayoutParams(u(1644), -1, Gravity.START));
        // Behind the top bar and behind the clock corner.
        barScrim = shade();
        barScrim.setBackground(patch(false, 0.5f));
        content.addView(barScrim, new FrameLayout.LayoutParams(u(1500), u(360), Gravity.START | Gravity.TOP));
        cornerScrim = shade();
        cornerScrim.setBackground(patch(true, 0.5f));
        content.addView(cornerScrim, new FrameLayout.LayoutParams(u(1250), u(720), Gravity.END | Gravity.TOP));
        // A soft fade behind the line at the bottom: clear at 78% of the height, full from 90% down.
        bottomFade = shade();
        bottomFade.setBackground(linear(false, new int[] {0x00000000, 0x00000000, 0xD9000000, 0xD9000000},
                new float[] {0f, 0.78f, 0.9f, 1f}));
        content.addView(bottomFade, new FrameLayout.LayoutParams(-1, -1));

        strip = new View(this);
        strip.setBackgroundColor(Color.WHITE);
        content.addView(strip, new FrameLayout.LayoutParams(u(10), -1, Gravity.START));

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
        // The room on the left is where the names slide in from in the opening; it changes nothing at rest.
        list.setPadding(u(SLIDE_ROOM), u(540), 0, u(540));
        list.setClipToPadding(false);
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> centre());
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams scrollLp = new FrameLayout.LayoutParams(u(LIST_WIDTH + SLIDE_ROOM), -1, Gravity.START);
        scrollLp.leftMargin = u(LIST_LEFT - SLIDE_ROOM);
        scrollLp.topMargin = u(130);
        scrollLp.bottomMargin = u(130);
        content.addView(scroll, scrollLp);

        topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        // The active profile's initial in a disc: the way to "Who is watching?".
        TextView avatar = text(regular, 26, Color.WHITE);
        avatar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(u(60), u(60));
        avatarLp.rightMargin = u(45);
        topRow.addView(avatar, avatarLp);
        // Four icons. Only the chosen one shows its name, to its right.
        for (int i = 0; i < TOP_ICONS.length; i++) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            ImageView icon = new ImageView(this);
            item.addView(icon, new LinearLayout.LayoutParams(u(48), u(48)));
            TextView name = text(regular, 30, Color.WHITE);
            name.setSingleLine(true);
            name.setVisibility(View.GONE);
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(-2, -2);
            nameLp.leftMargin = u(18);
            item.addView(name, nameLp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = u(45);
            topRow.addView(item, lp);
        }
        // Shown only while the TV's system update has a notification up.
        chip = text(regular, 30, Color.WHITE);
        chip.setText(R.string.system_update);
        chip.setCompoundDrawablePadding(u(10));
        chip.setVisibility(View.GONE);
        topRow.addView(chip, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.TOP);
        topLp.leftMargin = u(130);
        topLp.topMargin = u(45);
        content.addView(topRow, topLp);

        // The clock corner. Its sizes are set in sizeClock, from the size chosen in Home settings.
        LinearLayout time = new LinearLayout(this);
        corner = time;
        time.setOrientation(LinearLayout.VERTICAL);
        time.setGravity(Gravity.END);
        greeting = text(regular, 19.5f, 0xE0FFFFFF);
        greeting.setLetterSpacing(0.26f);
        greeting.setGravity(Gravity.END);
        greeting.setMaxLines(2);
        time.addView(greeting, new LinearLayout.LayoutParams(-2, -2));
        clockRow = new LinearLayout(this);
        clockRow.setOrientation(LinearLayout.HORIZONTAL);
        clockRow.setGravity(Gravity.CENTER_VERTICAL);
        clock = text(condensed(MEDIUM), 150, Color.WHITE);
        clock.setSingleLine(true);
        clockRow.addView(clock, tight(clock, 150, 0.9f));
        rule = new View(this);
        rule.setBackgroundColor(0x66FFFFFF);
        clockRow.addView(rule, new LinearLayout.LayoutParams(u(3), -1));
        LinearLayout dayColumn = new LinearLayout(this);
        dayColumn.setOrientation(LinearLayout.VERTICAL);
        dayColumn.setGravity(Gravity.START);
        day = text(condensed(SEMIBOLD), 30, Color.WHITE);
        day.setLetterSpacing(0.16f);
        dayColumn.addView(day, tight(day, 30, 1f));
        date = text(condensed(LIGHT), 63, Color.WHITE);
        dayColumn.addView(date, tight(date, 63, 1f));
        month = text(condensed(REGULAR), 30, Color.WHITE);
        month.setLetterSpacing(0.16f);
        dayColumn.addView(month, tight(month, 30, 1f));
        clockRow.addView(dayColumn);
        LinearLayout.LayoutParams clockRowLp = new LinearLayout.LayoutParams(-2, -2);
        clockRowLp.topMargin = u(18);
        time.addView(clockRow, clockRowLp);
        // An outlined picture of the weather, the temperature and one word. Shown only while Internet features
        // and the weather line are on.
        weather = text(condensed(REGULAR), 27, 0xE0FFFFFF);
        weather.setLetterSpacing(0.16f);
        weather.setSingleLine(true);
        weather.setGravity(Gravity.CENTER_VERTICAL);
        weather.setCompoundDrawablePadding(u(12));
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
        content.addView(time, timeLp);

        // When the chosen app was last opened: on show for a few seconds after landing on the app, then gone.
        lastOpened = text(regular, 25.5f, Color.WHITE);
        lastOpened.setSingleLine(true);
        lastOpened.setGravity(Gravity.END);
        lastOpened.setAlpha(0f);
        FrameLayout.LayoutParams footLp = new FrameLayout.LayoutParams(u(760), -2, Gravity.END | Gravity.BOTTOM);
        footLp.bottomMargin = u(66);
        footLp.rightMargin = u(96);
        content.addView(lastOpened, footLp);

        musicBox = buildMusic();
        FrameLayout.LayoutParams musicLp = new FrameLayout.LayoutParams(u(630), -2, Gravity.END | Gravity.BOTTOM);
        // Above the line at the bottom right, well below the clock corner.
        musicLp.rightMargin = u(96);
        musicLp.bottomMargin = u(140);
        content.addView(musicBox, musicLp);

        panel = buildPanel();
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(u(PANEL_WIDTH), -2, Gravity.END | Gravity.CENTER_VERTICAL);
        // Sits a little below the middle, clear of the clock corner even when the greeting takes two lines.
        panelLp.topMargin = u(120);
        content.addView(panel, panelLp);

        // The settings panel and an app's options: on the right, below the clock corner.
        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable menuBg = new GradientDrawable();
        menuBg.setColor(0xF0141720);
        menuBg.setCornerRadius(u(24));
        menu.setBackground(menuBg);
        menu.setPadding(u(27), u(MENU_PAD_TOP), u(27), u(MENU_PAD_BOTTOM));
        menu.setVisibility(View.GONE);
        menuTitle = text(regular, 18, SOFT);
        menuTitle.setLetterSpacing(0.28f);
        menuTitle.setSingleLine(true);
        menuTitle.setEllipsize(TextUtils.TruncateAt.END);
        menuTitle.setPadding(u(20), 0, u(20), u(16));
        menu.addView(menuTitle);
        // The rows scroll inside whatever height is left under the clock corner, at any clock size.
        menuScroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(menuMost(), View.MeasureSpec.AT_MOST));
            }
        };
        menuScroll.setFocusable(false);
        menuScroll.setVerticalScrollBarEnabled(false);
        menuScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        menuRows = new LinearLayout(this);
        menuRows.setOrientation(LinearLayout.VERTICAL);
        menuScroll.addView(menuRows, new FrameLayout.LayoutParams(-1, -2));
        menu.addView(menuScroll, new LinearLayout.LayoutParams(-1, -2));
        // One or two lines of help under the rows of some pages.
        menuHelp = text(light, 20, 0xFF9AA1AD);
        menuHelp.setMaxLines(2);
        menuHelp.setEllipsize(TextUtils.TruncateAt.END);
        menuHelp.setPadding(u(20), u(12), u(20), 0);
        menuHelp.setVisibility(View.GONE);
        menu.addView(menuHelp, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams menuLp = new FrameLayout.LayoutParams(u(MENU_WIDTH), -2, Gravity.END | Gravity.TOP);
        menuLp.topMargin = u(menuTop());
        menuLp.rightMargin = u(96);
        content.addView(menu, menuLp);

        idleLayer = buildIdle();
        root.addView(idleLayer, new FrameLayout.LayoutParams(-1, -1));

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
        sizeClock();
        applyTone();
        return root;
    }

    /** Where the column of names sits, and the panels that can open on its right: 1920 x 1080 pixels. */
    private static final int LIST_LEFT = 144, LIST_WIDTH = 1500, PANEL_WIDTH = 620, MENU_WIDTH = 750;
    private static final int MENU_PAD_TOP = 36, MENU_PAD_BOTTOM = 30;
    /** Clear room kept to the left of the names, inside their column, for the opening's slide. */
    private static final int SLIDE_ROOM = 80;

    /** The settings panel starts under the clock corner, lower when the clock is large. */
    private int menuTop() {
        return clockSize() == 2 ? 393 : 309;
    }

    /** The most height the panel's rows may take, so the panel ends above the bottom of the screen. */
    private int menuMost() {
        int title = menuTitle != null ? menuTitle.getMeasuredHeight() : 0;
        int help = menuHelp != null && menuHelp.getVisibility() == View.VISIBLE ? u(70) : 0;
        return Math.max(u(160), u(1080 - menuTop() - MENU_PAD_TOP - MENU_PAD_BOTTOM - 40) - title - help);
    }

    /** Sets every size in the clock corner from the size chosen in Home settings. */
    private void sizeClock() {
        float[] s = CLOCK_SIZES[clockSize()];
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(s[0]));
        clock.setLayoutParams(tight(clock, s[0], 0.9f));
        day.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(s[1]));
        day.setLayoutParams(tight(day, s[1], 1f));
        date.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(s[2]));
        LinearLayout.LayoutParams dateLp = tight(date, s[2], 1f);
        dateLp.topMargin += u(s[4]);
        dateLp.bottomMargin += u(s[4]);
        date.setLayoutParams(dateLp);
        month.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(s[1]));
        month.setLayoutParams(tight(month, s[1], 1f));
        LinearLayout.LayoutParams ruleLp = (LinearLayout.LayoutParams) rule.getLayoutParams();
        ruleLp.leftMargin = u(s[3]);
        ruleLp.rightMargin = u(s[3]);
        rule.setLayoutParams(ruleLp);
        weather.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(s[5]));
        // The weather picture is made again at the new size.
        weatherIcon = -1;
        if (menu != null) {
            FrameLayout.LayoutParams menuLp = (FrameLayout.LayoutParams) menu.getLayoutParams();
            menuLp.topMargin = u(menuTop());
            menu.setLayoutParams(menuLp);
        }
    }

    /**
     * The idle screen: the picture dimmed, a large still clock in thin numerals, one line under it, and the
     * picture's credit in the corner. Nothing on it moves, and nothing on it can take focus.
     */
    private FrameLayout buildIdle() {
        FrameLayout layer = new FrameLayout(this);
        layer.setVisibility(View.GONE);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        idleClock = text(condensed(LIGHT), 255, Color.WHITE);
        idleClock.setSingleLine(true);
        column.addView(idleClock, tight(idleClock, 255, 0.85f));
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        idleDate = text(condensed(REGULAR), 36, Color.WHITE);
        idleDate.setLetterSpacing(0.18f);
        idleDate.setSingleLine(true);
        line.addView(idleDate);
        idleWeather = text(condensed(REGULAR), 36, Color.WHITE);
        idleWeather.setLetterSpacing(0.18f);
        idleWeather.setSingleLine(true);
        idleWeather.setGravity(Gravity.CENTER_VERTICAL);
        idleWeather.setCompoundDrawablePadding(u(14));
        LinearLayout.LayoutParams weatherLp = new LinearLayout.LayoutParams(-2, -2);
        weatherLp.leftMargin = u(36);
        line.addView(idleWeather, weatherLp);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-2, -2);
        lineLp.topMargin = u(36);
        lineLp.leftMargin = u(6);
        column.addView(line, lineLp);
        FrameLayout.LayoutParams columnLp = new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.TOP);
        columnLp.leftMargin = u(225);
        columnLp.topMargin = u(405);
        layer.addView(column, columnLp);
        idleCredit = text(regular, 20, Color.WHITE);
        idleCredit.setSingleLine(true);
        idleCredit.setEllipsize(TextUtils.TruncateAt.END);
        idleCredit.setGravity(Gravity.END);
        FrameLayout.LayoutParams creditLp = new FrameLayout.LayoutParams(u(1100), -2, Gravity.END | Gravity.BOTTOM);
        creditLp.rightMargin = u(96);
        creditLp.bottomMargin = u(60);
        layer.addView(idleCredit, creditLp);
        return layer;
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
        // Off until switched on: a notification's title is not something to put on a shared screen unasked.
        return Weather.prefs(this).getBoolean(KEY_NOTICES, false);
    }

    /**
     * The wallpaper's own pale colour, for the music control, the switches and anything else drawn on a dark
     * panel. Always a light colour, whatever colour the text over the picture has taken.
     */
    private int tint() {
        return festivalTint != 0 ? festivalTint : tone.accent;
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

    /** Back, or a hold of OK, on the control: away until the music next starts. */
    private void dismissMusic() {
        android.media.session.MediaController c = musicSession();
        musicHidden = true;
        musicHiddenStopped = c == null || stateOf(c) == android.media.session.PlaybackState.STATE_PAUSED;
        setState(LIST);
    }

    /** A music app that quits between two looks gives no playback state at all: that reads as nothing playing. */
    private static int stateOf(android.media.session.MediaController c) {
        try {
            android.media.session.PlaybackState st = c == null ? null : c.getPlaybackState();
            return st == null ? android.media.session.PlaybackState.STATE_NONE : st.getState();
        } catch (RuntimeException gone) {
            return android.media.session.PlaybackState.STATE_NONE;
        }
    }

    /** The music app's session, when the control is switched on and there is something to control. */
    private android.media.session.MediaController musicSession() {
        android.media.session.MediaController c = musicOn() ? MediaWatchService.music : null;
        android.media.session.PlaybackState st = null;
        try {
            st = c == null ? null : c.getPlaybackState();
        } catch (RuntimeException gone) {
        }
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
        android.media.session.PlaybackState st = null;
        android.media.MediaMetadata meta = null;
        try {
            if (c != null) {
                st = c.getPlaybackState();
                meta = c.getMetadata();
            }
        } catch (RuntimeException gone) {
        }
        // The app can quit between the look in musicSession and this one.
        if (st == null) c = null;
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
        boolean playing = st.getState() != android.media.session.PlaybackState.STATE_PAUSED;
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
        if (resumed && show && playing && !idle) {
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
            } else if (stateOf(c) == android.media.session.PlaybackState.STATE_PAUSED) {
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
        // Never over the idle screen, and never over the settings panel, which sits where the notice would.
        if (!resumed || !noticesOn() || now - at > 5000 || idle || state == MENU) return;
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
            // The icons close up a little to make room for it.
            for (int i = 1; i < topRow.getChildCount() - 1; i++) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) topRow.getChildAt(i).getLayoutParams();
                lp.rightMargin = u(waiting ? 30 : 45);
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
        boolean on = greetingOn();
        greeting.setVisibility(on ? View.VISIBLE : View.GONE);
        // Without the greeting the clock moves up into its place.
        LinearLayout.LayoutParams rowLp = (LinearLayout.LayoutParams) clockRow.getLayoutParams();
        int gap = on ? u(18) : 0;
        if (rowLp.topMargin != gap) {
            rowLp.topMargin = gap;
            clockRow.setLayoutParams(rowLp);
        }
        if (!on) return;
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
        // The outlined picture for the reading, left of the text, in the text's own colour.
        int icon = Weather.icon(this), colour = weather.getCurrentTextColor();
        if (icon != weatherIcon || colour != weatherIconColour) {
            weatherIcon = icon;
            weatherIconColour = colour;
            weather.setCompoundDrawables(weatherPicture(icon, CLOCK_SIZES[clockSize()][6], colour), null, null, null);
        }
        if (idle) fillIdle();
        if (resumed) Weather.refresh(getApplicationContext(), () -> handler.post(() -> {
            if (!isDestroyed()) showWeather();
        }));
    }

    /** The weather picture on show under the clock and its colour, so it is made again only when one changes. */
    private int weatherIcon = -1, weatherIconColour;

    private Drawable weatherPicture(int icon, float size, int colour) {
        if (icon == 0) return null;
        try {
            Drawable picture = getDrawable(icon).mutate();
            picture.setBounds(0, 0, u(size), u(size));
            picture.setTint(colour);
            return picture;
        } catch (RuntimeException e) {
            return null;
        }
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
            showWeather();
            if (idle) fillIdle();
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
        // The same picture can serve several days with different colours, so the day's colour is set here as well.
        int dayTint = festival != null ? festival.tint : 0;
        if (dayTint != festivalTint) {
            festivalTint = dayTint;
            applyTone();
        }
        showWallpaper(picture);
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

    /** The small message on show, if any: a new one takes its place, so messages never queue up behind each other. */
    private Toast said;

    private Toast say(android.content.Context context, CharSequence text, int length) {
        if (said != null) said.cancel();
        said = Toast.makeText(context, text, length);
        return said;
    }

    private Toast say(android.content.Context context, int text, int length) {
        return say(context, getText(text), length);
    }

    private void nextWallpaper(boolean announce) {
        SharedPreferences prefs = Profiles.prefs(this, profile);
        Festivals.Look look = festival();
        if (look != null) {
            // On a festival: step through that festival's own pictures; the ordinary rotation is left where it is.
            int[] own = Festivals.pictures(look);
            if (own.length < 2) {
                if (announce) say(this, R.string.one_festival_picture, Toast.LENGTH_SHORT).show();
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
                say(this, getString(R.string.festival_picture, look.name, festivalPick + 1, own.length),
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
            say(this, festival != null ? festival.name
                    : getResources().getStringArray(R.array.wallpaper_captions)[rotation[index]], Toast.LENGTH_SHORT).show();
        }
    }

    /** Shows a picture, and gives the text over it the colours and shades that picture asks for. */
    private void showWallpaper(final int id) {
        if (id == wallpaperShown) return;
        wallpaperShown = id;
        Object[] warm = Warm.take(id);
        if (warm != null) {
            // Read ahead while the TV was starting: on the screen at once.
            putWallpaper((Bitmap) warm[0], (Tone) warm[1], id);
            return;
        }
        wallpaperLoading = true;
        final int index = id;
        final DisplayMetrics dm = getResources().getDisplayMetrics();
        loader.execute(() -> {
            // Another picture was asked for while this one waited its turn.
            if (index != wallpaperShown) return;
            final Bitmap bitmap = decode(id, dm.widthPixels, dm.heightPixels);
            final Tone measured = Tone.of(getResources(), id);
            handler.post(() -> {
                if (bitmap == null) {
                    // Nothing was shown: forget the attempt, so the same picture can be tried again.
                    if (index == wallpaperShown) {
                        wallpaperShown = -1;
                        wallpaperLoading = false;
                        introReady();
                    }
                    return;
                }
                if (isDestroyed() || index != wallpaperShown) {
                    bitmap.recycle();
                    return;
                }
                putWallpaper(bitmap, measured, id);
            });
        });
    }

    private void putWallpaper(Bitmap bitmap, Tone measured, int id) {
        Bitmap old = wallpaperBitmap;
        wallpaperBitmap = bitmap;
        wallpaper.setImageBitmap(bitmap);
        tone = measured;
        applyTone();
        if (old != null) old.recycle();
        wallpaperLoading = false;
        Warm.note(this, id);
        introReady();
        // The settings pages that describe the picture follow it.
        if (state == MENU && menuReturn == TOP && optionsGroup == P_PHOTO) fillOptions();
    }

    /** Gives every piece of text over the wallpaper its colour, and every shade behind it its strength. */
    private void applyTone() {
        if (dark == null) return;
        applyShades();
        clock.setTextColor(tone.clockText);
        date.setTextColor(tone.clockText);
        month.setTextColor(tone.clockText);
        // On a festival the day of the week wears the day's colour, where the corner's text is light.
        day.setTextColor(festivalTint != 0 && !tone.clockDeep ? festivalTint : tone.clockDay);
        rule.setBackgroundColor(faded(tone.clockText, 0.4f));
        int soft = faded(tone.clockText, 0.88f);
        greeting.setTextColor(soft);
        weather.setTextColor(soft);
        for (TextView each : new TextView[] {clock, date, day, month, greeting, weather}) shadow(each, !tone.clockDeep);
        lastOpened.setTextColor(tone.footText);
        shadow(lastOpened, true);
        boolean lit = state == LIST || state == INPUTS || state == PANEL || state == MENU;
        for (int i = 0; i < list.getChildCount(); i++) styleRow(i, i == rowIndex(), lit);
        markTop();
        idleLayer.setBackgroundColor(Math.round(tone.idleDim * 255) << 24);
        idleClock.setTextColor(tone.idleText);
        idleDate.setTextColor(tone.idleLine);
        idleWeather.setTextColor(tone.idleLine);
        idleCredit.setTextColor(faded(tone.idleLine, 0.8f));
        // The weather pictures follow their text's colour.
        showWeather();
        if (musicBox != null && musicBox.getVisibility() == View.VISIBLE) showMusic();
    }

    /** How much of each shade this wallpaper needs, times how far the opening has brought the picture in. */
    private void applyShades() {
        dark.setAlpha(tone.listShade * shadeK);
        barScrim.setAlpha(tone.barShade * shadeK);
        cornerScrim.setAlpha(tone.clockShade * shadeK);
        bottomFade.setAlpha(Math.min(1f, tone.footFade / 0.85f) * shadeK);
    }

    private float shadeK = 1f;

    // --------------------------------------------------------------------------------------------- opening

    /*
     * The opening: a short animation that brings the home screen in when the TV starts. "Starts" means the first
     * time this screen shows after the TV has booted, and each time the TV's screen comes back on with this
     * screen in front. Coming back from an app never plays it. Any button finishes it at once.
     *
     * Nothing of the layout changes: the opening only moves each piece's own alpha, and for the names their
     * place and size, from "not there" to exactly where the screen already draws them.
     */
    private static final String KEY_INTRO = "intro_style", KEY_INTRO_BOOT = "intro_boot";
    private static final int INTRO_TYPE = 0, INTRO_SCENE = 1, INTRO_OFF = 2;
    /**
     * Each opening's timetable, in milliseconds. 0, 1: the photo (start, length). 2 to 5: the names (start of the
     * first, length of each, the most time between one and the next, end of the last). 6, 7: the clock corner.
     * 8, 9: the top bar. 10, 11: the strip at the left. 12, 13: the chosen name growing to its size. 14: the
     * whole length. Then 15: how far the names slide in from the left, in pixels of a 1920 screen, and 16: the
     * size the chosen name grows from.
     *
     * Type in Motion is the study's timetable at half speed. Scene Reveal is the study's own, with fades only.
     */
    private static final float[][] INTRO = {
            {0, 440, 380, 720, 144, 1680, 820, 540, 960, 500, 1400, 440, 1160, 740, 1900, 71, 0.91f},
            {0, 450, 300, 300, 38, 752, 150, 300, 230, 250, 580, 240, 0, 0, 850, 0, 1f}};

    /** The TV's screen went off: the next showing of this screen, if it comes soon after waking, is a start. */
    private static volatile boolean slept;
    /** When the screen last came on, on the clock that runs from boot; 0 while it is off. */
    private static volatile long wokeAt;
    private static boolean sleepWatched, bootChecked;
    private static java.lang.ref.WeakReference<MainActivity> current;
    /** Test switch: whether moving names are each drawn once into a buffer of their own. */
    private static boolean introLayers = true;

    /** The opening armed or running, and whether everything is hidden for it. */
    private int introKind = INTRO_OFF;
    private boolean introArmed;
    private android.animation.TimeAnimator intro;
    /** Milliseconds into the opening, and how late the names were (-1 until they are on the screen). */
    private float introT, introLate = -1;
    /** This start is the first since the TV booted; when an opening was last cut short by another screen. */
    private boolean introBoot;
    private long introCutAt;
    /** An opening has been decided on for this start and is waiting for the picture, or playing. */
    private boolean introGoing;
    private boolean wallpaperLoading;
    /** What the last opening cost: frames drawn, frames that came late, and the longest wait for one. */
    private int introFrames, introSlow;
    private long introWorst;

    private int introStyle() {
        return Math.floorMod(Weather.prefs(this).getInt(KEY_INTRO, INTRO_TYPE), 3);
    }

    /** One listener for the life of the process, so a sleep is noticed whichever screen was in front. */
    private static void watchSleep(android.content.Context app) {
        if (sleepWatched) return;
        sleepWatched = true;
        android.content.IntentFilter filter = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        app.registerReceiver(new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context context, Intent intent) {
                MainActivity home = current != null ? current.get() : null;
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    slept = true;
                    wokeAt = 0;
                    if (home != null) home.introSleep();
                } else {
                    wokeAt = android.os.SystemClock.elapsedRealtime();
                    if (home != null && home.resumed) home.introResume();
                }
            }
        }, filter);
    }

    /** True once per boot of the TV: on the first start of this screen after it. */
    private boolean firstSinceBoot() {
        if (bootChecked) return false;
        bootChecked = true;
        try {
            int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
            SharedPreferences prefs = Weather.prefs(this);
            if (boot == prefs.getInt(KEY_INTRO_BOOT, -2)) return false;
            prefs.edit().putInt(KEY_INTRO_BOOT, boot).apply();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean interactive() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Eases out: quick at first, settling at the end. 0 before the start, 1 after start + length. */
    private static float phase(float t, float start, float length) {
        if (length <= 0) return t >= start ? 1f : 0f;
        float x = Math.max(0f, Math.min(1f, (t - start) / length));
        return 1f - (1f - x) * (1f - x) * (1f - x);
    }

    /** Hides everything the opening brings in, so that the first thing drawn is the bare black screen. */
    private void introArm(int kind) {
        if (kind == INTRO_OFF || content == null) return;
        stopIntroClock();
        introKind = kind;
        introArmed = true;
        introT = 0;
        introLate = -1;
        introFrames = introSlow = 0;
        introWorst = 0;
        handler.removeCallbacks(fadeLastOpened);
        lastOpened.animate().cancel();
        lastOpened.setAlpha(0f);
        lastOpenedFor = null;
        introFrame();
    }

    private void stopIntroClock() {
        android.animation.TimeAnimator running = intro;
        intro = null;
        if (running != null) {
            running.setTimeListener(null);
            running.cancel();
        }
        handler.removeCallbacks(introGo);
        handler.removeCallbacks(introWatch);
    }

    /** The screen is going off: put the idle screen away and hide the home screen, ready for the next start. */
    private void introSleep() {
        if (content == null || introStyle() == INTRO_OFF) return;
        introFinish();
        handler.removeCallbacks(goIdle);
        idle = false;
        content.animate().cancel();
        idleLayer.animate().cancel();
        content.setAlpha(1f);
        content.setVisibility(View.VISIBLE);
        idleLayer.setVisibility(View.GONE);
        introArm(introStyle());
    }

    /**
     * Coming to the front, or the screen coming on with this screen in front: plays the opening if this is a
     * start, and otherwise makes sure nothing is left hidden.
     */
    private void introResume() {
        // Already decided for this start. Coming to the front and the screen coming on both call this, in
        // either order, and the second call must not undo what the first began.
        if (introGoing && introArmed && interactive()) return;
        long now = android.os.SystemClock.elapsedRealtime();
        boolean on = interactive();
        long woke = wokeAt;
        boolean want = introBoot || introCutAt > 0 && now - introCutAt < 15_000
                || slept && (woke == 0 || now - woke < 20_000);
        if (on) {
            introBoot = false;
            introCutAt = 0;
            slept = false;
        }
        int style = introStyle();
        if (!want || style == INTRO_OFF) {
            introFinish();
            return;
        }
        if (intro != null) return;
        if (!introArmed) introArm(style);
        introGoing = on;
        handler.removeCallbacks(introGo);
        handler.removeCallbacks(introWatch);
        if (!on) {
            // In front with the screen still off: wait for it to come on.
            handler.postDelayed(introWatch, 2000);
            return;
        }
        // The picture is given a moment to be ready; after that the opening starts without it.
        handler.postDelayed(introGo, 1500);
        introReady();
    }

    private final Runnable introGo = this::introStart;
    private final Runnable introWatch = new Runnable() {
        @Override
        public void run() {
            if (!introArmed || intro != null || !resumed) return;
            if (interactive()) introResume();
            else handler.postDelayed(this, 2000);
        }
    };

    /** The picture has arrived (or failed): start, if that was what the opening was waiting for. */
    private void introReady() {
        if (introArmed && intro == null && resumed && !wallpaperLoading && interactive()) introStart();
    }

    private void introStart() {
        if (!introArmed || intro != null || !resumed) return;
        handler.removeCallbacks(introGo);
        float scale = 1f;
        try {
            scale = Settings.Global.getFloat(getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (RuntimeException ignored) {
        }
        // Animations are switched off for the whole TV: respect that.
        if (scale == 0f) {
            introFinish();
            return;
        }
        final android.animation.TimeAnimator clock = new android.animation.TimeAnimator();
        intro = clock;
        clock.setTimeListener((animation, total, delta) -> {
            if (intro != animation) return;
            if (introFrames++ > 0) {
                introWorst = Math.max(introWorst, delta);
                if (delta > 25) introSlow++;
            }
            // A frame that came late slows the opening a little; it never makes it jump ahead.
            introT += Math.min(delta, 50);
            if (introFrame()) introFinish();
        });
        clock.start();
    }

    /**
     * Draws the opening at its present moment. The names wait for the app list, and everything timed after
     * them waits with them, so a list that is late makes the opening longer and never out of order. True when
     * the opening is over.
     */
    private boolean introFrame() {
        final float[] p = INTRO[introKind];
        final float t = introT;
        float wall = phase(t, p[0], p[1]);
        wallpaper.setAlpha(wall);
        wash.setAlpha(wall);
        shadeK = wall;
        applyShades();

        boolean laid = !apps.isEmpty() && list.getChildCount() > 0 && list.getHeight() > 0 && scroll.getHeight() > 0;
        if (introLate < 0 && laid && intro != null) introLate = Math.max(0f, t - p[2]);
        // The time on the timetable for the names and all that follows them.
        final float after = introLate < 0 ? Math.min(t, p[2]) : t - introLate;

        int top = scroll.getScrollY(), bottom = top + scroll.getHeight(), first = -1, shown = 0;
        for (int i = 0; laid && i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.getBottom() > top && row.getTop() < bottom) {
                if (first < 0) first = i;
                shown++;
            }
        }
        float gap = shown > 1 ? Math.min(p[4], (p[5] - p[2] - p[3]) / (shown - 1)) : 0;
        float grown = p[16] + (1f - p[16]) * phase(after, p[12], p[13]);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            boolean on = first >= 0 && i >= first && i < first + shown;
            // A name off the screen is simply there when it scrolls into view.
            float a = !laid ? 0f : on ? phase(after, p[2] + (i - first) * gap, p[3]) : 1f;
            float size = on && i == rowIndex() ? grown : 1f;
            row.setAlpha(a);
            row.setTranslationX(-(1f - a) * u(p[15]));
            row.setPivotX(0f);
            row.setPivotY(row.getHeight() / 2f);
            row.setScaleX(size);
            row.setScaleY(size);
            buffer(row, introLayers && on && (a < 1f || size < 1f));
        }
        float cornerT = p[6] < p[2] ? t : after, barT = p[8] < p[2] ? t : after;
        float cornerA = phase(cornerT, p[6], p[7]), barA = phase(barT, p[8], p[9]);
        corner.setAlpha(cornerA);
        buffer(corner, cornerA > 0f && cornerA < 1f);
        musicBox.setAlpha(cornerA);
        topRow.setAlpha(barA);
        buffer(topRow, barA > 0f && barA < 1f);
        strip.setAlpha(phase(after, p[10], p[11]));
        // Over at the end of the timetable, or when the app list never came.
        return introLate >= 0 ? after >= p[14] : t > 4000;
    }

    /** While a piece is moving it is drawn once into its own buffer, and that buffer is what moves. */
    private static void buffer(View view, boolean on) {
        int want = on ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
        if (view.getLayerType() != want) view.setLayerType(want, null);
    }

    /** Ends the opening wherever it is: everything in its place, at once. Safe to call at any time. */
    private void introFinish() {
        if (!introArmed && intro == null) return;
        boolean ran = intro != null;
        stopIntroClock();
        introArmed = false;
        introGoing = false;
        wallpaper.setAlpha(1f);
        wash.setAlpha(1f);
        shadeK = 1f;
        applyShades();
        for (View each : new View[] {corner, topRow, strip, musicBox}) {
            each.setAlpha(1f);
            buffer(each, false);
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            row.setAlpha(1f);
            row.setTranslationX(0f);
            row.setScaleX(1f);
            row.setScaleY(1f);
            buffer(row, false);
        }
        if (ran) {
            android.util.Log.i("SceneType", "opening " + introKind + ": " + Math.round(introT) + " ms shown, "
                    + introFrames + " frames, " + introSlow + " late, longest wait " + introWorst + " ms, names "
                    + Math.round(introLate) + " ms late, buffers " + introLayers);
        }
        lastOpenedFor = null;
        showFocusDetails();
    }

    /** Plays an opening now, whatever the time of day: from Home settings, and for testing. */
    private void introPlay(int kind) {
        if (kind == INTRO_OFF || !resumed) return;
        introFinish();
        setState(LIST);
        introArm(kind);
        introStart();
    }

    // ------------------------------------------------------------------------------------------------ idle

    private final Runnable goIdle = new Runnable() {
        @Override
        public void run() {
            if (!resumed || idle) return;
            // A keyboard box or a system question is in front: look again later.
            if (!hasWindowFocus()) {
                restartIdle();
                return;
            }
            setState(LIST);
            idle = true;
            okDown = false;
            handler.removeCallbacks(hideNotice);
            notice.setVisibility(View.GONE);
            handler.removeCallbacks(musicTick);
            fillIdle();
            idleLayer.animate().cancel();
            content.animate().cancel();
            idleLayer.setAlpha(0f);
            idleLayer.setVisibility(View.VISIBLE);
            idleLayer.animate().alpha(1f).setDuration(600);
            content.animate().alpha(0f).setDuration(600).withLayer().withEndAction(() -> {
                if (idle) content.setVisibility(View.INVISIBLE);
            });
        }
    };

    /** Starts the wait for the idle screen again: called on every key press and on coming to the front. */
    private void restartIdle() {
        handler.removeCallbacks(goIdle);
        int minutes = IDLE_MINUTES[idleChoice()];
        if (resumed && minutes > 0) handler.postDelayed(goIdle, minutes * 60_000L);
    }

    /** Back from the idle screen to the home screen, on the app that was chosen before. */
    private void wake() {
        if (!idle) return;
        idle = false;
        idleLayer.animate().cancel();
        content.animate().cancel();
        content.setVisibility(View.VISIBLE);
        content.animate().alpha(1f).setDuration(250).withLayer();
        idleLayer.animate().alpha(0f).setDuration(250).withEndAction(() -> {
            if (!idle) idleLayer.setVisibility(View.GONE);
        });
        lastOpenedFor = null;
        showFocusDetails();
        showLive();
        restartIdle();
    }

    /** The idle screen's words: the time, the day and date, the weather when there is any, the picture's credit. */
    private void fillIdle() {
        Date now = new Date();
        idleClock.setText(clock.getText());
        idleDate.setText(new SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(now)
                .toUpperCase(Locale.getDefault()));
        String line = Weather.line(this);
        idleWeather.setText(line != null ? line : "");
        idleWeather.setVisibility(line != null ? View.VISIBLE : View.GONE);
        idleWeather.setCompoundDrawables(weatherPicture(Weather.icon(this), 42, tone.idleLine), null, null, null);
        String[] info = photoInfo();
        String credit = info[0];
        if (!info[1].isEmpty() && !info[2].isEmpty()) {
            credit = getString(R.string.idle_credit, info[0], info[1], info[2]);
        }
        idleCredit.setText(credit);
    }

    /**
     * What is known about the picture on show: how it is named here, who made it, its licence and where it is
     * from. Festival photographs are looked up by the picture itself, so they are named correctly whichever
     * day shows them. The last three are empty for a drawn picture.
     */
    private String[] photoInfo() {
        int id = wallpaperShown;
        String caption = null;
        boolean drawn = false;
        String[] captions = getResources().getStringArray(R.array.wallpaper_captions);
        for (int i = 0; i < WALLPAPERS.length && i < captions.length; i++) {
            if (WALLPAPERS[i] == id) {
                caption = captions[i];
                drawn = i < DRAWN;
            }
        }
        if (caption == null) {
            int credit = Festivals.creditOf(id);
            if (credit != 0) caption = getString(credit);
        }
        if (caption == null || drawn) {
            // One of the drawn pictures: an everyday one, or a festival's own.
            Festivals.Look look = festival();
            String name = caption != null ? caption : look != null ? look.name : getString(R.string.app_name);
            return new String[] {name, "", "", ""};
        }
        String[] parts = caption.split(" \u00b7 ");
        String last = parts[parts.length - 1];
        // Every photograph bundled here was taken from Wikimedia Commons; see CREDITS.md.
        String from = "Wikimedia Commons";
        StringBuilder by = new StringBuilder();
        for (int i = 1; i < parts.length - 1; i++) by.append(by.length() > 0 ? ", " : "").append(parts[i]);
        return new String[] {parts[0], by.length() > 0 ? by.toString() : getString(R.string.photo_by_unknown),
                last, from};
    }

    /** Decodes no larger than the screen, straight into graphics memory: one copy of the picture, not two. */
    private Bitmap decode(int id, int width, int height) {
        return Warm.decode(getResources(), id, width, height);
    }

    // ----------------------------------------------------------------------------------------------- apps

    /** Reads the TV apps off the main thread and rebuilds the list only when the set of apps changed. */
    private void loadApps() {
        loadApps(false);
    }

    private static final String APPS_PREFS = "apps_cache", APPS_KEY = "key", APPS_LIST = "list";

    /** What the list shows of each app, in one line of text: to tell whether a fresh reading changed anything. */
    private static String shownOf(List<App> list) {
        StringBuilder out = new StringBuilder();
        for (App app : list) out.append(app.pkg).append('|').append(app.label).append('|').append(app.colour).append('\n');
        return out.toString();
    }

    /** Keeps the app list as just read, for the next start. */
    private void saveApps(String key, List<App> list) {
        try {
            org.json.JSONArray array = new org.json.JSONArray();
            for (App app : list) {
                array.put(new org.json.JSONObject().put("p", app.pkg).put("l", app.label).put("c", app.colour)
                        .put("b", app.builtIn).put("i", app.intent.toUri(0)));
            }
            getSharedPreferences(APPS_PREFS, MODE_PRIVATE).edit().putString(APPS_KEY, key)
                    .putString(APPS_LIST, array.toString()).apply();
        } catch (org.json.JSONException | RuntimeException ignored) {
        }
    }

    /**
     * Puts up the app list as it was when last read, so a start does not wait for every app's name and colour
     * to be read again. True when there was one. The apps are still read afresh afterwards.
     */
    private boolean restoreApps() {
        try {
            SharedPreferences prefs = getSharedPreferences(APPS_PREFS, MODE_PRIVATE);
            String key = prefs.getString(APPS_KEY, null), text = prefs.getString(APPS_LIST, null);
            if (key == null || text == null) return false;
            org.json.JSONArray array = new org.json.JSONArray(text);
            List<App> loaded = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                org.json.JSONObject o = array.getJSONObject(i);
                App app = new App();
                app.pkg = o.getString("p");
                app.label = o.getString("l");
                app.colour = o.getInt("c");
                app.builtIn = o.getBoolean("b");
                app.intent = Intent.parseUri(o.getString("i"), 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                loaded.add(app);
            }
            if (loaded.isEmpty()) return false;
            appsKey = key;
            all.clear();
            all.addAll(loaded);
            arrange();
            return true;
        } catch (org.json.JSONException | java.net.URISyntaxException | RuntimeException e) {
            return false;
        }
    }

    /** force: read every app again even when the set of apps is the same (a name or colour may have changed). */
    private void loadApps(final boolean force) {
        if (loader.isShutdown()) return;
        loader.execute(() -> {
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
            if (!force && key.toString().equals(appsKey)) return;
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
                saveApps(newKey, loaded);
                // Nothing the list shows has changed: leave the screen alone.
                if (shownOf(loaded).equals(shownOf(all))) return;
                all.clear();
                all.addAll(loaded);
                arrange();
            });
        });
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
            TextView row = text(light, 54, tone.listOther);
            row.setText(name);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(0, u(9), 0, u(9));
            // A port with nothing connected stays in the list, stepped back.
            int at = list.getChildCount();
            if (state == INPUTS && at < inputs.size() && "0".equals(inputs.get(at)[2])) row.setAlpha(0.4f);
            // The opening brings the names in itself.
            if (introArmed) row.setAlpha(0f);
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

    /**
     * The chosen name is large, the rest small. A chosen name too wide for its room shrinks to fit. Below about
     * two thirds of its size it takes the step heavier weight, so the thin strokes hold; only a name that is
     * still too wide at the smallest size ends in dots. With a panel open on the right every chosen name is
     * drawn at one smaller size, in that heavier weight, and fitted to the room beside that panel.
     */
    private void styleRow(int index, boolean chosen, boolean lit) {
        if (index < 0 || index >= list.getChildCount()) return;
        TextView row = (TextView) list.getChildAt(index);
        // While the top row has focus the chosen name stays large but steps back to the colour of the others.
        row.setTextColor(chosen && lit ? tone.listChosen : tone.listOther);
        shadow(row, !tone.listDeep);
        if (!chosen) {
            row.setTypeface(light);
            row.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(54));
            row.setLetterSpacing(0f);
            row.setPadding(0, u(9), 0, u(9));
            return;
        }
        boolean beside = state == MENU || state == PANEL;
        // The room for the name: the whole column, or what is left of it beside the panel, less a gap.
        int room = !beside ? Math.min(LIST_WIDTH, tone.listRoom)
                : state == MENU ? 1920 - 96 - MENU_WIDTH - LIST_LEFT - 50 : 1920 - PANEL_WIDTH - LIST_LEFT - 50;
        float size = u(beside ? 96 : 151), least = u(64);
        String name = row.getText().toString();
        row.setTypeface(beside ? thinPlus : thin);
        row.setLetterSpacing(-0.02f);
        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        float wide = row.getPaint().measureText(name);
        if (wide > u(room)) {
            float fitted = size * u(room) / wide;
            if (!beside && fitted < u(100)) {
                // Too small for the thin weight: measured again in the heavier one, from 96 px down.
                row.setTypeface(thinPlus);
                row.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(96));
                wide = row.getPaint().measureText(name);
                fitted = wide > u(room) ? u(96) * u(room) / wide : u(96);
            }
            // A little under the exact fit: the row lays its text out a touch wider than the measure says, and at
            // the exact size the dots came back.
            row.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(least, (float) Math.floor(fitted * 0.96f)));
        }
        row.setPadding(0, u(9), u(LIST_WIDTH - room), u(9));
    }

    /** Keeps the chosen name at the middle of the screen, whatever its place in the column. */
    private void centre() {
        int index = rowIndex();
        if (index < 0 || index >= list.getChildCount() || scroll.getHeight() == 0) return;
        View row = list.getChildAt(index);
        scroll.scrollTo(0, row.getTop() + row.getHeight() / 2 - scroll.getHeight() / 2);
    }

    /** The app the "Last opened" line was last shown for, so it shows once per landing and not on every redraw. */
    private String lastOpenedFor;
    private final Runnable fadeLastOpened = new Runnable() {
        @Override
        public void run() {
            lastOpened.animate().alpha(0f).setDuration(500);
        }
    };

    /**
     * The left strip's colour follows the chosen app. "Last opened" shows for about three seconds after landing
     * on an app, then fades; it comes back on the next app, or when this screen next comes to the front.
     */
    private void showFocusDetails() {
        if (strip == null) return;
        App app = state != INPUTS && appIndex < apps.size() ? apps.get(appIndex) : null;
        strip.setBackgroundColor(app != null ? app.colour : Color.WHITE);
        String key = app != null && app.pkg != null ? app.pkg : "";
        if (key.equals(lastOpenedFor)) return;
        lastOpenedFor = key;
        handler.removeCallbacks(fadeLastOpened);
        lastOpened.animate().cancel();
        long opened = key.isEmpty() ? 0 : Profiles.prefs(this, profile).getLong(KEY_OPENED + key, 0);
        long now = System.currentTimeMillis();
        if (opened <= 0 || opened > now || idle || !resumed || introArmed) {
            lastOpened.setAlpha(0f);
            // Not shown this time; a later look at the same app may still show it.
            if (idle || !resumed || introArmed) lastOpenedFor = null;
            return;
        }
        CharSequence ago = now - opened < DateUtils.MINUTE_IN_MILLIS ? getString(R.string.just_now)
                : DateUtils.getRelativeTimeSpanString(opened, now, DateUtils.MINUTE_IN_MILLIS);
        lastOpened.setText(getString(R.string.last_opened, ago.toString().toLowerCase(Locale.getDefault())));
        lastOpened.setAlpha(1f);
        handler.postDelayed(fadeLastOpened, 3000);
    }

    /**
     * The top bar: the profile's disc, four icons and, when there is one, the update chip. Its colour follows
     * the wallpaper. The chosen icon is at full strength with its name beside it; the rest are stepped back.
     */
    private void markTop() {
        int colour = tone.barText;
        float rest = tone.barDeep ? 0.62f : 0.5f, inBar = tone.barDeep ? 0.85f : 0.78f;
        for (int i = 0; i < topRow.getChildCount(); i++) {
            View child = topRow.getChildAt(i);
            boolean on = state == TOP && i == topIndex;
            if (child == chip) {
                int shown = on ? colour : faded(colour, inBar);
                Glyph shield = new Glyph(G_SHIELD, shown);
                shield.setBounds(0, 0, u(26), u(26));
                chip.setCompoundDrawables(shield, null, null, null);
                chip.setTextColor(shown);
                shadow(chip, !tone.barDeep);
                chip.setPaintFlags(on ? chip.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG
                        : chip.getPaintFlags() & ~Paint.UNDERLINE_TEXT_FLAG);
                continue;
            }
            if (i == 0) {
                // No initial until a Google account is linked: a plain grey disc that leads to the Accounts rows.
                TextView avatar = (TextView) child;
                avatar.setText(profile.named() ? profile.initial() : "+");
                avatar.setBackground(disc(profile.named() ? profile.colour : 0xFF5A606B, on));
                avatar.setAlpha(state == TOP ? 1f : 0.6f);
                continue;
            }
            LinearLayout item = (LinearLayout) child;
            ImageView icon = (ImageView) item.getChildAt(0);
            TextView name = (TextView) item.getChildAt(1);
            Integer picture = on ? TOP_ICONS_ON[i - 1] : TOP_ICONS[i - 1];
            if (!picture.equals(icon.getTag())) {
                icon.setImageResource(picture);
                icon.setTag(picture);
            }
            icon.setColorFilter(colour);
            icon.setAlpha(on ? 1f : state == TOP ? inBar : rest);
            if (on) {
                String wifi = i == 2 ? Weather.wifiName(this) : null;
                name.setText(wifi != null ? getString(R.string.wifi_named, wifi) : getString(TOP_NAMES[i - 1]));
                name.setTextColor(colour);
                shadow(name, !tone.barDeep);
            }
            name.setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    private boolean open(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (RuntimeException e) {
            say(this, R.string.not_available, Toast.LENGTH_SHORT).show();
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
        optionsGroup = P_ROOT;
        unlinkArmed = false;
        cityResults = null;
        cityStatus = null;
        // Any city search still on its way belongs to an earlier visit.
        citySearch++;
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
        menuLeft.clear();
        menuRight.clear();
        menuValues.clear();
        menuValueText.clear();
        menuScroll.scrollTo(0, 0);
        menuHelp.setVisibility(View.GONE);
        menuTitle.setText(title.toUpperCase(Locale.getDefault()));
    }

    /** A line or two of help under the rows of the page being filled. */
    private void help(int text) {
        menuHelp.setText(text);
        menuHelp.setVisibility(View.VISIBLE);
    }

    private void fillCredits() {
        String[] credits = getResources().getStringArray(R.array.photo_credits);
        final int perPage = 9, pages = (credits.length + perPage - 1) / perPage;
        beginMenu(getString(R.string.credits_title, creditsPage + 1, pages));
        addRow(getString(R.string.credits_next), null, null, OPENS, () -> {
            creditsPage = creditsPage + 1 < pages ? creditsPage + 1 : -1;
            menuIndex = creditsPage < 0 ? ROW_CREDITS : 0;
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

    /** Steps a numbered choice kept in the settings forward or back, wrapping round. */
    private void step(String key, int now, int by, int count) {
        Weather.prefs(this).edit().putInt(key, Math.floorMod(now + by, count)).apply();
    }

    /** The weather place as the settings show it. */
    private String placeShown() {
        double[] position = Weather.position(this);
        if (position == null) return Weather.placeName(this);
        String near = Weather.nearest(position);
        return near != null ? getString(R.string.place_auto, near) : getString(R.string.tv_position);
    }

    /** Home settings: a first page of six rows, and behind each its own page. Back climbs one level. */
    private void fillOptions() {
        if (creditsPage >= 0) {
            fillCredits();
            return;
        }
        final String home = getString(R.string.options_title);
        final boolean internet = Weather.internet(this);
        final boolean festivals = Weather.festivals(this);
        final int set = Math.floorMod(Weather.prefs(this).getInt(KEY_SET, 2), 3);
        final int choice = Math.floorMod(Weather.prefs(this).getInt(KEY_ROTATE, 1), ROTATE_MINUTES.length);
        final String setName = getResources().getStringArray(R.array.set_names)[set];
        final String rotateName = getResources().getStringArray(R.array.rotate_names)[choice];
        final boolean twice = HomeKeyService.doublePress(this);
        final String[] groups = getResources().getStringArray(R.array.option_groups);
        final String[] clockNames = getResources().getStringArray(R.array.clock_sizes);
        final int size = clockSize();
        if (optionsGroup == P_ROOT) {
            beginMenu(home);
            String degrees = Weather.degrees(this);
            String[] summaries = {
                    setName + " \u00b7 " + rotateName,
                    clockNames[size] + " \u00b7 " + getString(greetingOn() ? R.string.sum_greeting_on : R.string.sum_greeting_off),
                    !internet ? getString(R.string.sum_internet_off)
                            : degrees != null && Weather.placeName(this) != null
                                    ? degrees + " " + Weather.placeName(this) : degrees != null ? degrees : placeShown(),
                    (profile.named() ? profile.name : getString(R.string.sum_no_name)) + " \u00b7 "
                            + getString(profile.account != null ? R.string.sum_linked : R.string.sum_not_linked),
                    getString(R.string.sum_double, onOff(twice)) + " \u00b7 " + freeStorage(),
                    null};
            for (int g = 0; g < groups.length && g < summaries.length; g++) {
                final int group = g;
                addRow(groups[g], summaries[g], null, OPENS, () -> {
                    optionsGroup = group;
                    menuIndex = 0;
                    fillOptions();
                });
            }
        } else if (optionsGroup == P_PLACE) {
            beginMenu(home + " \u203a " + getString(R.string.row_place));
        } else if (optionsGroup == P_PHOTO) {
            beginMenu(home + " \u203a " + getString(R.string.row_photo));
        } else {
            beginMenu(home + " \u203a " + groups[optionsGroup]);
        }
        if (optionsGroup == P_WALL) {
            // Stays open, so it can be pressed again until the right picture comes up.
            addRow(getString(R.string.row_next_wallpaper), null, null, PLAIN, () -> {
                nextWallpaper(true);
                fillOptions();
            });
            addRow(getString(R.string.row_photo), null, null, OPENS, () -> {
                optionsGroup = P_PHOTO;
                menuIndex = 0;
                fillOptions();
            });
            addChoice(getString(R.string.row_set), setName, by -> {
                step(KEY_SET, set, by, 3);
                // A different list of pictures: start it from its first one.
                Profiles.prefs(this, profile).edit().putInt(KEY_WALL_INDEX, 0).putLong(KEY_WALL_SINCE, System.currentTimeMillis()).apply();
                applyOptions();
            });
            addChoice(getString(R.string.row_rotate), rotateName, by -> {
                step(KEY_ROTATE, choice, by, ROTATE_MINUTES.length);
                applyOptions();
            });
            addRow(getString(R.string.row_festivals), null, null, festivals ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.setFestivals(this, !festivals);
                applyOptions();
            });
            addChoice(getString(R.string.row_preview), preview != null ? preview.name : getString(R.string.off), by -> {
                List<Festivals.Look> looks = Festivals.previews(this);
                // Off sits before the first look and after the last.
                previewIndex = Math.floorMod(previewIndex + 1 + by, looks.size() + 1) - 1;
                preview = previewIndex >= 0 ? looks.get(previewIndex) : null;
                applyOptions();
            });
            addRow(getString(R.string.opt_credits), null, null, OPENS, () -> {
                creditsPage = 0;
                fillOptions();
            });
        } else if (optionsGroup == P_PHOTO) {
            String[] info = photoInfo();
            addInfo(getString(R.string.photo_shown_as), info[0]);
            if (info[1].isEmpty()) {
                addInfo(getString(R.string.photo_by), getString(R.string.photo_drawn));
            } else {
                addInfo(getString(R.string.photo_by), info[1]);
                addInfo(getString(R.string.photo_licence), info[2]);
                addInfo(getString(R.string.photo_from), info[3]);
            }
            addRow(getString(R.string.row_next_wallpaper), null, null, PLAIN, () -> {
                nextWallpaper(false);
                fillOptions();
            });
        } else if (optionsGroup == P_CLOCK) {
            addChoice(getString(R.string.row_clock_size), clockNames[size], by -> {
                step(KEY_CLOCK_SIZE, size, by, CLOCK_SIZES.length);
                sizeClock();
                applyOptions();
            });
            final boolean greets = greetingOn();
            addRow(getString(R.string.row_greeting), null, null, greets ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.prefs(this).edit().putBoolean(KEY_GREETING, !greets).apply();
                applyOptions();
            });
            final int wait = idleChoice();
            addChoice(getString(R.string.row_idle), getResources().getStringArray(R.array.idle_names)[wait], by -> {
                step(KEY_IDLE, wait, by, IDLE_MINUTES.length);
                restartIdle();
                fillOptions();
            });
            help(R.string.help_clock);
        } else if (optionsGroup == P_WEATHER) {
            addRow(getString(R.string.row_internet), null, null, internet ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.setInternet(this, !internet);
                applyOptions();
            });
            final boolean shown = Weather.weatherOn(this);
            addRow(getString(R.string.row_weather), null, null, shown ? SWITCH_ON : SWITCH_OFF, () -> {
                Weather.setWeatherOn(this, !shown);
                applyOptions();
            });
            final boolean fahrenheit = Weather.fahrenheit(this);
            addChoice(getString(R.string.row_units), fahrenheit ? "\u00b0F" : "\u00b0C", by -> {
                Weather.setFahrenheit(this, !fahrenheit);
                applyOptions();
            });
            addRow(getString(R.string.row_place), null, placeShown(), OPENS, () -> {
                optionsGroup = P_PLACE;
                menuIndex = 0;
                cityResults = null;
                cityStatus = null;
                fillOptions();
            });
            final boolean auto = Weather.auto(this);
            addRow(getString(R.string.row_tv_location), null, null, auto ? SWITCH_ON : SWITCH_OFF, () -> {
                if (auto) {
                    Weather.setLocation(this, false);
                    applyOptions();
                } else if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    Weather.setLocation(this, true);
                    Weather.setAuto(this, true);
                    applyOptions();
                } else {
                    // The system's own dialog; the answer arrives in onRequestPermissionsResult.
                    requestPermissions(new String[] {android.Manifest.permission.ACCESS_FINE_LOCATION,
                            android.Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                }
            });
            help(R.string.help_weather);
        } else if (optionsGroup == P_PLACE) {
            addRow(getString(R.string.row_city_search), null, null, OPENS, this::askCity);
            if (cityResults != null) {
                for (final Weather.City city : cityResults) {
                    addRow(city.name, city.region.isEmpty() ? null : city.region, null, PLAIN, () -> {
                        // Choosing a city stops the place following the TV, until that is switched back on.
                        Weather.setCity(this, city.name, city.region, city.lat, city.lon);
                        cityResults = null;
                        cityStatus = null;
                        optionsGroup = P_WEATHER;
                        menuIndex = ROW_PLACE;
                        applyOptions();
                    });
                }
            }
            if (cityStatus != null) addInfo(cityStatus, "");
            else if (cityResults == null) addInfo(getString(R.string.city_now), placeShown());
            help(R.string.help_place);
        } else if (optionsGroup == P_PROFILE) {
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
        } else if (optionsGroup == P_TV) {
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
            final int opening = introStyle();
            addRow(getString(R.string.row_intro), getString(R.string.row_intro_note),
                    getResources().getStringArray(R.array.intro_names)[opening], VALUE, () -> {
                step(KEY_INTRO, opening, 1, 3);
                fillOptions();
            });
            menuLeft.set(menuActions.size() - 1, () -> {
                step(KEY_INTRO, opening, -1, 3);
                fillOptions();
            });
            menuRight.set(menuActions.size() - 1, menuActions.get(menuActions.size() - 1));
            addRow(getString(R.string.row_intro_play), null, null, PLAIN, () -> {
                if (opening == INTRO_OFF) say(this, R.string.intro_is_off, Toast.LENGTH_SHORT).show();
                else introPlay(opening);
            });
            addRow(getString(R.string.row_space), getString(R.string.row_space_note, freeMemory()), freeStorage(), OPENS,
                    () -> open(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        } else if (optionsGroup == P_GUIDE) {
            // What each button does on Home, as things stand now: two of them depend on a setting or on music.
            addInfo(getString(R.string.guide_updown), getString(R.string.guide_updown_does));
            addInfo(getString(R.string.guide_ok), getString(R.string.guide_ok_does));
            addInfo(getString(R.string.guide_hold), getString(R.string.guide_hold_does));
            addInfo(getString(R.string.guide_right), getString(R.string.guide_right_does));
            addInfo(getString(R.string.guide_back), getString(R.string.guide_back_does));
            addInfo(getString(R.string.guide_leftright), getString(R.string.guide_leftright_does));
            addInfo(getString(R.string.guide_home), getString(twice ? R.string.guide_home_does : R.string.guide_home_off));
            help(R.string.help_guide);
        }
        menuIndex = Math.max(0, Math.min(menuIndex, menuActions.size() - 1));
        markMenu();
    }

    /** A small box with the TV's own keyboard, as for the profile name: a city to look up. */
    private void askCity() {
        if (!Weather.internet(this)) {
            cityResults = null;
            cityStatus = getString(R.string.city_needs_internet);
            fillOptions();
            return;
        }
        final android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(40)});
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.city_title)
                .setView(field)
                .setPositiveButton(R.string.city_search, (dialog, which) -> {
                    final String typed = field.getText().toString().trim();
                    if (typed.length() < 2) return;
                    final int ticket = ++citySearch;
                    cityResults = null;
                    cityStatus = getString(R.string.city_searching);
                    if (state == MENU && menuReturn == TOP && optionsGroup == P_PLACE) fillOptions();
                    Weather.search(getApplicationContext(), typed, cities -> handler.post(() -> {
                        // An older search, or the page has been left since.
                        if (isDestroyed() || ticket != citySearch) return;
                        if (state != MENU || menuReturn != TOP || optionsGroup != P_PLACE) return;
                        cityResults = cities;
                        cityStatus = cities == null ? getString(R.string.city_failed)
                                : cities.isEmpty() ? getString(R.string.city_none, typed) : null;
                        menuIndex = cities != null && !cities.isEmpty() ? 1 : 0;
                        // An OK press already under way was aimed at the old rows: it must not choose a city.
                        okDown = false;
                        fillOptions();
                    }));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Redraws everything a setting can change. */
    private void applyOptions() {
        fillOptions();
        markTop();
        showGreeting();
        showWeather();
        if (resumed) scheduleWallpaper();
    }

    /** What a row does when Left (-1) or Right (+1) is pressed on it. */
    private interface Step {
        void by(int by);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        boolean granted = false;
        for (int result : results) granted |= result == android.content.pm.PackageManager.PERMISSION_GRANTED;
        Weather.setLocation(this, granted);
        if (granted) Weather.setAuto(this, true);
        if (!granted) say(this, R.string.location_denied, Toast.LENGTH_SHORT).show();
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
            android.util.Log.i("SceneType", "account list: step " + step);
            startActivityForResult(intent, PICK_ACCOUNT);
        } catch (RuntimeException e) {
            android.util.Log.w("SceneType", "account list: step " + step + " failed: " + e.getClass().getSimpleName());
            if (step == 0) openAccountList(1);
            else say(this, R.string.profile_no_chooser, Toast.LENGTH_LONG).show();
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
            android.util.Log.i("SceneType", "uninstall screen closed after " + open + " ms, app still there: " + there);
            if (there && open < 1500) {
                // Shut by itself before anyone could have answered.
                say(this, R.string.no_uninstall_screen, Toast.LENGTH_LONG).show();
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
            android.util.Log.i("SceneType", "account list: step " + pickerStep + " gave nothing after " + open + " ms");
            // Shut by itself before anyone could have pressed a key: not a decision by the person.
            if (open < 1500) {
                if (pickerStep == 0) openAccountList(1);
                else say(this, R.string.profile_no_chooser, Toast.LENGTH_LONG).show();
            }
            return;
        }
        Profiles.Profile linked = Profiles.link(this, profiles, profile, account);
        if (linked == null) {
            say(this, R.string.profile_full, Toast.LENGTH_LONG).show();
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

    /** A row whose value Left and Right change; OK steps it forward as well. */
    private void addChoice(String label, String value, final Step step) {
        addRow(label, null, value, VALUE, () -> step.by(1));
        int at = menuActions.size() - 1;
        menuLeft.set(at, () -> step.by(-1));
        menuRight.set(at, () -> step.by(1));
    }

    /**
     * A line that only tells something: a name at the left and what there is to say about it at the right, on
     * up to two lines. It cannot be chosen.
     */
    private void addInfo(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(u(20), u(11), u(20), u(11));
        TextView name = text(light, 28, GREY);
        name.setText(label);
        row.addView(name, new LinearLayout.LayoutParams(value.isEmpty() ? -1 : -2, -2));
        if (!value.isEmpty()) {
            TextView said = text(light, 25.5f, SOFT);
            said.setText(value);
            said.setMaxLines(2);
            said.setEllipsize(TextUtils.TruncateAt.END);
            said.setGravity(Gravity.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.leftMargin = u(28);
            row.addView(said, lp);
        }
        menuRows.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    /**
     * One row of the panel: its name at the left with an optional line under it, and at the right a value, a
     * switch or an arrow.
     */
    private void addRow(String label, String note, String value, int kind, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int gap = u(note != null ? 10 : 15);
        row.setPadding(u(20), gap, u(20), gap);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(light, 30, GREY);
        name.setText(label);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(name, new LinearLayout.LayoutParams(-1, -2));
        if (note != null) {
            TextView under = text(light, 21, DIM);
            under.setText(note);
            under.setSingleLine(true);
            under.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = u(3);
            words.addView(under, lp);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView shown = null;
        if (kind == SWITCH_ON || kind == SWITCH_OFF) {
            // A fixed pale green when on, so a switch reads the same over every wallpaper.
            boolean on = kind == SWITCH_ON;
            FrameLayout toggle = new FrameLayout(this);
            GradientDrawable trackBg = new GradientDrawable();
            trackBg.setCornerRadius(u(18));
            trackBg.setColor(on ? 0xFFBFEFD4 : 0x40FFFFFF);
            toggle.setBackground(trackBg);
            View knob = new View(this);
            knob.setBackground(disc(on ? 0xFF10131A : Color.WHITE, false));
            FrameLayout.LayoutParams knobLp = new FrameLayout.LayoutParams(u(26), u(26),
                    (on ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL);
            knobLp.leftMargin = u(5);
            knobLp.rightMargin = u(5);
            toggle.addView(knob, knobLp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(u(66), u(36));
            lp.leftMargin = u(18);
            row.addView(toggle, lp);
        } else if (value != null && !value.isEmpty()) {
            shown = text(light, 25.5f, SOFT);
            shown.setText(value);
            shown.setSingleLine(true);
            shown.setEllipsize(TextUtils.TruncateAt.END);
            shown.setMaxWidth(u(360));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = u(18);
            row.addView(shown, lp);
        }
        if (kind == OPENS) {
            TextView arrow = text(light, 32, GREY);
            arrow.setText("\u203a");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = u(14);
            row.addView(arrow, lp);
        }
        row.setTag(name);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = u(2);
        menuRows.addView(row, rowLp);
        menuActions.add(action);
        menuViews.add(row);
        menuLeft.add(null);
        menuRight.add(null);
        menuValues.add(shown);
        menuValueText.add(value);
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
                box.setCornerRadius(u(14));
                chosen = row;
            }
            row.setBackground(box);
            TextView name = (TextView) row.getTag();
            name.setTypeface(on ? regular : light);
            name.setTextColor(on ? Color.WHITE : GREY);
            // A value that Left and Right change shows its arrows while its row is chosen.
            TextView value = menuValues.get(i);
            if (value != null && menuLeft.get(i) != null) {
                value.setText(on ? "\u2039  " + menuValueText.get(i) + "  \u203a" : menuValueText.get(i));
                value.setTextColor(on ? Color.WHITE : SOFT);
            }
        }
        final View target = chosen;
        // Once laid out: the rows scroll inside the height they are allowed, keeping the chosen one in view.
        menuScroll.post(() -> {
            if (target == null) return;
            int top = menuScroll.getScrollY(), tall = menuScroll.getHeight();
            if (tall <= 0) return;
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
        // The names step back while Home settings is open; an app's own options leave its name bright.
        scroll.setAlpha(next == MENU && menuReturn == TOP ? 0.45f : 1f);
        if (next == MENU) notice.setVisibility(View.GONE);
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
                if (wakes(event)) return true;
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
                if (wakes(event)) return true;
                // The remote's own play keys work the music control from anywhere on this screen.
                android.media.session.MediaController session = musicSession();
                if (session == null) return super.dispatchKeyEvent(event);
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    boolean paused = stateOf(session) == android.media.session.PlaybackState.STATE_PAUSED;
                    if (key == KeyEvent.KEYCODE_MEDIA_NEXT) musicPress(2);
                    else if (key == KeyEvent.KEYCODE_MEDIA_PREVIOUS) musicPress(0);
                    else if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || paused == (key == KeyEvent.KEYCODE_MEDIA_PLAY)) {
                        musicPress(1);
                    }
                }
                return true;
            default:
                // Any other button, volume say, still does its own work, and also brings the home screen back.
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    restartIdle();
                    wake();
                    introFinish();
                }
                return super.dispatchKeyEvent(event);
        }
    }

    /**
     * Every press starts the wait for the idle screen again. While the idle screen is up, the first press only
     * wakes the home screen: the whole of that press, down to up, is used up and does nothing else.
     */
    private boolean wakes(KeyEvent event) {
        int key = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (swallowKey == key) {
            if (!down) swallowKey = -1;
            return true;
        }
        if (down) restartIdle();
        if (introArmed) {
            // Any button ends the opening at once, and that press does nothing else.
            if (down) {
                swallowKey = key;
                introFinish();
            }
            return true;
        }
        if (!idle) return false;
        if (down) {
            swallowKey = key;
            wake();
        }
        return true;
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
                    // Back puts the control away, as a hold of OK does; Left only steps off it.
                    dismissMusic();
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
                // On a row with a value to change, Left and Right change it. Otherwise Left climbs a level, as
                // Back always does.
                Runnable change = !left && !right || menuIndex >= menuActions.size() ? null
                        : left ? menuLeft.get(menuIndex) : menuRight.get(menuIndex);
                if (change != null) {
                    if (first) change.run();
                } else if ((back || left) && first) {
                    if (menuReturn == TOP && creditsPage >= 0) {
                        creditsPage = -1;
                        menuIndex = ROW_CREDITS;
                        fillOptions();
                    } else if (menuReturn == TOP && optionsGroup != P_ROOT) {
                        // A page reached from another page goes back to that page, on the row that opened it.
                        if (optionsGroup == P_PLACE) {
                            citySearch++;
                            optionsGroup = P_WEATHER;
                            menuIndex = ROW_PLACE;
                        } else if (optionsGroup == P_PHOTO) {
                            optionsGroup = P_WALL;
                            menuIndex = ROW_PHOTO;
                        } else {
                            menuIndex = optionsGroup;
                            optionsGroup = P_ROOT;
                        }
                        unlinkArmed = false;
                        fillOptions();
                    } else {
                        setState(menuReturn);
                    }
                } else if ((up || down) && menuActions.isEmpty()) {
                    // A page with nothing to choose: Up and Down move the page itself.
                    menuScroll.scrollBy(0, u(down ? 120 : -120));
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
                            optionsGroup = P_PROFILE;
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
