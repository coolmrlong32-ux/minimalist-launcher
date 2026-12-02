package com.niagara.local;

public final class PinyinEngineTest {

    public static void run() {
        testPhrasePolyphones();
        testT9EnglishAndChinese();
        testGroupLettersAndExtendedCjk();
        System.out.println("[PASS] PinyinEngineTest");
    }

    private static void testPhrasePolyphones() {
        String[] zs = PinyinEngine.buildSearchKeys("招商银行");
        assertStrEq("zhaoshangyinhang", zs[0], "招商银行 fullPy");
        assertStrEq("zsyh", zs[1], "招商银行 iniPy");

        String[] wy = PinyinEngine.buildSearchKeys("网易云音乐");
        assertStrEq("wangyiyunyinyue", wy[0], "网易云音乐 fullPy");
        assertStrEq("wyyyy", wy[1], "网易云音乐 iniPy");

        String[] cq = PinyinEngine.buildSearchKeys("重庆银行");
        assertStrEq("chongqingyinhang", cq[0], "重庆银行 fullPy");
        assertStrEq("cqyh", cq[1], "重庆银行 iniPy");

        String[] dd = PinyinEngine.buildSearchKeys("滴滴出行");
        assertStrEq("didichuxing", dd[0], "滴滴出行 fullPy");
        assertStrEq("ddcx", dd[1], "滴滴出行 iniPy");

        String[] ddz = PinyinEngine.buildSearchKeys("欢乐斗地主");
        assertStrEq("huanledoudizhu", ddz[0], "欢乐斗地主 fullPy");
        assertStrEq("hlddz", ddz[1], "欢乐斗地主 iniPy");
    }

    private static void testT9EnglishAndChinese() {
        String[] chrome = PinyinEngine.buildSearchKeys("Chrome");
        assertStrEq("chrome", chrome[0], "Chrome fullPy");
        assertStrEq("c", chrome[1], "Chrome iniPy");
        assertTrue(chrome[3].startsWith("247"), "Chrome T9 full starts with 247 (c=2,h=4,r=7)");

        String[] wx = PinyinEngine.buildSearchKeys("微信");
        assertStrEq("wx", wx[1], "微信 iniPy");
        assertStrEq("99", wx[2], "微信 t9Ini (w=9,x=9)");
    }

    private static void testGroupLettersAndExtendedCjk() {
        assertEq('Z', PinyinEngine.groupLetter("招商银行"), "招商银行 group Z");
        assertEq('C', PinyinEngine.groupLetter("Chrome"), "Chrome group C");
        assertEq('#', PinyinEngine.groupLetter("12306"), "12306 group #");
        // CJK upper range boundary check (0x9FA6..0x9FFF should not throw)
        String[] ext = PinyinEngine.buildSearchKeys("\u9FA6测试");
        assertTrue(ext.length == 4, "4 keys returned for extended CJK");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Expected true: " + msg);
    }

    private static void assertEq(char expected, char actual, String msg) {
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
