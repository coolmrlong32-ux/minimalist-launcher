package com.niagara.local;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Process;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * ColorOS 17 风格最近任务与「最后关闭应用」追踪引擎 (v3.1.0)：
 * - 彻底摒弃无障碍后台事件监听，采用「桌面启动栈 + 划掉关闭栈 + 前台按需 UsageStatsManager 单次查询」三路融合，
 *   实现后台零唤醒、零耗电、精准追踪跨应用切换后的真实最近顺序；
 * - 同步输出两份有序队列：
 *   1) activeStack：供折叠堆叠后台（StackedRecentsOverlay）展示的活跃卡片（过滤已划掉项，支持锁定防清理）；
 *   2) quickLaunchQueue：供底部流体滑条（BottomQuickDockBar）快速启动，第 0 位严格优先命中「最后关闭 / 刚离开」应用。
 */
final class RecentAppsTracker {

    static final String K_RECENT_TS_MAP = "recent_ts_map_v310";
    static final String K_DISMISSED_TS_MAP = "recent_dismissed_map_v310";
    static final String K_LOCKED_RECENTS = "recent_locked_keys_v310";
    static final String K_LAST_CLOSED_KEY = "recent_last_closed_key_v310";
    static final String K_LAST_CLOSED_TS = "recent_last_closed_ts_v310";

    static final int MAX_ACTIVE_CARDS = 12;
    static final int MAX_QUICK_LAUNCH = 8;
    private static final long USAGE_LOOKBACK_MS = 6L * 3600L * 1000L;

    static final class TaskRecord {
        final String idKey;
        final long lastActiveMs;
        final boolean locked;
        final boolean isLastClosed;
        final String badgeLabel;

        TaskRecord(String idKey, long lastActiveMs, boolean locked, boolean isLastClosed, String badgeLabel) {
            this.idKey = idKey;
            this.lastActiveMs = lastActiveMs;
            this.locked = locked;
            this.isLastClosed = isLastClosed;
            this.badgeLabel = badgeLabel;
        }
    }

    static final class Snapshot {
        final List<TaskRecord> activeStack;
        final List<TaskRecord> quickLaunchQueue;

        Snapshot(List<TaskRecord> activeStack, List<TaskRecord> quickLaunchQueue) {
            this.activeStack = activeStack;
            this.quickLaunchQueue = quickLaunchQueue;
        }
    }

    private RecentAppsTracker() {}

