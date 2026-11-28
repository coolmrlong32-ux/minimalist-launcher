package com.niagara.local;

/**
 * Pure-JVM unit tests for QuickCalcEngine arithmetic parsing and unit conversions.
 */
public final class QuickCalcEngineTest {

    private static void assertEquals(String expected, String actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("ASSERTION FAILED (" + msg + "): expected=" + expected + ", actual=" + actual);
        }
    }

    private static void assertStartsWith(String prefix, String actual, String msg) {
        if (actual == null || !actual.startsWith(prefix)) {
            throw new AssertionError("ASSERTION FAILED (" + msg + "): prefix=" + prefix + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. Arithmetic & precedence
        assertEquals("7", QuickCalcEngine.evaluateOrConvert("1+2*3"), "precedence");
        assertEquals("3", QuickCalcEngine.evaluateOrConvert("(10-4)/2"), "parentheses");
        assertEquals("1024", QuickCalcEngine.evaluateOrConvert("2^10"), "exponent");
        assertEquals("1", QuickCalcEngine.evaluateOrConvert("10%3"), "modulo");
        assertEquals("20", QuickCalcEngine.evaluateOrConvert("12×5÷3"), "unicode multiply/divide");
        assertEquals("14", QuickCalcEngine.evaluateOrConvert("（3+4）x2"), "fullwidth parens & x");
        assertEquals("3", QuickCalcEngine.evaluateOrConvert("-5+8"), "unary minus");

        // 2. Unit conversions
        assertStartsWith("62.1371 英里 (mi)", QuickCalcEngine.evaluateOrConvert("100km"), "km conversion");
        assertStartsWith("140 斤", QuickCalcEngine.evaluateOrConvert("70kg"), "kg conversion");
        assertEquals("212 °F (华氏度)", QuickCalcEngine.evaluateOrConvert("100c"), "celsius to fahrenheit");
        assertEquals("0 °C (摄氏度)", QuickCalcEngine.evaluateOrConvert("32f"), "fahrenheit to celsius");
        assertEquals("25.4 厘米 (cm)", QuickCalcEngine.evaluateOrConvert("10in"), "inch to cm");

        // 3. Invalid or plain search strings
        assertEquals(null, QuickCalcEngine.evaluateOrConvert("wechat"), "non-math text");
        assertEquals(null, QuickCalcEngine.evaluateOrConvert("1/0"), "divide by zero returns null");
        assertEquals(null, QuickCalcEngine.evaluateOrConvert("(1+2"), "unclosed paren returns null");
        assertEquals(null, QuickCalcEngine.evaluateOrConvert("1+"), "incomplete expr returns null");

        System.out.println("QuickCalcEngineTest: ALL PASSED");
    }
}
