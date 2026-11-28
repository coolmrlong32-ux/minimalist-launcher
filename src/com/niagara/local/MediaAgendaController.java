package com.niagara.local;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 首页 Glance 览物（媒体、7 日日程、天气选城、便签、通知摘要、防沉迷配置与本机状态）控制器 (MediaAgendaController v3.0.0)。
 */
final class MediaAgendaController {

    private final MainActivity act;
    final List<GlanceDetailPopup.CalendarEventItem> upcomingCalendarEvents = new ArrayList<>();

    private MediaSessionManager mediaSessionMgr;
    MediaController activeMediaController;
    private boolean mediaListening = false;
    private long mediaPausedSinceMs = 0L;
    private String lastMediaTrackKey = "";
    boolean mediaUserDismissed = false;
    private long nextEventId = -1, nextEventStart, nextEventEnd;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionChangeListener =
            l -> getHandler().post(this::bindActiveMediaSession);
    private final MediaController.Callback mediaControllerCb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { updateMediaCardUi(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { updateMediaCardUi(); }
        @Override public void onSessionDestroyed() { getHandler().post(MediaAgendaController.this::bindActiveMediaSession); }
    };
    private final Runnable mediaProgressTicker = this::updateMediaCardUi;

    MediaAgendaController(MainActivity act) {
        this.act = act;
    }

    private android.os.Handler getHandler() {
        return act.uiHandler;
    }

    void release() {
        act.uiHandler.removeCallbacks(mediaProgressTicker);
        try {
            if (mediaSessionMgr != null && mediaListening) {
                mediaSessionMgr.removeOnActiveSessionsChangedListener(sessionChangeListener);
            }
        } catch (Throwable ignored) {}
        try {
            if (activeMediaController != null) {
                activeMediaController.unregisterCallback(mediaControllerCb);
            }
        } catch (Throwable ignored) {}
    }

    void cancelProgressTicker() {
        act.uiHandler.removeCallbacks(mediaProgressTicker);
    }

    void bindActiveMediaSession() {
        if (act.niagaraHeaderView == null) return;
        if (!act.prefs.getBoolean(MainActivity.K_SHOW_MEDIA, true)) {
            act.niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
            act.streamAdapterCtrl.applyOneHandedListPadding();
            return;
        }
        ComponentName cn = new ComponentName(act, NotificationHubService.class);
        try {
            if (mediaSessionMgr == null) {
                mediaSessionMgr = (MediaSessionManager) act.getSystemService(Context.MEDIA_SESSION_SERVICE);
            }
            List<MediaController> list = mediaSessionMgr.getActiveSessions(cn);
            if (!mediaListening) {
                mediaSessionMgr.addOnActiveSessionsChangedListener(sessionChangeListener, cn, act.uiHandler);
                mediaListening = true;
            }
            MediaController chosen = null;
            for (MediaController mc : list) {
                if (mc.getMetadata() == null) continue;
                if (chosen == null) chosen = mc;
                PlaybackState st = mc.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    chosen = mc;
                    break;
                }
            }
            if (activeMediaController != chosen) {
                if (activeMediaController != null) {
                    try { activeMediaController.unregisterCallback(mediaControllerCb); } catch (Throwable ignored) {}
                }
                if (chosen != null) chosen.registerCallback(mediaControllerCb, act.uiHandler);
                activeMediaController = chosen;
            }
            updateMediaCardUi();
        } catch (Throwable t) {
            act.niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
            act.streamAdapterCtrl.applyOneHandedListPadding();
        }
    }