    /** 检查是否已授予系统「使用情况访问权限」(PACKAGE_USAGE_STATS)。 */
    static boolean hasUsageAccessPermission(Context ctx) {
        if (ctx == null) return false;
        try {
            AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode;
            if (Build.VERSION.SDK_INT >= 29) {
                mode = appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
            } else {
                mode = appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
            }
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 过滤不应出现在后台堆叠/快启中的系统外壳与输入法包名。 */
    static boolean isIgnoredSystemPackage(String pkg, String ownPkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pkg.equals(ownPkg) || pkg.equals("com.niagara.local") || pkg.equals("com.niagara.loca2")) return true;
        if (pkg.equals("android") || pkg.equals("com.android.systemui")
                || pkg.equals("com.android.launcher") || pkg.equals("com.oppo.launcher")
                || pkg.equals("com.android.permissioncontroller")
                || pkg.equals("com.google.android.permissioncontroller")) {
            return true;
        }
        String lower = pkg.toLowerCase(Locale.ROOT);
        return lower.contains("inputmethod") || lower.contains("keyboard") || lower.endsWith(".ime");
    }

    /**
     * 前台按需单次查询最近 6 小时系统使用事件（必须在后台工作线程调用，严禁在桌面不可见时定时轮询）。
     * @return packageName -> 最近活跃/离开时间戳 (ms)
     */
    static Map<String, Long> queryUsageRecents(Context ctx, long nowMs) {
        Map<String, Long> result = new HashMap<>();
        if (ctx == null || !hasUsageAccessPermission(ctx)) return result;
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return result;
            long start = Math.max(0L, nowMs - USAGE_LOOKBACK_MS);
            UsageEvents events = usm.queryEvents(start, nowMs);
            if (events == null) return result;
            String ownPkg = ctx.getPackageName();
            UsageEvents.Event ev = new UsageEvents.Event();
            while (events.hasNextEvent()) {
                events.getNextEvent(ev);
                int type = ev.getEventType();
                // API 26+: MOVE_TO_FOREGROUND (1) / MOVE_TO_BACKGROUND (2)；API 29+: ACTIVITY_STOPPED (23)
                if (type == UsageEvents.Event.MOVE_TO_FOREGROUND
                        || type == UsageEvents.Event.MOVE_TO_BACKGROUND
                        || type == 23) {
                    String pkg = ev.getPackageName();
                    if (isIgnoredSystemPackage(pkg, ownPkg)) continue;
                    long ts = ev.getTimeStamp();
                    Long prev = result.get(pkg);
                    if (prev == null || ts > prev) {
                        result.put(pkg, ts);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return result;
    }

    /** 记录从桌面启动应用：更新活跃时间戳，并解除此前的划掉过滤标记。 */
    static void recordLaunch(SharedPreferences prefs, String idKey, long nowMs) {
        if (prefs == null || idKey == null || idKey.isEmpty()) return;
        Map<String, Long> tsMap = decodeTimestampMap(prefs.getString(K_RECENT_TS_MAP, ""));
        tsMap.put(idKey, nowMs);
        pruneMapKeepLatest(tsMap, 24);

        Map<String, Long> dismissed = decodeTimestampMap(prefs.getString(K_DISMISSED_TS_MAP, ""));
        boolean changedDismissed = dismissed.remove(idKey) != null;

        SharedPreferences.Editor ed = prefs.edit().putString(K_RECENT_TS_MAP, encodeTimestampMap(tsMap));
        if (changedDismissed) {
            ed.putString(K_DISMISSED_TS_MAP, encodeTimestampMap(dismissed));
        }
        // 重新打开后若原本就是最后关闭项，则最新状态已变为活跃而非待恢复的已关闭项
        if (idKey.equals(prefs.getString(K_LAST_CLOSED_KEY, ""))) {
            ed.remove(K_LAST_CLOSED_KEY).remove(K_LAST_CLOSED_TS);
        }
        ed.apply();
    }

    /** 在堆叠后台中上滑划掉一张卡片：从活跃堆叠移除，并记为「最后关闭应用」供底部一滑快速重启。 */
    static void dismissCard(SharedPreferences prefs, String idKey, long nowMs) {
        if (prefs == null || idKey == null || idKey.isEmpty()) return;
        Map<String, Long> dismissed = decodeTimestampMap(prefs.getString(K_DISMISSED_TS_MAP, ""));
        dismissed.put(idKey, nowMs);
        pruneMapKeepLatest(dismissed, 24);

        prefs.edit()
                .putString(K_DISMISSED_TS_MAP, encodeTimestampMap(dismissed))
                .putString(K_LAST_CLOSED_KEY, idKey)
                .putLong(K_LAST_CLOSED_TS, nowMs)
                .apply();
    }

    /** 切换指定卡片的锁定保护状态，返回切换后的最新锁定状态。 */
    static boolean toggleLock(SharedPreferences prefs, String idKey) {
        if (prefs == null || idKey == null || idKey.isEmpty()) return false;
        Set<String> locked = decodeKeySet(prefs.getString(K_LOCKED_RECENTS, ""));
        boolean nowLocked;
        if (locked.contains(idKey)) {
            locked.remove(idKey);
            nowLocked = false;
        } else {
            locked.add(idKey);
            nowLocked = true;
        }
        prefs.edit().putString(K_LOCKED_RECENTS, encodeKeySet(locked)).apply();
        return nowLocked;
    }

    /**
     * 一键清理所有未锁定卡片：
     * - 锁定项保留；
     * - 所有未锁定项写入 dismissed 映射，且将最靠前的未锁定应用记为「最后关闭」便于误清后底部一滑秒恢复。
     * @return 实际清理的卡片数量
     */
    static int clearUnlocked(SharedPreferences prefs, List<TaskRecord> activeStack, long nowMs) {
        if (prefs == null || activeStack == null || activeStack.isEmpty()) return 0;
        Map<String, Long> dismissed = decodeTimestampMap(prefs.getString(K_DISMISSED_TS_MAP, ""));
        String firstClearedKey = null;
        int cleared = 0;
        for (TaskRecord r : activeStack) {
            if (r == null || r.locked || r.idKey == null || r.idKey.isEmpty()) continue;
            dismissed.put(r.idKey, nowMs);
            if (firstClearedKey == null) firstClearedKey = r.idKey;
            cleared++;
        }
        if (cleared <= 0) return 0;
        pruneMapKeepLatest(dismissed, 32);
        SharedPreferences.Editor ed = prefs.edit()
                .putString(K_DISMISSED_TS_MAP, encodeTimestampMap(dismissed));
        if (firstClearedKey != null) {
            ed.putString(K_LAST_CLOSED_KEY, firstClearedKey)
                    .putLong(K_LAST_CLOSED_TS, nowMs);
        }
        ed.apply();
        return cleared;
    }

    static Set<String> loadLockedKeys(SharedPreferences prefs) {
        if (prefs == null) return new HashSet<>();
        return decodeKeySet(prefs.getString(K_LOCKED_RECENTS, ""));
    }

    static Map<String, Long> loadLocalTimestamps(SharedPreferences prefs) {
        if (prefs == null) return new HashMap<>();
        return decodeTimestampMap(prefs.getString(K_RECENT_TS_MAP, ""));
    }

    static Map<String, Long> loadDismissedTimestamps(SharedPreferences prefs) {
        if (prefs == null) return new HashMap<>();
        return decodeTimestampMap(prefs.getString(K_DISMISSED_TS_MAP, ""));
    }

    /**
     * 纯算法核心（零 Android 运行时依赖，100% 可纯 JVM 单元测试）：
     * 融合桌面本地启动记录、UsageStats 跨应用记录、划掉过滤表、锁定集合与最后关闭记录，
     * 产出折叠堆叠活跃队列（activeStack）与底部滑动快启队列（quickLaunchQueue）。
     */
    static Snapshot computeSnapshot(
            List<String> legacyRecentKeys,
            Map<String, Long> localTsByKey,
            Map<String, Long> usageTsByKey,
            Map<String, Long> dismissedTsByKey,
            Set<String> lockedKeys,
            String lastClosedKey,
            long lastClosedTs,
            Set<String> validIdKeys,
            long nowMs) {

        Map<String, Long> merged = new HashMap<>();

        // 1. 兼容旧版 recent_keys 顺序（赋予保序基线时间）
        if (legacyRecentKeys != null) {
            int n = legacyRecentKeys.size();
            for (int i = 0; i < n; i++) {
                String k = legacyRecentKeys.get(i);
                if (k == null || k.isEmpty()) continue;
                if (validIdKeys != null && !validIdKeys.contains(k)) continue;
                long syntheticTs = Math.max(1L, nowMs - 3600_000L - (long) i * 1000L);
                Long prev = merged.get(k);
                if (prev == null || syntheticTs > prev) merged.put(k, syntheticTs);
            }
        }

        // 2. 桌面本地启动时间戳
        if (localTsByKey != null) {
            for (Map.Entry<String, Long> e : localTsByKey.entrySet()) {
                String k = e.getKey();
                Long ts = e.getValue();
                if (k == null || ts == null || ts <= 0L) continue;
                if (validIdKeys != null && !validIdKeys.contains(k)) continue;
                Long prev = merged.get(k);
                if (prev == null || ts > prev) merged.put(k, ts);
            }
        }

        // 3. 系统 UsageStats 前台按需事件时间戳（可捕捉跨应用跳转）
        if (usageTsByKey != null) {
            for (Map.Entry<String, Long> e : usageTsByKey.entrySet()) {
                String k = e.getKey();
                Long ts = e.getValue();
                if (k == null || ts == null || ts <= 0L) continue;
                if (validIdKeys != null && !validIdKeys.contains(k)) continue;
                Long prev = merged.get(k);
                if (prev == null || ts > prev) merged.put(k, ts);
            }
        }

        // 4. 过滤已划掉且划掉之后未重新活跃的卡片，生成堆叠活跃栈
        List<Map.Entry<String, Long>> activeEntries = new ArrayList<>();
        for (Map.Entry<String, Long> e : merged.entrySet()) {
            String k = e.getKey();
            long activeTs = e.getValue();
            Long disTs = dismissedTsByKey == null ? null : dismissedTsByKey.get(k);
            if (disTs != null && activeTs <= disTs) {
                continue;
            }
            activeEntries.add(e);
        }

        Collections.sort(activeEntries, new Comparator<Map.Entry<String, Long>>() {
            @Override
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                int c = Long.compare(b.getValue(), a.getValue());
                return c != 0 ? c : a.getKey().compareTo(b.getKey());
            }
        });

        List<TaskRecord> activeStack = new ArrayList<>();
        for (int i = 0; i < activeEntries.size() && activeStack.size() < MAX_ACTIVE_CARDS; i++) {
            Map.Entry<String, Long> e = activeEntries.get(i);
            String k = e.getKey();
            boolean isLocked = lockedKeys != null && lockedKeys.contains(k);
            String tag = (i == 0) ? "刚离开" : "最近使用";
            activeStack.add(new TaskRecord(k, e.getValue(), isLocked, false, tag));
        }

        // 5. 构建底部滑动快速启动队列：严格优先命中「最后关闭」或「刚离开」应用
        List<TaskRecord> quickQueue = new ArrayList<>();
        Set<String> addedQuick = new HashSet<>();

        boolean hasValidLastClosed = lastClosedKey != null && !lastClosedKey.isEmpty()
                && (validIdKeys == null || validIdKeys.contains(lastClosedKey));
        long activeTopTs = activeStack.isEmpty() ? 0L : activeStack.get(0).lastActiveMs;
        // 若划掉动作发生在最新活跃应用之后（或当前活跃栈为空），把「最后关闭」放第 0 位，一划秒重开
        boolean putLastClosedFirst = hasValidLastClosed && (activeStack.isEmpty() || lastClosedTs >= activeTopTs);

        if (putLastClosedFirst) {
            boolean isLocked = lockedKeys != null && lockedKeys.contains(lastClosedKey);
            quickQueue.add(new TaskRecord(lastClosedKey, lastClosedTs, isLocked, true, "最后关闭"));
            addedQuick.add(lastClosedKey);
        }

        for (TaskRecord r : activeStack) {
            if (quickQueue.size() >= MAX_QUICK_LAUNCH) break;
            if (addedQuick.add(r.idKey)) {
                String lbl = quickQueue.isEmpty() ? "刚离开" : ("最近 #" + (quickQueue.size() + 1));
                quickQueue.add(new TaskRecord(r.idKey, r.lastActiveMs, r.locked, false, lbl));
            }
        }

        // 若「最后关闭」比最新活跃更早但仍存在且未加入队列，将其插在紧邻首位之后方便快速找回
        if (hasValidLastClosed && !putLastClosedFirst && addedQuick.add(lastClosedKey)) {
            boolean isLocked = lockedKeys != null && lockedKeys.contains(lastClosedKey);
            TaskRecord closedRec = new TaskRecord(lastClosedKey, lastClosedTs, isLocked, true, "最后关闭");
            if (quickQueue.size() >= 1) {
                quickQueue.add(1, closedRec);
                if (quickQueue.size() > MAX_QUICK_LAUNCH) {
                    quickQueue.remove(quickQueue.size() - 1);
                }
            } else {
                quickQueue.add(closedRec);
            }
        }

        return new Snapshot(activeStack, quickQueue);
    }

    /** 格式化相对时间（供堆叠卡片头部使用）。 */
    static String formatRelativeAgo(long tsMs, long nowMs) {
        if (tsMs <= 0L) return "最近";
        long diff = Math.max(0L, nowMs - tsMs);
        if (diff < 60_000L) return "刚刚";
        long min = diff / 60_000L;
        if (min < 60L) return min + " 分钟前";
        long hr = min / 60L;
        if (hr < 24L) return hr + " 小时前";
        return (hr / 24L) + " 天前";
    }

    // ---------- 轻量零依赖序列化工具（避免 JSON 异常与多余开销） ----------
    static Map<String, Long> decodeTimestampMap(String raw) {
        Map<String, Long> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        String[] entries = raw.split("\n");
        for (String line : entries) {
            int eq = line.lastIndexOf('=');
            if (eq <= 0 || eq >= line.length() - 1) continue;
            String k = line.substring(0, eq);
            try {
                long v = Long.parseLong(line.substring(eq + 1));
                if (v > 0L) map.put(k, v);
            } catch (Throwable ignored) {}
        }
        return map;
    }

    static String encodeTimestampMap(Map<String, Long> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Long> e : map.entrySet()) {
            if (e.getKey() == null || e.getKey().isEmpty() || e.getValue() == null) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getKey().replace('\n', ' ')).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    static Set<String> decodeKeySet(String raw) {
        Set<String> set = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty()) return set;
        String[] parts = raw.split("\n");
        for (String s : parts) {
            if (s != null && !s.isEmpty()) set.add(s);
        }
        return set;
    }

    static String encodeKeySet(Set<String> set) {
        if (set == null || set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String s : set) {
            if (s == null || s.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(s.replace('\n', ' '));
        }
        return sb.toString();
    }

    private static void pruneMapKeepLatest(Map<String, Long> map, int maxEntries) {
        if (map.size() <= maxEntries) return;
        List<Map.Entry<String, Long>> list = new ArrayList<>(map.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Long>>() {
            @Override
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return Long.compare(b.getValue(), a.getValue());
            }
        });
        Set<String> keep = new HashSet<>();
        for (int i = 0; i < Math.min(maxEntries, list.size()); i++) {
            keep.add(list.get(i).getKey());
        }
        Iterator<String> it = map.keySet().iterator();
        while (it.hasNext()) {
            if (!keep.contains(it.next())) it.remove();
        }
    }
}
