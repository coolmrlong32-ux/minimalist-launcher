package com.niagara.local;

import java.util.Arrays;

/**
 * Pure JVM unit tests for PinyinEngine polyphones, word boundaries, T9, and fuzzy subsequence matching.
 */
public class PinyinEngineTest {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("Assertion failed: " + msg);
    }

    private static boolean containsToken(String pipeJoined, String target) {
        if (pipeJoined == null || pipeJoined.isEmpty()) return false;
        for (String part : pipeJoined.split("\\|")) {
            if (part.equals(target)) return true;
        }
        return false;
    }

    public static void main(String[] args) {
        // 1. Bank polyphone boundary bug fix: 招商银行 -> zsyh / zhaoshangyinhang
        String[] zsyh = PinyinEngine.buildExpandedSearchKeys("招商银行");
        assertTrue("zsyh".equals(zsyh[1]), "招商银行 primary ini expected zsyh, got: " + zsyh[1]);
        assertTrue("zhaoshangyinhang".equals(zsyh[0]), "招商银行 primary full expected zhaoshangyinhang, got: " + zsyh[0]);

        // 2. Music polyphone & fuzzy: 网易云音乐 (5 chars) -> wyyyy (matches wyyy prefix) & alt wyyyl + subsequence wyyl
        String[] wyyyy = PinyinEngine.buildExpandedSearchKeys("网易云音乐");
        assertTrue("wyyyy".equals(wyyyy[1]), "网易云音乐 primary ini expected wyyyy, got: " + wyyyy[1]);
        assertTrue(wyyyy[1].startsWith("wyyy"), "wyyy should prefix-match 网易云音乐");
        assertTrue("wangyiyunyinyue".equals(wyyyy[0]), "网易云音乐 primary full got: " + wyyyy[0]);
        assertTrue(containsToken(wyyyy[4], "wyyyl"), "网易云音乐 alt ini should contain wyyyl, got: " + wyyyy[4]);
        assertTrue(PinyinEngine.isSubsequenceMatch(wyyyy[0], "wyyy"), "subsequence wyyy should match fullPy");
        assertTrue(PinyinEngine.isSubsequenceMatch(wyyyy[4], "wyyl"), "subsequence wyyl should match alt ini wyyyl");

        // 3. 出行 -> cx (phrase priority) + ch (alt)
        String[] cx = PinyinEngine.buildExpandedSearchKeys("滴滴出行");
        assertTrue("ddcx".equals(cx[1]), "滴滴出行 primary ini expected ddcx, got: " + cx[1]);
        assertTrue(containsToken(cx[4], "ddch"), "滴滴出行 alt ini expected ddch, got: " + cx[4]);

        // 4. 快乐 -> kl (phrase priority) + ky (alt)
        String[] kl = PinyinEngine.buildExpandedSearchKeys("快乐");
        assertTrue("kl".equals(kl[1]), "快乐 primary ini expected kl, got: " + kl[1]);
        assertTrue("kuaile".equals(kl[0]), "快乐 primary full expected kuaile, got: " + kl[0]);

        // 5. 重庆 -> cq / chongqing + 重要 -> zy / zhongyao
        String[] cq = PinyinEngine.buildExpandedSearchKeys("重庆");
        assertTrue("cq".equals(cq[1]) && "chongqing".equals(cq[0]), "重庆 got: " + Arrays.toString(cq));
        String[] zy = PinyinEngine.buildExpandedSearchKeys("重要");
        assertTrue("zy".equals(zy[1]) && "zhongyao".equals(zy[0]), "重要 got: " + Arrays.toString(zy));

        // 6. Standard apps & T9: 微信 -> wx / 99, 支付宝 -> zfb / 932
        String[] wx = PinyinEngine.buildSearchKeys("微信");
        assertTrue("wx".equals(wx[1]) && "99".equals(wx[2]), "微信 got: " + Arrays.toString(wx));
        String[] zfb = PinyinEngine.buildSearchKeys("支付宝");
        assertTrue("zfb".equals(zfb[1]) && "932".equals(zfb[2]), "支付宝 got: " + Arrays.toString(zfb));

        // 7. Mixed English + Chinese: 腾讯Video -> txv
        String[] mixed = PinyinEngine.buildSearchKeys("腾讯Video");
        assertTrue("txv".equals(mixed[1]), "腾讯Video ini expected txv, got: " + mixed[1]);

        // 8. Group letter
        assertTrue(PinyinEngine.groupLetter("招商银行") == 'Z', "招商银行 group should be Z");
        assertTrue(PinyinEngine.groupLetter("重庆") == 'C', "重庆 group should be C");
        assertTrue(PinyinEngine.groupLetter("重要") == 'Z', "重要 group should be Z");

        System.out.println("PinyinEngineTest: ALL PASSED");
    }
}
