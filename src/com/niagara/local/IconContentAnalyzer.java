package com.niagara.local;

/**
 * 纯 JVM 图标有效内容与边缘主色分析器 (IconContentAnalyzer v3.2.4)：
 * - 零 android.* 依赖，可完整覆盖纯 JVM 单元测试；
 * - 通过扫描采样像素的紧凑不透明边界框与填充率，精准区分：
 *   1. 满幅图标（微信、支付宝、云闪付、银行、ColorOS 预裁切圆角图标等）：零白框、零缩水，按有效内容满幅出血裁切，
 *      并以采样自图标自身四边中段的同色无缝补角；
 *   2. 透明底异形轮廓图标（无底板剪影 Logo）：居中置于带微弱主色倾向的柔和底板上并保留适度呼吸边距。
 */
final class IconContentAnalyzer {

    static final class Metrics {
        final boolean hasContent;
        final int minX;
        final int minY;
        final int maxX;
        final int maxY;
        final float fillRatio;
        final float aspectRatio;
        final boolean isFullBleed;
        final int edgeColor;
        final int dominantColor;

        Metrics(boolean hasContent, int minX, int minY, int maxX, int maxY,
                float fillRatio, float aspectRatio, boolean isFullBleed,
                int edgeColor, int dominantColor) {
            this.hasContent = hasContent;
            this.minX = minX;
            this.minY = minY;
            this.maxX = maxX;
            this.maxY = maxY;
            this.fillRatio = fillRatio;
            this.aspectRatio = aspectRatio;
            this.isFullBleed = isFullBleed;
            this.edgeColor = edgeColor;
            this.dominantColor = dominantColor;
        }
    }

    private static final int ALPHA_CONTENT_THRESHOLD = 48;
    private static final int ALPHA_EDGE_THRESHOLD = 200;

    private IconContentAnalyzer() {}

    static Metrics analyze(int[] pixels, int w, int h, int fallbackColor) {
        if (pixels == null || w <= 0 || h <= 0 || pixels.length < w * h) {
            return new Metrics(false, 0, 0, Math.max(0, w - 1), Math.max(0, h - 1),
                    0f, 1f, false, fallbackColor, fallbackColor);
        }

        int minX = w, minY = h, maxX = -1, maxY = -1;
        int opaqueCount = 0;

        for (int y = 0; y < h; y++) {
            int rowOff = y * w;
            for (int x = 0; x < w; x++) {
                int a = (pixels[rowOff + x] >>> 24) & 0xFF;
                if (a >= ALPHA_CONTENT_THRESHOLD) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                    opaqueCount++;
                }
            }
        }

        if (maxX < minX || maxY < minY || opaqueCount == 0) {
            return new Metrics(false, 0, 0, w - 1, h - 1,
                    0f, 1f, false, fallbackColor, fallbackColor);
        }

        int bw = maxX - minX + 1;
        int bh = maxY - minY + 1;
        float fillRatio = opaqueCount / (float) (bw * bh);
        float aspectRatio = Math.min(bw, bh) / (float) Math.max(bw, bh);
        boolean isFullBleed = (fillRatio >= 0.68f && aspectRatio >= 0.80f);

        // 采样四边中段（避开 20% 弯角区），精准提取满幅图标自带底色用于无缝补角
        int band = Math.max(1, Math.min(bw, bh) / 10);
        int cornerSkipX = Math.round(bw * 0.20f);
        int cornerSkipY = Math.round(bh * 0.20f);
        long eR = 0, eG = 0, eB = 0;
        int eCnt = 0;

