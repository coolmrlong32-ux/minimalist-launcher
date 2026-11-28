package com.niagara.local;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Pure-JVM tests for HomeSlotStore slot migration, interleaving, move/add/remove, and shortcut token parsing.
 */
public final class HomeSlotStoreTest {

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError("ASSERTION FAILED: " + msg);
    }

    private static void assertEquals(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("ASSERTION FAILED (" + msg + "): expected=" + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        // 1. Legacy migration (interleaved conversion without loss or duplication)
        List<String> favs = Arrays.asList("com.tencent.mm/.ui.LauncherUI#0", "com.eg.android.AlipayGphone/.AlipayLogin#0",
                "com.tencent.mm/.ui.LauncherUI#0");
        List<String> fids = Arrays.asList("f_100_1", "f_100_2");
        List<String> slots = HomeSlotStore.migrateLegacy(favs, fids);
        assertEquals(4, slots.size(), "migrateLegacy deduplicates favs and preserves folders");
        assertEquals("app:com.tencent.mm/.ui.LauncherUI#0", slots.get(0), "slot 0");
        assertEquals("app:com.eg.android.AlipayGphone/.AlipayLogin#0", slots.get(1), "slot 1");
        assertEquals("folder:f_100_1", slots.get(2), "slot 2");
        assertEquals("folder:f_100_2", slots.get(3), "slot 3");

        // 2. Interleaving move & add/remove shortcut slot
        String scTok = HomeSlotStore.makeShortcutSlot("com.eg.android.AlipayGphone", "scan_qr", 0L);
        assertTrue(HomeSlotStore.isShortcutSlot(scTok), "isShortcutSlot");
        assertTrue(HomeSlotStore.addSlotIfAbsent(slots, scTok), "add shortcut slot");
        assertTrue(!HomeSlotStore.addSlotIfAbsent(slots, scTok), "reject duplicate shortcut slot");
        assertTrue(HomeSlotStore.moveSlot(slots, 4, 1), "move shortcut between apps");
        assertEquals(scTok, slots.get(1), "shortcut interleaved at index 1");

        // Move folder between apps
        assertTrue(HomeSlotStore.moveSlot(slots, 3, 0), "move folder to top");
        assertEquals("folder:f_100_1", slots.get(0), "folder interleaved at top");

        // 3. Mirror extraction to K_FAVS keeps only app keys in order
        List<String> mirroredFavs = HomeSlotStore.extractAppIdsForLegacyFavs(slots);
        assertEquals(Arrays.asList("com.tencent.mm/.ui.LauncherUI#0", "com.eg.android.AlipayGphone/.AlipayLogin#0"),
                mirroredFavs, "mirrored legacy favs exclude folders/shortcuts");

        // 4. Shortcut token parsing (including pipe edge cases inside shortcut ID)
        String pipedTok = HomeSlotStore.makeShortcutSlot("com.pkg.demo", "act|sub|2", 10L);
        String[] parsed = HomeSlotStore.parseShortcutToken(pipedTok);
        assertTrue(parsed != null, "parsed non-null");
        assertEquals("com.pkg.demo", parsed[0], "parsed pkg");
        assertEquals("act|sub|2", parsed[1], "parsed id with pipes");
        assertEquals("10", parsed[2], "parsed serial");
        assertTrue(HomeSlotStore.parseShortcutToken("app:com.foo") == null, "non-shortcut returns null");
        assertTrue(HomeSlotStore.parseShortcutToken("sc:broken") == null, "malformed shortcut returns null");

        // 5. Remove slot & bounds checks
        assertTrue(!HomeSlotStore.moveSlot(slots, -1, 0), "negative source rejected");
        assertTrue(!HomeSlotStore.moveSlot(slots, 0, 99), "oob dest rejected");
        assertTrue(HomeSlotStore.removeSlot(slots, scTok), "remove shortcut");
        assertTrue(!HomeSlotStore.removeSlot(slots, scTok), "double remove returns false");

        // Empty legacy check
        assertEquals(Collections.emptyList(), HomeSlotStore.migrateLegacy(null, null), "empty migrate");

        System.out.println("HomeSlotStoreTest: ALL PASSED");
    }
}
