package com.niagara.local;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 首页 Glance 一览浮层控制器 (GlanceDetailPopup v2.11.0)：
 * - 与 PopupCardController 共享统一 120Hz 物理弹簧曲线与 Android 12+ RenderEffect 实时背景模糊；
 * - 承载 3 类原生 Glance 详情浮层：
 *   1) 天气详情浮层：体感/湿度/风速 + 12 小时逐时温度带 + 未来 5 天高低温条 + 手动选城/刷新；
 *   2) 未来 7 日日程浮层：按相对日期分组展示，点按跳转系统日历事件，支持 ＋ 新建日程；
 *   3) 通知摘要浮层：批量收纳应用通知分组展示、支持一键清空与跳转。
 */
final class GlanceDetailPopup {

    static final class CalendarEventItem {
        final long id;
        final long startMs;
        final long endMs;
        final boolean allDay;
        final String title;
        final String location;

        CalendarEventItem(long id, long startMs, long endMs, boolean allDay, String title, String location) {
            this.id = id;
            this.startMs = startMs;
            this.endMs = endMs;
            this.allDay = allDay;
            this.title = title == null ? "" : title;
            this.location = location == null ? "" : location;
        }
    }

    interface Host {
        Activity getActivity();
        FrameLayout getWorkspaceRoot();
        View[] getBlurTargets();
        AuroraTheme getThemeObj();
        Typeface getTypeface();
        float getDp();
        float sp(float size);
        int getTopInsetPx();
        int getNavBottomPx();
        void onGlancePopupVisibilityChanged(boolean visible);
        void openCityPicker();
        void refreshWeatherNow(Runnable onDone);
        void requestWeatherLocationPerm();
        void openSystemWeather();
        void openCreateCalendarEvent();
        void openSystemCalendar();
        void openCalendarEvent(CalendarEventItem ev);
        void requestCalendarPerm();
        boolean hasCalendarPermission();
        void openAppByPackage(String pkg);
        void onNotifSummaryChanged();
        void openNotifSummarySettings();
    }

    private final Host host;
    private FrameLayout activeScrim;
    private ScrollView activeCard;

    GlanceDetailPopup(Host host) {
        this.host = host;
    }

    boolean isShowing() {
        return activeScrim != null;
    }

    void dismiss(boolean animate) {
        final FrameLayout scrim = activeScrim;
        final ScrollView card = activeCard;
        if (scrim == null) return;
        activeScrim = null;
        activeCard = null;
        applyBackdropBlur(false);
        host.onGlancePopupVisibilityChanged(false);
        final Runnable remove = () -> {
            if (card != null) card.setLayerType(View.LAYER_TYPE_NONE, null);
            ViewGroup p = (ViewGroup) scrim.getParent();
            if (p != null) p.removeView(scrim);
        };
        if (animate) {
            if (card != null) {
                card.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                card.animate().alpha(0f).scaleX(0.92f).scaleY(0.92f).translationY(-dp(12))
                        .setDuration(135)
                        .setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                        .start();
            }
            scrim.animate().alpha(0f).setDuration(135).withEndAction(remove).start();
        } else {
            scrim.animate().cancel();
            if (card != null) card.animate().cancel();
            remove.run();
        }
    }

