package com.bkggds.denrecorder;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.StatusBarManager;
import android.animation.ValueAnimator;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.MediaMetadataRetriever;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    public static final String EXTRA_AUTO_START =
            "com.bkggds.denrecorder.extra.AUTO_START";

    private static final int REQ_PROJECTION = 1001;
    private static final int REQ_PERMISSIONS = 1002;
    private static final int REQ_MEDIA = 1003;
    private static final int REQ_WRITE_SETTINGS = 1003;
    private static final int REQ_OVERLAY = 1004;
    private static final int REQ_FOLDER = 1005;
    private static final int REQ_REGION_OVERLAY = 1012;

    /** Every file DenRecorder writes starts with this name. */
    private static final String SCREEN_RECORDING_PREFIX = "DenRecorder_";

    /** How much of the video around a marked highlight is offered for the cut. */
    private static final long PREFERRED_MARK_BEFORE_MS = 8_000L;
    private static final long PREFERRED_MARK_AFTER_MS = 5_000L;

    // Shadcn-style palette (zinc scale).
    // The Sakuga palette: white paper, ink and lavender lines, periwinkle
    // controls with a hard lavender shadow, and pink for impact. Settings →
    // Theme switches to the dark paper or follows the system.
    private int BG;
    private int CARD;
    private int BORDER;
    private int TEXT;
    private int MUTED;
    private int FAINT;
    private int PRIMARY;
    private int PRIMARY_FG;
    private int RED;
    private int GREEN;
    private int NAV;
    private int NAV_ACTIVE;
    /** The outline of a control: the ink line the whole style is drawn with. */
    private int INK;
    /** The hard, blur-less shadow under a control. */
    private int SOFT;
    /** The accent that lands with an impact: bursts, the record dot, errors. */
    private int ACCENT;
    private boolean lightTheme;

    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;

    private SharedPreferences prefs;
    private Handler handler;

    private int screen = 0; // 0 = record, 1 = settings, 2 = recordings
    private FrameLayout rootView;
    private Burst burst;
    private TextView screenTitle;
    private ImageView backButton;
    private ImageView settingsButton;
    private ScrollView homeScroll;
    private ScrollView settingsScroll;
    private ScrollView recordingsScroll;
    private LinearLayout homeList;
    private LinearLayout settingsList;
    /** The tab of each settings part, and the card it shows. */
    private final List<View> settingsSections = new ArrayList<>();
    private WebView settingsTabsWeb;
    private boolean settingsTabsReady;
    private LinearLayout recordingsPageList;
    private boolean settingsRevealed;
    private boolean recordingsRevealed;
    private int selectedSettingsTab = -1;

    private TextView heroTitle;
    private TextView heroBody;
    private TextView statusView;
    private LinearLayout mainButton;
    private ImageView mainIcon;
    private TextView mainLabel;
    /** Pins a highlight while a recording runs, on the record screen. */
    private LinearLayout markButton;
    private TextView markLabel;

    private TextView resolutionValueView;
    private TextView regionValueView;
    /** Set when the area frame was asked for but the overlay permission is missing. */
    private boolean pendingRegionPick;
    private TextView bitrateValueView;
    private TextView fpsValueView;
    private TextView codecValueView;
    private TextView audioValueView;
    private TextView batteryValueView;
    private TextView tileValueView;
    private TextView captureScopeValueView;
    private TextView languageValueView;
    private TextView themeValueView;
    private TextView islandValueView;
    private TextView islandModeValueView;
    private TextView shizukuValueView;
    private TextView storageValueView;
    /** The size limit for the recordings folder (0 = none). */
    private TextView storageCapValueView;
    private TextView orientationValueView;
    private TextView drawValueView;
    private TextView performanceValueView;
    private View recordingDot;
    private ValueAnimator dotAnimator;

    private LinearLayout recordingsList;
    private TextView recordingsSummary;
    private TextView recordingsHint;
    /** The count and size line, kept so Select mode can put it back. */
    private String recordingsSummaryText = "";
    /** Search text and order of the recordings list. */
    private String recSearch = "";
    private int recSort;
    private EditText recordingsSearchField;
    private TextView recSortChip;
    private boolean recordingsSelectMode;
    /** What the rows on screen were built from, to skip needless rebuilds. */
    private String recordingsSignature = "";
    private boolean recordingsLoaded;
    /** The last list read, so changing the mode can redraw without a read. */
    private final List<Recording> recordingsCache = new ArrayList<>();
    /** How many rows "All" shows; "Show more" adds to it. */
    private int recordingsVisible = 20;
    /** Set when only the number of rows changed, so the list is drawn again. */
    private boolean recordingsRedraw;
    /** The rows rise in once, not on every redraw (typing, selecting, sorting). */
    private boolean rowsEntered;
    private boolean enterRows;
    /** The videos permission is asked for once, the first time the tab opens. */
    private boolean askedMediaAccess;
    private static final int RECORDINGS_STEP = 40;
    private boolean recordingsQuerying;
    private boolean recordingsQueryAgain;
    private final java.util.LinkedHashSet<String> selectedRecordings =
            new java.util.LinkedHashSet<>();
    /**
     * The selection dot of every row on screen. Select mode only shows or hides
     * them, instead of building the whole list again (which made the tap feel
     * like a hitch).
     */
    private final java.util.HashMap<String, ImageView> rowDots =
            new java.util.HashMap<>();
    private final java.util.HashMap<String, View> rowViews =
            new java.util.HashMap<>();
    private TextView selectButton;
    private TextView selectAllButton;
    private TextView deleteSelectedButton;
    private LinearLayout selectionActionRow;

    private LinearLayout navRecord;
    private LinearLayout navRecordings;
    private LinearLayout navSettings;
    private ImageView navRecordIcon;
    private ImageView navRecordingsIcon;
    private ImageView navSettingsIcon;
    private TextView navRecordLabel;
    private TextView navRecordingsLabel;
    private TextView navSettingsLabel;

    private Object backCallback;

    private int audioSource = ScreenRecorder.AUDIO_INTERNAL;
    private int resWidth;          // 0 = native
    private int videoFps = 60;
    private int bitrateMbps = 32;
    private String codec = "avc";
    private String language = "en";
    private String theme = "auto";
    private String orientation = "auto";
    private boolean drawOverlay = true;
    private int drawSize = 1;
    private boolean drawAutoHide;
    private TextView drawSizeValueView;
    private TextView drawModeValueView;
    /** What turning the display off does: "stop" or "resume" when it is back. */
    private String screenOffAction = "stop";
    private TextView screenOffValueView;
    /** The GitHub release, when it is newer than this build. */
    private UpdateChecker.Release pendingUpdate;
    private boolean updateChecking;
    private boolean updateDownloading;
    /** The APK waiting for the one-time "install apps" permission. */
    private java.io.File pendingInstall;
    private TextView updateValueView;
    /** What the updates row says; kept while Settings is not built yet. */
    private String updateState;
    private LinearLayout updateBanner;
    private TextView updateBannerText;
    private boolean perfMode = true;
    private boolean pendingStart;
    private boolean sawRecording;
    private boolean projectionRequested;
    private boolean uiRecording;
    private boolean dialogShown;
    private long stopDetectedAt;

    /** The "working on it" card, shown while a cut is written. */
    private Dialog busyDialog;
    private WebView busyProgress;
    private boolean busyProgressReady;
    private boolean busyProgressReachedEnd;
    private float busyProgressValue;
    private Runnable pendingTrimSuccess;

    private final ExecutorService thumbPool =
            Executors.newFixedThreadPool(2, runnable -> {
                Thread thread = new Thread(runnable, "thumbnail");
                // Thumbnails are never worth taking a frame away from the UI
                // thread (or from a game the phone is recording).
                android.os.Process.setThreadPriority(
                        android.os.Process.THREAD_PRIORITY_BACKGROUND);
                return thread;
            });
    private final LruCache<String, Bitmap> thumbCache = new LruCache<String, Bitmap>(48);

    /** The folder recordings are saved in, relative to shared storage. */
    /** Reads the theme choice and fills the palette that matches it. */
    private void applyTheme() {
        String mode = prefs == null ? "auto" : prefs.getString("theme", "auto");
        boolean light = "light".equals(mode) || ("auto".equals(mode) && systemIsLight());
        lightTheme = light;
        if (light) {
            BG = Color.parseColor("#FFFFFF");
            CARD = Color.parseColor("#FFFFFF");
            BORDER = Color.parseColor("#DCDAF0");
            TEXT = Color.parseColor("#1D1A4A");
            MUTED = Color.parseColor("#8580B0");
            FAINT = Color.parseColor("#A29DC7");
            PRIMARY = Color.parseColor("#8F8DF7");
            PRIMARY_FG = Color.WHITE;
            RED = Color.parseColor("#F0435E");
            GREEN = Color.parseColor("#2FA36B");
            NAV = Color.parseColor("#FFFFFF");
            NAV_ACTIVE = Color.parseColor("#F4F3FC");
            INK = Color.parseColor("#1D1A4A");
            SOFT = Color.parseColor("#B8B3FF");
            ACCENT = Color.parseColor("#FF5FA8");
        } else {
            BG = Color.parseColor("#14122B");
            CARD = Color.parseColor("#1D1A4A");
            BORDER = Color.parseColor("#3A3570");
            TEXT = Color.parseColor("#F4F3FC");
            MUTED = Color.parseColor("#B8B3FF");
            FAINT = Color.parseColor("#8580B0");
            PRIMARY = Color.parseColor("#8F8DF7");
            PRIMARY_FG = Color.WHITE;
            RED = Color.parseColor("#FF5F7E");
            GREEN = Color.parseColor("#4ED6A0");
            NAV = Color.parseColor("#1D1A4A");
            NAV_ACTIVE = Color.parseColor("#2A2658");
            INK = Color.parseColor("#8580B0");
            SOFT = Color.parseColor("#2A2658");
            ACCENT = Color.parseColor("#FF5FA8");
        }
    }

    private boolean systemIsLight() {
        try {
            int mode = getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
            return mode != android.content.res.Configuration.UI_MODE_NIGHT_YES;
        } catch (Exception e) {
            return false;
        }
    }

    /** Status and navigation bars follow the theme, icons included. */
    private void styleSystemBars() {
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        int flags = 0;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= lightTheme ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0;
        }
        if (Build.VERSION.SDK_INT >= 26) {
            flags |= lightTheme ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0;
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private String saveFolder() {
        String folder = prefs.getString("saveFolder", "Movies/Screen Recorder");
        if (folder == null) folder = "Movies/Screen Recorder";
        folder = folder.replaceAll("^/+", "").replaceAll("/+$", "");
        return folder.isEmpty() ? "Movies/Screen Recorder" : folder;
    }

    /** The area frame runs in another window; it says so when it was saved. */
    private final android.content.BroadcastReceiver regionSaved =
            new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    updateRegionValue();
                }
            };

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            updateUi();
            // A second is only needed for the timer; with nothing recording the
            // screen is static and a slower check costs nothing.
            handler.postDelayed(this, RecorderService.isRecording || sawRecording
                    ? 1_000 : 2_500);
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(LocaleHelper.PREFS, MODE_PRIVATE);
        try {
            android.content.IntentFilter filter =
                    new android.content.IntentFilter(RegionPickerService.ACTION_SAVED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(regionSaved, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(regionSaved, filter);
            }
        } catch (Exception ignored) { }
        // A recording that was killed (update, force-stop, low memory) can leave
        // the screen rotation locked where it recorded; opening the app puts the
        // user's own setting back.
        RotationLock.restoreIfStale(this);
        applyTheme();
        styleSystemBars();

        audioSource = prefs.getInt("audio", ScreenRecorder.AUDIO_INTERNAL);
        resWidth = prefs.getInt("resWidth", 0);
        videoFps = prefs.getInt("fps", 60);
        bitrateMbps = prefs.getInt("bitrateMbps", 32);
        codec = prefs.getString("codec", "avc");
        language = LocaleHelper.chosen(this);
        theme = prefs.getString("theme", "auto");
        orientation = prefs.getString("orientation", "auto");
        perfMode = prefs.getBoolean("perfMode", true);
        drawOverlay = prefs.getBoolean("drawOverlay", true);
        drawSize = prefs.getInt("drawSize", 1);
        drawAutoHide = prefs.getBoolean("drawAutoHide", false);
        screenOffAction = prefs.getString("screenOffAction", "stop");
        // Recent/all tabs and the "All videos" filter control were removed;
        // discard an old filter preference so upgrades always show the full list.
        prefs.edit().remove("recFilter").apply();
        recSort = prefs.getInt("recSort", 0);
        handler = new Handler(Looper.getMainLooper());
        buildUi();
        boolean openSettings = prefs.getBoolean("openSettingsNext", false);
        if (openSettings) prefs.edit().putBoolean("openSettingsNext", false).apply();
        showScreen(openSettings ? 1 : 0);
        updateQualityValues();
        updateAudioValue();
        updateBatteryValue();
        updateTileValue();
        updateLanguageValue();
        handleAutoStart(getIntent());
        maybeShowSetup();
        maybeCheckUpdates();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleAutoStart(intent);
    }

    /** Started from the Quick Settings tile: go straight to the capture prompt. */
    private void handleAutoStart(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_AUTO_START, false)) return;
        intent.removeExtra(EXTRA_AUTO_START);
        if (RecorderService.isRecording) return;
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing() && !projectionRequested && !pendingStart) {
                    beginStart();
                }
            }
        }, 300);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (!"auto".equals(prefs.getString("theme", "auto"))) return;
        boolean wasLight = lightTheme;
        if (wasLight != systemIsLight()) recreate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(poll);
        handler.post(poll);
        updateBatteryValue();
        updateShizukuValue();
        // Keep the phone's own rotation at hand, so a game that turns the
        // screen sideways can be undone when the recording ends.
        RotationLock.rememberUserLock(this);
        updateRegionValue();
        // The update was waiting for "install unknown apps": the user may have
        // just allowed it, so the install goes on without another tap.
        if (pendingInstall != null && canInstallUpdates()) {
            java.io.File apk = pendingInstall;
            pendingInstall = null;
            UpdateChecker.install(this, apk);
        }
        // A recording that went on while another app was in front: bring the
        // pulsing dot back now that this screen is the one in front again.
        if (uiRecording && RecorderService.isRecording) startDotAnimation();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Nothing here has to run while another app is in front: the recording
        // carries on in the service, and the poll and the dot (a 60 fps
        // animation of its own) are put away so a game and the shade stay
        // smooth.
        handler.removeCallbacks(poll);
        stopDotAnimation();
    }

    /**
     * The notification shade, the capture dialog or a floating window takes the
     * focus away without pausing this screen. The pulsing dot is a redraw every
     * frame, so it is stopped for as long as something else is on top.
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            // The shade, the capture dialog or a floating window is on top:
            // nothing on this screen is visible, so neither the refresh nor the
            // pulsing dot (a redraw every frame) has to run.
            handler.removeCallbacks(poll);
            stopDotAnimation();
        } else {
            handler.removeCallbacks(poll);
            handler.post(poll);
            if (uiRecording && RecorderService.isRecording) startDotAnimation();
        }
    }

    @Override
    protected void onDestroy() {
        hideBusy();
        if (settingsTabsWeb != null) {
            settingsTabsWeb.stopLoading();
            settingsTabsWeb.removeJavascriptInterface("SettingsTabsBridge");
            settingsTabsWeb.destroy();
            settingsTabsWeb = null;
        }
        try {
            unregisterReceiver(regionSaved);
        } catch (Exception ignored) { }
        if (dotAnimator != null) {
            dotAnimator.cancel();
            dotAnimator = null;
        }
        try { thumbPool.shutdownNow(); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (screen != 0) {
            showScreen(0);
            return;
        }
        super.onBackPressed();
    }

    /** Back goes to the record screen first, it only leaves the app from there. */
    @SuppressWarnings("NewApi")
    private void updateBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            android.window.OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
            if (backCallback != null) {
                dispatcher.unregisterOnBackInvokedCallback(
                        (android.window.OnBackInvokedCallback) backCallback);
                backCallback = null;
            }
            if (screen != 0) {
                android.window.OnBackInvokedCallback callback = this::showRecordScreen;
                dispatcher.registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
                backCallback = callback;
            }
        } catch (Exception ignored) { }
    }

    private void showRecordScreen() {
        showScreen(0);
    }

    // ---------- UI ----------

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);
        rootView = root;

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(MATCH, MATCH));

        // Top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(10), dp(8) + barHeight("status_bar_height"), dp(10), dp(6));
        column.addView(topBar, new LinearLayout.LayoutParams(MATCH, WRAP));

        backButton = iconButton(R.drawable.ic_back, FAINT);
        backButton.setOnClickListener(v -> showScreen(0));
        topBar.addView(backButton, new LinearLayout.LayoutParams(dp(40), dp(40)));
        backButton.setVisibility(View.GONE);

        screenTitle = label(getString(R.string.app_name), 22, TEXT, true);
        screenTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        LinearLayout.LayoutParams titleParams =
                new LinearLayout.LayoutParams(0, WRAP, 1f);
        titleParams.setMargins(dp(8), 0, 0, 0);
        topBar.addView(screenTitle, titleParams);

        settingsButton = iconButton(R.drawable.ic_settings, MUTED);
        settingsButton.setOnClickListener(v -> showScreen(1));
        topBar.addView(settingsButton, new LinearLayout.LayoutParams(dp(40), dp(40)));

        // Screens
        FrameLayout content = new FrameLayout(this);
        column.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(true);
        homeScroll.setClipToPadding(false);
        homeScroll.setPadding(dp(20), dp(6), dp(20), dp(120));
        content.addView(homeScroll, new FrameLayout.LayoutParams(MATCH, MATCH));

        settingsScroll = new ScrollView(this);
        settingsScroll.setFillViewport(true);
        settingsScroll.setClipToPadding(false);
        settingsScroll.setPadding(dp(20), dp(6), dp(20), dp(120));
        content.addView(settingsScroll, new FrameLayout.LayoutParams(MATCH, MATCH));
        settingsScroll.setVisibility(View.GONE);

        recordingsScroll = new ScrollView(this);
        recordingsScroll.setFillViewport(true);
        recordingsScroll.setClipToPadding(false);
        recordingsScroll.setPadding(dp(20), dp(6), dp(20), dp(120));
        content.addView(recordingsScroll, new FrameLayout.LayoutParams(MATCH, MATCH));
        recordingsScroll.setVisibility(View.GONE);

        // Only the screen that opens first is built here. Settings and the
        // recordings are built the first time they are opened: building all
        // three made the app take a noticeable moment to show its window.
        buildHome();

        // Floating bottom navigation bar
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackground(control(NAV, 26, 3f, 5f));
        nav.setPadding(dp(6), dp(6), dp(6), dp(6));

        navRecord = navItem(R.drawable.ic_record, getString(R.string.nav_record));
        navRecordIcon = (ImageView) navRecord.getChildAt(0);
        navRecordLabel = (TextView) navRecord.getChildAt(1);
        navRecord.setOnClickListener(v -> showScreen(0));
        nav.addView(navRecord, navItemParams());

        navRecordings = navItem(R.drawable.ic_video, getString(R.string.nav_recordings));
        navRecordingsIcon = (ImageView) navRecordings.getChildAt(0);
        navRecordingsLabel = (TextView) navRecordings.getChildAt(1);
        navRecordings.setOnClickListener(v -> showScreen(2));
        nav.addView(navRecordings, navItemParams());

        navSettings = navItem(R.drawable.ic_settings, getString(R.string.nav_settings));
        navSettingsIcon = (ImageView) navSettings.getChildAt(0);
        navSettingsLabel = (TextView) navSettings.getChildAt(1);
        navSettings.setOnClickListener(v -> showScreen(1));
        nav.addView(navSettings, navItemParams());

        FrameLayout.LayoutParams navParams =
                new FrameLayout.LayoutParams(dp(330), WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        navParams.setMargins(0, 0, 0, dp(18) + barHeight("navigation_bar_height"));
        root.addView(nav, navParams);

        // The impact overlay sits on top of the whole screen and never takes a
        // touch: it only draws the burst a press throws off.
        burst = new Burst(this);
        burst.setColors(INK, SOFT, ACCENT);
        burst.setClickable(false);
        burst.setFocusable(false);
        root.addView(burst, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    /** Throws a manga burst out of the middle of a control. */
    private void fireBurst(View anchor) {
        if (burst == null || anchor == null || rootView == null) return;
        int[] point = new int[2];
        int[] origin = new int[2];
        anchor.getLocationInWindow(point);
        rootView.getLocationInWindow(origin);
        burst.play(point[0] - origin[0] + anchor.getWidth() / 2f,
                point[1] - origin[1] + anchor.getHeight() / 2f);
    }

    private void buildHome() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        homeScroll.addView(list, new ScrollView.LayoutParams(MATCH, WRAP));
        homeList = list;

        LinearLayout hero = card();
        hero.setPadding(dp(20), dp(20), dp(20), dp(20));
        list.addView(hero, lp(MATCH, WRAP, 0, 8, 0, 0));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(titleRow, lp(MATCH, WRAP, 0, 0, 0, 0));

        recordingDot = new View(this);
        recordingDot.setBackground(round(ACCENT, 6, 0));
        recordingDot.setVisibility(View.GONE);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotParams.setMargins(0, dp(2), dp(12), 0);
        titleRow.addView(recordingDot, dotParams);

        heroTitle = label(getString(R.string.hero_ready_title), 26, TEXT, true);
        heroTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        titleRow.addView(heroTitle, new LinearLayout.LayoutParams(WRAP, WRAP));

        heroBody = label("", 13, MUTED, false);
        heroBody.setLineSpacing(dp(3), 1f);
        hero.addView(heroBody, lp(MATCH, WRAP, 0, 8, 0, 0));

        statusView = label(getString(R.string.status_ready, saveFolder()), 13, MUTED, false);
        statusView.setLineSpacing(dp(2), 1f);
        hero.addView(statusView, lp(MATCH, WRAP, 0, 14, 0, 0));

        // A newer release is offered here, where the app opens: one tap and
        // the update is on its way.
        updateBanner = new LinearLayout(this);
        updateBanner.setOrientation(LinearLayout.HORIZONTAL);
        updateBanner.setGravity(Gravity.CENTER_VERTICAL);
        updateBanner.setBackground(round(CARD, 12, BORDER));
        updateBanner.setPadding(dp(14), dp(12), dp(14), dp(12));
        updateBanner.setClickable(true);
        updateBanner.setFocusable(true);
        updateBanner.setVisibility(View.GONE);

        ImageView updateIcon = new ImageView(this);
        updateIcon.setImageResource(R.drawable.ic_update);
        updateIcon.setColorFilter(MUTED);
        updateBanner.addView(updateIcon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        updateBannerText = label("", 13, TEXT, false);
        updateBannerText.setMaxLines(1);
        updateBannerText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams bannerTextParams =
                new LinearLayout.LayoutParams(0, WRAP, 1f);
        bannerTextParams.setMargins(dp(10), 0, dp(8), 0);
        updateBanner.addView(updateBannerText, bannerTextParams);

        ImageView bannerChevron = new ImageView(this);
        bannerChevron.setImageResource(R.drawable.ic_chevron);
        bannerChevron.setColorFilter(FAINT);
        updateBanner.addView(bannerChevron, new LinearLayout.LayoutParams(dp(16), dp(16)));
        updateBanner.setOnClickListener(v -> showUpdateCard());
        pressEffect(updateBanner);
        list.addView(updateBanner, lp(MATCH, WRAP, 0, 10, 0, 0));

        // Icon and label sit together in the middle: a Button would push the
        // icon to its edge, far from the text.
        mainButton = new LinearLayout(this);
        mainButton.setOrientation(LinearLayout.HORIZONTAL);
        mainButton.setGravity(Gravity.CENTER);
        mainButton.setClickable(true);
        mainButton.setFocusable(true);

        mainIcon = new ImageView(this);
        mainButton.addView(mainIcon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        mainLabel = label("", 16, PRIMARY_FG, true);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(WRAP, WRAP);
        labelParams.setMargins(dp(10), 0, 0, 0);
        mainButton.addView(mainLabel, labelParams);

        setMainButton(false);
        mainButton.setOnClickListener(v -> onMainButton());
        pressEffect(mainButton);
        list.addView(mainButton, lp(MATCH, dp(52), 0, 16, 0, 0));

        // While a recording runs, the good moments are pinned here as well:
        // the floating drawing bar and the notification do the same from inside
        // a game, this one is for when the app is the screen in front.
        markButton = new LinearLayout(this);
        markButton.setOrientation(LinearLayout.HORIZONTAL);
        markButton.setGravity(Gravity.CENTER);
        markButton.setClickable(true);
        markButton.setFocusable(true);
        markButton.setBackground(control(NAV_ACTIVE, 14, 2.5f, 3f));
        ImageView markIcon = new ImageView(this);
        markIcon.setImageResource(R.drawable.ic_mark);
        markIcon.setColorFilter(ACCENT);
        markButton.addView(markIcon, new LinearLayout.LayoutParams(dp(17), dp(17)));
        markLabel = label(getString(R.string.overlay_mark), 14, TEXT, true);
        LinearLayout.LayoutParams markLabelParams = new LinearLayout.LayoutParams(WRAP, WRAP);
        markLabelParams.setMargins(dp(8), 0, 0, 0);
        markButton.addView(markLabel, markLabelParams);
        markButton.setVisibility(View.GONE);
        markButton.setOnClickListener(v -> {
            RecorderService.requestMark(this);
            updateMarkButton();
            pop(markButton);
        });
        pressEffect(markButton);
        list.addView(markButton, lp(MATCH, dp(44), 0, 10, 0, 0));

        TextView hint = label(getString(R.string.hint_home), 12, FAINT, false);
        hint.setLineSpacing(dp(3), 1f);
        list.addView(hint, lp(MATCH, WRAP, 0, 18, 0, 0));

        // The home screen is on show at start: let its parts rise in.
        revealChildren(list, 55);
    }

    private void buildSettings() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        settingsScroll.addView(list, new ScrollView.LayoutParams(MATCH, WRAP));
        settingsList = list;

        // Sakuga tabs live in a small WebView; Java remains responsible for
        // showing the corresponding native settings panel.
        settingsTabsWeb = new WebView(this);
        settingsTabsWeb.setBackgroundColor(Color.TRANSPARENT);
        settingsTabsWeb.setOverScrollMode(View.OVER_SCROLL_NEVER);
        settingsTabsWeb.setHorizontalScrollBarEnabled(false);
        settingsTabsWeb.setVerticalScrollBarEnabled(false);
        settingsTabsWeb.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        settingsTabsWeb.getSettings().setJavaScriptEnabled(true);
        settingsTabsWeb.getSettings().setAllowFileAccess(true);
        settingsTabsWeb.getSettings().setSupportZoom(false);
        settingsTabsWeb.addJavascriptInterface(new SettingsTabsBridge(), "SettingsTabsBridge");
        settingsTabsWeb.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                if (view != settingsTabsWeb) return;
                settingsTabsReady = true;
                view.evaluateJavascript("document.querySelector('sakuga-tabs').selected="
                        + Math.max(0, selectedSettingsTab), null);
            }
        });
        list.addView(settingsTabsWeb, lp(MATCH, dp(54), 0, 4, 0, 0));
        settingsTabsWeb.loadDataWithBaseURL("file:///android_asset/",
                settingsTabsHtml(), "text/html", "UTF-8", null);

        // General comes first: the everyday parts, so they are one tap away.
        LinearLayout generalCard = settingsSection(list);
        batteryValueView = addRow(generalCard, R.drawable.ic_battery, R.string.row_battery,
                "", true, this::requestBatteryExemption);
        divider(generalCard);
        tileValueView = addRow(generalCard, R.drawable.ic_tile, R.string.row_tile,
                "", true, this::requestTile);
        divider(generalCard);
        captureScopeValueView = addRow(generalCard, R.drawable.ic_screen,
                R.string.row_capture_scope, "", true, this::chooseCaptureScope);
        divider(generalCard);
        screenOffValueView = addRow(generalCard, R.drawable.ic_screen, R.string.row_screen_off,
                "", true, this::chooseScreenOff);
        divider(generalCard);
        addHint(generalCard, R.string.hint_screen_off);
        divider(generalCard);
        languageValueView = addRow(generalCard, R.drawable.ic_language, R.string.row_language,
                "", true, this::chooseLanguage);
        divider(generalCard);
        themeValueView = addRow(generalCard, R.drawable.ic_theme, R.string.row_theme,
                "", true, this::chooseTheme);
        divider(generalCard);
        storageValueView = addRow(generalCard, R.drawable.ic_folder, R.string.row_storage,
                saveFolder(), true, this::chooseSaveFolder);
        divider(generalCard);
        storageCapValueView = addRow(generalCard, R.drawable.ic_chip,
                R.string.row_storage_cap, "", true, this::chooseStorageCap);
        divider(generalCard);
        addHint(generalCard, R.string.hint_storage_cap);
        divider(generalCard);
        orientationValueView = addRow(generalCard, R.drawable.ic_screen, R.string.row_orientation,
                "", true, this::chooseOrientation);
        divider(generalCard);
        addHint(generalCard, R.string.hint_orientation);

        LinearLayout qualityCard = settingsSection(list);
        resolutionValueView = addRow(qualityCard, R.drawable.ic_screen, R.string.row_resolution,
                "", true, this::chooseResolution);
        divider(qualityCard);
        regionValueView = addRow(qualityCard, R.drawable.ic_rect, R.string.row_region,
                "", true, this::chooseRegion);
        divider(qualityCard);
        bitrateValueView = addRow(qualityCard, R.drawable.ic_video, R.string.row_quality,
                "", true, this::chooseBitrate);
        divider(qualityCard);
        fpsValueView = addRow(qualityCard, R.drawable.ic_record, R.string.row_fps,
                "", true, this::chooseFps);
        divider(qualityCard);
        performanceValueView = addRow(qualityCard, R.drawable.ic_chip, R.string.row_performance,
                "", true, this::togglePerformance);
        divider(qualityCard);
        codecValueView = addRow(qualityCard, R.drawable.ic_chip, R.string.row_codec,
                "", true, this::chooseCodec);
        divider(qualityCard);
        addHint(qualityCard, R.string.hint_performance);

        LinearLayout audioCard = settingsSection(list);
        audioValueView = addRow(audioCard, R.drawable.ic_mic, R.string.row_audio,
                "", true, this::chooseAudioSource);

        // Drawing has a tab of its own: everything that puts something on the
        // screen belongs together, apart from the recording settings.
        LinearLayout drawCard = settingsSection(list);
        drawValueView = addRow(drawCard, R.drawable.ic_pen, R.string.row_draw,
                "", true, this::toggleDrawOverlay);
        divider(drawCard);
        drawSizeValueView = addRow(drawCard, R.drawable.ic_rect, R.string.row_draw_size,
                "", true, this::chooseDrawSize);
        divider(drawCard);
        drawModeValueView = addRow(drawCard, R.drawable.ic_screen, R.string.row_draw_mode,
                "", true, this::chooseDrawMode);
        divider(drawCard);
        addHint(drawCard, R.string.hint_draw_mode);

        // Everything that goes through Shizuku lives in one tab as well.
        LinearLayout shizukuCard = settingsSection(list);
        shizukuValueView = addRow(shizukuCard, R.drawable.ic_chip, R.string.row_shizuku,
                "", true, this::openShizukuStatus);
        // Super Island is a Xiaomi feature, so the rows only exist there.
        if (Island.isXiaomi()) {
            divider(shizukuCard);
            islandValueView = addRow(shizukuCard, R.drawable.ic_tile, R.string.row_island,
                    "", true, this::chooseIsland);
            divider(shizukuCard);
            islandModeValueView = addRow(shizukuCard, R.drawable.ic_rect,
                    R.string.row_island_mode, "", true, this::chooseIslandMode);
            divider(shizukuCard);
            addHint(shizukuCard, R.string.hint_island_beta);
        }

        LinearLayout aboutCard = settingsSection(list);
        addRow(aboutCard, R.drawable.ic_info, R.string.row_version, versionName(), false, null);
        divider(aboutCard);
        // Settings is built on first opening, possibly after the check has
        // finished: the row takes the state that is already known.
        updateValueView = addRow(aboutCard, R.drawable.ic_update, R.string.row_updates,
                updateState == null ? "" : updateState, true, this::onUpdatesRow);
        divider(aboutCard);
        addHint(aboutCard, R.string.hint_updates);
        divider(aboutCard);
        addRow(aboutCard, R.drawable.ic_link, R.string.row_github,
                getString(R.string.github_link), true, this::openGitHub);
        divider(aboutCard);
        addRow(aboutCard, R.drawable.ic_info, R.string.row_credit,
                getString(R.string.value_credit), false, null);
        divider(aboutCard);
        addRow(aboutCard, R.drawable.ic_info, R.string.row_sakuga_credit,
                getString(R.string.value_sakuga_credit), true, this::openSakugaVfx);

        selectSettingsTab(0);
    }

    /**
     * One settings part: its tab in the row and the card it shows. Only the
     * picked part is visible, so nothing has to be scrolled past.
     */
    private LinearLayout settingsSection(LinearLayout list) {
        LinearLayout section = card();
        list.addView(section, lp(MATCH, WRAP, 0, 10, 0, 0));
        settingsSections.add(section);
        return section;
    }

    private void selectSettingsTab(int index) { selectSettingsTab(index, true); }

    private void selectSettingsTab(int index, boolean updateTabs) {
        if (index < 0 || index >= settingsSections.size()) return;
        for (int i = 0; i < settingsSections.size(); i++) {
            boolean on = i == index;
            View section = settingsSections.get(i);
            section.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        selectedSettingsTab = index;
        if (settingsScroll != null) settingsScroll.scrollTo(0, 0);
        if (updateTabs && settingsTabsReady && settingsTabsWeb != null)
            settingsTabsWeb.evaluateJavascript("document.querySelector('sakuga-tabs').selected="
                    + index, null);
    }

    private String settingsTabsHtml() {
        String[] labels = new String[]{getString(R.string.tab_general),
                getString(R.string.tab_capture), getString(R.string.tab_audio),
                getString(R.string.tab_draw), getString(R.string.tab_shizuku),
                getString(R.string.tab_about)};
        String[] values = new String[]{"general", "capture", "audio", "drawing", "shizuku", "about"};
        StringBuilder options = new StringBuilder();
        for (int i = 0; i < labels.length; i++) {
            options.append("<option value=\"").append(values[i]).append("\">")
                    .append(escapeHtml(labels[i])).append("</option>");
        }
        try {
            java.io.InputStream in = getAssets().open("settings_tabs.html");
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[2048];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            in.close();
            String html = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            return html.replace("__OPTIONS__", options.toString())
                    .replace("__LABEL__", escapeHtml(getString(R.string.settings_sections)))
                    .replace("__INK__", colorCss(INK)).replace("__CARD__", colorCss(CARD))
                    .replace("__SOFT__", colorCss(SOFT)).replace("__ACCENT__", colorCss(ACCENT))
                    .replace("__DIM__", colorCss(FAINT));
        } catch (Exception e) {
            return "<html><body>Settings tabs unavailable</body></html>";
        }
    }

    private String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    private final class SettingsTabsBridge {
        @JavascriptInterface public void onChanged(int index, String value, String label) {
            handler.post(() -> selectSettingsTab(index, false));
        }
    }

    private void buildRecordings() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        recordingsScroll.addView(list, new ScrollView.LayoutParams(MATCH, WRAP));
        recordingsPageList = list;

        // Search a long list by name, folder, day or size, then narrow it by
        // order it.
        recordingsSearchField = new EditText(this);
        recordingsSearchField.setHint(getString(R.string.recordings_search));
        recordingsSearchField.setText(recSearch);
        recordingsSearchField.setTextColor(TEXT);
        recordingsSearchField.setHintTextColor(FAINT);
        recordingsSearchField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        recordingsSearchField.setSingleLine(true);
        recordingsSearchField.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        recordingsSearchField.setBackground(control(CARD, 14, 2.5f, 3f));
        recordingsSearchField.setPadding(dp(14), dp(10), dp(14), dp(10));
        list.addView(recordingsSearchField, lp(MATCH, WRAP, 0, 10, 0, 0));
        recordingsSearchField.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable text) {
                String value = text.toString().trim();
                if (value.equals(recSearch)) return;
                recSearch = value;
                recordingsVisible = 20;
                recordingsRedraw = true;
                // Typing is not the moment to build forty rows: the list is
                // drawn once the fingers rest.
                handler.removeCallbacks(searchApply);
                handler.postDelayed(searchApply, 180);
            }
        });

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        list.addView(controls, lp(MATCH, WRAP, 0, 8, 0, 0));

        recSortChip = chipLabel("");
        recSortChip.setOnClickListener(v -> chooseRecordingSort());
        controls.addView(recSortChip, new LinearLayout.LayoutParams(MATCH, WRAP));
        updateRecordingChips();

        LinearLayout summaryRow = new LinearLayout(this);
        summaryRow.setOrientation(LinearLayout.HORIZONTAL);
        summaryRow.setGravity(Gravity.CENTER_VERTICAL);
        list.addView(summaryRow, lp(MATCH, WRAP, 0, 12, 0, 0));

        recordingsSummary = label("", 12, FAINT, false);
        summaryRow.addView(recordingsSummary, new LinearLayout.LayoutParams(0, WRAP, 1f));

        selectAllButton = label("", 12, TEXT, true);
        selectAllButton.setGravity(Gravity.CENTER);
        selectAllButton.setPadding(dp(10), 0, dp(10), 0);
        selectAllButton.setVisibility(View.GONE);
        selectAllButton.setOnClickListener(v -> {
            pop(v);
            fireBurst(v);
            toggleSelectAllVisible();
        });
        deleteSelectedButton = label("", 12, RED, true);
        deleteSelectedButton.setGravity(Gravity.CENTER);
        deleteSelectedButton.setPadding(dp(10), 0, dp(10), 0);
        deleteSelectedButton.setVisibility(View.GONE);
        deleteSelectedButton.setOnClickListener(v -> confirmDeleteSelected());

        selectButton = label(getString(R.string.select_recordings), 12, TEXT, true);
        selectButton.setGravity(Gravity.CENTER);
        selectButton.setMinimumHeight(dp(38));
        selectButton.setPadding(dp(12), dp(7), dp(12), dp(7));
        selectButton.setOnClickListener(v -> setSelectMode(!recordingsSelectMode));
        summaryRow.addView(selectButton, new LinearLayout.LayoutParams(WRAP, WRAP));

        selectionActionRow = new LinearLayout(this);
        selectionActionRow.setOrientation(LinearLayout.HORIZONTAL);
        selectionActionRow.setVisibility(View.GONE);
        list.addView(selectionActionRow, lp(MATCH, dp(44), 0, 6, 0, 0));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(0, dp(40), 1f);
        actionParams.setMargins(0, 0, dp(8), 0);
        selectionActionRow.addView(selectAllButton, actionParams);
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(0, dp(40), 1f);
        selectionActionRow.addView(deleteSelectedButton, deleteParams);

        recordingsHint = label("", 12, FAINT, false);
        recordingsHint.setLineSpacing(dp(3), 1f);
        list.addView(recordingsHint, lp(MATCH, WRAP, 0, 4, 0, 0));

        recordingsList = new LinearLayout(this);
        recordingsList.setOrientation(LinearLayout.VERTICAL);
        list.addView(recordingsList, lp(MATCH, WRAP, 0, 10, 0, 0));
    }

    /** A small rounded control under the search field: sort and filter. */
    private final Runnable searchApply = new Runnable() {
        @Override
        public void run() {
            if (recordingsLoaded) renderRecordings(recordingsCache, true);
        }
    };

    private TextView chipLabel(String text) {
        TextView view = label(text, 12, MUTED, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(10), dp(9), dp(10), dp(9));
        view.setBackground(control(CARD, 11, 2f, 2f));
        view.setClickable(true);
        return view;
    }

    private void updateRecordingChips() {
        if (recSortChip != null) recSortChip.setText(sortName(recSort));
    }

    private String sortName(int which) {
        int res;
        switch (which) {
            case 1: res = R.string.sort_oldest; break;
            case 2: res = R.string.sort_largest; break;
            case 3: res = R.string.sort_smallest; break;
            case 4: res = R.string.sort_longest; break;
            case 5: res = R.string.sort_shortest; break;
            default: res = R.string.sort_newest; break;
        }
        return getString(res);
    }

    private void chooseRecordingSort() {
        String[] names = new String[6];
        for (int i = 0; i < names.length; i++) names[i] = sortName(i);
        showChoices(getString(R.string.sort_title), names, recSort, which -> {
            recSort = which;
            prefs.edit().putInt("recSort", recSort).apply();
            updateRecordingChips();
            recordingsVisible = 20;
            recordingsRedraw = true;
            renderRecordings(recordingsCache, true);
        });
    }

    /** The videos the search and order leave on screen. */
    private List<Recording> recordingsView(List<Recording> items) {
        List<Recording> out = new ArrayList<>();
        String query = recSearch == null ? "" : recSearch.toLowerCase(Locale.getDefault());
        for (Recording item : items) {
            if (!query.isEmpty() && !matchesSearch(item, query)) continue;
            out.add(item);
        }
        java.util.Comparator<Recording> order;
        switch (recSort) {
            case 1: order = (a, b) -> Long.compare(a.added, b.added); break;
            case 2: order = (a, b) -> Long.compare(b.size, a.size); break;
            case 3: order = (a, b) -> Long.compare(a.size, b.size); break;
            case 4: order = (a, b) -> Long.compare(b.duration, a.duration); break;
            case 5: order = (a, b) -> Long.compare(a.duration, b.duration); break;
            default: order = (a, b) -> Long.compare(b.added, a.added); break;
        }
        java.util.Collections.sort(out, order);
        return out;
    }

    private boolean matchesSearch(Recording item, String query) {
        if (item.name != null && item.name.toLowerCase(Locale.getDefault()).contains(query)) return true;
        if (item.folder != null && item.folder.toLowerCase(Locale.getDefault()).contains(query)) return true;
        if (dayLabel(item.added).toLowerCase(Locale.getDefault()).contains(query)) return true;
        return (item.width + "x" + item.height).contains(query.replace(" ", ""))
                || (item.width + "×" + item.height).contains(query.replace(" ", ""));
    }

    /**
     * Shows the recordings screen. Opening the tab never waits for MediaStore:
     * the list already read is drawn at once, and a background read only
     * rebuilds the rows when something really changed.
     */
    private void loadRecordings() {
        if (recordingsList == null) return;
        // Android 13 and later need this to see videos the app did not make;
        // without it the tab still lists the app's own recordings.
        if (Build.VERSION.SDK_INT >= 33 && !askedMediaAccess
                && !hasPermission(Manifest.permission.READ_MEDIA_VIDEO)) {
            askedMediaAccess = true;
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_VIDEO}, REQ_MEDIA);
        }
        if (recordingsHint != null) {
            recordingsHint.setText(getString(R.string.hint_recordings, saveFolder()));
        }
        if (!recordingsLoaded) {
            // First visit: the rows arrive with the read below in a moment, so
            // there is nothing to draw (and no "no recordings" flash).
            if (recordingsSummary != null) recordingsSummary.setText("");
        }
        queryRecordings();
    }

    /** Reads the list off the UI thread; asking again while it runs reads once more. */
    private void queryRecordings() {
        if (recordingsQuerying) {
            recordingsQueryAgain = true;
            return;
        }
        recordingsQuerying = true;
        new Thread(() -> {
            final List<Recording> items = readAllRecordings();
            handler.post(() -> {
                recordingsQuerying = false;
                renderRecordings(items);
                if (recordingsQueryAgain) {
                    recordingsQueryAgain = false;
                    queryRecordings();
                }
            });
        }, "rec-query").start();
    }

    /** Every recording MediaStore knows about, newest first. */
    private List<Recording> readAllRecordings() {
        List<Recording> items = new ArrayList<>();
        // Recordings are found by their name, not by the folder, so the list
        // keeps showing everything after "Save to" was changed. "Download" goes
        // into MediaStore's downloads collection, everything else into videos.
        try {
            readRecordings(items, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null);
            if (Build.VERSION.SDK_INT >= 29) {
                readRecordings(items, MediaStore.Downloads.EXTERNAL_CONTENT_URI, "video/mp4");
            }
        } catch (Exception ignored) { }
        // A video saved in Download shows up in both collections; keep it once.
        java.util.LinkedHashMap<String, Recording> unique = new java.util.LinkedHashMap<>();
        for (Recording item : items) {
            String key = item.name + "|" + item.size;
            if (!unique.containsKey(key)) unique.put(key, item);
        }
        items = new ArrayList<>(unique.values());
        java.util.Collections.sort(items, (a, b) -> Long.compare(b.added, a.added));
        if (items.size() > 500) items = new ArrayList<>(items.subList(0, 500));
        return items;
    }

    /** What a row shows, so an unchanged read does not touch the views at all. */
    private static String signatureOf(List<Recording> items) {
        StringBuilder out = new StringBuilder(items.size() * 48);
        for (Recording item : items) {
            out.append(item.name).append('|').append(item.size).append('|')
                    .append(item.duration).append('|').append(item.added).append('|')
                    .append(item.width).append('x').append(item.height).append(';');
        }
        return out.toString();
    }

    /** Fills the list, unless the same videos are already on screen. */
    private void renderRecordings(List<Recording> items) {
        renderRecordings(items, false);
    }

    /**
     * Fills the list. "force" draws the very same videos again, which the
     * select mode needs: the rows show different things (selection circles)
     * without the list itself having changed.
     */
    private void renderRecordings(List<Recording> items, boolean force) {
        if (recordingsList == null) return;
        // The cached list is handed in again to redraw it; copying it onto
        // itself would empty it, so it is only replaced by another list.
        if (items != recordingsCache) {
            recordingsCache.clear();
            recordingsCache.addAll(items);
        }
        List<Recording> visible = recordingsView(items);
        String signature = signatureOf(visible) + "#" + recSort + "#" + recSearch;
        if (!force && !recordingsRedraw && recordingsLoaded
                && signature.equals(recordingsSignature)) return;
        recordingsRedraw = false;
        recordingsSignature = signature;
        recordingsLoaded = true;

        recordingsList.removeAllViews();
        rowDots.clear();
        rowViews.clear();

        // A selection only lasts as long as the video exists.
        java.util.LinkedHashSet<String> alive = new java.util.LinkedHashSet<>();
        for (Recording item : visible) {
            if (selectedRecordings.contains(item.uri.toString())) {
                alive.add(item.uri.toString());
            }
        }
        selectedRecordings.retainAll(alive);

        long totalSize = 0;
        for (Recording item : visible) totalSize += item.size;
        if (recordingsSummary != null) {
            String summary = videosCount(visible.size()) + " · " + formatSize(totalSize);
            if (visible.size() != items.size()) {
                summary = videosCount(visible.size()) + " / " + videosCount(items.size())
                        + " · " + formatSize(totalSize);
            }
            recordingsSummaryText = summary;
            recordingsSummary.setText(summary);
        }
        updateSelectBar();

        int shown = Math.min(recordingsVisible, visible.size());
        if (shown == 0) {
            boolean narrowed = !recSearch.isEmpty();
            TextView empty = label(getString(narrowed
                    ? R.string.recordings_no_match : R.string.recordings_empty), 13, FAINT, false);
            empty.setLineSpacing(dp(3), 1f);
            recordingsList.addView(empty, lp(MATCH, WRAP, 0, 12, 0, 0));
            return;
        }

        // One card per day, with the day above it: an older video is found by
        // the day it was recorded, not by scrolling through one long list.
        // Another order (size, length) hides the days: a card with one of them
        // would repeat the same day over and over.
        java.util.LinkedHashMap<String, List<Recording>> days = new java.util.LinkedHashMap<>();
        if (recSort <= 1) {
            for (int i = 0; i < shown; i++) {
                Recording item = visible.get(i);
                String day = dayLabel(item.added);
                List<Recording> group = days.get(day);
                if (group == null) {
                    group = new ArrayList<>();
                    days.put(day, group);
                }
                group.add(item);
            }
        } else {
            days.put("", new ArrayList<>(visible.subList(0, shown)));
        }
        int index = 0;
        enterRows = !rowsEntered;
        rowsEntered = true;
        for (java.util.Map.Entry<String, List<Recording>> entry : days.entrySet()) {
            List<Recording> group = entry.getValue();
            if (!entry.getKey().isEmpty()) {
                long groupSize = 0;
                for (Recording item : group) groupSize += item.size;
                LinearLayout header = new LinearLayout(this);
                header.setOrientation(LinearLayout.HORIZONTAL);
                header.setGravity(Gravity.CENTER_VERTICAL);
                TextView day = label(entry.getKey(), 12, TEXT, true);
                header.addView(day, new LinearLayout.LayoutParams(WRAP, WRAP));
                TextView count = label("  ·  " + videosCount(group.size()) + " · "
                        + formatSize(groupSize), 11, FAINT, false);
                header.addView(count, new LinearLayout.LayoutParams(WRAP, WRAP));
                recordingsList.addView(header, lp(MATCH, WRAP, 0, 14, 14, 4));
            }

            LinearLayout card = card();
            recordingsList.addView(card, lp(MATCH, WRAP, 0, 0, 0, 0));
            for (int i = 0; i < group.size(); i++) {
                if (i > 0) divider(card);
                addRecordingRow(card, group.get(i), index++);
            }
        }

        if (visible.size() > shown) {
            final TextView more = label(getString(R.string.recordings_more, visible.size() - shown),
                    13, TEXT, true);
            more.setGravity(Gravity.CENTER);
            more.setPadding(0, dp(16), 0, dp(16));
            more.setBackground(round(CARD, 12, BORDER));
            more.setClickable(true);
            more.setOnClickListener(v -> {
                recordingsVisible += RECORDINGS_STEP;
                renderRecordings(recordingsCache, true);
            });
            recordingsList.addView(more, lp(MATCH, WRAP, 0, 12, 0, 0));
        }
    }

    /** "1 video", "5 videos": the count that follows a day or the summary. */
    private String videosCount(int count) {
        return getResources().getQuantityString(R.plurals.videos_count, count, count);
    }

    /** "Today", "Yesterday" or the day itself, for the list's day groups. */
    private String dayLabel(long seconds) {
        long days = dayDifference(seconds);
        if (days == 0) return getString(R.string.day_today);
        if (days == 1) return getString(R.string.day_yesterday);
        return new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                .format(new Date(seconds * 1000L));
    }

    /** How many days ago a video was added: 0 today, 1 yesterday, and so on. */
    private static long dayDifference(long seconds) {
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(seconds * 1000L);
        Calendar now = Calendar.getInstance();
        long today = now.get(Calendar.YEAR) * 1000L + now.get(Calendar.DAY_OF_YEAR);
        long that = then.get(Calendar.YEAR) * 1000L + then.get(Calendar.DAY_OF_YEAR);
        return today - that;
    }

    private void readRecordings(List<Recording> out, Uri collection, String mimeFilter) {
        boolean scoped = Build.VERSION.SDK_INT >= 29;
        Cursor cursor = null;
        try {
            String[] projection = new String[]{
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DURATION,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                    scoped ? MediaStore.MediaColumns.RELATIVE_PATH : MediaStore.MediaColumns.DATA
            };
            String selection = MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?";
            if (mimeFilter != null) selection += " AND " + MediaStore.MediaColumns.MIME_TYPE + "=?";
            String[] args = mimeFilter == null
                    ? new String[]{SCREEN_RECORDING_PREFIX + "%"}
                    : new String[]{SCREEN_RECORDING_PREFIX + "%", mimeFilter};
            cursor = getContentResolver().query(collection, projection, selection, args,
                    MediaStore.MediaColumns.DATE_ADDED + " DESC");
            while (cursor != null && cursor.moveToNext()) {
                long id = cursor.getLong(0);
                long duration = cursor.getLong(2);
                long size = cursor.getLong(3);
                long added = cursor.getLong(4);
                int width = cursor.getInt(5);
                int height = cursor.getInt(6);
                String location = cursor.getString(7);
                out.add(new Recording(ContentUris.withAppendedId(collection, id),
                        cursor.getString(1), added, duration, size, width, height,
                        folderLabel(location, scoped)));
            }
        } catch (Exception ignored) {
        } finally {
            try { if (cursor != null) cursor.close(); } catch (Exception ignored) { }
        }
    }

    private void addRecordingRow(LinearLayout parent, final Recording item, int index) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setClickable(true);
        row.setFocusable(true);

        final ImageView dot = new ImageView(this);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(26), dp(26));
        dotParams.setMargins(0, 0, dp(12), 0);
        row.addView(dot, dotParams);
        dot.setVisibility(recordingsSelectMode ? View.VISIBLE : View.GONE);
        styleSelectDot(dot, selectedRecordings.contains(item.uri.toString()));
        rowDots.put(item.uri.toString(), dot);
        rowViews.put(item.uri.toString(), row);

        // The first frame, with the length on it: the fastest way to tell two
        // recordings of the same day apart.
        FrameLayout thumbBox = new FrameLayout(this);
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(dp(78), dp(58));
        boxParams.setMargins(0, 0, dp(14), 0);
        row.addView(thumbBox, boxParams);

        final ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(round(NAV, 10, BORDER));
        thumbBox.addView(thumb, new FrameLayout.LayoutParams(MATCH, MATCH));
        showThumbnail(item, thumb);

        if (item.duration > 0) {
            TextView badge = label(formatLength(item.duration), 9, Color.WHITE, true);
            badge.setBackground(round(0xCC000000, 6, 0));
            badge.setPadding(dp(5), dp(2), dp(5), dp(2));
            FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(WRAP, WRAP,
                    Gravity.BOTTOM | Gravity.END);
            badgeParams.setMargins(0, 0, dp(5), dp(5));
            thumbBox.addView(badge, badgeParams);
        }

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        row.addView(texts, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView nameView = label(item.title(), 15, TEXT, false);
        nameView.setMaxLines(1);
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(nameView, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView meta = label(item.meta(), 12, FAINT, false);
        texts.addView(meta, lp(MATCH, WRAP, 0, 3, 0, 0));
        // A video with marked highlights says so on its row.
        int marks = Highlights.count(this, item.name);
        if (marks > 0) {
            TextView highlight = label(getString(R.string.highlight_chip, marks),
                    11, ACCENT, true);
            texts.addView(highlight, lp(MATCH, WRAP, 0, 2, 0, 0));
        }

        // The file name itself, so a recording is easy to find in a file
        // manager or another app.
        TextView fileName = label(item.name, 11, FAINT, false);
        fileName.setMaxLines(1);
        fileName.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        texts.addView(fileName, lp(MATCH, WRAP, 0, 2, 0, 0));

        // Where the video lives, but only when it is not the folder new
        // recordings go to: repeating that on every row is just noise.
        if (!item.folder.equals(saveFolder())) {
            TextView path = label(getString(R.string.recording_path, item.folder), 11, FAINT, false);
            path.setMaxLines(1);
            path.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            texts.addView(path, lp(MATCH, WRAP, 0, 2, 0, 0));
        }

        parent.addView(row, lp(MATCH, WRAP, 0, 0, 0, 0));
        if (enterRows && index < 8) {
            row.setAlpha(0f);
            row.setTranslationY(dp(8));
            row.animate().alpha(1f).translationY(0f)
                    .setStartDelay(index * 45L)
                    .setDuration(220)
                    .start();
        }
        row.setOnClickListener(v -> {
            if (recordingsSelectMode) {
                toggleSelection(item, dot);
            } else {
                playRecording(item);
            }
        });
        row.setOnLongClickListener(v -> {
            if (recordingsSelectMode) {
                toggleSelection(item, dot);
            } else {
                showRecordingActions(item);
            }
            return true;
        });
    }

    /** First frame of the video, decoded off the UI thread and cached. */
    private void showThumbnail(final Recording item, final ImageView view) {
        final String key = item.uri.toString();
        Bitmap cached = thumbCache.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageResource(R.drawable.ic_video);
        view.setColorFilter(FAINT);
        view.setPadding(dp(17), dp(17), dp(17), dp(17));

        thumbPool.execute(() -> {
            Bitmap frame = null;
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(MainActivity.this, item.uri);
                // Decoding the frame at the size the row shows it costs a
                // fraction of a full screen frame; decoding a 1220×2712 frame
                // for a 78 dp box was what made scrolling and switching tabs
                // hitch.
                int box = dp(320);
                if (Build.VERSION.SDK_INT >= 27) {
                    frame = retriever.getScaledFrameAtTime(0,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC, box, box);
                    if (frame == null && item.duration > 0) {
                        frame = retriever.getScaledFrameAtTime(item.duration * 500,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC, box, box);
                    }
                } else {
                    frame = retriever.getFrameAtTime(0,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (frame == null && item.duration > 0) {
                        frame = retriever.getFrameAtTime(item.duration * 500,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                try { retriever.release(); } catch (Exception ignored) { }
            }
            final Bitmap rounded = frame == null ? null : roundBitmap(frame, dp(10));
            if (rounded == null) return;
            thumbCache.put(key, rounded);
            handler.post(() -> {
                if (isFinishing() || view.getParent() == null) return;
                view.clearColorFilter();
                view.setPadding(0, 0, 0, 0);
                view.setImageBitmap(rounded);
            });
        });
    }

    /** Scales a video frame down and rounds its corners. */
    private static Bitmap roundBitmap(Bitmap source, int radius) {
        try {
            int width = source.getWidth();
            int height = source.getHeight();
            if (width <= 0 || height <= 0) return null;
            int max = 256;
            if (width > max || height > max) {
                float scale = Math.min((float) max / width, (float) max / height);
                Bitmap scaled = Bitmap.createScaledBitmap(source,
                        Math.max(1, Math.round(width * scale)),
                        Math.max(1, Math.round(height * scale)), true);
                if (scaled != source) source.recycle();
                source = scaled;
                width = source.getWidth();
                height = source.getHeight();
            }
            Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new BitmapShader(source,
                    Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(new RectF(0, 0, width, height), radius, radius, paint);
            source.recycle();
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    /** Choosing videos to remove: taps select instead of opening. */
    private void setSelectMode(boolean on) {
        recordingsSelectMode = on;
        selectedRecordings.clear();
        showSelectionDots(on);
        updateSelectBar();
        loadRecordings();
    }

    /**
     * Shows or hides the circles on the rows already on screen. The list is not
     * rebuilt (no thumbnails, no new views), so entering or leaving Select mode
     * has nothing to hitch on.
     */
    private void showSelectionDots(boolean on) {
        for (java.util.Map.Entry<String, ImageView> entry : rowDots.entrySet()) {
            ImageView dot = entry.getValue();
            if (dot == null) continue;
            styleSelectDot(dot, on && selectedRecordings.contains(entry.getKey()));
            dot.setVisibility(on ? View.VISIBLE : View.GONE);
        }
    }

    private void toggleSelection(Recording item, ImageView dot) {
        String key = item.uri.toString();
        if (!selectedRecordings.remove(key)) selectedRecordings.add(key);
        styleSelectDot(dot, selectedRecordings.contains(key));
        pop(dot);
        updateSelectBar();
    }

    /** Selects or clears every recording matching the current search. */
    private void toggleSelectAllVisible() {
        List<Recording> visible = recordingsView(recordingsCache);
        if (visible.isEmpty()) return;
        boolean allSelected = true;
        for (Recording item : visible) {
            if (!selectedRecordings.contains(item.uri.toString())) {
                allSelected = false;
                break;
            }
        }
        if (allSelected) {
            for (Recording item : visible) selectedRecordings.remove(item.uri.toString());
        } else {
            for (Recording item : visible) selectedRecordings.add(item.uri.toString());
        }
        renderRecordings(recordingsCache, true);
    }

    private void styleSelectDot(ImageView dot, boolean selected) {
        if (selected) {
            dot.setImageResource(R.drawable.ic_check);
            dot.setColorFilter(INK);
            dot.setPadding(dp(5), dp(5), dp(5), dp(5));
        } else {
            dot.setImageDrawable(null);
        }
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        if (selected) {
            background.setColor(ACCENT);
            background.setStroke(dp(1.5f), INK);
        } else {
            background.setColor(Color.TRANSPARENT);
            background.setStroke(dp(2), BORDER);
        }
        dot.setBackground(background);
    }

    private void updateSelectBar() {
        if (selectButton == null) return;
        int count = selectedRecordings.size();
        List<Recording> visible = recordingsView(recordingsCache);
        boolean allSelected = !visible.isEmpty();
        if (allSelected) {
            for (Recording item : visible) {
                if (!selectedRecordings.contains(item.uri.toString())) {
                    allSelected = false;
                    break;
                }
            }
        }
        selectAllButton.setVisibility(recordingsSelectMode && !visible.isEmpty()
                ? View.VISIBLE : View.GONE);
        setCenteredButtonText(selectAllButton,
                getString(allSelected ? R.string.deselect_all : R.string.select_all), TEXT);
        selectAllButton.setBackground(control(allSelected ? NAV_ACTIVE : CARD,
                10, 1.5f, 2f));
        deleteSelectedButton.setBackground(control(RED, 10, 1.5f, 2f));
        selectionActionRow.setVisibility(recordingsSelectMode ? View.VISIBLE : View.GONE);
        setButtonText(selectButton, getString(recordingsSelectMode
                ? R.string.dialog_cancel : R.string.select_recordings),
                recordingsSelectMode ? R.drawable.ic_close : R.drawable.ic_check,
                recordingsSelectMode ? TEXT : PRIMARY_FG);
        selectButton.setBackground(control(recordingsSelectMode ? NAV_ACTIVE : PRIMARY,
                10, 1.5f, 2f));
        deleteSelectedButton.setVisibility(
                recordingsSelectMode && count > 0 ? View.VISIBLE : View.GONE);
        if (count > 0) {
            setCenteredButtonText(deleteSelectedButton,
                    getString(R.string.delete_selected, count), Color.WHITE);
        }
        if (recordingsSelectMode) {
            recordingsSummary.setText(getString(R.string.selected_count, count));
        } else {
            // Leaving Select mode puts the list's own summary back, without
            // reading or drawing the list again.
            recordingsSummary.setText(recordingsSummaryText);
        }
    }

    /** A small icon in front of a text button, tinted like its text. */
    private void setButtonText(TextView view, CharSequence text, int iconRes, int color) {
        view.setText(text);
        android.graphics.drawable.Drawable icon =
                getResources().getDrawable(iconRes, getTheme()).mutate();
        icon.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN);
        icon.setBounds(0, 0, dp(14), dp(14));
        view.setCompoundDrawables(icon, null, null, null);
        view.setCompoundDrawablePadding(dp(6));
    }

    /** Centered label for wide actions, avoiding an icon marooned at the edge. */
    private void setCenteredButtonText(TextView view, CharSequence text, int color) {
        view.setText(text);
        view.setTextColor(color);
        view.setCompoundDrawables(null, null, null, null);
    }

    private void confirmDeleteSelected() {
        final List<Uri> uris = new ArrayList<>();
        for (String key : selectedRecordings) uris.add(Uri.parse(key));
        if (uris.isEmpty()) return;
        showCard(getString(R.string.delete_selected_title, uris.size()),
                getString(R.string.delete_selected_body),
                getString(R.string.dialog_delete),
                () -> {
                    for (Uri uri : uris) {
                        try {
                            getContentResolver().delete(uri, null, null);
                        } catch (Exception ignored) { }
                    }
                    selectedRecordings.clear();
                    recordingsSelectMode = false;
                    updateSelectBar();
                    // The videos are gone, so the list has to be read again and
                    // drawn from scratch rather than from the cached list.
                    recordingsSignature = "";
                    queryRecordings();
                },
                getString(R.string.dialog_cancel), null);
    }

    private void showRecordingActions(final Recording item) {
        final long[] marks = Highlights.get(this, item.name);
        final List<Runnable> actions = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        labels.add(getString(R.string.action_open));
        actions.add(() -> playRecording(item));
        labels.add(getString(R.string.action_share));
        actions.add(() -> shareRecording(item.uri));
        if (marks.length > 0) {
            labels.add(getString(R.string.action_highlights, marks.length));
            actions.add(() -> chooseHighlight(item, marks));
        }
        labels.add(getString(R.string.action_trim));
        actions.add(() -> trimRecording(item));
        labels.add(getString(R.string.action_rename));
        actions.add(() -> renameRecording(item));
        labels.add(getString(R.string.action_delete));
        actions.add(() -> confirmDelete(item));
        showChoices(item.displayName(), labels.toArray(new String[0]), -1,
                which -> actions.get(which).run());
    }

    /**
     * The moments marked while recording: pick one and the cut screen opens on
     * that part of the video (a few seconds before and after), ready to save.
     */
    private void chooseHighlight(final Recording item, final long[] marks) {
        long lead = PREFERRED_MARK_BEFORE_MS;
        long tail = PREFERRED_MARK_AFTER_MS;
        String[] labels = new String[marks.length];
        for (int i = 0; i < marks.length; i++) {
            labels[i] = getString(R.string.highlight_at, formatLength(marks[i]));
        }
        showChoices(getString(R.string.highlight_title), labels, -1, which -> {
            long at = marks[which];
            long start = Math.max(0, at - lead);
            long end = Math.min(item.duration, at + tail);
            if (end - start < 2000) {
                // A marker near the very start or end still gets a real piece.
                if (start == 0) end = Math.min(item.duration, 2000 + tail);
                else start = Math.max(0, end - 2000 - lead);
            }
            trimRecording(item, start, end);
        });
    }

    /** The GitHub page of the app, opened in whatever browser the phone has. */
    private void openGitHub() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/Bkhangg/DenRecorder")));
        } catch (Exception e) {
            Toast.makeText(this, R.string.github_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** Opens the Sakuga VFX project credited for the visual inspiration. */
    private void openSakugaVfx() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/finktheartist/sakuga-vfx")));
        } catch (Exception e) {
            Toast.makeText(this, R.string.github_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * The cut screen: the whole video as a filmstrip with two handles. The piece
     * between them is saved as a new video, the original stays as it is. The
     * frame under the handle being dragged is shown above, and the piece can be
     * played back before it is saved, so the cut is chosen by what is in it.
     */
    private void trimRecording(final Recording item) {
        trimRecording(item, 0L, item.duration);
    }

    /**
     * The cut screen, opened on a piece of the video (a marked highlight, for
     * instance): the range arrives chosen, and the handles still work.
     */
    private void trimRecording(final Recording item, final long fromMs, final long toMs) {
        if (item.duration < 1500) {
            Toast.makeText(this, R.string.trim_short, Toast.LENGTH_SHORT).show();
            return;
        }
        final long durationMs = item.duration;
        final long clampFrom = Math.max(0, Math.min(fromMs, durationMs - 1000));
        final long clampTo = Math.max(clampFrom + 1000, Math.min(toMs, durationMs));
        final long[] range = {clampFrom, clampTo};
        final long[] position = {clampFrom};
        final boolean[] deleteOriginal = {false};
        final boolean[] playing = {false};

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);

        // The frame shown follows the handle being dragged; the same box plays
        // the piece back while it is being chosen.
        final FrameLayout stage = new FrameLayout(this);
        stage.setBackground(round(0xFF000000, 12, BORDER));
        int stageHeight = dp(200);
        int[] screen = nativeSize();
        int innerWidth = screen[0] - dp(22 * 2) - dp(20 * 2);
        if (item.width > 0 && item.height > 0 && innerWidth > 0) {
            stageHeight = (int) (innerWidth * (long) item.height / item.width);
        }
        stageHeight = Math.max(dp(140), Math.min(dp(280), stageHeight));
        content.addView(stage, lp(MATCH, stageHeight, 0, 0, 0, 0));

        final ImageView frameView = new ImageView(this);
        frameView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stage.addView(frameView, new FrameLayout.LayoutParams(MATCH, MATCH));

        final VideoView player = new VideoView(this);
        player.setVisibility(View.GONE);
        stage.addView(player, new FrameLayout.LayoutParams(MATCH, MATCH));
        // The player is given exactly the video's shape and centred, otherwise
        // a portrait recording is drawn against the left edge of the box.
        stage.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            int boxWidth = r - l;
            int boxHeight = b - t;
            if (boxWidth <= 0 || boxHeight <= 0) return;
            int videoWidth = boxWidth;
            int videoHeight = boxHeight;
            if (item.width > 0 && item.height > 0) {
                float scale = Math.min(boxWidth / (float) item.width,
                        boxHeight / (float) item.height);
                videoWidth = Math.max(2, Math.round(item.width * scale));
                videoHeight = Math.max(2, Math.round(item.height * scale));
            }
            android.view.ViewGroup.LayoutParams current = player.getLayoutParams();
            if (current != null && current.width == videoWidth
                    && current.height == videoHeight) {
                return;
            }
            player.setLayoutParams(new FrameLayout.LayoutParams(
                    videoWidth, videoHeight, Gravity.CENTER));
        });

        final ImageView playButton = new ImageView(this);
        playButton.setImageResource(R.drawable.ic_play);
        playButton.setColorFilter(Color.WHITE);
        playButton.setBackground(round(0x59000000, 22, 0));
        playButton.setPadding(dp(11), dp(11), dp(11), dp(11));
        stage.addView(playButton, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER));

        final TextView fromLabel = label(
                getString(R.string.trim_from, formatLength(range[0])), 12, MUTED, true);
        final TextView lengthLabel = label(formatLength(range[1] - range[0]), 12, PRIMARY, true);
        lengthLabel.setGravity(Gravity.CENTER);
        final TextView toLabel = label(
                getString(R.string.trim_to, formatLength(range[1])), 12, MUTED, true);
        toLabel.setGravity(Gravity.END);
        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        times.addView(fromLabel, new LinearLayout.LayoutParams(0, WRAP, 1f));
        times.addView(lengthLabel, new LinearLayout.LayoutParams(WRAP, WRAP));
        times.addView(toLabel, new LinearLayout.LayoutParams(0, WRAP, 1f));
        content.addView(times, lp(MATCH, WRAP, 0, 12, 0, 0));

        final TrimBar bar = new TrimBar(this);
        // The handles and the edge of the piece keep the app's red: it stands
        // out on a bright or a dark frame alike, which a grey accent does not.
        bar.setColors(RED, Color.WHITE, BORDER);
        bar.setDuration(durationMs);
        bar.setRange(range[0], range[1]);
        bar.setPlayhead(range[0]);
        // The moments marked while recording show on the strip: the cut can be
        // placed on one by eye.
        bar.setMarkers(Highlights.get(this, item.name));
        content.addView(bar, lp(MATCH, dp(64), 0, 8, 0, 0));

        // Frames come off one background thread with one retriever; a drag only
        // keeps the newest request, so the strip and the preview keep up.
        final TrimFrames frames = new TrimFrames(item);
        final Handler previewHandler = new Handler(Looper.getMainLooper());
        final Runnable[] tick = new Runnable[1];
        final Runnable[] stopPlayback = new Runnable[1];

        final Runnable updateLabels = () -> {
            fromLabel.setText(getString(R.string.trim_from, formatLength(range[0])));
            toLabel.setText(getString(R.string.trim_to, formatLength(range[1])));
            lengthLabel.setText(formatLength(range[1] - range[0]));
        };

        stopPlayback[0] = () -> {
            if (!playing[0]) return;
            playing[0] = false;
            previewHandler.removeCallbacks(tick[0]);
            try { player.pause(); } catch (Exception ignored) { }
            player.setVisibility(View.GONE);
            frameView.setVisibility(View.VISIBLE);
            playButton.setImageResource(R.drawable.ic_play);
            bar.setPlayhead(range[0]);
            position[0] = range[0];
            frames.frame(range[0], frameView);
        };

        tick[0] = () -> {
            if (!playing[0]) return;
            int now = 0;
            try { now = player.getCurrentPosition(); } catch (Exception ignored) { }
            bar.setPlayhead(now);
            if (now >= range[1]) {
                stopPlayback[0].run();
                return;
            }
            previewHandler.postDelayed(tick[0], 100);
        };

        // A cut can only start on a key frame of the video, so the handle is
        // moved to the key frame at or before it once the finger lets go. The
        // frame shown is then exactly the first frame of the saved cut.
        final List<Long> keyframes = new ArrayList<>();

        bar.setListener(new TrimBar.Listener() {
            @Override public void onRangeChanged(long start, long end) {
                range[0] = start;
                range[1] = end;
                updateLabels.run();
                if (playing[0]) stopPlayback[0].run();
            }
            @Override public void onRangeSettled(long start, long end, boolean startMoved) {
                if (!startMoved || keyframes.isEmpty()) return;
                long snapped = 0;
                for (int i = 0; i < keyframes.size(); i++) {
                    long at = keyframes.get(i);
                    if (at <= start + 40) snapped = at; else break;
                }
                if (snapped == start) return;
                range[0] = snapped;
                bar.setRange(range[0], range[1]);
                bar.setPlayhead(snapped);
                position[0] = snapped;
                updateLabels.run();
                frames.frame(snapped, frameView);
            }
            @Override public void onScrub(long ms) {
                position[0] = ms;
                if (!playing[0]) frames.frame(ms, frameView);
            }
        });

        playButton.setOnClickListener(v -> {
            if (playing[0]) {
                stopPlayback[0].run();
                return;
            }
            frameView.setVisibility(View.GONE);
            player.setVisibility(View.VISIBLE);
            playing[0] = true;
            playButton.setImageResource(R.drawable.ic_pause);
            try {
                player.setVideoURI(item.uri);
                player.setOnPreparedListener(mp -> {
                    if (!playing[0]) return;
                    player.seekTo((int) range[0]);
                    player.start();
                    previewHandler.removeCallbacks(tick[0]);
                    previewHandler.postDelayed(tick[0], 120);
                });
                player.setOnErrorListener((mp, what, extra) -> {
                    stopPlayback[0].run();
                    return true;
                });
            } catch (Exception e) {
                stopPlayback[0].run();
            }
        });

        final android.widget.CheckBox deleteBox = new android.widget.CheckBox(this);
        deleteBox.setText(getString(R.string.trim_delete_original));
        deleteBox.setTextColor(MUTED);
        deleteBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        deleteBox.setButtonTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
        deleteBox.setOnCheckedChangeListener((button, checked) -> deleteOriginal[0] = checked);
        content.addView(deleteBox, lp(MATCH, WRAP, 0, 12, 0, 0));

        TextView hint = label(getString(R.string.trim_hint), 12, FAINT, false);
        hint.setLineSpacing(dp(3), 1f);
        content.addView(hint, lp(MATCH, WRAP, 0, 4, 0, 0));

        Dialog dialog = showCustomCard(getString(R.string.trim_title), content,
                getString(R.string.trim_save),
                () -> {
                    final long start = range[0];
                    final long end = range[1];
                    if (end - start < 1000L) {
                        Toast.makeText(this, R.string.trim_short, Toast.LENGTH_SHORT).show();
                        return false;
                    }
                    stopPlayback[0].run();
                    showBusy(R.string.trim_working);
                    VideoTrimmer.start(this, item.uri, item.name, item.folder, start, end,
                            new VideoTrimmer.OnTrim() {
                                @Override
                                public void done(String fileName, String error) {
                                    if (fileName == null) {
                                        hideBusy();
                                        Toast.makeText(MainActivity.this,
                                                R.string.trim_failed, Toast.LENGTH_LONG).show();
                                        return;
                                    }
                                    pendingTrimSuccess = () -> {
                                        boolean deleted = deleteOriginal[0]
                                                && deleteRecordingFile(item);
                                        Toast.makeText(MainActivity.this,
                                                getString(deleted
                                                        ? R.string.trim_deleted_original
                                                        : R.string.trim_done, fileName),
                                                Toast.LENGTH_SHORT).show();
                                        loadRecordings();
                                    };
                                    setBusyProgress(1f);
                                    finishTrimAfterSakugaDone();
                                }

                                @Override public void progress(float fraction) {
                                    setBusyProgress(fraction);
                                }
                            });
                    return true;
                },
                getString(R.string.dialog_cancel), null);
        dialog.setOnDismissListener(d -> {
            previewHandler.removeCallbacksAndMessages(null);
            playing[0] = false;
            try { player.stopPlayback(); } catch (Exception ignored) { }
            bar.setFrames(null);
            frames.close();
        });

        frames.frame(range[0], frameView);
        frames.strip(bar);
        frames.keyframes(list -> {
            keyframes.clear();
            keyframes.addAll(list);
        });
    }

    /**
     * Frames for the trim screen, read on one background thread with a single
     * retriever (opening the video again for every frame is what makes an
     * editor feel slow). Only the newest request is read.
     */
    /** Receives the key frame times of the video being trimmed. */
    interface OnKeyframes {
        void done(List<Long> times);
    }

    private final class TrimFrames {

        private final Recording item;
        private final HandlerThread thread;
        private final Handler worker;
        private final HandlerThread keyframeThread;
        private final Handler keyframeWorker;
        private final Handler main = new Handler(Looper.getMainLooper());
        private MediaMetadataRetriever retriever;
        private TrimBar stripTarget;
        private List<Bitmap> stripFrames;
        private int stripIndex;
        private volatile long wanted;
        private volatile ImageView target;
        private volatile boolean closed;

        private final Runnable read = new Runnable() {
            @Override
            public void run() {
                final long at = wanted;
                final ImageView view = target;
                if (closed || view == null) return;
                Bitmap bitmap = null;
                try {
                    ensureRetriever();
                    bitmap = frameAt(retriever, at, item.width, item.height, 480, true);
                } catch (Exception ignored) {
                }
                if (bitmap == null) return;
                final Bitmap frame = bitmap;
                main.post(() -> {
                    if (!closed && view.getParent() != null) view.setImageBitmap(frame);
                });
            }
        };

        /** Decode one filmstrip cell at a time so a scrub can jump ahead. */
        private final Runnable readStripCell = new Runnable() {
            @Override public void run() {
                if (closed || stripTarget == null || stripFrames == null) return;
                final int index = stripIndex;
                if (index >= 14) return;
                Bitmap bitmap = null;
                try {
                    ensureRetriever();
                    long at = (long) ((item.duration - 1L) * (index + 0.5) / 14);
                    bitmap = frameAt(retriever, at, item.width, item.height, 260, false);
                } catch (Exception ignored) {
                }
                stripFrames.set(index, bitmap);
                stripIndex++;
                final TrimBar bar = stripTarget;
                final List<Bitmap> snapshot = new ArrayList<>(stripFrames);
                main.post(() -> {
                    if (!closed && bar.getParent() != null) bar.setFrames(snapshot);
                });
                if (stripIndex < 14) worker.post(this);
            }
        };

        TrimFrames(Recording item) {
            this.item = item;
            thread = new HandlerThread("trim-frames");
            thread.start();
            worker = new Handler(thread.getLooper());
            keyframeThread = new HandlerThread("trim-keyframes");
            keyframeThread.start();
            keyframeWorker = new Handler(keyframeThread.getLooper());
        }

        private void ensureRetriever() throws Exception {
            if (retriever == null) {
                retriever = new MediaMetadataRetriever();
                retriever.setDataSource(MainActivity.this, item.uri);
            }
        }

        /** The frame at a position, drawn in the preview box when it is ready. */
        void frame(long ms, ImageView view) {
            if (closed) return;
            wanted = ms;
            target = view;
            worker.removeCallbacks(read);
            worker.postAtFrontOfQueue(read);
        }

        /** The filmstrip: frames spread evenly over the whole video. */
        void strip(final TrimBar bar) {
            if (closed) return;
            stripTarget = bar;
            stripFrames = new ArrayList<>();
            for (int i = 0; i < 14; i++) stripFrames.add(null);
            stripIndex = 0;
            worker.post(readStripCell);
        }

        /** The key frames of the video, in ms: a lossless cut can only start on one. */
        void keyframes(final OnKeyframes callback) {
            if (closed) return;
            keyframeWorker.post(() -> {
                final List<Long> times = new ArrayList<>();
                android.media.MediaExtractor extractor = new android.media.MediaExtractor();
                try {
                    extractor.setDataSource(MainActivity.this, item.uri, null);
                    int video = -1;
                    for (int i = 0; i < extractor.getTrackCount(); i++) {
                        String mime = extractor.getTrackFormat(i)
                                .getString(android.media.MediaFormat.KEY_MIME);
                        if (mime != null && mime.startsWith("video/")) {
                            video = i;
                            break;
                        }
                    }
                    if (video >= 0) {
                        extractor.selectTrack(video);
                        while (!closed) {
                            long time = extractor.getSampleTime();
                            if (time < 0) break;
                            if ((extractor.getSampleFlags()
                                    & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                // Rounded up, never down: a time that is a
                                // fraction of a millisecond before the key
                                // frame would seek to the previous one.
                                times.add((time + 999L) / 1000L);
                            }
                            if (!extractor.advance()) break;
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    try { extractor.release(); } catch (Exception ignored) { }
                }
                main.post(() -> {
                    if (!closed) callback.done(times);
                });
            });
        }

        void close() {
            if (closed) return;
            closed = true;
            worker.removeCallbacks(read);
            worker.removeCallbacks(readStripCell);
            worker.post(() -> {
                if (retriever != null) {
                    try { retriever.release(); } catch (Exception ignored) { }
                    retriever = null;
                }
            });
            thread.quitSafely();
            keyframeWorker.removeCallbacksAndMessages(null);
            keyframeThread.quitSafely();
        }
    }

    /** A frame scaled to about {@code longSide} px on its long side. */
    private static android.graphics.Bitmap frameAt(
            android.media.MediaMetadataRetriever retriever, long ms, int width, int height,
            int longSide, boolean exact) {
        int w = width > 0 ? width : 16;
        int h = height > 0 ? height : 9;
        int longest = Math.max(w, h);
        int targetW = Math.max(2, longSide * w / longest);
        int targetH = Math.max(2, longSide * h / longest);
        // The big preview wants the frame at that exact moment: a key frame can
        // be a second away, and then the picture would not match the cut. The
        // filmstrip is small and uses key frames, which are much faster to read.
        int option = exact
                ? android.media.MediaMetadataRetriever.OPTION_CLOSEST
                : android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC;
        if (Build.VERSION.SDK_INT >= 27) {
            return retriever.getScaledFrameAtTime(ms * 1000L, option, targetW, targetH);
        }
        return retriever.getFrameAtTime(ms * 1000L, option);
    }

    /** Deletes the video a cut came from, once the cut is safely on the card. */
    private boolean deleteRecordingFile(Recording item) {
        boolean deleted = false;
        try {
            deleted = getContentResolver().delete(item.uri, null, null) > 0;
        } catch (Exception e) {
            deleted = false;
        }
        if (deleted) Highlights.clear(this, item.name);
        return deleted;
    }

    /** The sliders follow the app's colours instead of the system accent. */
    private void styleSeekBar(SeekBar bar) {
        android.content.res.ColorStateList tint =
                android.content.res.ColorStateList.valueOf(PRIMARY);
        bar.setProgressTintList(tint);
        bar.setThumbTintList(tint);
        bar.setProgressBackgroundTintList(
                android.content.res.ColorStateList.valueOf(BORDER));
    }

    /** Renaming keeps the "DenRecorder_" prefix, which is how the list finds videos. */
    private void renameRecording(final Recording item) {
        final EditText input = new EditText(this);
        input.setText(item.displayName());
        input.setHint(getString(R.string.rename_hint));
        input.setTextColor(TEXT);
        input.setHintTextColor(FAINT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setBackground(round(NAV_ACTIVE, 10, BORDER));
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSelection(input.getText().length());

        FrameLayout inputFrame = new FrameLayout(this);
        inputFrame.addView(input, new FrameLayout.LayoutParams(MATCH, dp(50)));
        final SakugaInputEffect inputEffect = new SakugaInputEffect(this, INK, SOFT, ACCENT);
        inputFrame.addView(inputEffect, new FrameLayout.LayoutParams(MATCH, dp(50)));
        final boolean[] effectPending = {false};
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (count + before == 0 || effectPending[0]) return;
                effectPending[0] = true;
                input.postOnAnimation(() -> {
                    effectPending[0] = false;
                    android.text.Layout layout = input.getLayout();
                    int offset = input.getSelectionStart();
                    if (layout == null || offset < 0) return;
                    int line = layout.getLineForOffset(Math.min(offset, layout.getText().length()));
                    float x = input.getCompoundPaddingLeft() + layout.getPrimaryHorizontal(offset)
                            - input.getScrollX();
                    float y = input.getCompoundPaddingTop() + layout.getLineBaseline(line)
                            - input.getScrollY();
                    inputEffect.kick(x, y);
                });
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });

        showCustomCard(getString(R.string.rename_title), inputFrame,
                getString(R.string.dialog_save),
                () -> {
                    String value = input.getText().toString().trim();
                    value = value.replace('/', '-').replace(':', '-').replace('\\', '-');
                    if (value.isEmpty() || value.contains("..")) {
                        Toast.makeText(this, R.string.rename_invalid, Toast.LENGTH_SHORT).show();
                        return false;
                    }
                    String fileName = value.startsWith(SCREEN_RECORDING_PREFIX)
                            ? value : SCREEN_RECORDING_PREFIX + value;
                    if (!fileName.toLowerCase(Locale.US).endsWith(".mp4")) fileName += ".mp4";
                    android.content.ContentValues values = new android.content.ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    boolean ok = false;
                    try {
                        ok = getContentResolver().update(item.uri, values, null, null) > 0;
                    } catch (Exception ignored) { }
                    if (!ok) {
                        Toast.makeText(this, R.string.rename_failed, Toast.LENGTH_SHORT).show();
                    } else {
                        // The highlights belong to the video, not to its old name.
                        long[] marks = Highlights.get(this, item.name);
                        if (marks.length > 0) {
                            Highlights.save(this, fileName, marks);
                            Highlights.clear(this, item.name);
                        }
                        Toast.makeText(this, R.string.rename_done, Toast.LENGTH_SHORT).show();
                    }
                    loadRecordings();
                    return true;
                },
                getString(R.string.dialog_cancel), null);
    }

    private void confirmDelete(final Recording item) {
        showCard(getString(R.string.delete_title),
                getString(R.string.delete_body, item.displayName()),
                getString(R.string.dialog_delete),
                () -> {
                    try {
                        getContentResolver().delete(item.uri, null, null);
                    } catch (Exception ignored) { }
                    Highlights.clear(this, item.name);
                    loadRecordings();
                },
                getString(R.string.dialog_cancel), null);
    }

    private void playRecording(Recording item) {
        try {
            PlayerActivity.open(this, item.uri, item.displayName());
        } catch (Exception e) {
            status(R.string.player_open_failed, RED);
        }
    }

    private void shareRecording(Uri uri) {
        try {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                    .setType("video/mp4")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    getString(R.string.action_share)));
        } catch (Exception ignored) { }
    }

    /** "Download/DenRecorder" out of a RELATIVE_PATH or a full file path. */
    private static String folderLabel(String location, boolean scoped) {
        if (location == null) return "";
        String out = location;
        if (!scoped) {
            int slash = out.lastIndexOf('/');
            out = slash > 0 ? out.substring(0, slash) : out;
            int root = out.indexOf("0/"); // /storage/emulated/0/Download
            if (root >= 0) out = out.substring(root + 2);
        }
        while (out.endsWith("/")) out = out.substring(0, out.length() - 1);
        return out.isEmpty() ? "/" : out;
    }

    private static String formatSize(long bytes) {
        if (bytes <= 0) return "0 KB";
        if (bytes < 1024L * 1024L) return Math.max(1, bytes / 1024) + " KB";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb < 1024) return Math.round(mb) + " MB";
        return String.format(Locale.US, "%.1f GB", mb / 1024.0);
    }

    private static String formatLength(long ms) {
        long total = Math.max(0, ms) / 1000L;
        long hours = total / 3600;
        long minutes = (total % 3600) / 60;
        long seconds = total % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    private static final class Recording {
        final Uri uri;
        final String name;
        final long added;
        final long duration;
        final long size;
        final int width;
        final int height;
        final String folder;

        Recording(Uri uri, String name, long added, long duration, long size,
                  int width, int height, String folder) {
            this.uri = uri;
            this.name = name == null ? "" : name;
            this.added = added;
            this.duration = duration;
            this.size = size;
            this.width = width;
            this.height = height;
            this.folder = folder == null ? "" : folder;
        }

        /** The file name the user sees and can rename, without prefix or ".mp4". */
        String displayName() {
            String out = name;
            if (out.toLowerCase(Locale.US).endsWith(".mp4")) {
                out = out.substring(0, out.length() - 4);
            }
            if (out.startsWith(SCREEN_RECORDING_PREFIX)) {
                out = out.substring(SCREEN_RECORDING_PREFIX.length());
            }
            return out.isEmpty() ? name : out;
        }

        /**
         * The time of a name the app made up ("20261120_124538" says nothing),
         * or the name itself once the user renamed the file.
         */
        String title() {
            String shown = displayName();
            if (shown.matches("\\d{8}_\\d{6}( \\(\\d+\\))?")) {
                return new SimpleDateFormat("HH:mm", Locale.getDefault())
                        .format(new Date(added * 1000L));
            }
            return shown;
        }

        String dateLabel() {
            return new SimpleDateFormat("dd/MM/yyyy · HH:mm", Locale.getDefault())
                    .format(new Date(added * 1000L));
        }

        String meta() {
            StringBuilder out = new StringBuilder();
            if (duration > 0) out.append(formatLength(duration)).append("  ·  ");
            out.append(formatSize(size));
            if (width > 0 && height > 0) {
                out.append("  ·  ").append(width).append(" × ").append(height);
            }
            return out.toString();
        }
    }

    private void showScreen(int index) {
        int previousScreen = screen;
        screen = index;
        // The two other screens are built on their first visit.
        if (index == 1 && settingsList == null) buildSettings();
        else if (index == 2 && recordingsPageList == null) buildRecordings();
        homeScroll.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        settingsScroll.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        recordingsScroll.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
        int title = index == 0 ? R.string.app_name
                : index == 1 ? R.string.settings_title : R.string.nav_recordings;
        screenTitle.setText(title);
        backButton.setVisibility(index == 0 ? View.GONE : View.VISIBLE);
        settingsButton.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        styleNavItem(navRecord, navRecordIcon, navRecordLabel, index == 0);
        styleNavItem(navRecordings, navRecordingsIcon, navRecordingsLabel, index == 2);
        styleNavItem(navSettings, navSettingsIcon, navSettingsLabel, index == 1);
        if (previousScreen != index) {
            View selectedNav = index == 0 ? navRecord
                    : index == 1 ? navSettings : navRecordings;
            pop(selectedNav);
            fireBurst(selectedNav);
        }
        animateScreenIn(index == 0 ? homeScroll : index == 1 ? settingsScroll : recordingsScroll);
        // Settings and the recordings are built at start, so they get their
        // rise-in the first time they are actually opened.
        if (index == 1 && !settingsRevealed) {
            settingsRevealed = true;
            revealChildren(settingsList, 32);
        } else if (index == 2 && !recordingsRevealed) {
            recordingsRevealed = true;
            revealChildren(recordingsPageList, 45);
        }
        updateBackCallback();
        if (index == 1) {
            updateQualityValues();
            updateAudioValue();
            updateBatteryValue();
            updateTileValue();
            updateShizukuValue();
            updateLanguageValue();
            updateThemeValue();
            updateIslandValue();
            updateStorageValue();
            updateStorageCapValue();
            updateOrientationValue();
            updateDrawValue();
            updateDrawSizeValue();
            updateDrawModeValue();
            updateScreenOffValue();
        } else if (index == 2) {
            loadRecordings();
        }
    }

    /** A short fade and rise when a screen comes in. */
    private void animateScreenIn(final View view) {
        if (view == null) return;
        view.animate().cancel();
        if (!animationsOn()) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        // A whole screen of rows is drawn onto one hardware layer while it
        // moves, so the fade does not re-draw every row on every frame.
        view.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        view.setAlpha(0f);
        view.setTranslationY(dp(10));
        // A slow device can drop the end action; the layer is put away anyway.
        handler.postDelayed(() -> {
            if (view.getLayerType() != View.LAYER_TYPE_NONE) {
                view.setLayerType(View.LAYER_TYPE_NONE, null);
            }
        }, 420);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> {
                    view.setAlpha(1f);
                    view.setTranslationY(0f);
                    view.setLayerType(View.LAYER_TYPE_NONE, null);
                })
                .start();
    }

    /** False when the phone has animations turned off (accessibility). */
    private boolean animationsOn() {
        try {
            return Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        } catch (Exception e) {
            return true;
        }
    }

    /** Parts of a screen rise in one after another, like a short cascade. */
    private void revealChildren(LinearLayout list, int stepMs) {
        if (list == null) return;
        if (!animationsOn()) return;
        // Only the first rows cascade: animating forty of them at once costs
        // more than the effect is worth.
        int count = Math.min(10, list.getChildCount());
        for (int i = 0; i < count; i++) {
            View child = list.getChildAt(i);
            child.animate().cancel();
            child.setAlpha(0f);
            child.setTranslationY(dp(8));
            child.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(i * (long) Math.min(stepMs, 40))
                    .setDuration(200)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        }
    }

    /** A settings value fades to its new text instead of switching abruptly. */
    private void setValue(TextView view, CharSequence text) {
        if (view == null || text == null) return;
        CharSequence current = view.getText();
        if (current != null && text.toString().contentEquals(current)) return;
        view.animate().cancel();
        // The text is swapped once and only its opacity settles: the old way
        // faded the row out, waited, then swapped, which re-laid the row twice
        // for every value that changed when a screen opened.
        view.setText(text);
        view.setAlpha(0.45f);
        view.animate().alpha(1f).setDuration(130).start();
    }

    /** Buttons shrink a little while pressed. */
    private void pressEffect(final View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private void styleNavItem(LinearLayout item, ImageView icon, TextView label, boolean active) {
        item.setBackground(active ? round(PRIMARY, 20, 0) : null);
        int color = active ? PRIMARY_FG : FAINT;
        icon.setColorFilter(color);
        label.setTextColor(color);
        icon.animate().cancel();
        label.animate().cancel();
        if (active) {
            // The picked tab's icon pops once, and its label fades in.
            icon.setScaleX(1.22f);
            icon.setScaleY(1.22f);
            icon.animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.4f))
                    .start();
            label.setAlpha(0.35f);
            label.animate().alpha(1f).setDuration(190).start();
        } else {
            icon.setScaleX(1f);
            icon.setScaleY(1f);
            label.setAlpha(1f);
        }
    }

    /** A nav item with room around it, so its pill stays inside the bar. */
    private LinearLayout.LayoutParams navItemParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1f);
        params.setMargins(dp(3), dp(2), dp(3), dp(2));
        return params;
    }

    private LinearLayout navItem(int iconRes, String text) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER);
        item.setClickable(true);
        item.setFocusable(true);

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(FAINT);
        item.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        TextView label = label(text, 13, FAINT, false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(WRAP, WRAP);
        labelParams.setMargins(dp(8), 0, 0, 0);
        item.addView(label, labelParams);
        pressEffect(item);
        return item;
    }

    private ImageView iconButton(int iconRes, int tint) {
        ImageView view = new ImageView(this);
        view.setImageResource(iconRes);
        view.setColorFilter(tint);
        view.setPadding(dp(9), dp(9), dp(9), dp(9));
        view.setClickable(true);
        view.setFocusable(true);
        view.setBackground(round(0x00000000, 20, 0));
        return view;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(round(CARD, 18, BORDER));
        card.setPadding(dp(16), dp(2), dp(16), dp(2));
        return card;
    }

    private TextView addRow(LinearLayout parent, int iconRes, int nameRes, String value,
                            boolean chevron, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, dp(14));

        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        icon.setColorFilter(MUTED);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(18), dp(18));
        iconParams.setMargins(0, 0, dp(12), 0);
        row.addView(icon, iconParams);

        TextView nameView = label(getString(nameRes), 14, TEXT, false);
        row.addView(nameView, new LinearLayout.LayoutParams(WRAP, WRAP));

        TextView valueView = label(value, 14, MUTED, false);
        valueView.setGravity(Gravity.END);
        // Long values (Vietnamese "Mượt · giới hạn 60 fps", folder paths) wrap
        // instead of being cut off.
        valueView.setMaxLines(2);
        valueView.setEllipsize(null);
        LinearLayout.LayoutParams valueParams =
                new LinearLayout.LayoutParams(0, WRAP, 1f);
        valueParams.setMargins(dp(12), 0, 0, 0);
        row.addView(valueView, valueParams);

        if (chevron) {
            ImageView chevronView = new ImageView(this);
            chevronView.setImageResource(R.drawable.ic_chevron);
            chevronView.setColorFilter(FAINT);
            LinearLayout.LayoutParams chevronParams =
                    new LinearLayout.LayoutParams(dp(18), dp(18));
            chevronParams.setMargins(dp(4), 0, 0, 0);
            row.addView(chevronView, chevronParams);
        }

        if (onClick != null) {
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                pop(v);
                fireBurst(v);
                onClick.run();
            });
        }

        parent.addView(row, lp(MATCH, WRAP, 0, 0, 0, 0));
        return valueView;
    }

    private void divider(LinearLayout parent) {
        View line = new View(this);
        line.setBackgroundColor(BORDER);
        parent.addView(line, lp(MATCH, 1, 0, 0, 0, 0));
    }

    /** A small muted line inside a card, under the row it belongs to. */
    private void addHint(LinearLayout parent, int textRes) {
        TextView view = label(getString(textRes), 12, FAINT, false);
        view.setLineSpacing(dp(3), 1f);
        view.setPadding(0, dp(10), 0, dp(12));
        parent.addView(view, lp(MATCH, WRAP, 0, 0, 0, 0));
    }

    private TextView sectionLabel(int textRes) {
        TextView view = label(getString(textRes), 11, FAINT, true);
        view.setLetterSpacing(0.12f);
        return view;
    }

    private TextView label(CharSequence text, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    /** Start and stop keep the same button, with the icon that fits it. */
    private void setMainButton(boolean recording) {
        if (mainButton == null) return;
        boolean changed = mainButton.isSelected() != recording;
        mainButton.setSelected(recording);
        int background = recording ? ACCENT : PRIMARY;
        int foreground = recording ? Color.WHITE : PRIMARY_FG;
        mainButton.setBackground(control(background, 16, 3f, 5f));
        mainLabel.setText(recording ? R.string.stop_recording : R.string.start_recording);
        mainLabel.setTextColor(foreground);
        mainIcon.setImageResource(recording ? R.drawable.ic_stop : R.drawable.ic_record);
        mainIcon.setColorFilter(foreground);
        if (!changed) return;
        // Start and stop get a short pulse, so the switch is felt as well as seen.
        fireBurst(mainButton);
        mainButton.animate().cancel();
        mainButton.setScaleX(0.97f);
        mainButton.setScaleY(0.97f);
        mainButton.animate().scaleX(1f).scaleY(1f).setDuration(240)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2f))
                .start();
        mainIcon.setScaleX(0.5f);
        mainIcon.setScaleY(0.5f);
        mainIcon.setAlpha(0.3f);
        mainIcon.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f))
                .start();
    }

    private void styleButton(Button button, int background) {
        button.setBackground(control(background, 13, 2.5f, 3f));
        button.setTextColor(background == RED ? Color.WHITE : PRIMARY_FG);
        button.setAllCaps(false);
    }

    private GradientDrawable round(int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (stroke != 0) {
            drawable.setStroke(dp(1.5f), stroke);
        }
        return drawable;
    }

    /**
     * A control in the Sakuga style: a chunky ink outline, a flat fill, and a
     * hard shadow offset under it like a stamp. Nothing is blurred, so the
     * control reads as drawn rather than lit.
     */
    private Drawable control(int fill, int radius, float lineWidth, float lift) {
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(SOFT);
        shadow.setCornerRadius(dp(radius));

        GradientDrawable face = new GradientDrawable();
        face.setColor(fill);
        face.setCornerRadius(dp(radius));
        face.setStroke(dp(lineWidth), INK);

        LayerDrawable drawable = new LayerDrawable(new Drawable[]{shadow, face});
        drawable.setLayerInset(0, dp(lift), dp(lift), 0, 0);
        drawable.setLayerInset(1, 0, 0, dp(lift), dp(lift));
        return drawable;
    }

    private Drawable control(int fill, int radius) {
        return control(fill, radius, 3f, 4f);
    }

    /** The squash and overshoot every control answers a press with. */
    private void pop(View view) {
        if (view == null) return;
        view.animate().cancel();
        view.setScaleX(0.94f);
        view.setScaleY(0.94f);
        view.animate().scaleX(1f).scaleY(1f).setDuration(320)
                .setInterpolator(new android.view.animation.OvershootInterpolator(3f))
                .start();
    }

    private LinearLayout.LayoutParams lp(int width, int height, int left, int top,
                                         int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private int barHeight(String name) {
        int id = getResources().getIdentifier(name, "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    // ---------- Values ----------

    private int[] nativeSize() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    /**
     * The size the encoder is asked for: the exact screen size (rounded to an even
     * number, which is what MediaCodec needs), or the picked width with the same
     * aspect ratio. It is not rounded down to 16 any more, so a native recording
     * really is 1220 × 2712 instead of 1216 × 2704.
     */
    private int[] outputSize(int width) {
        int[] size = nativeSize();
        int screenWidth = Math.max(2, size[0]);
        int screenHeight = Math.max(2, size[1]);
        int outWidth;
        int outHeight;
        if (width <= 0) {
            outWidth = screenWidth;
            outHeight = screenHeight;
        } else {
            float scale = (float) width / screenWidth;
            outWidth = Math.round(screenWidth * scale);
            outHeight = Math.round(screenHeight * scale);
        }
        // Same limit the recorder uses, so the label matches the real video.
        return ScreenRecorder.limitToPlayable(outWidth, outHeight);
    }

    private String dims(int width) {
        int[] size = outputSize(width);
        return size[0] + " × " + size[1];
    }

    private String resolutionClass(int width) {
        if (width >= 2160) return getString(R.string.class_4k);
        if (width >= 1440) return getString(R.string.class_2k);
        if (width >= 1080) return getString(R.string.class_fhd);
        if (width >= 720) return getString(R.string.class_hd);
        return getString(R.string.class_sd);
    }

    private String resolutionLabel() {
        if (perfMode) return getString(R.string.value_native, dims(0));
        if (resWidth <= 0) return getString(R.string.value_native, dims(0));
        return getString(R.string.value_class_size, resolutionClass(resWidth), dims(resWidth));
    }

    private boolean hevc() {
        return "hevc".equals(codec);
    }

    private String codecLabel() {
        return getString(hevc() ? R.string.value_codec_hevc : R.string.value_codec_avc);
    }

    /** The frame rate actually used: performance mode caps it at 60. */
    private int effectiveFps() {
        return perfMode ? 60 : videoFps;
    }

    private String summaryLine() {
        // The chosen area is what the video holds, whatever the resolution is.
        String size = !perfMode && prefs.getBoolean("regionOn", false)
                ? getString(R.string.value_region_custom, regionSize()[0], regionSize()[1])
                : dims(perfMode ? 0 : resWidth);
        int effectiveBitrate = perfMode
                ? Math.min(bitrateMbps, ScreenRecorder.GAMING_MAX_BITRATE_MBPS) : bitrateMbps;
        return size + " · " + effectiveFps() + " fps · "
                + (hevc() ? "H.265" : "H.264") + " · " + effectiveBitrate + " Mbps";
    }

    private void updateQualityValues() {
        setValue(resolutionValueView, resolutionLabel());
        updateRegionValue();
        setValue(bitrateValueView, getString(R.string.value_mbps,
                perfMode ? Math.min(bitrateMbps, ScreenRecorder.GAMING_MAX_BITRATE_MBPS)
                        : bitrateMbps));
        setValue(fpsValueView, getString(R.string.value_fps, effectiveFps()));
        setValue(codecValueView, codecLabel());
        setValue(performanceValueView, getString(perfMode
                ? R.string.performance_on
                : R.string.performance_off));
        setValue(heroBody, summaryLine());
    }

    private void updateAudioValue() {
        if (audioValueView == null) return;
        int res;
        if (audioSource == ScreenRecorder.AUDIO_MIC) res = R.string.audio_mic;
        else if (audioSource == ScreenRecorder.AUDIO_INTERNAL) res = R.string.audio_internal;
        else if (audioSource == ScreenRecorder.AUDIO_INTERNAL_MIC) res = R.string.audio_internal_mic;
        else res = R.string.audio_none;
        setValue(audioValueView, getString(res));
    }

    private void updateLanguageValue() {
        if (languageValueView == null) return;
        setValue(languageValueView, LocaleHelper.nativeName(language));
    }

    private void updateTileValue() {
        if (tileValueView == null) return;
        setValue(tileValueView, getString(prefs.getBoolean("tileAdded", false)
                ? R.string.value_tile_added
                : R.string.value_tile_missing));
    }

    // ---------- Shizuku status ----------

    /** Says whether Shizuku is there, running and allowed, and fixes it. */
    private void updateShizukuValue() {
        if (shizukuValueView == null) return;
        int res;
        if (!ShizukuBridge.installed(this)) res = R.string.shizuku_not_installed;
        else if (!ShizukuBridge.running()) res = R.string.shizuku_not_running;
        else if (!ShizukuBridge.allowed()) res = R.string.shizuku_no_permission;
        else res = R.string.shizuku_connected;
        setValue(shizukuValueView, getString(res));
    }

    private void openShizukuStatus() {
        updateShizukuValue();
        if (!ShizukuBridge.installed(this)) {
            showCard(getString(R.string.shizuku_need_title),
                    getString(R.string.island_need_shizuku_body),
                    getString(R.string.island_install_shizuku), this::openShizukuDownload,
                    getString(R.string.dialog_cancel), null);
            return;
        }
        if (!ShizukuBridge.running()) {
            showCard(getString(R.string.shizuku_need_title),
                    getString(R.string.island_waiting_shizuku),
                    getString(R.string.island_open_shizuku), this::openShizukuApp,
                    getString(R.string.dialog_cancel), null);
            return;
        }
        Toast.makeText(this, ShizukuBridge.allowed()
                ? R.string.shizuku_connected_toast : R.string.shizuku_no_permission,
                Toast.LENGTH_SHORT).show();
    }

    // ---------- Updates ----------

    /** Asks GitHub for the newest release when the app opens, every quarter hour. */
    private void maybeCheckUpdates() {
        // The row already says what the last check found, so it is never blank
        // while the new check runs.
        String known = prefs.getString("lastRelease", "");
        boolean knownNewer = !known.isEmpty()
                && UpdateChecker.isNewer(known, versionName());
        if (!known.isEmpty()) {
            setUpdateValue(knownNewer
                    ? getString(R.string.updates_available, known)
                    : getString(R.string.updates_up_to_date));
        }
        long last = prefs.getLong("lastUpdateCheck", 0);
        // A release already known to be newer is looked up again at once: its
        // details are what the banner and the card need.
        if (!knownNewer && System.currentTimeMillis() - last < 15L * 60 * 1000) return;
        checkForUpdates(false);
    }

    /** Reads the latest release; "manual" means the user asked, so it answers either way. */
    private void checkForUpdates(final boolean manual) {
        if (updateChecking || updateDownloading) return;
        updateChecking = true;
        if (manual) setUpdateValue(getString(R.string.updates_checking));
        UpdateChecker.check(new UpdateChecker.OnCheck() {
            @Override
            public void done(UpdateChecker.Release release, String error) {
                updateChecking = false;
                prefs.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
                if (release == null) {
                    if (manual) {
                        setUpdateValue(getString(R.string.updates_failed));
                        showCard(getString(R.string.row_updates),
                                getString(R.string.updates_failed_body,
                                        error == null ? "" : error),
                                getString(R.string.action_ok), null, null, null);
                    }
                    return;
                }
                prefs.edit().putString("lastRelease", release.version).apply();
                boolean newer = UpdateChecker.isNewer(release.version, versionName());
                pendingUpdate = newer ? release : null;
                refreshUpdateBanner();
                setUpdateValue(newer
                        ? getString(R.string.updates_available, release.version)
                        : getString(R.string.updates_up_to_date));
                if (!manual) return;
                if (newer) {
                    showUpdateCard();
                } else {
                    showCard(getString(R.string.row_updates),
                            getString(R.string.update_up_to_date_body, release.version),
                            getString(R.string.action_ok), null, null, null);
                }
            }
        });
    }

    /** The About row: opens the update if one is known, otherwise checks again. */
    private void onUpdatesRow() {
        if (pendingUpdate != null) showUpdateCard();
        else checkForUpdates(true);
    }

    /** The card that offers the newest release, with the start of its notes. */
    private void showUpdateCard() {
        UpdateChecker.Release release = pendingUpdate;
        if (release == null) {
            checkForUpdates(true);
            return;
        }
        String notes = release.notes.trim();
        // The whole note can be long; the first paragraphs say what changed.
        if (notes.length() > 700) notes = notes.substring(0, 700).trim() + "…";
        String body = getString(R.string.update_body, release.version, versionName());
        if (!notes.isEmpty()) body += "\n\n" + notes;
        showCard(getString(R.string.update_title), body,
                getString(R.string.update_now), this::downloadUpdate,
                getString(R.string.update_later), null);
    }

    /** Fetches the APK and hands it to Android's installer. */
    private void downloadUpdate() {
        final UpdateChecker.Release release = pendingUpdate;
        if (release == null || updateDownloading) return;
        updateDownloading = true;
        setUpdateValue(getString(R.string.updates_downloading, 0));
        Toast.makeText(this, R.string.update_downloading, Toast.LENGTH_SHORT).show();
        UpdateChecker.download(this, release, new UpdateChecker.OnDownload() {
            @Override
            public void progress(int percent) {
                setUpdateValue(getString(R.string.updates_downloading, percent));
            }

            @Override
            public void done(java.io.File apk, String error) {
                updateDownloading = false;
                if (apk == null) {
                    setUpdateValue(getString(R.string.updates_failed));
                    Toast.makeText(MainActivity.this, R.string.update_download_failed,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                setUpdateValue(getString(R.string.updates_ready, release.version));
                if (!canInstallUpdates()) {
                    // Android keeps this choice for the user: the update waits
                    // here until it is allowed, then goes on by itself.
                    pendingInstall = apk;
                    askInstallPermission();
                    return;
                }
                if (!UpdateChecker.install(MainActivity.this, apk)) {
                    Toast.makeText(MainActivity.this, R.string.update_install_failed,
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    /** True when Android lets this app hand an APK to its installer. */
    private boolean canInstallUpdates() {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return getPackageManager().canRequestPackageInstalls();
        } catch (Exception e) {
            return true;
        }
    }

    /** Explains the one permission Android does not let an app grant itself. */
    private void askInstallPermission() {
        showCard(getString(R.string.update_permission_title),
                getString(R.string.update_permission_body),
                getString(R.string.update_permission_open), this::openInstallPermission,
                getString(R.string.update_permission_later), null);
    }

    private void openInstallPermission() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            Toast.makeText(this, R.string.update_install_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void refreshUpdateBanner() {
        if (updateBanner == null || updateBannerText == null) return;
        if (pendingUpdate == null) {
            updateBanner.setVisibility(View.GONE);
            return;
        }
        updateBannerText.setText(getString(R.string.update_banner, pendingUpdate.version));
        updateBanner.setVisibility(View.VISIBLE);
    }

    private void setUpdateValue(CharSequence text) {
        if (text == null) return;
        updateState = text.toString();
        if (updateValueView == null) return;
        setValue(updateValueView, text);
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void status(int res, int color) {
        if (statusView == null) return;
        statusView.setVisibility(View.VISIBLE);
        statusView.setText(res);
        statusView.setTextColor(color);
    }

    // ---------- Dialogs ----------

    /** Cards pop in with a slight scale instead of just appearing. */
    private void animateDialogIn(View card) {
        if (card == null) return;
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.setAlpha(0f);
        card.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(180)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .start();
    }

    private Dialog showCard(CharSequence title, CharSequence body,
                            String primaryText, final Runnable primary,
                            String secondaryText, final Runnable secondary) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(control(CARD, 22, 3f, 6f));
        card.setPadding(dp(20), dp(20), dp(20), dp(14));

        TextView dialogTitle = label(title, 18, TEXT, true);
        dialogTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        card.addView(dialogTitle, lp(MATCH, WRAP, 0, 0, 0, 0));

        TextView bodyView = label(body, 13, MUTED, false);
        bodyView.setLineSpacing(dp(3), 1f);
        card.addView(bodyView, lp(MATCH, WRAP, 0, 10, 0, 0));

        if (primaryText != null) {
            Button primaryButton = new Button(this);
            primaryButton.setAllCaps(false);
            primaryButton.setText(primaryText);
            primaryButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            primaryButton.setTypeface(Typeface.DEFAULT_BOLD);
            primaryButton.setStateListAnimator(null);
            styleButton(primaryButton, PRIMARY);
            primaryButton.setOnClickListener(v -> {
                dialog.dismiss();
                if (primary != null) primary.run();
            });
            card.addView(primaryButton, lp(MATCH, dp(46), 0, 20, 0, 0));
        }

        if (secondaryText != null) {
            Button secondaryButton = new Button(this);
            secondaryButton.setAllCaps(false);
            secondaryButton.setText(secondaryText);
            secondaryButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            secondaryButton.setStateListAnimator(null);
            secondaryButton.setBackground(control(NAV_ACTIVE, 14, 2.5f, 3f));
            secondaryButton.setTextColor(TEXT);
            secondaryButton.setOnClickListener(v -> {
                dialog.dismiss();
                if (secondary != null) secondary.run();
            });
            card.addView(secondaryButton, lp(MATCH, dp(44), 0, 4, 0, 0));
        }

        FrameLayout holder = new FrameLayout(this);
        holder.setPadding(dp(22), dp(22), dp(22), dp(22));
        holder.addView(card, new FrameLayout.LayoutParams(MATCH, WRAP));
        dialog.setContentView(holder);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.65f);
            window.setLayout(MATCH, WRAP);
        }
        dialog.show();
        if (window != null) window.setLayout(MATCH, WRAP);
        animateDialogIn(card);
        return dialog;
    }

    private interface OnPick {
        void pick(int index);
    }

    private interface OnConfirm {
        /** @return false to keep the dialog open (the input was not valid). */
        boolean run();
    }

    /** The card shown while a cut is written: nothing else should be touched. */
    private void showBusy(int textRes) {
        hideBusy();
        busyProgressReady = false;
        busyProgressReachedEnd = false;
        busyProgressValue = 0f;
        pendingTrimSuccess = null;
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(control(CARD, 20, 3f, 5f));
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        card.setMinimumWidth(dp(312));

        final WebView progress = new WebView(this);
        busyProgress = progress;
        progress.setBackgroundColor(Color.TRANSPARENT);
        progress.setOverScrollMode(View.OVER_SCROLL_NEVER);
        progress.setVerticalScrollBarEnabled(false);
        progress.setHorizontalScrollBarEnabled(false);
        progress.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        WebSettings settings = progress.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(false);
        progress.addJavascriptInterface(new TrimProgressBridge(), "TrimBridge");
        progress.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                if (view != busyProgress) return;
                busyProgressReady = true;
                String label = org.json.JSONObject.quote(getString(textRes));
                String theme = "window.trimProgressTheme('" + colorCss(INK) + "','"
                        + colorCss(CARD) + "','" + colorCss(PRIMARY) + "','"
                        + colorCss(ACCENT) + "','" + colorCss(SOFT) + "','"
                        + colorCss(BORDER) + "');window.trimProgressLabel(" + label
                        + ");window.trimProgressReset();window.trimProgressSet("
                        + busyProgressValue + ",true);";
                view.evaluateJavascript(theme, null);
            }
        });
        card.addView(progress, lp(MATCH, dp(214), 0, 0, 0, 0));

        TextView text = label(getString(textRes), 14, TEXT, true);
        text.setGravity(Gravity.CENTER);
        card.addView(text, lp(WRAP, WRAP, 0, 12, 0, 0));

        FrameLayout holder = new FrameLayout(this);
        holder.setPadding(dp(20), dp(40), dp(20), dp(40));
        holder.addView(card, new FrameLayout.LayoutParams(MATCH, WRAP));
        dialog.setContentView(holder);
        dialog.setCancelable(false);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.55f);
        }
        dialog.show();
        busyDialog = dialog;
        progress.loadUrl("file:///android_asset/trim_progress.html");
    }

    private void hideBusy() {
        Dialog dialog = busyDialog;
        WebView progress = busyProgress;
        busyDialog = null;
        busyProgress = null;
        busyProgressReady = false;
        pendingTrimSuccess = null;
        if (dialog != null) {
            try { dialog.dismiss(); } catch (Exception ignored) { }
        }
        if (progress != null) {
            try {
                progress.stopLoading();
                progress.removeJavascriptInterface("TrimBridge");
                progress.loadUrl("about:blank");
                progress.destroy();
            } catch (Exception ignored) { }
        }
    }

    private String colorCss(int color) {
        return String.format(java.util.Locale.US, "#%06X", color & 0xFFFFFF);
    }

    private void setBusyProgress(float value) {
        busyProgressValue = Math.max(0f, Math.min(1f, value));
        WebView progress = busyProgress;
        if (progress == null || !busyProgressReady) return;
        progress.evaluateJavascript("window.trimProgressSet(" + busyProgressValue + ",false)", null);
    }

    private final class TrimProgressBridge {
        @JavascriptInterface public void done() {
            handler.post(() -> {
                if (busyProgress == null) return;
                busyProgressReachedEnd = true;
                finishTrimAfterSakugaDone();
            });
        }
    }

    private void finishTrimAfterSakugaDone() {
        if (!busyProgressReachedEnd || pendingTrimSuccess == null) return;
        Runnable after = pendingTrimSuccess;
        pendingTrimSuccess = null;
        hideBusy();
        after.run();
    }

    /** A card with a custom view inside (the folder name field). */
    private Dialog showCustomCard(CharSequence title, View content, String primaryText,
                                  final OnConfirm primary, String secondaryText,
                                  final Runnable secondary) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(control(CARD, 22, 3f, 6f));
        card.setPadding(dp(20), dp(20), dp(20), dp(14));

        TextView dialogTitle = label(title, 18, TEXT, true);
        dialogTitle.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        card.addView(dialogTitle, lp(MATCH, WRAP, 0, 0, 0, 0));
        card.addView(content, lp(MATCH, WRAP, 0, 14, 0, 0));

        Button primaryButton = new Button(this);
        primaryButton.setAllCaps(false);
        primaryButton.setText(primaryText);
        primaryButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        primaryButton.setTypeface(Typeface.DEFAULT_BOLD);
        primaryButton.setStateListAnimator(null);
        styleButton(primaryButton, PRIMARY);
        primaryButton.setOnClickListener(v -> {
            if (primary == null || primary.run()) dialog.dismiss();
        });
        card.addView(primaryButton, lp(MATCH, dp(46), 0, 18, 0, 0));

        if (secondaryText != null) {
            Button secondaryButton = new Button(this);
            secondaryButton.setAllCaps(false);
            secondaryButton.setText(secondaryText);
            secondaryButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            secondaryButton.setStateListAnimator(null);
            secondaryButton.setBackground(control(NAV_ACTIVE, 14, 2.5f, 3f));
            secondaryButton.setTextColor(TEXT);
            secondaryButton.setOnClickListener(v -> {
                dialog.dismiss();
                if (secondary != null) secondary.run();
            });
            card.addView(secondaryButton, lp(MATCH, dp(44), 0, 4, 0, 0));
        }

        FrameLayout holder = new FrameLayout(this);
        holder.setPadding(dp(22), dp(22), dp(22), dp(22));
        holder.addView(card, new FrameLayout.LayoutParams(MATCH, WRAP));
        dialog.setContentView(holder);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.65f);
            window.setLayout(MATCH, WRAP);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
        if (window != null) window.setLayout(MATCH, WRAP);
        animateDialogIn(card);
        return dialog;
    }

    private void showChoices(CharSequence title, String[] items, int checked,
                             final OnPick onPick) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(control(CARD, 22, 3f, 6f));
        card.setPadding(dp(8), dp(18), dp(8), dp(8));

        TextView titleView = label(title, 18, TEXT, true);
        titleView.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        titleView.setPadding(dp(12), 0, dp(12), dp(6));
        card.addView(titleView, lp(MATCH, WRAP, 0, 0, 0, 0));

        // A long list (nineteen languages) scrolls, with the title and Cancel
        // still in sight.
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(13), dp(12), dp(13));
            row.setBackground(i == checked ? round(PRIMARY, 13, 0) : null);
            row.setClickable(true);
            row.setFocusable(true);

            TextView item = label(items[i], 14, i == checked ? PRIMARY_FG : MUTED, i == checked);
            // A Latin name in an Arabic screen still reads from the right.
            boolean rtl = getResources().getConfiguration().getLayoutDirection()
                    == View.LAYOUT_DIRECTION_RTL;
            item.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            row.addView(item, new LinearLayout.LayoutParams(0, WRAP, 1f));

            ImageView check = new ImageView(this);
            check.setImageResource(R.drawable.ic_check);
            check.setColorFilter(i == checked ? PRIMARY_FG : TEXT);
            check.setVisibility(i == checked ? View.VISIBLE : View.INVISIBLE);
            row.addView(check, new LinearLayout.LayoutParams(dp(18), dp(18)));

            row.setOnClickListener(v -> {
                dialog.dismiss();
                onPick.pick(index);
            });
            rows.addView(row, lp(MATCH, WRAP, 0, 0, 0, 0));
        }

        ScrollView scroller = new ScrollView(this);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.addView(rows, new ScrollView.LayoutParams(MATCH, WRAP));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(MATCH,
                items.length > 9 ? dp(46) * 9 : WRAP);
        card.addView(scroller, listParams);

        Button cancel = new Button(this);
        cancel.setAllCaps(false);
        cancel.setText(getString(R.string.dialog_cancel));
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        cancel.setStateListAnimator(null);
        cancel.setBackground(control(NAV_ACTIVE, 14, 2.5f, 3f));
        cancel.setTextColor(TEXT);
        cancel.setOnClickListener(v -> dialog.dismiss());
        card.addView(cancel, lp(MATCH, dp(44), 0, 6, 0, 0));

        FrameLayout holder = new FrameLayout(this);
        holder.setPadding(dp(22), dp(22), dp(22), dp(22));
        holder.addView(card, new FrameLayout.LayoutParams(MATCH, WRAP));
        dialog.setContentView(holder);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.65f);
            window.setLayout(MATCH, WRAP);
        }
        dialog.show();
        if (window != null) window.setLayout(MATCH, WRAP);
        animateDialogIn(card);
    }

    // ---------- Setup ----------

    private void maybeShowSetup() {
        if (prefs.getBoolean("setupDone", false)) return;
        prefs.edit().putBoolean("setupDone", true).apply();
        handler.postDelayed(this::setupBattery, 500);
    }

    private void setupBattery() {
        if (batteryUnrestricted()) {
            setupTile();
            return;
        }
        showCard(getString(R.string.setup_battery_title),
                getString(R.string.setup_battery_body),
                getString(R.string.setup_allow),
                () -> {
                    requestBatteryExemption();
                    handler.postDelayed(this::setupTile, 600);
                },
                getString(R.string.setup_later),
                this::setupTile);
    }

    private void setupTile() {
        showCard(getString(R.string.setup_tile_title),
                getString(R.string.setup_tile_body),
                getString(R.string.setup_tile_add),
                this::requestTile,
                getString(R.string.setup_tile_skip),
                null);
    }

    // ---------- Actions ----------

    private boolean batteryUnrestricted() {
        if (Build.VERSION.SDK_INT < 23) return true;
        try {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            return power.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    private void updateBatteryValue() {
        if (batteryValueView == null) return;
        setValue(batteryValueView, getString(batteryUnrestricted()
                ? R.string.battery_on
                : R.string.battery_off));
    }

    private void requestBatteryExemption() {
        if (batteryUnrestricted()) {
            status(R.string.status_battery_already, MUTED);
            updateBatteryValue();
            return;
        }
        try {
            Intent request = new Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(request);
        } catch (Exception e) {
            try {
                startActivity(new Intent(
                        android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
                status(R.string.status_battery_manual, MUTED);
            }
        }
    }

    private void requestTile() {
        if (Build.VERSION.SDK_INT < 24) {
            status(R.string.status_tile_failed, MUTED);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                StatusBarManager statusBar =
                        (StatusBarManager) getSystemService(STATUS_BAR_SERVICE);
                statusBar.requestAddTileService(
                        new ComponentName(this, QsTileService.class),
                        getString(R.string.app_name),
                        Icon.createWithResource(this, R.drawable.ic_tile),
                        getMainExecutor(),
                        result -> {
                            boolean ok = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                    || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED;
                            prefs.edit().putBoolean("tileAdded", ok).apply();
                            updateTileValue();
                            status(ok ? R.string.status_tile_added : R.string.status_tile_failed,
                                    ok ? GREEN : MUTED);
                        });
                return;
            } catch (Exception ignored) { }
        }
        prefs.edit().putBoolean("tileAdded", false).apply();
        updateTileValue();
        updateCaptureScopeValue();
        status(R.string.status_tile_failed, MUTED);
    }

    /** A whole-screen recording or just a chosen part of the screen. */
    private void chooseRegion() {
        if (blockWhileRecording()) return;
        if (perfMode) {
            status(R.string.region_disabled_game_mode, MUTED);
            return;
        }
        boolean on = prefs.getBoolean("regionOn", false);
        String[] items = {
                getString(R.string.value_region_full),
                getString(R.string.region_pick)
        };
        showChoices(getString(R.string.title_region), items, on ? 1 : 0, which -> {
            if (which == 0) {
                prefs.edit().putBoolean("regionOn", false).apply();
                updateRegionValue();
                // Without a frame the floating record button has nothing to do.
                RegionPickerService.stop(this);
                return;
            }
            if (!RegionPickerService.canDraw(this)) {
                pendingRegionPick = true;
                status(R.string.region_need_overlay, MUTED);
                requestOverlayPermission(REQ_REGION_OVERLAY);
                return;
            }
            RegionPickerService.start(this);
            status(R.string.region_hint, MUTED);
        });
    }

    /**
     * The chosen area in pixels. It is stored as parts of the screen, so the
     * same frame is meant after a rotation.
     */
    private int[] regionSize() {
        int[] size = nativeSize();
        float width = prefs.getFloat("regionW", 1f);
        float height = prefs.getFloat("regionH", 1f);
        return new int[]{
                Math.max(2, Math.round(size[0] * width) & ~1),
                Math.max(2, Math.round(size[1] * height) & ~1)
        };
    }

    private void updateRegionValue() {
        if (regionValueView == null) return;
        if (perfMode || !prefs.getBoolean("regionOn", false)) {
            setValue(regionValueView, getString(R.string.value_region_full));
            return;
        }
        int[] size = regionSize();
        setValue(regionValueView, getString(R.string.value_region_custom, size[0], size[1]));
    }

    private void chooseResolution() {
        if (blockWhileRecording()) return;
        final int[] widths = {0, 2160, 1440, 1080, 720, 480};
        final String[] names = new String[widths.length];
        for (int i = 0; i < widths.length; i++) {
            names[i] = widths[i] == 0
                    ? getString(R.string.value_native, dims(0))
                    : getString(R.string.value_class_size,
                            resolutionClass(widths[i]), dims(widths[i]));
        }
        int checked = 0;
        for (int i = 0; i < widths.length; i++) {
            if (widths[i] == resWidth) checked = i;
        }
        showChoices(getString(R.string.title_resolution), names, checked, which -> {
            resWidth = widths[which];
            prefs.edit().putInt("resWidth", resWidth).apply();
            updateQualityValues();
        });
    }

    private void chooseSaveFolder() {
        if (blockWhileRecording()) return;
        final String[] presets = {
                "Movies/Screen Recorder",
                "Movies/DenRecorder",
                "DCIM/DenRecorder",
                "Movies",
                "Download"
        };
        final String[] items = new String[presets.length + 2];
        int checked = -1;
        for (int i = 0; i < presets.length; i++) {
            items[i] = presets[i];
            if (presets[i].equals(saveFolder())) checked = i;
        }
        items[presets.length] = getString(R.string.folder_browse);
        items[presets.length + 1] = getString(R.string.folder_custom);
        showChoices(getString(R.string.title_folder), items, checked, which -> {
            if (which < presets.length) {
                applySaveFolder(presets[which]);
            } else if (which == presets.length) {
                openFolderPicker();
            } else {
                showFolderInput();
            }
        });
    }

    /** The phone's own folder browser, so no folder has to be typed by hand. */
    private void openFolderPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(pick, REQ_FOLDER);
        } catch (Exception e) {
            status(R.string.folder_browse_unavailable, RED);
        }
    }

    /**
     * Turns the picked folder into the relative path MediaStore writes to.
     * Only the phone's own storage has one; a card or a cloud folder has not.
     */
    private String folderFromTree(Uri tree) {
        try {
            String docId = android.provider.DocumentsContract.getTreeDocumentId(tree);
            if (docId == null) return null;
            int colon = docId.indexOf(':');
            String root = colon < 0 ? docId : docId.substring(0, colon);
            String path = colon < 0 ? "" : docId.substring(colon + 1);
            if (!"primary".equalsIgnoreCase(root)) return null;
            path = path.replaceAll("^/+", "").replaceAll("/+$", "");
            return path.isEmpty() ? null : path;
        } catch (Exception e) {
            return null;
        }
    }

    private void showFolderInput() {
        final EditText input = new EditText(this);
        input.setText(saveFolder());
        input.setHint(getString(R.string.folder_input_hint));
        input.setTextColor(TEXT);
        input.setHintTextColor(FAINT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setBackground(round(NAV_ACTIVE, 10, BORDER));
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        input.setSingleLine(true);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSelection(input.getText().length());

        showCustomCard(getString(R.string.title_folder), input,
                getString(R.string.dialog_save),
                () -> {
                    String value = input.getText().toString().trim();
                    value = value.replaceAll("^/+", "").replaceAll("/+$", "");
                    if (value.isEmpty() || value.contains("..")) {
                        Toast.makeText(this, R.string.folder_invalid, Toast.LENGTH_SHORT).show();
                        return false;
                    }
                    applySaveFolder(value);
                    return true;
                },
                getString(R.string.dialog_cancel), null);
    }

    private void applySaveFolder(String folder) {
        prefs.edit().putString("saveFolder", folder).apply();
        updateStorageValue();
        status(getString(R.string.status_folder_changed, folder), MUTED);
        if (screen == 2) loadRecordings();
    }

    private void updateStorageValue() {
        setValue(storageValueView, saveFolder());
        if (recordingsHint != null) {
            recordingsHint.setText(getString(R.string.hint_recordings, saveFolder()));
        }
    }

    // ---------- Size limit of the recordings folder ----------

    /** Off, then a size in GB: the oldest videos are removed to stay under it. */
    private static final int[] STORAGE_CAP_GB = {0, 2, 5, 10, 20};

    private int storageCapGb() {
        return prefs.getInt("storageCapGb", 0);
    }

    private void updateStorageCapValue() {
        if (storageCapValueView == null) return;
        int gb = storageCapGb();
        setValue(storageCapValueView, gb <= 0
                ? getString(R.string.storage_cap_off)
                : getString(R.string.storage_cap_gb, gb));
    }

    private void chooseStorageCap() {
        int current = storageCapGb();
        String[] names = new String[STORAGE_CAP_GB.length];
        names[0] = getString(R.string.storage_cap_off);
        int checked = 0;
        for (int i = 1; i < STORAGE_CAP_GB.length; i++) {
            names[i] = getString(R.string.storage_cap_gb, STORAGE_CAP_GB[i]);
            if (STORAGE_CAP_GB[i] == current) checked = i;
        }
        showChoices(getString(R.string.title_storage_cap), names, checked, which -> {
            final int gb = STORAGE_CAP_GB[which];
            if (gb == 0) {
                prefs.edit().putInt("storageCapGb", 0).apply();
                updateStorageCapValue();
                return;
            }
            // Turning a limit on removes videos, so it is said plainly before
            // the first one goes.
            showCard(getString(R.string.storage_cap_confirm_title),
                    getString(R.string.storage_cap_confirm_body, gb),
                    getString(R.string.storage_cap_confirm_ok),
                    () -> applyStorageCap(gb),
                    getString(R.string.dialog_cancel), null);
        });
    }

    private void applyStorageCap(final int gb) {
        prefs.edit().putInt("storageCapGb", gb).apply();
        updateStorageCapValue();
        new Thread(() -> {
            int removed;
            try {
                removed = StorageGuard.enforce(MainActivity.this);
            } catch (Exception e) {
                removed = 0;
            }
            final int count = removed;
            handler.post(() -> {
                if (isFinishing()) return;
                if (count > 0) {
                    Toast.makeText(this, getString(R.string.storage_cap_removed, count),
                            Toast.LENGTH_SHORT).show();
                    loadRecordings();
                }
            });
        }, "storage-cap").start();
    }

    // ---------- Screen orientation ----------

    /**
     * The rotation the screen is kept in while a recording runs. It is locked
     * for the whole recording (the phone's own rotation setting is restored
     * afterwards), so a finished video keeps one orientation.
     */
    private void chooseOrientation() {
        final String[] values = {"auto", "portrait", "landscape"};
        final String[] names = {
                getString(R.string.orientation_auto),
                getString(R.string.orientation_portrait),
                getString(R.string.orientation_landscape)
        };
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(orientation)) checked = i;
        }
        showChoices(getString(R.string.title_orientation), names, checked, which -> {
            orientation = values[which];
            prefs.edit().putString("orientation", orientation).apply();
            updateOrientationValue();
            if (!"auto".equals(orientation) && !RotationLock.usable(this)) {
                showCard(getString(R.string.orientation_permission_title),
                        getString(R.string.orientation_permission_body),
                        getString(R.string.orientation_permission_grant),
                        this::requestRotationPermission,
                        getString(R.string.orientation_permission_later), null);
            }
        });
    }

    /** Android needs this special grant before an app may change rotation. */
    private void requestRotationPermission() {
        try {
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName())), REQ_WRITE_SETTINGS);
        } catch (Exception e) {
            try {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS),
                        REQ_WRITE_SETTINGS);
            } catch (Exception ignored) {
                status(R.string.orientation_permission_unavailable, RED);
            }
        }
    }

    private void updateOrientationValue() {
        if (orientationValueView == null) return;
        int res = "portrait".equals(orientation) ? R.string.orientation_portrait
                : "landscape".equals(orientation) ? R.string.orientation_landscape
                : R.string.orientation_auto;
        setValue(orientationValueView, getString(res));
    }

    // ---------- Drawing on screen ----------

    /**
     * The floating button with rectangle, circle, pause and stop. Android needs
     * the "display over other apps" grant before anything can be drawn.
     */
    private void toggleDrawOverlay() {
        drawOverlay = !drawOverlay;
        prefs.edit().putBoolean("drawOverlay", drawOverlay).apply();
        updateDrawValue();
        if (drawOverlay && !DrawOverlayService.canDraw(this)) {
            showCard(getString(R.string.draw_permission_title),
                    getString(R.string.draw_permission_body),
                    getString(R.string.draw_permission_grant),
                    this::requestOverlayPermission,
                    getString(R.string.draw_permission_later), null);
        }
    }

    private String[] drawSizeLabels() {
        return new String[]{
                getString(R.string.draw_size_small),
                getString(R.string.draw_size_medium),
                getString(R.string.draw_size_large),
                getString(R.string.draw_size_huge)
        };
    }

    private void chooseDrawSize() {
        String[] sizes = drawSizeLabels();
        showChoices(getString(R.string.title_draw_size), sizes,
                Math.max(0, Math.min(sizes.length - 1, drawSize)), which -> {
                    drawSize = which;
                    prefs.edit().putInt("drawSize", drawSize).apply();
                    updateDrawSizeValue();
                    DrawOverlayService.refreshSize(this);
                });
    }

    private void updateDrawSizeValue() {
        if (drawSizeValueView == null) return;
        String[] sizes = drawSizeLabels();
        setValue(drawSizeValueView, sizes[Math.max(0, Math.min(sizes.length - 1, drawSize))]);
    }

    /** Always in sight, or faded away while nobody uses it. */
    private void chooseDrawMode() {
        String[] modes = {
                getString(R.string.draw_mode_always),
                getString(R.string.draw_mode_fade)
        };
        showChoices(getString(R.string.title_draw_mode), modes, drawAutoHide ? 1 : 0, which -> {
            drawAutoHide = which == 1;
            prefs.edit().putBoolean("drawAutoHide", drawAutoHide).apply();
            updateDrawModeValue();
            DrawOverlayService.refreshMode(this);
        });
    }

    private void chooseScreenOff() {
        String[] modes = {
                getString(R.string.screen_off_stop),
                getString(R.string.screen_off_resume)
        };
        showChoices(getString(R.string.title_screen_off), modes,
                "resume".equals(screenOffAction) ? 1 : 0, which -> {
            screenOffAction = which == 1 ? "resume" : "stop";
            prefs.edit().putString("screenOffAction", screenOffAction).apply();
            updateScreenOffValue();
        });
    }

    private void updateScreenOffValue() {
        if (screenOffValueView == null) return;
        setValue(screenOffValueView, getString("resume".equals(screenOffAction)
                ? R.string.screen_off_resume : R.string.screen_off_stop));
    }

    private void updateDrawModeValue() {
        if (drawModeValueView == null) return;
        setValue(drawModeValueView, getString(drawAutoHide
                ? R.string.draw_mode_fade : R.string.draw_mode_always));
    }

    private void requestOverlayPermission() {
        requestOverlayPermission(REQ_OVERLAY);
    }

    private void requestOverlayPermission(int requestCode) {
        try {
            startActivityForResult(new Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())), requestCode);
        } catch (Exception e) {
            status(R.string.draw_permission_unavailable, RED);
        }
    }

    private void updateDrawValue() {
        if (drawValueView == null) return;
        int res = !drawOverlay ? R.string.value_draw_off
                : DrawOverlayService.canDraw(this) ? R.string.value_draw_on
                : R.string.value_draw_need;
        setValue(drawValueView, getString(res));
    }

    private void chooseBitrate() {
        if (blockWhileRecording()) return;
        final int[] values = {15, 20, 25, 32, 40, 50};
        final String[] names = new String[values.length];
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            names[i] = getString(R.string.value_mbps, values[i]);
            if (values[i] == bitrateMbps) checked = i;
        }
        showChoices(getString(R.string.title_quality), names, checked, which -> {
            bitrateMbps = values[which];
            prefs.edit().putInt("bitrateMbps", bitrateMbps).apply();
            updateQualityValues();
        });
    }

    private void chooseFps() {
        if (blockWhileRecording()) return;
        final int[] values = {30, 60, 90, 120};
        final String[] names = new String[values.length];
        int checked = 1;
        for (int i = 0; i < values.length; i++) {
            names[i] = getString(R.string.value_fps, values[i]);
            if (values[i] == videoFps) checked = i;
        }
        showChoices(getString(R.string.title_fps), names, checked, which -> {
            videoFps = values[which];
            prefs.edit().putInt("fps", videoFps).apply();
            updateQualityValues();
        });
    }

    /**
     * Caps the recording at 60 fps so a game running next to it keeps its
     * frame rate. Turning it off lets the picked frame rate through.
     */
    private void togglePerformance() {
        if (blockWhileRecording()) return;
        perfMode = !perfMode;
        prefs.edit().putBoolean("perfMode", perfMode).apply();
        if (perfMode) {
            DrawOverlayService.stop(this);
            RegionPickerService.stop(this);
        }
        updateQualityValues();
        status(perfMode ? R.string.performance_on : R.string.performance_off, MUTED);
    }

    private void chooseCodec() {
        if (blockWhileRecording()) return;
        final String[] values = {"avc", "hevc"};
        final String[] names = {
                getString(R.string.codec_avc_item),
                getString(R.string.codec_hevc_item)
        };
        showChoices(getString(R.string.title_codec), names, hevc() ? 1 : 0, which -> {
            codec = values[which];
            prefs.edit().putString("codec", codec).apply();
            updateQualityValues();
        });
    }

    private void chooseAudioSource() {
        if (blockWhileRecording()) return;
        final int[] values = {
                ScreenRecorder.AUDIO_INTERNAL,
                ScreenRecorder.AUDIO_INTERNAL_MIC,
                ScreenRecorder.AUDIO_MIC,
                ScreenRecorder.AUDIO_NONE
        };
        final String[] names = {
                getString(R.string.audio_internal),
                getString(R.string.audio_internal_mic),
                getString(R.string.audio_mic),
                getString(R.string.audio_none)
        };
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == audioSource) checked = i;
        }
        showChoices(getString(R.string.title_audio), names, checked, which -> {
            audioSource = values[which];
            prefs.edit().putInt("audio", audioSource).apply();
            updateAudioValue();
        });
    }

    private void chooseLanguage() {
        // Each language is written the way
        // it writes itself, so nobody has to read English to find their own.
        String[][] languages = LocaleHelper.LANGUAGES;
        final String[] values = new String[languages.length];
        final String[] names = new String[languages.length];
        for (int i = 0; i < languages.length; i++) {
            values[i] = languages[i][0];
            names[i] = languages[i][1];
        }
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(language)) checked = i;
        }
        showChoices(getString(R.string.title_language), names, checked, which -> {
                    language = values[which];
                    prefs.edit().putString(LocaleHelper.KEY, language)
                            .putBoolean("openSettingsNext", true).apply();
                    try {
                        if (Build.VERSION.SDK_INT >= 24) {
                            TileService.requestListeningState(this,
                                    new ComponentName(this, QsTileService.class));
                        }
                    } catch (Exception ignored) { }
                    recreate();
                });
    }

    private void chooseTheme() {
        final String[] values = {"dark", "light", "auto"};
        final String[] names = {
                getString(R.string.theme_dark),
                getString(R.string.theme_light),
                getString(R.string.theme_auto)
        };
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(theme)) checked = i;
        }
        showChoices(getString(R.string.title_theme), names, checked, which -> {
            theme = values[which];
            // Come back to the settings screen after the new palette is applied.
            prefs.edit().putString("theme", theme)
                    .putBoolean("openSettingsNext", true).apply();
            recreate();
        });
    }

    // ---------- Super Island (beta) ----------

    private void chooseIsland() {
        final boolean on = Island.enabled(this);
        String body = getString(R.string.island_body);
        if (on) body = getString(R.string.island_body_on);
        showCard(getString(R.string.island_title), body,
                getString(on ? R.string.island_disable : R.string.island_enable),
                on ? this::disableIsland : this::enableIslandIfAuthorized,
                getString(R.string.dialog_cancel), null);
    }

    private void updateIslandValue() {
        if (islandValueView == null) return;
        int res;
        if (!Island.enabled(this)) res = R.string.island_value_off;
        else if (Island.allowed(this)) res = R.string.island_value_on;
        else res = R.string.island_value_need;
        setValue(islandValueView, getString(res));
        setValue(islandModeValueView, getString(Island.onlyWhenPulled(this)
                ? R.string.island_mode_pull : R.string.island_mode_always));
    }

    /** The island can wait for a pull of the status bar, or stay visible. */
    private void chooseIslandMode() {
        boolean always = !Island.onlyWhenPulled(this);
        showChoices(getString(R.string.title_island_mode),
                new String[]{getString(R.string.island_mode_pull),
                        getString(R.string.island_mode_always)},
                always ? 1 : 0, which -> {
                    Island.setAlwaysVisible(this, which == 1);
                    updateIslandValue();
                });
    }

    private void disableIsland() {
        Island.setEnabled(this, false);
        Island.hideTest(this);
        updateIslandValue();
        Toast.makeText(this, R.string.island_off_toast, Toast.LENGTH_SHORT).show();
    }

    private void enableIslandIfAuthorized() {
        if (!Island.isXiaomi()) {
            Toast.makeText(this, R.string.island_no_xiaomi, Toast.LENGTH_LONG).show();
            return;
        }
        Island.forgetVerdict();
        if (Island.allowed(this)) {
            Island.setEnabled(this, true);
            updateIslandValue();
            Island.showTest(this);
            handler.postDelayed(() -> Island.hideTest(this), 15_000);
            showCard(getString(R.string.island_done_title),
                    getString(R.string.island_done_body),
                    getString(R.string.dialog_ok), null, null, null);
            return;
        }
        showCard(getString(R.string.island_permission_title),
                getString(R.string.island_permission_body),
                getString(R.string.island_permission_docs), this::openIslandPermissionDocs,
                getString(R.string.dialog_cancel), null);
    }

    private void openIslandPermissionDocs() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://dev.mi.com/xiaomihyperos/documentation/detail?pId=2146")));
        } catch (Exception e) {
            Toast.makeText(this, R.string.island_no_browser, Toast.LENGTH_LONG).show();
        }
    }

    private void openShizukuApp() {
        Intent intent = getPackageManager().getLaunchIntentForPackage(ShizukuBridge.PACKAGE);
        if (intent == null) {
            openShizukuDownload();
            return;
        }
        try {
            startActivity(intent);
        } catch (Exception e) {
            openShizukuDownload();
        }
    }

    private void openShizukuDownload() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://shizuku.rikka.app/download/")));
        } catch (Exception e) {
            Toast.makeText(this, R.string.island_no_browser, Toast.LENGTH_LONG).show();
        }
    }

    private void updateThemeValue() {
        if (themeValueView == null) return;
        int res = "light".equals(theme) ? R.string.theme_light
                : "dark".equals(theme) ? R.string.theme_dark
                : R.string.theme_auto;
        setValue(themeValueView, getString(res));
    }

    private void chooseCaptureScope() {
        String scope = prefs.getString("captureScope", "display");
        String[] names = new String[]{getString(R.string.capture_scope_full),
                getString(R.string.capture_scope_choose)};
        showChoices(getString(R.string.title_capture_scope), names,
                "choose".equals(scope) ? 1 : 0, which -> {
                    prefs.edit().putString("captureScope", which == 1 ? "choose" : "display").apply();
                    updateCaptureScopeValue();
                });
    }

    private void updateCaptureScopeValue() {
        if (captureScopeValueView == null) return;
        int label = "choose".equals(prefs.getString("captureScope", "display"))
                ? R.string.capture_scope_choose : R.string.capture_scope_full;
        setValue(captureScopeValueView, getString(label));
    }

    private boolean blockWhileRecording() {
        if (!RecorderService.isRecording) return false;
        status(R.string.status_stop_first, MUTED);
        return true;
    }

    private void onMainButton() {
        if (RecorderService.isRecording) {
            RecorderService.requestStop(this);
            status(R.string.status_stopping, MUTED);
            return;
        }
        beginStart();
    }

    private void beginStart() {
        // A locked orientation only works with the "modify system settings"
        // grant; offer it here instead of silently recording unlocked.
        if (!"auto".equals(orientation) && !RotationLock.usable(this)) {
            showCard(getString(R.string.orientation_permission_title),
                    getString(R.string.orientation_permission_body),
                    getString(R.string.orientation_permission_grant),
                    this::requestRotationPermission,
                    getString(R.string.orientation_permission_skip),
                    this::continueStart);
            return;
        }
        continueStart();
    }

    private void continueStart() {
        List<String> needed = new ArrayList<>();
        // Before Android 10 "device audio" falls back to the microphone.
        boolean needsMic = audioSource == ScreenRecorder.AUDIO_MIC
                || audioSource == ScreenRecorder.AUDIO_INTERNAL_MIC
                || (audioSource == ScreenRecorder.AUDIO_INTERNAL && Build.VERSION.SDK_INT < 29);
        if (needsMic && !hasPermission(Manifest.permission.RECORD_AUDIO)) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT <= 28 && !hasPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            // Android 9 and older save the video as a plain file on the card.
            needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        if (Build.VERSION.SDK_INT >= 33
                && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) {
            pendingStart = true;
            requestPermissions(needed.toArray(new String[0]), REQ_PERMISSIONS);
            return;
        }
        askProjection();
    }

    /** checkSelfPermission exists from Android 6; older versions grant at install. */
    private boolean hasPermission(String permission) {
        if (Build.VERSION.SDK_INT < 23) {
            return getPackageManager().checkPermission(permission, getPackageName())
                    == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void startRecorderService(Intent intent) {
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void askProjection() {
        MediaProjectionManager manager =
                (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        try {
            // Default to the full display. Users can opt into Android's
            // scope chooser in Settings to capture one app window instead.
            Intent capture;
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    capture = manager.createScreenCaptureIntent(
                            "choose".equals(prefs.getString("captureScope", "display"))
                                    ? MediaProjectionConfig.createConfigForUserChoice()
                                    : MediaProjectionConfig.createConfigForDefaultDisplay());
                } catch (Exception e) {
                    capture = manager.createScreenCaptureIntent();
                }
            } else {
                capture = manager.createScreenCaptureIntent();
            }
            projectionRequested = true;
            startActivityForResult(capture, REQ_PROJECTION);
            status(R.string.status_allow_capture, MUTED);
        } catch (Exception e) {
            projectionRequested = false;
            status(R.string.status_capture_unavailable, RED);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MEDIA) {
            queryRecordings();
            return;
        }
        if (requestCode != REQ_PERMISSIONS || !pendingStart) return;
        pendingStart = false;

        boolean needsMic = audioSource == ScreenRecorder.AUDIO_MIC
                || audioSource == ScreenRecorder.AUDIO_INTERNAL_MIC
                || (audioSource == ScreenRecorder.AUDIO_INTERNAL && Build.VERSION.SDK_INT < 29);
        if (needsMic && !hasPermission(Manifest.permission.RECORD_AUDIO)) {
            audioSource = audioSource == ScreenRecorder.AUDIO_INTERNAL_MIC
                    && Build.VERSION.SDK_INT >= 29
                    ? ScreenRecorder.AUDIO_INTERNAL
                    : ScreenRecorder.AUDIO_NONE;
            prefs.edit().putInt("audio", audioSource).apply();
            updateAudioValue();
            status(R.string.status_mic_denied, MUTED);
        }
        askProjection();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_REGION_OVERLAY) {
            if (pendingRegionPick) {
                pendingRegionPick = false;
                if (RegionPickerService.canDraw(this)) {
                    RegionPickerService.start(this);
                    status(R.string.region_hint, MUTED);
                } else {
                    status(R.string.region_need_overlay, RED);
                }
            }
            return;
        }
        if (requestCode == REQ_OVERLAY) {
            updateDrawValue();
            status(DrawOverlayService.canDraw(this)
                    ? R.string.draw_permission_on
                    : R.string.draw_permission_off, MUTED);
            return;
        }
        if (requestCode == REQ_FOLDER) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            String folder = folderFromTree(data.getData());
            if (folder == null) {
                showCard(getString(R.string.folder_browse_unsupported_title),
                        getString(R.string.folder_browse_unsupported_body),
                        getString(R.string.dialog_ok), null, null, null);
                return;
            }
            applySaveFolder(folder);
            return;
        }
        if (requestCode == REQ_WRITE_SETTINGS) {
            updateOrientationValue();
            status(RotationLock.canWrite(this)
                    ? R.string.orientation_permission_on
                    : R.string.orientation_permission_off, MUTED);
            return;
        }
        if (requestCode != REQ_PROJECTION) return;
        projectionRequested = false;
        if (resultCode != RESULT_OK || data == null) {
            status(R.string.status_capture_denied, MUTED);
            return;
        }

        dialogShown = false;
        sawRecording = false;

        Intent intent = new Intent(this, RecorderService.class)
                .setAction(RecorderService.ACTION_START)
                .putExtra(RecorderService.EXTRA_RESULT_CODE, resultCode)
                .putExtra(RecorderService.EXTRA_DATA, data)
                .putExtra(RecorderService.EXTRA_AUDIO, audioSource);
        try {
            startRecorderService(intent);
            status(R.string.status_starting, MUTED);
            // The service is starting right now: look again in a moment so the
            // screen switches to "recording" at once instead of waiting for the
            // slower idle poll.
            handler.removeCallbacks(poll);
            handler.postDelayed(poll, 200);
        } catch (Exception e) {
            status(getString(R.string.status_start_failed, String.valueOf(e.getMessage())), RED);
        }
    }

    private void status(String text, int color) {
        if (statusView == null) return;
        statusView.setVisibility(View.VISIBLE);
        boolean same = text != null && text.contentEquals(statusView.getText());
        statusView.setTextColor(color);
        if (same && statusView.getAlpha() == 1f) return;
        statusView.animate().cancel();
        statusView.setText(text);
        if (same) {
            statusView.setAlpha(1f);
            return;
        }
        statusView.setAlpha(0f);
        statusView.setTranslationY(dp(4));
        statusView.animate().alpha(1f).translationY(0f).setDuration(180).start();
    }

    // ---------- State refresh ----------

    private void updateUi() {
        boolean recording = RecorderService.isRecording;
        if (recording) {
            sawRecording = true;
            stopDetectedAt = 0;
            if (!uiRecording) {
                uiRecording = true;
                setMainButton(true);
                if (markButton != null) markButton.setVisibility(View.VISIBLE);
                updateMarkButton();
                startDotAnimation();
            }
            if (markButton != null) updateMarkButton();
            long elapsed = RecorderService.elapsedMs();
            String title = getString(RecorderService.isPaused
                    ? R.string.hero_paused_title
                    : R.string.hero_recording_title)
                    + "  " + formatDuration(elapsed);
            // Setting the same text again would re-lay out the row for nothing.
            if (!title.contentEquals(heroTitle.getText())) heroTitle.setText(title);
            statusView.setVisibility(View.GONE);
        } else {
            if (uiRecording) {
                uiRecording = false;
                setMainButton(false);
                if (markButton != null) markButton.setVisibility(View.GONE);
                heroTitle.setText(R.string.hero_ready_title);
                stopDotAnimation();
            }
            if (sawRecording) {
                if (stopDetectedAt == 0) stopDetectedAt = System.currentTimeMillis();
                boolean pending = RecorderService.lastUri == null
                        && RecorderService.lastError == null;
                if (pending && System.currentTimeMillis() - stopDetectedAt < 10_000) {
                    status(R.string.status_saving, MUTED);
                    return;
                }
                sawRecording = false;
                stopDetectedAt = 0;
                showResultDialog(RecorderService.lastUri, RecorderService.lastError);
            }
            if (RecorderService.lastError != null) {
                status(RecorderService.lastError, RED);
            } else {
                status(getString(R.string.status_ready, saveFolder()), MUTED);
            }
        }
    }

    /** Says how many highlights the running recording has. */
    private void updateMarkButton() {
        if (markLabel == null) return;
        int count = RecorderService.markCount();
        String text = count <= 0
                ? getString(R.string.overlay_mark)
                : getString(R.string.mark_count, count);
        if (!text.contentEquals(markLabel.getText())) markLabel.setText(text);
        if (markButton != null && markButton.getVisibility() != View.VISIBLE) {
            markButton.setVisibility(View.VISIBLE);
        }
    }

    /** The red dot next to "Recording" pulses slowly. */
    private void startDotAnimation() {
        if (recordingDot == null) return;
        recordingDot.setVisibility(View.VISIBLE);
        if (dotAnimator != null) return;
        dotAnimator = ValueAnimator.ofFloat(1f, 0.3f);
        dotAnimator.setDuration(650);
        dotAnimator.setRepeatCount(ValueAnimator.INFINITE);
        dotAnimator.setRepeatMode(ValueAnimator.REVERSE);
        dotAnimator.addUpdateListener(animation -> {
            if (recordingDot != null) {
                recordingDot.setAlpha((float) animation.getAnimatedValue());
            }
        });
        dotAnimator.start();
    }

    private void stopDotAnimation() {
        if (dotAnimator != null) {
            dotAnimator.cancel();
            dotAnimator = null;
        }
        if (recordingDot != null) {
            recordingDot.setAlpha(1f);
            recordingDot.setVisibility(View.GONE);
        }
    }

    private void showResultDialog(final Uri uri, String error) {
        if (dialogShown) return;
        if (uri == null && error == null) return;
        dialogShown = true;

        if (uri != null) {
            String detail = RecorderService.lastSummary;
            String message = getString(R.string.saved_body, saveFolder());
            String note = RecorderService.lastNote;
            if (note != null) message = message + "\n\n" + note;
            if (detail != null) message = message + "\n\n" + detail;
            showCard(getString(R.string.saved_title), message,
                    getString(R.string.dialog_open),
                    () -> {
                        try {
                            Intent view = new Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(uri, "video/mp4")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(view);
                        } catch (Exception ignored) { }
                    },
                    getString(R.string.dialog_close), null);
        } else {
            showCard(getString(R.string.failed_title), error,
                    getString(R.string.dialog_ok), null, null, null);
        }
    }

    private static String formatDuration(long ms) {
        long total = Math.max(0, ms) / 1000L;
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60);
    }
}
