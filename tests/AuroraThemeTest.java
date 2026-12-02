package com.niagara.local;

public final class AuroraThemeTest {

    public static void run() {
        testBrightnessAndBlending();
        testPaletteOrbCheckContrast();
        testIconShaperSignatureStability();
        System.out.println("[PASS] AuroraThemeTest");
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
