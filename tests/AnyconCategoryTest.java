package com.niagara.local;

/**
 * Pure-JVM unit tests for AnyconRenderer semantic category classification.
 */
public final class AnyconCategoryTest {

    private static void assertCat(int expected, String pkg, String label) {
        int actual = AnyconRenderer.resolveCategory(pkg, label);
        if (actual != expected) {
            throw new AssertionError("ASSERTION FAILED (" + pkg + " / " + label + "): expected="
                    + expected + ", actual=" + actual);
        }
    }

    public static void main(String[] args) {
        assertCat(AnyconRenderer.CAT_CHAT, "com.tencent.mm", "微信");
        assertCat(AnyconRenderer.CAT_PHONE, "com.android.dialer", "电话");
        assertCat(AnyconRenderer.CAT_BROWSER, "com.android.chrome", "Chrome");
        assertCat(AnyconRenderer.CAT_CAMERA, "com.android.camera", "相机");
        assertCat(AnyconRenderer.CAT_PHOTOS, "com.google.android.apps.photos", "相册");
        assertCat(AnyconRenderer.CAT_MUSIC, "com.netease.cloudmusic", "网易云音乐");
        assertCat(AnyconRenderer.CAT_VIDEO, "tv.danmaku.bili", "哔哩哔哩");
        assertCat(AnyconRenderer.CAT_MAPS, "com.autonavi.minimap", "高德地图");
        assertCat(AnyconRenderer.CAT_FINANCE, "com.eg.android.AlipayGphone", "支付宝");
        assertCat(AnyconRenderer.CAT_SHOPPING, "com.taobao.taobao", "淘宝");
        assertCat(AnyconRenderer.CAT_MAIL, "com.google.android.gm", "Gmail");
        assertCat(AnyconRenderer.CAT_CALENDAR, "com.android.calendar", "日历");
        assertCat(AnyconRenderer.CAT_CLOCK, "com.android.deskclock", "时钟");
        assertCat(AnyconRenderer.CAT_NOTES, "com.google.android.keep", "Keep 笔记");
        assertCat(AnyconRenderer.CAT_FILES, "com.android.documentsui", "文件管理");
        assertCat(AnyconRenderer.CAT_SETTINGS, "com.android.settings", "设置");
        assertCat(AnyconRenderer.CAT_NEWS, "com.zhihu.android", "知乎");
        assertCat(AnyconRenderer.CAT_GAMES, "com.miHoYo.Yuanshen", "原神");
        assertCat(AnyconRenderer.CAT_SOCIAL, "com.xingin.xhs", "小红书");
        assertCat(AnyconRenderer.CAT_DEFAULT, "com.example.unknown", "Mystery Tool");

        if (AnyconRenderer.CATEGORY_NAMES.length != AnyconRenderer.CAT_SOCIAL + 1) {
            throw new AssertionError("CATEGORY_NAMES count mismatch");
        }
        System.out.println("AnyconCategoryTest: ALL PASSED");
    }
}
