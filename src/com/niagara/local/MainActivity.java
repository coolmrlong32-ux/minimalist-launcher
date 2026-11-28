package com.niagara.local;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 极简桌面 · Minimalist Launcher (v3.0.0 Niagara Architecture Coordinator)
 *
 * 职责收敛为生命周期编排、Insets/WallpaperColors/Predictive Back 系统桥接与 7 大模块化引擎协调：
 * - IconRenderer / AnyconRenderer: 图标造型、真 Monet 单色适配、Anycons 符号与图标包渲染；
 * - AppRepository: 应用扫描、分身隔离、文件夹与通用网页快捷方式 (`web_shortcuts_v1`)；
 * - SearchController: 120Hz 贴键盘搜索、22 项系统快捷设置直达与计算/单位换算；
 * - HomeStreamAdapter: 首页一体流与流体字母波浪物理耦合；
 * - HomeGestureRouter: 全域滑动手势、原地拖拽排序与悬浮圆钮双独立动作；
 * - MediaAgendaController: 媒体会话、7 日日程、天气城市、便签、通知摘要与防沉迷开关配置；
 * - ContextSuggestionEngine: 零轮询 AudioDeviceCallback 情景音频推荐。
 */
public class MainActivity extends Activity {

    static final class AppEntry {
        String label;
        String rawLabel;
        String idKey;
        String fullPy;
        String iniPy;
        String altFullPy = "";
        String altIniPy = "";
        String t9Digits;
        ComponentName component;
        UserHandle user;
        long userSerial;
        char groupChar;
        boolean isClone;
        Drawable rawIcon;
        Drawable shapedIcon;
        int shapedMode = -1;
        boolean isShortcut;
        ShortcutInfo shortcutInfo;
        Intent shortcutIntent;
    }

    static final class StreamRow {
        static final int TYPE_SECTION = 0;
        static final int TYPE_FAV_APP = 1;
        static final int TYPE_ALL_APP = 2;
        static final int TYPE_CALC_RESULT = 3;
        static final int TYPE_FOLDER = 4;
        static final int TYPE_SHORTCUT_RESULT = 5;
        static final int TYPE_WEB_SEARCH = 6;
        static final int TYPE_SURFACED_DIVIDER = 7;
        static final int TYPE_PINNED_SHORTCUT = 8;
        static final int TYPE_QUICK_SETTING = 9;
        static final int TYPE_CONTEXT_SUGGEST = 10;
        static final int VIEW_TYPE_COUNT = 11;

        final int type;
        final String text;
        final AppEntry app;
        final int folderIdx;
        final ShortcutInfo shortcut;
        final String slotToken;
        final Intent actionIntent;
        final List<AppEntry> contextApps;

        StreamRow(int type, String text, AppEntry app) {
            this(type, text, app, -1, null, null, null, null);
        }

        StreamRow(int type, String text, AppEntry app, int folderIdx) {
            this(type, text, app, folderIdx, null, null, null, null);
        }

        StreamRow(int type, String text, AppEntry app, ShortcutInfo shortcut) {
            this(type, text, app, -1, shortcut, null, null, null);
        }

        StreamRow(int type, String text, AppEntry app, int folderIdx, ShortcutInfo shortcut) {
            this(type, text, app, folderIdx, shortcut, null, null, null);
        }

        StreamRow(int type, String text, AppEntry app, int folderIdx, ShortcutInfo shortcut, String slotToken) {
            this(type, text, app, folderIdx, shortcut, slotToken, null, null);
        }

        StreamRow(String qsTitle, String qsSubtitle, Intent actionIntent) {
            this(TYPE_QUICK_SETTING, qsTitle, null, -1, null, qsSubtitle, actionIntent, null);
        }

        StreamRow(List<AppEntry> contextApps) {
            this(TYPE_CONTEXT_SUGGEST, null, null, -1, null, null, null, contextApps);
        }

        private StreamRow(int type, String text, AppEntry app, int folderIdx, ShortcutInfo shortcut,
                          String slotToken, Intent actionIntent, List<AppEntry> contextApps) {
            this.type = type;
            this.text = text;
            this.app = app;
            this.folderIdx = folderIdx;
            this.shortcut = shortcut;
            this.slotToken = slotToken;
            this.actionIntent = actionIntent;
            this.contextApps = contextApps;
        }
    }

    static final class ShortcutSearchEntry {
        final ShortcutInfo shortcut;
        final AppEntry owner;
        final String label;
        final String fullPy;
        final String iniPy;

        ShortcutSearchEntry(ShortcutInfo sc, AppEntry owner, String label) {
            this.shortcut = sc;
            this.owner = owner;
            this.label = label;
            String[] keys = PinyinEngine.buildSearchKeys(label);
            this.fullPy = keys[0];
            this.iniPy = keys[1];
        }
    }

    interface IntSelectCallback {
        void onSelect(int idx);
    }

    interface AppEntryCallback {
        void onSelect(AppEntry app);
    }

    static final String WAVE_SYMBOLS = "★ABCDEFGHIJKLMNOPQRSTUVWXYZ#";
    static final String PREF_FILE = "niagara_local";

    static final String K_STICKY_NOTE = "sticky_note";
    static final String K_THEME_IDX = "theme_idx";
    static final String K_DIM_PCT = "dim_pct";
    static final String K_FLOW_ANIM = "flow_anim";
    static final String K_FAV_CARDS = "fav_cards_v2";
    static final String K_PULL_DOWN_SEARCH = "pull_down_search_v1";
    static final String K_WALL_STYLE_IDX = "wall_style_idx";
    static final String K_FONT_IDX = "font_idx";
    static final String K_TEXT_SCALE = "text_scale";
    static final String K_ROW_DENSITY = "row_density";
    static final String K_USE_24H = "use_24h";
    static final String K_CLOCK_STYLE = "clock_style_v1";
    static final String K_WAVE_ADAPTIVE_ALPHA = "wave_adaptive_alpha_v1";
    static final String K_PULL_LAUNCH = "pull_launch";
    static final String K_INLINE_NOTIF = "inline_notif";
    static final String K_SURFACE_UNREAD_HOME = "surface_unread_home_v1";
    static final String K_SHOW_MEDIA = "show_media";
    static final String K_SHOW_AGENDA = "show_agenda";
    static final String K_DOUBLE_TAP_LOCK = "double_tap_lock";
    static final String K_BIOMETRIC_HIDE = "biometric_hide";
    static final String K_KEEP_ALIVE = "keep_alive";
    static final String K_STATUS_BAR_MODE = "status_bar_mode_v1";
    static final String K_WAVE_IDLE_DOTS = "wave_idle_dots_v1";
    static final String K_ONE_HAND_GRAVITY = "one_hand_gravity_v1";
    static final String K_HIDE_STATUS_BAR = "hide_status_bar_v1";

    static final int REQ_EXPORT_JSON = 201;
    static final int REQ_IMPORT_JSON = 202;
    static final int REQ_PICK_WALL = 203;
    static final int REQ_CAL_PERM = 204;
    static final int REQ_CRED_UNLOCK = 205;
    static final int REQ_WEATHER_LOC = 206;
    static final int REQ_NOTIF_PERM = 207;

    private static final String[] FONT_NAMES = {"现代纤巧", "均衡标准", "醒目中粗", "人文衬线", "极客等宽"};
    private static final String[] FONT_FAMILIES = {"sans-serif-light", "sans-serif", "sans-serif-medium", "serif", "monospace"};
    private static final String[] DENSITY_NAMES = {"紧凑灵巧", "黄金舒适", "舒展宽松"};

    static volatile boolean hasWindowFocusNow = false;

    final Handler uiHandler = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    LauncherApps launcherApps;
    UserManager userManager;
    WidgetHostHelper widgetHelper;
    PopupCardController popupController;
    GlanceDetailPopup glancePopup;

    IconRenderer iconRenderer;
    AppRepository appRepo;
    SearchController searchCtrl;
    HomeStreamAdapter streamAdapter;
    HomeStreamAdapter streamAdapterCtrl;
    MediaAgendaController mediaAgendaCtrl;
    HomeGestureRouter gestureRouter;
    ContextSuggestionEngine contextEngine;

    float dpUnit;
    float textScale = 1.0f;
    AuroraTheme theme;
    Typeface typeface;
    Typeface typefaceBold;
    GradientDrawable cachedFavCardNormal, cachedFavCardNotif;

    FrameLayout workspaceRoot;
    AuroraBackdropView backdropView;
    LinearLayout workspaceMainColumn;
    FrameLayout headerHolder;
    NiagaraHeaderView niagaraHeaderView;
    ListView streamListView;
    NiagaraWaveView rightWaveBar, leftGhostWaveBar;
    NiagaraCoinButton coinButton;
    TextView homeReorderDonePill;
    Dialog currentSheetDialog;

    int currentTopInsetPx = 0;
    int currentNavBottomPx = 0;
    int currentImeBottomPx = 0;
    float currentImeLiftPx = 0f;
    boolean imeAnimating = false;

    boolean inAllAppsMode = false;
    boolean searchActive = false;
    boolean isResumed = false;
    boolean homeReorderMode = false;
    int homeDraggingRow = -1;
    float homeDragAnchorY = 0f;
    final List<String> homeSlots = new ArrayList<>();

    private long lastResumeUptime = 0L;
    private long lastMetricsSyncUptime = 0L;
    private long lastBackTime = 0L;
    private float savedFontScale;
    private int savedDensityDpi;
    private int savedUiNightMode;
    private boolean lastResolvedLightState;
    private String lastWallpaperColorSig = "";
    private boolean dateReceiverRegistered = false;
    private Runnable pendingAuthTask;
    private Object backCallbackObj;
    private Object wallpaperColorsListenerObj;

