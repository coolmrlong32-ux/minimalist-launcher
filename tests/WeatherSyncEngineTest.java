package com.niagara.local;

public final class WeatherSyncEngineTest {

    public static void run() {
        testIsoTimeParsing();
        testAstronomicalSunTimesAndSolarPhase();
        testConditionMappings();
        System.out.println("[PASS] WeatherSyncEngineTest");
    }

    private static void testIsoTimeParsing() {
        assertEq(385, WeatherSyncEngine.parseIsoTimeMinutes("2026-06-01T06:25"), "06:25 -> 385");
        assertEq(1140, WeatherSyncEngine.parseIsoTimeMinutes("2026-06-01T19:00"), "19:00 -> 1140");
        assertEq(-1, WeatherSyncEngine.parseIsoTimeMinutes("invalid"), "invalid iso");
        assertEq(-1, WeatherSyncEngine.parseIsoTimeMinutes("2026-06-01T25:99"), "out-of-range iso");
    }

    private static void testAstronomicalSunTimesAndSolarPhase() {
        // Shanghai (~31.2N, 121.5E, UTC+8) summer solstice (DOY 172)
        int[] summer = WeatherSyncEngine.computeAstronomicalSunTimes(172, 31.2, 121.5, 8.0);
        assertTrue(summer[0] >= 270 && summer[0] <= 330, "Shanghai summer sunrise ~04:50, got " + summer[0]);
        assertTrue(summer[1] >= 1110 && summer[1] <= 1170, "Shanghai summer sunset ~19:00, got " + summer[1]);

        int sr = 360; // 06:00
        int ss = 1080; // 18:00
        assertEq(WeatherSyncEngine.SOLAR_NIGHT, WeatherSyncEngine.solarPhaseForMinute(120, sr, ss), "02:00 night");
        assertEq(WeatherSyncEngine.SOLAR_SUNRISE, WeatherSyncEngine.solarPhaseForMinute(360, sr, ss), "06:00 sunrise");
        assertEq(WeatherSyncEngine.SOLAR_DAY, WeatherSyncEngine.solarPhaseForMinute(720, sr, ss), "12:00 day");
        assertEq(WeatherSyncEngine.SOLAR_SUNSET, WeatherSyncEngine.solarPhaseForMinute(1080, sr, ss), "18:00 sunset");
        assertEq(WeatherSyncEngine.SOLAR_NIGHT, WeatherSyncEngine.solarPhaseForMinute(1200, sr, ss), "20:00 night");
    }

    private static void testConditionMappings() {
        assertStrEq("晴", WeatherSyncEngine.wmoCodeToChinese(0), "WMO 0 -> 晴");
        assertStrEq("雷雨", WeatherSyncEngine.wmoCodeToChinese(95), "WMO 95 -> 雷雨");
        assertStrEq("雷雨", WeatherSyncEngine.englishCondToChinese("Thunderstorm"), "english thunder");
        assertStrEq("晴", WeatherSyncEngine.englishCondToChinese("Clear"), "english clear");
        assertStrEq("小雨", WeatherSyncEngine.simplifyCondition("阵雨转小雨"), "simplify rain");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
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
