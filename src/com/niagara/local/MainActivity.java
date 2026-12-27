package com.niagara.local;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Dialog;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 极简桌面 · Minimalist Launcher (v2.8.0 原生 Niagara 深度改造版)
 *
 * 核心特性：
 * 1. 【首页一体流 Unified Stream】顶部时钟/日期农历天气/按需电量/矢量日程便签/无边框媒体条/原生小组件
 *    作为 ListView HeaderView 融入首页滚动流，内容少时自动留白下沉至单手拇指区，内容多时整屏顺滑同滚；
 * 2. 【自适应流体字母波浪】默认仅显示手机内实际存在应用的首字母，无大圆球遮挡纯字母涌出，指尖垂直对齐滚动，
 *    且左边缘静默态零抢占系统侧滑返回手势；
 * 3. 【原生统一 Pop-up 体系】支持 App Pop-up 关联子应用集合、右滑与长按视觉同源的线性矢量工具条、
 *    文件夹点击/右滑/重命名/内部排序/直开首项切换，全面淘汰满屏 Emoji 大抽屉；
 * 4. 【动态未读通知浮现与安全左滑】非首页应用来消息时自动临时呈现在首页，清除即隐退；左滑仅清通知绝不误删常用；
 * 5. 【120Hz 紧贴键盘搜索】API 30+ WindowInsetsAnimation 逐帧跟随输入法，空态仅呈最近，命中字高亮，回车执行最佳项。
 */
public class MainActivity extends Activity {

    static final class AppEntry {
        String label;
        String rawLabel;
        String idKey;
        String fullPy;
        String iniPy;
        String t9Digits;
        String t9Full = "";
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
        static final int VIEW_TYPE_COUNT = 8;

        final int type;
        final String text;
        final AppEntry app;
        final int folderIdx;
        final ShortcutInfo shortcut;

        StreamRow(int type, String text, AppEntry app) {
            this(type, text, app, -1, null);
        }

        StreamRow(int type, String text, AppEntry app, int folderIdx) {
            this(type, text, app, folderIdx, null);
        }

        StreamRow(int type, String text, AppEntry app, ShortcutInfo shortcut) {
            this(type, text, app, -1, shortcut);
        }

        StreamRow(int type, String text, AppEntry app, int folderIdx, ShortcutInfo shortcut) {
            this.type = type;
            this.text = text;
            this.app = app;
            this.folderIdx = folderIdx;
            this.shortcut = shortcut;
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

    // 完整字母序列（开启自适应字母导轨时按已安装应用动态精简）
    private static final String WAVE_SYMBOLS = "★ABCDEFGHIJKLMNOPQRSTUVWXYZ#";
    private static final String PREF_FILE = "niagara_local";
    private final PathInterpolator fluidEase = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    private final PathInterpolator searchEase = new PathInterpolator(0.25f, 0.1f, 0.25f, 1.0f);

    // 配置键
    private static final String K_FAVS = "favs";
    private static final String K_HIDDEN = "hidden";
    private static final String K_ALIASES = "aliases";
    private static final String K_FOLDERS = "folders";
    private static final String K_APP_POPUPS = "app_popups_v1";
    private static final String K_LAUNCH_COUNTS = "launch_counts";
    private static final String K_RECENT_KEYS = "recent_keys";
    private static final String K_STICKY_NOTE = "sticky_note";
    private static final String K_THEME_IDX = "theme_idx";
    private static final String K_DIM_PCT = "dim_pct";
    private static final String K_FLOW_ANIM = "flow_anim";
    private static final String K_ICON_SHAPE = "icon_shape";
    private static final String K_SHOW_ICONS = "show_icons";
    private static final String K_FAV_CARDS = "fav_cards_v2";
    private static final String K_PULL_DOWN_SEARCH = "pull_down_search_v1";
    private static final String K_COIN_LEFT = "coin_left_v1";
    private static final String K_WALL_STYLE_IDX = "wall_style_idx";
    private static final String K_FONT_IDX = "font_idx";
    private static final String K_TEXT_SCALE = "text_scale";
    private static final String K_ROW_DENSITY = "row_density";
    private static final String K_USE_24H = "use_24h";
    private static final String K_CLOCK_STYLE = "clock_style_v1";
    private static final String K_WAVE_ADAPTIVE_ALPHA = "wave_adaptive_alpha_v1";
    private static final String K_PULL_LAUNCH = "pull_launch";
    private static final String K_INLINE_NOTIF = "inline_notif";
    private static final String K_SURFACE_UNREAD_HOME = "surface_unread_home_v1";
    private static final String K_SHOW_MEDIA = "show_media";
    private static final String K_SHOW_AGENDA = "show_agenda";
    private static final String K_DOUBLE_TAP_LOCK = "double_tap_lock";
    private static final String K_BIOMETRIC_HIDE = "biometric_hide";
    private static final String K_KEEP_ALIVE = "keep_alive";
    private static final String K_STATUS_BAR_MODE = "status_bar_mode_v1";
    private static final String K_WAVE_IDLE_DOTS = "wave_idle_dots_v1";
    private static final String K_ICON_PACK = "icon_pack_pkg_v1";
    private static final String K_CUSTOM_ICONS = "custom_app_icons_v1";
    private static final String K_ONE_HAND_GRAVITY = "one_hand_gravity_v1";
    private static final String K_COIN_TAP_ACTION = "coin_tap_action_v1";
    private static final String K_SEARCH_ENGINE = "search_engine_v1";

    private static final int REQ_EXPORT_JSON = 201;
    private static final int REQ_IMPORT_JSON = 202;
    private static final int REQ_PICK_WALL = 203;
    private static final int REQ_CAL_PERM = 204;
    private static final int REQ_CRED_UNLOCK = 205;
    private static final int REQ_WEATHER_LOC = 206;

    private static final String[] ICON_SHAPES = {
            "超椭圆 · iOS / ColorOS 丝滑",
            "液态玻璃 · Liquid Glass 26",
            "圆润灵动 · One UI / HyperOS",
            "极简正圆 · Pixel 原生圆",
            "莫奈主题 · Material You 柔彩",
            "磨砂微立体 · 3D 质感",
            "极简黑白 · 禅意单色",
            "原样高清 · Native",
            "极简圆点 · Niagara Dots"
    };
    private static final String[] COIN_ACTIONS = {
            "多任务后台卡片",
            "极速搜索（原生模式）",
            "唤醒小布语音助手",
            "隐藏悬浮按钮"
    };
    private static final String[] SEARCH_ENGINE_NAMES = {
            "必应 (Bing)",
            "百度",
            "Google",
            "夸克"
    };
    private static final String[] SEARCH_ENGINE_URLS = {
            "https://www.bing.com/search?q=",
            "https://www.baidu.com/s?wd=",
            "https://www.google.com/search?q=",
            "https://quark.sm.cn/s?q="
    };
    private static final String[] FONT_NAMES = {"现代纤巧", "均衡标准", "醒目中粗", "人文衬线", "极客等宽"};
    private static final String[] FONT_FAMILIES = {"sans-serif-light", "sans-serif", "sans-serif-medium", "serif", "monospace"};
    private static final String[] DENSITY_NAMES = {"紧凑灵巧", "黄金舒适", "舒展宽松"};

    static volatile boolean hasWindowFocusNow = false;

    private final Object lifecycleToken = new Object();
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat headerDateFmt = new SimpleDateFormat("M月d日 EEE", Locale.CHINESE);
    private final List<AppEntry> allApps = new ArrayList<>();
    private final Map<String, AppEntry> allAppsByKey = new HashMap<>();
    private final Map<String, AppEntry> allAppsByPkg = new HashMap<>();
    private final List<ShortcutSearchEntry> cachedShortcuts = new ArrayList<>();
    private final List<StreamRow> streamRows = new ArrayList<>();
    private final Map<Character, Integer> letterRowIndex = new HashMap<>();
    private final Map<Character, String> letterTopPreview = new HashMap<>();
    private final Map<Character, AppEntry> letterTopApp = new HashMap<>();
    private final Set<Character> availableLetters = new HashSet<>();
    private final Map<UserHandle, Long> serialCache = new ConcurrentHashMap<>();
    private final Map<Long, UserHandle> userCache = new ConcurrentHashMap<>();
    private volatile Map<String, Long> cachedUsageRecentsByPkg = Collections.emptyMap();

    private SharedPreferences prefs;
    private LauncherPrefsStore prefsStore;
    private IconShaper iconShaper;
    private LauncherApps launcherApps;
    private UserManager userManager;
    private WidgetHostHelper widgetHelper;
    private PopupCardController popupController;
    private float dpUnit;
    private int cachedScreenW = 0;
    private float textScale = 1.0f;
    private AuroraTheme theme;
    private Typeface typeface;
    private Typeface boldTypeface;

    // 视图组件
    private FrameLayout workspaceRoot;
    private FrameLayout blurSceneContainer;
    private AuroraBackdropView backdropView;
    private LinearLayout workspaceMainColumn;
    private FrameLayout headerHolder;
    private NiagaraHeaderView niagaraHeaderView;
    private LinearLayout searchBarCard;
    private EditText searchInput;
    private FrameLayout searchPasteBtn;
    private ListView streamListView;
    private StreamAdapter streamAdapter;
    private NiagaraWaveView rightWaveBar, leftGhostWaveBar;
    private NiagaraCoinButton coinButton;

    private int currentTopInsetPx = 0;
    private int currentNavBottomPx = 0;
    private int currentImeBottomPx = 0;
    private float currentImeLiftPx = 0f;
    private boolean imeAnimating = false;
    private boolean suppressSearchTextChange = false;
    private List<String> lastSurfacedKeys = Collections.emptyList();

    private GestureDetector gestureDetector;
    private Dialog currentSheetDialog;
    private AppEntry virtualSettingsApp;

    private boolean inAllAppsMode = false;
    private boolean searchActive = false;
    private boolean isLoadingApps = false;
    private boolean pendingReloadApps = false;
    private boolean reloadTaskScheduled = false;
    private boolean isStarted = false;
    private boolean isResumed = false;
    private int lastActiveDayOfYear = -1;
    private long lastResumeUptime = 0L;
    private long lastMetricsSyncUptime = 0L;
    private GradientDrawable cachedFavCardNormal, cachedFavCardNotif;
    private char highlightedGroup = 0;
    private boolean isWaveScrubbing = false;
    private long lastWaveReleaseMs = 0L;
    private long lastBackTime = 0;
    private long lastDoubleTapLock = 0;
    private float savedFontScale;
    private int savedDensityDpi;
    private int savedUiNightMode;
    private boolean lastResolvedLightState;
    private boolean dateReceiverRegistered = false;

    private final BroadcastReceiver dateChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            uiHandler.post(() -> {
                refreshHeroStatusWidgets();
                refreshCalendarAgenda();
            });
        }
    };

    private final Runnable clearHighlightTask = new Runnable() {
        @Override
        public void run() {
            highlightedGroup = 0;
            if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREF_FILE, MODE_PRIVATE);
        prefsStore = new LauncherPrefsStore(prefs);
        iconShaper = new IconShaper(this, prefsStore, ICON_SHAPES.length);
        launcherApps = (LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE);
        userManager = (UserManager) getSystemService(USER_SERVICE);
        widgetHelper = new WidgetHostHelper(this);
        dpUnit = getResources().getDisplayMetrics().density;

        // ColorOS 17 一次性平滑迁移：默认切入智能记忆模式，释放冗余前台服务槽位
        try {
            if (ColorOsBackgroundPolicy.migrateKeepAlivePolicyIfNeeded(prefs)) {
                KeepAliveService.stopServiceSafely(this);
            }
        } catch (Throwable ignored) {}

        applyThemeAndWindowFlags();
        virtualSettingsApp = createSettingsAppEntry();
        popupController = createPopupController();
        setContentView(buildNiagaraWorkspace());
        applySystemBarAppearance();
        try { refreshHeroStatusWidgets(); } catch (Throwable ignored) {}
        try { refreshHomeWidgets(); } catch (Throwable ignored) {}

        // 图标包解析与磁盘缓存恢复全量移出 onCreate() 主线程
        final String activePackPkg = prefsStore.getIconPackPkg();
        if (!activePackPkg.isEmpty()) {
            AppExecutors.getInstance().diskIO().execute(() -> {
                IconPackManager.loadPack(getApplicationContext(), activePackPkg);
                uiHandler.post(() -> {
                    if (!isFinishing() && !isDestroyed() && streamAdapter != null) {
                        iconShaper.clearFolderIconCache();
                        streamAdapter.notifyDataSetChanged();
                    }
                });
            });
        }
        readDiskAppCacheAsync();
        loadInstalledAppsAsync();
        try {
            if (launcherApps != null) launcherApps.registerCallback(pkgChangeCallback, uiHandler);
        } catch (Throwable ignored) {}

        NotificationHubService.registerUiCallback(lifecycleToken, () -> {
            if (!isStarted) return;
            uiHandler.removeCallbacks(refreshNotificationsTask);
            long sinceResume = SystemClock.uptimeMillis() - lastResumeUptime;
            long delay = (isResumed && sinceResume < 520L) ? (540L - sinceResume) : 200L;
            uiHandler.postDelayed(refreshNotificationsTask, delay);
        });

        gestureDetector = new GestureDetector(this, screenGestureListener);
        try { registerAndroid13BackCallback(); } catch (Throwable ignored) {}
    }