    private final BroadcastReceiver dateChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent != null ? intent.getAction() : "";
            uiHandler.post(() -> {
                if (Intent.ACTION_TIME_TICK.equals(action)) {
                    if (niagaraHeaderView != null) niagaraHeaderView.tickAnalogClock();
                } else {
                    mediaAgendaCtrl.refreshHeroStatusWidgets();
                    mediaAgendaCtrl.refreshCalendarAgenda();
                }
            });
        }
    };

    private final Runnable debouncedReloadAppsTask = () -> {
        if (appRepo != null) appRepo.loadInstalledAppsAsync();
    };

    private final LauncherApps.Callback pkgChangeCallback = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { scheduleAppReload(500L); }
        @Override public void onPackageAdded(String p, UserHandle u) { scheduleAppReload(500L); }
        @Override public void onPackageChanged(String p, UserHandle u) { scheduleAppReload(500L); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { scheduleAppReload(500L); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { scheduleAppReload(500L); }

        @Override
        public void onShortcutsChanged(String packageName, List<ShortcutInfo> shortcuts, UserHandle user) {
            if (shortcuts == null || shortcuts.isEmpty()) return;
            for (ShortcutInfo s : shortcuts) {
                if (s != null && s.isPinned()) {
                    scheduleAppReload(1500L);
                    return;
                }
            }
        }
    };

    private void scheduleAppReload(long delayMs) {
        uiHandler.removeCallbacks(debouncedReloadAppsTask);
        uiHandler.postDelayed(debouncedReloadAppsTask, delayMs);
    }

    private final Runnable refreshNotificationsTask = () -> {
        if (!inAllAppsMode && !searchActive && prefs.getBoolean(K_SURFACE_UNREAD_HOME, true)) {
            List<String> nextSurfaced = streamAdapterCtrl.computeSurfacedUnreadKeys();
            if (!nextSurfaced.equals(streamAdapterCtrl.lastSurfacedKeys)) {
                rebuildStreamRows();
            } else if (streamAdapter != null) {
                streamAdapter.notifyDataSetChanged();
            }
        } else if (streamAdapter != null) {
            streamAdapter.notifyDataSetChanged();
        }
        mediaAgendaCtrl.refreshWeatherPill();
        mediaAgendaCtrl.refreshNotifSummaryPill();
        if (isResumed) mediaAgendaCtrl.bindActiveMediaSession();
    };

    private final Runnable resumeRefreshTask = () -> {
        if (!isResumed) return;
        long now = SystemClock.uptimeMillis();
        if (lastMetricsSyncUptime > 0L && (now - lastMetricsSyncUptime) < 15000L) return;
        Looper.myQueue().addIdleHandler(() -> {
            if (!isResumed) return false;
            lastMetricsSyncUptime = SystemClock.uptimeMillis();
            AppExecutors.execute(() -> {
                AuroraBackdropView.syncDayNightWallpaperIfNeeded(MainActivity.this, prefs);
                final LunarStatusEngine.DeviceMetrics dm = LunarStatusEngine.readMetrics(MainActivity.this);
                uiHandler.post(() -> {
                    if (!isResumed) return;
                    mediaAgendaCtrl.applyHeroStatusMetrics(dm);
                    if (WeatherSyncEngine.hasManualCity(MainActivity.this)
                            || WeatherSyncEngine.hasLocationPermission(MainActivity.this)) {
                        WeatherSyncEngine.fetchWeatherAsync(MainActivity.this, false,
                                s -> mediaAgendaCtrl.refreshWeatherPill());
                    }
                    mediaAgendaCtrl.refreshCalendarAgenda();
                    mediaAgendaCtrl.bindActiveMediaSession();
                });
            });
            return false;
        });
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREF_FILE, MODE_PRIVATE);
        launcherApps = (LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE);
        userManager = (UserManager) getSystemService(USER_SERVICE);
        widgetHelper = new WidgetHostHelper(this);
        IconPackManager.loadPack(this, prefs.getString(IconRenderer.K_ICON_PACK, ""));
        dpUnit = getResources().getDisplayMetrics().density;

        applyThemeAndWindowFlags();
        registerWallpaperColorsListener();

        iconRenderer = new IconRenderer(this);
        appRepo = new AppRepository(this);
        searchCtrl = new SearchController(this);
        streamAdapter = new HomeStreamAdapter(this);
        streamAdapterCtrl = streamAdapter;
        mediaAgendaCtrl = new MediaAgendaController(this);
        contextEngine = new ContextSuggestionEngine(this, prefs);

        syncCachedDisplayPrefs();
        appRepo.virtualSettingsApp = appRepo.createSettingsAppEntry();
        popupController = createPopupController();
        glancePopup = createGlancePopup();

        setContentView(buildNiagaraWorkspace());
        gestureRouter = new HomeGestureRouter(this);
        gestureRouter.setupCoinButtonCallbacks();
        gestureRouter.applyCoinButtonConfig();

        applyImmersiveStatusBar();
        mediaAgendaCtrl.refreshHeroStatusWidgets();
        refreshHomeWidgets();
        mediaAgendaCtrl.refreshNotifSummaryPill();
        mediaAgendaCtrl.refreshCalendarAgenda();

        appRepo.readDiskAppCache();
        appRepo.loadInstalledAppsAsync();
        launcherApps.registerCallback(pkgChangeCallback, uiHandler);
        registerDateChangeReceiver();

        NotificationHubService.uiCallback = () -> {
            uiHandler.removeCallbacks(refreshNotificationsTask);
            long sinceResume = SystemClock.uptimeMillis() - lastResumeUptime;
            long delay = (isResumed && sinceResume < 520L) ? (540L - sinceResume) : 200L;
            uiHandler.postDelayed(refreshNotificationsTask, delay);
        };

        if (prefs.getBoolean(K_KEEP_ALIVE, true)) {
            KeepAliveService.startServiceSafely(this);
        }
        registerAndroid13BackCallback();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (widgetHelper != null) widgetHelper.startListeningSafe();
        if (contextEngine != null) {
            boolean prevActive = contextEngine.isAudioContextActive();
            contextEngine.startListening(() -> {
                if (!inAllAppsMode && !searchActive) rebuildStreamRows();
            });
            if (contextEngine.isAudioContextActive() != prevActive
                    && !inAllAppsMode && !searchActive && streamAdapterCtrl != null) {
                rebuildStreamRows();
            }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (widgetHelper != null) widgetHelper.stopListeningSafe();
        if (contextEngine != null) contextEngine.stopListening();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        lastResumeUptime = SystemClock.uptimeMillis();

        int themeIdx = prefs.getInt(K_THEME_IDX, AuroraTheme.IDX_DEFAULT);
        AuroraTheme latestTheme = AuroraTheme.resolve(this, themeIdx);
        String latestWallSig = themeIdx == 7 ? readCurrentWallpaperColorSig() : "";
        if (latestTheme.isLight != lastResolvedLightState
                || (themeIdx == 7 && !latestWallSig.isEmpty() && !latestWallSig.equals(lastWallpaperColorSig))) {
            recreate();
            return;
        }
        if (backdropView != null) backdropView.setScreenVisible(true);

        NotificationHubService.refreshSnapshotAsync();
        uiHandler.removeCallbacks(refreshNotificationsTask);
        uiHandler.post(refreshNotificationsTask);

        uiHandler.removeCallbacks(resumeRefreshTask);
        uiHandler.postDelayed(resumeRefreshTask, 900L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isResumed = false;
        if (popupController != null) popupController.dismiss(false);
        if (glancePopup != null) glancePopup.dismiss(false);
        uiHandler.removeCallbacks(resumeRefreshTask);
        if (backdropView != null) backdropView.setScreenVisible(false);
        if (mediaAgendaCtrl != null) mediaAgendaCtrl.cancelProgressTicker();
        if (streamAdapterCtrl != null) uiHandler.removeCallbacks(streamAdapterCtrl.clearHighlightTask);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (dateReceiverRegistered) {
            try { unregisterReceiver(dateChangeReceiver); } catch (Throwable ignored) {}
            dateReceiverRegistered = false;
        }
        try { launcherApps.unregisterCallback(pkgChangeCallback); } catch (Throwable ignored) {}
        if (mediaAgendaCtrl != null) mediaAgendaCtrl.release();
        if (contextEngine != null) contextEngine.stopListening();
        unregisterWallpaperColorsListener();
        unregisterBackCallback();
        NotificationHubService.uiCallback = null;
        uiHandler.removeCallbacksAndMessages(null);
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) currentSheetDialog.dismiss();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (inAllAppsMode || searchActive || (popupController != null && popupController.isShowing())
                || (glancePopup != null && glancePopup.isShowing())
                || (currentSheetDialog != null && currentSheetDialog.isShowing())) {
            returnToHomeFavorites();
        } else {
            if (streamListView != null && streamListView.getFirstVisiblePosition() > 0 && streamAdapterCtrl != null) {
                streamAdapterCtrl.stopListFlingAndResetTop();
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int newNight = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean nightChanged = (newNight != savedUiNightMode);
        boolean scaleChanged = Math.abs(newConfig.fontScale - savedFontScale) > 0.001f
                || newConfig.densityDpi != savedDensityDpi;

        if (nightChanged || scaleChanged) {
            savedUiNightMode = newNight;
            AuroraBackdropView.syncDayNightWallpaperIfNeeded(this, prefs);
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (hasWindowFocusNow && (km == null || !km.isKeyguardLocked())) {
                recreate();
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        hasWindowFocusNow = hasFocus;
        if (hasFocus) {
            resetLockFlags();
            applyImmersiveStatusBar();
        }
    }

    // ---------- 系统壁纸色彩监听 (API 27+) ----------
    private String readCurrentWallpaperColorSig() {
        if (Build.VERSION.SDK_INT < 27) return "";
        try {
            WallpaperManager wm = WallpaperManager.getInstance(this);
            WallpaperColors wc = wm != null ? wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) : null;
            return AuroraTheme.getWallpaperColorSignature(wc);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void registerWallpaperColorsListener() {
        if (Build.VERSION.SDK_INT < 27) return;
        lastWallpaperColorSig = readCurrentWallpaperColorSig();
        if (wallpaperColorsListenerObj != null) return;
        try {
            final WallpaperManager wm = WallpaperManager.getInstance(this);
            if (wm == null) return;
            WallpaperManager.OnColorsChangedListener cb = (colors, which) -> {
                if ((which & WallpaperManager.FLAG_SYSTEM) == 0) return;
                String nextSig = AuroraTheme.getWallpaperColorSignature(colors);
                if (nextSig.isEmpty() || nextSig.equals(lastWallpaperColorSig)) return;
                lastWallpaperColorSig = nextSig;
                if (prefs != null && prefs.getInt(K_THEME_IDX, AuroraTheme.IDX_DEFAULT) == 7) {
                    if (iconRenderer != null) iconRenderer.shapedIconCache.evictAll();
                    recreate();
                }
            };
            wm.addOnColorsChangedListener(cb, uiHandler);
            wallpaperColorsListenerObj = cb;
        } catch (Throwable ignored) {}
    }

    private void unregisterWallpaperColorsListener() {
        if (Build.VERSION.SDK_INT < 27 || wallpaperColorsListenerObj == null) return;
        try {
            WallpaperManager wm = WallpaperManager.getInstance(this);
            if (wm != null) {
                wm.removeOnColorsChangedListener((WallpaperManager.OnColorsChangedListener) wallpaperColorsListenerObj);
            }
        } catch (Throwable ignored) {}
        wallpaperColorsListenerObj = null;
    }

    private void registerDateChangeReceiver() {
        if (dateReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_DATE_CHANGED);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            filter.addAction(Intent.ACTION_TIME_TICK);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(dateChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(dateChangeReceiver, filter);
            }
            dateReceiverRegistered = true;
        } catch (Throwable ignored) {}
    }

    void applyThemeAndWindowFlags() {
        int themeIdx = prefs.getInt(K_THEME_IDX, AuroraTheme.IDX_DEFAULT);
        theme = AuroraTheme.resolve(this, themeIdx);
        lastResolvedLightState = theme.isLight;
        savedFontScale = getResources().getConfiguration().fontScale;
        savedDensityDpi = getResources().getConfiguration().densityDpi;
        savedUiNightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;

        int fontIdx = Math.max(0, Math.min(FONT_FAMILIES.length - 1, prefs.getInt(K_FONT_IDX, 1)));
        typeface = Typeface.create(FONT_FAMILIES[fontIdx], Typeface.NORMAL);
        typefaceBold = Typeface.create(typeface, Typeface.BOLD);
        textScale = prefs.getFloat(K_TEXT_SCALE, 1.0f);

        int sysFlags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (theme.isLight) {
            sysFlags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(sysFlags);
        if (theme.useSystemWallpaper) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().setBackgroundDrawable(new ColorDrawable(theme.baseBg));
        }
        cachedFavCardNormal = theme.favRowSurface(dpUnit, false);
        cachedFavCardNotif = theme.favRowSurface(dpUnit, true);
        applyImmersiveStatusBar();
    }

    void applyImmersiveStatusBar() {
        try {
            boolean hideHomeBar = prefs != null && prefs.getBoolean(K_HIDE_STATUS_BAR, false)
                    && !inAllAppsMode && !searchActive;
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsetsController ctrl = getWindow().getInsetsController();
                if (ctrl != null) {
                    if (hideHomeBar) {
                        ctrl.hide(WindowInsets.Type.statusBars());
                        ctrl.setSystemBarsBehavior(
                                android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    } else {
                        ctrl.show(WindowInsets.Type.statusBars());
                    }
                }
            } else {
                int flags = getWindow().getDecorView().getSystemUiVisibility();
                if (hideHomeBar) {
                    flags |= View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
                } else {
                    flags &= ~(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
                }
                getWindow().getDecorView().setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) {}
    }

    void resetLockFlags() {
        uiHandler.post(() -> {
            try {
                KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
                if (km != null && km.isKeyguardLocked()) return;
                if (Build.VERSION.SDK_INT >= 27) {
                    setShowWhenLocked(false);
                    setTurnScreenOn(false);
                } else {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                            | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                            | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
                }
            } catch (Throwable ignored) {}
        });
    }

    void syncCachedDisplayPrefs() {
        if (iconRenderer != null) iconRenderer.syncCachedDisplayPrefs(prefs);
        if (streamAdapterCtrl != null) streamAdapterCtrl.syncCachedDisplayPrefs(prefs);
    }

    int dp(float v) { return Math.round(v * dpUnit); }
    float sp(float v) { return v * textScale; }

    TextView makeText(String s, float spSize, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTypeface(bold ? typefaceBold : typeface);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(spSize));
        return tv;
    }

    // ---------- Workspace Assembly & 120Hz WindowInsets ----------
    private View buildNiagaraWorkspace() {
        final FrameLayout root = new FrameLayout(this);
        workspaceRoot = root;

        backdropView = new AuroraBackdropView(this);
        backdropView.configure(theme, prefs.getInt(K_DIM_PCT, 0), prefs.getBoolean(K_FLOW_ANIM, true));
        root.addView(backdropView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        mainColumn.setClipChildren(false);
        mainColumn.setClipToPadding(false);
        workspaceMainColumn = mainColumn;

        niagaraHeaderView = new NiagaraHeaderView(
                this,
                theme,
                typeface,
                textScale,
                prefs.getInt(K_CLOCK_STYLE, NiagaraHeaderView.CLOCK_CLASSIC),
                prefs.getBoolean(K_USE_24H, true),
                resolveStatusBarMode(),
                new NiagaraHeaderView.Callbacks() {
                    @Override public void onClockClick() {
                        if (searchActive || inAllAppsMode) returnToHomeFavorites();
                        else startIntentSafely(new Intent(AlarmClock.ACTION_SHOW_ALARMS));
                    }
                    @Override public void onDateClick() {
                        if (searchActive || inAllAppsMode) returnToHomeFavorites();
                        else mediaAgendaCtrl.openCalendarGlancePopup();
                    }
                    @Override public void onWeatherClick() { mediaAgendaCtrl.handleWeatherBarClick(); }
                    @Override public void onDeviceStatusClick() { mediaAgendaCtrl.showDeviceStatusDialog(); }
                    @Override public void onAgendaClick() { mediaAgendaCtrl.openCalendarGlancePopup(); }
                    @Override public void onNoteClick() { mediaAgendaCtrl.promptEditStickyNote(); }
                    @Override public void onNotifSummaryClick() { mediaAgendaCtrl.openNotifSummaryGlancePopup(); }
                    @Override public void onMediaClick() { mediaAgendaCtrl.launchMediaPlayerApp(); }
                    @Override public void onMediaTransport(int which) { mediaAgendaCtrl.triggerMediaTransport(which); }
                    @Override public void onMediaDismiss() {
                        mediaAgendaCtrl.mediaUserDismissed = true;
                        if (niagaraHeaderView != null) {
                            niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
                            streamAdapterCtrl.applyOneHandedListPadding();
                        }
                    }
                    @Override public void onLongPress() { openControlCenterSheet(); }
                });
        mediaAgendaCtrl.refreshStickyNotePill();

        headerHolder = new FrameLayout(this);
        headerHolder.setClipChildren(false);
        headerHolder.addView(niagaraHeaderView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout searchBarCard = searchCtrl.buildSearchBarCard();

        streamListView = new ListView(this);
        streamListView.setDivider(null);
        streamListView.setVerticalScrollBarEnabled(false);
        streamListView.setVerticalFadingEdgeEnabled(true);
        streamListView.setFadingEdgeLength(dp(28));
        streamListView.setOverScrollMode(Build.VERSION.SDK_INT >= 31
                ? View.OVER_SCROLL_IF_CONTENT_SCROLLS : View.OVER_SCROLL_NEVER);
        streamListView.setSelector(android.R.color.transparent);
        streamListView.setClipToPadding(false);
        streamListView.setClipChildren(false);
        streamListView.setScrollingCacheEnabled(false);
        streamListView.setAnimationCacheEnabled(false);
        streamListView.addHeaderView(headerHolder, null, false);
        streamListView.setAdapter(streamAdapter);

        streamListView.setOnItemClickListener((parent, view, position, id) -> {
            int idx = position - streamListView.getHeaderViewsCount();
            if (idx < 0 || idx >= streamAdapter.streamRows.size()) return;
            StreamRow row = streamAdapter.streamRows.get(idx);
            if (row.type == StreamRow.TYPE_CALC_RESULT) {
                copyToClipboard(row.text);
            }
        });
        streamListView.setOnItemLongClickListener((parent, view, position, id) -> true);
        streamListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState != SCROLL_STATE_IDLE) {
                    hideSoftKeyboard();
                    if (streamAdapterCtrl.highlightedGroup != 0) {
                        uiHandler.removeCallbacks(streamAdapterCtrl.clearHighlightTask);
                        streamAdapterCtrl.highlightedGroup = 0;
                        streamAdapter.notifyDataSetChanged();
                    }
                }
            }
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (streamAdapterCtrl.waveCouplingActive) {
                    streamAdapterCtrl.applyWaveDisplacementToVisibleItems();
                }
            }
        });
        streamListView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot) || (r - l) != (or - ol)) {
                streamAdapterCtrl.applyOneHandedListPadding();
            }
        });
        mainColumn.addView(streamListView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(mainColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rightWaveBar = new NiagaraWaveView(this, WAVE_SYMBOLS);
        rightWaveBar.setAlignLeft(false);
        leftGhostWaveBar = new NiagaraWaveView(this, WAVE_SYMBOLS);
        leftGhostWaveBar.setAlignLeft(true);
        leftGhostWaveBar.setSilentAtRest(true);
        leftGhostWaveBar.setVisibility(View.VISIBLE);

        boolean idleDots = prefs.getBoolean(K_WAVE_IDLE_DOTS, true);
        boolean pullLaunch = prefs.getBoolean(K_PULL_LAUNCH, true);
        for (NiagaraWaveView wb : new NiagaraWaveView[]{rightWaveBar, leftGhostWaveBar}) {
            wb.bindStyle(theme, typeface);
            wb.setIdleDotsMode(idleDots);
            wb.setPullLaunchEnabled(pullLaunch);
        }

        NiagaraWaveView.Listener waveListener = new NiagaraWaveView.Listener() {
            @Override
            public void onWaveScrub(int index, char letter, float subFrac, float normX, float normY,
                                    float strength, boolean pullArmed) {
                streamAdapterCtrl.isWaveScrubbing = true;
                uiHandler.removeCallbacks(streamAdapterCtrl.clearHighlightTask);
                if (backdropView != null) backdropView.onWaveInteract(normX, normY, strength);
                streamAdapterCtrl.jumpToLetterApplications(index, letter, subFrac, normY);
            }

            @Override
            public void onWaveRelease(int index, char letter, boolean triggerPullLaunch) {
                streamAdapterCtrl.isWaveScrubbing = false;
                streamAdapterCtrl.lastWaveReleaseMs = SystemClock.uptimeMillis();
                if (backdropView != null) backdropView.onWaveInteract(0.85f, 0.5f, 0f);
                uiHandler.removeCallbacks(streamAdapterCtrl.clearHighlightTask);
                uiHandler.postDelayed(streamAdapterCtrl.clearHighlightTask, 900);

                if (triggerPullLaunch && prefs.getBoolean(K_PULL_LAUNCH, true)) {
                    AppEntry top = streamAdapterCtrl.letterTopApp.get(letter);
                    if (top != null) {
                        Toast.makeText(MainActivity.this, "直达：" + top.label, Toast.LENGTH_SHORT).show();
                        appRepo.launchApp(top);
                    }
                }
            }

            @Override
            public void onWaveBackSwipe() {
                streamAdapterCtrl.isWaveScrubbing = false;
                if (searchActive || inAllAppsMode) {
                    getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    returnToHomeFavorites();
                }
            }
        };
        rightWaveBar.setListener(waveListener);
        leftGhostWaveBar.setListener(waveListener);
        streamAdapterCtrl.setupWaveListCoupling();

        root.addView(rightWaveBar, new FrameLayout.LayoutParams(
                dp(210), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        root.addView(leftGhostWaveBar, new FrameLayout.LayoutParams(
                dp(210), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));

        FrameLayout.LayoutParams searchCardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        searchCardLp.leftMargin = dp(16);
        searchCardLp.rightMargin = dp(16);
        searchCardLp.bottomMargin = dp(12);
        root.addView(searchBarCard, searchCardLp);

        coinButton = new NiagaraCoinButton(this);
        coinButton.bindTheme(theme);
        final FrameLayout.LayoutParams coinLp = new FrameLayout.LayoutParams(
                dp(54), dp(54),
                Gravity.BOTTOM | (prefs.getBoolean(HomeGestureRouter.K_COIN_LEFT, false) ? Gravity.START : Gravity.END));
        root.addView(coinButton, coinLp);
        coinButton.bringToFront();

        homeReorderDonePill = makeText("✓ 完成首页排序", 13.5f, 0xFFFFFFFF, true);
        homeReorderDonePill.setBackground(theme.solidAccentButton(dpUnit, 22));
        homeReorderDonePill.setPadding(dp(22), dp(11), dp(22), dp(11));
        homeReorderDonePill.setElevation(dp(8));
        homeReorderDonePill.setVisibility(View.GONE);
        homeReorderDonePill.setOnClickListener(v -> gestureRouter.exitHomeReorderMode(true));
        FrameLayout.LayoutParams reorderDoneLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        reorderDoneLp.bottomMargin = dp(28);
        root.addView(homeReorderDonePill, reorderDoneLp);

        if (Build.VERSION.SDK_INT >= 30) {
            root.setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(
                    WindowInsetsAnimation.Callback.DISPATCH_MODE_STOP) {
                @Override
                public void onPrepare(WindowInsetsAnimation animation) {
                    if ((animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
                        imeAnimating = true;
                    }
                }

                @Override
                public WindowInsets onProgress(WindowInsets insets, List<WindowInsetsAnimation> runningAnimations) {
                    int imeBot = insets.getInsets(WindowInsets.Type.ime()).bottom;
                    int navBot = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                    currentNavBottomPx = navBot;
                    currentImeBottomPx = Math.max(navBot, imeBot);
                    currentImeLiftPx = Math.max(0f, currentImeBottomPx - currentNavBottomPx);
                    if (searchCtrl.searchBarCard != null && searchCtrl.searchBarCard.getVisibility() == View.VISIBLE) {
                        searchCtrl.searchBarCard.setTranslationY(
                                -currentImeLiftPx + (1f - searchCtrl.searchTransitionProgress) * dp(18));
                    }
                    if (searchActive && streamListView != null) {
                        int searchBotPad = currentImeBottomPx + dp(82);
                        if (streamListView.getPaddingBottom() != searchBotPad) {
                            streamListView.setPadding(
                                    streamListView.getPaddingLeft(),
                                    streamListView.getPaddingTop(),
                                    streamListView.getPaddingRight(),
                                    searchBotPad);
                        }
                    }
                    return insets;
                }

                @Override
                public void onEnd(WindowInsetsAnimation animation) {
                    if ((animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
                        imeAnimating = false;
                        searchCtrl.applySearchBarInsets();
                        streamAdapterCtrl.applyOneHandedListPadding();
                    }
                }
            });
        }

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset = insets.getSystemWindowInsetTop();
            int navBottom = insets.getSystemWindowInsetBottom();
            int imeBottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    topInset = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    navBottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                    imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom;
                } catch (Throwable ignored) {}
            } else {
                imeBottom = navBottom;
            }
            currentTopInsetPx = topInset;
            currentNavBottomPx = navBottom;
            currentImeBottomPx = Math.max(navBottom, imeBottom);
            if (!imeAnimating) {
                currentImeLiftPx = Math.max(0f, currentImeBottomPx - currentNavBottomPx);
            }

            mainColumn.setPadding(0, topInset, 0, 0);
            searchCtrl.applySearchBarInsets();
            streamAdapterCtrl.applyOneHandedListPadding();

            for (NiagaraWaveView wb : new NiagaraWaveView[]{leftGhostWaveBar, rightWaveBar}) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) wb.getLayoutParams();
                lp.topMargin = topInset + dp(inAllAppsMode ? 36 : 164);
                lp.bottomMargin = navBottom + dp(88);
                wb.setLayoutParams(lp);
            }
            boolean coinOnLeft = prefs.getBoolean(HomeGestureRouter.K_COIN_LEFT, false);
            coinLp.gravity = Gravity.BOTTOM | (coinOnLeft ? Gravity.START : Gravity.END);
            coinLp.bottomMargin = navBottom + dp(20);
            coinLp.leftMargin = coinOnLeft ? dp(22) : 0;
            coinLp.rightMargin = coinOnLeft ? 0 : dp(18);
            coinButton.setLayoutParams(coinLp);
            coinButton.bringToFront();
            if (searchCtrl.searchBarCard != null) searchCtrl.searchBarCard.bringToFront();
            return insets;
        });

        return root;
    }

    // ---------- Coordinator Bridges ----------
    void rebuildStreamRows() {
        if (streamAdapterCtrl != null) streamAdapterCtrl.rebuildStreamRows();
    }

    void updateFirstPageExtrasVisibility() {
        boolean homeOnly = !inAllAppsMode && !searchActive;
        if (niagaraHeaderView != null) {
            if (homeOnly) {
                niagaraHeaderView.setVisibility(View.VISIBLE);
                if (!searchCtrl.searchTransitionTargetOn) {
                    niagaraHeaderView.resetSearchFade();
                }
                mediaAgendaCtrl.refreshStickyNotePill();
                mediaAgendaCtrl.refreshCalendarAgenda();
                mediaAgendaCtrl.updateMediaCardUi();
                refreshHomeWidgets();
            } else if (inAllAppsMode && !searchActive) {
                niagaraHeaderView.setVisibility(View.GONE);
            }
        }
        searchCtrl.animateSearchTransition(searchActive);
        if (streamListView != null) {
            streamListView.setVisibility(View.VISIBLE);
            streamListView.setStackFromBottom(searchActive);
            streamAdapterCtrl.applyOneHandedListPadding();
        }
        searchCtrl.applySearchBarInsets();
        if (gestureRouter != null) gestureRouter.applyCoinButtonConfig();
        if (rightWaveBar != null) rightWaveBar.setBackSwipePreferred(inAllAppsMode || searchActive);
        if (leftGhostWaveBar != null) {
            leftGhostWaveBar.setBackSwipePreferred(inAllAppsMode || searchActive);
            leftGhostWaveBar.setVisibility(searchActive ? View.GONE : View.VISIBLE);
        }
    }

    void returnToHomeFavorites() {
        if (popupController != null) popupController.dismiss(false);
        if (glancePopup != null) glancePopup.dismiss(false);
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) currentSheetDialog.dismiss();
        if (streamAdapterCtrl != null) streamAdapterCtrl.cooldownWaveBars();
        boolean needRebuild = searchActive || inAllAppsMode;
        if (searchActive) {
            searchActive = false;
            searchCtrl.resetQueryImmediate();
        }
        hideSoftKeyboard();
        if (streamAdapterCtrl != null) {
            uiHandler.removeCallbacks(streamAdapterCtrl.clearHighlightTask);
            streamAdapterCtrl.highlightedGroup = 0;
            streamAdapterCtrl.lastWaveSubOffset = -1;
        }
        inAllAppsMode = false;
        if (streamAdapterCtrl != null) streamAdapterCtrl.updateWaveBarVerticalMargins(false);
        updateFirstPageExtrasVisibility();
        applyImmersiveStatusBar();
        if (needRebuild && streamAdapterCtrl != null) {
            rebuildStreamRows();
            streamAdapterCtrl.animateStreamListTransition(false);
        }
        if (streamAdapterCtrl != null) streamAdapterCtrl.stopListFlingAndResetTop();
    }

    void refreshHomeWidgets() {
        if (niagaraHeaderView == null || widgetHelper == null) return;
        LinearLayout widgetsBox = niagaraHeaderView.getWidgetsContainer();
        NiagaraWidgetStackView stackView = niagaraHeaderView.getWidgetStackView();
        if (inAllAppsMode || searchActive) {
            widgetsBox.setVisibility(View.GONE);
            if (stackView != null) stackView.setVisibility(View.GONE);
            return;
        }
        List<WidgetHostHelper.PinnedWidget> pinned = widgetHelper.getPinnedWidgets(prefs);
        if (pinned.isEmpty()) {
            if (stackView != null) stackView.setPages(null, 0);
            widgetsBox.setVisibility(View.GONE);
            if (streamAdapterCtrl != null) streamAdapterCtrl.applyOneHandedListPadding();
            return;
        }
        widgetsBox.setVisibility(View.VISIBLE);
        widgetHelper.populateWidgetStack(this, prefs, stackView, theme, dpUnit, (widget, info) -> {
            String label = String.valueOf(info.loadLabel(getPackageManager()));
            boolean frameless = prefs.getBoolean(WidgetHostHelper.K_WIDGET_FRAMELESS, true);
            String framelessItem = frameless ? "切换卡片边框（当前：无框透明）" : "切换为无框透明（当前：卡片框）";
            showSingleChoiceDialog("微件堆叠设置 · " + label,
                    new String[]{"紧凑高度 (96dp)", "标准高度 (136dp)", "宽展高度 (196dp)",
                            "前移一页（堆叠左移）", "后移一页（堆叠右移）", framelessItem, "移除此微件"},
                    1, w -> {
                        if (w == 0) widgetHelper.updateWidgetHeight(prefs, widget.id, 96);
                        else if (w == 1) widgetHelper.updateWidgetHeight(prefs, widget.id, 136);
                        else if (w == 2) widgetHelper.updateWidgetHeight(prefs, widget.id, 196);
                        else if (w == 3) widgetHelper.moveWidget(prefs, widget.id, -1);
                        else if (w == 4) widgetHelper.moveWidget(prefs, widget.id, 1);
                        else if (w == 5) prefs.edit().putBoolean(WidgetHostHelper.K_WIDGET_FRAMELESS, !frameless).apply();
                        else if (w == 6) widgetHelper.removeWidget(prefs, widget.id);
                        refreshHomeWidgets();
                    });
        });
        if (streamAdapterCtrl != null) streamAdapterCtrl.applyOneHandedListPadding();
    }

    // ---------- Popup & Glance Hosts ----------
    private GlanceDetailPopup createGlancePopup() {
        return new GlanceDetailPopup(new GlanceDetailPopup.Host() {
            @Override public Activity getActivity() { return MainActivity.this; }
            @Override public FrameLayout getWorkspaceRoot() { return workspaceRoot; }
            @Override public View[] getBlurTargets() { return new View[]{workspaceMainColumn, backdropView, coinButton}; }
            @Override public AuroraTheme getThemeObj() { return theme; }
            @Override public Typeface getTypeface() { return typeface; }
            @Override public float getDp() { return dpUnit; }
            @Override public float sp(float size) { return MainActivity.this.sp(size); }
            @Override public int getTopInsetPx() { return currentTopInsetPx; }
            @Override public int getNavBottomPx() { return currentNavBottomPx; }
            @Override public void onGlancePopupVisibilityChanged(boolean visible) {
                for (NiagaraWaveView wb : new NiagaraWaveView[]{rightWaveBar, leftGhostWaveBar}) {
                    if (wb == null) continue;
                    wb.animate().cancel();
                    wb.animate().alpha(visible ? 0f : 1f).setDuration(140).start();
                    wb.setEnabled(!visible);
                }
            }
            @Override public void openCityPicker() { mediaAgendaCtrl.showWeatherCityPickerDialog(); }
            @Override public void refreshWeatherNow(Runnable onDone) {
                WeatherSyncEngine.fetchWeatherAsync(MainActivity.this, true, s -> {
                    mediaAgendaCtrl.refreshWeatherPill();
                    if (onDone != null) onDone.run();
                });
            }
            @Override public void requestWeatherLocationPerm() {
                requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_WEATHER_LOC);
            }
            @Override public void openSystemWeather() { mediaAgendaCtrl.openSystemWeatherApp(); }
            @Override public void openCreateCalendarEvent() {
                Intent ins = new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI);
                ins.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startIntentSafely(ins);
            }
            @Override public void openSystemCalendar() { mediaAgendaCtrl.openSystemCalendarApp(); }
            @Override public void openCalendarEvent(GlanceDetailPopup.CalendarEventItem ev) {
                if (ev == null || ev.id < 0) {
                    mediaAgendaCtrl.openSystemCalendarApp();
                    return;
                }
                Intent i = new Intent(Intent.ACTION_VIEW,
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev.id))
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ev.startMs)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, ev.endMs);
                startIntentSafely(i);
            }
            @Override public void requestCalendarPerm() {
                requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_CAL_PERM);
            }
            @Override public boolean hasCalendarPermission() {
                return checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
            }
            @Override public void openAppByPackage(String pkg) {
                AppEntry a = appRepo.findAppByPackage(pkg);
                if (a != null) appRepo.launchApp(a);
                else {
                    Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (li != null) startIntentSafely(li);
                }
            }
            @Override public void onNotifSummaryChanged() { mediaAgendaCtrl.refreshNotifSummaryPill(); }
            @Override public void openNotifSummarySettings() { openControlCenterSheet(); }
        });
    }

    private PopupCardController createPopupController() {
        return new PopupCardController(new PopupCardController.Host() {
            @Override public Activity getActivity() { return MainActivity.this; }
            @Override public FrameLayout getWorkspaceRoot() { return workspaceRoot; }
            @Override public View[] getBlurTargets() { return new View[]{workspaceMainColumn, backdropView, coinButton}; }
            @Override public AuroraTheme getThemeObj() { return theme; }
            @Override public Typeface getTypeface() { return typeface; }
            @Override public float getDp() { return dpUnit; }
            @Override public float sp(float size) { return MainActivity.this.sp(size); }
            @Override public int getTopInsetPx() { return currentTopInsetPx; }
            @Override public int getNavBottomPx() { return currentNavBottomPx; }
            @Override public Drawable getAppIcon(AppEntry app) { return iconRenderer.getShapedIcon(app); }
            @Override public View findRowIconView(View rowView) { return streamAdapterCtrl.findRowIconView(rowView); }
            @Override public boolean isFavorite(AppEntry app) {
                return app != null && getStringList(AppRepository.K_FAVS).contains(app.idKey);
            }
            @Override public boolean isInlineNotifEnabled() { return prefs.getBoolean(K_INLINE_NOTIF, true); }
            @Override public boolean isVirtualSettingsApp(AppEntry app) { return app == appRepo.virtualSettingsApp; }
            @Override public List<ShortcutInfo> queryPopupShortcuts(AppEntry app) { return appRepo.queryPopupShortcuts(app); }
            @Override public Drawable loadShortcutIcon(ShortcutInfo sc) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && launcherApps != null && sc != null) {
                        return launcherApps.getShortcutIconDrawable(sc, getResources().getDisplayMetrics().densityDpi);
                    }
                } catch (Throwable ignored) {}
                return null;
            }
            @Override public void startPopupShortcut(ShortcutInfo sc, AppEntry app) { appRepo.startPopupShortcut(sc, app); }
            @Override public void launchApp(AppEntry app, View sourceView) { appRepo.launchApp(app, sourceView); }
            @Override public void launchAppOrNotification(AppEntry app, View sourceView) {
                appRepo.openAppOrNotificationTarget(app, sourceView, true);
            }
            @Override public void onPopupVisibilityChanged(boolean visible) {
                for (NiagaraWaveView wb : new NiagaraWaveView[]{rightWaveBar, leftGhostWaveBar}) {
                    if (wb == null) continue;
                    wb.animate().cancel();
                    wb.animate().alpha(visible ? 0f : 1f).setDuration(140).start();
                    wb.setEnabled(!visible);
                }
            }
            @Override public void toggleFavorite(AppEntry app) { appRepo.toggleFavoriteQuickly(app); }
            @Override public void openRenameApp(AppEntry app) { appRepo.promptRenameApp(app); }
            @Override public void openCustomAppIcon(AppEntry app) { iconRenderer.showCustomAppIconDialog(app); }
            @Override public void openAppDetails(AppEntry app) {
                if (app == null || app.component == null) return;
                try {
                    launcherApps.startAppDetailsActivity(app.component, app.user, null, null);
                } catch (Throwable ignored) {}
            }
            @Override public void hideApp(AppEntry app) {
                if (app == null) return;
                List<String> hid = getStringList(AppRepository.K_HIDDEN);
                if (!hid.contains(app.idKey)) hid.add(app.idKey);
                putStringList(AppRepository.K_HIDDEN, hid);
                List<String> favs = getStringList(AppRepository.K_FAVS);
                favs.remove(app.idKey);
                putStringList(AppRepository.K_FAVS, favs);
                JSONArray folders = appRepo.getFoldersArray();
                HomeSlotStore.ensureFolderIds(folders);
                List<String> slots = HomeSlotStore.loadSlots(prefs, favs, folders);
                if (HomeSlotStore.removeSlot(slots, HomeSlotStore.makeAppSlot(app.idKey))) {
                    HomeSlotStore.saveSlots(prefs, slots, true);
                }
                rebuildStreamRows();
                Toast.makeText(MainActivity.this, "已隐藏，可在控制中心恢复", Toast.LENGTH_SHORT).show();
            }
            @Override public void uninstallApp(AppEntry app) {
                if (app == null || app.component == null) return;
                Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.component.getPackageName()));
                if (app.user != null) i.putExtra(Intent.EXTRA_USER, app.user);
                startIntentSafely(i);
            }
            @Override public void openAddAppToFolder(AppEntry app) { appRepo.promptAddAppToFolder(app); }
            @Override public void openControlCenter() { openControlCenterSheet(); }
            @Override public void hideSoftKeyboard() { MainActivity.this.hideSoftKeyboard(); }
            @Override public List<AppEntry> getAppPopupChildren(AppEntry parent) { return appRepo.getAppPopupChildren(parent); }
            @Override public void openEditAppPopupChildren(AppEntry parent) { appRepo.promptEditAppPopupChildren(parent); }
            @Override public void removeAppPopupChild(AppEntry parent, AppEntry child) { appRepo.removeAppPopupChild(parent, child); }
            @Override public JSONObject getFolderJson(int folderIdx) { return appRepo.getFoldersArray().optJSONObject(folderIdx); }
            @Override public AppEntry findAppByKey(String idKey) { return appRepo.findAppByKey(idKey); }
            @Override public void openEditFolderApps(int folderIdx) { appRepo.promptSelectFolderApps(folderIdx); }
            @Override public void openRenameFolder(int folderIdx) { appRepo.promptRenameFolder(folderIdx); }
            @Override public void openReorderFolderApps(int folderIdx) { appRepo.promptReorderFolderApps(folderIdx); }
            @Override public boolean toggleFolderTapLaunchFirst(int folderIdx) {
                return appRepo.toggleFolderTapLaunchFirst(folderIdx);
            }
            @Override public void deleteFolder(int folderIdx) {
                JSONArray arr = appRepo.getFoldersArray();
                if (folderIdx >= 0 && folderIdx < arr.length()) {
                    JSONObject fo = arr.optJSONObject(folderIdx);
                    String fid = fo != null ? fo.optString("id", "") : "";
                    if (widgetHelper != null) {
                        if (!fid.isEmpty()) widgetHelper.removePopupWidget(prefs, "folder:" + fid);
                        widgetHelper.removePopupWidget(prefs, "folder_idx:" + folderIdx);
                    }
                    arr.remove(folderIdx);
                    if (!fid.isEmpty()) {
                        HomeSlotStore.ensureFolderIds(arr);
                        List<String> slots = HomeSlotStore.loadSlots(prefs, getStringList(AppRepository.K_FAVS), arr);
                        HomeSlotStore.removeSlot(slots, HomeSlotStore.makeFolderSlot(fid));
                        HomeSlotStore.saveSlots(prefs, slots, true);
                    }
                    appRepo.saveFoldersArray(arr);
                }
            }
            @Override public WidgetHostHelper.PinnedWidget getPopupWidget(String ownerKey) {
                return widgetHelper != null ? widgetHelper.getPopupWidget(prefs, ownerKey) : null;
            }
            @Override public View createPopupWidgetView(WidgetHostHelper.PinnedWidget pw, int widthPx, Runnable onLongPress) {
                if (widgetHelper == null || pw == null) return null;
                int widthDp = Math.max(160, Math.round(widthPx / Math.max(1f, dpUnit)));
                return widgetHelper.createWidgetView(MainActivity.this, pw, widthDp,
                        prefs.getBoolean(WidgetHostHelper.K_WIDGET_FRAMELESS, true), theme, dpUnit,
                        (w, info) -> { if (onLongPress != null) onLongPress.run(); });
            }
            @Override public void openBindPopupWidget(String ownerKey, String ownerLabel) {
                if (widgetHelper != null) widgetHelper.showWidgetPickerForPopup(MainActivity.this, ownerKey, ownerLabel);
            }
            @Override public void openManagePopupWidget(String ownerKey, String ownerLabel, WidgetHostHelper.PinnedWidget pw) {
                if (widgetHelper != null) {
                    widgetHelper.showManagePopupWidgetDialog(MainActivity.this, ownerKey, ownerLabel, pw);
                }
            }
            @Override public void openFolderIconPicker(int folderIdx) { appRepo.promptFolderIconPicker(folderIdx); }
            @Override public void enterHomeReorderMode() { gestureRouter.enterHomeReorderMode(); }
            @Override public void pinShortcutToHome(ShortcutInfo sc, AppEntry owner) {
                if (sc == null || owner == null) return;
                String token = HomeSlotStore.makeShortcutSlot(sc.getPackage(), sc.getId(), owner.userSerial);
                appRepo.pinnedShortcutMap.put(token, sc);
                JSONArray folders = appRepo.getFoldersArray();
                HomeSlotStore.ensureFolderIds(folders);
                List<String> slots = HomeSlotStore.loadSlots(prefs, getStringList(AppRepository.K_FAVS), folders);
                boolean added = HomeSlotStore.addSlotIfAbsent(slots, token);
                HomeSlotStore.saveSlots(prefs, slots, true);
                inAllAppsMode = false;
                updateFirstPageExtrasVisibility();
                rebuildStreamRows();
                Toast.makeText(MainActivity.this,
                        added ? "已固定「" + sc.getShortLabel() + "」到首页" : "「" + sc.getShortLabel() + "」已在首页",
                        Toast.LENGTH_SHORT).show();
            }
            @Override public void addShortcutToFolder(ShortcutInfo sc, AppEntry owner) {
                if (sc == null || owner == null) return;
                String token = HomeSlotStore.makeShortcutSlot(sc.getPackage(), sc.getId(), owner.userSerial);
                appRepo.pinnedShortcutMap.put(token, sc);
                appRepo.addShortcutTokenToFolder(token);
            }
            @Override public void removeShortcutFromHome(String scToken) {
                JSONArray folders = appRepo.getFoldersArray();
                HomeSlotStore.ensureFolderIds(folders);
                List<String> slots = HomeSlotStore.loadSlots(prefs, getStringList(AppRepository.K_FAVS), folders);
                if (HomeSlotStore.removeSlot(slots, scToken)) {
                    HomeSlotStore.saveSlots(prefs, slots, true);
                    rebuildStreamRows();
                    Toast.makeText(MainActivity.this, "已从首页移除快捷方式", Toast.LENGTH_SHORT).show();
                }
            }
            @Override public void addShortcutTokenToFolder(String scToken) { appRepo.addShortcutTokenToFolder(scToken); }
            @Override public ShortcutInfo resolveShortcutToken(String scToken) { return appRepo.resolvePinnedShortcut(scToken); }
            @Override public AppEntry resolveShortcutOwner(String scToken) { return appRepo.resolveShortcutOwner(scToken); }
            @Override public void startShortcutToken(String scToken) { appRepo.startShortcutToken(scToken); }
        });
    }

    // ---------- Control Center ----------
    private int resolveStatusBarMode() {
        if (prefs.contains(K_STATUS_BAR_MODE)) {
            return Math.max(HeroStatusBarView.MODE_SMART,
                    Math.min(HeroStatusBarView.MODE_FULL, prefs.getInt(K_STATUS_BAR_MODE, HeroStatusBarView.MODE_SMART)));
        }
        int migrated = HeroStatusBarView.MODE_SMART;
        if (prefs.getBoolean("status_bar_full_v1", false)) migrated = HeroStatusBarView.MODE_FULL;
        else if (!prefs.getBoolean("smart_battery_only_v1", true)) migrated = HeroStatusBarView.MODE_ALWAYS_BATTERY;
        prefs.edit().putInt(K_STATUS_BAR_MODE, migrated).apply();
        return migrated;
    }

    private void applyWallpaperAndThemePreset(final int styleIdx) {
        prefs.edit().putInt(K_THEME_IDX, styleIdx).apply();
        Toast.makeText(this, "已切换为「" + AuroraTheme.SHORT_PALETTE_NAMES[styleIdx] + "」并同步昼夜壁纸",
                Toast.LENGTH_SHORT).show();
        AppExecutors.getInstance().computation().execute(() -> {
            try {
                Bitmap bmp = AuroraBackdropView.renderAuroraWallpaper(this, styleIdx);
                AuroraBackdropView.saveAndApplySystemWallpaper(this, bmp);
                prefs.edit().putInt(K_WALL_STYLE_IDX, styleIdx).apply();
            } catch (Throwable ignored) {}
        });
        recreate();
    }

    void openControlCenterSheet() {
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) {
            currentSheetDialog.dismiss();
        }
        currentSheetDialog = SettingsSheetController.show(new SettingsSheetController.Host() {
            @Override public Context getContext() { return MainActivity.this; }
            @Override public SharedPreferences getPrefs() { return prefs; }
            @Override public AuroraTheme getThemeObj() { return theme; }
            @Override public Typeface getTypeface() { return typeface; }
            @Override public float getDp() { return dpUnit; }
            @Override public float sp(float size) { return MainActivity.this.sp(size); }
            @Override public int getFavoritesCount() { return getStringList(AppRepository.K_FAVS).size(); }
            @Override public int getHiddenCount() { return getStringList(AppRepository.K_HIDDEN).size(); }
            @Override public String getCurrentIconShapeName() {
                int idx = Math.max(0, Math.min(IconRenderer.ICON_SHAPES.length - 1,
                        prefs.getInt(IconRenderer.K_ICON_SHAPE, 0)));
                return IconRenderer.ICON_SHAPES[idx].split(" · ")[0];
            }
            @Override public String getCurrentIconPackName() {
                String pkg = prefs.getString(IconRenderer.K_ICON_PACK, "");
                if (pkg == null || pkg.isEmpty()) return "系统默认";
                for (IconPackManager.PackInfo p : IconPackManager.discoverIconPacks(MainActivity.this)) {
                    if (pkg.equals(p.packageName)) return p.label;
                }
                return pkg;
            }
            @Override public String getCurrentFontName() {
                int idx = Math.max(0, Math.min(FONT_NAMES.length - 1, prefs.getInt(K_FONT_IDX, 1)));
                return FONT_NAMES[idx];
            }
            @Override public String getCurrentDensityName() {
                int idx = Math.max(0, Math.min(DENSITY_NAMES.length - 1, prefs.getInt(K_ROW_DENSITY, 1)));
                return DENSITY_NAMES[idx];
            }
            @Override public String getCurrentCoinActionName() {
                return gestureRouter.formatCoinActionName(
                        prefs.getInt(HomeGestureRouter.K_COIN_TAP_ACTION, HomeGestureRouter.COIN_ACT_SEARCH),
                        prefs.getString(HomeGestureRouter.K_COIN_TAP_TARGET, ""), false);
            }
            @Override public String getCurrentCoinUpActionName() {
                return gestureRouter.formatCoinActionName(
                        prefs.getInt(HomeGestureRouter.K_COIN_UP_ACTION, -1),
                        prefs.getString(HomeGestureRouter.K_COIN_UP_TARGET, ""), true);
            }
            @Override public String getCurrentClockStyleName() {
                int idx = Math.max(0, Math.min(NiagaraHeaderView.CLOCK_STYLE_NAMES.length - 1,
                        prefs.getInt(K_CLOCK_STYLE, NiagaraHeaderView.CLOCK_CLASSIC)));
                return NiagaraHeaderView.CLOCK_STYLE_NAMES[idx].split(" · ")[0];
            }
            @Override public String getCurrentSearchEngineName() { return searchCtrl.getCurrentSearchEngineName(); }
            @Override public int getPinnedWidgetCount() {
                return widgetHelper != null ? widgetHelper.getPinnedWidgets(prefs).size() : 0;
            }
            @Override public void showDeviceStatus() { mediaAgendaCtrl.showDeviceStatusDialog(); }
            @Override public void showPickFavorites() { appRepo.showPickFavoritesDialog(); }
            @Override public void showReorderFavorites() { appRepo.showReorderFavoritesDialog(); }
            @Override public void startHomeInPlaceReorder() { gestureRouter.enterHomeReorderMode(); }
            @Override public void applyThemePreset(int styleIdx) { applyWallpaperAndThemePreset(styleIdx); }
            @Override public void pickGalleryWallpaper() {
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(pick, REQ_PICK_WALL); }
                catch (Throwable t) { Toast.makeText(MainActivity.this, "无法打开相册", Toast.LENGTH_SHORT).show(); }
            }
            @Override public void onDimPercentChanged(int pct) {
                prefs.edit().putInt(K_DIM_PCT, pct).apply();
                if (backdropView != null) backdropView.updateDimPercent(pct);
            }
            @Override public void onSyncLockWallpaperChanged(boolean syncLock) {
                prefs.edit().putBoolean("sync_lock_wallpaper_v1", syncLock).apply();
                if (syncLock) {
                    int curTheme = prefs.getInt(K_THEME_IDX, AuroraTheme.IDX_DEFAULT);
                    if (curTheme >= 0 && curTheme <= 5) {
                        applyWallpaperAndThemePreset(curTheme);
                    } else {
                        Toast.makeText(MainActivity.this,
                                "已开启同步锁屏壁纸，切换主题或壁纸时将同步至锁屏", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    Toast.makeText(MainActivity.this, "已关闭同步锁屏壁纸，当前锁屏将被保留", Toast.LENGTH_SHORT).show();
                }
            }
            @Override public void onFlowAnimChanged(boolean on) {
                prefs.edit().putBoolean(K_FLOW_ANIM, on).apply();
                if (backdropView != null) backdropView.updateAnimateFlow(on);
            }
            @Override public void showIconShapePicker() {
                final int curShape = prefs.getInt(IconRenderer.K_ICON_SHAPE, 0);
                showSingleChoiceDialog("选择图标造型", IconRenderer.ICON_SHAPES, curShape, idx -> {
                    prefs.edit().putInt(IconRenderer.K_ICON_SHAPE, idx).apply();
                    syncCachedDisplayPrefs();
                    iconRenderer.folderIconCache.clear();
                    iconRenderer.shapedIconCache.evictAll();
                    appRepo.loadInstalledAppsAsync();
                });
            }
            @Override public void showIconPackPicker() { iconRenderer.showIconPackPickerDialog(); }
            @Override public void onShowIconsChanged(boolean on) {
                prefs.edit().putBoolean(IconRenderer.K_SHOW_ICONS, on).apply();
                syncCachedDisplayPrefs();
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
            }
            @Override public void onIconSizeScaleChanged(float scale) {
                prefs.edit().putFloat(IconRenderer.K_ICON_SIZE_SCALE, scale).apply();
                syncCachedDisplayPrefs();
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
                streamAdapterCtrl.applyOneHandedListPadding();
            }
            @Override public void onOneHandGravityChanged(boolean on) {
                prefs.edit().putBoolean(K_ONE_HAND_GRAVITY, on).apply();
                streamAdapterCtrl.applyOneHandedListPadding();
            }
            @Override public void onSurfaceUnreadHomeChanged(boolean on) {
                prefs.edit().putBoolean(K_SURFACE_UNREAD_HOME, on).apply();
                rebuildStreamRows();
            }
            @Override public void onContextSuggestionsChanged(boolean on) {
                prefs.edit().putBoolean(ContextSuggestionEngine.K_CONTEXT_SUGGESTIONS, on).apply();
                rebuildStreamRows();
            }
            @Override public void onShowMediaChanged(boolean on) {
                prefs.edit().putBoolean(K_SHOW_MEDIA, on).apply();
                mediaAgendaCtrl.bindActiveMediaSession();
            }
            @Override public void onShowAgendaChanged(boolean on) {
                prefs.edit().putBoolean(K_SHOW_AGENDA, on).apply();
                if (on && checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_CAL_PERM);
                } else {
                    mediaAgendaCtrl.refreshCalendarAgenda();
                }
            }
            @Override public void openWidgetManager() {
                if (widgetHelper != null) {
                    widgetHelper.showWidgetManagerDialog(MainActivity.this,
                            (title, cb) -> gestureRouter.pickSingleAppForBinding(title, cb));
                }
            }
            @Override public void onWidgetFramelessChanged(boolean frameless) {
                prefs.edit().putBoolean(WidgetHostHelper.K_WIDGET_FRAMELESS, frameless).apply();
                refreshHomeWidgets();
            }
            @Override public void showCoinActionPicker() { gestureRouter.showCoinActionPickerDialog(); }
            @Override public void showCoinUpActionPicker() { gestureRouter.showCoinUpActionPickerDialog(); }
            @Override public void showFontPicker() {
                final int curFont = prefs.getInt(K_FONT_IDX, 1);
                showSingleChoiceDialog("选择字体风格", FONT_NAMES, curFont, idx -> {
                    prefs.edit().putInt(K_FONT_IDX, idx).apply();
                    recreate();
                });
            }
            @Override public void onTextScaleChanged(float scale) {
                textScale = scale;
                prefs.edit().putFloat(K_TEXT_SCALE, scale).apply();
                if (niagaraHeaderView != null) niagaraHeaderView.applyTextScale(scale);
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
                streamAdapterCtrl.applyOneHandedListPadding();
            }
            @Override public void onUse24HChanged(boolean use24h) {
                prefs.edit().putBoolean(K_USE_24H, use24h).apply();
                if (niagaraHeaderView != null) niagaraHeaderView.setUse24Hour(use24h);
            }
            @Override public void showClockStylePicker() {
                int cur = Math.max(0, Math.min(NiagaraHeaderView.CLOCK_STYLE_NAMES.length - 1,
                        prefs.getInt(K_CLOCK_STYLE, NiagaraHeaderView.CLOCK_CLASSIC)));
                showSingleChoiceDialog("时钟排版风格", NiagaraHeaderView.CLOCK_STYLE_NAMES, cur, idx -> {
                    prefs.edit().putInt(K_CLOCK_STYLE, idx).apply();
                    if (niagaraHeaderView != null) niagaraHeaderView.applyClockStyle(idx);
                    streamAdapterCtrl.applyOneHandedListPadding();
                    Toast.makeText(MainActivity.this,
                            "已切换为：" + NiagaraHeaderView.CLOCK_STYLE_NAMES[idx], Toast.LENGTH_SHORT).show();
                });
            }
            @Override public String getCurrentStatusBarModeName() {
                return HeroStatusBarView.STATUS_MODE_NAMES[resolveStatusBarMode()].split("（")[0];
            }
            @Override public void showStatusBarModePicker() {
                int cur = resolveStatusBarMode();
                showSingleChoiceDialog("顶部状态栏信息", HeroStatusBarView.STATUS_MODE_NAMES, cur, idx -> {
                    prefs.edit().putInt(K_STATUS_BAR_MODE, idx).apply();
                    if (niagaraHeaderView != null) niagaraHeaderView.setStatusBarMode(idx);
                    Toast.makeText(MainActivity.this,
                            "已设为：" + HeroStatusBarView.STATUS_MODE_NAMES[idx], Toast.LENGTH_SHORT).show();
                });
            }
            @Override public void onFavCardsChanged(boolean on) {
                prefs.edit().putBoolean(K_FAV_CARDS, on).apply();
                syncCachedDisplayPrefs();
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
            }
            @Override public void showDensityPicker() {
                final int curDensity = prefs.getInt(K_ROW_DENSITY, 1);
                showSingleChoiceDialog("列表疏密程度", DENSITY_NAMES, curDensity, idx -> {
                    prefs.edit().putInt(K_ROW_DENSITY, idx).apply();
                    syncCachedDisplayPrefs();
                    if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
                    streamAdapterCtrl.applyOneHandedListPadding();
                });
            }
            @Override public void onPullDownSearchChanged(boolean on) {
                prefs.edit().putBoolean(K_PULL_DOWN_SEARCH, on).apply();
            }
            @Override public void onSearchAutoLaunchChanged(boolean on) {
                prefs.edit().putBoolean(SearchController.K_SEARCH_AUTO_LAUNCH, on).apply();
            }
            @Override public void onWaveIdleDotsChanged(boolean dots) {
                prefs.edit().putBoolean(K_WAVE_IDLE_DOTS, dots).apply();
                if (rightWaveBar != null) rightWaveBar.setIdleDotsMode(dots);
                if (leftGhostWaveBar != null) leftGhostWaveBar.setIdleDotsMode(dots);
            }
            @Override public void onWaveAdaptiveAlphaChanged(boolean adaptive) {
                prefs.edit().putBoolean(K_WAVE_ADAPTIVE_ALPHA, adaptive).apply();
                streamAdapterCtrl.syncWaveBarSymbolsAndData(new HashSet<>(getStringList(AppRepository.K_HIDDEN)));
            }
            @Override public void showSearchEnginePicker() { searchCtrl.showSearchEnginePickerDialog(); }
            @Override public void onCoinLeftChanged(boolean left) {
                prefs.edit().putBoolean(HomeGestureRouter.K_COIN_LEFT, left).apply();
                if (coinButton != null) {
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) coinButton.getLayoutParams();
                    lp.gravity = Gravity.BOTTOM | (left ? Gravity.START : Gravity.END);
                    lp.leftMargin = left ? dp(22) : 0;
                    lp.rightMargin = left ? 0 : dp(18);
                    coinButton.setLayoutParams(lp);
                }
            }
            @Override public void onPullLaunchChanged(boolean on) {
                prefs.edit().putBoolean(K_PULL_LAUNCH, on).apply();
                if (rightWaveBar != null) rightWaveBar.setPullLaunchEnabled(on);
                if (leftGhostWaveBar != null) leftGhostWaveBar.setPullLaunchEnabled(on);
            }
            @Override public void onDoubleTapLockChanged(boolean on) { prefs.edit().putBoolean(K_DOUBLE_TAP_LOCK, on).apply(); }
            @Override public void onInlineNotifChanged(boolean on) {
                prefs.edit().putBoolean(K_INLINE_NOTIF, on).apply();
                syncCachedDisplayPrefs();
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
            }
            @Override public void onKeepAliveChanged(boolean on) {
                prefs.edit().putBoolean(K_KEEP_ALIVE, on).apply();
                if (on) KeepAliveService.startServiceSafely(MainActivity.this);
                else KeepAliveService.stopServiceSafely(MainActivity.this);
            }
            @Override public void onBiometricHideChanged(boolean on) { prefs.edit().putBoolean(K_BIOMETRIC_HIDE, on).apply(); }
            @Override public void openStickyNoteEditor() { mediaAgendaCtrl.promptEditStickyNote(); }
            @Override public void openCreateFolder() { appRepo.promptCreateFolder(null); }
            @Override public void openWebShortcutsManager() { appRepo.showWebShortcutsDialog(); }
            @Override public void openHiddenApps() { authenticateThen(() -> appRepo.showHiddenAppsDialog()); }
            @Override public void exportBackup() {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, "niagara-local-backup.json");
                try { startActivityForResult(i, REQ_EXPORT_JSON); }
                catch (Throwable t) { Toast.makeText(MainActivity.this, "无法打开文件保存界面", Toast.LENGTH_SHORT).show(); }
            }
            @Override public void importBackup() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*");
                try { startActivityForResult(i, REQ_IMPORT_JSON); }
                catch (Throwable t) { Toast.makeText(MainActivity.this, "无法打开文件选择界面", Toast.LENGTH_SHORT).show(); }
            }
            @Override public void openHomeSettings() { startIntentSafely(new Intent(Settings.ACTION_HOME_SETTINGS)); }
            @Override public void openBatteryOptimizationSettings() {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName()));
                if (!startIntentSafely(i)) {
                    startIntentSafely(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }
            @Override public void openAppDetailsSettings() {
                startIntentSafely(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            }
            @Override public void openAccessibilitySettings() {
                String cn = new ComponentName(MainActivity.this, GestureLockService.class).flattenToString();
                Intent i = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                        .putExtra(Intent.EXTRA_COMPONENT_NAME, cn);
                if (!startIntentSafely(i)) startIntentSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
            @Override public void openNotificationListenerSettings() {
                startIntentSafely(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            }
            @Override public void onHideStatusBarChanged(boolean hide) {
                prefs.edit().putBoolean(K_HIDE_STATUS_BAR, hide).apply();
                applyImmersiveStatusBar();
            }
            @Override public String getWeatherCitySummary() {
                String c = WeatherSyncEngine.getManualCityName(MainActivity.this);
                return c.isEmpty() ? "自动定位" : c;
            }
            @Override public void openWeatherCityPicker() { mediaAgendaCtrl.showWeatherCityPickerDialog(); }
            @Override public void onNotifSummaryChanged(boolean enabled) {
                prefs.edit().putBoolean(NotificationSummaryManager.K_SUMMARY_ENABLED, enabled).apply();
                mediaAgendaCtrl.refreshNotifSummaryPill();
                if (enabled) Toast.makeText(MainActivity.this, "已开启通知摘要批量收纳", Toast.LENGTH_SHORT).show();
            }
            @Override public void openNotifPrivacyAppsPicker() { mediaAgendaCtrl.showNotifPrivacyAppsPickerDialog(); }
            @Override public void openNotifSummaryHoursPicker() { mediaAgendaCtrl.showNotifSummaryHoursPickerDialog(); }
            @Override public void onUsageBreakerChanged(boolean enabled) {
                prefs.edit().putBoolean(GestureLockService.K_USAGE_BREAKER_ENABLED, enabled).apply();
                if (enabled) {
                    if (Build.VERSION.SDK_INT >= 33
                            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM);
                    }
                    if (!GestureLockService.isRunning()) {
                        Toast.makeText(MainActivity.this,
                                "提示：请确认无障碍服务已开启，以便防沉迷计时生效", Toast.LENGTH_LONG).show();
                    }
                }
            }
            @Override public String getUsageBreakerSummary() {
                int mins = prefs.getInt(GestureLockService.K_USAGE_BREAKER_MINUTES, 20);
                String raw = prefs.getString(GestureLockService.K_USAGE_BREAKER_PKGS, "");
                int cnt = 0;
                if (!raw.isEmpty()) {
                    for (String p : raw.split("\\|")) if (!p.isEmpty()) cnt++;
                }
                return mins + "分钟 · " + (cnt == 0 ? "全部应用" : (cnt + " 个应用"));
            }
            @Override public void openUsageBreakerConfig() { mediaAgendaCtrl.showUsageBreakerConfigDialog(); }
        });
    }

    // ---------- Shared Sheet / UI Utilities ----------
    Dialog showBottomSheetDialog(View contentView) {
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) {
            currentSheetDialog.dismiss();
        }
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);

        View handle = new View(this);
        GradientDrawable hg = new GradientDrawable();
        hg.setColor(theme.textSecondary);
        hg.setCornerRadius(dp(2.5f));
        handle.setBackground(hg);
        handle.setAlpha(0.55f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(40), dp(4.5f));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(12);
        container.addView(handle, hlp);
        container.addView(contentView);
        container.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(container);

        scroll.setBackground(theme.sheetPanelBackground(dpUnit));
        scroll.setAlpha(0f);
        scroll.setTranslationY(dp(24));
        scroll.animate().alpha(1f).translationY(0f).setDuration(200L)
                .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .start();

        dlg.setContentView(scroll);
        Window w = dlg.getWindow();
        if (w != null) {
            int sw = getResources().getDisplayMetrics().widthPixels;
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.82f);
            scroll.measure(View.MeasureSpec.makeMeasureSpec(sw, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int winH = scroll.getMeasuredHeight() > maxH ? maxH : ViewGroup.LayoutParams.WRAP_CONTENT;
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, winH);
            w.setDimAmount(0.42f);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dlg.show();
        currentSheetDialog = dlg;
        return dlg;
    }

    TextView makeSheetButton(String label, final Runnable onClick) {
        TextView btn = makeText(label, 12.8f, theme.textPrimary, false);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(theme.sheetTileCard(dpUnit, 15));
        btn.setPadding(dp(10), dp(11.5f), dp(10), dp(11.5f));
        btn.setMaxLines(2);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            onClick.run();
        });
        return btn;
    }

    void addGridButtons(LinearLayout parent, List<TextView> buttons, int cols) {
        LinearLayout row = null;
        for (int i = 0; i < buttons.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = dp(8);
                parent.addView(row, rlp);
            }
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i % cols != cols - 1) blp.rightMargin = dp(8);
            row.addView(buttons.get(i), blp);
        }
        if (row != null && buttons.size() % cols != 0) {
            for (int i = buttons.size() % cols; i < cols; i++) {
                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, 1, 1f);
                if (i != cols - 1) elp.rightMargin = dp(8);
                row.addView(new View(this), elp);
            }
        }
    }

    void addSheetSectionHeader(LinearLayout parent, String title) {
        TextView tv = makeText(title, 12.5f, theme.accent, true);
        tv.setPadding(dp(4), dp(16), 0, dp(2));
        parent.addView(tv);
    }

    void styleGlassEditText(EditText input, String hint) {
        input.setHint(hint);
        input.setTextColor(theme.textPrimary);
        input.setHintTextColor((theme.textSecondary & 0x00FFFFFF) | 0x80000000);
        input.setTypeface(typeface);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(15f));
        input.setBackground(theme.sheetTileCard(dpUnit, 14));
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
    }

    void showSingleChoiceDialog(String title, String[] items, int selected, final IntSelectCallback cb) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText(title, 17.5f, theme.textPrimary, true));
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean sel = (i == selected);
            TextView rowBtn = makeText((sel ? "✓  " : "    ") + items[i], 14.2f,
                    sel ? theme.accent : theme.textPrimary, sel);
            rowBtn.setBackground(sel ? theme.accentGlowPill(dpUnit, 14) : theme.sheetTileCard(dpUnit, 14));
            rowBtn.setPadding(dp(14), dp(12), dp(14), dp(12));
            rowBtn.setOnClickListener(v -> {
                dismiss.run();
                cb.onSelect(idx);
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(7);
            box.addView(rowBtn, rlp);
        }
        holder[0] = showBottomSheetDialog(box);
    }

    AppPickerSheet.Host appPickerHost() {
        return new AppPickerSheet.Host() {
            @Override public Context getContext() { return MainActivity.this; }
            @Override public AuroraTheme getThemeObj() { return theme; }
            @Override public Typeface getTypeface() { return typeface; }
            @Override public float getDp() { return dpUnit; }
            @Override public float sp(float size) { return MainActivity.this.sp(size); }
        };
    }

    // ---------- Auth / Backup / Permissions / Back & Input ----------
    private void authenticateThen(final Runnable task) {
        if (!prefs.getBoolean(K_BIOMETRIC_HIDE, false)) {
            task.run();
            return;
        }
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km == null || !km.isDeviceSecure()) {
            task.run();
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt bp = new BiometricPrompt.Builder(this)
                    .setTitle("验证机主身份")
                    .setSubtitle("查看与管理已隐藏的应用")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                            | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    .build();
            bp.authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    task.run();
                }
            });
        } else {
            Intent i = km.createConfirmDeviceCredentialIntent("验证身份", "查看已隐藏的应用");
            if (i == null) {
                task.run();
                return;
            }
            pendingAuthTask = task;
            startActivityForResult(i, REQ_CRED_UNLOCK);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (widgetHelper != null && widgetHelper.handleActivityResult(
                this, prefs, requestCode, resultCode, data, this::refreshHomeWidgets)) {
            return;
        }
        if (requestCode == REQ_CRED_UNLOCK) {
            if (resultCode == RESULT_OK && pendingAuthTask != null) pendingAuthTask.run();
            pendingAuthTask = null;
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();

        if (requestCode == REQ_PICK_WALL) {
            Toast.makeText(this, "正在应用壁纸…", Toast.LENGTH_SHORT).show();
            AppExecutors.getInstance().diskIO().execute(() -> {
                try {
                    Bitmap bmp = AuroraBackdropView.decodeDownsampledBitmap(this, uri);
                    if (bmp != null) {
                        AuroraBackdropView.saveAndApplySystemWallpaper(this, bmp);
                        prefs.edit()
                                .putInt(K_THEME_IDX, 7)
                                .putInt(K_WALL_STYLE_IDX, -1)
                                .apply();
                        uiHandler.post(this::recreate);
                    }
                } catch (Throwable e) {
                    uiHandler.post(() -> Toast.makeText(this, "壁纸设置失败", Toast.LENGTH_SHORT).show());
                }
            });
            return;
        }

        try {
            if (requestCode == REQ_EXPORT_JSON) {
                JSONObject root = new JSONObject();
                root.put("launcher", "NiagaraLocal");
                root.put("version", 300);
                JSONObject pObj = new JSONObject();
                for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                    Object v = entry.getValue();
                    JSONObject node = new JSONObject();
                    node.put("t", v instanceof Boolean ? "b" : v instanceof Integer ? "i"
                            : v instanceof Float ? "f" : v instanceof Long ? "l" : "s");
                    node.put("v", v instanceof Float ? (double) (Float) v : v);
                    pObj.put(entry.getKey(), node);
                }
                root.put("prefs", pObj);
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(root.toString(2).getBytes("UTF-8"));
                }
                Toast.makeText(this, "备份已导出到本地文件", Toast.LENGTH_SHORT).show();
            } else if (requestCode == REQ_IMPORT_JSON) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                }
                JSONObject root = new JSONObject(bo.toString("UTF-8"));
                JSONObject pObj = root.getJSONObject("prefs");
                SharedPreferences.Editor ed = prefs.edit().clear();
                for (Iterator<String> it = pObj.keys(); it.hasNext(); ) {
                    String k = it.next();
                    JSONObject node = pObj.getJSONObject(k);
                    String t = node.getString("t");
                    if ("b".equals(t)) ed.putBoolean(k, node.getBoolean("v"));
                    else if ("i".equals(t)) ed.putInt(k, node.getInt("v"));
                    else if ("f".equals(t)) ed.putFloat(k, (float) node.getDouble("v"));
                    else if ("l".equals(t)) ed.putLong(k, node.getLong("v"));
                    else ed.putString(k, node.getString("v"));
                }
                ed.apply();
                Toast.makeText(this, "配置已导入", Toast.LENGTH_SHORT).show();
                recreate();
            }
        } catch (Throwable e) {
            Toast.makeText(this, "操作失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_CAL_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                mediaAgendaCtrl.refreshCalendarAgenda();
            } else {
                prefs.edit().putBoolean(K_SHOW_AGENDA, false).apply();
            }
        } else if (requestCode == REQ_WEATHER_LOC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "已授权，正在同步实时天气...", Toast.LENGTH_SHORT).show();
                WeatherSyncEngine.fetchWeatherAsync(this, true, s -> mediaAgendaCtrl.refreshWeatherPill());
            } else {
                Toast.makeText(this, "未授予位置权限，可手动选城或开启通知读取同步天气", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_NOTIF_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "已授权发送休息提醒通知", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "未授予通知权限，防沉迷提醒将无法弹窗显示", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void registerAndroid13BackCallback() {
        if (Build.VERSION.SDK_INT >= 34 && backCallbackObj == null) {
            android.window.OnBackAnimationCallback cb = new android.window.OnBackAnimationCallback() {
                @Override
                public void onBackStarted(android.window.BackEvent backEvent) {
                    if ((inAllAppsMode || searchActive) && streamListView != null) {
                        streamListView.setPivotX(streamListView.getWidth() * 0.5f);
                        streamListView.setPivotY(streamListView.getHeight() * 0.5f);
                    }
                }
                @Override
                public void onBackProgressed(android.window.BackEvent backEvent) {
                    if ((inAllAppsMode || searchActive) && streamListView != null) {
                        float p = backEvent.getProgress();
                        float s = 1f - 0.08f * p;
                        int edgeDir = backEvent.getSwipeEdge() == android.window.BackEvent.EDGE_LEFT ? 1 : -1;
                        streamListView.setScaleX(s);
                        streamListView.setScaleY(s);
                        streamListView.setTranslationX(edgeDir * dp(18) * p);
                        streamListView.setAlpha(1f - 0.35f * p);
                        if (backdropView != null) {
                            backdropView.setSearchTransitionProgress(searchActive ? (1f - p * 0.45f) : 0f);
                        }
                    }
                }
                @Override
                public void onBackCancelled() {
                    if (streamListView != null) {
                        streamListView.animate().scaleX(1f).scaleY(1f).translationX(0f).alpha(1f).setDuration(140).start();
                    }
                    if (backdropView != null && searchActive) backdropView.setSearchTransitionProgress(1f);
                }
                @Override
                public void onBackInvoked() {
                    if (streamListView != null) {
                        streamListView.setScaleX(1f);
                        streamListView.setScaleY(1f);
                        streamListView.setTranslationX(0f);
                        streamListView.setAlpha(1f);
                    }
                    handleBackAction();
                }
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            backCallbackObj = cb;
        } else if (Build.VERSION.SDK_INT == 33 && backCallbackObj == null) {
            android.window.OnBackInvokedCallback cb = this::handleBackAction;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            backCallbackObj = cb;
        }
    }

    private void unregisterBackCallback() {
        if (Build.VERSION.SDK_INT >= 33 && backCallbackObj != null) {
            try {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                        (android.window.OnBackInvokedCallback) backCallbackObj);
            } catch (Throwable ignored) {}
            backCallbackObj = null;
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (gestureRouter != null) {
            return gestureRouter.dispatchTouchEvent(ev, super::dispatchTouchEvent);
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                handleBackAction();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        handleBackAction();
    }

    private void handleBackAction() {
        if (homeReorderMode) {
            gestureRouter.exitHomeReorderMode(true);
            return;
        }
        if (glancePopup != null && glancePopup.isShowing()) {
            glancePopup.dismiss(true);
            return;
        }
        if (popupController != null && popupController.isShowing()) {
            popupController.dismiss(true);
            return;
        }
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) {
            currentSheetDialog.dismiss();
            return;
        }
        if (searchActive) {
            searchCtrl.closeInstantSearch();
            return;
        }
        if (inAllAppsMode) {
            returnToHomeFavorites();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastBackTime < 120) return;
        lastBackTime = now;
        returnToHomeFavorites();
    }

    List<String> getStringList(String key) {
        String raw = prefs.getString(key, "");
        List<String> out = new ArrayList<>();
        if (!raw.isEmpty()) out.addAll(Arrays.asList(raw.split("\\|")));
        return out;
    }

    void putStringList(String key, List<String> list) {
        prefs.edit().putString(key, TextUtils.join("|", list)).apply();
    }

    void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("calc", text));
        Toast.makeText(this, "已复制：" + text, Toast.LENGTH_SHORT).show();
    }

    boolean startIntentSafely(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开对应系统界面", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    void hideSoftKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        EditText si = searchCtrl != null ? searchCtrl.searchInput : null;
        if (imm != null && si != null) {
            imm.hideSoftInputFromWindow(si.getWindowToken(), 0);
        }
        if (si != null) si.clearFocus();
    }
}
