package com.niagara.local;

public final class ColorOsBackgroundPolicyTest {

    public static void run() {
        // 1. OPlus / ColorOS / OnePlus / Realme 识别
        assertTrue(ColorOsBackgroundPolicy.isOplusFamily("OPPO", "OPPO"), "OPPO should be recognized");
        assertTrue(ColorOsBackgroundPolicy.isOplusFamily("OnePlus", "OnePlus"), "OnePlus should be recognized");
        assertTrue(ColorOsBackgroundPolicy.isOplusFamily("realme", "realme"), "realme should be recognized");
        assertTrue(ColorOsBackgroundPolicy.isOplusFamily("Qualcomm", "oneplus_cn"), "brand fallback should match");
        assertFalse(ColorOsBackgroundPolicy.isOplusFamily("Google", "google"), "Pixel should not match OPlus");
        assertFalse(ColorOsBackgroundPolicy.isOplusFamily("Xiaomi", "Redmi"), "Xiaomi should not match OPlus");
        assertFalse(ColorOsBackgroundPolicy.isOplusFamily(null, null), "null inputs should not throw");

        // 2. Android 17 线程优先级合法边界 [-20, 19]
        assertEq(-20, ColorOsBackgroundPolicy.clampThreadPriority(-35), "below -20 clamps to -20");
        assertEq(-20, ColorOsBackgroundPolicy.clampThreadPriority(-20), "lower bound preserved");
        assertEq(10, ColorOsBackgroundPolicy.clampThreadPriority(10), "THREAD_PRIORITY_BACKGROUND preserved");
        assertEq(19, ColorOsBackgroundPolicy.clampThreadPriority(19), "upper bound preserved");
        assertEq(19, ColorOsBackgroundPolicy.clampThreadPriority(42), "above 19 clamps to 19");

        // 3. 一次性保活迁移幂等判定
        assertTrue(ColorOsBackgroundPolicy.shouldMigrateKeepAlive(false), "first launch should migrate");
        assertFalse(ColorOsBackgroundPolicy.shouldMigrateKeepAlive(true), "already migrated should not reset");

        // 4. 通知监听三态健康评估
        assertEq(ColorOsBackgroundPolicy.NOTIF_DISABLED,
                ColorOsBackgroundPolicy.evaluateNotificationHealth(false, false), "disabled setting");
        assertEq(ColorOsBackgroundPolicy.NOTIF_DISABLED,
                ColorOsBackgroundPolicy.evaluateNotificationHealth(false, true), "disabled setting overrides bound");
        assertEq(ColorOsBackgroundPolicy.NOTIF_DISCONNECTED,
                ColorOsBackgroundPolicy.evaluateNotificationHealth(true, false), "enabled but disconnected");
        assertEq(ColorOsBackgroundPolicy.NOTIF_CONNECTED,
                ColorOsBackgroundPolicy.evaluateNotificationHealth(true, true), "enabled and connected");

        System.out.println("[PASS] ColorOsBackgroundPolicyTest");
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
}
