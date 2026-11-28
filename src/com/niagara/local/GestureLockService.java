package com.niagara.local;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 手势锁屏、通知栏辅助与可选防沉迷提醒服务 (v2.11.0)：
 * - 执行双击屏幕空白处锁屏、单手下滑展开通知栏、呼出系统多任务后台；
 * - 实时追踪后台活跃应用；当用户手动开启「Usage Breaker」防沉迷提醒后，
 *   对连续使用超时的目标应用发送温和的休息提示（默认关闭，控制中心按需开启）。
 */
public class GestureLockService extends AccessibilityService {
    static final String PREF_FILE = "niagara_local";
    static final String K_USAGE_BREAKER_ENABLED = "usage_breaker_enabled_v1";
    static final String K_USAGE_BREAKER_MINUTES = "usage_breaker_minutes_v1";
    static final String K_USAGE_BREAKER_PKGS = "usage_breaker_pkgs_v1";
    private static final String BREAKER_CHANNEL_ID = "usage_breaker";
    private static final int BREAKER_NOTIF_ID = 7021;

    static volatile GestureLockService instance;
    static volatile long lastLockTimestamp;

    private static final List<String> activePackages = Collections.synchronizedList(new ArrayList<>());
    private final Handler breakerHandler = new Handler(Looper.getMainLooper());
    private String trackedPkg = "";
    private long trackedStartMs = 0L;
    private final Runnable breakerCheckTask = this::fireUsageBreakerIfStillActive;

    public static List<String> getActivePackages() {
        synchronized (activePackages) {
            return new ArrayList<>(activePackages);
        }
    }

    public static boolean isRunning() {
        return instance != null;
    }

    public static boolean openRecentsOverview() {
        GestureLockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    private void recordActiveApp(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        String myPkg = getPackageName();
        if (pkg.equals(myPkg) || pkg.equals("com.niagara.local") || pkg.equals("com.niagara.loca2")) {
            resetUsageBreakerTimer();
            return;
        }
        if (pkg.equals("com.android.systemui") || pkg.equals("android")) return;
        String lower = pkg.toLowerCase();
        if (lower.contains("inputmethod") || lower.contains("keyboard") || lower.contains("ime")) return;

        synchronized (activePackages) {
            activePackages.remove(pkg);
            activePackages.add(0, pkg);
            while (activePackages.size() > 8) {
                activePackages.remove(activePackages.size() - 1);
            }
        }
        scheduleUsageBreakerCheck(pkg);
    }

    private void resetUsageBreakerTimer() {
        breakerHandler.removeCallbacks(breakerCheckTask);
        trackedPkg = "";
        trackedStartMs = 0L;
    }

    private void scheduleUsageBreakerCheck(String pkg) {
        SharedPreferences sp = getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        if (!sp.getBoolean(K_USAGE_BREAKER_ENABLED, false)) {
            resetUsageBreakerTimer();
            return;
        }
        String rawPkgs = sp.getString(K_USAGE_BREAKER_PKGS, "");
        if (!rawPkgs.isEmpty()) {
            Set<String> set = new HashSet<>();
            for (String p : rawPkgs.split("\\|")) {
                if (!p.isEmpty()) set.add(p);
            }
            if (!set.isEmpty() && !set.contains(pkg)) {
                resetUsageBreakerTimer();
                return;
            }
        }
        if (pkg.equals(trackedPkg) && trackedStartMs > 0L) return;
        breakerHandler.removeCallbacks(breakerCheckTask);
        trackedPkg = pkg;
        trackedStartMs = SystemClock.uptimeMillis();
        int mins = Math.max(5, Math.min(120, sp.getInt(K_USAGE_BREAKER_MINUTES, 20)));
        breakerHandler.postDelayed(breakerCheckTask, mins * 60_000L);
    }

    private void fireUsageBreakerIfStillActive() {
        if (trackedPkg == null || trackedPkg.isEmpty()) return;
        SharedPreferences sp = getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        if (!sp.getBoolean(K_USAGE_BREAKER_ENABLED, false)) return;
        int mins = Math.max(5, Math.min(120, sp.getInt(K_USAGE_BREAKER_MINUTES, 20)));
        String appLabel = trackedPkg;
        try {
            PackageManager pm = getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(trackedPkg, 0));
            if (cs != null && cs.length() > 0) appLabel = cs.toString().trim();
        } catch (Throwable ignored) {}
        postUsageBreakerNotification(appLabel, mins);
        breakerHandler.postDelayed(breakerCheckTask, mins * 60_000L);
    }

    private void postUsageBreakerNotification(String appLabel, int mins) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(BREAKER_CHANNEL_ID,
                        "防沉迷使用提醒 (Usage Breaker)", NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("连续使用同一应用达到设定时长时温柔提醒休息");
                nm.createNotificationChannel(ch);
            }
            Intent homeIntent = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(this, 0, homeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
                    ? new Notification.Builder(this, BREAKER_CHANNEL_ID)
                    : new Notification.Builder(this);
            Notification n = b.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("已连续使用「" + appLabel + "」" + mins + " 分钟")
                    .setContentText("休息一下眼睛吧 · 轻点回到流光极简桌面")
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(BREAKER_NOTIF_ID, n);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        resetUsageBreakerTimer();
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        resetUsageBreakerTimer();
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event != null && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkgName = event.getPackageName();
            if (pkgName != null) {
                recordActiveApp(pkgName.toString());
            }
        }
    }

    @Override
    public void onInterrupt() {}

    static boolean lockScreenNow() {
        GestureLockService s = instance;
        if (s == null || Build.VERSION.SDK_INT < 28) return false;
        long now = SystemClock.uptimeMillis();
        if (now - lastLockTimestamp < 2400) return true;
        lastLockTimestamp = now;
        return s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    static boolean expandNotificationShade() {
        GestureLockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }
}
