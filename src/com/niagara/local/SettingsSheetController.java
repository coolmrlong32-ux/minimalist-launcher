package com.niagara.local;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 极简分组卡片式控制中心与权限体检中心 (SettingsSheetController v3.2.3)：
 * - 顶部权限体检聚焦 4 项核心权限 + ColorOS 后台自启动直达（4/4 就绪自动折叠为单行绿胶囊）；
 * - 主体精简为 3 张清爽分组卡片（外观与排版 / 首页与交互 / 实用工具），彻底剔除臃肿二级折叠与低价值开关；
 * - 24 小时制、单手重心下沉、未读动态浮现、静默圆点与自适应短导轨均固化最佳默认值。
 */
final class SettingsSheetController {

    interface Host {
        Context getContext();
        SharedPreferences getPrefs();
        AuroraTheme getThemeObj();
        Typeface getTypeface();
        float getDp();
        float sp(float size);
        int getFavoritesCount();
        int getHiddenCount();
        String getCurrentIconShapeName();
        String getCurrentFontName();
        String getCurrentDensityName();
        String getCurrentCoinActionName();
        String getCurrentClockStyleName();
        String getCurrentStatusBarModeName();
        String getCurrentNotifModeName();
        void showDeviceStatus();
        void showPickFavorites();
        void showReorderFavorites();
        void applyThemePreset(int styleIdx);
        void pickGalleryWallpaper();
        void showIconShapePicker();
        void showFontPicker();
        void showClockStylePicker();
        void showStatusBarModePicker();
        void showNotifModePicker();
        void onShowMediaChanged(boolean on);
        void showDensityPicker();
        void onPullDownSearchChanged(boolean on);
        void onLeftHandModeChanged(boolean leftHand);
        void showCoinActionPicker();
        void onDoubleTapLockChanged(boolean on);
        void openStickyNoteEditor();
        void openCreateFolder();
        void openHiddenApps();
        void openBackupRestoreDialog();
        void openHomeSettings();
        void openBatteryOptimizationSettings();
        void openColorOsBackgroundSettings();
        void openAccessibilitySettings();
        void openNotificationListenerSettings();
    }

