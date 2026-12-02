package com.niagara.local;

public final class LunarStatusEngineTest {

    public static void run() {
        testSpringFestivals();
        testLeapMonthBoundary();
        testSolarTermsAcrossYear();
        System.out.println("[PASS] LunarStatusEngineTest");
    }

    private static void testSpringFestivals() {
        // 2025-01-29 is Lunar 正月初一
        String s2025 = LunarStatusEngine.getLunarSummary(2025, 1, 29);
        assertTrue(s2025.startsWith("正月初一"), "2025-01-29 should be 正月初一, got " + s2025);

        // 2026-02-17 is Lunar 正月初一
        String s2026 = LunarStatusEngine.getLunarSummary(2026, 2, 17);
        assertTrue(s2026.startsWith("正月初一"), "2026-02-17 should be 正月初一, got " + s2026);
    }

    private static void testLeapMonthBoundary() {
        // 2025 has 闰六月: 2025-07-24 = 六月三十, 2025-07-25 = 闰六月初一, 2025-08-22 = 闰六月廿九, 2025-08-23 = 七月初一
        String before = LunarStatusEngine.getLunarSummary(2025, 7, 24);
        String leapStart = LunarStatusEngine.getLunarSummary(2025, 7, 25);
        String leapEnd = LunarStatusEngine.getLunarSummary(2025, 8, 22);
        String after = LunarStatusEngine.getLunarSummary(2025, 8, 23);

        assertTrue(before.startsWith("六月三十"), "2025-07-24 should be 六月三十, got " + before);
        assertTrue(leapStart.startsWith("闰六月初一"), "2025-07-25 should be 闰六月初一, got " + leapStart);
        assertTrue(leapEnd.startsWith("闰六月廿九"), "2025-08-22 should be 闰六月廿九, got " + leapEnd);
        assertTrue(after.startsWith("七月初一"), "2025-08-23 should be 七月初一, got " + after);
    }

    private static void testSolarTermsAcrossYear() {
        // 2024 leap year: 立春 Feb 4, 清明 Apr 4, 夏至 Jun 21, 冬至 Dec 21
        assertStrEq("立春", LunarStatusEngine.solarTerm(2024, 2, 4), "2024-02-04 立春");
        assertStrEq("清明", LunarStatusEngine.solarTerm(2024, 4, 4), "2024-04-04 清明");
        assertStrEq("夏至", LunarStatusEngine.solarTerm(2024, 6, 21), "2024-06-21 夏至");
        assertStrEq("冬至", LunarStatusEngine.solarTerm(2024, 12, 21), "2024-12-21 冬至");

        // 2026: 清明 Apr 5, 立秋 Aug 7
        assertStrEq("清明", LunarStatusEngine.solarTerm(2026, 4, 5), "2026-04-05 清明");
        assertStrEq("立秋", LunarStatusEngine.solarTerm(2026, 8, 7), "2026-08-07 立秋");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
    }

    private static void assertStrEq(String expected, String actual, String msg) {
        if ((expected == null && actual != null) || (expected != null && !expected.equals(actual))) {
            throw new AssertionError(msg + " (expected=" + expected + ", actual=" + actual + ")");
        }
    }
}
