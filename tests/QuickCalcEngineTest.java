package com.niagara.local;

public final class QuickCalcEngineTest {

    public static void run() {
        testArithmeticAndPercent();
        testUnitConversions();
        testDimensionLiteralRejection();
        System.out.println("[PASS] QuickCalcEngineTest");
    }

    private static void testArithmeticAndPercent() {
        assertStrEq("14", QuickCalcEngine.evaluateOrConvert("2+3*4"), "operator precedence");
        assertStrEq("0.5", QuickCalcEngine.evaluateOrConvert("50%"), "standalone percent");
        assertStrEq("30", QuickCalcEngine.evaluateOrConvert("200*15%"), "multiply by percent");
        assertStrEq("120", QuickCalcEngine.evaluateOrConvert("100+20%"), "add percent");
        assertStrEq("170", QuickCalcEngine.evaluateOrConvert("200-15%"), "subtract percent");
        assertStrEq("5", QuickCalcEngine.evaluateOrConvert("10/2"), "division");
    }

    private static void testUnitConversions() {
        String g = QuickCalcEngine.evaluateOrConvert("500g");
        assertTrue(g != null && g.contains("1 斤"), "500g -> 1 斤, got " + g);

        String mm = QuickCalcEngine.evaluateOrConvert("25mm");
        assertTrue(mm != null && mm.contains("2.5 厘米 (cm)"), "25mm -> 2.5 厘米 (cm), got " + mm);

        String ml = QuickCalcEngine.evaluateOrConvert("500ml");
        assertTrue(ml != null && ml.contains("0.5 升 (L)"), "500ml -> 0.5 升 (L), got " + ml);

        String l = QuickCalcEngine.evaluateOrConvert("2l");
        assertTrue(l != null && l.contains("2000 毫升 (mL)"), "2l -> 2000 毫升 (mL), got " + l);

        String gb = QuickCalcEngine.evaluateOrConvert("2gb");
        assertTrue(gb != null && gb.contains("2048 MB"), "2gb -> 2048 MB, got " + gb);

        String mb = QuickCalcEngine.evaluateOrConvert("1024mb");
        assertTrue(mb != null && mb.contains("1 GB"), "1024mb -> 1 GB, got " + mb);

        String oz = QuickCalcEngine.evaluateOrConvert("10oz");
        assertTrue(oz != null && oz.contains("克 (g)"), "10oz -> 克 (g), got " + oz);
    }

    private static void testDimensionLiteralRejection() {
        assertTrue(QuickCalcEngine.evaluateOrConvert("1x1") == null, "1x1 dimension literal rejected");
        assertTrue(QuickCalcEngine.evaluateOrConvert("16x9") == null, "16x9 aspect ratio rejected");
        assertTrue(QuickCalcEngine.evaluateOrConvert("4X3") == null, "4X3 aspect ratio rejected");
        // Real multiplication with '×' or '*' still evaluates
        assertStrEq("144", QuickCalcEngine.evaluateOrConvert("16*9"), "16*9 still evaluates");
        assertStrEq("144", QuickCalcEngine.evaluateOrConvert("16×9"), "16×9 still evaluates");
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