    void updateMediaCardUi() {
        act.uiHandler.removeCallbacks(mediaProgressTicker);
        if (act.niagaraHeaderView == null) return;
        boolean wasVisible = act.niagaraHeaderView.isMediaVisible();
        MediaMetadata meta = activeMediaController == null ? null : activeMediaController.getMetadata();
        if (meta == null || TextUtils.isEmpty(meta.getString(MediaMetadata.METADATA_KEY_TITLE))) {
            act.niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
            if (wasVisible) act.streamAdapterCtrl.applyOneHandedListPadding();
            return;
        }
        String title = meta.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST);
        String trackKey = title + "|" + (artist == null ? "" : artist);
        if (!trackKey.equals(lastMediaTrackKey)) {
            lastMediaTrackKey = trackKey;
            mediaUserDismissed = false;
            mediaPausedSinceMs = 0L;
        }
        PlaybackState st = activeMediaController.getPlaybackState();
        boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
        long nowUptime = SystemClock.uptimeMillis();
        if (playing) {
            mediaPausedSinceMs = 0L;
            mediaUserDismissed = false;
        } else {
            if (mediaPausedSinceMs == 0L) mediaPausedSinceMs = nowUptime;
            if (mediaUserDismissed || (nowUptime - mediaPausedSinceMs) >= 600_000L) {
                act.niagaraHeaderView.updateMedia(null, null, null, false, 0L, 0L);
                if (wasVisible) act.streamAdapterCtrl.applyOneHandedListPadding();
                return;
            }
        }
        Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
        long dur = meta.getLong(MediaMetadata.METADATA_KEY_DURATION);
        long pos = st == null ? 0 : st.getPosition();
        if (playing && st != null && st.getLastPositionUpdateTime() > 0) {
            pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        }
        act.niagaraHeaderView.updateMedia(art, title, artist, playing, pos, dur);
        if (!wasVisible) act.streamAdapterCtrl.applyOneHandedListPadding();
        if (playing && act.isResumed && dur > 0) act.uiHandler.postDelayed(mediaProgressTicker, 1000);
        else if (!playing && act.isResumed) act.uiHandler.postDelayed(mediaProgressTicker, 60_000L);
    }

    void triggerMediaTransport(int which) {
        if (activeMediaController == null) return;
        MediaController.TransportControls tc = activeMediaController.getTransportControls();
        PlaybackState st = activeMediaController.getPlaybackState();
        boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
        if (which == 0) tc.skipToPrevious();
        else if (which == 2) tc.skipToNext();
        else if (playing) tc.pause();
        else tc.play();
    }

    void launchMediaPlayerApp() {
        if (activeMediaController == null) return;
        PendingIntent pi = activeMediaController.getSessionActivity();
        if (pi != null && NotificationHubService.sendPendingIntentCompat(act, pi, null, null)) return;
        Intent i = act.getPackageManager().getLaunchIntentForPackage(activeMediaController.getPackageName());
        if (i != null) act.startIntentSafely(i);
    }

    void openSystemCalendarApp() {
        try {
            Uri.Builder builder = CalendarContract.CONTENT_URI.buildUpon().appendPath("time");
            ContentUris.appendId(builder, System.currentTimeMillis());
            Intent i = new Intent(Intent.ACTION_VIEW, builder.build()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (act.startIntentSafely(i)) return;
        } catch (Throwable ignored) {}
        Intent fallback = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        act.startIntentSafely(fallback);
    }

    void refreshCalendarAgenda() {
        if (act.niagaraHeaderView == null) return;
        if (act.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            upcomingCalendarEvents.clear();
            act.niagaraHeaderView.updateAgenda(null);
            act.streamAdapterCtrl.applyOneHandedListPadding();
            return;
        }
        final boolean showInline = act.prefs.getBoolean(MainActivity.K_SHOW_AGENDA, false);
        AppExecutors.getInstance().computation().execute(() -> {
            final List<GlanceDetailPopup.CalendarEventItem> found = new ArrayList<>();
            String summary = null;
            long eid = -1, b0 = 0, e0 = 0;
            Cursor c = null;
            try {
                long now = System.currentTimeMillis();
                Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
                ContentUris.appendId(ub, now);
                ContentUris.appendId(ub, now + 7L * 24L * 3600L * 1000L);
                c = act.getContentResolver().query(ub.build(),
                        new String[]{CalendarContract.Instances.EVENT_ID,
                                CalendarContract.Instances.TITLE,
                                CalendarContract.Instances.BEGIN,
                                CalendarContract.Instances.END,
                                CalendarContract.Instances.ALL_DAY,
                                CalendarContract.Instances.EVENT_LOCATION},
                        CalendarContract.Instances.END + ">?", new String[]{String.valueOf(now)},
                        CalendarContract.Instances.BEGIN + " ASC");
                if (c != null) {
                    while (c.moveToNext() && found.size() < 16) {
                        long evId = c.getLong(0);
                        String title = c.getString(1);
                        long b = c.getLong(2);
                        long e = c.getLong(3);
                        boolean allDay = c.getInt(4) == 1;
                        String loc = c.getString(5);
                        if (TextUtils.isEmpty(title)) title = "未命名日程";
                        found.add(new GlanceDetailPopup.CalendarEventItem(evId, b, e, allDay, title, loc));
                        if (found.size() == 1) {
                            eid = evId;
                            b0 = b;
                            e0 = e;
                            if (showInline) summary = formatSmartAgendaLine(now, b, allDay, title);
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.close();
            }
            final String fSum = summary;
            final long fId = eid, fb = b0, fe = e0;
            act.uiHandler.post(() -> {
                nextEventId = fId;
                nextEventStart = fb;
                nextEventEnd = fe;
                upcomingCalendarEvents.clear();
                upcomingCalendarEvents.addAll(found);
                if (act.niagaraHeaderView != null) {
                    act.niagaraHeaderView.updateAgenda(fSum);
                    act.streamAdapterCtrl.applyOneHandedListPadding();
                }
            });
        });
    }

    private static String formatSmartAgendaLine(long nowMs, long beginMs, boolean allDay, String title) {
        if (beginMs <= nowMs) return "正在进行 · " + title;
        Calendar nowCal = Calendar.getInstance();
        Calendar evCal = Calendar.getInstance();
        evCal.setTimeInMillis(beginMs);
        int nowDay = nowCal.get(Calendar.DAY_OF_YEAR) + nowCal.get(Calendar.YEAR) * 400;
        int evDay = evCal.get(Calendar.DAY_OF_YEAR) + evCal.get(Calendar.YEAR) * 400;
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.CHINA);
        String timeStr;
        if (evDay == nowDay) timeStr = allDay ? "今天全天" : ("今天 " + hm.format(new Date(beginMs)));
        else if (evDay == nowDay + 1) timeStr = allDay ? "明天全天" : ("明天 " + hm.format(new Date(beginMs)));
        else timeStr = new SimpleDateFormat(allDay ? "M月d日" : "M月d日 HH:mm", Locale.CHINA).format(new Date(beginMs));
        return title + " · " + timeStr;
    }

    GlanceDetailPopup createGlancePopup() {
        return new GlanceDetailPopup(new GlanceDetailPopup.Host() {
            @Override public Activity getActivity() { return act; }
            @Override public FrameLayout getWorkspaceRoot() { return act.workspaceRoot; }
            @Override public View[] getBlurTargets() { return new View[]{act.workspaceMainColumn, act.backdropView, act.coinButton}; }
            @Override public AuroraTheme getThemeObj() { return act.theme; }
            @Override public Typeface getTypeface() { return act.typeface; }
            @Override public float getDp() { return act.dpUnit; }
            @Override public float sp(float size) { return act.sp(size); }
            @Override public int getTopInsetPx() { return act.currentTopInsetPx; }
            @Override public int getNavBottomPx() { return act.currentNavBottomPx; }
            @Override public void onGlancePopupVisibilityChanged(boolean visible) {
                for (NiagaraWaveView wb : new NiagaraWaveView[]{act.rightWaveBar, act.leftGhostWaveBar}) {
                    if (wb == null) continue;
                    wb.animate().cancel();
                    wb.animate().alpha(visible ? 0f : 1f).setDuration(140).start();
                    wb.setEnabled(!visible);
                }
            }
            @Override public void openCityPicker() { showWeatherCityPickerDialog(); }
            @Override public void refreshWeatherNow(Runnable onDone) {
                WeatherSyncEngine.fetchWeatherAsync(act, true, s -> {
                    refreshWeatherPill();
                    if (onDone != null) onDone.run();
                });
            }
            @Override public void requestWeatherLocationPerm() {
                act.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, MainActivity.REQ_WEATHER_LOC);
            }
            @Override public void openSystemWeather() { openSystemWeatherApp(); }
            @Override public void openCreateCalendarEvent() {
                Intent ins = new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI);
                ins.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startIntentSafely(ins);
            }
            @Override public void openSystemCalendar() { openSystemCalendarApp(); }
            @Override public void openCalendarEvent(GlanceDetailPopup.CalendarEventItem ev) {
                if (ev == null || ev.id < 0) {
                    openSystemCalendarApp();
                    return;
                }
                Intent i = new Intent(Intent.ACTION_VIEW,
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev.id))
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ev.startMs)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, ev.endMs);
                act.startIntentSafely(i);
            }
            @Override public void requestCalendarPerm() {
                act.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, MainActivity.REQ_CAL_PERM);
            }
            @Override public boolean hasCalendarPermission() {
                return act.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
            }
            @Override public void openAppByPackage(String pkg) {
                MainActivity.AppEntry a = act.appRepo.findAppByPackage(pkg);
                if (a != null) act.appRepo.launchApp(a);
                else {
                    Intent li = act.getPackageManager().getLaunchIntentForPackage(pkg);
                    if (li != null) act.startIntentSafely(li);
                }
            }
            @Override public void onNotifSummaryChanged() { refreshNotifSummaryPill(); }
            @Override public void openNotifSummarySettings() { act.openControlCenterSheet(); }
        });
    }

    void refreshHeroStatusWidgets() {
        applyHeroStatusMetrics(LunarStatusEngine.readMetrics(act));
    }

    void applyHeroStatusMetrics(LunarStatusEngine.DeviceMetrics dm) {
        if (dm == null) return;
        if (act.niagaraHeaderView != null) {
            SimpleDateFormat sdf = new SimpleDateFormat("M月d日 EEE", Locale.CHINESE);
            act.niagaraHeaderView.updateDateLunar(sdf.format(new Date()), dm.lunarLine);
            act.niagaraHeaderView.updateMetrics(dm.batteryPct, dm.charging, dm.batteryTempC, dm.ramAvailGb);
        }
        refreshWeatherPill();
        refreshStickyNotePill();
        refreshNotifSummaryPill();
    }

    void refreshStickyNotePill() {
        if (act.niagaraHeaderView == null) return;
        String note = act.prefs.getString(MainActivity.K_STICKY_NOTE, "").trim();
        act.niagaraHeaderView.updateStickyNote(note);
        act.streamAdapterCtrl.applyOneHandedListPadding();
    }

    void refreshNotifSummaryPill() {
        if (act.niagaraHeaderView == null) return;
        if (!NotificationSummaryManager.isEnabled(act)) {
            act.niagaraHeaderView.updateNotifSummary(0, "");
            act.streamAdapterCtrl.applyOneHandedListPadding();
            return;
        }
        List<NotificationSummaryManager.BatchedNotif> items = NotificationSummaryManager.getBatchedItems(act);
        if (items.isEmpty()) {
            act.niagaraHeaderView.updateNotifSummary(0, "");
        } else {
            int[] hrs = NotificationSummaryManager.parseDeliveryHours(
                    act.prefs.getString(NotificationSummaryManager.K_SUMMARY_HOURS, "9,13,19"));
            int nextHr = NotificationSummaryManager.nextDeliveryHour(
                    Calendar.getInstance().get(Calendar.HOUR_OF_DAY), hrs);
            act.niagaraHeaderView.updateNotifSummary(items.size(), "下次汇总 " + nextHr + ":00");
        }
        act.streamAdapterCtrl.applyOneHandedListPadding();
    }

    String getEffectiveWeatherSummary() {
        String locWeather = WeatherSyncEngine.getCachedSummary(act);
        if (locWeather != null && !locWeather.isEmpty()) return locWeather;
        String notifWeather = NotificationHubService.weatherSummary;
        return notifWeather == null ? "" : notifWeather;
    }

    void refreshWeatherPill() {
        if (act.niagaraHeaderView != null) {
            act.niagaraHeaderView.updateWeather(getEffectiveWeatherSummary());
        }
    }

    void openCalendarGlancePopup() {
        if (act.glancePopup == null || act.niagaraHeaderView == null) {
            openSystemCalendarApp();
            return;
        }
        if (act.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                && !act.prefs.getBoolean(MainActivity.K_SHOW_AGENDA, false)) {
            act.prefs.edit().putBoolean(MainActivity.K_SHOW_AGENDA, true).apply();
            refreshCalendarAgenda();
        }
        act.glancePopup.showCalendarPopup(act.niagaraHeaderView, new ArrayList<>(upcomingCalendarEvents));
    }

    void openNotifSummaryGlancePopup() {
        if (act.glancePopup == null || act.niagaraHeaderView == null) return;
        act.glancePopup.showNotificationSummaryPopup(
                act.niagaraHeaderView, NotificationSummaryManager.getBatchedItems(act));
    }

    void handleWeatherBarClick() {
        String cur = getEffectiveWeatherSummary();
        boolean hasLoc = WeatherSyncEngine.hasLocationPermission(act);
        boolean hasCity = WeatherSyncEngine.hasManualCity(act);
        if (hasLoc || hasCity) {
            WeatherSyncEngine.fetchWeatherAsync(act, cur.isEmpty(), s -> refreshWeatherPill());
        }
        if (act.glancePopup != null && act.niagaraHeaderView != null
                && (hasLoc || hasCity || WeatherSyncEngine.getCachedForecast(act) != null || !cur.isEmpty())) {
            act.glancePopup.showWeatherPopup(act.niagaraHeaderView);
            return;
        }
        showWeatherAuthSheet();
    }

    private void showWeatherAuthSheet() {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("开启首页实时天气", 18.5f, act.theme.textPrimary, true));
        TextView sub = act.makeText("可手动搜索绑定城市（无需定位权限），或授权定位 / 通知读取实时同步本地温度。",
                12.5f, act.theme.textSecondary, false);
        sub.setPadding(0, act.dp(4), 0, act.dp(12));
        box.addView(sub);

        TextView cityBtn = act.makeSheetButton("手动搜索城市 · 免定位直出（推荐）", () -> {
            dismiss.run();
            showWeatherCityPickerDialog();
        });
        cityBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 15));
        cityBtn.setTextColor(0xFFFFFFFF);
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp0.bottomMargin = act.dp(8);
        box.addView(cityBtn, lp0);

        TextView locBtn = act.makeSheetButton("授权粗略定位 · 自动跟随当前位置", () -> {
            dismiss.run();
            act.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, MainActivity.REQ_WEATHER_LOC);
        });
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.bottomMargin = act.dp(8);
        box.addView(locBtn, lp1);

        List<TextView> subBtns = new ArrayList<>();
        subBtns.add(act.makeSheetButton("授权通知读取", () -> {
            dismiss.run();
            act.startIntentSafely(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }));
        subBtns.add(act.makeSheetButton("打开系统天气", () -> {
            dismiss.run();
            openSystemWeatherApp();
        }));
        act.addGridButtons(box, subBtns, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }

    void openSystemWeatherApp() {
        PendingIntent pi = NotificationHubService.weatherIntent;
        if (pi != null && NotificationHubService.sendPendingIntentCompat(act, pi, null, null)) return;
        String cachedPkg = NotificationHubService.weatherPackage;
        if (cachedPkg != null && !cachedPkg.isEmpty()) {
            Intent i = act.getPackageManager().getLaunchIntentForPackage(cachedPkg);
            if (i != null && act.startIntentSafely(i)) return;
        }
        String[] weatherPkgs = {
                "com.coloros.weather2", "com.coloros.weather", "com.heytap.weather", "com.oppo.weather",
                "com.oneplus.weather", "com.miui.weather2", "com.huawei.android.totemweather",
                "com.sec.android.daemonapp", "com.moji.mjweather", "com.caiyun.weather", "com.sina.weather"
        };
        PackageManager pm = act.getPackageManager();
        for (String pkg : weatherPkgs) {
            try {
                Intent launch = pm.getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (act.startIntentSafely(launch)) return;
                }
            } catch (Throwable ignored) {}
        }
        for (MainActivity.AppEntry a : act.appRepo.allApps) {
            if (a.label != null && (a.label.contains("天气") || a.label.toLowerCase(Locale.ROOT).contains("weather"))) {
                act.appRepo.launchApp(a);
                return;
            }
        }
        Toast.makeText(act, "未检测到系统天气应用", Toast.LENGTH_SHORT).show();
    }

    void promptEditStickyNote() {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("桌面速记便签", 18f, act.theme.textPrimary, true));
        TextView sub = act.makeText("写下一句话备忘、取件码或今日待办（留空即可隐藏首页便签条）",
                12.2f, act.theme.textSecondary, false);
        sub.setPadding(0, act.dp(3), 0, act.dp(10));
        box.addView(sub);

        final EditText input = new EditText(act);
        act.styleGlassEditText(input, "例如：取件码 5-2-3018 / 下午 3 点开会");
        input.setText(act.prefs.getString(MainActivity.K_STICKY_NOTE, ""));
        input.setSingleLine(false);
        input.setMaxLines(3);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<TextView> btns = new ArrayList<>();
        btns.add(act.makeSheetButton("清空隐藏", () -> {
            act.prefs.edit().remove(MainActivity.K_STICKY_NOTE).apply();
            refreshStickyNotePill();
            dismiss.run();
        }));
        TextView saveBtn = act.makeSheetButton("保存便签", () -> {
            act.prefs.edit().putString(MainActivity.K_STICKY_NOTE, input.getText().toString().trim()).apply();
            refreshStickyNotePill();
            dismiss.run();
        });
        saveBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        saveBtn.setTextColor(0xFFFFFFFF);
        btns.add(saveBtn);
        act.addGridButtons(box, btns, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }

    private View buildStatusMetricTile(String label, String mainValue, String subValue, int progressPct, int barColor) {
        LinearLayout tile = new LinearLayout(act);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackground(act.theme.sheetTileCard(act.dpUnit, 18));
        tile.setPadding(act.dp(13), act.dp(12), act.dp(13), act.dp(12));

        TextView lbTv = act.makeText(label, 12f, act.theme.textSecondary, false);
        lbTv.setSingleLine(true);
        tile.addView(lbTv);

        TextView mainTv = act.makeText(mainValue, 16.5f, act.theme.textPrimary, true);
        mainTv.setSingleLine(true);
        mainTv.setEllipsize(TextUtils.TruncateAt.END);
        mainTv.setPadding(0, act.dp(3), 0, act.dp(6));
        tile.addView(mainTv);

        LinearLayout trackRow = new LinearLayout(act);
        trackRow.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(act.theme.isLight ? 0x1A141824 : 0x26FFFFFF);
        trackBg.setCornerRadius(act.dp(3f));
        trackRow.setBackground(trackBg);

        int clamped = Math.max(4, Math.min(100, progressPct));
        View fill = new View(act);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(barColor);
        fillBg.setCornerRadius(act.dp(3f));
        fill.setBackground(fillBg);
        trackRow.addView(fill, new LinearLayout.LayoutParams(0, act.dp(5), clamped));
        if (clamped < 100) {
            trackRow.addView(new View(act), new LinearLayout.LayoutParams(0, act.dp(5), 100 - clamped));
        }
        tile.addView(trackRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, act.dp(5)));

        TextView subTv = act.makeText(subValue, 11.2f, act.theme.textSecondary, false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setPadding(0, act.dp(6), 0, 0);
        tile.addView(subTv);
        return tile;
    }

    void showDeviceStatusDialog() {
        JSONObject counts = act.appRepo.getLaunchCountsJson();
        int totalLaunches = 0;
        for (Iterator<String> it = counts.keys(); it.hasNext(); ) totalLaunches += counts.optInt(it.next(), 0);
        final LunarStatusEngine.DeviceMetrics dm = LunarStatusEngine.readMetrics(act);
        final int favCount = act.getStringList(AppRepository.K_FAVS).size();
        final int appCount = act.appRepo.allApps.size();

        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("本机实时状态", 18f, act.theme.textPrimary, true));
        String lunarInfoText = (dm.lunarLine == null || dm.lunarLine.isEmpty() || dm.lunarLine.equals(dm.greeting))
                ? dm.greeting : (dm.greeting + " · " + dm.lunarLine);
        TextView lunarTv = act.makeText(lunarInfoText, 12.8f, act.theme.textSecondary, false);
        lunarTv.setPadding(0, act.dp(4), 0, act.dp(10));
        box.addView(lunarTv);

        LinearLayout row1 = new LinearLayout(act);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams t1Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        t1Lp.rightMargin = act.dp(8);
        row1.addView(buildStatusMetricTile("电池与温度",
                dm.batteryPct + "% · " + (dm.charging ? "充电中" : "放电中"),
                String.format(Locale.ROOT, "%.1f°C · %d mV", dm.batteryTempC, dm.batteryVoltMv),
                dm.batteryPct, dm.batteryPct >= 25 ? 0xFF10B981 : 0xFFF59E0B), t1Lp);
        row1.addView(buildStatusMetricTile("运行内存 (RAM)", "占用 " + dm.ramUsedPct + "%",
                String.format(Locale.ROOT, "可用 %.1fG / 共 %.1fG", dm.ramAvailGb, dm.ramTotalGb),
                dm.ramUsedPct, 0xFF6366F1),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row1);

        LinearLayout row2 = new LinearLayout(act);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = act.dp(8);
        LinearLayout.LayoutParams t2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        t2Lp.rightMargin = act.dp(8);
        row2.addView(buildStatusMetricTile("本机存储空间",
                String.format(Locale.ROOT, "剩余 %.1f GB", dm.storageFreeGb),
                String.format(Locale.ROOT, "已用 %d%% / 共 %.1fG", dm.storageUsedPct, dm.storageTotalGb),
                dm.storageUsedPct, 0xFF8B5CF6), t2Lp);
        int favRatio = appCount > 0 ? Math.min(100, Math.max(12, favCount * 100 / Math.min(20, appCount))) : 35;
        row2.addView(buildStatusMetricTile("桌面应用统计", "共 " + appCount + " 个应用",
                "常用 " + favCount + " 个 · 累计启动 " + totalLaunches + " 次", favRatio, act.theme.accent),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row2, r2Lp);

        List<TextView> actions = new ArrayList<>();
        actions.add(act.makeSheetButton("桌面便签", () -> {
            dismiss.run();
            promptEditStickyNote();
        }));
        TextView okBtn = act.makeSheetButton("完成", dismiss);
        okBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        okBtn.setTextColor(0xFFFFFFFF);
        actions.add(okBtn);
        act.addGridButtons(box, actions, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }

    void showWeatherCityPickerDialog() {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("设置天气城市", 18f, act.theme.textPrimary, true));
        String curCity = WeatherSyncEngine.getManualCityName(act);
        TextView tip = act.makeText(curCity.isEmpty()
                        ? "输入城市中英文名或拼音搜索（如：北京、上海、Tokyo），免定位权限直接同步。"
                        : ("当前固定城市：" + curCity + " · 可搜索切换或恢复自动定位"),
                12.2f, act.theme.textSecondary, false);
        tip.setPadding(0, act.dp(3), 0, act.dp(10));
        box.addView(tip);

        final EditText input = new EditText(act);
        act.styleGlassEditText(input, "输入城市名（如：杭州 / Beijing / Tokyo）");
        input.setSingleLine(true);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout resultsBox = new LinearLayout(act);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rbp.topMargin = act.dp(8);
        box.addView(resultsBox, rbp);

        List<TextView> actions = new ArrayList<>();
        actions.add(act.makeSheetButton("清除并用自动定位", () -> {
            WeatherSyncEngine.clearManualCity(act);
            WeatherSyncEngine.fetchWeatherAsync(act, true, s -> refreshWeatherPill());
            dismiss.run();
            Toast.makeText(act, "已切换回自动定位", Toast.LENGTH_SHORT).show();
        }));
        TextView searchBtn = act.makeSheetButton("搜索城市", () -> {
            String q = input.getText().toString().trim();
            if (q.isEmpty()) return;
            resultsBox.removeAllViews();
            resultsBox.addView(act.makeText("正在查询城市列表…", 12.5f, act.theme.textSecondary, false));
            WeatherSyncEngine.searchCitiesAsync(q, cities -> {
                resultsBox.removeAllViews();
                if (cities.isEmpty()) {
                    resultsBox.addView(act.makeText("未找到匹配城市，请更换关键词重试", 12.5f, act.theme.textSecondary, false));
                    return;
                }
                List<TextView> cBtns = new ArrayList<>();
                for (final WeatherSyncEngine.CityCandidate cc : cities) {
                    String sub = cc.name + (!cc.admin.isEmpty() ? (" · " + cc.admin) : "")
                            + (!cc.country.isEmpty() ? (" (" + cc.country + ")") : "");
                    cBtns.add(act.makeSheetButton(sub, () -> {
                        WeatherSyncEngine.setManualCity(act, cc.name, cc.lat, cc.lon);
                        Toast.makeText(act, "正在同步「" + cc.name + "」天气…", Toast.LENGTH_SHORT).show();
                        WeatherSyncEngine.fetchWeatherAsync(act, true, s -> refreshWeatherPill());
                        dismiss.run();
                    }));
                }
                act.addGridButtons(resultsBox, cBtns, 1);
            });
        });
        searchBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        searchBtn.setTextColor(0xFFFFFFFF);
        actions.add(searchBtn);
        act.addGridButtons(box, actions, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }

    void showNotifPrivacyAppsPickerDialog() {
        final Set<String> hidden = new HashSet<>(act.getStringList(AppRepository.K_HIDDEN));
        final List<MainActivity.AppEntry> candidates = new ArrayList<>();
        for (MainActivity.AppEntry a : act.appRepo.allApps) {
            if (a != act.appRepo.virtualSettingsApp && a.component != null && !hidden.contains(a.idKey)) {
                candidates.add(a);
            }
        }
        Set<String> privPkgs = NotificationSummaryManager.getPrivatePackages(act);
        List<String> curKeys = new ArrayList<>();
        for (MainActivity.AppEntry a : candidates) {
            if (privPkgs.contains(a.component.getPackageName())) curKeys.add(a.idKey);
        }
        act.currentSheetDialog = AppPickerSheet.showMultiSelect(
                act.appPickerHost(),
                "隐私通知内容脱敏",
                "勾选后，桌面仅保留未读圆点与数量提示，隐藏标题与正文防止偷窥",
                candidates,
                curKeys,
                "取消",
                null,
                "保存脱敏列表",
                updated -> {
                    Set<String> pkgs = new LinkedHashSet<>();
                    for (String k : updated) {
                        MainActivity.AppEntry a = act.appRepo.findAppByKey(k);
                        if (a != null && a.component != null) pkgs.add(a.component.getPackageName());
                    }
                    NotificationSummaryManager.setPrivatePackages(act, pkgs);
                    if (act.streamAdapter != null) act.streamAdapter.notifyDataSetChanged();
                    Toast.makeText(act, "已更新 " + pkgs.size() + " 个隐私脱敏应用", Toast.LENGTH_SHORT).show();
                });
    }

    void showNotifSummaryHoursPickerDialog() {
        final String[] labels = {
                "早中晚 3 次 (9:00 · 13:00 · 19:00)",
                "午晚 2 次 (12:00 · 18:00 · 21:00)",
                "全天候高频每 2 小时 (8:00..22:00)",
                "仅晚间下班汇总 (18:00 · 21:00)"
        };
        final String[] presets = {"9,13,19", "12,18,21", "8,10,12,14,16,18,20,22", "18,21"};
        String cur = act.prefs.getString(NotificationSummaryManager.K_SUMMARY_HOURS, "9,13,19");
        int sel = 0;
        for (int i = 0; i < presets.length; i++) if (presets[i].equals(cur)) { sel = i; break; }
        act.showSingleChoiceDialog("通知摘要重点投递时段", labels, sel, idx -> {
            act.prefs.edit().putString(NotificationSummaryManager.K_SUMMARY_HOURS, presets[idx]).apply();
            refreshNotifSummaryPill();
            Toast.makeText(act, "已设为：" + labels[idx], Toast.LENGTH_SHORT).show();
        });
    }

    void showUsageBreakerConfigDialog() {
        final String[] minLabels = {"10 分钟提醒休息", "15 分钟提醒休息", "20 分钟提醒休息（推荐）", "30 分钟提醒休息", "45 分钟提醒休息"};
        final int[] mins = {10, 15, 20, 30, 45};
        int curMin = act.prefs.getInt(GestureLockService.K_USAGE_BREAKER_MINUTES, 20);
        int sel = 2;
        for (int i = 0; i < mins.length; i++) if (mins[i] == curMin) { sel = i; break; }
        act.showSingleChoiceDialog("防沉迷单次连续使用阈值（选择后可继续指定应用）", minLabels, sel, idx -> {
            act.prefs.edit().putInt(GestureLockService.K_USAGE_BREAKER_MINUTES, mins[idx]).apply();
            final List<MainActivity.AppEntry> candidates = new ArrayList<>();
            for (MainActivity.AppEntry a : act.appRepo.allApps) {
                if (a != act.appRepo.virtualSettingsApp && a.component != null) candidates.add(a);
            }
            Set<String> curSet = new HashSet<>();
            String raw = act.prefs.getString(GestureLockService.K_USAGE_BREAKER_PKGS, "");
            if (!raw.isEmpty()) curSet.addAll(Arrays.asList(raw.split("\\|")));
            List<String> curKeys = new ArrayList<>();
            for (MainActivity.AppEntry a : candidates) {
                if (curSet.contains(a.component.getPackageName())) curKeys.add(a.idKey);
            }
            act.currentSheetDialog = AppPickerSheet.showMultiSelect(
                    act.appPickerHost(),
                    "选择防沉迷守护应用（空选代表全部应用）",
                    "已设单次阈值：" + mins[idx] + " 分钟 · 建议勾选短视频、游戏等易沉迷应用",
                    candidates,
                    curKeys,
                    "跳过",
                    null,
                    "保存守护范围",
                    updated -> {
                        Set<String> pkgs = new LinkedHashSet<>();
                        for (String k : updated) {
                            MainActivity.AppEntry a = act.appRepo.findAppByKey(k);
                            if (a != null && a.component != null) pkgs.add(a.component.getPackageName());
                        }
                        act.prefs.edit().putString(GestureLockService.K_USAGE_BREAKER_PKGS,
                                pkgs.isEmpty() ? "" : TextUtils.join("|", pkgs)).apply();
                        Toast.makeText(act,
                                pkgs.isEmpty() ? ("已设全局 " + mins[idx] + " 分钟提醒") : ("已守护 " + pkgs.size() + " 个应用"),
                                Toast.LENGTH_SHORT).show();
                    });
        });
    }
}