    static Dialog show(final Host host) {
        final Context ctx = host.getContext();
        final SharedPreferences prefs = host.getPrefs();
        final AuroraTheme theme = host.getThemeObj();
        final Typeface tf = host.getTypeface();
        final float dp = host.getDp();

        final List<Runnable> statusRefreshers = new ArrayList<>();

        final Dialog dlg = new Dialog(ctx) {
            @Override
            public void onWindowFocusChanged(boolean hasFocus) {
                super.onWindowFocusChanged(hasFocus);
                if (hasFocus) {
                    for (Runnable r : statusRefreshers) r.run();
                }
            }
        };
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(theme.sheetPanelBackground(dp));

        // 顶部拖拽指示条
        View handle = new View(ctx);
        GradientDrawable hg = new GradientDrawable();
        hg.setColor(theme.textSecondary);
        hg.setCornerRadius(2.5f * dp);
        handle.setBackground(hg);
        handle.setAlpha(0.45f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Math.round(38 * dp), Math.round(4 * dp));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = Math.round(10 * dp);
        hlp.bottomMargin = Math.round(8 * dp);
        root.addView(handle, hlp);

        // 顶部固定导航栏
        LinearLayout topBar = new LinearLayout(ctx);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(Math.round(20 * dp), Math.round(4 * dp), Math.round(16 * dp), Math.round(12 * dp));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        String verName = "3.2.4";
        try {
            String vn = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
            if (vn != null && !vn.isEmpty()) verName = vn;
        } catch (Throwable ignored) {}
        TextView titleTv = makeText(ctx, tf, host.sp(19f), theme.textPrimary, true, "流光桌面设置");
        TextView subTv = makeText(ctx, tf, host.sp(11.5f), theme.textSecondary, false, "v" + verName + " · 极简清爽版");
        subTv.setPadding(0, Math.round(2 * dp), 0, 0);
        titleCol.addView(titleTv);
        titleCol.addView(subTv);
        topBar.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView statusBtn = makeText(ctx, tf, host.sp(12.2f), theme.accent, true, "本机状态");
        statusBtn.setBackground(theme.accentGlowPill(dp, 14));
        statusBtn.setPadding(Math.round(12 * dp), Math.round(6.5f * dp), Math.round(12 * dp), Math.round(6.5f * dp));
        statusBtn.setOnClickListener(v -> {
            dlg.dismiss();
            host.showDeviceStatus();
        });
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sblp.rightMargin = Math.round(8 * dp);
        topBar.addView(statusBtn, sblp);

        FrameLayout closeBtn = new FrameLayout(ctx);
        closeBtn.setBackground(theme.subtleGhostPill(dp, 17));
        VectorGlyphView closeIc = new VectorGlyphView(ctx, VectorGlyphView.IC_CLOSE, theme.textSecondary, dp);
        closeBtn.addView(closeIc, new FrameLayout.LayoutParams(Math.round(14 * dp), Math.round(14 * dp), Gravity.CENTER));
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        topBar.addView(closeBtn, new LinearLayout.LayoutParams(Math.round(34 * dp), Math.round(34 * dp)));

        root.addView(topBar);

        // 顶部分割线
        View topDiv = new View(ctx);
        topDiv.setBackgroundColor(theme.isLight ? 0x12141824 : 0x1AFFFFFF);
        root.addView(topDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(0.8f * dp))));

        // 可滚动内容区
        ScrollView scroll = new ScrollView(ctx);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Math.round(16 * dp), Math.round(10 * dp), Math.round(16 * dp), Math.round(28 * dp));

        // ==================== 顶部核心权限体检（4/4 就绪自动折叠为单行绿胶囊） ====================
        LinearLayout healthBanner = makeGroupCard(ctx, theme, dp);
        LinearLayout bannerRow = makeBaseRow(ctx, dp);
        final VectorGlyphView bannerIcon = new VectorGlyphView(ctx, VectorGlyphView.IC_SHIELD, theme.accent, dp);
        FrameLayout bannerIconWrap = new FrameLayout(ctx);
        GradientDrawable bannerIconBg = new GradientDrawable();
        bannerIconBg.setCornerRadius(9 * dp);
        bannerIconWrap.setBackground(bannerIconBg);
        bannerIconWrap.addView(bannerIcon, new FrameLayout.LayoutParams(Math.round(16 * dp), Math.round(16 * dp), Gravity.CENTER));
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(Math.round(28 * dp), Math.round(28 * dp));
        biLp.rightMargin = Math.round(12 * dp);
        bannerRow.addView(bannerIconWrap, biLp);

        LinearLayout bannerTitleCol = makeTitleCol(ctx, tf, host, theme, dp,
                "系统权限体检", "默认桌面 · 电池白名单 · 无障碍 · 通知使用权");
        bannerRow.addView(bannerTitleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView bannerBadge = makeText(ctx, tf, host.sp(11.6f), theme.accent, true, "");
        bannerBadge.setPadding(Math.round(10 * dp), Math.round(5 * dp), Math.round(10 * dp), Math.round(5 * dp));
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbLp.leftMargin = Math.round(8 * dp);
        bannerRow.addView(bannerBadge, bbLp);
        healthBanner.addView(bannerRow);
        content.addView(healthBanner);

        final LinearLayout gHealthWrap = new LinearLayout(ctx);
        gHealthWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout gHealth = makeGroupCard(ctx, theme, dp);
        LinearLayout.LayoutParams ghLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ghLp.topMargin = Math.round(8 * dp);

        statusRefreshers.add(addHealthCheckRow(ctx, tf, host, theme, dp, gHealth, VectorGlyphView.IC_HOME,
                "设为系统默认桌面", "按 Home 或上滑秒回极简桌面",
                () -> isDefaultHomeApp(ctx), "去设置", host::openHomeSettings));
        addDivider(ctx, theme, dp, gHealth);
        statusRefreshers.add(addHealthCheckRow(ctx, tf, host, theme, dp, gHealth, VectorGlyphView.IC_BATTERY,
                "忽略电池优化", "防止后台被系统异常冻结",
                () -> isIgnoringBatteryOpt(ctx), "去放行", host::openBatteryOptimizationSettings));
        addDivider(ctx, theme, dp, gHealth);
        statusRefreshers.add(addHealthCheckRow(ctx, tf, host, theme, dp, gHealth, VectorGlyphView.IC_LOCK,
                "无障碍手势服务", "支持双击锁屏、一键多任务与下拉通知栏",
                GestureLockService::isRunning, "去开启", host::openAccessibilitySettings));
        addDivider(ctx, theme, dp, gHealth);
        statusRefreshers.add(addNotifHealthRow(ctx, dlg, tf, host, theme, dp, gHealth, statusRefreshers));
        addDivider(ctx, theme, dp, gHealth);
        String oemTitle = ColorOsBackgroundPolicy.isOplusDevice() ? "ColorOS 后台与自启动" : "系统耗电与自启动详情";
        statusRefreshers.add(addHealthCheckRow(ctx, tf, host, theme, dp, gHealth, VectorGlyphView.IC_SHIELD,
                oemTitle, "如无障碍灰显，在详情右上角「允许受限设置」",
                () -> !ColorOsBackgroundPolicy.isBackgroundRestricted(ctx), "已受限", host::openColorOsBackgroundSettings));
        gHealthWrap.addView(gHealth, ghLp);

        int initialOk = countHealthyItems(ctx);
        gHealthWrap.setVisibility(initialOk == 4 ? View.GONE : View.VISIBLE);
        Runnable refreshBanner = () -> {
            int okCount = countHealthyItems(ctx);
            boolean expanded = gHealthWrap.getVisibility() == View.VISIBLE;
            if (okCount == 4) {
                int green = theme.isLight ? 0xFF059669 : 0xFF34D399;
                bannerIcon.setColor(green);
                bannerIconBg.setColor(theme.isLight ? 0x1A10B981 : 0x2634D399);
                bannerBadge.setText(expanded ? "4/4 已就绪 ▴" : "4/4 已就绪 ✓");
                bannerBadge.setTextColor(green);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(theme.isLight ? 0x1A10B981 : 0x2634D399);
                bg.setCornerRadius(12 * dp);
                bannerBadge.setBackground(bg);
            } else {
                int amber = theme.isLight ? 0xFFD97706 : 0xFFFBBF24;
                bannerIcon.setColor(amber);
                bannerIconBg.setColor(theme.isLight ? 0x1AF59E0B : 0x28F59E0B);
                bannerBadge.setText(okCount + "/4 待完善 " + (expanded ? "▴" : "›"));
                bannerBadge.setTextColor(amber);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(theme.isLight ? 0x1AF59E0B : 0x28F59E0B);
                bg.setStroke(Math.max(1, Math.round(0.8f * dp)), 0x55F59E0B);
                bg.setCornerRadius(12 * dp);
                bannerBadge.setBackground(bg);
            }
        };
        statusRefreshers.add(refreshBanner);
        refreshBanner.run();
        healthBanner.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            gHealthWrap.setVisibility(gHealthWrap.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            refreshBanner.run();
        });
        content.addView(gHealthWrap);

        // ==================== 分组 1：外观与排版 ====================
        addGroupTitle(ctx, tf, host, theme, dp, content, "外观与排版");
        LinearLayout gAppearance = makeGroupCard(ctx, theme, dp);

        // 6 色昼夜调色盘
        LinearLayout paletteBox = new LinearLayout(ctx);
        paletteBox.setOrientation(LinearLayout.VERTICAL);
        paletteBox.setPadding(Math.round(14 * dp), Math.round(14 * dp), Math.round(14 * dp), Math.round(12 * dp));

        TextView palLabel = makeText(ctx, tf, host.sp(12.5f), theme.textSecondary, true,
                "日出日落护眼壁纸（" + WeatherSyncEngine.formatSunWindow(ctx) + "）");
        palLabel.setPadding(0, 0, 0, Math.round(10 * dp));
        paletteBox.addView(palLabel);

        LinearLayout orbsRow = new LinearLayout(ctx);
        orbsRow.setOrientation(LinearLayout.HORIZONTAL);
        orbsRow.setGravity(Gravity.CENTER_VERTICAL);
        final int curTheme = Math.max(0, Math.min(AuroraTheme.PRESETS.length - 1, prefs.getInt("theme_idx", AuroraTheme.IDX_DEFAULT)));
        for (int i = 0; i < 6; i++) {
            final int styleIdx = i;
            LinearLayout orbCell = new LinearLayout(ctx);
            orbCell.setOrientation(LinearLayout.VERTICAL);
            orbCell.setGravity(Gravity.CENTER_HORIZONTAL);

            FrameLayout orbWrap = new FrameLayout(ctx);
            View orb = new View(ctx);
            boolean sel = (curTheme == i);
            orb.setBackground(AuroraTheme.paletteOrbPreview(dp, i, sel, theme.isLight));
            orbWrap.addView(orb, new FrameLayout.LayoutParams(Math.round(34 * dp), Math.round(34 * dp), Gravity.CENTER));
            if (sel) {
                TextView check = makeText(ctx, tf, 12f, AuroraTheme.paletteOrbCheckColor(i, theme.isLight), true, "✓");
                check.setGravity(Gravity.CENTER);
                orbWrap.addView(check, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            }
            orbCell.addView(orbWrap);

            String shortLb = AuroraTheme.SHORT_PALETTE_NAMES[i].substring(0, 2);
            TextView lb = makeText(ctx, tf, host.sp(11f), sel ? theme.accent : theme.textSecondary, sel, shortLb);
            lb.setPadding(0, Math.round(4 * dp), 0, 0);
            orbCell.addView(lb);

            orbCell.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                dlg.dismiss();
                host.applyThemePreset(styleIdx);
            });
            orbsRow.addView(orbCell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        paletteBox.addView(orbsRow);
        gAppearance.addView(paletteBox);

        addDivider(ctx, theme, dp, gAppearance);
        addActionRow(ctx, tf, host, theme, dp, gAppearance, VectorGlyphView.IC_WALLPAPER, "从相册选择壁纸", "自动适配昼夜护眼亮度", "", () -> {
            dlg.dismiss();
            host.pickGalleryWallpaper();
        });

        addDivider(ctx, theme, dp, gAppearance);
        addActionRow(ctx, tf, host, theme, dp, gAppearance, VectorGlyphView.IC_SHAPES, "图标造型", "超椭圆、液态玻璃与 Niagara Dots 圆点",
                host.getCurrentIconShapeName(), () -> {
            dlg.dismiss();
            host.showIconShapePicker();
        });

        addDivider(ctx, theme, dp, gAppearance);
        addActionRow(ctx, tf, host, theme, dp, gAppearance, VectorGlyphView.IC_FONT, "字体风格", "调整时钟与列表字体气质",
                host.getCurrentFontName(), () -> {
            dlg.dismiss();
            host.showFontPicker();
        });

        addDivider(ctx, theme, dp, gAppearance);
        addActionRow(ctx, tf, host, theme, dp, gAppearance, VectorGlyphView.IC_CLOCK, "时钟排版风格", "杂志衬线居中 / 锁屏无冒号 / 经典 / 粗体",
                host.getCurrentClockStyleName(), () -> {
            dlg.dismiss();
            host.showClockStylePicker();
        });

        addDivider(ctx, theme, dp, gAppearance);
        addActionRow(ctx, tf, host, theme, dp, gAppearance, VectorGlyphView.IC_DENSITY, "列表疏密程度", "调整应用行垂直呼吸间距",
                host.getCurrentDensityName(), () -> {
            dlg.dismiss();
            host.showDensityPicker();
        });
        content.addView(gAppearance);

        // ==================== 分组 2：首页与交互 ====================
        addGroupTitle(ctx, tf, host, theme, dp, content, "首页与交互");
        LinearLayout gHome = makeGroupCard(ctx, theme, dp);

        addActionRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_STAR, "勾选常用应用", "选择固定在首页的高频应用",
                "已选 " + host.getFavoritesCount() + " 个", () -> {
            dlg.dismiss();
            host.showPickFavorites();
        });

        addDivider(ctx, theme, dp, gHome);
        addActionRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_SORT, "调整常用顺序", "自定义首页应用上下排列", "", () -> {
            dlg.dismiss();
            host.showReorderFavorites();
        });

        addDivider(ctx, theme, dp, gHome);
        addActionRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_BELL, "通知显示方式", "默认仅提示新通知，点进应用自动消点",
                host.getCurrentNotifModeName(), () -> {
            dlg.dismiss();
            host.showNotifModePicker();
        });

        addDivider(ctx, theme, dp, gHome);
        addActionRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_BATTERY, "顶部状态栏信息", "按需电量 / 常显电量 / 温度与运存",
                host.getCurrentStatusBarModeName(), () -> {
            dlg.dismiss();
            host.showStatusBarModePicker();
        });

        addDivider(ctx, theme, dp, gHome);
        addSwitchRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_MUSIC, "顶部媒体控制条", "播放音视频时自动显示毛玻璃播控卡片",
                prefs.getBoolean("show_media", true), host::onShowMediaChanged);

        addDivider(ctx, theme, dp, gHome);
        addActionRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_GESTURE, "悬浮按钮轻点动作", "切换极速搜索、系统多任务、语音或隐藏",
                host.getCurrentCoinActionName(), () -> {
            dlg.dismiss();
            host.showCoinActionPicker();
        });

        addDivider(ctx, theme, dp, gHome);
        addSwitchRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_GESTURE, "左手单手模式", "将悬浮按钮与主字母导轨切换至左侧（双侧均可滑动）",
                prefs.getBoolean("coin_left_v1", false), host::onLeftHandModeChanged);

        addDivider(ctx, theme, dp, gHome);
        addSwitchRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_SEARCH, "首页下拉呼出搜索", "关闭则首页下拉直接展开系统通知栏",
                prefs.getBoolean("pull_down_search_v1", true), host::onPullDownSearchChanged);

        addDivider(ctx, theme, dp, gHome);
        addSwitchRow(ctx, tf, host, theme, dp, gHome, VectorGlyphView.IC_LOCK, "双击空白处熄屏", "点击图标 0 延迟秒开，仅空白区响应双击锁屏",
                prefs.getBoolean("double_tap_lock", true), host::onDoubleTapLockChanged);
        content.addView(gHome);

        // ==================== 分组 3：实用工具 ====================
        addGroupTitle(ctx, tf, host, theme, dp, content, "实用工具");
        LinearLayout gTools = makeGroupCard(ctx, theme, dp);

        addActionRow(ctx, tf, host, theme, dp, gTools, VectorGlyphView.IC_NOTE, "桌面速记便签", "编辑或清空取件码与待办备忘", "", () -> {
            dlg.dismiss();
            host.openStickyNoteEditor();
        });

        addDivider(ctx, theme, dp, gTools);
        addActionRow(ctx, tf, host, theme, dp, gTools, VectorGlyphView.IC_FOLDER, "新建胶囊文件夹", "将同类应用归纳到弹出式胶囊", "", () -> {
            dlg.dismiss();
            host.openCreateFolder();
        });

        addDivider(ctx, theme, dp, gTools);
        addActionRow(ctx, tf, host, theme, dp, gTools, VectorGlyphView.IC_EYE_OFF, "已隐藏的应用", "查看并恢复隐藏的桌面应用",
                host.getHiddenCount() + " 个", () -> {
            dlg.dismiss();
            host.openHiddenApps();
        });

        addDivider(ctx, theme, dp, gTools);
        addActionRow(ctx, tf, host, theme, dp, gTools, VectorGlyphView.IC_BACKUP, "配置备份与还原", "导出或导入本地 JSON 布局备份", "", () -> {
            dlg.dismiss();
            host.openBackupRestoreDialog();
        });

        content.addView(gTools);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 限制最大高度为屏幕 86%，保留顶部壁纸透出感
        int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.86f);
        dlg.setContentView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxH);
            w.setDimAmount(0.42f);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        dlg.show();
        return dlg;
    }

    // ---------- 状态实时检测 ----------
    private static boolean isDefaultHomeApp(Context ctx) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && ctx.getPackageName().equals(ri.activityInfo.packageName);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isIgnoringBatteryOpt(Context ctx) {
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isNotificationListenerEnabled(Context ctx) {
        try {
            String flat = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(ctx.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    private static int countHealthyItems(Context ctx) {
        int ok = 0;
        if (isDefaultHomeApp(ctx)) ok++;
        if (isIgnoringBatteryOpt(ctx)) ok++;
        if (GestureLockService.isRunning()) ok++;
        if (ColorOsBackgroundPolicy.evaluateNotificationHealth(
                isNotificationListenerEnabled(ctx), NotificationHubService.isConnected())
                == ColorOsBackgroundPolicy.NOTIF_CONNECTED) {
            ok++;
        }
        return ok;
    }

    private static Runnable addNotifHealthRow(final Context ctx, final Dialog dlg, Typeface tf, final Host host, final AuroraTheme theme,
                                              final float dp, LinearLayout card, final List<Runnable> allRefreshers) {
        final LinearLayout row = makeBaseRow(ctx, dp);
        row.addView(makeIconWrap(ctx, theme, dp, VectorGlyphView.IC_BELL));
        row.addView(makeTitleCol(ctx, tf, host, theme, dp,
                "通知使用权（兼系统级保活）", "驱动通知胶囊、音乐控制与系统持久绑定"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView badge = makeText(ctx, tf, host.sp(11.6f), theme.accent, true, "");
        badge.setPadding(Math.round(10 * dp), Math.round(5 * dp), Math.round(10 * dp), Math.round(5 * dp));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = Math.round(8 * dp);
        row.addView(badge, blp);

        Runnable refresh = () -> {
            int state = ColorOsBackgroundPolicy.evaluateNotificationHealth(
                    isNotificationListenerEnabled(ctx), NotificationHubService.isConnected());
            if (state == ColorOsBackgroundPolicy.NOTIF_CONNECTED) {
                badge.setText("✓ 已就绪");
                badge.setTextColor(theme.isLight ? 0xFF059669 : 0xFF34D399);
                GradientDrawable g = new GradientDrawable();
                g.setColor(theme.isLight ? 0x1A10B981 : 0x2634D399);
                g.setCornerRadius(12 * dp);
                badge.setBackground(g);
            } else {
                badge.setText(state == ColorOsBackgroundPolicy.NOTIF_DISCONNECTED ? "已断开 · 重连 ›" : "去授权 ›");
                badge.setTextColor(theme.isLight ? 0xFFD97706 : 0xFFFBBF24);
                GradientDrawable g = new GradientDrawable();
                g.setColor(theme.isLight ? 0x1AF59E0B : 0x28F59E0B);
                g.setStroke(Math.max(1, Math.round(0.8f * dp)), 0x55F59E0B);
                g.setCornerRadius(12 * dp);
                badge.setBackground(g);
            }
        };
        refresh.run();

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            int state = ColorOsBackgroundPolicy.evaluateNotificationHealth(
                    isNotificationListenerEnabled(ctx), NotificationHubService.isConnected());
            if (state == ColorOsBackgroundPolicy.NOTIF_DISCONNECTED) {
                NotificationHubService.requestRebindSafe(ctx);
                android.widget.Toast.makeText(ctx, "已请求系统重新连接通知服务…", android.widget.Toast.LENGTH_SHORT).show();
                row.postDelayed(() -> {
                    if (!dlg.isShowing()) return;
                    for (Runnable r : allRefreshers) r.run();
                    if (!NotificationHubService.isConnected()) {
                        host.openNotificationListenerSettings();
                    }
                }, 650L);
            } else {
                host.openNotificationListenerSettings();
            }
        });
        card.addView(row);
        return refresh;
    }

    // ---------- 现代设置卡片构建器 ----------
    private static void addGroupTitle(Context ctx, Typeface tf, Host host, AuroraTheme theme, float dp, LinearLayout parent, String title) {
        TextView tv = makeText(ctx, tf, host.sp(12.2f), theme.accent, true, title);
        tv.setLetterSpacing(0.03f);
        tv.setPadding(Math.round(8 * dp), Math.round(14 * dp), 0, Math.round(6 * dp));
        parent.addView(tv);
    }

    private static LinearLayout makeGroupCard(Context ctx, AuroraTheme theme, float dp) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.isLight ? 0xB8FFFFFF : 0x1AFFFFFF);
        bg.setStroke(Math.max(1, Math.round(0.8f * dp)), theme.isLight ? 0x66FFFFFF : 0x24FFFFFF);
        bg.setCornerRadius(18f * dp);
        card.setBackground(bg);
        return card;
    }

    private static void addDivider(Context ctx, AuroraTheme theme, float dp, LinearLayout card) {
        View d = new View(ctx);
        d.setBackgroundColor(theme.isLight ? 0x10141824 : 0x14FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(0.75f * dp)));
        lp.leftMargin = Math.round(48 * dp);
        lp.rightMargin = Math.round(14 * dp);
        card.addView(d, lp);
    }

    private static void addActionRow(Context ctx, Typeface tf, Host host, AuroraTheme theme, float dp,
                                     LinearLayout card, int iconType, String title, String subtitle,
                                     String trailingValue, final Runnable onClick) {
        LinearLayout row = makeBaseRow(ctx, dp);
        row.addView(makeIconWrap(ctx, theme, dp, iconType));
        row.addView(makeTitleCol(ctx, tf, host, theme, dp, title, subtitle),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (trailingValue != null && !trailingValue.isEmpty()) {
            TextView valTv = makeText(ctx, tf, host.sp(12.2f), theme.textSecondary, false, trailingValue);
            valTv.setPadding(Math.round(6 * dp), 0, Math.round(4 * dp), 0);
            row.addView(valTv);
        }
        TextView chev = makeText(ctx, tf, host.sp(16f), theme.textSecondary, false, "›");
        chev.setAlpha(0.7f);
        row.addView(chev);

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            onClick.run();
        });
        card.addView(row);
    }

    interface BoolCallback { void onChanged(boolean value); }

    private static void addSwitchRow(Context ctx, Typeface tf, Host host, AuroraTheme theme, float dp,
                                     LinearLayout card, int iconType, String title, String subtitle,
                                     boolean initial, final BoolCallback cb) {
        LinearLayout row = makeBaseRow(ctx, dp);
        row.addView(makeIconWrap(ctx, theme, dp, iconType));
        row.addView(makeTitleCol(ctx, tf, host, theme, dp, title, subtitle),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(ctx);
        sw.setChecked(initial);
        styleSwitch(sw, theme);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            buttonView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            cb.onChanged(isChecked);
        });
        row.setOnClickListener(v -> sw.toggle());
        row.addView(sw);
        card.addView(row);
    }

    interface BoolSupplier { boolean get(); }

    private static Runnable addHealthCheckRow(Context ctx, Typeface tf, Host host, AuroraTheme theme, float dp,
                                              LinearLayout card, int iconType, String title, String subtitle,
                                              final BoolSupplier checker, final String actionLabel, final Runnable onAction) {
        LinearLayout row = makeBaseRow(ctx, dp);
        row.addView(makeIconWrap(ctx, theme, dp, iconType));
        row.addView(makeTitleCol(ctx, tf, host, theme, dp, title, subtitle),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView badge = makeText(ctx, tf, host.sp(11.6f), theme.accent, true, "");
        badge.setPadding(Math.round(10 * dp), Math.round(5 * dp), Math.round(10 * dp), Math.round(5 * dp));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = Math.round(8 * dp);
        row.addView(badge, blp);

        Runnable refresh = () -> {
            boolean ok = checker.get();
            if (ok) {
                badge.setText("✓ 已就绪");
                badge.setTextColor(theme.isLight ? 0xFF059669 : 0xFF34D399);
                GradientDrawable g = new GradientDrawable();
                g.setColor(theme.isLight ? 0x1A10B981 : 0x2634D399);
                g.setCornerRadius(12 * dp);
                badge.setBackground(g);
            } else {
                badge.setText(actionLabel + " ›");
                badge.setTextColor(theme.isLight ? 0xFFD97706 : 0xFFFBBF24);
                GradientDrawable g = new GradientDrawable();
                g.setColor(theme.isLight ? 0x1AF59E0B : 0x28F59E0B);
                g.setStroke(Math.max(1, Math.round(0.8f * dp)), 0x55F59E0B);
                g.setCornerRadius(12 * dp);
                badge.setBackground(g);
            }
        };
        refresh.run();

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            onAction.run();
        });
        card.addView(row);
        return refresh;
    }

    private static LinearLayout makeBaseRow(Context ctx, float dp) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Math.round(14 * dp), Math.round(12 * dp), Math.round(14 * dp), Math.round(12 * dp));
        return row;
    }

    private static LinearLayout makeTitleCol(Context ctx, Typeface tf, Host host, AuroraTheme theme, float dp, String title, String subtitle) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = makeText(ctx, tf, host.sp(14.2f), theme.textPrimary, false, title);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = makeText(ctx, tf, host.sp(11.4f), theme.textSecondary, false, subtitle);
            s.setPadding(0, Math.round(2 * dp), Math.round(6 * dp), 0);
            s.setMaxLines(2);
            s.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(s);
        }
        return col;
    }

    private static View makeIconWrap(Context ctx, AuroraTheme theme, float dp, int iconType) {
        FrameLayout wrap = new FrameLayout(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((theme.accent & 0x00FFFFFF) | (theme.isLight ? 0x16000000 : 0x26000000));
        bg.setCornerRadius(9 * dp);
        wrap.setBackground(bg);

        VectorGlyphView iv = new VectorGlyphView(ctx, iconType, theme.accent, dp);
        wrap.addView(iv, new FrameLayout.LayoutParams(Math.round(16 * dp), Math.round(16 * dp), Gravity.CENTER));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round(28 * dp), Math.round(28 * dp));
        lp.rightMargin = Math.round(12 * dp);
        wrap.setLayoutParams(lp);
        return wrap;
    }

    private static void styleSwitch(Switch sw, AuroraTheme theme) {
        if (Build.VERSION.SDK_INT >= 23) {
            int[][] states = new int[][]{
                new int[]{android.R.attr.state_checked},
                new int[]{}
            };
            sw.setThumbTintList(new ColorStateList(states, new int[]{
                theme.accent,
                theme.isLight ? 0xFFCBD5E1 : 0xFF94A3B8
            }));
            sw.setTrackTintList(new ColorStateList(states, new int[]{
                (theme.accent & 0x00FFFFFF) | 0x66000000,
                theme.isLight ? 0x28141824 : 0x33FFFFFF
            }));
        }
    }

    private static TextView makeText(Context ctx, Typeface tf, float sp, int color, boolean bold, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTypeface(bold ? Typeface.create(tf, Typeface.BOLD) : tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return tv;
    }
}
