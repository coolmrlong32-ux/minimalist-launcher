package com.niagara.local;

public final class WaveRailGeometryTest {

    public static void run() {
        float dp = 3.0f; // 典型 6.7" 旗舰屏 density=3.0 (1080x2745 -> 915dp 高)
        int screenH = Math.round(915f * dp);
        int topInset = Math.round(36f * dp);
        int navBottom = Math.round(24f * dp);

        // 1. 满字母数时高度被收紧在 380dp 以内，且顶部 ★ / A 落在屏幕 40% 以下的单手拇指弧区
        int fullRailH = WaveRailGeometry.computeRailHeightPx(screenH, topInset, navBottom, 27, dp);
        int fullTopM = WaveRailGeometry.computeTopMarginPx(screenH, topInset, navBottom, fullRailH, dp);
        assertTrue(fullRailH <= Math.round(380f * dp), "full rail height must be <= 380dp");
        assertTrue(fullRailH >= Math.round(250f * dp), "full rail height must be >= 250dp");
        assertTrue(fullTopM >= Math.round(screenH * 0.40f),
                "top ★/A must sit at >=40% from top for one-handed thumb reach");

        // 2. 较少应用首字母时，导轨更紧凑且贴底更低
        int smallRailH = WaveRailGeometry.computeRailHeightPx(screenH, topInset, navBottom, 12, dp);
        int smallTopM = WaveRailGeometry.computeTopMarginPx(screenH, topInset, navBottom, smallRailH, dp);
        assertTrue(smallRailH < fullRailH, "fewer symbols should yield shorter rail");
        assertTrue(smallTopM > fullTopM, "shorter rail should anchor lower toward thumb");

        // 3. 小屏设备（640dp 高）不超过屏幕 46% 且不压顶不压底
        int smallScreenH = Math.round(640f * dp);
        int compactH = WaveRailGeometry.computeRailHeightPx(smallScreenH, topInset, navBottom, 27, dp);
        int compactTop = WaveRailGeometry.computeTopMarginPx(smallScreenH, topInset, navBottom, compactH, dp);
        int botM = WaveRailGeometry.computeBottomMarginPx(navBottom, dp);
        assertTrue(compactH <= Math.round(smallScreenH * 0.46f) + 1, "small screen respects 46% height cap");
        assertTrue(compactTop >= topInset + Math.round(168f * dp), "respects minimum top header clearance");
        assertTrue(compactTop + compactH + botM <= smallScreenH + 2, "fits cleanly above bottom coin");

        // 4. Android 200dp 系统边缘手势排除区严守上限
        int[] idleEx = WaveRailGeometry.computeExclusionRangePx(fullRailH, -1f, false, dp);
        assertTrue(idleEx[1] > idleEx[0], "idle exclusion should be non-empty");
        assertTrue((idleEx[1] - idleEx[0]) <= Math.round(200f * dp), "idle exclusion <= 200dp Android limit");

        int[] trackTopEx = WaveRailGeometry.computeExclusionRangePx(fullRailH, 10f, true, dp);
        assertEq(0, trackTopEx[0], "top-edge tracking clamps at 0");
        assertTrue((trackTopEx[1] - trackTopEx[0]) <= Math.round(200f * dp), "tracking exclusion <= 200dp limit");

        int[] trackBotEx = WaveRailGeometry.computeExclusionRangePx(fullRailH, fullRailH - 5f, true, dp);
        assertEq(fullRailH, trackBotEx[1], "bottom-edge tracking clamps at railHeight");
        assertTrue((trackBotEx[1] - trackBotEx[0]) <= Math.round(200f * dp), "bottom tracking <= 200dp limit");

        System.out.println("[PASS] WaveRailGeometryTest");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
    }

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }
}
