package com.niagara.local;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public final class AppSearchEngineTest {

    public static void run() {
        testMatchRanksAndT9English();
        testFrequencyAndRecencyTieBreaking();
        testComboShortcutMatching();
        testHighlightRanges();
        System.out.println("[PASS] AppSearchEngineTest");
    }

    private static void testMatchRanksAndT9English() {
        String[] chrome = PinyinEngine.buildSearchKeys("Chrome");
        assertEq(0, AppSearchEngine.matchRank("Chrome", chrome[1], chrome[0], chrome[2], chrome[3], "com.android.chrome", "chr"), "label prefix");
        assertEq(2, AppSearchEngine.matchRank("Chrome", chrome[1], chrome[0], chrome[2], chrome[3], "com.android.chrome", "247"), "T9 English prefix 247->Chrome");

        String[] wx = PinyinEngine.buildSearchKeys("微信");
        assertEq(1, AppSearchEngine.matchRank("微信", wx[1], wx[0], wx[2], wx[3], "com.tencent.mm", "wx"), "pinyin initial prefix");
        assertEq(2, AppSearchEngine.matchRank("微信", wx[1], wx[0], wx[2], wx[3], "com.tencent.mm", "99"), "T9 Chinese initial");
        assertEq(7, AppSearchEngine.matchRank("微信", wx[1], wx[0], wx[2], wx[3], "com.tencent.mm", "tencent"), "pkg fallback");
        assertEq(-1, AppSearchEngine.matchRank("微信", wx[1], wx[0], wx[2], wx[3], "com.tencent.mm", "spotify"), "no match");
    }

    private static void testFrequencyAndRecencyTieBreaking() {
        Map<String, Integer> recentIdx = AppSearchEngine.indexRecentOrder(Arrays.asList("k_recent", "k_other"));
        AppSearchEngine.Candidate lowFreq = new AppSearchEngine.Candidate(
                "k_other", "网易邮箱", "wyyx", "wangyiyouxiang", "9999", "926494", "pkg1", 1, 2, recentIdx.get("k_other"));
        AppSearchEngine.Candidate highFreq = new AppSearchEngine.Candidate(
                "k_hot", "网易云音乐", "wyyyy", "wangyiyunyinyue", "99999", "926494", "pkg2", 1, 35, Integer.MAX_VALUE);
        AppSearchEngine.Candidate recentTie = new AppSearchEngine.Candidate(
                "k_recent", "网易新闻", "wyxw", "wangyixinwen", "9999", "926494", "pkg3", 1, 2, recentIdx.get("k_recent"));

        List<AppSearchEngine.Candidate> ranked = AppSearchEngine.rankCandidates(Arrays.asList(lowFreq, recentTie, highFreq));
        assertStrEq("k_hot", ranked.get(0).idKey, "highest launchCount wins same rank");
        assertStrEq("k_recent", ranked.get(1).idKey, "more recent wins equal launchCount");
        assertStrEq("k_other", ranked.get(2).idKey, "older recent last");
    }

    private static void testComboShortcutMatching() {
        String[] owner = PinyinEngine.buildSearchKeys("微信");
        String[] sc = PinyinEngine.buildSearchKeys("扫一扫");
        assertTrue(AppSearchEngine.matchesShortcut("微信", owner[1], owner[0], "扫一扫", sc[1], sc[0], "扫一扫", "扫一扫"), "direct sc label");
        assertTrue(AppSearchEngine.matchesShortcut("微信", owner[1], owner[0], "扫一扫", sc[1], sc[0], "微信 扫一扫", "微信扫一扫"), "space combo Chinese");
        assertTrue(AppSearchEngine.matchesShortcut("微信", owner[1], owner[0], "扫一扫", sc[1], sc[0], "wx sys", "wxsys"), "space combo pinyin");
        assertTrue(AppSearchEngine.matchesShortcut("微信", owner[1], owner[0], "扫一扫", sc[1], sc[0], "wxsys", "wxsys"), "joined combo pinyin");
        assertTrue(!AppSearchEngine.matchesShortcut("微信", owner[1], owner[0], "扫一扫", sc[1], sc[0], "zfb fkm", "zfbfkm"), "unrelated combo rejected");
    }

    private static void testHighlightRanges() {
        List<int[]> r1 = AppSearchEngine.findHighlightRanges("招商银行", "zsyh");
        assertEq(4, r1.size(), "4 chars highlighted for zsyh");
        assertEq(0, r1.get(0)[0], "char 0 start");
        assertEq(3, r1.get(3)[0], "char 3 start");

        List<int[]> r2 = AppSearchEngine.findHighlightRanges("Chrome", "rom");
        assertEq(1, r2.size(), "1 contiguous range for substring");
        assertEq(2, r2.get(0)[0], "rom start");
        assertEq(5, r2.get(0)[1], "rom end");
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
