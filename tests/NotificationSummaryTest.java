package com.niagara.local;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Pure-JVM unit tests for NotificationSummaryManager batching rules, delivery schedule parsing,
 * next-delivery calculation, and privacy content masking.
 */
public final class NotificationSummaryTest {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("ASSERTION FAILED: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("ASSERTION FAILED (" + msg + "): expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        Set<String> wl = new HashSet<>(Arrays.asList("com.tencent.mm", "com.android.mms"));

        // 1. Batching opt-in & exclusion rules
        assertTrue(!NotificationSummaryManager.shouldBatch(false, true, false, null, "com.example.shop", wl),
                "disabled summary never batches");
        assertTrue(!NotificationSummaryManager.shouldBatch(true, false, false, null, "com.example.shop", wl),
                "non-clearable never batches");
        assertTrue(!NotificationSummaryManager.shouldBatch(true, true, true, null, "com.example.shop", wl),
                "ongoing never batches");
        assertTrue(!NotificationSummaryManager.shouldBatch(true, true, false, null, "com.tencent.mm", wl),
                "whitelisted app never batches");
        assertTrue(!NotificationSummaryManager.shouldBatch(true, true, false, "call", "com.example.phone", wl),
                "call category never batches");
        assertTrue(!NotificationSummaryManager.shouldBatch(true, true, false, "alarm", "com.example.clock", wl),
                "alarm category never batches");
        assertTrue(!NotificationSummaryManager.shouldBatch(true, true, false, "transport", "com.example.music", wl),
                "transport category never batches");
        assertTrue(!NotificationSummaryManager.shouldBatch(true, true, false, "msg", "com.example.chat", wl),
                "msg category never batches");
        assertTrue(NotificationSummaryManager.shouldBatch(true, true, false, "promo", "com.example.shop", wl),
                "promo clearable notification batches cleanly");
        assertTrue(NotificationSummaryManager.shouldBatch(true, true, false, null, "com.example.news", wl),
                "uncategorized clearable notification batches cleanly");

        // 2. Delivery schedule parsing & wrap-around
        int[] hrs = NotificationSummaryManager.parseDeliveryHours("19, 9, 13, 99, -2, 13");
        assertTrue(Arrays.equals(new int[]{9, 13, 19}, hrs), "parseDeliveryHours sorts, deduplicates, filters invalid");
        int[] defHrs = NotificationSummaryManager.parseDeliveryHours("bad");
        assertTrue(Arrays.equals(new int[]{9, 13, 19}, defHrs), "invalid input falls back to {9, 13, 19}");
        assertEquals(9, NotificationSummaryManager.nextDeliveryHour(8, hrs), "8 -> 9");
        assertEquals(13, NotificationSummaryManager.nextDeliveryHour(9, hrs), "9 -> 13");
        assertEquals(19, NotificationSummaryManager.nextDeliveryHour(18, hrs), "18 -> 19");
        assertEquals(9, NotificationSummaryManager.nextDeliveryHour(20, hrs), "20 wraps to next day 9");

        // 3. Privacy masking
        Set<String> priv = Collections.singleton("com.tencent.mm");
        assertEquals("收到 3 条新消息（已隐藏内容）",
                NotificationSummaryManager.maskIfPrivate("com.tencent.mm", priv, "张三", "验证码 8842", 3),
                "private app content masked");
        assertEquals("快递通知：已放驿站 · +1",
                NotificationSummaryManager.maskIfPrivate("com.cainiao.app", priv, "快递通知", "已放驿站", 2),
                "public app content preserved");

        System.out.println("NotificationSummaryTest: ALL PASSED");
    }
}