    private void applyBackdropBlur(boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            float radius = 12f * host.getDp();
            android.graphics.RenderEffect fx = enable
                    ? android.graphics.RenderEffect.createBlurEffect(
                            radius, radius, android.graphics.Shader.TileMode.CLAMP)
                    : null;
            View[] targets = host.getBlurTargets();
            if (targets != null) {
                for (View v : targets) {
                    if (v != null) v.setRenderEffect(fx);
                }
            }
        } catch (Throwable ignored) {}
    }

    private int dp(float v) {
        return Math.round(v * host.getDp());
    }

    private TextView makeText(String s, float spSize, int color, boolean bold) {
        Activity act = host.getActivity();
        TextView tv = new TextView(act);
        tv.setText(s);
        tv.setTextColor(color);
        Typeface tf = host.getTypeface();
        tv.setTypeface(bold ? Typeface.create(tf, Typeface.BOLD) : tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, host.sp(spSize));
        return tv;
    }

    private GradientDrawable cardBg() {
        AuroraTheme theme = host.getThemeObj();
        GradientDrawable g = new GradientDrawable();
        g.setColor(theme.isLight ? 0xF2F4F6F9 : 0xEE181B22);
        g.setCornerRadius(dp(22));
        g.setStroke(Math.max(1, Math.round(0.65f * host.getDp())), theme.isLight ? 0x80FFFFFF : 0x2AFFFFFF);
        return g;
    }

    private TextView makePillBtn(String text, boolean primary, final Runnable onClick) {
        AuroraTheme theme = host.getThemeObj();
        TextView tv = makeText(text, 12.2f, primary ? 0xFFFFFFFF : theme.textPrimary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setBackground(primary ? theme.solidAccentButton(host.getDp(), 14) : theme.subtleGhostPill(host.getDp(), 14));
        tv.setPadding(dp(12), dp(9), dp(12), dp(9));
        tv.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            if (onClick != null) onClick.run();
        });
        return tv;
    }

    void showWeatherPopup(final View anchorView) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        if (act == null || root == null) return;
        dismiss(false);

        final AuroraTheme theme = host.getThemeObj();
        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(14));

        WeatherSyncEngine.ForecastSnapshot snap = WeatherSyncEngine.getCachedForecast(act);
        String manualCity = WeatherSyncEngine.getManualCityName(act);

        // 头部：城市与实时概况
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(act);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        String headerCity = (snap != null && !snap.cityName.isEmpty())
                ? snap.cityName
                : (manualCity.isEmpty() ? "实时天气概览" : manualCity);
        titleCol.addView(makeText(headerCity, 16f, theme.textPrimary, true));
        titleCol.addView(makeText(WeatherSyncEngine.formatSunWindow(act), 11.4f, theme.textSecondary, false));
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (snap != null) {
            TextView bigTemp = makeText(snap.currentTempC + "°", 28f, theme.accent, true);
            bigTemp.setFontFeatureSettings("tnum");
            hdr.addView(bigTemp);
        }
        content.addView(hdr);

        if (snap != null) {
            String meta = snap.currentCond + "  ·  体感 " + snap.apparentTempC + "°"
                    + (snap.humidity > 0 ? ("  ·  湿度 " + snap.humidity + "%") : "")
                    + (snap.windKmh > 0 ? ("  ·  风速 " + snap.windKmh + "km/h") : "");
            TextView metaTv = makeText(meta, 12.2f, theme.textSecondary, false);
            metaTv.setPadding(0, dp(4), 0, dp(10));
            content.addView(metaTv);

            // 12 小时逐时预报横向条
            if (!snap.hourly.isEmpty()) {
                content.addView(makeText("未来 12 小时预报", 11.6f, theme.accent, true));
                HorizontalScrollView hsv = new HorizontalScrollView(act);
                hsv.setHorizontalScrollBarEnabled(false);
                hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
                LinearLayout hRow = new LinearLayout(act);
                hRow.setOrientation(LinearLayout.HORIZONTAL);
                hRow.setPadding(0, dp(6), 0, dp(8));
                for (WeatherSyncEngine.HourlyPoint hp : snap.hourly) {
                    LinearLayout cell = new LinearLayout(act);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER_HORIZONTAL);
                    cell.setBackground(theme.subtleGhostPill(host.getDp(), 12));
                    cell.setPadding(dp(10), dp(7), dp(10), dp(7));
                    cell.addView(makeText(hp.timeLabel, 10.6f, theme.textSecondary, false));
                    TextView ht = makeText(hp.tempC + "°", 13.6f, theme.textPrimary, true);
                    ht.setFontFeatureSettings("tnum");
                    ht.setPadding(0, dp(3), 0, dp(2));
                    cell.addView(ht);
                    cell.addView(makeText(WeatherSyncEngine.wmoCodeToChinese(hp.wmoCode), 10.4f, theme.textSecondary, false));
                    if (hp.precipProb >= 15) {
                        cell.addView(makeText(hp.precipProb + "%雨", 9.8f, theme.accent, true));
                    }
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    clp.rightMargin = dp(7);
                    hRow.addView(cell, clp);
                }
                hsv.addView(hRow);
                content.addView(hsv);
            }

            // 5 日预报列表
            if (!snap.daily.isEmpty()) {
                TextView dHdr = makeText("未来 5 日温度走向", 11.6f, theme.accent, true);
                dHdr.setPadding(0, dp(4), 0, dp(4));
                content.addView(dHdr);
                for (WeatherSyncEngine.DailyPoint dpItem : snap.daily) {
                    LinearLayout dRow = new LinearLayout(act);
                    dRow.setOrientation(LinearLayout.HORIZONTAL);
                    dRow.setGravity(Gravity.CENTER_VERTICAL);
                    dRow.setPadding(dp(2), dp(5), dp(2), dp(5));

                    TextView dayTv = makeText(dpItem.weekdayLabel + " · " + dpItem.dateLabel, 12.6f, theme.textPrimary, true);
                    dRow.addView(dayTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    String cond = WeatherSyncEngine.wmoCodeToChinese(dpItem.wmoCode)
                            + (dpItem.precipProb >= 20 ? (" · " + dpItem.precipProb + "%") : "");
                    TextView condTv = makeText(cond, 12f, theme.textSecondary, false);
                    condTv.setPadding(0, 0, dp(10), 0);
                    dRow.addView(condTv);

                    TextView rangeTv = makeText(dpItem.minTempC + "° / " + dpItem.maxTempC + "°",
                            12.8f, theme.accent, true);
                    rangeTv.setFontFeatureSettings("tnum");
                    dRow.addView(rangeTv);
                    content.addView(dRow);
                }
            }
        } else {
            TextView emptyTv = makeText("尚未缓存逐时预报数据，可直接手动搜索城市或授权定位立即同步。",
                    12.5f, theme.textSecondary, false);
            emptyTv.setPadding(0, dp(8), 0, dp(10));
            content.addView(emptyTv);
        }

        // 底部动作行
        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alP = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alP.topMargin = dp(10);

        TextView cityBtn = makePillBtn(manualCity.isEmpty() ? "手动选城" : "切换城市", true, () -> {
            dismiss(false);
            host.openCityPicker();
        });
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.rightMargin = dp(6);
        actions.addView(cityBtn, b1Lp);

        if (WeatherSyncEngine.hasManualCity(act) || WeatherSyncEngine.hasLocationPermission(act)) {
            TextView refBtn = makePillBtn("刷新", false, () -> {
                Toast.makeText(act, "正在刷新实时预报…", Toast.LENGTH_SHORT).show();
                host.refreshWeatherNow(() -> showWeatherPopup(anchorView));
            });
            LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f);
            b2Lp.rightMargin = dp(6);
            actions.addView(refBtn, b2Lp);
        } else {
            TextView permBtn = makePillBtn("授予定位", false, () -> {
                dismiss(true);
                host.requestWeatherLocationPerm();
            });
            LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f);
            b2Lp.rightMargin = dp(6);
            actions.addView(permBtn, b2Lp);
        }

        TextView sysBtn = makePillBtn("系统天气", false, () -> {
            dismiss(true);
            host.openSystemWeather();
        });
        actions.addView(sysBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        content.addView(actions, alP);

        presentCard(anchorView, content);
    }

    void showCalendarPopup(final View anchorView, final List<CalendarEventItem> events) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        if (act == null || root == null) return;
        dismiss(false);

        final AuroraTheme theme = host.getThemeObj();
        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(14));

        SimpleDateFormat dateFmt = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA);
        content.addView(makeText("未来 7 日日程一览", 16f, theme.textPrimary, true));
        TextView dateSub = makeText(dateFmt.format(new Date()), 11.6f, theme.textSecondary, false);
        dateSub.setPadding(0, dp(2), 0, dp(8));
        content.addView(dateSub);

        if (!host.hasCalendarPermission()) {
            TextView tip = makeText("开启日历读取权限后，可在首页直接预览今天及未来 7 天的会议与提醒，并支持直接跳转新建。",
                    12.5f, theme.textSecondary, false);
            tip.setPadding(0, dp(4), 0, dp(10));
            content.addView(tip);
        } else if (events == null || events.isEmpty()) {
            TextView empty = makeText("未来 7 天暂无日程安排，享受专注时光", 12.8f, theme.textSecondary, false);
            empty.setPadding(0, dp(8), 0, dp(12));
            content.addView(empty);
        } else {
            Map<String, List<CalendarEventItem>> grouped = new LinkedHashMap<>();
            for (CalendarEventItem ev : events) {
                String dayKey = formatRelativeDayHeader(ev.startMs);
                List<CalendarEventItem> bucket = grouped.get(dayKey);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    grouped.put(dayKey, bucket);
                }
                bucket.add(ev);
            }
            SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.CHINA);
            for (Map.Entry<String, List<CalendarEventItem>> e : grouped.entrySet()) {
                TextView dh = makeText(e.getKey(), 11.6f, theme.accent, true);
                dh.setPadding(dp(2), dp(8), 0, dp(3));
                content.addView(dh);

                for (final CalendarEventItem ev : e.getValue()) {
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(theme.subtleGhostPill(host.getDp(), 12));
                    row.setPadding(dp(10), dp(8), dp(10), dp(8));

                    String timeText = ev.allDay ? "全天" : hm.format(new Date(ev.startMs));
                    TextView timeTv = makeText(timeText, 12f, theme.accent, true);
                    timeTv.setFontFeatureSettings("tnum");
                    timeTv.setPadding(0, 0, dp(10), 0);
                    row.addView(timeTv);

                    LinearLayout col = new LinearLayout(act);
                    col.setOrientation(LinearLayout.VERTICAL);
                    TextView tTv = makeText(ev.title.isEmpty() ? "未命名日程" : ev.title, 13.2f, theme.textPrimary, true);
                    tTv.setSingleLine(true);
                    tTv.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(tTv);
                    if (!ev.location.isEmpty()) {
                        TextView lTv = makeText(ev.location, 11f, theme.textSecondary, false);
                        lTv.setSingleLine(true);
                        lTv.setEllipsize(TextUtils.TruncateAt.END);
                        col.addView(lTv);
                    }
                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    row.setOnClickListener(v -> {
                        dismiss(true);
                        host.openCalendarEvent(ev);
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.topMargin = dp(4);
                    content.addView(row, rlp);
                }
            }
        }

        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alP = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alP.topMargin = dp(10);

        if (!host.hasCalendarPermission()) {
            TextView permBtn = makePillBtn("授权日历权限", true, () -> {
                dismiss(true);
                host.requestCalendarPerm();
            });
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            pLp.rightMargin = dp(6);
            actions.addView(permBtn, pLp);
        } else {
            TextView addBtn = makePillBtn("＋ 新建日程", true, () -> {
                dismiss(true);
                host.openCreateCalendarEvent();
            });
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            pLp.rightMargin = dp(6);
            actions.addView(addBtn, pLp);
        }

        TextView calBtn = makePillBtn("打开系统日历", false, () -> {
            dismiss(true);
            host.openSystemCalendar();
        });
        actions.addView(calBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(actions, alP);

        presentCard(anchorView, content);
    }

    void showNotificationSummaryPopup(final View anchorView,
                                      final List<NotificationSummaryManager.BatchedNotif> items) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        if (act == null || root == null) return;
        dismiss(false);

        final AuroraTheme theme = host.getThemeObj();
        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(14), dp(16), dp(14));

        int total = items == null ? 0 : items.size();
        content.addView(makeText("通知摘要队列 · " + total + " 条", 16f, theme.textPrimary, true));
        TextView sub = makeText("已将低优先级打扰静默收纳于此，轻点对应应用可查看并清除", 11.6f, theme.textSecondary, false);
        sub.setPadding(0, dp(2), 0, dp(8));
        content.addView(sub);

        if (items == null || items.isEmpty()) {
            content.addView(makeText("当前摘要队列为空", 13f, theme.textSecondary, false));
        } else {
            Map<String, List<NotificationSummaryManager.BatchedNotif>> grouped = new LinkedHashMap<>();
            for (NotificationSummaryManager.BatchedNotif b : items) {
                List<NotificationSummaryManager.BatchedNotif> bucket = grouped.get(b.pkg);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    grouped.put(b.pkg, bucket);
                }
                bucket.add(b);
            }
            PackageManager pm = act.getPackageManager();
            Set<String> priv = NotificationSummaryManager.getPrivatePackages(act);
            for (Map.Entry<String, List<NotificationSummaryManager.BatchedNotif>> e : grouped.entrySet()) {
                final String pkg = e.getKey();
                List<NotificationSummaryManager.BatchedNotif> bucket = e.getValue();
                NotificationSummaryManager.BatchedNotif latest = bucket.get(0);
                String appLabel = pkg;
                try {
                    CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
                    if (cs != null && cs.length() > 0) appLabel = cs.toString().trim();
                } catch (Throwable ignored) {}

                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setBackground(theme.subtleGhostPill(host.getDp(), 12));
                row.setPadding(dp(11), dp(8), dp(11), dp(8));

                TextView top = makeText(appLabel + "  (" + bucket.size() + " 条 · "
                        + NotificationHubService.formatRelativeTime(latest.postTime) + ")",
                        12.8f, theme.textPrimary, true);
                row.addView(top);

                String preview = NotificationSummaryManager.maskIfPrivate(
                        pkg, priv, latest.title, latest.text, bucket.size());
                if (!preview.isEmpty()) {
                    TextView body = makeText(preview, 11.6f, theme.textSecondary, false);
                    body.setMaxLines(2);
                    body.setEllipsize(TextUtils.TruncateAt.END);
                    body.setPadding(0, dp(2), 0, 0);
                    row.addView(body);
                }
                row.setOnClickListener(v -> {
                    NotificationSummaryManager.clearPackage(act, pkg);
                    host.onNotifSummaryChanged();
                    dismiss(true);
                    host.openAppByPackage(pkg);
                });
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = dp(5);
                content.addView(row, rlp);
            }
        }

        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alP = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alP.topMargin = dp(10);

        TextView clearBtn = makePillBtn("全部清空", true, () -> {
            NotificationSummaryManager.clearAll(act);
            host.onNotifSummaryChanged();
            dismiss(true);
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = dp(6);
        actions.addView(clearBtn, cLp);

        TextView cfgBtn = makePillBtn("摘要设置", false, () -> {
            dismiss(false);
            host.openNotifSummarySettings();
        });
        actions.addView(cfgBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(actions, alP);

        presentCard(anchorView, content);
    }

    private static String formatRelativeDayHeader(long whenMs) {
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(whenMs);
        int dayDiff = diffDays(now, target);
        SimpleDateFormat md = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA);
        String base = md.format(new Date(whenMs));
        if (dayDiff <= 0) return "今天 · " + base;
        if (dayDiff == 1) return "明天 · " + base;
        if (dayDiff == 2) return "后天 · " + base;
        return base;
    }

    private static int diffDays(Calendar a, Calendar b) {
        Calendar ca = (Calendar) a.clone();
        Calendar cb = (Calendar) b.clone();
        ca.set(Calendar.HOUR_OF_DAY, 0);
        ca.set(Calendar.MINUTE, 0);
        ca.set(Calendar.SECOND, 0);
        ca.set(Calendar.MILLISECOND, 0);
        cb.set(Calendar.HOUR_OF_DAY, 0);
        cb.set(Calendar.MINUTE, 0);
        cb.set(Calendar.SECOND, 0);
        cb.set(Calendar.MILLISECOND, 0);
        return (int) Math.round((cb.getTimeInMillis() - ca.getTimeInMillis()) / 86400000.0);
    }

    private void presentCard(final View anchorView, final LinearLayout content) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        final ScrollView card = new ScrollView(act);
        card.setVerticalScrollBarEnabled(false);
        card.setOverScrollMode(View.OVER_SCROLL_NEVER);
        card.setBackground(cardBg());
        card.setElevation(dp(14));
        card.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final FrameLayout scrim = new FrameLayout(act);
        scrim.setBackgroundColor(host.getThemeObj().isLight ? 0x20000000 : 0x48000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss(true));

        int screenW = root.getWidth() > 0 ? root.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
        int screenH = root.getHeight() > 0 ? root.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
        int cardW = Math.min(dp(344), screenW - dp(28));
        int topSafe = host.getTopInsetPx() + dp(12);
        int botSafe = host.getNavBottomPx() + dp(16);
        int maxH = Math.max(dp(220), screenH - topSafe - botSafe);

        content.measure(
                View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
        int desiredH = Math.min(maxH, Math.max(dp(120), content.getMeasuredHeight() + dp(4)));

        int[] anchorLoc = new int[2];
        int[] rootLoc = new int[2];
        if (anchorView != null) anchorView.getLocationInWindow(anchorLoc);
        root.getLocationInWindow(rootLoc);
        int anchorBot = (anchorView != null) ? (anchorLoc[1] - rootLoc[1] + anchorView.getHeight()) : (topSafe + dp(60));
        int desiredTop = Math.max(topSafe, Math.min(screenH - botSafe - desiredH, anchorBot + dp(8)));

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(cardW, desiredH, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        clp.topMargin = desiredTop;
        scrim.addView(card, clp);

        activeScrim = scrim;
        activeCard = card;
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        applyBackdropBlur(true);
        host.onGlancePopupVisibilityChanged(true);

        scrim.setAlpha(0f);
        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.setTranslationY(-dp(10));
        card.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        PathInterpolator spring = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
        scrim.animate().alpha(1f).setDuration(180).start();
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(190)
                .setInterpolator(spring)
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        card.setLayerType(View.LAYER_TYPE_NONE, null);
                    }
                    @Override public void onAnimationCancel(Animator animation) {
                        card.setLayerType(View.LAYER_TYPE_NONE, null);
                    }
                })
                .start();
    }
}
