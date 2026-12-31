package com.niagara.local;

/**
 * 字母波浪导轨单手人体工学几何计算器 (WaveRailGeometry v3.2.3)：
 * - 纯 JVM 可测逻辑（零 android.* 依赖），确保在各类全面屏高度下：
 *   1. 导轨高度随实际字母数紧凑缩放并夹紧至单手拇指舒适弧区（250dp..380dp 且 ≤ 屏幕 46%）；
 *   2. 贴底锚定在悬浮按钮上方，使顶部 ★ 与 A 落在屏幕 42%..55% 中下部，单手轻松触达；
 *   3. 系统手势排除区严格遵守 Android 200dp 单边上限。
 */
final class WaveRailGeometry {

    static final float MIN_RAIL_HEIGHT_DP = 250f;
    static final float MAX_RAIL_HEIGHT_DP = 380f;
    static final float MAX_SCREEN_HEIGHT_RATIO = 0.46f;
    static final float SLOT_TARGET_DP = 15.5f;
    static final float BOTTOM_MARGIN_EXTRA_DP = 96f;
    static final float MIN_TOP_CLEARANCE_DP = 168f;
    static final float MAX_ANDROID_EXCLUSION_DP = 196f;

    private WaveRailGeometry() {}

    static int computeBottomMarginPx(int navBottomPx, float dp) {
        return Math.max(0, navBottomPx) + Math.round(BOTTOM_MARGIN_EXTRA_DP * dp);
    }

    static int computeRailHeightPx(int screenH, int topInsetPx, int navBottomPx, int symbolCount, float dp) {
        float safeDp = Math.max(1f, dp);
        int count = Math.max(1, symbolCount);
        int minTop = Math.max(0, topInsetPx) + Math.round(MIN_TOP_CLEARANCE_DP * safeDp);
        int bottomMargin = computeBottomMarginPx(navBottomPx, safeDp);
        int availH = Math.max(Math.round(180f * safeDp), screenH - minTop - bottomMargin);

        int desiredByCount = Math.round(count * SLOT_TARGET_DP * safeDp);
        int minH = Math.round(MIN_RAIL_HEIGHT_DP * safeDp);
        int maxH = Math.min(Math.round(MAX_RAIL_HEIGHT_DP * safeDp),
                Math.round(screenH * MAX_SCREEN_HEIGHT_RATIO));
        int clamped = Math.max(minH, Math.min(maxH, desiredByCount));
        return Math.min(availH, Math.max(Math.round(180f * safeDp), clamped));
    }

    static int computeTopMarginPx(int screenH, int topInsetPx, int navBottomPx, int railHeightPx, float dp) {
        float safeDp = Math.max(1f, dp);
        int minTop = Math.max(0, topInsetPx) + Math.round(MIN_TOP_CLEARANCE_DP * safeDp);
        int bottomMargin = computeBottomMarginPx(navBottomPx, safeDp);
        int anchoredTop = screenH - bottomMargin - railHeightPx;
        return Math.max(minTop, anchoredTop);
    }

    /**
     * 计算局部坐标系内的系统手势排除区间 [topY, bottomY]，高度严格 ≤ 196dp（Android 单边 200dp 上限）。
     */
    static int[] computeExclusionRangePx(int railHeightPx, float touchLocalY, boolean isTracking, float dp) {
        float safeDp = Math.max(1f, dp);
        if (railHeightPx <= 0) return new int[]{0, 0};
        float desiredSpanDp = isTracking ? 180f : 184f;
        int span = Math.min(railHeightPx, Math.round(Math.min(MAX_ANDROID_EXCLUSION_DP, desiredSpanDp) * safeDp));
        int maxTop = Math.max(0, railHeightPx - span);
        int topY;
        if (isTracking && touchLocalY >= 0f) {
            topY = Math.round(touchLocalY - span * 0.5f);
        } else {
            // 静止态覆盖导轨中下部拇指最常落脚区间（约 38% 处向下延伸至近底部）
            topY = Math.round(railHeightPx * 0.38f);
        }
        topY = Math.max(0, Math.min(maxTop, topY));
        return new int[]{topY, Math.min(railHeightPx, topY + span)};
    }
}
