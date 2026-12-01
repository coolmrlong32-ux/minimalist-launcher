package com.niagara.local;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * 可选强力前台守护服务 (v3.1.0 Android 17 / ColorOS 17 合规加固版)：
 * - 默认采用「ColorOS 17 智能记忆模式」（不启动本服务，顺应潮汐引擎精准留存与墓碑冻结）；
 * - 当低内存机型用户手动开启「强力前台守护」时：
 *   1) 在 onCreate() 内第一时间调用 startForeground()，彻底避免 5 秒超时异常；
 *   2) 返回 START_NOT_STICKY，杜绝进程回收后系统从后台违规重启 FGS 触发崩溃循环。
 */
public class KeepAliveService extends Service {
    private static final String CHANNEL_ID = "niagara_local_keepalive";
    private static final int NOTIF_ID = 101;
    static volatile boolean isRunning = false;

    static void startServiceSafely(Context ctx) {
        if (ctx == null) return;
        try {
            Intent i = new Intent(ctx, KeepAliveService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
        } catch (Throwable ignored) {
            // Android 12–17 后台启动 FGS 受限时安全吞并 ForegroundServiceStartNotAllowedException
            isRunning = false;
        }
    }

    static void stopServiceSafely(Context ctx) {
        if (ctx == null) return;
        try {
            ctx.stopService(new Intent(ctx, KeepAliveService.class));
        } catch (Throwable ignored) {}
        isRunning = false;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannel();
        promoteForegroundSafely();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!isRunning) {
            promoteForegroundSafely();
        }
        // START_NOT_STICKY：避免进程被 LMK/内存限制器回收后在后台违规重拉 FGS；用户回桌面时在前台按需恢复
        return START_NOT_STICKY;
    }

    private void ensureChannel() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID, "流光桌面强力守护（可选）", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                ch.setDescription("仅在手动开启「强力前台守护」时使用，可在桌面设置切回智能记忆模式");
                nm.createNotificationChannel(ch);
            }
        } catch (Throwable ignored) {}
    }

    private void promoteForegroundSafely() {
        try {
            Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
            int iconId = getApplicationInfo().icon;
            if (iconId == 0) {
                iconId = getResources().getIdentifier("ic_launcher", "drawable", getPackageName());
            }
            if (iconId == 0) {
                iconId = android.R.drawable.sym_def_app_icon;
            }
            Notification n = new Notification.Builder(this, CHANNEL_ID)
                    .setSmallIcon(iconId)
                    .setContentTitle("流光桌面 · 强力前台守护中")
                    .setContentText("可在桌面设置中切回 ColorOS 17 智能记忆模式")
                    .setOngoing(true)
                    .setShowWhen(false)
                    .setContentIntent(pi)
                    .build();
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
            isRunning = true;
        } catch (Throwable t) {
            isRunning = false;
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
