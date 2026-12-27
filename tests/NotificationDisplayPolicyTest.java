package com.niagara.local;

public final class NotificationDisplayPolicyTest {

    public static void run() {
        // 1. 模式范围夹紧
        assertEq(NotificationDisplayPolicy.MODE_BADGE_ONLY, NotificationDisplayPolicy.clampMode(-5), "negative clamps to BADGE_ONLY");
        assertEq(NotificationDisplayPolicy.MODE_BADGE_ONLY, NotificationDisplayPolicy.clampMode(0), "0 preserved");
        assertEq(NotificationDisplayPolicy.MODE_PREVIEW, NotificationDisplayPolicy.clampMode(1), "1 preserved");
        assertEq(NotificationDisplayPolicy.MODE_OFF, NotificationDisplayPolicy.clampMode(2), "2 preserved");
        assertEq(NotificationDisplayPolicy.MODE_OFF, NotificationDisplayPolicy.clampMode(99), "overflow clamps to OFF");

        // 2. 正文展示门控（默认隐私极简模式下严禁暴露正文）
        assertFalse(NotificationDisplayPolicy.shouldShowContent(NotificationDisplayPolicy.MODE_BADGE_ONLY),
                "BADGE_ONLY must hide notification content");
        assertTrue(NotificationDisplayPolicy.shouldShowContent(NotificationDisplayPolicy.MODE_PREVIEW),
                "PREVIEW allows notification content");
        assertFalse(NotificationDisplayPolicy.shouldShowContent(NotificationDisplayPolicy.MODE_OFF),
                "OFF must hide notification content");
        assertFalse(NotificationDisplayPolicy.shouldShowContent(-1), "out-of-range defaults to hiding content");

        // 3. 到达指示器判定
        assertTrue(NotificationDisplayPolicy.shouldShowUnreadIndicator(NotificationDisplayPolicy.MODE_BADGE_ONLY, true),
                "BADGE_ONLY shows indicator when unread");
        assertFalse(NotificationDisplayPolicy.shouldShowUnreadIndicator(NotificationDisplayPolicy.MODE_BADGE_ONLY, false),
                "BADGE_ONLY hides indicator when no unread");
        assertTrue(NotificationDisplayPolicy.shouldShowUnreadIndicator(NotificationDisplayPolicy.MODE_PREVIEW, true),
                "PREVIEW shows indicator fallback when unread");
        assertFalse(NotificationDisplayPolicy.shouldShowUnreadIndicator(NotificationDisplayPolicy.MODE_OFF, true),
                "OFF suppresses indicator even when unread");

        // 4. 首页动态浮现未读应用策略
        assertTrue(NotificationDisplayPolicy.shouldSurfaceUnreadApp(NotificationDisplayPolicy.MODE_BADGE_ONLY, true),
                "BADGE_ONLY allows surfacing unread app without content");
        assertFalse(NotificationDisplayPolicy.shouldSurfaceUnreadApp(NotificationDisplayPolicy.MODE_BADGE_ONLY, false),
                "respect user toggle when disabled");
        assertFalse(NotificationDisplayPolicy.shouldSurfaceUnreadApp(NotificationDisplayPolicy.MODE_OFF, true),
                "OFF disables surfacing unread apps");

        // 5. 角标数字与隐私 Pop-up 摘要文案
        assertEqStr("", NotificationDisplayPolicy.formatCountBadge(0), "0 renders clean dot");
        assertEqStr("", NotificationDisplayPolicy.formatCountBadge(1), "1 renders clean dot");
        assertEqStr("2", NotificationDisplayPolicy.formatCountBadge(2), "2 renders 2");
        assertEqStr("9", NotificationDisplayPolicy.formatCountBadge(9), "9 renders 9");
        assertEqStr("9+", NotificationDisplayPolicy.formatCountBadge(10), "10 renders 9+");
        assertEqStr("9+", NotificationDisplayPolicy.formatCountBadge(128), "large count caps at 9+");

        assertEqStr("有 1 条新通知", NotificationDisplayPolicy.formatPrivacyPopupTitle(0), "clamp min 1");
        assertEqStr("有 3 条新通知", NotificationDisplayPolicy.formatPrivacyPopupTitle(3), "exact count");
        assertEqStr("点击进入应用查看详情", NotificationDisplayPolicy.formatPrivacyPopupHint(), "privacy hint");

        System.out.println("[PASS] NotificationDisplayPolicyTest");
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

    private static void assertEqStr(String expected, String actual, String msg) {
        if (!expected.equals(actual)) {
            throw new AssertionError(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }
}
