package com.niagara.local;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ColorOS 17（Android 17）后台管控策略中心 (v3.1.0)：
 * - 统一管理 ColorOS / 一加 / 真我设备识别与「智能记忆模式」一次性平滑迁移；
 * - 强制约束 Process.setThreadPriority 至 [-20, 19]，适配 Android 17 线程优先级合法校验；
 * - 区分通知监听「未授权 / 已断开 / 已连接」三态，杜绝假就绪；
 * - 构造安全的 ColorOS 专属耗电与自启动入口探测链。
 */
final class ColorOsBackgroundPolicy {

    static final String K_KEEP_ALIVE = "keep_alive";
    static final String K_KEEP_ALIVE_MIGRATED_V310 = "keep_alive_coloros17_v310";

    static final int NOTIF_DISABLED = 0;
    static final int NOTIF_DISCONNECTED = 1;
    static final int NOTIF_CONNECTED = 2;

    private ColorOsBackgroundPolicy() {}

    static boolean isOplusFamily(String manufacturer, String brand) {
        String m = manufacturer == null ? "" : manufacturer.toLowerCase(Locale.ROOT);
        String b = brand == null ? "" : brand.toLowerCase(Locale.ROOT);
        return m.contains("oppo") || m.contains("oneplus") || m.contains("realme")
                || b.contains("oppo") || b.contains("oneplus") || b.contains("realme");
    }

    static boolean isOplusDevice() {
        return isOplusFamily(Build.MANUFACTURER, Build.BRAND);
    }

    /** Android 17 对 Process.setThreadPriority 超范围值直接抛 IllegalArgumentException，统一夹紧至 [-20, 19]。 */
    static int clampThreadPriority(int priority) {
        return Math.max(-20, Math.min(19, priority));
    }

    /** 判定是否应执行一次性保活策略迁移。 */
    static boolean shouldMigrateKeepAlive(boolean alreadyMigrated) {
        return !alreadyMigrated;
    }

    /**
     * 首次升级至 v3.1.0 时执行一次性平滑迁移：
     * 默认切入「ColorOS 17 智能记忆模式」（不挂冗余前台服务），保留用户后续手动开启「强力前台守护」的设置。
     * @return true 表示本次发生了迁移，调用方应确保停止旧版常驻服务
     */
    static boolean migrateKeepAlivePolicyIfNeeded(SharedPreferences prefs) {
        if (prefs == null) return false;
        if (!shouldMigrateKeepAlive(prefs.getBoolean(K_KEEP_ALIVE_MIGRATED_V310, false))) {
            return false;
        }
        prefs.edit()
                .putBoolean(K_KEEP_ALIVE, false)
                .putBoolean(K_KEEP_ALIVE_MIGRATED_V310, true)
                .apply();
        return true;
    }

    static int evaluateNotificationHealth(boolean settingEnabled, boolean serviceBound) {
        if (!settingEnabled) return NOTIF_DISABLED;
        return serviceBound ? NOTIF_CONNECTED : NOTIF_DISCONNECTED;
    }

    static boolean isBackgroundRestricted(Context ctx) {
        if (ctx == null || Build.VERSION.SDK_INT < 28) return false;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            return am != null && am.isBackgroundRestricted();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 构建 ColorOS / OPlus 耗电管理与自启动设置入口候选链，调用方按顺序安全尝试并最终降级至系统应用详情页。
     */
    static List<Intent> buildColorOsBackgroundIntents(String pkg) {
        List<Intent> candidates = new ArrayList<>();
        String[][] targets = new String[][]{
                {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"},
                {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerControlActivity"},
                {"com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"},
                {"com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"}
        };
        for (String[] pair : targets) {
            Intent i = new Intent();
            i.setComponent(new ComponentName(pair[0], pair[1]));
            if (pkg != null && !pkg.isEmpty()) {
                i.putExtra("package_name", pkg);
                i.putExtra("pkg_name", pkg);
            }
            candidates.add(i);
        }
        return candidates;
    }
}
