package com.niagara.local;

public final class AuroraThemeTest {

    public static void run() {
        testBrightnessAndBlending();
        testPaletteOrbCheckContrast();
        testSolarSceneBrightnessAndLowerDark();
        testIconShaperSignatureStability();
        System.out.println("[PASS] AuroraThemeTest");
    }

    private static void testSolarSceneBrightnessAndLowerDark() {
        // 图 5 同款山岚叠翠等 0..3 预设在日落暮色下天空深沉，必须判为暗景（启用浅色时钟与文字）
        for (int p = 0; p <= 3; p++) {
            assertTrue(!AuroraTheme.isPresetSceneBright(p, WeatherSyncEngine.SOLAR_SUNSET),
                    "sunset preset " + p + " must use dark-scene light typography");
            assertTrue(AuroraTheme.isLowerSceneDark(p, WeatherSyncEngine.SOLAR_SUNSET),
                    "sunset preset " + p + " has dark lower backdrop");
        }
        // 宣纸墨韵(4)与纯色柔光(5)在日落仍为暖亮纸面
        assertTrue(AuroraTheme.isPresetSceneBright(4, WeatherSyncEngine.SOLAR_SUNSET), "paper sunset stays bright");
        assertTrue(AuroraTheme.isPresetSceneBright(5, WeatherSyncEngine.SOLAR_SUNSET), "solid sunset stays bright");

        // 山岚叠翠(0)在白昼顶部为浅薄荷天空（亮景），但下半屏为深绿山峦（lowerDark=true）
        assertTrue(AuroraTheme.isPresetSceneBright(0, WeatherSyncEngine.SOLAR_DAY), "mountain daylight sky is bright");
        assertTrue(AuroraTheme.isLowerSceneDark(0, WeatherSyncEngine.SOLAR_DAY), "mountain daylight lower ridges are dark");

        // 夜间恒为暗景
        for (int p = 0; p < 6; p++) {
            assertTrue(!AuroraTheme.isPresetSceneBright(p, WeatherSyncEngine.SOLAR_NIGHT),
                    "night preset " + p + " must be dark");
        }
    }

    private static void testBrightnessAndBlending() {
        assertTrue(AuroraTheme.isColorBright(0xFFFFFFFF), "white is bright");
        assertTrue(!AuroraTheme.isColorBright(0xFF0A0D18), "midnight navy is dark");
        assertEq(0xFF808080, AuroraTheme.blendColors(0xFF000000, 0xFFFFFFFF, 0.5f), "50% blend");
        assertEq(0x80123456, AuroraTheme.withAlpha(0xFF123456, 0x80), "withAlpha preserves RGB");
    }

    private static void testPaletteOrbCheckContrast() {
        // In dark mode, presets 0..5 use dark nightOrbs[0] so checkmark MUST be bright white (not dark navy)
        for (int i = 0; i < 6; i++) {
            int darkCheck = AuroraTheme.paletteOrbCheckColor(i, false);
            assertEq(0xFFFFFFFF, darkCheck, "dark mode orb checkmark must be white for preset " + i);
            int lightCheck = AuroraTheme.paletteOrbCheckColor(i, true);
            assertTrue(lightCheck == 0xFF141824 || lightCheck == 0xFFFFFFFF, "valid checkmark color in light mode");
        }
    }

    private static void testIconShaperSignatureStability() {
        int s1 = IconShaper.computeModeSignature(0, "", "", true, 0xFF2563EB);
        int s2 = IconShaper.computeModeSignature(0, "", "", true, 0xFF2563EB);
        int s3 = IconShaper.computeModeSignature(1, "", "", true, 0xFF2563EB);
        int s4 = IconShaper.computeModeSignature(0, "com.pack.icons", "", true, 0xFF2563EB);
        int s5 = IconShaper.computeModeSignature(0, "", "", false, 0xFF2563EB);
        assertEq(s1, s2, "identical args yield identical signature");
        assertTrue(s1 != s3, "different shape yields different signature");
        assertTrue(s1 != s4, "different icon pack yields different signature");
        assertTrue(s1 != s5, "different light/dark mode yields different signature");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
    }

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + " (expected=" + Integer.toHexString(expected) + ", actual=" + Integer.toHexString(actual) + ")");
        }
    }
}
