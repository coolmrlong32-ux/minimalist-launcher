package com.niagara.local;

public final class IconContentAnalyzerTest {

    public static void run() {
        testSolidFullBleedTile();
        testColorOsPreRoundedWeChatIcon();
        testTransparentFreeformLogo();
        System.out.println("[PASS] IconContentAnalyzerTest");
    }

    private static void testSolidFullBleedTile() {
        int s = 32;
        int alipayBlue = 0xFF1677FF;
        int[] px = new int[s * s];
        for (int i = 0; i < px.length; i++) px[i] = alipayBlue;

        IconContentAnalyzer.Metrics m = IconContentAnalyzer.analyze(px, s, s, 0xFFFFFFFF);
        assertTrue(m.hasContent, "solid tile has content");
        assertTrue(m.isFullBleed, "solid tile must be detected as full-bleed");
        assertEq(alipayBlue, m.edgeColor, "edgeColor matches tile background");

        float[] squircleDst = IconContentAnalyzer.computeTargetDrawRect(m, s, s, 1.8f, 176.4f, false);
        assertTrue((squircleDst[2] - squircleDst[0]) >= 176f, "full-bleed tile must fill target without shrinking");
        assertTrue(squircleDst[0] <= 2f, "full-bleed tile starts near edge");
    }

    private static void testColorOsPreRoundedWeChatIcon() {
        int s = 32;
        int wechatGreen = 0xFF07C160;
        int[] px = new int[s * s];
        // 模拟 ColorOS 预裁切圆角图标：四周留 2px 透明安全边，内部为带圆角的微信绿方块
        int pad = 2;
        int r = 6;
        int x0 = pad, y0 = pad, x1 = s - 1 - pad, y1 = s - 1 - pad;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                boolean inCorner = false;
                int cx = 0, cy = 0;
                if (x < x0 + r && y < y0 + r) { inCorner = true; cx = x0 + r; cy = y0 + r; }
                else if (x > x1 - r && y < y0 + r) { inCorner = true; cx = x1 - r; cy = y0 + r; }
                else if (x < x0 + r && y > y1 - r) { inCorner = true; cx = x0 + r; cy = y1 - r; }
                else if (x > x1 - r && y > y1 - r) { inCorner = true; cx = x1 - r; cy = y1 - r; }
                if (inCorner) {
                    int dx = x - cx, dy = y - cy;
                    if (dx * dx + dy * dy > r * r) continue;
                }
                px[y * s + x] = wechatGreen;
            }
        }

        IconContentAnalyzer.Metrics m = IconContentAnalyzer.analyze(px, s, s, 0xFFFFFFFF);
        assertTrue(m.hasContent, "pre-rounded icon has content");
        assertTrue(m.isFullBleed, "ColorOS pre-rounded WeChat icon must be detected as full-bleed");
        assertEq(wechatGreen, m.edgeColor, "edgeColor extracts pure WeChat green for seamless corner bleed");
        assertEq(pad, m.minX, "tight minX detects 2px transparent margin");
        assertEq(s - 1 - pad, m.maxX, "tight maxX detects 2px transparent margin");

        float[] circleDst = IconContentAnalyzer.computeTargetDrawRect(m, s, s, 1.8f, 176.4f, true);
        float drawW = circleDst[2] - circleDst[0];
        assertTrue(drawW > 180f, "pre-rounded icon with margin zooms slightly to bleed edge-to-edge in circle");
        assertTrue(drawW <= 220f, "zoom stays safely clamped to avoid over-cropping");
    }

    private static void testTransparentFreeformLogo() {
        int s = 32;
        int coral = 0xFFFF5722;
        int[] px = new int[s * s];
        // 透明底细十字轮廓图标（非满幅方块）
        for (int y = 4; y < 28; y++) {
            for (int x = 14; x <= 17; x++) px[y * s + x] = coral;
        }
        for (int y = 14; y <= 17; y++) {
            for (int x = 4; x < 28; x++) px[y * s + x] = coral;
        }

        IconContentAnalyzer.Metrics m = IconContentAnalyzer.analyze(px, s, s, 0xFFFFFFFF);
        assertTrue(m.hasContent, "freeform logo has content");
        assertTrue(!m.isFullBleed, "thin transparent silhouette must NOT be treated as full-bleed");
        assertEq(coral, m.dominantColor, "dominantColor extracts logo hue");

        float[] dst = IconContentAnalyzer.computeTargetDrawRect(m, s, s, 1.8f, 176.4f, false);
        float drawW = dst[2] - dst[0];
        assertTrue(drawW < 185f && drawW > 140f, "silhouette scales cleanly to balanced centered size");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
    }

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) {
            throw new AssertionError(msg + " (expected=" + Integer.toHexString(expected)
                    + ", actual=" + Integer.toHexString(actual) + ")");
        }
    }
}
