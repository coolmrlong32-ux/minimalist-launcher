package com.niagara.local;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RecentAppsTrackerTest {

    public static void run() {
        testSystemPackageFilter();
        testMergeAndDismissFiltering();
        testLastClosedPrioritizedInQuickLaunch();
        testNewerActiveAppBeatsOlderClosedInQuickLaunch();
        testTimestampMapRoundTrip();
        testRelativeAgoFormatting();
        testIncrementalUsageQueryWindow();
        System.out.println("[PASS] RecentAppsTrackerTest");
    }

    private static void testSystemPackageFilter() {
        assertTrue(RecentAppsTracker.isIgnoredSystemPackage("com.niagara.local", "com.niagara.local"), "own pkg ignored");
        assertTrue(RecentAppsTracker.isIgnoredSystemPackage("com.android.systemui", "com.niagara.local"), "systemui ignored");
        assertTrue(RecentAppsTracker.isIgnoredSystemPackage("com.sohu.inputmethod.sogou", "com.niagara.local"), "ime ignored");
        assertFalse(RecentAppsTracker.isIgnoredSystemPackage("com.tencent.mm", "com.niagara.local"), "wechat kept");
    }

    private static void testMergeAndDismissFiltering() {
        long now = 1_700_000_000_000L;
        Set<String> valid = new HashSet<>(Arrays.asList("wx", "zfb", "bili", "chrome"));

        Map<String, Long> localTs = new HashMap<>();
        localTs.put("wx", now - 60_000L);
        localTs.put("zfb", now - 120_000L);

        // UsageStats 捕获到用户从微信里直接跳去 Chrome（桌面本地记录里没有）
        Map<String, Long> usageTs = new HashMap<>();
        usageTs.put("chrome", now - 10_000L);
        usageTs.put("bili", now - 300_000L);

        // 用户已将 zfb 在 now - 100s 时划掉（晚于 zfb 的活跃时间 now - 120s）
        Map<String, Long> dismissed = new HashMap<>();
        dismissed.put("zfb", now - 100_000L);

        Set<String> locked = new HashSet<>(Collections.singletonList("wx"));

        RecentAppsTracker.Snapshot snap = RecentAppsTracker.computeSnapshot(
                Arrays.asList("zfb", "wx"),
                localTs, usageTs, dismissed, locked,
                "zfb", now - 100_000L, valid, now);

        // activeStack 不应包含已划掉且未重开的 zfb，顺序为 chrome -> wx -> bili
        assertEq(3, snap.activeStack.size(), "activeStack size after filtering dismissed");
        assertStrEq("chrome", snap.activeStack.get(0).idKey, "newest usage app first");
        assertStrEq("wx", snap.activeStack.get(1).idKey, "second app wx");
        assertTrue(snap.activeStack.get(1).locked, "wx should preserve lock flag");
        assertStrEq("bili", snap.activeStack.get(2).idKey, "third app bili");
    }

    private static void testLastClosedPrioritizedInQuickLaunch() {
        long now = 1_700_000_000_000L;
        Set<String> valid = new HashSet<>(Arrays.asList("wx", "zfb", "bili"));

        Map<String, Long> localTs = new HashMap<>();
        localTs.put("wx", now - 30_000L);
        localTs.put("zfb", now - 60_000L);
        localTs.put("bili", now - 90_000L);

        // 用户刚刚（now - 5s）在堆叠视图划掉了 wx
        Map<String, Long> dismissed = new HashMap<>();
        dismissed.put("wx", now - 5_000L);

        RecentAppsTracker.Snapshot snap = RecentAppsTracker.computeSnapshot(
                Arrays.asList("wx", "zfb", "bili"),
                localTs, null, dismissed, Collections.<String>emptySet(),
                "wx", now - 5_000L, valid, now);

        // activeStack 移除 wx，仅剩 zfb -> bili
        assertEq(2, snap.activeStack.size(), "activeStack removes dismissed wx");
        assertStrEq("zfb", snap.activeStack.get(0).idKey, "active top is zfb");

        // 底部滑条快启队列第 0 位必须命中刚关闭的 wx，方便一划重启！
        assertEq(3, snap.quickLaunchQueue.size(), "quickLaunchQueue includes lastClosed + active");
        assertStrEq("wx", snap.quickLaunchQueue.get(0).idKey, "quickLaunch[0] is last closed wx");
        assertTrue(snap.quickLaunchQueue.get(0).isLastClosed, "quickLaunch[0] marked as lastClosed");
        assertStrEq("最后关闭", snap.quickLaunchQueue.get(0).badgeLabel, "badge label is 最后关闭");
        assertStrEq("zfb", snap.quickLaunchQueue.get(1).idKey, "quickLaunch[1] is zfb");
    }

    private static void testNewerActiveAppBeatsOlderClosedInQuickLaunch() {
        long now = 1_700_000_000_000L;
        Set<String> valid = new HashSet<>(Arrays.asList("wx", "zfb"));

        Map<String, Long> localTs = new HashMap<>();
        localTs.put("wx", now - 5_000L);   // 刚刚才退出微信回到桌面
        localTs.put("zfb", now - 120_000L);

        Map<String, Long> dismissed = new HashMap<>();
        dismissed.put("zfb", now - 60_000L); // 1 分钟前划掉过支付宝

        RecentAppsTracker.Snapshot snap = RecentAppsTracker.computeSnapshot(
                Collections.<String>emptyList(),
                localTs, null, dismissed, Collections.<String>emptySet(),
                "zfb", now - 60_000L, valid, now);

        // 因为刚离开微信（5s前）晚于划掉支付宝（60s前），第 0 位应是刚离开的 wx，第 1 位保留最后关闭 zfb
        assertStrEq("wx", snap.quickLaunchQueue.get(0).idKey, "most recently left app takes slot 0");
        assertStrEq("刚离开", snap.quickLaunchQueue.get(0).badgeLabel, "slot 0 labeled 刚离开");
        assertStrEq("zfb", snap.quickLaunchQueue.get(1).idKey, "older closed app kept at slot 1");
        assertStrEq("最后关闭", snap.quickLaunchQueue.get(1).badgeLabel, "slot 1 labeled 最后关闭");
    }

    private static void testTimestampMapRoundTrip() {
        Map<String, Long> src = new HashMap<>();
        src.put("0|com.tencent.mm/.ui.LauncherUI", 1700000123456L);
        src.put("0|com.eg.android.AlipayGphone/.AlipayLogin", 1700000654321L);
        String encoded = RecentAppsTracker.encodeTimestampMap(src);
        Map<String, Long> decoded = RecentAppsTracker.decodeTimestampMap(encoded);
        assertEq(src.size(), decoded.size(), "decoded map size");
        assertTrue(Long.valueOf(1700000123456L).equals(decoded.get("0|com.tencent.mm/.ui.LauncherUI")), "wx ts preserved");
        assertTrue(Long.valueOf(1700000654321L).equals(decoded.get("0|com.eg.android.AlipayGphone/.AlipayLogin")), "zfb ts preserved");
    }

    private static void testRelativeAgoFormatting() {
        long now = 1_700_000_000_000L;
        assertStrEq("刚刚", RecentAppsTracker.formatRelativeAgo(now - 20_000L, now), "<1m");
        assertStrEq("5 分钟前", RecentAppsTracker.formatRelativeAgo(now - 5L * 60_000L, now), "5m");
        assertStrEq("2 小时前", RecentAppsTracker.formatRelativeAgo(now - 2L * 3600_000L, now), "2h");
    }

    private static void testIncrementalUsageQueryWindow() {
        long now = 1_700_000_000_000L;
        // 首次查询（lastQueryMs == 0）：回溯完整 6h 窗口
        long firstStart = RecentAppsTracker.computeQueryStartMs(0L, now);
        assertTrue(firstStart == now - 6L * 3600L * 1000L, "first query uses full 6h window");

        // 增量查询（10 分钟前刚查过）：只回溯到 lastQueryMs - 5m（而非完整 6h）
        long tenMinAgo = now - 10L * 60L * 1000L;
        long deltaStart = RecentAppsTracker.computeQueryStartMs(tenMinAgo, now);
        assertTrue(deltaStart == tenMinAgo - 5L * 60L * 1000L, "incremental delta overlaps by 5m");

        // 超过 6h 未查过时仍受 6h 上限约束
        long twoDaysAgo = now - 48L * 3600L * 1000L;
        long clamped = RecentAppsTracker.computeQueryStartMs(twoDaysAgo, now);
        assertTrue(clamped == now - 6L * 3600L * 1000L, "stale lastQueryMs clamped to 6h");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
    }

    private static void assertFalse(boolean cond, String msg) {
        if (cond) throw new AssertionError("Expected false: " + msg);
    }

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }

    private static void assertStrEq(String expected, String actual, String msg) {
        if ((expected == null && actual != null) || (expected != null && !expected.equals(actual))) {
            throw new AssertionError(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }
}