        // 上边 & 下边中段
        for (int x = minX + cornerSkipX; x <= maxX - cornerSkipX; x++) {
            for (int d = 0; d < band; d++) {
                int ty = minY + d;
                int by = maxY - d;
                if (ty <= maxY) {
                    int px = pixels[ty * w + x];
                    if (((px >>> 24) & 0xFF) >= ALPHA_EDGE_THRESHOLD) {
                        eR += (px >> 16) & 0xFF;
                        eG += (px >> 8) & 0xFF;
                        eB += px & 0xFF;
                        eCnt++;
                    }
                }
                if (by >= minY && by != ty) {
                    int px = pixels[by * w + x];
                    if (((px >>> 24) & 0xFF) >= ALPHA_EDGE_THRESHOLD) {
                        eR += (px >> 16) & 0xFF;
                        eG += (px >> 8) & 0xFF;
                        eB += px & 0xFF;
                        eCnt++;
                    }
                }
            }
        }
        // 左边 & 右边中段
        for (int y = minY + cornerSkipY; y <= maxY - cornerSkipY; y++) {
            for (int d = 0; d < band; d++) {
                int lx = minX + d;
                int rx = maxX - d;
                if (lx <= maxX) {
                    int px = pixels[y * w + lx];
                    if (((px >>> 24) & 0xFF) >= ALPHA_EDGE_THRESHOLD) {
                        eR += (px >> 16) & 0xFF;
                        eG += (px >> 8) & 0xFF;
                        eB += px & 0xFF;
                        eCnt++;
                    }
                }
                if (rx >= minX && rx != lx) {
                    int px = pixels[y * w + rx];
                    if (((px >>> 24) & 0xFF) >= ALPHA_EDGE_THRESHOLD) {
                        eR += (px >> 16) & 0xFF;
                        eG += (px >> 8) & 0xFF;
                        eB += px & 0xFF;
                        eCnt++;
                    }
                }
            }
        }

        int edgeColor = (eCnt > 0)
                ? (0xFF000000 | ((int) (eR / eCnt) << 16) | ((int) (eG / eCnt) << 8) | (int) (eB / eCnt))
                : fallbackColor;

        // 采样图标主体鲜艳主色（用于异形底板微调与 Niagara Dots）
        long vR = 0, vG = 0, vB = 0;
        int vWeight = 0;
        for (int y = minY; y <= maxY; y++) {
            int rowOff = y * w;
            for (int x = minX; x <= maxX; x++) {
                int px = pixels[rowOff + x];
                if (((px >>> 24) & 0xFF) < 180) continue;
                int r = (px >> 16) & 0xFF;
                int g = (px >> 8) & 0xFF;
                int b = px & 0xFF;
                int maxC = Math.max(r, Math.max(g, b));
                int minC = Math.min(r, Math.min(g, b));
                int chroma = maxC - minC;
                if (chroma >= 28 && maxC >= 45) {
                    int wt = 1 + (chroma / 32);
                    vR += (long) r * wt;
                    vG += (long) g * wt;
                    vB += (long) b * wt;
                    vWeight += wt;
                }
            }
        }

        int dominantColor = (vWeight > 0)
                ? (0xFF000000 | ((int) (vR / vWeight) << 16) | ((int) (vG / vWeight) << 8) | (int) (vB / vWeight))
                : edgeColor;

        return new Metrics(true, minX, minY, maxX, maxY,
                fillRatio, aspectRatio, isFullBleed, edgeColor, dominantColor);
    }

    /**
     * 计算源图标在目标画布 [0, size] 上应使用的绘制矩形 [left, top, right, bottom]：
     * - 满幅图标按紧凑内容框严丝合缝铺满目标遮罩（并施加微幅出血缩放裁净旧圆角，绝不套白框缩水）；
     * - 透明底异形图标按 76% 均衡比例视觉居中。
     */
    static float[] computeTargetDrawRect(Metrics m, int sampleW, int sampleH,
                                         float targetPad, float targetInner, boolean circularMask) {
        float size = targetInner + targetPad * 2f;
        if (m == null || !m.hasContent || sampleW <= 0 || sampleH <= 0) {
            return new float[]{targetPad, targetPad, targetPad + targetInner, targetPad + targetInner};
        }

        float normMinX = m.minX / (float) sampleW;
        float normMinY = m.minY / (float) sampleH;
        float normW = (m.maxX - m.minX + 1) / (float) sampleW;
        float normH = (m.maxY - m.minY + 1) / (float) sampleH;
        float normCx = normMinX + normW * 0.5f;
        float normCy = normMinY + normH * 0.5f;

        float scale;
        if (m.isFullBleed) {
            float minSpan = Math.max(0.55f, Math.min(normW, normH));
            float bleed = circularMask ? 1.05f : 1.025f;
            float rawScale = (targetInner * bleed) / (minSpan * size);
            scale = Math.max(0.96f, Math.min(1.22f, rawScale));
        } else {
            float maxSpan = Math.max(0.25f, Math.max(normW, normH));
            float rawScale = (targetInner * 0.76f) / (maxSpan * size);
            scale = Math.max(0.65f, Math.min(1.15f, rawScale));
        }

        float drawW = size * scale;
        float drawH = size * scale;
        float targetCenter = targetPad + targetInner * 0.5f;
        float left = targetCenter - normCx * drawW;
        float top = targetCenter - normCy * drawH;
        return new float[]{left, top, left + drawW, top + drawH};
    }
}