    private void registerDateChangeReceiver() {
        if (dateReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_DATE_CHANGED);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(dateChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(dateChangeReceiver, filter);
            }
            dateReceiverRegistered = true;
        } catch (Throwable ignored) {}
    }

    private void unregisterDateChangeReceiver() {
        if (!dateReceiverRegistered) return;
        try { unregisterReceiver(dateChangeReceiver); } catch (Throwable ignored) {}
        dateReceiverRegistered = false;
    }

    private final Runnable refreshNotificationsTask = () -> {
        if (!isStarted) return;
        if (!inAllAppsMode && !searchActive && prefs.getBoolean(K_SURFACE_UNREAD_HOME, true)) {
            List<String> nextSurfaced = computeSurfacedUnreadKeys();
            if (!nextSurfaced.equals(lastSurfacedKeys)) {
                rebuildStreamRows();
            } else if (streamAdapter != null) {
                streamAdapter.notifyDataSetChanged();
            }
        } else if (streamAdapter != null) {
            streamAdapter.notifyDataSetChanged();
        }
        refreshWeatherPill();
        if (isResumed) bindActiveMediaSessionAsync();
    };

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        cachedScreenW = getResources().getDisplayMetrics().widthPixels;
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
        } else {
            isWaveScrubbing = false;
        }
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
                    applyHeroStatusMetrics(dm);
                    if (WeatherSyncEngine.hasLocationPermission(MainActivity.this)) {
                        WeatherSyncEngine.fetchWeatherAsync(MainActivity.this, false, s -> refreshWeatherPill());
                    }
                    refreshCalendarAgenda();
                    bindActiveMediaSessionAsync();
                });
            });
            return false;
        });
    };

    @Override
    protected void onStart() {
        super.onStart();
        isStarted = true;
        NotificationHubService.setLauncherVisible(lifecycleToken, true);
        registerDateChangeReceiver();

        int todayDoy = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
        if (lastActiveDayOfYear >= 0 && lastActiveDayOfYear != todayDoy) {
            refreshHeroStatusWidgets();
            refreshCalendarAgenda();
        }
        lastActiveDayOfYear = todayDoy;

        if (pendingReloadApps && !isLoadingApps) {
            pendingReloadApps = false;
            loadInstalledAppsAsync();
        }
        // 立即异步绑定媒体会话（告别 900ms 延迟空窗）并前台增量同步最近使用事件
        bindActiveMediaSessionAsync();
        refreshUsageRecentsAsync(null);
        if (widgetHelper != null) widgetHelper.startListeningSafe();
    }

    @Override
    protected void onStop() {
        super.onStop();
        isStarted = false;
        NotificationHubService.setLauncherVisible(lifecycleToken, false);
        unregisterDateChangeReceiver();
        detachMediaSessionListeners();
        if (reloadTaskScheduled) {
            uiHandler.removeCallbacks(debouncedReloadAppsTask);
            reloadTaskScheduled = false;
            pendingReloadApps = true;
        }
        if (widgetHelper != null) widgetHelper.stopListeningSafe();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isResumed = true;
        isWaveScrubbing = false;
        lastResumeUptime = SystemClock.uptimeMillis();
        requestHighestRefreshRate();

        AuroraTheme latestTheme = AuroraTheme.resolve(this, prefs.getInt(K_THEME_IDX, AuroraTheme.IDX_DEFAULT));
        if (latestTheme.isLight != lastResolvedLightState) {
            recreate();
            return;
        }
        if (backdropView != null) backdropView.setScreenVisible(true);
        if (prefs.getBoolean(K_KEEP_ALIVE, false) && !KeepAliveService.isRunning) {
            KeepAliveService.startServiceSafely(this);
        }

        // 返回桌面立即绑定媒体会话并刷新太阳经纬度缓存，零延迟、零主线程 IPC
        bindActiveMediaSessionAsync();
        WeatherSyncEngine.refreshSolarLocationAsync(this);

        uiHandler.removeCallbacks(resumeRefreshTask);
        uiHandler.postDelayed(resumeRefreshTask, 900L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isResumed = false;
        isWaveScrubbing = false;
        if (popupController != null) popupController.dismiss(false);
        uiHandler.removeCallbacks(resumeRefreshTask);
        if (backdropView != null) backdropView.setScreenVisible(false);
        uiHandler.removeCallbacks(mediaProgressTicker);
        uiHandler.removeCallbacks(refreshNotificationsTask);
        uiHandler.removeCallbacks(clearHighlightTask);
        uiHandler.removeCallbacks(debouncedLazyIconRefresh);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            if (iconShaper != null) iconShaper.clearFolderIconCache();
            if (theme != null && theme.useSystemWallpaper && backdropView != null) {
                backdropView.releaseSceneBitmap();
            }
        }
        if (level >= TRIM_MEMORY_BACKGROUND) {
            trimNonHomeCaches();
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        if (iconShaper != null) {
            iconShaper.clearFolderIconCache();
            iconShaper.releaseMaskCache();
        }
        trimNonHomeCaches();
    }

    private void trimNonHomeCaches() {
        if (backdropView != null) {
            backdropView.releaseSceneBitmap();
        }
        try {
            Set<String> keepKeys = new HashSet<>(prefsStore.getFavs());
            JSONArray folders = getFoldersArray();
            for (int i = 0; i < folders.length(); i++) {
                JSONObject fo = folders.optJSONObject(i);
                JSONArray apps = fo != null ? fo.optJSONArray("apps") : null;
                if (apps == null) continue;
                for (int j = 0; j < apps.length(); j++) {
                    String k = apps.optString(j, "");
                    if (!k.isEmpty()) keepKeys.add(k);
                }
            }
            for (AppEntry a : allApps) {
                if (a != null && !keepKeys.contains(a.idKey)) {
                    a.shapedIcon = null;
                    if (!a.isShortcut) {
                        a.rawIcon = null;
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isStarted = false;
        NotificationHubService.setLauncherVisible(lifecycleToken, false);
        NotificationHubService.unregisterUiCallback(lifecycleToken);
        unregisterDateChangeReceiver();
        try { launcherApps.unregisterCallback(pkgChangeCallback); } catch (Throwable ignored) {}
        detachMediaSessionListeners();
        if (iconShaper != null) iconShaper.releaseMaskCache();
        uiHandler.removeCallbacksAndMessages(null);
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) currentSheetDialog.dismiss();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (inAllAppsMode || searchActive
                || (popupController != null && popupController.isShowing())
                || (currentSheetDialog != null && currentSheetDialog.isShowing())) {
            returnToHomeFavorites();
        } else {
            if (streamListView != null && streamListView.getFirstVisiblePosition() > 0) {
                stopListFlingAndResetTop();
            }
        }
    }

    /** 主动向系统窗口申请当前分辨率下的最高刷新率模式（抵御 ColorOS LTPO 桌面降频至 60Hz） */
    private void requestHighestRefreshRate() {
        try {
            Window w = getWindow();
            if (w == null) return;
            android.view.Display display = Build.VERSION.SDK_INT >= 30
                    ? getDisplay()
                    : getWindowManager().getDefaultDisplay();
            if (display == null) return;
            android.view.Display.Mode cur = display.getMode();
            android.view.Display.Mode[] modes = display.getSupportedModes();
            if (cur == null || modes == null || modes.length == 0) return;
            android.view.Display.Mode best = cur;
            for (android.view.Display.Mode m : modes) {
                if (m.getPhysicalWidth() == cur.getPhysicalWidth()
                        && m.getPhysicalHeight() == cur.getPhysicalHeight()
                        && m.getRefreshRate() > best.getRefreshRate() + 0.5f) {
                    best = m;
                }
            }
            WindowManager.LayoutParams lp = w.getAttributes();
            if (lp != null && (lp.preferredDisplayModeId != best.getModeId()
                    || Math.abs(lp.preferredRefreshRate - best.getRefreshRate()) > 0.5f)) {
                lp.preferredDisplayModeId = best.getModeId();
                lp.preferredRefreshRate = best.getRefreshRate();
                w.setAttributes(lp);
            }
        } catch (Throwable ignored) {}
    }

    private void applyThemeAndWindowFlags() {
        int themeIdx = prefs.getInt(K_THEME_IDX, AuroraTheme.IDX_DEFAULT);
        theme = AuroraTheme.resolve(this, themeIdx);
        lastResolvedLightState = theme.isLight;
        savedFontScale = getResources().getConfiguration().fontScale;
        savedDensityDpi = getResources().getConfiguration().densityDpi;
        savedUiNightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        cachedScreenW = getResources().getDisplayMetrics().widthPixels;

        int fontIdx = Math.max(0, Math.min(FONT_FAMILIES.length - 1, prefs.getInt(K_FONT_IDX, 1)));
        typeface = Typeface.create(FONT_FAMILIES[fontIdx], Typeface.NORMAL);
        boldTypeface = Typeface.create(typeface, Typeface.BOLD);
        textScale = prefs.getFloat(K_TEXT_SCALE, 1.0f);

        Window win = getWindow();
        if (win != null) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    win.setNavigationBarContrastEnforced(false);
                    win.setStatusBarContrastEnforced(false);
                }
                win.setStatusBarColor(Color.TRANSPARENT);
                win.setNavigationBarColor(Color.TRANSPARENT);
                if (Build.VERSION.SDK_INT >= 30) {
                    win.setDecorFitsSystemWindows(false);
                }
            } catch (Throwable ignored) {}
            if (theme.useSystemWallpaper) {
                win.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            } else {
                win.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                win.setBackgroundDrawable(new ColorDrawable(theme.baseBg));
            }
        }
        requestHighestRefreshRate();
        cachedFavCardNormal = theme.favRowSurface(dpUnit, false);
        cachedFavCardNotif = theme.favRowSurface(dpUnit, true);
    }

    /** 在 setContentView() 之后配置状态栏/导航栏明暗图标，彻底规避部分 OEM ROM 在 DecorView 未就绪时调用 getInsetsController() 的兼容风险。 */
    private void applySystemBarAppearance() {
        try {
            Window win = getWindow();
            if (win == null) return;
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsetsController wic = win.getInsetsController();
                if (wic != null) {
                    int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    wic.setSystemBarsAppearance(theme != null && theme.isLight ? mask : 0, mask);
                    return;
                }
            }
            int sysFlags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (theme != null && theme.isLight) {
                sysFlags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            win.getDecorView().setSystemUiVisibility(sysFlags);
        } catch (Throwable ignored) {}
    }

    private int dp(float v) { return Math.round(v * dpUnit); }
    private float sp(float v) { return v * textScale; }

    private TextView makeText(String s, float spSize, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextColor(color);
        tv.setTypeface(bold ? boldTypeface : typeface);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(spSize));
        return tv;
    }

    // ---------- 构建原生 Niagara 一体流主界面 ----------
    private View buildNiagaraWorkspace() {
        final FrameLayout root = new FrameLayout(this);
        workspaceRoot = root;

        // 单一背景模糊场景容器：Popup 展开时仅需 1 次 RenderEffect GPU 模糊而非 4 次
        blurSceneContainer = new FrameLayout(this);
        blurSceneContainer.setClipChildren(false);

        // 1. 底层：日出/日落护眼柔光壁纸画布（单次绘制零重影）
        backdropView = new AuroraBackdropView(this);
        backdropView.configure(theme, prefs.getInt(K_DIM_PCT, 0), prefs.getBoolean(K_FLOW_ANIM, true));
        blurSceneContainer.addView(backdropView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. 主纵向一体流容器（Unified Stream：顶部状态栏下方裁切，左右不裁切以承接波浪微推）
        final LinearLayout mainColumn = new LinearLayout(this);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        mainColumn.setClipChildren(false);
        mainColumn.setClipToPadding(true);
        workspaceMainColumn = mainColumn;

        // 2.1 原生 Niagara 顶部一览 HeaderView（时钟 + 日期农历天气 + 按需电量 + 矢量日程/便签 + 极简媒体条 + 原生小组件）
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
                        else openSystemCalendarApp();
                    }
                    @Override public void onWeatherClick() { handleWeatherBarClick(); }
                    @Override public void onDeviceStatusClick() { showDeviceStatusDialog(); }
                    @Override public void onAgendaClick() { openActiveCalendarEvent(); }
                    @Override public void onNoteClick() { promptEditStickyNote(); }
                    @Override public void onMediaClick() { launchMediaPlayerApp(); }
                    @Override public void onMediaTransport(int which) { triggerMediaTransport(which); }
                    @Override public void onLongPress() { openControlCenterSheet(); }
                });
        refreshStickyNotePill();

        headerHolder = new FrameLayout(this);
        headerHolder.setClipChildren(false);
        headerHolder.addView(niagaraHeaderView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2.2 贴底极速搜索栏（API 30+ 120Hz 紧贴软键盘滑升）
        searchBarCard = buildSearchBarCard();
        searchBarCard.setElevation(dp(10));

        // 2.3 主应用一体流 ListView
        streamListView = new ListView(this);
        streamListView.setDivider(null);
        streamListView.setVerticalScrollBarEnabled(false);
        streamListView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        streamListView.setSelector(android.R.color.transparent);
        streamListView.setClipToPadding(false);
        streamListView.setClipChildren(false);
        streamListView.setVerticalFadingEdgeEnabled(true);
        streamListView.setFadingEdgeLength(dp(18));
        streamListView.setScrollingCacheEnabled(false);
        streamListView.setAnimationCacheEnabled(false);
        streamListView.addHeaderView(headerHolder, null, false);
        streamAdapter = new StreamAdapter();
        streamListView.setAdapter(streamAdapter);

        streamListView.setOnItemClickListener((parent, view, position, id) -> {
            int idx = position - streamListView.getHeaderViewsCount();
            if (idx < 0 || idx >= streamRows.size()) return;
            StreamRow row = streamRows.get(idx);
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
                    if (highlightedGroup != 0) {
                        uiHandler.removeCallbacks(clearHighlightTask);
                        highlightedGroup = 0;
                        streamAdapter.notifyDataSetChanged();
                    }
                }
            }
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {
                if (waveCouplingActive) applyWaveDisplacementToVisibleItems();
            }
        });

        streamListView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot) || (r - l) != (or - ol)) {
                applyOneHandedListPadding();
            }
        });
        mainColumn.addView(streamListView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        blurSceneContainer.addView(mainColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 3. 左右双侧流体字母波浪导轨（自适应字母 + 静默圆点 + 无圆球纯字母涌出 + 左边缘静止零抢系统返回）
        rightWaveBar = new NiagaraWaveView(this, WAVE_SYMBOLS);
        rightWaveBar.setAlignLeft(false);
        leftGhostWaveBar = new NiagaraWaveView(this, WAVE_SYMBOLS);
        leftGhostWaveBar.setAlignLeft(true);
        leftGhostWaveBar.setSilentAtRest(true);
        leftGhostWaveBar.setVisibility(View.VISIBLE);

        boolean idleDots = prefs.getBoolean(K_WAVE_IDLE_DOTS, true);
        boolean pullLaunch = prefs.getBoolean(K_PULL_LAUNCH, true);
        rightWaveBar.bindStyle(theme, typeface);
        rightWaveBar.setIdleDotsMode(idleDots);
        rightWaveBar.setPullLaunchEnabled(pullLaunch);
        leftGhostWaveBar.bindStyle(theme, typeface);
        leftGhostWaveBar.setIdleDotsMode(idleDots);
        leftGhostWaveBar.setPullLaunchEnabled(pullLaunch);

        NiagaraWaveView.Listener waveListener = new NiagaraWaveView.Listener() {
            @Override
            public void onWaveScrub(int index, char letter, float normX, float normY, float strength, boolean pullArmed) {
                isWaveScrubbing = true;
                uiHandler.removeCallbacks(clearHighlightTask);
                if (backdropView != null) {
                    backdropView.onWaveInteract(normX, normY, strength);
                }
                jumpToLetterApplications(index, letter, normY);
            }

            @Override
            public void onWaveRelease(int index, char letter, boolean triggerPullLaunch) {
                isWaveScrubbing = false;
                lastWaveReleaseMs = SystemClock.uptimeMillis();
                if (backdropView != null) {
                    backdropView.onWaveInteract(0.85f, 0.5f, 0f);
                }
                uiHandler.removeCallbacks(clearHighlightTask);
                uiHandler.postDelayed(clearHighlightTask, 900);

                if (triggerPullLaunch && prefs.getBoolean(K_PULL_LAUNCH, true)) {
                    AppEntry top = letterTopApp.get(letter);
                    if (top != null) {
                        Toast.makeText(MainActivity.this, "直达：" + top.label, Toast.LENGTH_SHORT).show();
                        launchApp(top);
                    }
                }
            }

            @Override
            public void onWaveBackSwipe() {
                isWaveScrubbing = false;
                if (searchActive || inAllAppsMode) {
                    getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    returnToHomeFavorites();
                }
            }
        };
        rightWaveBar.setListener(waveListener);
        leftGhostWaveBar.setListener(waveListener);
        setupWaveListCoupling();

        blurSceneContainer.addView(rightWaveBar, new FrameLayout.LayoutParams(
                dp(210), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        blurSceneContainer.addView(leftGhostWaveBar, new FrameLayout.LayoutParams(
                dp(210), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));

        root.addView(blurSceneContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 3.5 贴底悬浮搜索栏（紧贴软键盘上方，拇指零伸展直达）
        final FrameLayout.LayoutParams searchCardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        searchCardLp.leftMargin = dp(16);
        searchCardLp.rightMargin = dp(16);
        searchCardLp.bottomMargin = dp(12);
        root.addView(searchBarCard, searchCardLp);

        // 4. 右下角 Niagara 灵动悬浮按钮（平滑形变淡出联动搜索与系统多任务）
        coinButton = new NiagaraCoinButton(this);
        coinButton.bindTheme(theme);
        applyCoinButtonConfig();
        coinButton.setCallback(new NiagaraCoinButton.ActionCallback() {
            @Override
            public void onTap() {
                int act = prefs.getInt(K_COIN_TAP_ACTION, 1);
                if (act == 1) {
                    if (searchActive) closeInstantSearch();
                    else openInstantSearch();
                } else if (act == 2) {
                    if (!launchColorOsXiaoBu()) openInstantSearch();
                } else {
                    quickLaunchRecentsOverview();
                }
            }
            @Override
            public void onSwipeUp() {
                switchStreamMode(!inAllAppsMode);
            }
            @Override
            public void onSwipeDown() {
                if (searchActive || inAllAppsMode) returnToHomeFavorites();
                else expandSystemNotificationPanel();
            }
            @Override
            public void onSwipeLeft() {
                if (searchActive || inAllAppsMode) returnToHomeFavorites();
                else if (prefs.getInt(K_COIN_TAP_ACTION, 1) == 1) quickLaunchRecentsOverview();
                else openInstantSearch();
            }
            @Override
            public void onLongPress() {
                openControlCenterSheet();
            }
        });
        final FrameLayout.LayoutParams coinLp = new FrameLayout.LayoutParams(
                dp(54), dp(54),
                Gravity.BOTTOM | (prefs.getBoolean(K_COIN_LEFT, false) ? Gravity.START : Gravity.END));
        root.addView(coinButton, coinLp);
        coinButton.bringToFront();

        // API 30+ 120Hz 紧贴软键盘逐帧联动（WindowInsetsAnimation.Callback）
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
                    if (searchBarCard != null && searchBarCard.getVisibility() == View.VISIBLE) {
                        searchBarCard.setTranslationY(-currentImeLiftPx + (1f - searchTransitionProgress) * dp(18));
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
                        applySearchBarInsets();
                        applyOneHandedListPadding();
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

            mainColumn.setPadding(0, topInset + dp(4), 0, 0);
            applySearchBarInsets();
            applyOneHandedListPadding();

            for (NiagaraWaveView wb : new NiagaraWaveView[]{leftGhostWaveBar, rightWaveBar}) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) wb.getLayoutParams();
                lp.topMargin = topInset + dp(164);
                lp.bottomMargin = navBottom + dp(88);
                wb.setLayoutParams(lp);
            }
            boolean coinOnLeft = prefs.getBoolean(K_COIN_LEFT, false);
            coinLp.gravity = Gravity.BOTTOM | (coinOnLeft ? Gravity.START : Gravity.END);
            coinLp.bottomMargin = navBottom + dp(20);
            coinLp.leftMargin = coinOnLeft ? dp(22) : 0;
            coinLp.rightMargin = coinOnLeft ? 0 : dp(18);
            coinButton.setLayoutParams(coinLp);
            coinButton.bringToFront();
            if (searchBarCard != null) searchBarCard.bringToFront();
            return insets;
        });

        return root;
    }

    private void applySearchBarInsets() {
        if (searchBarCard == null) return;
        ViewGroup.LayoutParams rawLp = searchBarCard.getLayoutParams();
        if (rawLp instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) rawLp;
            if (Build.VERSION.SDK_INT >= 30) {
                int restBot = currentNavBottomPx + dp(10);
                if (lp.bottomMargin != restBot) {
                    lp.bottomMargin = restBot;
                    searchBarCard.setLayoutParams(lp);
                }
                if (searchBarCard.getVisibility() == View.VISIBLE) {
                    searchBarCard.setTranslationY(-currentImeLiftPx + (1f - searchTransitionProgress) * dp(18));
                }
            } else {
                int targetBot = Math.max(currentNavBottomPx, currentImeBottomPx) + dp(10);
                if (lp.bottomMargin != targetBot) {
                    lp.bottomMargin = targetBot;
                    searchBarCard.setLayoutParams(lp);
                }
            }
        }
    }

    /**
     * 点到或滑到某个字母时，仅在命中字母变化时刷新高亮与指尖垂直对齐定位，杜绝每像素全量 notifyDataSetChanged。
     */
    private void jumpToLetterApplications(int idx, char ch, float normY) {
        if (ch == '★') {
            if (inAllAppsMode || searchActive) {
                returnToHomeFavorites();
            }
            return;
        }
        if (searchActive) {
            searchActive = false;
            suppressSearchTextChange = true;
            searchInput.setText("");
            suppressSearchTextChange = false;
            searchBarCard.setVisibility(View.GONE);
            searchTransitionTargetOn = false;
            searchTransitionProgress = 0f;
            updateSearchTransition(0f);
        }

        boolean wasInAllApps = inAllAppsMode;
        if (!inAllAppsMode) {
            inAllAppsMode = true;
            updateFirstPageExtrasVisibility();
            rebuildStreamRows();
        }
        if (ch != highlightedGroup || !wasInAllApps) {
            highlightedGroup = ch;
            streamAdapter.notifyDataSetChanged();
            Integer pos = letterRowIndex.get(ch);
            if (pos == null) pos = findNearestLetterPosition(idx);
            if (pos != null) {
                int listH = streamListView.getHeight();
                int anchorOffset = Math.max(0, Math.min(Math.round(listH * 0.55f), Math.round(normY * listH) - dp(44)));
                final int targetAdapterPos = pos + streamListView.getHeaderViewsCount();
                final int targetOffset = anchorOffset;
                streamListView.smoothScrollBy(0, 0);
                streamListView.setSelectionFromTop(targetAdapterPos, targetOffset);
                if (!wasInAllApps) {
                    streamListView.post(() -> streamListView.setSelectionFromTop(targetAdapterPos, targetOffset));
                }
            }
            hideSoftKeyboard();
        }
    }

    // ---------- 边缘波浪导轨 ↔ 主列表物理联动（左锚点缩放 + 安全区内微推，零左边界裁切） ----------
    private static final float WAVE_LIST_SIGMA_DP = 72f;
    private static final float WAVE_LIST_PUSH_DP = 8f;
    private static final float WAVE_LIST_SCALE_GAIN = 0.025f;
    private static final long WAVE_REBOUND_MS = 180L;

    private boolean waveCouplingActive = false;
    private float waveCouplingTouchY = -1f;
    private float waveCouplingDir = -1f;
    private ValueAnimator waveReboundAnim;
    private final int[] waveListLoc = new int[2];

    private void setupWaveListCoupling() {
        bindWaveCoupling(rightWaveBar, -1f);
        bindWaveCoupling(leftGhostWaveBar, 1f);
    }

    private void bindWaveCoupling(NiagaraWaveView bar, final float dir) {
        if (bar == null) return;
        bar.setOnWaveScrubListener(new NiagaraWaveView.OnWaveScrubListener() {
            @Override
            public void onWaveScrubStart() {
                cancelWaveRebound();
                waveCouplingActive = true;
                waveCouplingDir = dir;
            }

            @Override
            public void onWaveScrub(char currentLetter, float progress, float touchScreenY) {
                if (!waveCouplingActive) return;
                waveCouplingTouchY = touchScreenY;
                applyWaveDisplacementToVisibleItems();
            }

            @Override
            public void onWaveScrubEnd() {
                waveCouplingActive = false;
                waveCouplingTouchY = -1f;
                resetVisibleItemsDisplacement();
            }
        });
    }

    /** 仅遍历屏幕内可见项；只改 translationX / scale（GPU 合成层属性），绝不触发 requestLayout。 */
    private void applyWaveDisplacementToVisibleItems() {
        if (streamListView == null || waveCouplingTouchY < 0f) return;
        streamListView.getLocationOnScreen(waveListLoc);
        float sigma = WAVE_LIST_SIGMA_DP * dpUnit;
        int count = streamListView.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = streamListView.getChildAt(i);
            if (child == null || child == headerHolder) continue;
            float centerY = waveListLoc[1] + child.getTop() + child.getHeight() * 0.5f;
            float d = centerY - waveCouplingTouchY;
            float factor = (float) Math.exp(-(d * d) / (2.0f * sigma * sigma));
            applyItemWaveDisplacement(child, factor);
        }
    }

    private void applyItemWaveDisplacement(View itemView, float factor) {
        float f = Math.max(0f, Math.min(1f, factor));
        itemView.setPivotX(0f);
        itemView.setPivotY(itemView.getHeight() * 0.5f);
        itemView.setTranslationX(waveCouplingDir * dpUnit * WAVE_LIST_PUSH_DP * f);
        float scale = 1.0f + WAVE_LIST_SCALE_GAIN * f;
        itemView.setScaleX(scale);
        itemView.setScaleY(scale);
    }

    private View findRowIconView(View itemView) {
        if (itemView != null && itemView.getTag() instanceof AppRowHolder) {
            return ((AppRowHolder) itemView.getTag()).iconView;
        }
        return null;
    }

    private void resetItemWaveTransform(View itemView) {
        if (itemView.getTranslationX() != 0f) itemView.setTranslationX(0f);
        if (itemView.getScaleX() != 1f) itemView.setScaleX(1f);
        if (itemView.getScaleY() != 1f) itemView.setScaleY(1f);
    }

    private void cancelWaveRebound() {
        if (waveReboundAnim != null) {
            ValueAnimator a = waveReboundAnim;
            waveReboundAnim = null;
            a.cancel();
        }
    }

    /** 松手后：对已偏移的可见项在 180ms 内以贝塞尔阻尼曲线回弹至 translationX=0 / scale=1。 */
    private void resetVisibleItemsDisplacement() {
        cancelWaveRebound();
        if (streamListView == null) return;
        int count = streamListView.getChildCount();
        final List<View> views = new ArrayList<>();
        final List<float[]> from = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            View child = streamListView.getChildAt(i);
            if (child == null || child == headerHolder) continue;
            float tx = child.getTranslationX();
            float sc = child.getScaleX();
            if (tx == 0f && sc == 1f) continue;
            views.add(child);
            from.add(new float[]{tx, sc});
        }
        if (views.isEmpty()) return;

        final ValueAnimator anim = ValueAnimator.ofFloat(1f, 0f);
        anim.setDuration(WAVE_REBOUND_MS);
        anim.setInterpolator(fluidEase);
        anim.addUpdateListener(va -> {
            float v = (float) va.getAnimatedValue();
            for (int i = 0; i < views.size(); i++) {
                View child = views.get(i);
                float[] f = from.get(i);
                child.setTranslationX(f[0] * v);
                float s = 1f + (f[1] - 1f) * v;
                child.setScaleX(s);
                child.setScaleY(s);
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (waveReboundAnim != anim) return;
                waveReboundAnim = null;
                for (View child : views) resetItemWaveTransform(child);
            }
        });
        waveReboundAnim = anim;
        anim.start();
    }

    private Integer findNearestLetterPosition(int idx) {
        String syms = rightWaveBar != null ? rightWaveBar.getSymbols() : WAVE_SYMBOLS;
        if (syms == null || syms.isEmpty()) return null;
        int clamped = Math.max(0, Math.min(syms.length() - 1, idx));
        for (int i = clamped; i < syms.length(); i++) {
            Integer p = letterRowIndex.get(syms.charAt(i));
            if (p != null) return p;
        }
        for (int i = clamped; i >= 0; i--) {
            Integer p = letterRowIndex.get(syms.charAt(i));
            if (p != null) return p;
        }
        return null;
    }

    private void stopListFlingAndResetTop() {
        if (streamListView == null) return;
        try {
            streamListView.smoothScrollBy(0, 0);
            streamListView.setSelectionFromTop(0, 0);
        } catch (Throwable ignored) {}
    }

    private void cooldownWaveBars() {
        isWaveScrubbing = false;
        lastWaveReleaseMs = SystemClock.uptimeMillis();
        if (rightWaveBar != null) rightWaveBar.cancelAndCooldown(420L);
        if (leftGhostWaveBar != null) leftGhostWaveBar.cancelAndCooldown(420L);
        if (backdropView != null) backdropView.onWaveInteract(0.85f, 0.5f, 0f);
    }

    private void switchStreamMode(boolean allApps) {
        if (inAllAppsMode != allApps) {
            if (!allApps) cooldownWaveBars();
            stopListFlingAndResetTop();
            inAllAppsMode = allApps;
            highlightedGroup = 0;
            updateFirstPageExtrasVisibility();
            rebuildStreamRows();
            stopListFlingAndResetTop();
            animateStreamListTransition();
        }
    }

    private void animateStreamListTransition() {
        if (streamListView == null) return;
        streamListView.animate().cancel();
        streamListView.setAlpha(0.62f);
        streamListView.setTranslationY(dp(9));
        streamListView.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(175L)
                .setInterpolator(fluidEase)
                .withLayer()
                .start();
    }

    private void applyOneHandedListPadding() {
        if (streamListView == null) return;
        int left = dp(22);
        int right = dp(34);
        int navBot = currentNavBottomPx;

        if (searchActive) {
            int searchTopPad = dp(8);
            int searchBotPad = Math.max(navBot, currentImeBottomPx) + dp(82);
            if (streamListView.getPaddingLeft() != left
                    || streamListView.getPaddingRight() != right
                    || streamListView.getPaddingTop() != searchTopPad
                    || streamListView.getPaddingBottom() != searchBotPad) {
                streamListView.setPadding(left, searchTopPad, right, searchBotPad);
            }
            return;
        }

        int botPad = navBot + dp(82);
        if (inAllAppsMode) {
            int topP = dp(6);
            if (streamListView.getPaddingLeft() != left
                    || streamListView.getPaddingRight() != right
                    || streamListView.getPaddingTop() != topP
                    || streamListView.getPaddingBottom() != botPad) {
                streamListView.setPadding(left, topP, right, botPad);
            }
            return;
        }

        // 首页一体流模式：顶部时钟自然贴合状态栏下方，剩余留白由 NiagaraHeaderView 底部呼吸垫片动态控制
        int homeTopPad = dp(16);
        if (streamListView.getPaddingLeft() != left
                || streamListView.getPaddingRight() != right
                || streamListView.getPaddingTop() != homeTopPad
                || streamListView.getPaddingBottom() != botPad) {
            streamListView.setPadding(left, homeTopPad, right, botPad);
        }
        if (niagaraHeaderView == null) return;
        if (!prefs.getBoolean(K_ONE_HAND_GRAVITY, true)) {
            niagaraHeaderView.setGravitySpacerHeight(dp(16));
            return;
        }
        int listH = streamListView.getHeight();
        int listW = streamListView.getWidth() - left - right;
        if (listH <= 0 || listW <= 0) {
            niagaraHeaderView.setGravitySpacerHeight(dp(18));
            return;
        }
        int availH = listH - homeTopPad - botPad;
        int headerContentH = niagaraHeaderView.measureContentHeightWithoutSpacer(listW);
        float rowHeightPx = dp(56f * getRowSpacingMultiplier());
        int estRowsH = Math.round(streamRows.size() * rowHeightPx);
        int extraSpace = availH - headerContentH - estRowsH;

        int spacer;
        if (extraSpace <= dp(24)) {
            spacer = dp(12);
        } else if (niagaraHeaderView.hasPinnedWidgetsVisible() || niagaraHeaderView.isMediaVisible()) {
            spacer = Math.max(dp(14), Math.min(dp(26), Math.round(extraSpace * 0.20f)));
        } else {
            spacer = Math.max(dp(18), Math.min(Math.round(extraSpace * 0.62f), availH / 2));
            int skyMin = Math.round(getResources().getDisplayMetrics().heightPixels * 0.14f);
            spacer = Math.max(spacer, Math.min(skyMin, Math.min(extraSpace, availH / 2)));
        }
        niagaraHeaderView.setGravitySpacerHeight(spacer);
    }

    private void applyCoinButtonConfig() {
        if (coinButton == null) return;
        int act = prefs.getInt(K_COIN_TAP_ACTION, 1);
        if (act == 1) coinButton.setIconMode(NiagaraCoinButton.ICON_SEARCH);
        else if (act == 2) coinButton.setIconMode(NiagaraCoinButton.ICON_ASSIST);
        else coinButton.setIconMode(NiagaraCoinButton.ICON_RECENTS);
        coinButton.setUserHidden(act == 3);
    }

    private void openSystemCalendarApp() {
        try {
            Uri.Builder builder = CalendarContract.CONTENT_URI.buildUpon().appendPath("time");
            ContentUris.appendId(builder, System.currentTimeMillis());
            Intent i = new Intent(Intent.ACTION_VIEW, builder.build());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (startIntentSafely(i)) return;
        } catch (Throwable ignored) {}
        Intent fallback = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR);
        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startIntentSafely(fallback);
    }

    private void refreshHomeWidgets() {
        if (niagaraHeaderView == null || widgetHelper == null) return;
        LinearLayout widgetsBox = niagaraHeaderView.getWidgetsContainer();
        if (inAllAppsMode || searchActive) {
            widgetsBox.setVisibility(View.GONE);
            return;
        }
        widgetHelper.populateWidgets(this, prefs, widgetsBox, theme, dpUnit, (widget, info) -> {
            String label = info.loadLabel(getPackageManager());
            showSingleChoiceDialog("微件设置 · " + label,
                    new String[]{"紧凑高度 (96dp)", "标准高度 (136dp)", "宽展高度 (196dp)", "移除此微件"},
                    1, w -> {
                        if (w == 0) widgetHelper.updateWidgetHeight(prefs, widget.id, 96);
                        else if (w == 1) widgetHelper.updateWidgetHeight(prefs, widget.id, 136);
                        else if (w == 2) widgetHelper.updateWidgetHeight(prefs, widget.id, 196);
                        else if (w == 3) widgetHelper.removeWidget(prefs, widget.id);
                        refreshHomeWidgets();
                    });
        });
        applyOneHandedListPadding();
    }

    // ---------- 灵动搜索过渡（220ms 完整执行：壁纸景深 + Header 平滑淡出 + 圆钮柔和缩隐 + 搜索栏滑升） ----------
    private static final long SEARCH_TRANSITION_MS = 220L;
    private float searchTransitionProgress = 0f;
    private boolean searchTransitionTargetOn = false;
    private ValueAnimator searchTransitionAnim;

    public void updateSearchTransition(float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        searchTransitionProgress = p;
        if (backdropView != null) backdropView.setSearchTransitionProgress(p);
        if (niagaraHeaderView != null) niagaraHeaderView.applySearchFadeProgress(p);
        if (coinButton != null) coinButton.applySearchTransition(p);
        if (searchBarCard != null && searchBarCard.getVisibility() == View.VISIBLE) {
            searchBarCard.setAlpha(p);
            float baseLift = Build.VERSION.SDK_INT >= 30 ? -currentImeLiftPx : 0f;
            searchBarCard.setTranslationY(baseLift + (1f - p) * dp(18));
        }
    }

    private void animateSearchTransition(final boolean on) {
        if (on == searchTransitionTargetOn && searchTransitionAnim == null
                && Math.abs(searchTransitionProgress - (on ? 1f : 0f)) < 0.001f) {
            return;
        }
        searchTransitionTargetOn = on;
        ValueAnimator prevAnim = searchTransitionAnim;
        searchTransitionAnim = null;
        if (prevAnim != null) {
            prevAnim.cancel();
        }
        if (on && searchBarCard != null) {
            searchBarCard.setVisibility(View.VISIBLE);
            searchBarCard.bringToFront();
        }
        if (!on && !inAllAppsMode && niagaraHeaderView != null) {
            niagaraHeaderView.setVisibility(View.VISIBLE);
        }
        updateSearchTransition(searchTransitionProgress);
        final ValueAnimator anim = ValueAnimator.ofFloat(searchTransitionProgress, on ? 1f : 0f);
        anim.setDuration(SEARCH_TRANSITION_MS);
        anim.setInterpolator(searchEase);
        anim.addUpdateListener(va -> updateSearchTransition((float) va.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (searchTransitionAnim != anim) return;
                searchTransitionAnim = null;
                if (niagaraHeaderView != null) {
                    if (searchActive || inAllAppsMode) {
                        niagaraHeaderView.setVisibility(View.GONE);
                    } else {
                        niagaraHeaderView.setVisibility(View.VISIBLE);
                        niagaraHeaderView.resetSearchFade();
                    }
                }
                if (searchBarCard != null && !searchActive) {
                    searchBarCard.setVisibility(View.GONE);
                    searchBarCard.setAlpha(1f);
                    searchBarCard.setTranslationY(0f);
                }
            }
        });
        searchTransitionAnim = anim;
        anim.start();
    }

    private void updateFirstPageExtrasVisibility() {
        boolean homeOnly = !inAllAppsMode && !searchActive;
        if (niagaraHeaderView != null) {
            if (homeOnly) {
                niagaraHeaderView.setVisibility(View.VISIBLE);
                if (!searchTransitionTargetOn && searchTransitionAnim == null) {
                    niagaraHeaderView.resetSearchFade();
                }
                refreshStickyNotePill();
                refreshCalendarAgenda();
                updateMediaCardUi();
                refreshHomeWidgets();
            } else if (inAllAppsMode && !searchActive) {
                niagaraHeaderView.setVisibility(View.GONE);
            }
        }
        animateSearchTransition(searchActive);
        if (streamListView != null) {
            streamListView.setVisibility(View.VISIBLE);
            streamListView.setStackFromBottom(searchActive);
            applyOneHandedListPadding();
        }
        applySearchBarInsets();
        applyCoinButtonConfig();
        if (rightWaveBar != null) {
            rightWaveBar.setBackSwipePreferred(inAllAppsMode || searchActive);
        }
        if (leftGhostWaveBar != null) {
            leftGhostWaveBar.setBackSwipePreferred(inAllAppsMode || searchActive);
            leftGhostWaveBar.setVisibility(searchActive ? View.GONE : View.VISIBLE);
        }
    }

    private LinearLayout buildSearchBarCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(theme.glassCard(dpUnit, 22));
        box.setPadding(dp(14), dp(10), dp(12), dp(10));
        box.setVisibility(View.GONE);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        VectorGlyphView searchIc = new VectorGlyphView(this, VectorGlyphView.IC_SEARCH, theme.accent, dpUnit);
        LinearLayout.LayoutParams sicLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        sicLp.rightMargin = dp(10);
        inputRow.addView(searchIc, sicLp);

        searchInput = new EditText(this);
        searchInput.setHint("搜索应用、算式或网页…");
        searchInput.setHintTextColor((theme.textSecondary & 0x00FFFFFF) | 0x88000000);
        searchInput.setTextColor(theme.textPrimary);
        searchInput.setTypeface(typeface);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(15.2f));
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setPadding(0, dp(4), 0, dp(4));
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        inputRow.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout pasteWrap = new FrameLayout(this);
        pasteWrap.addView(new VectorGlyphView(this, VectorGlyphView.IC_CLIPBOARD, theme.textSecondary, dpUnit),
                new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        pasteWrap.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence clip = cm.getPrimaryClip().getItemAt(0).getText();
                if (clip != null && clip.length() > 0) {
                    searchInput.setText(clip.toString().trim());
                    searchInput.setSelection(searchInput.getText().length());
                    return;
                }
            }
            Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
        });
        pasteWrap.setVisibility(View.GONE);
        searchPasteBtn = pasteWrap;
        inputRow.addView(pasteWrap, new LinearLayout.LayoutParams(dp(34), dp(34)));

        FrameLayout closeWrap = new FrameLayout(this);
        closeWrap.addView(new VectorGlyphView(this, VectorGlyphView.IC_CLOSE, theme.textSecondary, dpUnit),
                new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER));
        closeWrap.setOnClickListener(v -> {
            if (searchInput.getText().length() > 0) {
                searchInput.setText("");
            } else {
                closeInstantSearch();
            }
        });
        inputRow.addView(closeWrap, new LinearLayout.LayoutParams(dp(34), dp(34)));
        box.addView(inputRow);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressSearchTextChange) return;
                updateSearchPasteVisibility();
                rebuildStreamRows();
            }
        });

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean go = actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
            if (go) {
                return executeBestSearchResult();
            }
            return false;
        });

        return box;
    }

    private void updateSearchPasteVisibility() {
        if (searchPasteBtn == null) return;
        boolean emptyQuery = searchInput == null || searchInput.getText().length() == 0;
        boolean hasTextClip = false;
        if (emptyQuery) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                android.content.ClipDescription desc = cm.getPrimaryClipDescription();
                hasTextClip = desc != null && (desc.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_PLAIN)
                        || desc.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_HTML));
            }
        }
        searchPasteBtn.setVisibility(hasTextClip ? View.VISIBLE : View.GONE);
    }

    /** 回车智能执行最底端（距离拇指最近）的首个有效搜索结果：计算复制 / 应用启动 / 快捷方式 / 网页搜索。 */
    private boolean executeBestSearchResult() {
        for (int i = streamRows.size() - 1; i >= 0; i--) {
            StreamRow r = streamRows.get(i);
            if (r.type == StreamRow.TYPE_CALC_RESULT) {
                copyToClipboard(r.text);
                return true;
            }
            if (r.type == StreamRow.TYPE_SHORTCUT_RESULT && r.shortcut != null) {
                startSearchShortcut(r.shortcut, r.app);
                return true;
            }
            if (r.app != null) {
                launchApp(r.app);
                return true;
            }
            if (r.type == StreamRow.TYPE_WEB_SEARCH && r.text != null && !r.text.isEmpty()) {
                openWebSearch(r.text);
                return true;
            }
        }
        String raw = searchInput != null ? searchInput.getText().toString().trim() : "";
        if (!raw.isEmpty()) {
            openWebSearch(raw);
            return true;
        }
        return false;
    }

    private String getCurrentSearchEngineName() {
        int idx = Math.max(0, Math.min(SEARCH_ENGINE_NAMES.length - 1, prefs.getInt(K_SEARCH_ENGINE, 0)));
        return SEARCH_ENGINE_NAMES[idx];
    }

    private void openWebSearch(String query) {
        if (query == null || query.trim().isEmpty()) return;
        int idx = Math.max(0, Math.min(SEARCH_ENGINE_URLS.length - 1, prefs.getInt(K_SEARCH_ENGINE, 0)));
        String url = SEARCH_ENGINE_URLS[idx] + Uri.encode(query.trim());
        startIntentSafely(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        closeInstantSearch();
    }

    private void startSearchShortcut(ShortcutInfo sc, AppEntry owner) {
        try {
            launcherApps.startShortcut(sc, null, null);
            hideSoftKeyboard();
            uiHandler.postDelayed(() -> { if (searchActive) closeInstantSearch(); }, 350);
        } catch (Throwable t) {
            if (owner != null) launchApp(owner);
        }
    }

    private void openInstantSearch() {
        if (!searchActive) {
            searchActive = true;
            searchBarCard.setVisibility(View.VISIBLE);
            searchBarCard.bringToFront();
            updateSearchPasteVisibility();
            updateFirstPageExtrasVisibility();
            rebuildStreamRows();
            if (streamListView != null && streamListView.getCount() > 0) {
                streamListView.setSelection(streamListView.getCount() - 1);
            }
            animateStreamListTransition();
        }
        searchInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeInstantSearch() {
        if (!searchActive) return;
        cooldownWaveBars();
        stopListFlingAndResetTop();
        searchActive = false;
        hideSoftKeyboard();
        suppressSearchTextChange = true;
        searchInput.setText("");
        suppressSearchTextChange = false;
        updateFirstPageExtrasVisibility();
        rebuildStreamRows();
        stopListFlingAndResetTop();
        animateStreamListTransition();
    }

    private void quickLaunchRecentsOverview() {
        openSystemRecentsOverview();
    }

    private void openSystemRecentsOverview() {
        if (workspaceRoot != null) {
            workspaceRoot.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        }
        if (popupController != null && popupController.isShowing()) {
            popupController.dismiss(false);
        }
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) {
            currentSheetDialog.dismiss();
        }
        if (searchActive) {
            closeInstantSearch();
        } else {
            hideSoftKeyboard();
        }
        boolean ok = GestureLockService.openRecentsOverview();
        if (!ok) {
            promptAccessibilitySetup("一键系统多任务后台");
        }
    }

    private void refreshUsageRecentsAsync(final Runnable onDoneMainThread) {
        if (!isStarted || !RecentAppsTracker.hasUsageAccessPermission(this)) {
            if (onDoneMainThread != null) onDoneMainThread.run();
            return;
        }
        AppExecutors.execute(() -> {
            final Map<String, Long> fresh = RecentAppsTracker.queryUsageRecents(
                    MainActivity.this, System.currentTimeMillis());
            cachedUsageRecentsByPkg = fresh;
            if (onDoneMainThread != null) {
                uiHandler.post(onDoneMainThread);
            }
        });
    }

    private RecentAppsTracker.Snapshot buildRecentSnapshot() {
        Set<String> validKeys = new HashSet<>();
        Map<String, String> pkgToPrimaryKey = new HashMap<>();
        for (AppEntry a : allApps) {
            if (a == null || a.idKey == null || a == virtualSettingsApp) continue;
            validKeys.add(a.idKey);
            if (a.component != null && !a.isShortcut) {
                String pkg = a.component.getPackageName();
                if (!pkgToPrimaryKey.containsKey(pkg)) {
                    pkgToPrimaryKey.put(pkg, a.idKey);
                }
            }
        }
        Map<String, Long> usageTsByKey = new HashMap<>();
        Map<String, Long> pkgSnap = cachedUsageRecentsByPkg;
        if (pkgSnap != null && !pkgSnap.isEmpty()) {
            for (Map.Entry<String, Long> e : pkgSnap.entrySet()) {
                String idKey = pkgToPrimaryKey.get(e.getKey());
                if (idKey != null) {
                    usageTsByKey.put(idKey, e.getValue());
                }
            }
        }
        return RecentAppsTracker.computeSnapshot(
                prefsStore.getRecentKeys(),
                RecentAppsTracker.loadLocalTimestamps(prefs),
                usageTsByKey,
                RecentAppsTracker.loadDismissedTimestamps(prefs),
                RecentAppsTracker.loadLockedKeys(prefs),
                prefs.getString(RecentAppsTracker.K_LAST_CLOSED_KEY, ""),
                prefs.getLong(RecentAppsTracker.K_LAST_CLOSED_TS, 0L),
                validKeys,
                System.currentTimeMillis());
    }

    private void returnToHomeFavorites() {
        if (popupController != null) popupController.dismiss(false);
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) currentSheetDialog.dismiss();
        cooldownWaveBars();
        boolean needRebuild = searchActive || inAllAppsMode;
        if (searchActive) {
            searchActive = false;
            suppressSearchTextChange = true;
            searchInput.setText("");
            suppressSearchTextChange = false;
        }
        hideSoftKeyboard();
        uiHandler.removeCallbacks(clearHighlightTask);
        highlightedGroup = 0;
        inAllAppsMode = false;
        updateFirstPageExtrasVisibility();
        if (needRebuild) {
            rebuildStreamRows();
            animateStreamListTransition();
        }
        stopListFlingAndResetTop();
    }

    private void applyHeroStatusMetrics(LunarStatusEngine.DeviceMetrics dm) {
        if (dm == null) return;
        if (niagaraHeaderView != null) {
            String dateStr = headerDateFmt.format(new Date());
            niagaraHeaderView.updateDateLunar(dateStr, dm.lunarLine);
            niagaraHeaderView.updateMetrics(dm.batteryPct, dm.charging, dm.batteryTempC, dm.ramAvailGb);
        }
        refreshWeatherPill();
        refreshStickyNotePill();
    }

    private String getEffectiveWeatherSummary() {
        String locWeather = WeatherSyncEngine.getCachedSummary(this);
        if (locWeather != null && !locWeather.isEmpty()) return locWeather;
        String notifWeather = NotificationHubService.weatherSummary;
        if (notifWeather != null && !notifWeather.isEmpty()) return notifWeather;
        return "";
    }

    private void refreshWeatherPill() {
        if (niagaraHeaderView == null) return;
        niagaraHeaderView.updateWeather(getEffectiveWeatherSummary());
    }

    private void handleWeatherBarClick() {
        String cur = getEffectiveWeatherSummary();
        boolean hasLoc = WeatherSyncEngine.hasLocationPermission(this);
        if (!cur.isEmpty() || hasLoc) {
            if (hasLoc) {
                WeatherSyncEngine.fetchWeatherAsync(this, cur.isEmpty(), s -> refreshWeatherPill());
            }
            if (cur.isEmpty()) {
                Toast.makeText(this, "正在同步实时天气...", Toast.LENGTH_SHORT).show();
            } else {
                openSystemWeatherApp();
            }
            return;
        }
        showWeatherAuthSheet();
    }

    private void showWeatherAuthSheet() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText("开启首页实时天气", 18.5f, theme.textPrimary, true));
        TextView sub = makeText("授权定位后即可在首页顶部直接显示实时温度与天气图标，也可授权读取系统通知栏/流体云天气。", 12.5f, theme.textSecondary, false);
        sub.setPadding(0, dp(4), 0, dp(12));
        box.addView(sub);

        TextView locBtn = makeSheetButton("授权定位 · 直接显示实时天气（推荐）", () -> {
            dismiss.run();
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_WEATHER_LOC);
        });
        locBtn.setBackground(theme.solidAccentButton(dpUnit, 15));
        locBtn.setTextColor(0xFFFFFFFF);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.bottomMargin = dp(8);
        box.addView(locBtn, lp1);

        List<TextView> subBtns = new ArrayList<>();
        subBtns.add(makeSheetButton("授权通知读取", () -> {
            dismiss.run();
            startIntentSafely(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }));
        subBtns.add(makeSheetButton("打开系统天气", () -> {
            dismiss.run();
            openSystemWeatherApp();
        }));
        addGridButtons(box, subBtns, 2);

        holder[0] = showBottomSheetDialog(box);
    }

    private void openSystemWeatherApp() {
        PendingIntent pi = NotificationHubService.weatherIntent;
        if (sendPendingIntentWithBal(pi)) return;
        String cachedPkg = NotificationHubService.weatherPackage;
        if (cachedPkg != null && !cachedPkg.isEmpty()) {
            Intent i = getPackageManager().getLaunchIntentForPackage(cachedPkg);
            if (i != null && startIntentSafely(i)) return;
        }
        String[] weatherPkgs = new String[]{
            "com.coloros.weather2",
            "com.coloros.weather",
            "com.heytap.weather",
            "com.oppo.weather",
            "com.oneplus.weather",
            "com.miui.weather2",
            "com.huawei.android.totemweather",
            "com.sec.android.daemonapp",
            "com.moji.mjweather",
            "com.caiyun.weather",
            "com.sina.weather"
        };
        PackageManager pm = getPackageManager();
        for (String pkg : weatherPkgs) {
            try {
                Intent launch = pm.getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (startIntentSafely(launch)) return;
                }
            } catch (Throwable ignored) {}
        }
        for (AppEntry a : allApps) {
            if (a.label != null && (a.label.contains("天气") || a.label.toLowerCase(Locale.ROOT).contains("weather"))) {
                launchApp(a);
                return;
            }
        }
        Toast.makeText(this, "未检测到系统天气应用，开启通知使用权可自动同步天气信息", Toast.LENGTH_SHORT).show();
    }

    private void refreshHeroStatusWidgets() {
        AppExecutors.getInstance().computation().execute(() -> {
            final LunarStatusEngine.DeviceMetrics dm = LunarStatusEngine.readMetrics(MainActivity.this);
            uiHandler.post(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    applyHeroStatusMetrics(dm);
                }
            });
        });
    }

    private void refreshStickyNotePill() {
        if (niagaraHeaderView == null) return;
        String note = prefs.getString(K_STICKY_NOTE, "").trim();
        niagaraHeaderView.updateStickyNote(note);
        applyOneHandedListPadding();
    }

    private void styleGlassEditText(EditText input, String hint) {
        input.setHint(hint);
        input.setTextColor(theme.textPrimary);
        input.setHintTextColor((theme.textSecondary & 0x00FFFFFF) | 0x80000000);
        input.setTypeface(typeface);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(15f));
        input.setBackground(theme.sheetTileCard(dpUnit, 14));
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
    }

    private void promptEditStickyNote() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText("桌面速记便签", 18f, theme.textPrimary, true));
        TextView sub = makeText("写下一句话备忘、取件码或今日待办（留空即可隐藏首页便签条）", 12.2f, theme.textSecondary, false);
        sub.setPadding(0, dp(3), 0, dp(10));
        box.addView(sub);

        final EditText input = new EditText(this);
        styleGlassEditText(input, "例如：取件码 5-2-3018 / 下午 3 点开会");
        input.setText(prefs.getString(K_STICKY_NOTE, ""));
        input.setSingleLine(false);
        input.setMaxLines(3);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<TextView> btns = new ArrayList<>();
        btns.add(makeSheetButton("清空隐藏", () -> {
            prefs.edit().remove(K_STICKY_NOTE).apply();
            refreshStickyNotePill();
            dismiss.run();
        }));
        TextView saveBtn = makeSheetButton("保存便签", () -> {
            prefs.edit().putString(K_STICKY_NOTE, input.getText().toString().trim()).apply();
            refreshStickyNotePill();
            dismiss.run();
        });
        saveBtn.setBackground(theme.solidAccentButton(dpUnit, 14));
        saveBtn.setTextColor(0xFFFFFFFF);
        btns.add(saveBtn);
        addGridButtons(box, btns, 2);

        holder[0] = showBottomSheetDialog(box);
    }

    private View buildStatusMetricTile(String label, String mainValue, String subValue, int progressPct, int barColor) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(theme.sheetTileCard(dpUnit, 18));
        tile.setPadding(dp(13), dp(12), dp(13), dp(12));

        TextView lbTv = makeText(label, 12f, theme.textSecondary, false);
        lbTv.setSingleLine(true);
        tile.addView(lbTv);

        TextView mainTv = makeText(mainValue, 16.5f, theme.textPrimary, true);
        mainTv.setSingleLine(true);
        mainTv.setEllipsize(TextUtils.TruncateAt.END);
        mainTv.setPadding(0, dp(3), 0, dp(6));
        tile.addView(mainTv);

        LinearLayout trackRow = new LinearLayout(this);
        trackRow.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(theme.isLight ? 0x1A141824 : 0x26FFFFFF);
        trackBg.setCornerRadius(dp(3f));
        trackRow.setBackground(trackBg);

        int clamped = Math.max(4, Math.min(100, progressPct));
        View fill = new View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(barColor);
        fillBg.setCornerRadius(dp(3f));
        fill.setBackground(fillBg);
        trackRow.addView(fill, new LinearLayout.LayoutParams(0, dp(5), clamped));
        if (clamped < 100) {
            trackRow.addView(new View(this), new LinearLayout.LayoutParams(0, dp(5), 100 - clamped));
        }
        tile.addView(trackRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(5)));

        TextView subTv = makeText(subValue, 11.2f, theme.textSecondary, false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setPadding(0, dp(6), 0, 0);
        tile.addView(subTv);

        return tile;
    }

    private void showDeviceStatusDialog() {
        int totalLaunches = 0;
        for (Integer c : prefsStore.getLaunchCountsMap().values()) {
            if (c != null) totalLaunches += c;
        }
        final LunarStatusEngine.DeviceMetrics dm = LunarStatusEngine.readMetrics(this);
        final int favCount = prefsStore.getFavs().size();
        final int appCount = allApps.size();

        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        LinearLayout hdrRow = new LinearLayout(this);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleTv = makeText("本机实时状态", 18f, theme.textPrimary, true);
        hdrRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(hdrRow);

        String lunarInfoText = (dm.lunarLine == null || dm.lunarLine.isEmpty() || dm.lunarLine.equals(dm.greeting))
                ? dm.greeting : (dm.greeting + " · " + dm.lunarLine);
        TextView lunarTv = makeText(lunarInfoText, 12.8f, theme.textSecondary, false);
        lunarTv.setPadding(0, dp(4), 0, dp(10));
        box.addView(lunarTv);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        View batTile = buildStatusMetricTile(
                "电池与温度",
                dm.batteryPct + "% · " + (dm.charging ? "充电中" : "放电中"),
                String.format(Locale.ROOT, "%.1f°C · %d mV", dm.batteryTempC, dm.batteryVoltMv),
                dm.batteryPct,
                dm.batteryPct >= 25 ? 0xFF10B981 : 0xFFF59E0B);
        View ramTile = buildStatusMetricTile(
                "运行内存 (RAM)",
                "占用 " + dm.ramUsedPct + "%",
                String.format(Locale.ROOT, "可用 %.1fG / 共 %.1fG", dm.ramAvailGb, dm.ramTotalGb),
                dm.ramUsedPct,
                0xFF6366F1);
        LinearLayout.LayoutParams t1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        t1Lp.rightMargin = dp(8);
        row1.addView(batTile, t1Lp);
        row1.addView(ramTile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = dp(8);
        View romTile = buildStatusMetricTile(
                "本机存储空间",
                String.format(Locale.ROOT, "剩余 %.1f GB", dm.storageFreeGb),
                String.format(Locale.ROOT, "已用 %d%% / 共 %.1fG", dm.storageUsedPct, dm.storageTotalGb),
                dm.storageUsedPct,
                0xFF8B5CF6);
        int favRatio = appCount > 0 ? Math.min(100, Math.max(12, favCount * 100 / Math.min(20, appCount))) : 35;
        View statTile = buildStatusMetricTile(
                "桌面应用统计",
                "共 " + appCount + " 个应用",
                "常用 " + favCount + " 个 · 累计启动 " + totalLaunches + " 次",
                favRatio,
                theme.accent);
        LinearLayout.LayoutParams t2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        t2Lp.rightMargin = dp(8);
        row2.addView(romTile, t2Lp);
        row2.addView(statTile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row2, r2Lp);

        List<TextView> actions = new ArrayList<>();
        actions.add(makeSheetButton("桌面便签", () -> {
            dismiss.run();
            promptEditStickyNote();
        }));
        TextView okBtn = makeSheetButton("完成", dismiss);
        okBtn.setBackground(theme.solidAccentButton(dpUnit, 14));
        okBtn.setTextColor(0xFFFFFFFF);
        actions.add(okBtn);
        addGridButtons(box, actions, 2);

        holder[0] = showBottomSheetDialog(box);
    }

    // ---------- 统一 PopupCardController 宿主桥接 ----------
    private PopupCardController createPopupController() {
        return new PopupCardController(new PopupCardController.Host() {
            @Override public Activity getActivity() { return MainActivity.this; }
            @Override public FrameLayout getWorkspaceRoot() { return workspaceRoot; }
            @Override public View[] getBlurTargets() {
                return blurSceneContainer != null
                        ? new View[]{blurSceneContainer}
                        : new View[]{workspaceMainColumn, backdropView};
            }
            @Override public void onPopupVisibilityChanged(boolean showing) {
                if (showing) {
                    if (coinButton != null && coinButton.getVisibility() == View.VISIBLE) {
                        coinButton.animate().cancel();
                        coinButton.setClickable(false);
                        coinButton.animate().alpha(0f).scaleX(0.88f).scaleY(0.88f)
                                .setDuration(110L).withLayer()
                                .withEndAction(() -> coinButton.setVisibility(View.INVISIBLE))
                                .start();
                    }
                } else {
                    if (coinButton != null) {
                        coinButton.animate().cancel();
                        coinButton.setClickable(true);
                        coinButton.applySearchTransition(searchTransitionProgress);
                        if (coinButton.getVisibility() == View.VISIBLE) {
                            float targetAlpha = coinButton.getAlpha();
                            float targetScale = coinButton.getScaleX();
                            coinButton.setAlpha(0f);
                            coinButton.setScaleX(targetScale * 0.9f);
                            coinButton.setScaleY(targetScale * 0.9f);
                            coinButton.animate().alpha(targetAlpha).scaleX(targetScale).scaleY(targetScale)
                                    .setDuration(150L).withLayer().start();
                        }
                    }
                }
            }
            @Override public AuroraTheme getThemeObj() { return theme; }
            @Override public Typeface getTypeface() { return typeface; }
            @Override public float getDp() { return dpUnit; }
            @Override public float sp(float size) { return MainActivity.this.sp(size); }
            @Override public int getTopInsetPx() { return currentTopInsetPx; }
            @Override public int getNavBottomPx() { return currentNavBottomPx; }
            @Override public Drawable getAppIcon(AppEntry app) { return getShapedIcon(app); }
            @Override public View findRowIconView(View rowView) { return MainActivity.this.findRowIconView(rowView); }
            @Override public boolean isFavorite(AppEntry app) { return app != null && prefsStore.isFavorite(app.idKey); }
            @Override public int getNotifDisplayMode() { return prefsStore.getNotifDisplayMode(); }
            @Override public boolean isVirtualSettingsApp(AppEntry app) { return app == virtualSettingsApp; }
            @Override public List<ShortcutInfo> queryPopupShortcuts(AppEntry app) { return MainActivity.this.queryPopupShortcuts(app); }
            @Override public Drawable loadShortcutIcon(ShortcutInfo sc) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && launcherApps != null && sc != null) {
                        return launcherApps.getShortcutIconDrawable(sc, getResources().getDisplayMetrics().densityDpi);
                    }
                } catch (Throwable ignored) {}
                return null;
            }
            @Override public void startPopupShortcut(ShortcutInfo sc, AppEntry app) { MainActivity.this.startPopupShortcut(sc, app); }
            @Override public void launchApp(AppEntry app, View sourceView) { MainActivity.this.launchApp(app, sourceView); }
            @Override public void toggleFavorite(AppEntry app) { toggleFavoriteQuickly(app); }
            @Override public void openRenameApp(AppEntry app) { promptRenameApp(app); }
            @Override public void openCustomAppIcon(AppEntry app) { showCustomAppIconDialog(app); }
            @Override public void openAppDetails(AppEntry app) {
                if (app == null || app.component == null) return;
                try {
                    launcherApps.startAppDetailsActivity(app.component, app.user, null, null);
                } catch (Throwable ignored) {}
            }
            @Override public void hideApp(AppEntry app) {
                if (app == null) return;
                List<String> hid = prefsStore.getHiddenList();
                if (!hid.contains(app.idKey)) hid.add(app.idKey);
                prefsStore.saveHidden(hid);
                List<String> favs = prefsStore.getFavs();
                favs.remove(app.idKey);
                prefsStore.saveFavs(favs);
                rebuildStreamRows();
                Toast.makeText(MainActivity.this, "已隐藏，可在控制中心恢复", Toast.LENGTH_SHORT).show();
            }
            @Override public void uninstallApp(AppEntry app) {
                if (app == null || app.component == null) return;
                Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.component.getPackageName()));
                if (app.user != null) i.putExtra(Intent.EXTRA_USER, app.user);
                startIntentSafely(i);
            }
            @Override public void openAddAppToFolder(AppEntry app) { promptAddAppToFolder(app); }
            @Override public void openControlCenter() { openControlCenterSheet(); }
            @Override public void hideSoftKeyboard() { MainActivity.this.hideSoftKeyboard(); }
            @Override public List<AppEntry> getAppPopupChildren(AppEntry parent) { return MainActivity.this.getAppPopupChildren(parent); }
            @Override public void openEditAppPopupChildren(AppEntry parent) { promptEditAppPopupChildren(parent); }
            @Override public void removeAppPopupChild(AppEntry parent, AppEntry child) { MainActivity.this.removeAppPopupChild(parent, child); }
            @Override public JSONObject getFolderJson(int folderIdx) { return getFoldersArray().optJSONObject(folderIdx); }
            @Override public AppEntry findAppByKey(String idKey) { return MainActivity.this.findAppByKey(idKey); }
            @Override public void openEditFolderApps(int folderIdx) { promptSelectFolderApps(folderIdx); }
            @Override public void openRenameFolder(int folderIdx) { promptRenameFolder(folderIdx); }
            @Override public void openReorderFolderApps(int folderIdx) { promptReorderFolderApps(folderIdx); }
            @Override public boolean toggleFolderTapLaunchFirst(int folderIdx) { return MainActivity.this.toggleFolderTapLaunchFirst(folderIdx); }
            @Override public void deleteFolder(int folderIdx) {
                JSONArray arr = getFoldersArray();
                if (folderIdx >= 0 && folderIdx < arr.length()) {
                    arr.remove(folderIdx);
                    saveFoldersArray(arr);
                }
            }
        });
    }

    // ---------- 双向应用/文件夹行手势与双击锁屏 ----------
    private float touchStartX, touchStartY;
    private int swipedRowPos = -1;
    private View swipedRowView = null;
    private boolean rowSwiping = false;
    private boolean rightRowSwiping = false;
    private boolean rightSwipeThresholdTicked = false;
    private boolean leftSwipeThresholdTicked = false;
    private int touchSlopPx = 0;
    private boolean touchDownOnAppRow = false;
    private boolean touchDownInHeader = false;
    private boolean touchDownInWaveEdge = false;
    private boolean touchDownOnCoin = false;
    private boolean touchDownInBottomNav = false;

    private boolean hasClearableNotification(AppEntry app) {
        if (app == null || app.component == null) return false;
        return NotificationHubService.hasClearableNotifications(app.component.getPackageName());
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (popupController != null && popupController.isShowing()) {
            return super.dispatchTouchEvent(ev);
        }
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            rightRowSwiping = false;
            rightSwipeThresholdTicked = false;
            leftSwipeThresholdTicked = false;
            touchDownInWaveEdge = false;
            touchDownOnCoin = false;
            touchDownInBottomNav = false;

            rowSwiping = false;
            swipedRowPos = -1;
            swipedRowView = null;
            touchDownOnAppRow = false;
            touchDownInHeader = false;
            touchStartX = ev.getRawX();
            touchStartY = ev.getRawY();

            int decorH = getWindow().getDecorView().getHeight();
            if (decorH > 0 && touchStartY > decorH - currentNavBottomPx - dp(24)) {
                // 底部系统导航手势安全区完全放行，确保上推直呼原生系统多任务后台零干扰
                touchDownInBottomNav = true;
                return super.dispatchTouchEvent(ev);
            }

            if (streamListView != null) {
                int[] loc = new int[2];
                streamListView.getLocationOnScreen(loc);
                if (touchStartY < loc[1]) {
                    touchDownInHeader = true;
                }
                int w = getWindow().getDecorView().getWidth();
                int leftEdgeGuard = dp(20);
                int rightEdgeGuard = dp(44);
                boolean inWaveEdge = (touchStartX > w - rightEdgeGuard) || (touchStartX < leftEdgeGuard);
                touchDownInWaveEdge = inWaveEdge;
                if (!inWaveEdge
                        && (rightWaveBar == null || !rightWaveBar.isScrubbing())
                        && (leftGhostWaveBar == null || !leftGhostWaveBar.isScrubbing())) {
                    isWaveScrubbing = false;
                }

                // 按在悬浮圆钮上时豁免列表拦截，确保点击与四向手势 100% 灵敏
                if (coinButton != null && coinButton.getVisibility() == View.VISIBLE) {
                    int[] cLoc = new int[2];
                    coinButton.getLocationOnScreen(cLoc);
                    if (touchStartX >= cLoc[0] - dp(8) && touchStartX <= cLoc[0] + coinButton.getWidth() + dp(8)
                            && touchStartY >= cLoc[1] - dp(8) && touchStartY <= cLoc[1] + coinButton.getHeight() + dp(8)) {
                        touchDownOnCoin = true;
                        return super.dispatchTouchEvent(ev);
                    }
                }
                if (!inWaveEdge && !searchActive) {
                    int rawPos = streamListView.pointToPosition(
                            (int) (touchStartX - loc[0]), (int) (touchStartY - loc[1]));
                    int headerCount = streamListView.getHeaderViewsCount();
                    if (rawPos != AdapterView.INVALID_POSITION && rawPos < headerCount) {
                        touchDownInHeader = true;
                    } else if (rawPos != AdapterView.INVALID_POSITION) {
                        int pos = rawPos - headerCount;
                        if (pos >= 0 && pos < streamRows.size()) {
                            StreamRow row = streamRows.get(pos);
                            if (row.app != null || row.type == StreamRow.TYPE_FOLDER) {
                                View child = streamListView.getChildAt(rawPos - streamListView.getFirstVisiblePosition());
                                swipedRowPos = pos;
                                swipedRowView = child;
                                touchDownOnAppRow = true;

                                // 精确识别应用行右侧大片空白区为桌面空白，支持双击熄屏
                                if (row.app != null && child instanceof ViewGroup) {
                                    ViewGroup vg = (ViewGroup) child;
                                    if (vg.getChildCount() > 0) {
                                        View content = vg.getChildAt(0);
                                        int[] cLoc = new int[2];
                                        content.getLocationOnScreen(cLoc);
                                        if (touchStartX > cLoc[0] + content.getWidth() + dp(12)) {
                                            touchDownOnAppRow = false;
                                            swipedRowPos = -1;
                                            swipedRowView = null;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (touchDownInBottomNav) {
            return super.dispatchTouchEvent(ev);
        } else if (swipedRowPos >= 0) {
            StreamRow swipedRow = swipedRowPos < streamRows.size() ? streamRows.get(swipedRowPos) : null;
            // 1. 右滑统一触发 Pop-up（同时支持应用行与文件夹行）
            if (!(rowSwiping && !rightRowSwiping) && handleItemSwipeRight(swipedRowView, swipedRow, ev)) {
                return true;
            }
            // 2. 安全化左滑：仅当目标应用存在可清除未读通知时才清除通知，绝不误删常用
            AppEntry targetApp = (swipedRow != null) ? swipedRow.app : null;
            boolean canLeftClear = targetApp != null && targetApp != virtualSettingsApp && hasClearableNotification(targetApp);
            float dx = ev.getRawX() - touchStartX;
            float dy = ev.getRawY() - touchStartY;
            if (!rowSwiping && canLeftClear && action == MotionEvent.ACTION_MOVE
                    && -dx > dp(20) && -dx > Math.abs(dy) * 2.0f) {
                rowSwiping = true;
                leftSwipeThresholdTicked = false;
                if (streamListView != null) streamListView.requestDisallowInterceptTouchEvent(true);
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                if (gestureDetector != null) gestureDetector.onTouchEvent(cancel);
                cancel.recycle();
            }
            if (rowSwiping && !rightRowSwiping) {
                if (action == MotionEvent.ACTION_MOVE) {
                    if (swipedRowView != null) {
                        float clamped = Math.max(-dp(90), Math.min(0f, dx)) * 0.56f;
                        swipedRowView.setTranslationX(clamped);
                        if (!leftSwipeThresholdTicked && dx < -dp(56)) {
                            leftSwipeThresholdTicked = true;
                            swipedRowView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                        } else if (leftSwipeThresholdTicked && dx > -dp(46)) {
                            leftSwipeThresholdTicked = false;
                        }
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (swipedRowView != null) {
                        swipedRowView.animate().translationX(0f).setDuration(190).withLayer().start();
                    }
                    if (action == MotionEvent.ACTION_UP && targetApp != null && dx < -dp(56)) {
                        getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        String pkg = targetApp.component.getPackageName();
                        int cleared = NotificationHubService.cancelAllForPackage(pkg);
                        if (cleared > 0) {
                            Toast.makeText(this, "已清除「" + targetApp.label + "」" + cleared + " 条通知", Toast.LENGTH_SHORT).show();
                        }
                    }
                    rowSwiping = false;
                    leftSwipeThresholdTicked = false;
                    swipedRowPos = -1;
                }
                return true;
            }
        }
        if (gestureDetector != null) gestureDetector.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    /**
     * 列表项右滑直达 Pop-up：支持应用行与文件夹行；dx > touchSlop 且 dx > |dy|*2.0 极角隔离。
     */
    private boolean handleItemSwipeRight(View itemView, StreamRow row, MotionEvent event) {
        if (row == null || itemView == null) return false;
        if (row.app == null && row.type != StreamRow.TYPE_FOLDER) return false;
        int action = event.getActionMasked();
        float dx = event.getRawX() - touchStartX;
        float dy = event.getRawY() - touchStartY;

        if (!rightRowSwiping) {
            if (action != MotionEvent.ACTION_MOVE) return false;
            if (touchSlopPx <= 0) touchSlopPx = ViewConfiguration.get(this).getScaledTouchSlop();
            if (!(dx > touchSlopPx && dx > Math.abs(dy) * 2.0f)) return false;
            rightRowSwiping = true;
            rightSwipeThresholdTicked = false;
            rowSwiping = true;
            if (streamListView != null) streamListView.requestDisallowInterceptTouchEvent(true);
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            if (gestureDetector != null) gestureDetector.onTouchEvent(cancel);
            cancel.recycle();
        }

        if (action == MotionEvent.ACTION_MOVE) {
            itemView.setTranslationX(Math.max(0f, Math.min(dx * 0.42f, dp(48))));
            if (!rightSwipeThresholdTicked && dx > dp(56)) {
                rightSwipeThresholdTicked = true;
                itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            } else if (rightSwipeThresholdTicked && dx < dp(46)) {
                rightSwipeThresholdTicked = false;
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            itemView.animate().translationX(0f).setDuration(190).withLayer().start();
            boolean trigger = action == MotionEvent.ACTION_UP && dx > dp(56);
            rightRowSwiping = false;
            rightSwipeThresholdTicked = false;
            rowSwiping = false;
            swipedRowPos = -1;
            if (trigger && popupController != null) {
                getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                if (row.type == StreamRow.TYPE_FOLDER) {
                    popupController.showFolderPopup(itemView, row.folderIdx, false);
                } else {
                    popupController.showAppPopup(itemView, row.app, false);
                }
            }
            return true;
        }
        return true;
    }

    /** 弹层展示用快捷方式：仅启用项，按 rank 排序，至多 4 个。 */
    private List<ShortcutInfo> queryPopupShortcuts(AppEntry app) {
        List<ShortcutInfo> all = queryAppShortcuts(app);
        List<ShortcutInfo> out = new ArrayList<>();
        for (ShortcutInfo s : all) {
            if (s != null && s.isEnabled() && s.getShortLabel() != null) out.add(s);
        }
        try {
            Collections.sort(out, (a, b) -> Integer.compare(a.getRank(), b.getRank()));
        } catch (Throwable ignored) {}
        return out.size() > 4 ? new ArrayList<>(out.subList(0, 4)) : out;
    }

    private void startPopupShortcut(ShortcutInfo sc, AppEntry app) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1 || launcherApps == null) {
                throw new IllegalStateException("shortcuts unsupported");
            }
            UserHandle uh = sc.getUserHandle() != null ? sc.getUserHandle()
                    : (app.user != null ? app.user : Process.myUserHandle());
            launcherApps.startShortcut(sc.getPackage(), sc.getId(), null, null, uh);
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开该快捷方式", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleFavoriteQuickly(AppEntry app) {
        List<String> favs = prefsStore.getFavs();
        if (favs.contains(app.idKey)) {
            favs.remove(app.idKey);
            prefsStore.saveFavs(favs);
            Toast.makeText(this, "已移出常用应用：" + app.label, Toast.LENGTH_SHORT).show();
        } else {
            favs.add(app.idKey);
            prefsStore.saveFavs(favs);
            Toast.makeText(this, "已加入第一页常用应用：" + app.label, Toast.LENGTH_SHORT).show();
        }
        rebuildStreamRows();
    }

    private final GestureDetector.SimpleOnGestureListener screenGestureListener = new GestureDetector.SimpleOnGestureListener() {
        @Override
        public boolean onDoubleTapEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return false;
            if (searchActive || !prefs.getBoolean(K_DOUBLE_TAP_LOCK, true)) return false;
            if (touchDownOnAppRow || touchDownInHeader || touchDownOnCoin || touchDownInBottomNav) return false;
            int w = getWindow().getDecorView().getWidth();
            if (e.getRawX() > w - dp(44) || e.getRawX() < dp(20)) return false;
            long now = SystemClock.uptimeMillis();
            if (now - lastDoubleTapLock < 2000) return true;
            lastDoubleTapLock = now;
            uiHandler.postDelayed(MainActivity.this::triggerScreenLock, 50);
            return true;
        }

        @Override
        public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
            if (e1 == null || e2 == null || touchDownOnCoin || touchDownInBottomNav) return false;
            int w = getWindow().getDecorView().getWidth();
            int h = getWindow().getDecorView().getHeight();
            if (isWaveScrubbing || e1.getRawX() > w - dp(46) || e1.getRawX() < dp(20)) return false;
            if (h > 0 && e1.getRawY() > h - currentNavBottomPx - dp(24)) return false;

            float dy = e2.getY() - e1.getY();
            float dx = e2.getX() - e1.getX();

            if ((inAllAppsMode || searchActive) && !rowSwiping
                    && Math.abs(dx) > dp(64) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                returnToHomeFavorites();
                return true;
            }

            if (Math.abs(dy) < dp(52) || Math.abs(dy) < Math.abs(dx) * 1.35f) return false;

            if (dy > 0 && (isListAtTop() || touchDownInHeader)) {
                if (searchActive || inAllAppsMode) {
                    returnToHomeFavorites();
                    return true;
                }
                if (prefs.getBoolean(K_PULL_DOWN_SEARCH, true)) {
                    openInstantSearch();
                    return true;
                }
                expandSystemNotificationPanel();
                return true;
            }
            // 首页一体流：列表已到底（或单屏未满）时向上轻扫无缝进入全部应用，内容溢出时优先顺滑滚动首页流
            if (dy < 0 && !inAllAppsMode && !searchActive && isListAtBottom()) {
                switchStreamMode(true);
                return true;
            }
            return false;
        }
    };

    private boolean isListAtTop() {
        if (streamListView == null || streamListView.getChildCount() == 0) return true;
        return streamListView.getFirstVisiblePosition() == 0
                && streamListView.getChildAt(0).getTop() >= streamListView.getPaddingTop() - dp(2);
    }

    private boolean isListAtBottom() {
        if (streamListView == null || streamListView.getChildCount() == 0) return true;
        int lastVis = streamListView.getLastVisiblePosition();
        int total = streamListView.getCount();
        if (lastVis < total - 1) return false;
        View lastChild = streamListView.getChildAt(streamListView.getChildCount() - 1);
        return lastChild == null
                || lastChild.getBottom() <= streamListView.getHeight() - streamListView.getPaddingBottom() + dp(4);
    }

    private void triggerScreenLock() {
        if (GestureLockService.lockScreenNow()) return;
        promptAccessibilitySetup("双击锁屏");
    }

    private void expandSystemNotificationPanel() {
        try {
            Object sb = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb);
        } catch (Throwable t) {
            if (!GestureLockService.expandNotificationShade()) {
                promptAccessibilitySetup("单手下滑通知栏");
            }
        }
    }

    private void promptAccessibilitySetup(String featureName) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText(featureName + " · 辅助手势授权", 17.5f, theme.textPrimary, true));
        TextView msg = makeText(
                "请在「无障碍 → 已下载的应用」中开启「流光桌面 · 手势双击锁屏与通知栏」。\n\n"
                + "• 该服务 100% 本地运行，仅执行系统多任务、锁屏与拉开通知栏动作，后台零窗口唤醒。\n"
                + "• 如遇系统提示“受限制的设置”，请先点下方「解除受限设置」→ 右上角 ⋮ → 允许受限制的设置。",
                13f, theme.textSecondary, false);
        msg.setPadding(0, dp(8), 0, dp(12));
        box.addView(msg);

        List<TextView> btns = new ArrayList<>();
        btns.add(makeSheetButton("解除受限设置", () -> {
            dismiss.run();
            startIntentSafely(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
            Toast.makeText(this, "请点右上角 ⋮ → 允许受限制的设置", Toast.LENGTH_LONG).show();
        }));
        TextView goBtn = makeSheetButton("去开启无障碍", () -> {
            dismiss.run();
            String cn = new ComponentName(this, GestureLockService.class).flattenToString();
            Intent i = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                    .putExtra(Intent.EXTRA_COMPONENT_NAME, cn);
            if (!startIntentSafely(i)) startIntentSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        goBtn.setBackground(theme.solidAccentButton(dpUnit, 14));
        goBtn.setTextColor(0xFFFFFFFF);
        btns.add(goBtn);
        addGridButtons(box, btns, 2);

        holder[0] = showBottomSheetDialog(box);
    }

    // ---------- 应用读取与构建 ----------
    private long getUserSerial(UserHandle u) {
        Long s = serialCache.get(u);
        if (s == null) {
            s = userManager.getSerialNumberForUser(u);
            serialCache.put(u, s);
            userCache.put(s, u);
        }
        return s;
    }

    private UserHandle getUserBySerial(long serial) {
        UserHandle u = userCache.get(serial);
        if (u == null) {
            u = userManager.getUserForSerialNumber(serial);
            if (u != null) {
                userCache.put(serial, u);
                serialCache.put(u, serial);
            }
        }
        return u;
    }

    private AppEntry buildAppEntry(ComponentName comp, UserHandle user, String rawLabel) {
        AppEntry a = new AppEntry();
        a.component = comp;
        a.user = user;
        a.userSerial = getUserSerial(user);
        a.isClone = !user.equals(Process.myUserHandle());
        a.idKey = comp.flattenToShortString() + "@" + a.userSerial;
        a.rawLabel = rawLabel;

        String customAlias = prefsStore != null ? prefsStore.getAlias(a.idKey) : "";
        if (!customAlias.isEmpty()) {
            a.label = customAlias;
        } else {
            a.label = a.isClone ? (rawLabel + " ²") : rawLabel;
        }
        String[] keys = PinyinEngine.buildSearchKeys(a.label);
        a.fullPy = keys[0];
        a.iniPy = keys[1];
        a.t9Digits = keys[2];
        a.t9Full = keys[3];
        a.groupChar = PinyinEngine.groupLetter(a.label);
        return a;
    }

    private AppEntry buildShortcutAppEntry(ShortcutInfo sc, UserHandle user) {
        if (sc == null) return null;
        CharSequence raw = sc.getShortLabel();
        if (raw == null || raw.length() == 0) raw = sc.getLongLabel();
        if (raw == null || raw.length() == 0) raw = sc.getId();
        String name = raw.toString().trim();
        AppEntry a = new AppEntry();
        a.component = sc.getActivity() != null ? sc.getActivity() : new ComponentName(sc.getPackage(), sc.getId());
        a.user = user;
        a.userSerial = getUserSerial(user);
        a.isClone = false;
        a.isShortcut = true;
        a.shortcutInfo = sc;
        a.idKey = "shortcut:" + sc.getPackage() + ":" + sc.getId() + "@" + a.userSerial;
        a.rawLabel = name;
        a.label = name;
        String[] keys = PinyinEngine.buildSearchKeys(a.label);
        a.fullPy = keys[0];
        a.iniPy = keys[1];
        a.t9Digits = keys[2];
        a.t9Full = keys[3];
        a.groupChar = PinyinEngine.groupLetter(a.label);
        try {
            int dpi = getResources().getDisplayMetrics().densityDpi;
            Drawable d = null;
            try {
                d = launcherApps.getShortcutIconDrawable(sc, dpi);
            } catch (Throwable ignored) {}
            if (d == null) {
                try {
                    d = launcherApps.getShortcutBadgedIconDrawable(sc, dpi);
                } catch (Throwable ignored) {}
            }
            a.rawIcon = d;
        } catch (Throwable ignored) {}
        shapeIconInBg(a);
        return a;
    }

    private void sortAppList(List<AppEntry> list) {
        final Map<String, Integer> usage = prefsStore != null ? prefsStore.getLaunchCountsMap() : Collections.<String, Integer>emptyMap();
        Collections.sort(list, (x, y) -> {
            int gx = WAVE_SYMBOLS.indexOf(x.groupChar);
            int gy = WAVE_SYMBOLS.indexOf(y.groupChar);
            if (gx != gy) return gx - gy;
            Integer uxObj = usage.get(x.idKey);
            Integer uyObj = usage.get(y.idKey);
            int ux = uxObj != null ? uxObj : 0;
            int uy = uyObj != null ? uyObj : 0;
            if (ux != uy) return uy - ux;
            int c = x.fullPy.compareTo(y.fullPy);
            return c != 0 ? c : x.label.compareTo(y.label);
        });
    }

    private void loadInstalledAppsAsync() {
        if (isLoadingApps) {
            pendingReloadApps = true;
            return;
        }
        isLoadingApps = true;
        final Map<String, AppEntry> existingMap = new HashMap<>(allApps.size() * 2);
        for (AppEntry a : allApps) {
            if (a != null && a.idKey != null) existingMap.put(a.idKey, a);
        }
        final AuroraTheme activeTheme = theme;

        AppExecutors.getInstance().computation().execute(() -> {
            Process.setThreadPriority(ColorOsBackgroundPolicy.clampThreadPriority(Process.THREAD_PRIORITY_BACKGROUND));
            final List<AppEntry> loaded = new ArrayList<>();
            try {
                for (UserHandle u : launcherApps.getProfiles()) {
                    for (LauncherActivityInfo info : launcherApps.getActivityList(null, u)) {
                        String pkg = info.getComponentName().getPackageName();
                        if (getPackageName().equals(pkg)) continue;
                        CharSequence lb = info.getLabel();
                        AppEntry a = buildAppEntry(
                                info.getComponentName(), u, lb == null ? pkg : lb.toString().trim());
                        AppEntry old = existingMap.get(a.idKey);
                        int expectedSig = iconShaper != null
                                ? iconShaper.computeCurrentSignature(a.idKey, activeTheme) : -1;
                        if (old != null && old.shapedIcon != null && old.shapedMode == expectedSig) {
                            a.rawIcon = old.rawIcon;
                            a.shapedIcon = old.shapedIcon;
                            a.shapedMode = old.shapedMode;
                        } else {
                            try { a.rawIcon = info.getBadgedIcon(0); } catch (Throwable ignored) {}
                            shapeIconInBg(a);
                        }
                        loaded.add(a);
                    }
                }
            } catch (Throwable ignored) {}

            // 读取系统已固化到桌面的 Pinned Shortcuts（仅用户固定快捷方式与 PWA）
            try {
                if (launcherApps.hasShortcutHostPermission()) {
                    for (UserHandle u : launcherApps.getProfiles()) {
                        LauncherApps.ShortcutQuery sq = new LauncherApps.ShortcutQuery();
                        sq.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
                        List<ShortcutInfo> pinned = launcherApps.getShortcuts(sq, u);
                        if (pinned != null) {
                            for (ShortcutInfo sc : pinned) {
                                if (sc == null || !sc.isPinned()) continue;
                                AppEntry sa = buildShortcutAppEntry(sc, u);
                                if (sa != null) loaded.add(sa);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}

            injectXiaoBuIfAvailable(loaded);
            sortAppList(loaded);

            // Stage 1: 立即将主应用列表上屏，冷启动首帧零等待快捷方式全量扫描
            uiHandler.post(() -> {
                isLoadingApps = false;
                allApps.clear();
                allApps.addAll(loaded);
                rebuildAllAppsIndex();
                availableLetters.clear();
                letterTopPreview.clear();
                letterTopApp.clear();
                autoPopulateInitialFavoritesIfEmpty();
                rebuildStreamRows();
                writeDiskAppCache();
                if (pendingReloadApps) {
                    pendingReloadApps = false;
                    loadInstalledAppsAsync();
                }
            });

            // Stage 2: 后台异步预索引应用内快捷方式 + 扫描浏览器 WebAPK 独立 PWA，完全不阻塞首屏
            final List<ShortcutSearchEntry> shortcutEntries = new ArrayList<>();
            final List<AppEntry> webApks = new ArrayList<>();
            try {
                if (launcherApps.hasShortcutHostPermission()) {
                    for (AppEntry a : loaded) {
                        if (a.isShortcut || a.component == null || a.user == null) continue;
                        List<ShortcutInfo> scs = queryAppShortcuts(a);
                        int cap = 0;
                        for (ShortcutInfo sc : scs) {
                            if (sc == null || !sc.isEnabled()) continue;
                            CharSequence sl = sc.getShortLabel();
                            if (sl == null || sl.length() == 0) sl = sc.getLongLabel();
                            if (sl == null || sl.length() == 0) continue;
                            shortcutEntries.add(new ShortcutSearchEntry(sc, a, sl.toString().trim()));
                            if (++cap >= 4) break;
                        }
                    }
                }
            } catch (Throwable ignored) {}
            try {
                PackageManager pm = getPackageManager();
                Set<String> loadedPkgs = new HashSet<>(loaded.size() * 2);
                for (AppEntry ex : loaded) {
                    if (ex.component != null) loadedPkgs.add(ex.component.getPackageName());
                }
                List<PackageInfo> installedPackages = pm.getInstalledPackages(0);
                for (PackageInfo pi : installedPackages) {
                    if (pi.packageName == null || !pi.packageName.startsWith("org.chromium.webapk.")) continue;
                    if (loadedPkgs.contains(pi.packageName)) continue;
                    Intent launchIntent = pm.getLaunchIntentForPackage(pi.packageName);
                    if (launchIntent == null) continue;
                    ComponentName cn = launchIntent.getComponent();
                    if (cn == null) cn = new ComponentName(pi.packageName, "Main");
                    CharSequence lb = pi.applicationInfo != null ? pi.applicationInfo.loadLabel(pm) : null;
                    AppEntry wa = buildAppEntry(cn, Process.myUserHandle(), lb != null ? lb.toString().trim() : pi.packageName);
                    try {
                        if (pi.applicationInfo != null) wa.rawIcon = pi.applicationInfo.loadIcon(pm);
                    } catch (Throwable ignored) {}
                    shapeIconInBg(wa);
                    webApks.add(wa);
                    loadedPkgs.add(pi.packageName);
                }
            } catch (Throwable ignored) {}
            uiHandler.post(() -> {
                cachedShortcuts.clear();
                cachedShortcuts.addAll(shortcutEntries);
                boolean addedWebApk = false;
                for (AppEntry wa : webApks) {
                    if (!allAppsByKey.containsKey(wa.idKey)) {
                        allApps.add(wa);
                        addedWebApk = true;
                    }
                }
                if (addedWebApk) {
                    sortAppList(allApps);
                    rebuildAllAppsIndex();
                    rebuildStreamRows();
                } else if (searchActive && searchInput != null && searchInput.getText().length() >= 2) {
                    rebuildStreamRows();
                }
            });
        });
    }

    private void autoPopulateInitialFavoritesIfEmpty() {
        if (prefs.getBoolean("auto_fav_seeded", false)) return;
        List<String> currentFavs = prefsStore.getFavs();
        if (!currentFavs.isEmpty() || allApps.isEmpty()) {
            prefs.edit().putBoolean("auto_fav_seeded", true).apply();
            return;
        }
        String[] preferredKeywords = {
            "mm", "wechat", "微信", "alipay", "支付宝", "chrome", "browser", "浏览器",
            "camera", "相机", "gallery", "photos", "相册", "dialer", "contacts", "电话",
            "mms", "messaging", "短信", "files", "文件", "settings", "设置"
        };
        List<String> seeded = new ArrayList<>();
        for (String kw : preferredKeywords) {
            for (AppEntry a : allApps) {
                if (seeded.contains(a.idKey)) continue;
                String pkg = a.component != null ? a.component.getPackageName().toLowerCase(Locale.ROOT) : "";
                String lb = a.label != null ? a.label.toLowerCase(Locale.ROOT) : "";
                if (pkg.contains(kw) || lb.contains(kw)) {
                    seeded.add(a.idKey);
                    break;
                }
            }
            if (seeded.size() >= 7) break;
        }
        for (AppEntry a : allApps) {
            if (seeded.size() >= 6) break;
            if (!seeded.contains(a.idKey)) seeded.add(a.idKey);
        }
        if (!seeded.isEmpty()) {
            prefsStore.saveFavs(seeded);
        }
        prefs.edit().putBoolean("auto_fav_seeded", true).apply();
    }

    private void syncWaveBarSymbolsAndData(Set<String> hiddenSet) {
        availableLetters.clear();
        letterTopPreview.clear();
        letterTopApp.clear();
        for (AppEntry a : allApps) {
            if (hiddenSet.contains(a.idKey)) continue;
            char g = a.groupChar;
            availableLetters.add(g);
            if (!letterTopPreview.containsKey(g)) {
                letterTopPreview.put(g, a.label);
                letterTopApp.put(g, a);
            }
        }
        availableLetters.add('★');

        String syms;
        if (prefs.getBoolean(K_WAVE_ADAPTIVE_ALPHA, true)) {
            StringBuilder sb = new StringBuilder();
            sb.append('★');
            for (int i = 1; i < WAVE_SYMBOLS.length(); i++) {
                char c = WAVE_SYMBOLS.charAt(i);
                if (availableLetters.contains(c)) sb.append(c);
            }
            syms = sb.length() > 1 ? sb.toString() : WAVE_SYMBOLS;
        } else {
            syms = WAVE_SYMBOLS;
        }

        Set<Character> availCopy = new HashSet<>(availableLetters);
        Map<Character, String> previewCopy = new HashMap<>(letterTopPreview);
        if (rightWaveBar != null) {
            rightWaveBar.setSymbols(syms);
            rightWaveBar.setAvailableData(availCopy, previewCopy);
        }
        if (leftGhostWaveBar != null) {
            leftGhostWaveBar.setSymbols(syms);
            leftGhostWaveBar.setAvailableData(availCopy, previewCopy);
        }
    }

    private List<AppEntry> computeSurfacedUnreadApps(Set<String> hiddenSet, Map<String, AppEntry> byKey,
                                                     Set<String> homeKeys, Set<String> homePkgs) {
        int notifMode = prefsStore != null
                ? prefsStore.getNotifDisplayMode() : NotificationDisplayPolicy.MODE_BADGE_ONLY;
        if (!NotificationDisplayPolicy.shouldSurfaceUnreadApp(
                notifMode, prefs.getBoolean(K_SURFACE_UNREAD_HOME, true))) {
            return Collections.emptyList();
        }
        List<String> notifPkgs = NotificationHubService.getNotifiedPackagesOrderedByTime();
        if (notifPkgs.isEmpty()) return Collections.emptyList();
        List<AppEntry> out = new ArrayList<>();
        Set<String> addedPkgs = new HashSet<>();
        for (String pkg : notifPkgs) {
            if (pkg == null || homePkgs.contains(pkg) || !addedPkgs.add(pkg)) continue;
            AppEntry match = allAppsByPkg.get(pkg);
            if (match != null && (hiddenSet.contains(match.idKey) || homeKeys.contains(match.idKey))) {
                match = null;
            }
            if (match == null) {
                for (AppEntry a : allApps) {
                    if (a.isShortcut || a.component == null) continue;
                    if (hiddenSet.contains(a.idKey) || homeKeys.contains(a.idKey)) continue;
                    if (pkg.equals(a.component.getPackageName())) {
                        match = a;
                        break;
                    }
                }
            }
            if (match != null) {
                out.add(match);
                if (out.size() >= 4) break;
            }
        }
        return out;
    }

    private List<String> computeSurfacedUnreadKeys() {
        Set<String> hiddenSet = prefsStore.getHiddenSet();
        Set<String> homeKeys = new HashSet<>();
        Set<String> homePkgs = new HashSet<>();
        for (String fk : prefsStore.getFavs()) {
            if (hiddenSet.contains(fk)) continue;
            AppEntry a = allAppsByKey.get(fk);
            if (a != null) {
                homeKeys.add(a.idKey);
                if (a.component != null) homePkgs.add(a.component.getPackageName());
            }
        }
        JSONArray folders = getFoldersArray();
        for (int i = 0; i < folders.length(); i++) {
            JSONObject fo = folders.optJSONObject(i);
            JSONArray apps = fo != null ? fo.optJSONArray("apps") : null;
            if (apps == null) continue;
            for (int j = 0; j < apps.length(); j++) {
                String k = apps.optString(j);
                AppEntry ma = allAppsByKey.get(k);
                if (ma != null) {
                    homeKeys.add(ma.idKey);
                    if (ma.component != null) homePkgs.add(ma.component.getPackageName());
                }
            }
        }
        List<AppEntry> apps = computeSurfacedUnreadApps(hiddenSet, allAppsByKey, homeKeys, homePkgs);
        if (apps.isEmpty()) return Collections.emptyList();
        List<String> keys = new ArrayList<>(apps.size());
        for (AppEntry a : apps) keys.add(a.idKey);
        return keys;
    }

    private void rebuildStreamRows() {
        streamRows.clear();
        letterRowIndex.clear();

        String rawQuery = searchInput == null ? "" : searchInput.getText().toString().trim();
        String query = rawQuery.toLowerCase(Locale.ROOT);
        Set<String> hiddenSet = prefsStore.getHiddenSet();

        if (searchActive) {
            if (!query.isEmpty()) {
                // 贴底单手搜索排序：最佳匹配与计算结果置于列表底端，紧邻底部搜索栏与大拇指
                String calcOut = QuickCalcEngine.evaluateOrConvert(query);
                if (!rawQuery.isEmpty() && calcOut == null) {
                    streamRows.add(new StreamRow(StreamRow.TYPE_WEB_SEARCH, rawQuery, null));
                }
                String cleanQ = query.replace(" ", "");
                if (cleanQ.length() >= 2 && !cachedShortcuts.isEmpty()) {
                    int scCount = 0;
                    for (ShortcutSearchEntry sc : cachedShortcuts) {
                        if (sc.owner == null || hiddenSet.contains(sc.owner.idKey)) continue;
                        if (AppSearchEngine.matchesShortcut(
                                sc.owner.label, sc.owner.iniPy, sc.owner.fullPy,
                                sc.label, sc.iniPy, sc.fullPy,
                                rawQuery, cleanQ)) {
                            streamRows.add(new StreamRow(StreamRow.TYPE_SHORTCUT_RESULT, sc.label, sc.owner, sc.shortcut));
                            if (++scCount >= 5) break;
                        }
                    }
                }
                final Map<String, Integer> launchCounts = prefsStore.getLaunchCountsMap();
                final Map<String, Integer> recentOrder = AppSearchEngine.indexRecentOrder(prefsStore.getRecentKeys());
                final Map<AppEntry, Integer> rankMap = new HashMap<>();
                List<AppEntry> matches = new ArrayList<>();
                for (AppEntry a : allApps) {
                    if (hiddenSet.contains(a.idKey)) continue;
                    int rank = matchRank(a, cleanQ);
                    if (rank >= 0) {
                        rankMap.put(a, rank);
                        matches.add(a);
                    }
                }
                if (virtualSettingsApp != null) {
                    int vRank = matchRank(virtualSettingsApp, cleanQ);
                    if (vRank >= 0) {
                        rankMap.put(virtualSettingsApp, vRank);
                        matches.add(virtualSettingsApp);
                    }
                }
                Collections.sort(matches, (x, y) -> {
                    int rx = rankMap.get(x);
                    int ry = rankMap.get(y);
                    Integer cxObj = launchCounts.get(x.idKey);
                    Integer cyObj = launchCounts.get(y.idKey);
                    int cx = cxObj != null ? cxObj : 0;
                    int cy = cyObj != null ? cyObj : 0;
                    Integer oxObj = recentOrder.get(x.idKey);
                    Integer oyObj = recentOrder.get(y.idKey);
                    int ox = oxObj != null ? oxObj : Integer.MAX_VALUE;
                    int oy = oyObj != null ? oyObj : Integer.MAX_VALUE;
                    return AppSearchEngine.compareMatches(rx, cx, ox, x.fullPy, x.label,
                            ry, cy, oy, y.fullPy, y.label);
                });
                for (int i = matches.size() - 1; i >= 0; i--) {
                    streamRows.add(new StreamRow(StreamRow.TYPE_ALL_APP, null, matches.get(i)));
                }
                if (calcOut != null) {
                    streamRows.add(new StreamRow(StreamRow.TYPE_CALC_RESULT, calcOut, null));
                }
            } else {
                // 清爽空搜索态：仅呈最近使用/常用推荐（Top 6，自底向上紧贴拇指），绝不倾倒全部应用
                Set<String> shown = new HashSet<>();
                List<AppEntry> picks = new ArrayList<>();
                boolean hasRecents = false;
                for (String rk : prefsStore.getRecentKeys()) {
                    AppEntry a = allAppsByKey.get(rk);
                    if (a != null && !hiddenSet.contains(rk) && shown.add(rk)) {
                        picks.add(a);
                        hasRecents = true;
                        if (picks.size() >= 6) break;
                    }
                }
                if (picks.size() < 6) {
                    RecentAppsTracker.Snapshot snap = buildRecentSnapshot();
                    for (RecentAppsTracker.TaskRecord tr : snap.quickLaunchQueue) {
                        AppEntry a = allAppsByKey.get(tr.idKey);
                        if (a != null && !hiddenSet.contains(a.idKey) && shown.add(a.idKey)) {
                            picks.add(a);
                            hasRecents = true;
                            if (picks.size() >= 6) break;
                        }
                    }
                }
                if (picks.size() < 6) {
                    for (String fk : prefsStore.getFavs()) {
                        AppEntry a = allAppsByKey.get(fk);
                        if (a != null && !hiddenSet.contains(fk) && shown.add(fk)) {
                            picks.add(a);
                            if (picks.size() >= 6) break;
                        }
                    }
                }
                if (!picks.isEmpty()) {
                    streamRows.add(new StreamRow(StreamRow.TYPE_SECTION, hasRecents ? "最近使用" : "常用推荐", null));
                    for (int i = picks.size() - 1; i >= 0; i--) {
                        streamRows.add(new StreamRow(StreamRow.TYPE_ALL_APP, null, picks.get(i)));
                    }
                }
            }
            rightWaveBar.setVisibility(View.GONE);
            leftGhostWaveBar.setVisibility(View.GONE);
            streamAdapter.notifyDataSetChanged();
            if (streamListView != null && streamListView.getCount() > 0) {
                streamListView.setSelection(streamListView.getCount() - 1);
            }
            return;
        }

        rightWaveBar.setVisibility(View.VISIBLE);
        rightWaveBar.setBackSwipePreferred(inAllAppsMode || searchActive);
        leftGhostWaveBar.setBackSwipePreferred(inAllAppsMode || searchActive);
        leftGhostWaveBar.setVisibility(searchActive ? View.GONE : View.VISIBLE);

        syncWaveBarSymbolsAndData(hiddenSet);

        if (!inAllAppsMode && !searchActive) {
            // 首页主态：常用应用流 + 原生文件夹行 + 动态未读通知浮现区
            List<String> favs = prefsStore.getFavs();
            if (favs.isEmpty()) {
                autoPopulateInitialFavoritesIfEmpty();
                favs = prefsStore.getFavs();
            }
            Set<String> homeKeys = new HashSet<>();
            Set<String> homePkgs = new HashSet<>();
            for (String fk : favs) {
                if (hiddenSet.contains(fk)) continue;
                AppEntry a = allAppsByKey.get(fk);
                if (a != null) {
                    streamRows.add(new StreamRow(StreamRow.TYPE_FAV_APP, null, a));
                    homeKeys.add(a.idKey);
                    if (a.component != null) homePkgs.add(a.component.getPackageName());
                }
            }
            JSONArray folders = getFoldersArray();
            for (int i = 0; i < folders.length(); i++) {
                JSONObject fo = folders.optJSONObject(i);
                if (fo != null) {
                    streamRows.add(new StreamRow(StreamRow.TYPE_FOLDER, fo.optString("name", "文件夹"), null, i));
                    JSONArray fApps = fo.optJSONArray("apps");
                    if (fApps != null) {
                        for (int j = 0; j < fApps.length(); j++) {
                            AppEntry ma = allAppsByKey.get(fApps.optString(j));
                            if (ma != null) {
                                homeKeys.add(ma.idKey);
                                if (ma.component != null) homePkgs.add(ma.component.getPackageName());
                            }
                        }
                    }
                }
            }

            List<AppEntry> surfaced = computeSurfacedUnreadApps(hiddenSet, allAppsByKey, homeKeys, homePkgs);
            if (!surfaced.isEmpty()) {
                List<String> sKeys = new ArrayList<>(surfaced.size());
                streamRows.add(new StreamRow(StreamRow.TYPE_SURFACED_DIVIDER, null, null));
                for (AppEntry sa : surfaced) {
                    sKeys.add(sa.idKey);
                    streamRows.add(new StreamRow(StreamRow.TYPE_FAV_APP, null, sa));
                }
                lastSurfacedKeys = sKeys;
            } else {
                lastSurfacedKeys = Collections.emptyList();
            }

            streamAdapter.notifyDataSetChanged();
            applyOneHandedListPadding();
            return;
        }

        // 全部应用流：保留同首字母内按使用频次竖列降序排列
        final Map<String, Integer> launchCounts = prefsStore.getLaunchCountsMap();
        Map<Character, List<AppEntry>> grouped = new LinkedHashMap<>();
        for (AppEntry a : allApps) {
            if (hiddenSet.contains(a.idKey)) continue;
            char g = a.groupChar;
            List<AppEntry> list = grouped.get(g);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(g, list);
            }
            list.add(a);
        }

        for (Map.Entry<Character, List<AppEntry>> entry : grouped.entrySet()) {
            char g = entry.getKey();
            List<AppEntry> list = entry.getValue();

            letterRowIndex.put(g, streamRows.size());
            streamRows.add(new StreamRow(StreamRow.TYPE_SECTION, String.valueOf(g), null));

            List<AppEntry> sortedList = new ArrayList<>(list);
            Collections.sort(sortedList, (x, y) -> {
                Integer uxObj = launchCounts.get(x.idKey);
                Integer uyObj = launchCounts.get(y.idKey);
                int ux = uxObj != null ? uxObj : 0;
                int uy = uyObj != null ? uyObj : 0;
                if (ux != uy) return uy - ux;
                int c = x.fullPy.compareTo(y.fullPy);
                return c != 0 ? c : x.label.compareTo(y.label);
            });
            for (AppEntry a : sortedList) {
                streamRows.add(new StreamRow(StreamRow.TYPE_ALL_APP, null, a));
            }
        }
        if (virtualSettingsApp != null) {
            streamRows.add(new StreamRow(StreamRow.TYPE_SECTION, "设置", null));
            streamRows.add(new StreamRow(StreamRow.TYPE_ALL_APP, null, virtualSettingsApp));
        }

        streamAdapter.notifyDataSetChanged();
        applyOneHandedListPadding();
    }

    private int matchRank(AppEntry a, String q) {
        if (a == null) return -1;
        String pkg = a.component != null ? a.component.getPackageName() : "";
        return AppSearchEngine.matchRank(a.label, a.iniPy, a.fullPy, a.t9Digits, a.t9Full, pkg, q);
    }

    /** 搜索命中词高亮：复用 AppSearchEngine 纯逻辑区间映射（theme.accent + 粗体）。 */
    private CharSequence buildHighlightedLabel(String label, String cleanQuery) {
        List<int[]> ranges = AppSearchEngine.findHighlightRanges(label, cleanQuery);
        if (ranges.isEmpty()) return label;
        SpannableString ss = new SpannableString(label);
        for (int[] r : ranges) {
            int s = Math.max(0, Math.min(label.length(), r[0]));
            int e = Math.max(s, Math.min(label.length(), r[1]));
            if (e > s) {
                ss.setSpan(new ForegroundColorSpan(theme.accent), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ss.setSpan(new StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return ss;
    }

    // ---------- 第一页常用应用流与全部应用流渲染适配器 ----------
    private float getRowSpacingMultiplier() {
        int d = prefsStore != null ? prefsStore.getRowDensity() : prefs.getInt(K_ROW_DENSITY, 1);
        return d == 0 ? 0.72f : d == 2 ? 1.35f : 1.0f;
    }

    private Drawable cloneFavCardBackground(boolean hasNotif) {
        GradientDrawable base = hasNotif ? cachedFavCardNotif : cachedFavCardNormal;
        if (base == null) return null;
        Drawable.ConstantState cs = base.getConstantState();
        return cs != null ? cs.newDrawable(getResources()).mutate() : base;
    }

    private static final class ShortcutRowHolder {
        final ImageView icon;
        final TextView title;
        final TextView sub;
        ShortcutRowHolder(ImageView icon, TextView title, TextView sub) {
            this.icon = icon;
            this.title = title;
            this.sub = sub;
        }
    }

    private static final class FolderRowHolder {
        final ImageView icon;
        final TextView title;
        final TextView sub;
        final View dot;
        boolean favCardApplied = false;
        FolderRowHolder(ImageView icon, TextView title, TextView sub, View dot) {
            this.icon = icon;
            this.title = title;
            this.sub = sub;
            this.dot = dot;
        }
    }

    private static final class AppRowHolder {
        final LinearLayout cardRow;
        final ImageView iconView;
        final TextView titleView;
        final TextView subNotifView;
        final View popupIndicator;
        final View unreadBadge;
        final TextView unreadCountPill;
        AppEntry boundApp;
        int favCardState = -1; // -1 none, 0 normal, 1 notif
        AppRowHolder(LinearLayout cardRow, ImageView iconView, TextView titleView,
                     TextView subNotifView, View popupIndicator, View unreadBadge, TextView unreadCountPill) {
            this.cardRow = cardRow;
            this.iconView = iconView;
            this.titleView = titleView;
            this.subNotifView = subNotifView;
            this.popupIndicator = popupIndicator;
            this.unreadBadge = unreadBadge;
            this.unreadCountPill = unreadCountPill;
        }
    }

    final class StreamAdapter extends BaseAdapter {
        @Override public int getCount() { return streamRows.size(); }
        @Override public Object getItem(int position) { return streamRows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return StreamRow.VIEW_TYPE_COUNT; }
        @Override public int getItemViewType(int position) { return streamRows.get(position).type; }
        @Override public boolean isEnabled(int position) {
            int t = streamRows.get(position).type;
            return t != StreamRow.TYPE_SECTION && t != StreamRow.TYPE_SURFACED_DIVIDER;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            StreamRow row = streamRows.get(position);
            if (convertView != null && !waveCouplingActive) {
                resetItemWaveTransform(convertView);
            }

            if (row.type == StreamRow.TYPE_SURFACED_DIVIDER) {
                LinearLayout wrap = convertView instanceof LinearLayout && "surf_div".equals(convertView.getTag())
                        ? (LinearLayout) convertView : null;
                if (wrap == null) {
                    wrap = new LinearLayout(MainActivity.this);
                    wrap.setTag("surf_div");
                    wrap.setOrientation(LinearLayout.HORIZONTAL);
                    wrap.setGravity(Gravity.CENTER_VERTICAL);
                    wrap.setPadding(dp(4), dp(10), dp(4), dp(6));

                    View bar = new View(MainActivity.this);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor((theme.accent & 0x00FFFFFF) | (theme.isLight ? 0x48000000 : 0x62000000));
                    bg.setCornerRadius(dp(1f));
                    bar.setBackground(bg);
                    wrap.addView(bar, new LinearLayout.LayoutParams(dp(26), Math.max(2, dp(1.5f))));
                }
                return wrap;
            }

            if (row.type == StreamRow.TYPE_CALC_RESULT) {
                LinearLayout pill = convertView instanceof LinearLayout && "calc_row".equals(convertView.getTag())
                        ? (LinearLayout) convertView : null;
                TextView tv;
                if (pill == null) {
                    pill = new LinearLayout(MainActivity.this);
                    pill.setTag("calc_row");
                    pill.setOrientation(LinearLayout.HORIZONTAL);
                    pill.setGravity(Gravity.CENTER_VERTICAL);
                    pill.setBackground(theme.accentGlowPill(dpUnit, 18));
                    pill.setPadding(dp(14), dp(11), dp(14), dp(11));

                    VectorGlyphView ic = new VectorGlyphView(MainActivity.this, VectorGlyphView.IC_CALC, theme.accent, dpUnit);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(18), dp(18));
                    ilp.rightMargin = dp(10);
                    pill.addView(ic, ilp);

                    tv = new TextView(MainActivity.this);
                    pill.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                } else {
                    tv = (TextView) pill.getChildAt(1);
                }
                tv.setText("= " + row.text + "   · 点击复制");
                tv.setTextColor(theme.accent);
                tv.setTypeface(boldTypeface);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(17));
                return pill;
            }

            if (row.type == StreamRow.TYPE_WEB_SEARCH) {
                LinearLayout pill = convertView instanceof LinearLayout && "web_row".equals(convertView.getTag())
                        ? (LinearLayout) convertView : null;
                TextView tv;
                if (pill == null) {
                    pill = new LinearLayout(MainActivity.this);
                    pill.setTag("web_row");
                    pill.setOrientation(LinearLayout.HORIZONTAL);
                    pill.setGravity(Gravity.CENTER_VERTICAL);
                    pill.setBackground(theme.subtleGhostPill(dpUnit, 16));
                    pill.setPadding(dp(14), dp(11), dp(14), dp(11));

                    VectorGlyphView ic = new VectorGlyphView(MainActivity.this, VectorGlyphView.IC_GLOBE, theme.accent, dpUnit);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(17), dp(17));
                    ilp.rightMargin = dp(10);
                    pill.addView(ic, ilp);

                    tv = new TextView(MainActivity.this);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    pill.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                } else {
                    tv = (TextView) pill.getChildAt(1);
                }
                tv.setText("使用 " + getCurrentSearchEngineName() + " 搜索「" + row.text + "」");
                tv.setTextColor(theme.textPrimary);
                tv.setTypeface(boldTypeface);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(13.8f));
                final String qText = row.text;
                pill.setOnClickListener(v -> openWebSearch(qText));
                return pill;
            }

            final String cleanSearchQ = (searchActive && searchInput != null)
                    ? searchInput.getText().toString().trim().toLowerCase(Locale.ROOT).replace(" ", "")
                    : "";

            if (row.type == StreamRow.TYPE_SHORTCUT_RESULT) {
                LinearLayout rowView;
                ShortcutRowHolder h;
                if (convertView instanceof LinearLayout && convertView.getTag() instanceof ShortcutRowHolder) {
                    rowView = (LinearLayout) convertView;
                    h = (ShortcutRowHolder) convertView.getTag();
                } else {
                    rowView = new LinearLayout(MainActivity.this);
                    rowView.setOrientation(LinearLayout.HORIZONTAL);
                    rowView.setGravity(Gravity.CENTER_VERTICAL);
                    rowView.setPadding(dp(4), dp(8), dp(12), dp(8));

                    ImageView iv = new ImageView(MainActivity.this);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(34), dp(34));
                    ilp.rightMargin = dp(13);
                    rowView.addView(iv, ilp);

                    LinearLayout col = new LinearLayout(MainActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    TextView t1 = new TextView(MainActivity.this);
                    t1.setSingleLine(true);
                    t1.setEllipsize(TextUtils.TruncateAt.END);
                    TextView t2 = new TextView(MainActivity.this);
                    t2.setSingleLine(true);
                    t2.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(t1);
                    col.addView(t2);
                    rowView.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    h = new ShortcutRowHolder(iv, t1, t2);
                    rowView.setTag(h);
                }
                if (row.app != null) h.icon.setImageDrawable(getShapedIcon(row.app));
                h.title.setText(cleanSearchQ.isEmpty() ? row.text : buildHighlightedLabel(row.text, cleanSearchQ));
                h.title.setTextColor(theme.textPrimary);
                h.title.setTypeface(typeface);
                h.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(14.5f));
                h.sub.setText(row.app != null ? (row.app.label + " · 快捷方式") : "应用快捷方式");
                h.sub.setTextColor(theme.accent);
                h.sub.setTypeface(typeface);
                h.sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(11.5f));
                rowView.setOnClickListener(v -> {
                    if (row.shortcut != null) startSearchShortcut(row.shortcut, row.app);
                });
                return rowView;
            }

            if (row.type == StreamRow.TYPE_FOLDER) {
                LinearLayout rowView;
                FolderRowHolder h;
                if (convertView instanceof LinearLayout && convertView.getTag() instanceof FolderRowHolder) {
                    rowView = (LinearLayout) convertView;
                    h = (FolderRowHolder) convertView.getTag();
                } else {
                    rowView = new LinearLayout(MainActivity.this);
                    rowView.setOrientation(LinearLayout.HORIZONTAL);
                    rowView.setGravity(Gravity.CENTER_VERTICAL);
                    rowView.setClipChildren(false);
                    rowView.setClipToPadding(false);

                    ImageView iv = new ImageView(MainActivity.this);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(40), dp(40));
                    ilp.rightMargin = dp(15);
                    rowView.addView(iv, ilp);

                    LinearLayout col = new LinearLayout(MainActivity.this);
                    col.setOrientation(LinearLayout.VERTICAL);
                    TextView t1 = new TextView(MainActivity.this);
                    t1.setSingleLine(true);
                    t1.setEllipsize(TextUtils.TruncateAt.END);
                    TextView t2 = new TextView(MainActivity.this);
                    t2.setSingleLine(true);
                    t2.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(t1);
                    col.addView(t2);
                    rowView.addView(col, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    View dot = new View(MainActivity.this);
                    GradientDrawable dbg = new GradientDrawable();
                    dbg.setShape(GradientDrawable.OVAL);
                    dbg.setColor(theme.accent);
                    dot.setBackground(dbg);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
                    dlp.leftMargin = dp(8);
                    rowView.addView(dot, dlp);

                    h = new FolderRowHolder(iv, t1, t2, dot);
                    rowView.setTag(h);
                }

                JSONObject fo = getFoldersArray().optJSONObject(row.folderIdx);
                JSONArray appsArr = fo != null ? fo.optJSONArray("apps") : null;
                boolean tapLaunchFirst = fo != null && fo.optBoolean("tapLaunchFirst", false);
                AppEntry firstValidApp = null;
                boolean anyUnread = false;
                int cnt = appsArr != null ? appsArr.length() : 0;
                for (int i = 0; i < cnt; i++) {
                    AppEntry ma = findAppByKey(appsArr.optString(i));
                    if (ma != null) {
                        if (firstValidApp == null) firstValidApp = ma;
                        if (!anyUnread && ma.component != null
                                && NotificationHubService.activePackages.contains(ma.component.getPackageName())) {
                            anyUnread = true;
                        }
                    }
                }
                boolean showIcons = prefsStore.isShowIcons();
                h.icon.setVisibility(showIcons ? View.VISIBLE : View.GONE);
                if (showIcons) {
                    StringBuilder fk = new StringBuilder();
                    fk.append(theme.isLight ? 'L' : 'D').append(':')
                            .append(prefsStore.getIconShape(ICON_SHAPES.length))
                            .append(':').append(prefsStore.getIconPackPkg()).append(':').append(row.folderIdx);
                    for (int i = 0; i < Math.min(4, cnt); i++) {
                        fk.append('|').append(appsArr.optString(i));
                    }
                    String cacheKey = fk.toString();
                    Drawable cachedFolder = iconShaper.getCachedFolderIcon(cacheKey);
                    if (cachedFolder == null) {
                        List<Drawable> memberIcons = new ArrayList<>(4);
                        for (int i = 0; i < cnt && memberIcons.size() < 4; i++) {
                            AppEntry ma = findAppByKey(appsArr.optString(i));
                            if (ma != null) {
                                Drawable d = getShapedIcon(ma);
                                if (d != null) memberIcons.add(d);
                            }
                        }
                        cachedFolder = IconPackManager.createFolderIcon(MainActivity.this, memberIcons, Math.max(88, dp(44)), theme);
                        iconShaper.putCachedFolderIcon(cacheKey, cachedFolder);
                    }
                    h.icon.setImageDrawable(cachedFolder);
                }
                h.title.setText(row.text);
                h.title.setTextColor(theme.textPrimary);
                h.title.setTypeface(typeface);
                h.title.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(15.5f));
                h.title.setShadowLayer(theme.isLight ? dp(1.0f) : dp(2.2f), 0f, dp(0.6f), theme.isLight ? 0x20FFFFFF : 0x48000000);
                if (cnt == 0) {
                    h.sub.setText("空文件夹 · 长按选应用");
                    h.sub.setVisibility(View.VISIBLE);
                } else if (tapLaunchFirst) {
                    h.sub.setText("轻点直开 · " + cnt + " 项");
                    h.sub.setVisibility(View.VISIBLE);
                } else {
                    h.sub.setVisibility(View.GONE);
                }
                h.sub.setTextColor(theme.textSecondary);
                h.sub.setTypeface(typeface);
                h.sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(11.4f));
                h.dot.setVisibility(NotificationDisplayPolicy.shouldShowUnreadIndicator(
                        prefsStore.getNotifDisplayMode(), anyUnread) ? View.VISIBLE : View.GONE);

                float mul = getRowSpacingMultiplier();
                if (prefsStore.isFavCards()) {
                    if (!h.favCardApplied) {
                        rowView.setBackground(cloneFavCardBackground(false));
                        h.favCardApplied = true;
                    }
                    rowView.setPadding(dp(10), dp(6.5f * mul), dp(14), dp(6.5f * mul));
                } else {
                    if (h.favCardApplied) {
                        rowView.setBackground(null);
                        h.favCardApplied = false;
                    }
                    int vPad = dp(8.5f * mul);
                    rowView.setPadding(dp(2), vPad, dp(12), vPad);
                }
                final int fIdx = row.folderIdx;
                final AppEntry fFirst = firstValidApp;
                final boolean fTapFirst = tapLaunchFirst;
                rowView.setOnClickListener(v -> {
                    if (fTapFirst && fFirst != null) {
                        launchApp(fFirst, v);
                    } else if (popupController != null) {
                        popupController.showFolderPopup(v, fIdx, false);
                    }
                });
                rowView.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    if (popupController != null) popupController.showFolderPopup(v, fIdx, true);
                    return true;
                });
                return rowView;
            }

            if (row.type == StreamRow.TYPE_SECTION) {
                TextView tv = convertView instanceof TextView ? (TextView) convertView : new TextView(MainActivity.this);
                tv.setText(row.text);
                tv.setTextColor(theme.textPrimary);
                boolean isHighlighted = highlightedGroup != 0 && row.text != null && row.text.length() == 1 && row.text.charAt(0) == highlightedGroup;
                tv.setAlpha(highlightedGroup == 0 ? 0.65f : (isHighlighted ? 1.0f : 0.25f));
                tv.setTypeface(boldTypeface);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(13.0f));
                tv.setPadding(dp(4), dp(14 * getRowSpacingMultiplier()), 0, dp(4));
                return tv;
            }

            boolean isFav = (row.type == StreamRow.TYPE_FAV_APP);
            LinearLayout outerWrap;
            AppRowHolder h;

            if (convertView instanceof LinearLayout && convertView.getTag() instanceof AppRowHolder) {
                outerWrap = (LinearLayout) convertView;
                h = (AppRowHolder) convertView.getTag();
            } else {
                outerWrap = new LinearLayout(MainActivity.this);
                outerWrap.setOrientation(LinearLayout.VERTICAL);
                outerWrap.setClipChildren(false);
                outerWrap.setClipToPadding(false);

                LinearLayout cardRow = new LinearLayout(MainActivity.this);
                cardRow.setOrientation(LinearLayout.HORIZONTAL);
                cardRow.setGravity(Gravity.CENTER_VERTICAL);
                cardRow.setClipChildren(false);
                cardRow.setClipToPadding(false);

                ImageView iconView = new ImageView(MainActivity.this);
                LinearLayout textCol = new LinearLayout(MainActivity.this);
                textCol.setOrientation(LinearLayout.VERTICAL);

                TextView titleView = new TextView(MainActivity.this);
                titleView.setMaxLines(2);
                titleView.setHorizontallyScrolling(false);
                titleView.setEllipsize(TextUtils.TruncateAt.END);

                TextView subNotifView = new TextView(MainActivity.this);
                subNotifView.setMaxLines(1);
                subNotifView.setHorizontallyScrolling(false);
                subNotifView.setEllipsize(TextUtils.TruncateAt.END);

                textCol.addView(titleView);
                textCol.addView(subNotifView);

                View popupIndicator = new PopupChevronView(MainActivity.this, theme.textSecondary, dpUnit);
                LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(dp(10), dp(12));
                chevLp.leftMargin = dp(6);

                View unreadBadge = new View(MainActivity.this);
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(theme.accent);
                dotBg.setStroke(Math.max(1, dp(1.6f)), (theme.accent & 0x00FFFFFF) | (theme.isLight ? 0x30000000 : 0x42000000));
                unreadBadge.setBackground(dotBg);

                TextView unreadCountPill = new TextView(MainActivity.this);
                unreadCountPill.setTypeface(boldTypeface);
                unreadCountPill.setFontFeatureSettings("tnum");
                unreadCountPill.setTextColor(AuroraTheme.isColorBright(theme.accent) ? 0xFF0F172A : 0xFFFFFFFF);
                unreadCountPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(10.0f));
                unreadCountPill.setGravity(Gravity.CENTER);
                unreadCountPill.setIncludeFontPadding(false);
                unreadCountPill.setMinWidth(dp(17));
                unreadCountPill.setPadding(dp(5), 0, dp(5), 0);
                GradientDrawable pillBg = new GradientDrawable();
                pillBg.setColor(theme.accent);
                pillBg.setCornerRadius(dp(9));
                unreadCountPill.setBackground(pillBg);

                cardRow.addView(iconView);
                cardRow.addView(textCol, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                cardRow.addView(popupIndicator, chevLp);
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
                dotLp.leftMargin = dp(8);
                cardRow.addView(unreadBadge, dotLp);
                LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(17));
                pillLp.leftMargin = dp(8);
                cardRow.addView(unreadCountPill, pillLp);

                h = new AppRowHolder(cardRow, iconView, titleView, subNotifView, popupIndicator, unreadBadge, unreadCountPill);
                outerWrap.setTag(h);

                final LinearLayout rowAnchor = outerWrap;
                final AppRowHolder holderRef = h;
                cardRow.setOnClickListener(v -> {
                    if (isWaveScrubbing || (lastWaveReleaseMs > 0L && (SystemClock.uptimeMillis() - lastWaveReleaseMs) < 120L)) {
                        return;
                    }
                    if (holderRef.boundApp == null) return;
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(55).withLayer()
                            .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(90).withLayer().start())
                            .start();
                    launchApp(holderRef.boundApp, v);
                });
                cardRow.setOnLongClickListener(v -> {
                    if (isWaveScrubbing) return true;
                    if (holderRef.boundApp == null) return true;
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    if (popupController != null) {
                        popupController.showAppPopup(rowAnchor, holderRef.boundApp, true);
                    }
                    return true;
                });

                outerWrap.addView(cardRow, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }

            final AppEntry app = row.app;
            h.boundApp = app;

            boolean showIcons = prefsStore.isShowIcons();
            int iconBaseDp = isFav ? 40 : 35;
            int iconSize = dp(iconBaseDp * Math.min(textScale, 1.15f));
            int iconRightMargin = dp(isFav ? 15 : 13);
            ViewGroup.LayoutParams curIlp = h.iconView.getLayoutParams();
            if (!(curIlp instanceof LinearLayout.LayoutParams)
                    || curIlp.width != iconSize
                    || curIlp.height != iconSize
                    || ((LinearLayout.LayoutParams) curIlp).rightMargin != iconRightMargin) {
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
                ilp.rightMargin = iconRightMargin;
                h.iconView.setLayoutParams(ilp);
            }
            h.iconView.setImageDrawable(getShapedIcon(app));
            h.iconView.setVisibility(showIcons ? View.VISIBLE : View.GONE);

            boolean isGroupActive = highlightedGroup != 0 && !isFav && app.groupChar == highlightedGroup;
            boolean isDimmed = highlightedGroup != 0 && !isFav && !isGroupActive;

            h.titleView.setTextColor(theme.textPrimary);
            h.titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(isFav ? 15.5f : 14.5f));
            h.titleView.setLetterSpacing(0.01f);
            h.titleView.setTypeface(isGroupActive ? boldTypeface : typeface);
            h.titleView.setShadowLayer(
                    theme.isLight ? dp(1.0f) : dp(2.2f),
                    0f,
                    dp(0.6f),
                    theme.isLight ? 0x20FFFFFF : 0x48000000);
            h.titleView.setText(cleanSearchQ.isEmpty() ? app.label : buildHighlightedLabel(app.label, cleanSearchQ));

            String pkg = app.component != null ? app.component.getPackageName() : "";
            boolean useFavCards = isFav && prefsStore.isFavCards();
            int notifMode = prefsStore.getNotifDisplayMode();
            boolean hasUnread = !pkg.isEmpty() && NotificationHubService.activePackages.contains(pkg);
            boolean hasPopupChildren = isFav && hasAppPopupChildren(app.idKey);
            int screenW = cachedScreenW > 0 ? cachedScreenW : getResources().getDisplayMetrics().widthPixels;
            int reservedW = dp(38 + 24 + (showIcons ? (iconBaseDp * Math.min(textScale, 1.15f) + 14) : 0)
                    + (useFavCards ? 28 : 12) + (hasUnread && notifMode != NotificationDisplayPolicy.MODE_OFF ? 28 : 0)
                    + (hasPopupChildren ? 16 : 0));
            int availTextW = Math.max(dp(190), screenW - reservedW);
            h.titleView.setMaxWidth(availTextW);
            h.subNotifView.setMaxWidth(availTextW);

            outerWrap.setAlpha(isDimmed ? 0.30f : 1.0f);

            boolean showPreview = NotificationDisplayPolicy.shouldShowContent(notifMode);
            NotificationHubService.NotifItem notif = (!pkg.isEmpty() && showPreview)
                    ? NotificationHubService.latestByPkg.get(pkg) : null;
            Integer notifCountObj = !pkg.isEmpty() ? NotificationHubService.countByPkg.get(pkg) : null;
            int notifCount = notifCountObj != null ? notifCountObj : 0;
            boolean hasNotif = (notif != null);

            if (hasNotif) {
                String extraCount = notifCount > 1 ? (" · +" + (notifCount - 1)) : "";
                String summary = (notif.title.isEmpty() ? "" : notif.title + "：") + notif.text + extraCount;
                h.subNotifView.setText(summary);
                h.subNotifView.setTextColor(theme.isLight ? 0xB8141824 : 0xCCE2E8F0);
                h.subNotifView.setTypeface(typeface);
                h.subNotifView.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(11.8f));
                h.subNotifView.setVisibility(View.VISIBLE);
            } else {
                h.subNotifView.setVisibility(View.GONE);
            }

            h.popupIndicator.setVisibility(hasPopupChildren ? View.VISIBLE : View.GONE);
            boolean showIndicator = !hasNotif && NotificationDisplayPolicy.shouldShowUnreadIndicator(notifMode, hasUnread);
            String badgeTxt = showIndicator ? NotificationDisplayPolicy.formatCountBadge(notifCount) : "";
            if (showIndicator && !badgeTxt.isEmpty()) {
                h.unreadBadge.setVisibility(View.GONE);
                h.unreadCountPill.setText(badgeTxt);
                h.unreadCountPill.setVisibility(View.VISIBLE);
            } else if (showIndicator) {
                h.unreadBadge.setVisibility(View.VISIBLE);
                h.unreadCountPill.setVisibility(View.GONE);
            } else {
                h.unreadBadge.setVisibility(View.GONE);
                h.unreadCountPill.setVisibility(View.GONE);
            }

            float mul = getRowSpacingMultiplier();
            if (useFavCards) {
                int desiredCardState = (hasNotif || showIndicator) ? 1 : 0;
                if (h.favCardState != desiredCardState) {
                    h.cardRow.setBackground(cloneFavCardBackground(desiredCardState == 1));
                    h.favCardState = desiredCardState;
                }
                int vPad = dp(6.5f * mul);
                h.cardRow.setPadding(dp(10), vPad, dp(14), vPad);
                outerWrap.setPadding(0, dp(2.2f * mul), dp(4), dp(2.2f * mul));
            } else {
                if (h.favCardState != -1) {
                    h.cardRow.setBackground(null);
                    h.favCardState = -1;
                }
                int vPad = dp((isFav ? 8.5f : 6.0f) * mul);
                h.cardRow.setPadding(dp(2), vPad, dp(12), vPad);
                outerWrap.setPadding(0, 0, 0, 0);
            }
            return outerWrap;
        }
    }

    /** 极克制 App Pop-up 微指示小箭头（仅在首页已挂载子应用集合的行尾显示）。 */
    private static final class PopupChevronView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        PopupChevronView(Context ctx, int color, float dp) {
            super(ctx);
            paint.setColor(color);
            paint.setAlpha(112);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.3f * dp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w * 0.5f, cy = h * 0.5f;
            float dx = w * 0.22f, dy = h * 0.26f;
            path.reset();
            path.moveTo(cx - dx, cy - dy);
            path.lineTo(cx + dx, cy);
            path.lineTo(cx - dx, cy + dy);
            c.drawPath(path, paint);
        }
    }

    // ---------- 图标重塑与设置入口 ----------
    private final Runnable debouncedLazyIconRefresh = () -> {
        if (isStarted && streamAdapter != null) {
            streamAdapter.notifyDataSetChanged();
        }
    };

    private final Runnable onLazyIconReady = () -> {
        uiHandler.removeCallbacks(debouncedLazyIconRefresh);
        uiHandler.postDelayed(debouncedLazyIconRefresh, 40L);
    };

    Drawable getShapedIcon(AppEntry app) {
        if (iconShaper == null) return app != null ? app.rawIcon : null;
        return iconShaper.getOrShapeIcon(app, theme, dpUnit, launcherApps, onLazyIconReady);
    }

    private void shapeIconInBg(AppEntry app) {
        if (iconShaper != null) {
            iconShaper.shapeInBackground(app, theme, dpUnit);
        }
    }

    private AppEntry createSettingsAppEntry() {
        AppEntry a = buildAppEntry(new ComponentName(this, MainActivity.class), Process.myUserHandle(), "流光桌面设置");
        a.idKey = "__niagara_settings__";
        a.label = "流光桌面设置";
        a.rawIcon = getDrawable(android.R.drawable.sym_def_app_icon);
        return a;
    }

    private boolean isXiaoBuApp(AppEntry a) {
        if (a == null) return false;
        if ("virtual_xiaobu_ai".equals(a.idKey)) return true;
        if (a.component != null) {
            String p = a.component.getPackageName().toLowerCase(Locale.ROOT);
            if (p.contains("speechassist") || p.contains("breeno") || "com.oppo.quicksearchbox".equals(p)) {
                return true;
            }
        }
        if (a.label != null) {
            String lb = a.label.toLowerCase(Locale.ROOT);
            if (lb.contains("小布") || lb.contains("breeno") || lb.contains("speech assist")) {
                return true;
            }
        }
        return false;
    }

    private boolean launchColorOsXiaoBu() {
        String[] actions = new String[]{
            "heytap.intent.action.ACTIVATE_SPEECH_ASSIST",
            "com.heytap.speechassist.ACTION_START_SPEECH",
            Intent.ACTION_ASSIST,
            Intent.ACTION_VOICE_COMMAND
        };
        for (String act : actions) {
            try {
                Intent it = new Intent(act);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(it);
                return true;
            } catch (Throwable ignored) {}
        }

        String[] pkgs = new String[]{
            "com.heytap.speechassist",
            "com.coloros.speechassist",
            "com.heytap.breeno",
            "com.oppo.quicksearchbox"
        };
        for (String p : pkgs) {
            try {
                Intent it = getPackageManager().getLaunchIntentForPackage(p);
                if (it != null) {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(it);
                    return true;
                }
            } catch (Throwable ignored) {}
            try {
                Intent it = new Intent(Intent.ACTION_ASSIST);
                it.setPackage(p);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(it);
                return true;
            } catch (Throwable ignored) {}
        }

        String[] acts = new String[]{
            "com.heytap.speechassist.launcher.speech.SpeechLauncherActivity",
            "com.heytap.speechassist.core.SpeechActivity",
            "com.heytap.speechassist.gui.activity.SpeechMainActivity",
            "com.coloros.speechassist.SpeechActivity"
        };
        for (String p : pkgs) {
            for (String act : acts) {
                try {
                    Intent ci = new Intent();
                    ci.setComponent(new ComponentName(p, act));
                    ci.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(ci);
                    return true;
                } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    private void injectXiaoBuIfAvailable(List<AppEntry> loaded) {
        for (AppEntry a : loaded) {
            if (isXiaoBuApp(a)) return;
        }
        try {
            Intent it = new Intent("heytap.intent.action.ACTIVATE_SPEECH_ASSIST");
            List<ResolveInfo> resolves = getPackageManager().queryIntentActivities(it, 0);
            if (resolves != null && !resolves.isEmpty()) {
                ResolveInfo ri = resolves.get(0);
                AppEntry xb = new AppEntry();
                xb.idKey = "virtual_xiaobu_ai";
                CharSequence cs = ri.loadLabel(getPackageManager());
                xb.rawLabel = (cs != null && cs.length() > 0) ? cs.toString() : "小布助手";
                xb.label = xb.rawLabel;
                String[] keys = PinyinEngine.buildSearchKeys(xb.label);
                xb.fullPy = keys[0];
                xb.iniPy = keys[1];
                xb.t9Digits = keys[2];
                xb.t9Full = keys[3];
                xb.groupChar = PinyinEngine.groupLetter(xb.label);
                try { xb.rawIcon = ri.loadIcon(getPackageManager()); } catch (Throwable ignored) {}
                if (xb.rawIcon == null) xb.rawIcon = getDrawable(android.R.drawable.sym_def_app_icon);
                shapeIconInBg(xb);
                loaded.add(xb);
                return;
            }
        } catch (Throwable ignored) {}

        String[] pkgs = new String[]{"com.heytap.speechassist", "com.coloros.speechassist", "com.heytap.breeno", "com.oppo.quicksearchbox"};
        for (String p : pkgs) {
            try {
                PackageInfo pi = getPackageManager().getPackageInfo(p, 0);
                if (pi != null) {
                    AppEntry xb = new AppEntry();
                    xb.idKey = "virtual_xiaobu_ai";
                    xb.rawLabel = "小布助手";
                    xb.label = "小布助手";
                    String[] keys = PinyinEngine.buildSearchKeys(xb.label);
                    xb.fullPy = keys[0];
                    xb.iniPy = keys[1];
                    xb.t9Digits = keys[2];
                    xb.t9Full = keys[3];
                    xb.groupChar = PinyinEngine.groupLetter(xb.label);
                    try {
                        xb.rawIcon = pi.applicationInfo.loadIcon(getPackageManager());
                    } catch (Throwable ignored) {}
                    if (xb.rawIcon == null) {
                        xb.rawIcon = getDrawable(android.R.drawable.sym_def_app_icon);
                    }
                    shapeIconInBg(xb);
                    loaded.add(xb);
                    return;
                }
            } catch (Throwable ignored) {}
        }

        if (ColorOsBackgroundPolicy.isOplusDevice()) {
            AppEntry xb = new AppEntry();
            xb.idKey = "virtual_xiaobu_ai";
            xb.rawLabel = "小布助手";
            xb.label = "小布助手";
            String[] keys = PinyinEngine.buildSearchKeys(xb.label);
            xb.fullPy = keys[0];
            xb.iniPy = keys[1];
            xb.t9Digits = keys[2];
            xb.t9Full = keys[3];
            xb.groupChar = PinyinEngine.groupLetter(xb.label);
            xb.rawIcon = getDrawable(android.R.drawable.sym_def_app_icon);
            shapeIconInBg(xb);
            loaded.add(xb);
        }
    }

    private boolean launchWebShortcutAsStandalone(AppEntry app, Bundle opts) {
        if (app == null) return false;
        String label = app.label != null ? app.label : "";

        String pkg = null;
        if (app.shortcutInfo != null) {
            pkg = app.shortcutInfo.getPackage();
        } else if (app.shortcutIntent != null && app.shortcutIntent.getPackage() != null) {
            pkg = app.shortcutIntent.getPackage();
        } else if (app.component != null) {
            pkg = app.component.getPackageName();
        }

        String targetUrl = null;
        if (app.shortcutIntent != null && app.shortcutIntent.getData() != null) {
            targetUrl = app.shortcutIntent.getData().toString();
        } else if (app.shortcutInfo != null) {
            String id = app.shortcutInfo.getId();
            if (id != null && (id.startsWith("http://") || id.startsWith("https://"))) {
                targetUrl = id;
            }
        }
        if (targetUrl == null || targetUrl.isEmpty()) {
            return false;
        }

        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl));
        if (pkg != null && !pkg.isEmpty()) {
            intent.setPackage(pkg);
        }

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT);

        intent.putExtra("org.chromium.chrome.extra.LAUNCH_AS_PWA", true);
        intent.putExtra("org.chromium.chrome.browser.webapp_url", targetUrl);
        intent.putExtra("org.chromium.chrome.browser.webapp_id", targetUrl);
        intent.putExtra("org.chromium.chrome.browser.webapp_title", label.isEmpty() ? "Web App" : label);
        intent.putExtra("org.chromium.chrome.browser.webapp_display_mode", 1);
        intent.putExtra("org.chromium.chrome.browser.theme_color", 0xFF18181B);

        Bundle cctBundle = new Bundle();
        cctBundle.putBinder("android.support.customtabs.extra.SESSION", null);
        cctBundle.putBinder("androidx.browser.customtabs.extra.SESSION", null);
        intent.putExtras(cctBundle);
        intent.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", 0xFF18181B);
        intent.putExtra("androidx.browser.customtabs.extra.TOOLBAR_COLOR", 0xFF18181B);
        intent.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        intent.putExtra("android.support.customtabs.extra.ENABLE_URLBAR_HIDING", true);
        intent.putExtra("android.support.customtabs.extra.EXTRA_ENABLE_INSTANT_APPS", true);

        try {
            startActivity(intent, opts);
            return true;
        } catch (Throwable t) {
            try {
                intent.setPackage(null);
                startActivity(intent, opts);
                return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private void launchApp(AppEntry app) {
        launchApp(app, null);
    }

    private void launchApp(AppEntry app, View sourceView) {
        if (app == null) return;
        if (app == virtualSettingsApp) {
            hideSoftKeyboard();
            openControlCenterSheet();
            return;
        }

        // 专门适配 ColorOS 小布助手 AI：拦截并使用 ColorOS 专属助手通道唤醒
        if (isXiaoBuApp(app)) {
            if (launchColorOsXiaoBu()) {
                final AppEntry launchedApp = app;
                AppExecutors.getInstance().diskIO().execute(() -> recordAppLaunch(launchedApp));
                hideSoftKeyboard();
                uiHandler.postDelayed(() -> {
                    if (searchActive) closeInstantSearch();
                }, 380);
                return;
            }
        }

        try {
            // 1. 传入源图标锚点与平滑展开动画，让进出应用的系统过渡更跟手
            Rect sourceBounds = null;
            Bundle opts = null;
            if (sourceView != null && sourceView.getWidth() > 0 && sourceView.getHeight() > 0) {
                int[] loc = new int[2];
                sourceView.getLocationOnScreen(loc);
                sourceBounds = new Rect(loc[0], loc[1], loc[0] + sourceView.getWidth(), loc[1] + sourceView.getHeight());
                if (Build.VERSION.SDK_INT >= 23) {
                    opts = ActivityOptions.makeClipRevealAnimation(sourceView, 0, 0, sourceView.getWidth(), sourceView.getHeight()).toBundle();
                }
            } else if (Build.VERSION.SDK_INT >= 24) {
                opts = ActivityOptions.makeBasic().toBundle();
            }

            UserHandle targetUser = app.user != null ? app.user : Process.myUserHandle();
            boolean launched = false;

            if (app.isShortcut) {
                // 1. 系统快捷方式：优先使用 LauncherApps 原生启动
                if (app.shortcutInfo != null && launcherApps != null) {
                    try {
                        launcherApps.startShortcut(app.shortcutInfo, null, opts);
                        launched = true;
                    } catch (Throwable t1) {
                        try {
                            launcherApps.startShortcut(app.shortcutInfo.getPackage(), app.shortcutInfo.getId(), null, null, targetUser);
                            launched = true;
                        } catch (Throwable t2) {
                            launched = false;
                        }
                    }
                }
                // 2. 若原生快捷方式启动失败，或者属于独立 Web 快捷方式，使用 PWA 独立窗口规范启动
                if (!launched) {
                    if (launchWebShortcutAsStandalone(app, opts)) {
                        launched = true;
                    } else if (app.shortcutIntent != null) {
                        try {
                            startActivity(app.shortcutIntent, opts);
                            launched = true;
                        } catch (Throwable ignored) {
                            startActivity(app.shortcutIntent);
                            launched = true;
                        }
                    } else if (app.component != null) {
                        Intent pkgFallback = getPackageManager().getLaunchIntentForPackage(app.component.getPackageName());
                        if (pkgFallback != null) {
                            pkgFallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(pkgFallback);
                            launched = true;
                        }
                    }
                }
            } else {
                // 四级安全启动链：LauncherApps(带动画) → LauncherApps(无选项) → 显式 Component Intent → PackageManager 兜底
                if (launcherApps != null && app.component != null) {
                    try {
                        launcherApps.startMainActivity(app.component, targetUser, sourceBounds, opts);
                        launched = true;
                    } catch (Throwable t1) {
                        try {
                            launcherApps.startMainActivity(app.component, targetUser, null, null);
                            launched = true;
                        } catch (Throwable ignored) {}
                    }
                }
                if (!launched && app.component != null && targetUser.equals(Process.myUserHandle())) {
                    try {
                        Intent explicit = new Intent(Intent.ACTION_MAIN)
                                .addCategory(Intent.CATEGORY_LAUNCHER)
                                .setComponent(app.component)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                        startActivity(explicit);
                        launched = true;
                    } catch (Throwable ignored) {}
                }
                if (!launched && app.component != null) {
                    Intent fallback = getPackageManager().getLaunchIntentForPackage(app.component.getPackageName());
                    if (fallback != null) {
                        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                        startActivity(fallback);
                        launched = true;
                    }
                }
            }

            if (!launched) {
                throw new IllegalStateException("launch failed for " + app.idKey);
            }

            // 2. 启动记录放入后台线程计算，主线程 0 负载
            final AppEntry launchedApp = app;
            AppExecutors.getInstance().diskIO().execute(() -> recordAppLaunch(launchedApp));

            hideSoftKeyboard();
            uiHandler.postDelayed(() -> {
                if (searchActive) closeInstantSearch();
            }, 380);
        } catch (Throwable t) {
            // 启动异常容错：若常规启动被系统拒绝且属于小布助手，转由专属通道唤醒
            if (isXiaoBuApp(app) && launchColorOsXiaoBu()) {
                final AppEntry launchedApp = app;
                AppExecutors.getInstance().diskIO().execute(() -> recordAppLaunch(launchedApp));
                hideSoftKeyboard();
                return;
            }
            Toast.makeText(this, "无法启动 " + app.label, Toast.LENGTH_SHORT).show();
        }
    }

    private void recordAppLaunch(AppEntry app) {
        if (app == null || app.idKey == null || prefsStore == null) return;
        prefsStore.recordAppLaunchBatched(app.idKey, System.currentTimeMillis());
    }

    // ---------- 底部毛玻璃抽屉与控制中心 ----------
    private Dialog showBottomSheetDialog(View contentView) {
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) {
            currentSheetDialog.dismiss();
        }
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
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

    private TextView makeSheetButton(String label, final Runnable onClick) {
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

    private void addGridButtons(LinearLayout parent, List<TextView> buttons, int cols) {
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

    private void addSheetSectionHeader(LinearLayout parent, String title) {
        TextView tv = makeText(title, 12.5f, theme.accent, true);
        tv.setPadding(dp(4), dp(16), 0, dp(2));
        parent.addView(tv);
    }

    private void applyWallpaperAndThemePreset(final int styleIdx) {
        prefs.edit().putInt(K_THEME_IDX, styleIdx).apply();
        Toast.makeText(this, "已切换为「" + AuroraTheme.SHORT_PALETTE_NAMES[styleIdx] + "」并同步昼夜壁纸", Toast.LENGTH_SHORT).show();
        final Context appCtx = getApplicationContext();
        final SharedPreferences sp = prefs;
        AppExecutors.getInstance().diskIO().execute(() -> {
            Bitmap bmp = null;
            try {
                bmp = AuroraBackdropView.renderAuroraWallpaper(appCtx, styleIdx);
                AuroraBackdropView.saveAndApplySystemWallpaper(appCtx, bmp);
                int phase = AuroraTheme.resolveSolarPhase(appCtx);
                sp.edit()
                        .putInt(K_WALL_STYLE_IDX, styleIdx)
                        .putInt("wall_applied_phase_v3", phase)
                        .apply();
            } catch (Throwable ignored) {
            } finally {
                if (bmp != null && !bmp.isRecycled()) bmp.recycle();
            }
        });
        recreate();
    }

    private int resolveStatusBarMode() {
        if (prefs.contains(K_STATUS_BAR_MODE)) {
            return Math.max(HeroStatusBarView.MODE_SMART,
                    Math.min(HeroStatusBarView.MODE_FULL, prefs.getInt(K_STATUS_BAR_MODE, HeroStatusBarView.MODE_SMART)));
        }
        int migrated = HeroStatusBarView.MODE_SMART;
        if (prefs.getBoolean("status_bar_full_v1", false)) {
            migrated = HeroStatusBarView.MODE_FULL;
        } else if (!prefs.getBoolean("smart_battery_only_v1", true)) {
            migrated = HeroStatusBarView.MODE_ALWAYS_BATTERY;
        }
        prefs.edit().putInt(K_STATUS_BAR_MODE, migrated).apply();
        return migrated;
    }

    private void showStatusBarModePickerDialog() {
        int cur = resolveStatusBarMode();
        showSingleChoiceDialog("顶部状态栏信息", HeroStatusBarView.STATUS_MODE_NAMES, cur, idx -> {
            prefs.edit().putInt(K_STATUS_BAR_MODE, idx).apply();
            if (niagaraHeaderView != null) niagaraHeaderView.setStatusBarMode(idx);
            Toast.makeText(MainActivity.this, "已设为：" + HeroStatusBarView.STATUS_MODE_NAMES[idx], Toast.LENGTH_SHORT).show();
        });
    }

    private void showNotifModePickerDialog() {
        int cur = prefsStore != null
                ? prefsStore.getNotifDisplayMode() : NotificationDisplayPolicy.MODE_BADGE_ONLY;
        showSingleChoiceDialog("通知显示方式", NotificationDisplayPolicy.MODE_NAMES, cur, idx -> {
            if (prefsStore != null) prefsStore.setNotifDisplayMode(idx);
            rebuildStreamRows();
            Toast.makeText(MainActivity.this,
                    "已设为：" + NotificationDisplayPolicy.MODE_SHORT_NAMES[idx], Toast.LENGTH_SHORT).show();
        });
    }

    private void openControlCenterSheet() {
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) {
            currentSheetDialog.dismiss();
        }
        currentSheetDialog = SettingsSheetController.show(new SettingsSheetController.Host() {
            @Override public android.content.Context getContext() { return MainActivity.this; }
            @Override public SharedPreferences getPrefs() { return prefs; }
            @Override public AuroraTheme getThemeObj() { return theme; }
            @Override public Typeface getTypeface() { return typeface; }
            @Override public float getDp() { return dpUnit; }
            @Override public float sp(float size) { return MainActivity.this.sp(size); }
            @Override public int getFavoritesCount() { return prefsStore.getFavs().size(); }
            @Override public int getHiddenCount() { return prefsStore.getHiddenList().size(); }
            @Override public String getCurrentIconShapeName() {
                int idx = prefsStore.getIconShape(ICON_SHAPES.length);
                return ICON_SHAPES[idx].split(" · ")[0];
            }
            @Override public String getCurrentIconPackName() {
                String pkg = prefsStore.getIconPackPkg();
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
                int idx = Math.max(0, Math.min(DENSITY_NAMES.length - 1, prefsStore.getRowDensity()));
                return DENSITY_NAMES[idx];
            }
            @Override public String getCurrentCoinActionName() {
                int idx = Math.max(0, Math.min(COIN_ACTIONS.length - 1, prefs.getInt(K_COIN_TAP_ACTION, 1)));
                return COIN_ACTIONS[idx];
            }
            @Override public String getCurrentClockStyleName() {
                int idx = Math.max(0, Math.min(NiagaraHeaderView.CLOCK_STYLE_NAMES.length - 1,
                        prefs.getInt(K_CLOCK_STYLE, NiagaraHeaderView.CLOCK_CLASSIC)));
                return NiagaraHeaderView.CLOCK_STYLE_NAMES[idx].split(" · ")[0];
            }
            @Override public String getCurrentSearchEngineName() {
                return MainActivity.this.getCurrentSearchEngineName();
            }
            @Override public int getPinnedWidgetCount() {
                return widgetHelper != null ? widgetHelper.getPinnedWidgets(prefs).size() : 0;
            }
            @Override public void showDeviceStatus() { showDeviceStatusDialog(); }
            @Override public void showPickFavorites() { showPickFavoritesDialog(); }
            @Override public void showReorderFavorites() { showReorderFavoritesDialog(); }
            @Override public void applyThemePreset(int styleIdx) { applyWallpaperAndThemePreset(styleIdx); }
            @Override public void pickGalleryWallpaper() {
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(pick, REQ_PICK_WALL); }
                catch (Throwable t) { Toast.makeText(MainActivity.this, "无法打开相册", Toast.LENGTH_SHORT).show(); }
            }
            @Override public void onDimPercentChanged(int pct, boolean commit) {
                if (commit) prefs.edit().putInt(K_DIM_PCT, pct).apply();
                if (backdropView != null) backdropView.updateDimPercent(pct);
            }
            @Override public void onWallLockOnlyChanged(boolean lockOnly) {
                prefs.edit().putBoolean("wall_lock_only_v1", lockOnly).apply();
                int styleIdx = Math.max(0, Math.min(5, prefs.getInt(K_WALL_STYLE_IDX, prefs.getInt(K_THEME_IDX, 0))));
                applyWallpaperAndThemePreset(styleIdx);
            }
            @Override public void onFlowAnimChanged(boolean on) {
                prefs.edit().putBoolean(K_FLOW_ANIM, on).apply();
                if (backdropView != null) backdropView.updateAnimateFlow(on);
            }
            @Override public void showIconShapePicker() {
                final int curShape = prefsStore.getIconShape(ICON_SHAPES.length);
                showSingleChoiceDialog("选择图标造型", ICON_SHAPES, curShape, idx -> {
                    prefsStore.setIconShape(idx);
                    if (iconShaper != null) iconShaper.clearFolderIconCache();
                    loadInstalledAppsAsync();
                });
            }
            @Override public void showIconPackPicker() { showIconPackPickerDialog(); }
            @Override public void onShowIconsChanged(boolean on) {
                prefsStore.setShowIcons(on);
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
            }
            @Override public void onOneHandGravityChanged(boolean on) {
                prefs.edit().putBoolean(K_ONE_HAND_GRAVITY, on).apply();
                applyOneHandedListPadding();
            }
            @Override public void onSurfaceUnreadHomeChanged(boolean on) {
                prefs.edit().putBoolean(K_SURFACE_UNREAD_HOME, on).apply();
                rebuildStreamRows();
            }
            @Override public void onShowMediaChanged(boolean on) {
                prefs.edit().putBoolean(K_SHOW_MEDIA, on).apply();
                bindActiveMediaSessionAsync();
            }
            @Override public void onShowAgendaChanged(boolean on) {
                prefs.edit().putBoolean(K_SHOW_AGENDA, on).apply();
                if (on && checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_CAL_PERM);
                } else {
                    refreshCalendarAgenda();
                }
            }
            @Override public void openWidgetManager() { showWidgetManagerDialog(); }
            @Override public void showCoinActionPicker() { showCoinActionPickerDialog(); }
            @Override public void showFontPicker() {
                final int curFont = prefs.getInt(K_FONT_IDX, 1);
                showSingleChoiceDialog("选择字体风格", FONT_NAMES, curFont, idx -> {
                    prefs.edit().putInt(K_FONT_IDX, idx).apply();
                    recreate();
                });
            }
            @Override public void onTextScaleChanged(float scale, boolean commit) {
                textScale = scale;
                if (commit) prefs.edit().putFloat(K_TEXT_SCALE, scale).apply();
                if (niagaraHeaderView != null) niagaraHeaderView.applyTextScale(scale);
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
                applyOneHandedListPadding();
            }
            @Override public void onUse24HChanged(boolean use24h) {
                prefs.edit().putBoolean(K_USE_24H, use24h).apply();
                if (niagaraHeaderView != null) niagaraHeaderView.setUse24Hour(use24h);
            }
            @Override public void showClockStylePicker() {
                showClockStylePickerDialog();
            }
            @Override public String getCurrentStatusBarModeName() {
                return HeroStatusBarView.STATUS_MODE_NAMES[resolveStatusBarMode()].split("（")[0];
            }
            @Override public void showStatusBarModePicker() {
                showStatusBarModePickerDialog();
            }
            @Override public void onFavCardsChanged(boolean on) {
                prefsStore.setFavCards(on);
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
            }
            @Override public void showDensityPicker() {
                final int curDensity = prefsStore.getRowDensity();
                showSingleChoiceDialog("列表疏密程度", DENSITY_NAMES, curDensity, idx -> {
                    prefsStore.setRowDensity(idx);
                    if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
                    applyOneHandedListPadding();
                });
            }
            @Override public void onPullDownSearchChanged(boolean on) {
                prefs.edit().putBoolean(K_PULL_DOWN_SEARCH, on).apply();
            }
            @Override public void onWaveIdleDotsChanged(boolean dots) {
                prefs.edit().putBoolean(K_WAVE_IDLE_DOTS, dots).apply();
                if (rightWaveBar != null) rightWaveBar.setIdleDotsMode(dots);
                if (leftGhostWaveBar != null) leftGhostWaveBar.setIdleDotsMode(dots);
            }
            @Override public void onWaveAdaptiveAlphaChanged(boolean adaptive) {
                prefs.edit().putBoolean(K_WAVE_ADAPTIVE_ALPHA, adaptive).apply();
                syncWaveBarSymbolsAndData(prefsStore.getHiddenSet());
            }
            @Override public void showSearchEnginePicker() {
                showSearchEnginePickerDialog();
            }
            @Override public void onCoinLeftChanged(boolean left) {
                prefs.edit().putBoolean(K_COIN_LEFT, left).apply();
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
            @Override public void onDoubleTapLockChanged(boolean on) {
                prefs.edit().putBoolean(K_DOUBLE_TAP_LOCK, on).apply();
            }
            @Override public String getCurrentNotifModeName() {
                int mode = prefsStore != null
                        ? prefsStore.getNotifDisplayMode() : NotificationDisplayPolicy.MODE_BADGE_ONLY;
                return NotificationDisplayPolicy.MODE_SHORT_NAMES[NotificationDisplayPolicy.clampMode(mode)];
            }
            @Override public void showNotifModePicker() {
                showNotifModePickerDialog();
            }
            @Override public void onKeepAliveChanged(boolean on) {
                prefs.edit().putBoolean(K_KEEP_ALIVE, on).apply();
                if (on) KeepAliveService.startServiceSafely(MainActivity.this);
                else KeepAliveService.stopServiceSafely(MainActivity.this);
            }
            @Override public void onBiometricHideChanged(boolean on) {
                prefs.edit().putBoolean(K_BIOMETRIC_HIDE, on).apply();
            }
            @Override public void openStickyNoteEditor() { promptEditStickyNote(); }
            @Override public void openCreateFolder() { promptCreateFolder(null); }
            @Override public void openHiddenApps() { authenticateThen(MainActivity.this::showHiddenAppsDialog); }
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
            @Override public void openHomeSettings() {
                startIntentSafely(new Intent(Settings.ACTION_HOME_SETTINGS));
            }
            @Override public void openBatteryOptimizationSettings() {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:" + getPackageName()));
                if (!startIntentSilently(i)) {
                    startIntentSafely(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                }
            }
            @Override public void openColorOsBackgroundSettings() {
                if (ColorOsBackgroundPolicy.isOplusDevice()) {
                    for (Intent cand : ColorOsBackgroundPolicy.buildColorOsBackgroundIntents(getPackageName())) {
                        if (startIntentSilently(cand)) return;
                    }
                }
                startIntentSafely(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            }
            @Override public void openUsageAccessSettings() {
                Intent direct = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                if (!startIntentSilently(direct)) {
                    startIntentSafely(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                }
            }
            @Override public void openAccessibilitySettings() {
                String cn = new ComponentName(MainActivity.this, GestureLockService.class).flattenToString();
                Intent i = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                        .putExtra(Intent.EXTRA_COMPONENT_NAME, cn);
                if (!startIntentSilently(i)) startIntentSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
            @Override public void openNotificationListenerSettings() {
                startIntentSafely(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            }
        });
    }

    // ---------- 全系毛玻璃弹窗与选择器（彻底废除原生黑框 AlertDialog） ----------
    interface IntSelectCallback { void onSelect(int idx); }

    private void showIconPackPickerDialog() {
        List<IconPackManager.PackInfo> packs = IconPackManager.discoverIconPacks(this);
        String curPkg = prefsStore.getIconPackPkg();
        String[] labels = new String[packs.size() + 1];
        final String[] pkgs = new String[packs.size() + 1];
        labels[0] = "系统默认（应用自带图标 + 造型重塑）";
        pkgs[0] = "";
        int sel = 0;
        for (int i = 0; i < packs.size(); i++) {
            IconPackManager.PackInfo p = packs.get(i);
            labels[i + 1] = p.label + "  (" + p.packageName + ")";
            pkgs[i + 1] = p.packageName;
            if (p.packageName.equals(curPkg)) sel = i + 1;
        }
        if (packs.isEmpty()) {
            Toast.makeText(this, "未检测到已安装的第三方图标包 APK（支持 Nova / ADW 规范图标包）", Toast.LENGTH_LONG).show();
        }
        showSingleChoiceDialog("选择第三方图标包", labels, sel, idx -> {
            final String chosen = pkgs[idx];
            final String chosenName = labels[idx].split("  \\(")[0];
            prefsStore.setIconPackPkg(chosen);
            if (iconShaper != null) iconShaper.clearFolderIconCache();
            AppExecutors.getInstance().diskIO().execute(() -> {
                IconPackManager.loadPack(getApplicationContext(), chosen);
                uiHandler.post(() -> {
                    loadInstalledAppsAsync();
                    Toast.makeText(MainActivity.this, "已应用图标包：" + chosenName, Toast.LENGTH_SHORT).show();
                });
            });
        });
    }

    private void showCustomAppIconDialog(final AppEntry app) {
        String activePkg = prefsStore.getIconPackPkg();
        if (activePkg == null || activePkg.isEmpty()) {
            List<IconPackManager.PackInfo> packs = IconPackManager.discoverIconPacks(this);
            if (packs.isEmpty()) {
                Toast.makeText(this, "请先安装并启用一个第三方图标包，或在设置中切换「图标造型 / Niagara Dots」", Toast.LENGTH_LONG).show();
                return;
            }
            activePkg = packs.get(0).packageName;
        }
        final String packPkg = activePkg;
        IconPackManager.loadPack(this, packPkg);
        List<String> names = IconPackManager.getSampleDrawableNames(48);

        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText("为「" + app.label + "」自定义图标", 17.5f, theme.textPrimary, true));
        box.addView(makeText("来自图标包：" + packPkg, 12f, theme.textSecondary, false));

        List<TextView> btns = new ArrayList<>();
        btns.add(makeSheetButton("恢复默认图标", () -> {
            prefsStore.setCustomIconSpec(app.idKey, "");
            if (iconShaper != null) iconShaper.clearFolderIconCache();
            app.shapedIcon = null;
            if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
            dismiss.run();
        }));
        for (final String dName : names) {
            btns.add(makeSheetButton(dName, () -> {
                prefsStore.setCustomIconSpec(app.idKey, packPkg + "|" + dName);
                if (iconShaper != null) iconShaper.clearFolderIconCache();
                app.shapedIcon = null;
                if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
                Toast.makeText(MainActivity.this, "已更换图标：" + dName, Toast.LENGTH_SHORT).show();
                dismiss.run();
            }));
        }
        addGridButtons(box, btns, 2);
        holder[0] = showBottomSheetDialog(box);
    }

    private void showWidgetManagerDialog() {
        if (widgetHelper == null) return;
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText("首页原生桌面微件 (Widgets)", 18f, theme.textPrimary, true));
        TextView tip = makeText("可添加系统时钟、天气、便签、待办等原生小组件到首页顶部，长按微件可调高度或移除。", 12.2f, theme.textSecondary, false);
        tip.setPadding(0, dp(3), 0, dp(10));
        box.addView(tip);

        List<WidgetHostHelper.PinnedWidget> pinned = widgetHelper.getPinnedWidgets(prefs);
        if (!pinned.isEmpty()) {
            addSheetSectionHeader(box, "已添加到首页 (" + pinned.size() + ")");
            List<TextView> remBtns = new ArrayList<>();
            for (final WidgetHostHelper.PinnedWidget pw : pinned) {
                remBtns.add(makeSheetButton("移除微件 #" + pw.id + " (" + pw.heightDp + "dp)", () -> {
                    widgetHelper.removeWidget(prefs, pw.id);
                    refreshHomeWidgets();
                    dismiss.run();
                    showWidgetManagerDialog();
                }));
            }
            addGridButtons(box, remBtns, 1);
        }

        addSheetSectionHeader(box, "选择要添加的系统微件");
        final List<AppWidgetProviderInfo> providers = widgetHelper.getAllProviders();
        final PackageManager pm = getPackageManager();
        List<TextView> pBtns = new ArrayList<>();
        int cap = 0;
        for (final AppWidgetProviderInfo info : providers) {
            if (info == null || info.provider == null) continue;
            CharSequence lb = info.loadLabel(pm);
            String title = (lb != null && lb.length() > 0) ? lb.toString().trim() : info.provider.getShortClassName();
            pBtns.add(makeSheetButton(title, () -> {
                dismiss.run();
                widgetHelper.requestAddWidget(MainActivity.this, prefs, info, () -> {
                    refreshHomeWidgets();
                    Toast.makeText(MainActivity.this, "已添加微件到首页顶部", Toast.LENGTH_SHORT).show();
                });
            }));
            if (++cap >= 36) break;
        }
        if (pBtns.isEmpty()) {
            box.addView(makeText("当前设备未发现可用的第三方桌面微件", 13f, theme.textSecondary, false));
        } else {
            addGridButtons(box, pBtns, 2);
        }
        holder[0] = showBottomSheetDialog(box);
    }

    private void showCoinActionPickerDialog() {
        int cur = Math.max(0, Math.min(COIN_ACTIONS.length - 1, prefs.getInt(K_COIN_TAP_ACTION, 1)));
        showSingleChoiceDialog("悬浮按钮轻点动作", COIN_ACTIONS, cur, idx -> {
            prefs.edit().putInt(K_COIN_TAP_ACTION, idx).apply();
            applyCoinButtonConfig();
            Toast.makeText(MainActivity.this, "已设为：" + COIN_ACTIONS[idx], Toast.LENGTH_SHORT).show();
        });
    }

    private void showClockStylePickerDialog() {
        int cur = Math.max(0, Math.min(NiagaraHeaderView.CLOCK_STYLE_NAMES.length - 1,
                prefs.getInt(K_CLOCK_STYLE, NiagaraHeaderView.CLOCK_CLASSIC)));
        showSingleChoiceDialog("时钟排版风格", NiagaraHeaderView.CLOCK_STYLE_NAMES, cur, idx -> {
            prefs.edit().putInt(K_CLOCK_STYLE, idx).apply();
            if (niagaraHeaderView != null) niagaraHeaderView.applyClockStyle(idx);
            applyOneHandedListPadding();
            Toast.makeText(MainActivity.this, "已切换为：" + NiagaraHeaderView.CLOCK_STYLE_NAMES[idx], Toast.LENGTH_SHORT).show();
        });
    }

    private void showSearchEnginePickerDialog() {
        int cur = Math.max(0, Math.min(SEARCH_ENGINE_NAMES.length - 1, prefs.getInt(K_SEARCH_ENGINE, 0)));
        showSingleChoiceDialog("默认网页搜索引擎", SEARCH_ENGINE_NAMES, cur, idx -> {
            prefs.edit().putInt(K_SEARCH_ENGINE, idx).apply();
            if (searchActive) rebuildStreamRows();
            Toast.makeText(MainActivity.this, "已设为：" + SEARCH_ENGINE_NAMES[idx], Toast.LENGTH_SHORT).show();
        });
    }

    private void showSingleChoiceDialog(String title, String[] items, int selected, final IntSelectCallback cb) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText(title, 17.5f, theme.textPrimary, true));
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean sel = (i == selected);
            TextView rowBtn = makeText((sel ? "✓  " : "    ") + items[i], 14.2f, sel ? theme.accent : theme.textPrimary, sel);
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

    private AppPickerSheet.Host appPickerHost() {
        return new AppPickerSheet.Host() {
            @Override public Context getContext() { return MainActivity.this; }
            @Override public AuroraTheme getThemeObj() { return theme; }
            @Override public Typeface getTypeface() { return typeface; }
            @Override public float getDp() { return dpUnit; }
            @Override public float sp(float size) { return MainActivity.this.sp(size); }
        };
    }

    private void showPickFavoritesDialog() {
        final Set<String> hidden = prefsStore.getHiddenSet();
        final List<AppEntry> candidates = new ArrayList<>();
        for (AppEntry a : allApps) if (!hidden.contains(a.idKey)) candidates.add(a);
        final List<String> curFavs = prefsStore.getFavs();

        currentSheetDialog = AppPickerSheet.showMultiSelect(
                appPickerHost(),
                "勾选第一页常用应用",
                "点击下方字母栏快速筛选，或直接输入拼音查找",
                candidates,
                curFavs,
                "调整顺序",
                this::showReorderFavoritesDialog,
                "保存常用",
                updated -> {
                    prefsStore.saveFavs(updated);
                    inAllAppsMode = false;
                    updateFirstPageExtrasVisibility();
                    rebuildStreamRows();
                    Toast.makeText(MainActivity.this, "已更新常用应用（共 " + updated.size() + " 个）", Toast.LENGTH_SHORT).show();
                });
    }

    private void showReorderFavoritesDialog() {
        final List<String> favs = prefsStore.getFavs();
        currentSheetDialog = AppPickerSheet.showDragReorder(
                appPickerHost(),
                "调整常用应用顺序",
                "按住左侧手柄上下拖拽，或点击右侧箭头调整顺序",
                favs,
                allApps,
                ordered -> {
                    prefsStore.saveFavs(ordered);
                    rebuildStreamRows();
                });
    }

    // ---------- App Pop-up 关联子应用集合 ----------
    private JSONObject getAppPopupsJson() {
        try { return new JSONObject(prefs.getString(K_APP_POPUPS, "{}")); }
        catch (Throwable t) { return new JSONObject(); }
    }

    private List<String> getAppPopupChildKeysCached(String parentKey) {
        if (parentKey == null || parentKey.isEmpty() || prefsStore == null) return Collections.emptyList();
        List<String> keys = prefsStore.getAppPopupsMap().get(parentKey);
        return keys != null ? keys : Collections.emptyList();
    }

    private boolean hasAppPopupChildren(String parentKey) {
        List<String> keys = getAppPopupChildKeysCached(parentKey);
        if (keys.isEmpty()) return false;
        for (String k : keys) {
            if (!k.equals(parentKey) && findAppByKey(k) != null) return true;
        }
        return false;
    }

    private List<AppEntry> getAppPopupChildren(AppEntry parent) {
        if (parent == null) return Collections.emptyList();
        List<String> keys = getAppPopupChildKeysCached(parent.idKey);
        if (keys.isEmpty()) return Collections.emptyList();
        List<AppEntry> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String k : keys) {
            if (k.equals(parent.idKey) || !seen.add(k)) continue;
            AppEntry a = findAppByKey(k);
            if (a != null) out.add(a);
        }
        return out;
    }

    private void removeAppPopupChild(AppEntry parent, AppEntry child) {
        if (parent == null || child == null) return;
        try {
            JSONObject obj = getAppPopupsJson();
            JSONArray cur = obj.optJSONArray(parent.idKey);
            if (cur == null) return;
            JSONArray next = new JSONArray();
            for (int i = 0; i < cur.length(); i++) {
                String k = cur.optString(i, "");
                if (!k.isEmpty() && !k.equals(child.idKey)) next.put(k);
            }
            if (next.length() == 0) obj.remove(parent.idKey);
            else obj.put(parent.idKey, next);
            prefs.edit().putString(K_APP_POPUPS, obj.toString()).apply();
            prefsStore.invalidateAppPopupsCache();
            if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
        } catch (Throwable ignored) {}
    }

    private void promptEditAppPopupChildren(final AppEntry parent) {
        if (parent == null) return;
        final List<AppEntry> candidates = new ArrayList<>();
        for (AppEntry a : allApps) {
            if (a == virtualSettingsApp || a.idKey.equals(parent.idKey)) continue;
            candidates.add(a);
        }
        final List<String> curKeys = new ArrayList<>(getAppPopupChildKeysCached(parent.idKey));
        currentSheetDialog = AppPickerSheet.showMultiSelect(
                appPickerHost(),
                "管理「" + parent.label + "」Pop-up",
                "在首页对「" + parent.label + "」右滑即可原地展开所选关联应用",
                candidates,
                curKeys,
                "取消",
                null,
                "保存关联",
                updated -> {
                    try {
                        JSONObject obj = getAppPopupsJson();
                        JSONArray next = new JSONArray();
                        for (String k : updated) next.put(k);
                        if (next.length() == 0) obj.remove(parent.idKey);
                        else obj.put(parent.idKey, next);
                        prefs.edit().putString(K_APP_POPUPS, obj.toString()).apply();
                        prefsStore.invalidateAppPopupsCache();
                        if (streamAdapter != null) streamAdapter.notifyDataSetChanged();
                        Toast.makeText(MainActivity.this,
                                next.length() == 0
                                        ? "已清空「" + parent.label + "」关联 Pop-up"
                                        : "已更新「" + parent.label + "」关联 Pop-up（" + next.length() + " 个应用）",
                                Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {}
                });
    }

    // ---------- 文件夹管理 ----------
    private JSONArray getFoldersArray() {
        return prefsStore != null ? prefsStore.getFoldersArray() : new JSONArray();
    }

    private void saveFoldersArray(JSONArray arr) {
        if (prefsStore != null) prefsStore.saveFoldersArray(arr);
        if (iconShaper != null) iconShaper.clearFolderIconCache();
        rebuildStreamRows();
    }

    private void promptCreateFolder(final AppEntry initialApp) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText("新建弹出式文件夹", 18f, theme.textPrimary, true));
        TextView tip = makeText("输入文件夹名称（如：高频办公、金融支付、影音娱乐）", 12.2f, theme.textSecondary, false);
        tip.setPadding(0, dp(3), 0, dp(10));
        box.addView(tip);

        final EditText input = new EditText(this);
        styleGlassEditText(input, "例如：金融支付 / 常用工具");
        input.setSingleLine(true);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<TextView> btns = new ArrayList<>();
        btns.add(makeSheetButton("取消", dismiss));
        TextView createBtn = makeSheetButton("创建文件夹", () -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) return;
            dismiss.run();
            try {
                JSONArray arr = getFoldersArray();
                JSONObject fo = new JSONObject();
                fo.put("name", name);
                JSONArray aList = new JSONArray();
                if (initialApp != null) aList.put(initialApp.idKey);
                fo.put("apps", aList);
                arr.put(fo);
                saveFoldersArray(arr);
                if (initialApp == null) promptSelectFolderApps(arr.length() - 1);
            } catch (Throwable ignored) {}
        });
        createBtn.setBackground(theme.solidAccentButton(dpUnit, 14));
        createBtn.setTextColor(0xFFFFFFFF);
        btns.add(createBtn);
        addGridButtons(box, btns, 2);

        holder[0] = showBottomSheetDialog(box);
    }

    private void promptSelectFolderApps(final int folderIdx) {
        final JSONArray arr = getFoldersArray();
        final JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return;
        final List<AppEntry> candidates = new ArrayList<>();
        for (AppEntry a : allApps) {
            if (a != virtualSettingsApp) candidates.add(a);
        }
        final List<String> curOrdered = new ArrayList<>();
        JSONArray cur = fo.optJSONArray("apps");
        if (cur != null) {
            for (int i = 0; i < cur.length(); i++) {
                String k = cur.optString(i, "");
                if (!k.isEmpty() && !curOrdered.contains(k)) curOrdered.add(k);
            }
        }
        currentSheetDialog = AppPickerSheet.showMultiSelect(
                appPickerHost(),
                "勾选「" + fo.optString("name") + "」内应用",
                "按字母或名称快速筛选",
                candidates,
                curOrdered,
                "取消",
                null,
                "保存文件夹",
                updated -> {
                    try {
                        JSONArray next = new JSONArray();
                        for (String k : updated) next.put(k);
                        fo.put("apps", next);
                        saveFoldersArray(arr);
                    } catch (Throwable ignored) {}
                });
    }

    private void promptRenameFolder(final int folderIdx) {
        final JSONArray arr = getFoldersArray();
        final JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return;
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText("重命名文件夹", 18f, theme.textPrimary, true));
        final EditText input = new EditText(this);
        styleGlassEditText(input, "输入新的文件夹名称");
        input.setText(fo.optString("name", "文件夹"));
        input.setSelection(input.getText().length());
        input.setSingleLine(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(10);
        box.addView(input, ilp);

        List<TextView> btns = new ArrayList<>();
        btns.add(makeSheetButton("取消", dismiss));
        TextView saveBtn = makeSheetButton("保存名称", () -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) return;
            try {
                fo.put("name", name);
                saveFoldersArray(arr);
            } catch (Throwable ignored) {}
            dismiss.run();
        });
        saveBtn.setBackground(theme.solidAccentButton(dpUnit, 14));
        saveBtn.setTextColor(0xFFFFFFFF);
        btns.add(saveBtn);
        addGridButtons(box, btns, 2);

        holder[0] = showBottomSheetDialog(box);
    }

    private void promptReorderFolderApps(final int folderIdx) {
        final JSONArray arr = getFoldersArray();
        final JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return;
        final List<String> keys = new ArrayList<>();
        JSONArray cur = fo.optJSONArray("apps");
        if (cur != null) {
            for (int i = 0; i < cur.length(); i++) {
                String k = cur.optString(i, "");
                if (!k.isEmpty() && !keys.contains(k)) keys.add(k);
            }
        }
        currentSheetDialog = AppPickerSheet.showDragReorder(
                appPickerHost(),
                "调整「" + fo.optString("name", "文件夹") + "」内应用顺序",
                "按住左侧手柄上下拖拽，或点击右侧箭头调整顺序（首位将用于点击直开）",
                keys,
                allApps,
                ordered -> {
                    try {
                        JSONArray next = new JSONArray();
                        for (String k : ordered) next.put(k);
                        fo.put("apps", next);
                        saveFoldersArray(arr);
                    } catch (Throwable ignored) {}
                });
    }

    private boolean toggleFolderTapLaunchFirst(int folderIdx) {
        JSONArray arr = getFoldersArray();
        JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return false;
        boolean next = !fo.optBoolean("tapLaunchFirst", false);
        try {
            fo.put("tapLaunchFirst", next);
            saveFoldersArray(arr);
        } catch (Throwable ignored) {}
        return next;
    }

    private void promptAddAppToFolder(final AppEntry app) {
        final JSONArray arr = getFoldersArray();
        String[] items = new String[arr.length() + 1];
        for (int i = 0; i < arr.length(); i++) items[i] = arr.optJSONObject(i).optString("name", "文件夹");
        items[arr.length()] = "＋ 新建弹出式文件夹…";
        showSingleChoiceDialog("将「" + app.label + "」加入文件夹", items, 0, w -> {
            if (w == arr.length()) {
                promptCreateFolder(app);
                return;
            }
            try {
                JSONObject fo = arr.getJSONObject(w);
                JSONArray aList = fo.optJSONArray("apps");
                if (aList == null) { aList = new JSONArray(); fo.put("apps", aList); }
                for (int i = 0; i < aList.length(); i++) {
                    if (app.idKey.equals(aList.optString(i))) {
                        Toast.makeText(this, "「" + app.label + "」已在该文件夹中", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                aList.put(app.idKey);
                saveFoldersArray(arr);
                Toast.makeText(this, "已加入「" + fo.optString("name") + "」", Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        });
    }

    // ---------- 音乐控制与日程查询 ----------
    private MediaSessionManager mediaSessionMgr;
    private MediaController activeMediaController;
    private boolean mediaListening = false;
    private String lastMediaPkg = "";
    private PendingIntent lastMediaContentIntent = null;
    private boolean lastMediaPlaying = false;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionChangeListener =
            l -> uiHandler.post(this::bindActiveMediaSessionAsync);
    private final MediaController.Callback mediaControllerCb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { updateMediaCardUi(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { updateMediaCardUi(); }
        @Override public void onSessionDestroyed() { uiHandler.post(MainActivity.this::bindActiveMediaSessionAsync); }
    };
    private final Runnable mediaProgressTicker = this::updateMediaCardUi;

    private static int scoreMediaState(PlaybackState st) {
        if (st == null) return 0;
        int s = st.getState();
        if (s == PlaybackState.STATE_PLAYING) return 4;
        if (s == PlaybackState.STATE_BUFFERING || s == PlaybackState.STATE_CONNECTING) return 3;
        if (s == PlaybackState.STATE_PAUSED) return 2;
        if (s == PlaybackState.STATE_STOPPED || s == PlaybackState.STATE_ERROR || s == PlaybackState.STATE_NONE) return 0;
        return 1;
    }

    private static boolean isControllerActivePlayback(PlaybackState st) {
        if (st == null) return false;
        int s = st.getState();
        return s == PlaybackState.STATE_PLAYING
                || s == PlaybackState.STATE_BUFFERING
                || s == PlaybackState.STATE_CONNECTING;
    }

    private static boolean sameSessionToken(MediaController a, MediaController b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        try {
            return java.util.Objects.equals(a.getSessionToken(), b.getSessionToken());
        } catch (Throwable t) {
            return false;
        }
    }

    private MediaController resolveBestMediaController() {
        ComponentName cn = new ComponentName(this, NotificationHubService.class);
        MediaController chosen = null;
        int bestScore = -1;
        boolean bestHasMeta = false;
        try {
            if (mediaSessionMgr == null) {
                mediaSessionMgr = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            }
            if (mediaSessionMgr != null) {
                List<MediaController> list = mediaSessionMgr.getActiveSessions(cn);
                if (list != null) {
                    for (MediaController mc : list) {
                        if (mc == null) continue;
                        int score = scoreMediaState(mc.getPlaybackState());
                        boolean hasMeta = mc.getMetadata() != null;
                        if (chosen == null
                                || score > bestScore
                                || (score == bestScore && hasMeta && !bestHasMeta)) {
                            chosen = mc;
                            bestScore = score;
                            bestHasMeta = hasMeta;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (chosen == null) {
            NotificationHubService.MediaNotifInfo mi = NotificationHubService.activeMediaNotif;
            if (mi != null && mi.token != null) {
                try {
                    chosen = new MediaController(this, mi.token);
                } catch (Throwable ignored) {}
            }
        }
        return chosen;
    }

    private void bindActiveMediaSession() {
        bindActiveMediaSessionAsync();
    }

    private void bindActiveMediaSessionAsync() {
        if (!isStarted || niagaraHeaderView == null) return;
        if (!prefs.getBoolean(K_SHOW_MEDIA, true)) {
            detachMediaSessionListeners();
            niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
            applyOneHandedListPadding();
            return;
        }
        AppExecutors.getInstance().computation().execute(() -> {
            final MediaController chosen = resolveBestMediaController();
            uiHandler.post(() -> applyBoundMediaController(chosen));
        });
    }

    private void bindActiveMediaSessionSyncIfNeeded() {
        if (activeMediaController != null) return;
        if (!prefs.getBoolean(K_SHOW_MEDIA, true)) return;
        applyBoundMediaController(resolveBestMediaController());
    }

    private void applyBoundMediaController(MediaController chosen) {
        if (!isStarted || niagaraHeaderView == null) return;
        if (!prefs.getBoolean(K_SHOW_MEDIA, true)) return;
        if (!mediaListening && mediaSessionMgr != null) {
            try {
                ComponentName cn = new ComponentName(this, NotificationHubService.class);
                mediaSessionMgr.addOnActiveSessionsChangedListener(sessionChangeListener, cn, uiHandler);
                mediaListening = true;
            } catch (Throwable ignored) {}
        }
        if (!sameSessionToken(activeMediaController, chosen)) {
            if (activeMediaController != null) {
                try { activeMediaController.unregisterCallback(mediaControllerCb); } catch (Throwable ignored) {}
            }
            if (chosen != null) {
                try { chosen.registerCallback(mediaControllerCb, uiHandler); } catch (Throwable ignored) {}
            }
            activeMediaController = chosen;
        }
        if (chosen != null) {
            String pkg = chosen.getPackageName();
            if (!TextUtils.isEmpty(pkg)) lastMediaPkg = pkg;
        }
        NotificationHubService.MediaNotifInfo mi = NotificationHubService.activeMediaNotif;
        if (mi != null) {
            if (TextUtils.isEmpty(lastMediaPkg) && !TextUtils.isEmpty(mi.pkg)) lastMediaPkg = mi.pkg;
            if (mi.contentIntent != null && (TextUtils.isEmpty(lastMediaPkg) || lastMediaPkg.equals(mi.pkg))) {
                lastMediaContentIntent = mi.contentIntent;
            }
        }
        updateMediaCardUi();
    }

    private void detachMediaSessionListeners() {
        uiHandler.removeCallbacks(mediaProgressTicker);
        if (mediaSessionMgr != null && mediaListening) {
            try { mediaSessionMgr.removeOnActiveSessionsChangedListener(sessionChangeListener); } catch (Throwable ignored) {}
            mediaListening = false;
        }
        if (activeMediaController != null) {
            try { activeMediaController.unregisterCallback(mediaControllerCb); } catch (Throwable ignored) {}
            activeMediaController = null;
        }
    }

    private void updateMediaCardUi() {
        uiHandler.removeCallbacks(mediaProgressTicker);
        if (niagaraHeaderView == null) return;
        if (!prefs.getBoolean(K_SHOW_MEDIA, true)) {
            boolean wasVis = niagaraHeaderView.isMediaVisible();
            niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
            if (wasVis) applyOneHandedListPadding();
            return;
        }
        boolean wasVisible = niagaraHeaderView.isMediaVisible();
        MediaController mc = activeMediaController;
        NotificationHubService.MediaNotifInfo mi = NotificationHubService.activeMediaNotif;
        MediaMetadata meta = null;
        PlaybackState st = null;
        String pkg = "";
        if (mc != null) {
            try { meta = mc.getMetadata(); } catch (Throwable ignored) {}
            try { st = mc.getPlaybackState(); } catch (Throwable ignored) {}
            try { pkg = mc.getPackageName(); } catch (Throwable ignored) {}
        }
        if (TextUtils.isEmpty(pkg) && mi != null && !TextUtils.isEmpty(mi.pkg)) {
            pkg = mi.pkg;
        }
        if (!TextUtils.isEmpty(pkg)) {
            lastMediaPkg = pkg;
        }
        if (mi != null && mi.contentIntent != null && (TextUtils.isEmpty(pkg) || pkg.equals(mi.pkg))) {
            lastMediaContentIntent = mi.contentIntent;
        }

        // 无活跃会话且无媒体通知时隐藏媒体条
        boolean hasMatchingNotif = mi != null && (!TextUtils.isEmpty(mi.title) || mi.token != null)
                && (TextUtils.isEmpty(pkg) || pkg.equals(mi.pkg));
        if (mc == null && !hasMatchingNotif) {
            niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
            if (wasVisible) applyOneHandedListPadding();
            return;
        }

        boolean playing = isControllerActivePlayback(st);
        lastMediaPlaying = playing;

        String title = null;
        String artist = null;
        Bitmap art = null;
        long dur = 0L;
        if (meta != null) {
            title = meta.getString(MediaMetadata.METADATA_KEY_TITLE);
            if (TextUtils.isEmpty(title)) title = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            if (TextUtils.isEmpty(title)) title = meta.getString(MediaMetadata.METADATA_KEY_ALBUM);
            artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (TextUtils.isEmpty(artist)) artist = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
            if (TextUtils.isEmpty(artist)) artist = meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
            art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            dur = meta.getLong(MediaMetadata.METADATA_KEY_DURATION);
        }
        if (TextUtils.isEmpty(title) && hasMatchingNotif && !TextUtils.isEmpty(mi.title)) {
            title = mi.title;
        }
        if (TextUtils.isEmpty(artist) && hasMatchingNotif && !TextUtils.isEmpty(mi.artist)) {
            artist = mi.artist;
        }
        if (TextUtils.isEmpty(title)) {
            // 仅在会话处于播放/缓冲/暂停态时使用应用名兜底，避免已停止的幽灵会话占位
            if (scoreMediaState(st) >= 2 && !TextUtils.isEmpty(pkg)) {
                AppEntry app = findAppByPackage(pkg);
                title = (app != null && !TextUtils.isEmpty(app.label)) ? app.label : "正在播放媒体";
            } else {
                niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
                if (wasVisible) applyOneHandedListPadding();
                return;
            }
        }
        if (TextUtils.isEmpty(artist)) {
            artist = playing ? "正在播放" : "已暂停";
        }

        long pos = st == null ? 0L : st.getPosition();
        if (playing && st != null && st.getLastPositionUpdateTime() > 0) {
            pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        }
        niagaraHeaderView.updateMedia(art, title, artist, playing, pos, dur);
        if (!wasVisible) applyOneHandedListPadding();
        if (playing && isResumed && dur > 0) uiHandler.postDelayed(mediaProgressTicker, 1000L);
    }

    private static void dispatchMediaButtonToController(MediaController mc, int keyCode) {
        if (mc == null) return;
        try {
            long t = SystemClock.uptimeMillis();
            mc.dispatchMediaButtonEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, keyCode, 0));
            mc.dispatchMediaButtonEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, keyCode, 0));
        } catch (Throwable ignored) {}
    }

    private void triggerMediaTransport(int which) {
        bindActiveMediaSessionSyncIfNeeded();
        int keyCode = (which == 0) ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                : (which == 2) ? KeyEvent.KEYCODE_MEDIA_NEXT
                : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;

        MediaController mc = activeMediaController;
        if (mc != null) {
            PlaybackState st = null;
            try { st = mc.getPlaybackState(); } catch (Throwable ignored) {}
            boolean playing = st != null ? isControllerActivePlayback(st) : lastMediaPlaying;
            long actions = st != null ? st.getActions() : 0L;
            MediaController.TransportControls tc = mc.getTransportControls();
            try {
                if (which == 0) {
                    if (tc != null && (actions == 0L || (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0)) {
                        tc.skipToPrevious();
                    } else {
                        dispatchMediaButtonToController(mc, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                    }
                } else if (which == 2) {
                    if (tc != null && (actions == 0L || (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0)) {
                        tc.skipToNext();
                    } else {
                        dispatchMediaButtonToController(mc, KeyEvent.KEYCODE_MEDIA_NEXT);
                    }
                } else {
                    lastMediaPlaying = !playing;
                    if (niagaraHeaderView != null) {
                        niagaraHeaderView.setOptimisticPlaying(!playing);
                    }
                    if (playing) {
                        if (tc != null && (actions == 0L || (actions & (PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)) != 0)) {
                            tc.pause();
                        } else {
                            dispatchMediaButtonToController(mc, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                        }
                    } else {
                        if (tc != null && (actions == 0L || (actions & (PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_PAUSE)) != 0)) {
                            tc.play();
                        } else {
                            dispatchMediaButtonToController(mc, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                        }
                    }
                }
            } catch (Throwable t) {
                dispatchMediaButtonToController(mc, keyCode);
            }
            uiHandler.removeCallbacks(mediaProgressTicker);
            uiHandler.postDelayed(mediaProgressTicker, 320L);
            return;
        }

        // 兜底：无活跃 MediaController 时直接向系统音频通道派发标准媒体按键事件
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                long t = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, keyCode, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, keyCode, 0));
                if (which == 1 && niagaraHeaderView != null) {
                    lastMediaPlaying = !lastMediaPlaying;
                    niagaraHeaderView.setOptimisticPlaying(lastMediaPlaying);
                }
                uiHandler.postDelayed(this::bindActiveMediaSessionAsync, 320L);
            }
        } catch (Throwable ignored) {}
    }

    private boolean sendPendingIntentWithBal(PendingIntent pi) {
        if (pi == null) return false;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(this, 0, null, null, null, null, opts.toBundle());
            } else {
                pi.send();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void launchMediaPlayerApp() {
        bindActiveMediaSessionSyncIfNeeded();
        MediaController mc = activeMediaController;
        NotificationHubService.MediaNotifInfo mi = NotificationHubService.activeMediaNotif;

        String pkg = "";
        if (mc != null) {
            try { pkg = mc.getPackageName(); } catch (Throwable ignored) {}
        }
        if (TextUtils.isEmpty(pkg)) pkg = lastMediaPkg;
        if (TextUtils.isEmpty(pkg) && mi != null) pkg = mi.pkg;

        // 1. 优先尝试 MediaSession 绑定的直达 PendingIntent（带 API 34 BAL 显式授权）
        if (mc != null) {
            try {
                if (sendPendingIntentWithBal(mc.getSessionActivity())) return;
            } catch (Throwable ignored) {}
        }
        // 2. 尝试媒体通知携带的 contentIntent（网易云/QQ音乐等常把直达播放页挂在通知上）
        PendingIntent notifPi = (mi != null && mi.contentIntent != null
                && (TextUtils.isEmpty(pkg) || pkg.equals(mi.pkg)))
                ? mi.contentIntent : lastMediaContentIntent;
        if (sendPendingIntentWithBal(notifPi)) return;

        // 3. 通过 LauncherApps 主入口丝滑启动（复用带锚点缩放动画的 launchApp）
        if (!TextUtils.isEmpty(pkg)) {
            AppEntry app = findAppByPackage(pkg);
            if (app != null) {
                launchApp(app, niagaraHeaderView != null ? niagaraHeaderView.getMediaBarView() : null);
                return;
            }
            // 4. PackageManager 兜底启动
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (startIntentSilently(i)) return;
                }
            } catch (Throwable ignored) {}
        }
        Toast.makeText(this, "未找到对应的音乐播放器应用", Toast.LENGTH_SHORT).show();
    }

    private long nextEventId = -1, nextEventStart, nextEventEnd;

    private void refreshCalendarAgenda() {
        if (niagaraHeaderView == null) return;
        if (!prefs.getBoolean(K_SHOW_AGENDA, false)
                || checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            niagaraHeaderView.updateAgenda(null);
            applyOneHandedListPadding();
            return;
        }
        AppExecutors.getInstance().computation().execute(() -> {
            String summary = null;
            long eid = -1, b0 = 0, e0 = 0;
            Cursor c = null;
            try {
                long now = System.currentTimeMillis();
                Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
                ContentUris.appendId(ub, now);
                ContentUris.appendId(ub, now + 48L * 3600 * 1000);
                c = getContentResolver().query(ub.build(),
                        new String[]{CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                                CalendarContract.Instances.BEGIN, CalendarContract.Instances.END},
                        CalendarContract.Instances.END + ">?", new String[]{String.valueOf(now)},
                        CalendarContract.Instances.BEGIN + " ASC");
                if (c != null && c.moveToFirst()) {
                    eid = c.getLong(0);
                    String t = c.getString(1);
                    b0 = c.getLong(2);
                    e0 = c.getLong(3);
                    SimpleDateFormat hm = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);
                    summary = (TextUtils.isEmpty(t) ? "未命名日程" : t) + " · " + hm.format(new Date(b0));
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.close();
            }
            final String fSum = summary;
            final long fId = eid, fb = b0, fe = e0;
            uiHandler.post(() -> {
                nextEventId = fId;
                nextEventStart = fb;
                nextEventEnd = fe;
                if (niagaraHeaderView != null) {
                    niagaraHeaderView.updateAgenda(fSum);
                    applyOneHandedListPadding();
                }
            });
        });
    }

    private void openActiveCalendarEvent() {
        if (nextEventId < 0) return;
        Intent i = new Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, nextEventId))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, nextEventStart)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, nextEventEnd);
        startIntentSafely(i);
    }

    // ---------- 辅助工具方法 ----------
    private final Runnable debouncedReloadAppsTask = () -> {
        reloadTaskScheduled = false;
        if (!isStarted) {
            pendingReloadApps = true;
            return;
        }
        loadInstalledAppsAsync();
    };

    private void scheduleAppsReload(long delayMs) {
        if (!isStarted) {
            pendingReloadApps = true;
            return;
        }
        uiHandler.removeCallbacks(debouncedReloadAppsTask);
        reloadTaskScheduled = true;
        uiHandler.postDelayed(debouncedReloadAppsTask, delayMs);
    }

    private final LauncherApps.Callback pkgChangeCallback = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) {
            scheduleAppsReload(500L);
        }
        @Override public void onPackageAdded(String p, UserHandle u) {
            scheduleAppsReload(500L);
        }
        @Override public void onPackageChanged(String p, UserHandle u) {
            scheduleAppsReload(500L);
        }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) {
            scheduleAppsReload(500L);
        }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) {
            scheduleAppsReload(500L);
        }
        @Override public void onShortcutsChanged(String packageName, List<ShortcutInfo> shortcuts, UserHandle user) {
            if (shortcuts == null || shortcuts.isEmpty()) return;
            boolean hasPinned = false;
            for (ShortcutInfo s : shortcuts) {
                if (s != null && s.isPinned()) {
                    hasPinned = true;
                    break;
                }
            }
            if (hasPinned) {
                scheduleAppsReload(1500L);
            }
        }
    };

    private List<ShortcutInfo> queryAppShortcuts(AppEntry app) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1 || launcherApps == null
                || app == null || app.component == null) {
            return Collections.emptyList();
        }
        try {
            if (!launcherApps.hasShortcutHostPermission()) return Collections.emptyList();
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setPackage(app.component.getPackageName());
            q.setActivity(app.component);
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                    | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                    | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            List<ShortcutInfo> res = launcherApps.getShortcuts(q, app.user != null ? app.user : Process.myUserHandle());
            return res == null ? Collections.<ShortcutInfo>emptyList() : res;
        } catch (SecurityException | NoSuchMethodError e) {
            return Collections.emptyList();
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    private void promptRenameApp(final AppEntry app) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(makeText("自定义应用名称", 18f, theme.textPrimary, true));
        TextView tip = makeText("原名：" + app.rawLabel + "（留空保存即可恢复默认名称）", 12.2f, theme.textSecondary, false);
        tip.setPadding(0, dp(3), 0, dp(10));
        box.addView(tip);

        final EditText input = new EditText(this);
        styleGlassEditText(input, app.rawLabel);
        input.setText(prefsStore.getAlias(app.idKey));
        input.setSingleLine(true);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<TextView> btns = new ArrayList<>();
        btns.add(makeSheetButton("恢复原名", () -> {
            prefsStore.setAlias(app.idKey, "");
            loadInstalledAppsAsync();
            dismiss.run();
        }));
        TextView saveBtn = makeSheetButton("保存名称", () -> {
            String val = input.getText().toString().trim();
            prefsStore.setAlias(app.idKey, val);
            loadInstalledAppsAsync();
            dismiss.run();
        });
        saveBtn.setBackground(theme.solidAccentButton(dpUnit, 14));
        saveBtn.setTextColor(0xFFFFFFFF);
        btns.add(saveBtn);
        addGridButtons(box, btns, 2);

        holder[0] = showBottomSheetDialog(box);
    }

    private Runnable pendingAuthTask;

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
            if (i == null) { task.run(); return; }
            pendingAuthTask = task;
            startActivityForResult(i, REQ_CRED_UNLOCK);
        }
    }

    private void showHiddenAppsDialog() {
        final List<String> hidden = prefsStore.getHiddenList();
        if (hidden.isEmpty()) {
            Toast.makeText(this, "当前没有隐藏的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = new String[hidden.size()];
        for (int i = 0; i < hidden.size(); i++) {
            AppEntry a = findAppByKey(hidden.get(i));
            names[i] = a != null ? a.label : hidden.get(i);
        }
        showSingleChoiceDialog("已隐藏的应用（点选恢复显示到桌面）", names, 0, w -> {
            final String k = hidden.get(w);
            hidden.remove(k);
            prefsStore.saveHidden(hidden);
            rebuildStreamRows();
            Toast.makeText(this, "已恢复显示：" + names[w], Toast.LENGTH_SHORT).show();
        });
    }

    private File appCacheFile() {
        return new File(getFilesDir(), "niagara_apps_cache.json");
    }

    private void writeDiskAppCache() {
        final List<AppEntry> copy = new ArrayList<>(allApps);
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                JSONArray arr = new JSONArray();
                for (AppEntry a : copy) {
                    if (a == null || a.component == null || a.isShortcut) continue;
                    JSONArray item = new JSONArray();
                    item.put(a.component.flattenToString()).put(a.userSerial).put(a.rawLabel);
                    arr.put(item);
                }
                try (OutputStream out = new FileOutputStream(appCacheFile())) {
                    out.write(arr.toString().getBytes("UTF-8"));
                }
            } catch (Throwable ignored) {}
        });
    }

    private void readDiskAppCacheAsync() {
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                File f = appCacheFile();
                if (!f.exists()) return;
                byte[] buf = new byte[(int) f.length()];
                try (InputStream in = new FileInputStream(f)) {
                    int off = 0, n;
                    while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
                }
                JSONArray arr = new JSONArray(new String(buf, "UTF-8"));
                final List<AppEntry> cached = new ArrayList<>(arr.length());
                for (int i = 0; i < arr.length(); i++) {
                    JSONArray r = arr.getJSONArray(i);
                    ComponentName cn = ComponentName.unflattenFromString(r.getString(0));
                    UserHandle u = getUserBySerial(r.getLong(1));
                    if (cn != null && u != null) {
                        cached.add(buildAppEntry(cn, u, r.getString(2)));
                    }
                }
                sortAppList(cached);
                uiHandler.post(() -> {
                    if (isFinishing() || isDestroyed() || !allApps.isEmpty()) return;
                    allApps.addAll(cached);
                    rebuildAllAppsIndex();
                    rebuildStreamRows();
                });
            } catch (Throwable ignored) {}
        });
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
            final Context appCtx = getApplicationContext();
            AppExecutors.getInstance().diskIO().execute(() -> {
                Bitmap bmp = null;
                try {
                    bmp = AuroraBackdropView.decodeDownsampledBitmap(appCtx, uri);
                    if (bmp != null) {
                        AuroraBackdropView.saveAndApplySystemWallpaper(appCtx, bmp);
                        prefs.edit()
                                .putInt(K_THEME_IDX, 7)
                                .putInt(K_WALL_STYLE_IDX, -1)
                                .remove("wall_applied_phase_v3")
                                .apply();
                        uiHandler.post(() -> {
                            if (!isFinishing() && !isDestroyed()) recreate();
                        });
                    }
                } catch (Throwable e) {
                    uiHandler.post(() -> Toast.makeText(MainActivity.this, "壁纸设置失败", Toast.LENGTH_SHORT).show());
                } finally {
                    if (bmp != null && !bmp.isRecycled()) bmp.recycle();
                }
            });
            return;
        }

        if (requestCode == REQ_EXPORT_JSON) {
            final Map<String, ?> snapshot = new HashMap<>(prefs.getAll());
            AppExecutors.getInstance().diskIO().execute(() -> {
                try {
                    String json = LauncherPrefsStore.encodeBackupJson(snapshot);
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out == null) throw new IllegalStateException("无法写入目标文件");
                        out.write(json.getBytes("UTF-8"));
                    }
                    uiHandler.post(() -> Toast.makeText(MainActivity.this, "备份已导出到本地文件", Toast.LENGTH_SHORT).show());
                } catch (Throwable e) {
                    uiHandler.post(() -> Toast.makeText(MainActivity.this, "导出失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            });
        } else if (requestCode == REQ_IMPORT_JSON) {
            AppExecutors.getInstance().diskIO().execute(() -> {
                try {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IllegalStateException("无法读取备份文件");
                        byte[] buf = new byte[4096];
                        int n;
                        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    }
                    prefsStore.applyBackupJson(bo.toString("UTF-8"));
                    uiHandler.post(() -> {
                        if (iconShaper != null) iconShaper.clearFolderIconCache();
                        Toast.makeText(MainActivity.this, "配置已导入", Toast.LENGTH_SHORT).show();
                        if (!isFinishing() && !isDestroyed()) recreate();
                    });
                } catch (Throwable e) {
                    uiHandler.post(() -> Toast.makeText(MainActivity.this, "导入失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            });
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQ_CAL_PERM) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                refreshCalendarAgenda();
            } else {
                prefs.edit().putBoolean(K_SHOW_AGENDA, false).apply();
            }
        } else if (requestCode == REQ_WEATHER_LOC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "已授权，正在同步实时天气...", Toast.LENGTH_SHORT).show();
                WeatherSyncEngine.refreshSolarLocationAsync(this);
                WeatherSyncEngine.fetchWeatherAsync(this, true, s -> refreshWeatherPill());
            } else {
                Toast.makeText(this, "未授予位置权限，可开启通知读取同步系统天气", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private Object backCallbackObj;

    private void registerAndroid13BackCallback() {
        if (Build.VERSION.SDK_INT >= 34 && backCallbackObj == null) {
            android.window.OnBackAnimationCallback cb = new android.window.OnBackAnimationCallback() {
                @Override
                public void onBackStarted(android.window.BackEvent backEvent) {
                    if (popupController != null && popupController.isShowing()) return;
                    if ((inAllAppsMode || searchActive) && streamListView != null) {
                        streamListView.setPivotX(streamListView.getWidth() * 0.5f);
                        streamListView.setPivotY(streamListView.getHeight() * 0.5f);
                    }
                }
                @Override
                public void onBackProgressed(android.window.BackEvent backEvent) {
                    if (popupController != null && popupController.isShowing()) return;
                    if ((inAllAppsMode || searchActive) && streamListView != null) {
                        float p = backEvent.getProgress();
                        float s = 1f - 0.08f * p;
                        streamListView.setScaleX(s);
                        streamListView.setScaleY(s);
                        streamListView.setAlpha(1f - 0.35f * p);
                    }
                }
                @Override
                public void onBackCancelled() {
                    if (streamListView != null) {
                        streamListView.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(140).withLayer().start();
                    }
                }
                @Override
                public void onBackInvoked() {
                    if (streamListView != null) {
                        streamListView.setScaleX(1f);
                        streamListView.setScaleY(1f);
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
        if (popupController != null && popupController.isShowing()) {
            popupController.dismiss(true);
            return;
        }
        if (currentSheetDialog != null && currentSheetDialog.isShowing()) {
            currentSheetDialog.dismiss();
            return;
        }
        if (searchActive) {
            closeInstantSearch();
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

    private void rebuildAllAppsIndex() {
        allAppsByKey.clear();
        allAppsByPkg.clear();
        for (AppEntry a : allApps) {
            if (a != null && a.idKey != null) {
                allAppsByKey.put(a.idKey, a);
                if (!a.isShortcut && a.component != null) {
                    String pkg = a.component.getPackageName();
                    if (!allAppsByPkg.containsKey(pkg)) {
                        allAppsByPkg.put(pkg, a);
                    }
                }
            }
        }
    }

    private AppEntry findAppByKey(String idKey) {
        if (idKey == null || idKey.isEmpty()) return null;
        AppEntry hit = allAppsByKey.get(idKey);
        if (hit != null) return hit;
        for (AppEntry a : allApps) if (idKey.equals(a.idKey)) return a;
        return null;
    }

    private AppEntry findAppByPackage(String pkgName) {
        if (pkgName == null || pkgName.isEmpty()) return null;
        AppEntry hit = allAppsByPkg.get(pkgName);
        if (hit != null) return hit;
        for (AppEntry a : allApps) {
            if (a.component != null && pkgName.equals(a.component.getPackageName())) {
                return a;
            }
        }
        return null;
    }

    private List<String> getStringList(String key) {
        if (prefsStore != null) {
            if (K_FAVS.equals(key)) return prefsStore.getFavs();
            if (K_HIDDEN.equals(key)) return prefsStore.getHiddenList();
            if (K_RECENT_KEYS.equals(key)) return prefsStore.getRecentKeys();
        }
        String raw = prefs.getString(key, "");
        List<String> out = new ArrayList<>();
        if (!raw.isEmpty()) out.addAll(Arrays.asList(raw.split("\\|")));
        return out;
    }

    private void putStringList(String key, List<String> list) {
        if (prefsStore != null) {
            if (K_FAVS.equals(key)) { prefsStore.saveFavs(list); return; }
            if (K_HIDDEN.equals(key)) { prefsStore.saveHidden(list); return; }
        }
        prefs.edit().putString(key, TextUtils.join("|", list)).apply();
    }

    private void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("calc", text));
        Toast.makeText(this, "已复制：" + text, Toast.LENGTH_SHORT).show();
    }

    private boolean startIntentSilently(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean startIntentSafely(Intent i) {
        try {
            startActivity(i);
            return true;
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开对应系统界面", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private void hideSoftKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && searchInput != null) {
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
        if (searchInput != null) searchInput.clearFocus();
    }
}
