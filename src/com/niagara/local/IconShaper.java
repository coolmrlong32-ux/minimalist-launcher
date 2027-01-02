package com.niagara.local;

import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 高清满幅图标塑形与懒加载管线 (IconShaper v3.2.4)：
 * - 渲染基准全面升级至 60dp 高分画布（144~224px）+ 真实屏幕密度拉取，所有造型锐度对齐「原样高清 · Native」；
 * - 引入 IconContentAnalyzer 智能识别满幅图标（微信/支付宝/银行/ColorOS 预裁切图标），彻底消除非 AdaptiveIcon 套白框缩水 26% 顽疾；
 * - AdaptiveIconDrawable 严格遵守 Android AOSP 0.25f (108dp/72dp) 无损满幅比例；
 * - 采用 G2 连续曲率四段贝塞尔超椭圆（复刻 iOS / ColorOS 旗舰图标轮廓），并全面重做液态玻璃、Material You (API 33+ 原生 Monochrome 优先)、
 *   微立体 3D 浮雕阴影与高反差徕卡黑白等 8 套造型。
 */
final class IconShaper {

    private static final int ANALYZE_SIZE = 32;

    private static final class ShapeMaskCache {
        final int maskGroup;
        final int size;
        final float pad;
        final float inner;
        final Path path;
        final Path innerRimPath;
        final Bitmap maskBmp;

        ShapeMaskCache(int maskGroup, int size, float pad, float inner,
                       Path path, Path innerRimPath, Bitmap maskBmp) {
            this.maskGroup = maskGroup;
            this.size = size;
            this.pad = pad;
            this.inner = inner;
            this.path = path;
            this.innerRimPath = innerRimPath;
            this.maskBmp = maskBmp;
        }
    }

    private final Context appContext;
    private final LauncherPrefsStore store;
    private final int maxShapes;
    private final Map<String, Drawable> folderIconCache = new HashMap<>();
    private final Set<String> pendingLazyKeys = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile ShapeMaskCache cachedMask;
    private volatile Drawable placeholderLight;
    private volatile Drawable placeholderDark;

    IconShaper(Context ctx, LauncherPrefsStore store, int maxShapes) {
        this.appContext = ctx.getApplicationContext();
        this.store = store;
        this.maxShapes = maxShapes;
    }

    /** 统一计算图标缓存签名（加载复用校验与塑形写入共用同一算法，杜绝失配）。 */
    static int computeModeSignature(int shape, String activePack, String customSpec, boolean isLight, int accent) {
        int h = shape * 1000003;
        if (activePack != null) h ^= activePack.hashCode();
        if (customSpec != null) h ^= (customSpec.hashCode() * 31);
        if (shape == 4 || shape == 8) h ^= (accent * 17);
        if (isLight) h ^= 0x5A5A5A;
        return h;
    }

    int computeCurrentSignature(String idKey, AuroraTheme theme) {
        int shape = store.getIconShape(maxShapes);
        String activePack = store.getIconPackPkg();
        String customSpec = store.getCustomIconSpec(idKey);
        return computeModeSignature(shape, activePack, customSpec,
                theme != null && theme.isLight, theme != null ? theme.accent : 0);
    }

    Drawable getCachedFolderIcon(String cacheKey) {
        synchronized (folderIconCache) {
            return folderIconCache.get(cacheKey);
        }
    }

    void putCachedFolderIcon(String cacheKey, Drawable d) {
        if (cacheKey == null || d == null) return;
        synchronized (folderIconCache) {
            folderIconCache.put(cacheKey, d);
        }
    }

    void clearFolderIconCache() {
        synchronized (folderIconCache) {
            folderIconCache.clear();
        }
    }

    void releaseMaskCache() {
        ShapeMaskCache old = cachedMask;
        cachedMask = null;
        if (old != null && old.maskBmp != null && !old.maskBmp.isRecycled()) {
            old.maskBmp.recycle();
        }
    }

    private synchronized ShapeMaskCache getOrCreateMask(int shape, int size) {
        int maskGroup = (shape == 3 || shape == 2 || shape == 5) ? shape : 0;
        ShapeMaskCache cur = cachedMask;
        if (cur != null && cur.maskGroup == maskGroup && cur.size == size
                && cur.maskBmp != null && !cur.maskBmp.isRecycled()) {
            return cur;
        }
        float pad = (shape == 5) ? size * 0.040f : size * 0.010f;
        float inner = size - pad * 2f;
        Path path = new Path();
        Path innerRimPath = new Path();
        float rimInset = Math.max(0.8f, size * 0.008f);

        if (shape == 3) {
            float half = size * 0.5f;
            path.addCircle(half, half, inner * 0.5f, Path.Direction.CW);
            innerRimPath.addCircle(half, half, inner * 0.5f - rimInset, Path.Direction.CW);
        } else if (shape == 2) {
            buildContinuousSquirclePath(path, pad, inner, 0.385f, 0.255f);
            buildContinuousSquirclePath(innerRimPath, pad + rimInset, inner - rimInset * 2f, 0.385f, 0.255f);
        } else {
            // 真实 iOS / ColorOS G2 连续曲率超椭圆（平直四边 + 丝滑连续圆角，视觉大小与 Native 1:1 对齐）
            buildContinuousSquirclePath(path, pad, inner, 0.305f, 0.240f);
            buildContinuousSquirclePath(innerRimPath, pad + rimInset, inner - rimInset * 2f, 0.305f, 0.240f);
        }

        Bitmap mask = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8);
        Canvas cv = new Canvas(mask);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        cv.drawPath(path, p);
        ShapeMaskCache next = new ShapeMaskCache(maskGroup, size, pad, inner, path, innerRimPath, mask);
        cachedMask = next;
        return next;
    }

    Drawable getPlaceholder(AuroraTheme theme, float dpUnit) {
        boolean light = theme != null && theme.isLight;
        Drawable d = light ? placeholderLight : placeholderDark;
        if (d == null) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(light ? 0x18141824 : 0x22FFFFFF);
            int sz = Math.max(48, Math.round(40 * dpUnit));
            g.setSize(sz, sz);
            if (light) placeholderLight = g;
            else placeholderDark = g;
            d = g;
        }
        return d;
    }

    /**
     * 获取或塑形应用图标：
     * - 缓存命中 O(1) 返回；
     * - 若 rawIcon 已在后台被回收，返回轻量占位并通过 lazyLauncher 异步解码塑形，零 UI 线程阻塞。
     */
    Drawable getOrShapeIcon(final MainActivity.AppEntry app,
                            final AuroraTheme theme,
                            final float dpUnit,
                            final LauncherApps launcherApps,
                            final Runnable onLazyReady) {
        if (app == null) return null;
        int shape = store.getIconShape(maxShapes);
        String activePack = store.getIconPackPkg();
        String customSpec = store.getCustomIconSpec(app.idKey);
        int sig = computeModeSignature(shape, activePack, customSpec,
                theme != null && theme.isLight, theme != null ? theme.accent : 0);

        if (app.shapedIcon != null && app.shapedMode == sig) {
            return app.shapedIcon;
        }

        if (app.rawIcon == null) {
            if (launcherApps != null && app.component != null && app.user != null && !app.isShortcut) {
                scheduleLazyLoad(app, theme, dpUnit, launcherApps, onLazyReady);
            }
            return app.shapedIcon != null ? app.shapedIcon : getPlaceholder(theme, dpUnit);
        }
        return shapeSynchronously(app, shape, activePack, customSpec, sig, theme, dpUnit);
    }

    /** 后台线程调用：同步塑形并写入缓存。 */
    Drawable shapeInBackground(MainActivity.AppEntry app, AuroraTheme theme, float dpUnit) {
        if (app == null || app.rawIcon == null) return app != null ? app.shapedIcon : null;
        int shape = store.getIconShape(maxShapes);
        String activePack = store.getIconPackPkg();
        String customSpec = store.getCustomIconSpec(app.idKey);
        int sig = computeModeSignature(shape, activePack, customSpec,
                theme != null && theme.isLight, theme != null ? theme.accent : 0);
        if (app.shapedIcon != null && app.shapedMode == sig) return app.shapedIcon;
        return shapeSynchronously(app, shape, activePack, customSpec, sig, theme, dpUnit);
    }

    private void scheduleLazyLoad(final MainActivity.AppEntry app,
                                  final AuroraTheme theme,
                                  final float dpUnit,
                                  final LauncherApps launcherApps,
                                  final Runnable onLazyReady) {
        if (app.idKey == null || !pendingLazyKeys.add(app.idKey)) return;
        AppExecutors.getInstance().computation().execute(() -> {
            try {
                int targetDpi = appContext.getResources().getDisplayMetrics().densityDpi;
                if (app.rawIcon == null && app.component != null && app.user != null) {
                    List<LauncherActivityInfo> list = launcherApps.getActivityList(
                            app.component.getPackageName(), app.user);
                    if (list != null) {
                        for (LauncherActivityInfo info : list) {
                            if (app.component.equals(info.getComponentName())) {
                                app.rawIcon = info.getBadgedIcon(targetDpi);
                                break;
                            }
                        }
                        if (app.rawIcon == null && !list.isEmpty()) {
                            app.rawIcon = list.get(0).getBadgedIcon(targetDpi);
                        }
                    }
                }
                if (app.rawIcon != null) {
                    shapeInBackground(app, theme, dpUnit);
                    if (onLazyReady != null) {
                        mainHandler.post(onLazyReady);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                pendingLazyKeys.remove(app.idKey);
            }
        });
    }

    private Drawable shapeSynchronously(MainActivity.AppEntry app,
                                        int shape,
                                        String activePack,
                                        String customSpec,
                                        int modeSignature,
                                        AuroraTheme theme,
                                        float dpUnit) {
        try {
            // 升级高清渲染基准（60dp，144~224px），令所有造型与原样高清同等锐利
            int size = Math.max(144, Math.min(224, Math.round(60f * dpUnit)));
            boolean isLight = theme != null && theme.isLight;
            int accent = theme != null ? theme.accent : 0xFF38BDF8;

            Drawable sourceDrawable = app.rawIcon;
            boolean fromPack = false;
            if (!customSpec.isEmpty() && customSpec.contains("|")) {
                int sep = customSpec.indexOf('|');
                Drawable cd = IconPackManager.loadDrawableByName(
                        appContext, customSpec.substring(0, sep), customSpec.substring(sep + 1));
                if (cd != null) {
                    sourceDrawable = cd;
                    fromPack = true;
                }
            } else if (!activePack.isEmpty() && app.component != null) {
                Drawable pd = IconPackManager.resolveIconFromActivePack(
                        appContext, activePack, app.component, app.rawIcon, size);
                if (pd != null) {
                    sourceDrawable = pd;
                    fromPack = true;
                }
            }

            if (shape == 8) { // 8: 极简圆点 Niagara Dots
                app.shapedIcon = IconPackManager.createNiagaraDotIcon(appContext, sourceDrawable, size, accent);
                app.shapedMode = modeSignature;
                return app.shapedIcon;
            }

            if (shape == 7 || fromPack) { // 7: 原样高清 Native 或图标包直出
                Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(bmp);
                sourceDrawable.setBounds(0, 0, size, size);
                sourceDrawable.draw(cv);
                app.shapedIcon = new BitmapDrawable(appContext.getResources(), bmp);
                app.shapedMode = modeSignature;
                return app.shapedIcon;
            }

            ShapeMaskCache sm = getOrCreateMask(shape, size);
            Path shapePath = sm.path;
            Path rimPath = sm.innerRimPath;

            Bitmap finalBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas finalCv = new Canvas(finalBmp);

            // 5: 磨砂微立体 3D 质感 — 先铺设真实可见的柔和双层浮空阴影（规避旧版 0x01 alpha 导致投影失效 Bug）
            if (shape == 5) {
                Paint ambShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
                ambShadow.setColor(0x28000000);
                ambShadow.setShadowLayer(size * 0.028f, 0f, size * 0.018f, 0x4E000000);
                finalCv.drawPath(shapePath, ambShadow);
            }

            // 4: 莫奈主题 — Android 13+ (API 33+) 优先检测原生 AdaptiveIconDrawable.getMonochrome() 渲染正统双色莫奈
            boolean renderedNativeMonochrome = false;
            if (shape == 4 && Build.VERSION.SDK_INT >= 33 && sourceDrawable instanceof AdaptiveIconDrawable) {
                Drawable mono = ((AdaptiveIconDrawable) sourceDrawable).getMonochrome();
                if (mono != null) {
                    int monoBg = isLight
                            ? AuroraTheme.blendColors(0xFFFFFFFF, accent, 0.16f)
                            : AuroraTheme.blendColors(0xFF151C28, accent, 0.28f);
                    int monoFg = isLight
                            ? AuroraTheme.blendColors(accent, 0xFF0F172A, 0.30f)
                            : AuroraTheme.blendColors(accent, 0xFFFFFFFF, 0.62f);

                    int monoLayer = finalCv.saveLayer(0f, 0f, size, size, null);
                    finalCv.drawColor(monoBg);
                    int inset = Math.round(sm.inner * 0.25f);
                    int bL = Math.round(sm.pad) - inset;
                    int bT = Math.round(sm.pad) - inset;
                    int bR = Math.round(sm.pad + sm.inner) + inset;
                    int bB = Math.round(sm.pad + sm.inner) + inset;
                    Drawable monoCopy = mono.getConstantState() != null ? mono.getConstantState().newDrawable() : mono;
                    monoCopy.setColorFilter(new PorterDuffColorFilter(monoFg, PorterDuff.Mode.SRC_IN));
                    monoCopy.setBounds(bL, bT, bR, bB);
                    monoCopy.draw(finalCv);

                    Paint dstIn = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    dstIn.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
                    finalCv.drawBitmap(sm.maskBmp, 0f, 0f, dstIn);
                    finalCv.restoreToCount(monoLayer);
                    renderedNativeMonochrome = true;
                }
            }

            if (!renderedNativeMonochrome) {
                Paint layerPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                if (shape == 6) {
                    // 6: 极简黑白 · 徕卡高反差单色（饱满不发灰）
                    layerPaint.setColorFilter(new ColorMatrixColorFilter(buildEditorialMonochromeMatrix()));
                } else if (shape == 4) {
                    // 4: 莫奈柔彩兜底（无 monochrome 层时：保留明暗反差，柔和向主题色靠拢，绝不发灰浑浊）
                    layerPaint.setColorFilter(new ColorMatrixColorFilter(buildSoftMonetMatrix(accent, isLight)));
                }

                int outerLayer = finalCv.saveLayer(0f, 0f, size, size, layerPaint);
                int maskLayer = finalCv.saveLayer(0f, 0f, size, size, null);

                drawFullBleedSource(finalCv, sourceDrawable, sm, size, shape == 3, isLight, accent);

                Paint dstInPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                dstInPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
                finalCv.drawBitmap(sm.maskBmp, 0f, 0f, dstInPaint);
                finalCv.restoreToCount(maskLayer);
                finalCv.restoreToCount(outerLayer);
            }

            // 精致质感后处理（统一裁切于轮廓内，绝不叠加脏灰粗框）
            applyShapeSurfaceFinish(finalCv, shape, shapePath, rimPath, size, isLight, accent);

            app.shapedIcon = new BitmapDrawable(appContext.getResources(), finalBmp);
            app.shapedMode = modeSignature;
            return app.shapedIcon;
        } catch (Throwable t) {
            return app.rawIcon;
        }
    }

    /**
     * 高清满幅源绘制：
     * - AdaptiveIconDrawable 严格采用 AOSP 0.25f (108dp/72dp) 无损比例；
     * - 非 AdaptiveIconDrawable 先经 IconContentAnalyzer 判定：满幅图标直接满幅出血 + 边缘同色补角，
     *   彻底根治微信/支付宝/银行 App 套白框缩水 26% 的丑陋问题。
     */
    private static void drawFullBleedSource(Canvas cv, Drawable sourceDrawable, ShapeMaskCache sm,
                                            int size, boolean circularMask, boolean isLight, int accent) {
        if (sourceDrawable instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable ad = (AdaptiveIconDrawable) sourceDrawable;
            int inset = Math.round(sm.inner * 0.25f);
            Rect bounds = new Rect(
                    Math.round(sm.pad) - inset,
                    Math.round(sm.pad) - inset,
                    Math.round(sm.pad + sm.inner) + inset,
                    Math.round(sm.pad + sm.inner) + inset);
            Drawable bg = ad.getBackground();
            Drawable fg = ad.getForeground();
            if (bg != null) {
                bg.setBounds(bounds);
                bg.draw(cv);
            } else {
                cv.drawColor(isLight ? 0xFFFAFAFA : 0xFF1E293B);
            }
            if (fg != null) {
                fg.setBounds(bounds);
                fg.draw(cv);
            }
            return;
        }

        // 非 AdaptiveIcon：32x32 毫秒级像素分析，区分满幅图标 vs 透明底异形 Logo
        Bitmap sampleBmp = Bitmap.createBitmap(ANALYZE_SIZE, ANALYZE_SIZE, Bitmap.Config.ARGB_8888);
        Canvas sampleCv = new Canvas(sampleBmp);
        sourceDrawable.setBounds(0, 0, ANALYZE_SIZE, ANALYZE_SIZE);
        sourceDrawable.draw(sampleCv);
        int[] pixels = new int[ANALYZE_SIZE * ANALYZE_SIZE];
        sampleBmp.getPixels(pixels, 0, ANALYZE_SIZE, 0, 0, ANALYZE_SIZE, ANALYZE_SIZE);
        sampleBmp.recycle();

        int fallbackBg = isLight ? 0xFFFAFAFA : 0xFF1F2937;
        IconContentAnalyzer.Metrics m = IconContentAnalyzer.analyze(pixels, ANALYZE_SIZE, ANALYZE_SIZE, fallbackBg);
        float[] dst = IconContentAnalyzer.computeTargetDrawRect(
                m, ANALYZE_SIZE, ANALYZE_SIZE, sm.pad, sm.inner, circularMask);

        if (m.isFullBleed) {
            // 满幅图标：用采样自图标自身四边中段的 edgeColor 铺底补角（消除旧圆角切角缝隙），再全分辨率原样绘制
            cv.drawColor(m.edgeColor);
        } else {
            // 透明底异形轮廓：铺设带 8% 主色微调的干净柔光底板
            int baseSurface = isLight ? 0xFFFBFBFB : 0xFF1E2534;
            int softBack = AuroraTheme.blendColors(baseSurface, m.dominantColor, isLight ? 0.08f : 0.14f);
            cv.drawColor(softBack);
        }

        sourceDrawable.setBounds(
                Math.round(dst[0]),
                Math.round(dst[1]),
                Math.round(dst[2]),
                Math.round(dst[3]));
        sourceDrawable.draw(cv);
    }

    private static void applyShapeSurfaceFinish(Canvas cv, int shape, Path shapePath, Path rimPath,
                                                int size, boolean isLight, int accent) {
        if (shape == 1) {
            // 1: 液态玻璃 Liquid Glass 26 — 核心通透不发白，仅在顶部月牙弧与棱镜边缘呈现折射高光
            int clipSave = cv.save();
            cv.clipPath(shapePath);

            Paint topGloss = new Paint(Paint.ANTI_ALIAS_FLAG);
            topGloss.setShader(new LinearGradient(
                    0f, 0f, 0f, size * 0.36f,
                    new int[]{0x42FFFFFF, 0x10FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.52f, 1f},
                    Shader.TileMode.CLAMP));
            cv.drawRect(0f, 0f, size, size * 0.36f, topGloss);

            Paint botBounce = new Paint(Paint.ANTI_ALIAS_FLAG);
            botBounce.setShader(new LinearGradient(
                    0f, size * 0.78f, 0f, size,
                    new int[]{0x00FFFFFF, 0x24FFFFFF},
                    new float[]{0f, 1f},
                    Shader.TileMode.CLAMP));
            cv.drawRect(0f, size * 0.78f, size, size, botBounce);

            Paint prismRim = new Paint(Paint.ANTI_ALIAS_FLAG);
            prismRim.setStyle(Paint.Style.STROKE);
            prismRim.setStrokeWidth(Math.max(1.5f, size * 0.018f));
            prismRim.setShader(new LinearGradient(
                    0f, 0f, size, size,
                    new int[]{0xE0FFFFFF, 0x2CFFFFFF, 0x99FFFFFF},
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP));
            cv.drawPath(rimPath, prismRim);
            cv.restoreToCount(clipSave);
        } else if (shape == 5) {
            // 5: 磨砂微立体 3D 质感 — 顶部细高光斜面 + 底部微暗倒角
            int clipSave = cv.save();
            cv.clipPath(shapePath);

            Paint topLip = new Paint(Paint.ANTI_ALIAS_FLAG);
            topLip.setShader(new LinearGradient(
                    0f, 0f, 0f, size * 0.22f,
                    new int[]{0x38FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 1f},
                    Shader.TileMode.CLAMP));
            cv.drawRect(0f, 0f, size, size * 0.22f, topLip);

            Paint botShade = new Paint(Paint.ANTI_ALIAS_FLAG);
            botShade.setShader(new LinearGradient(
                    0f, size * 0.80f, 0f, size,
                    new int[]{0x00000000, 0x28000000},
                    new float[]{0f, 1f},
                    Shader.TileMode.CLAMP));
            cv.drawRect(0f, size * 0.80f, size, size, botShade);

            Paint bevelRim = new Paint(Paint.ANTI_ALIAS_FLAG);
            bevelRim.setStyle(Paint.Style.STROKE);
            bevelRim.setStrokeWidth(Math.max(1.3f, size * 0.016f));
            bevelRim.setShader(new LinearGradient(
                    0f, 0f, 0f, size,
                    new int[]{0x7AFFFFFF, 0x10FFFFFF, 0x2E000000},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
            cv.drawPath(rimPath, bevelRim);
            cv.restoreToCount(clipSave);
        } else if (shape == 4) {
            // 4: 莫奈柔彩 — 极细腻主题色内高光环
            int clipSave = cv.save();
            cv.clipPath(shapePath);
            Paint monetRim = new Paint(Paint.ANTI_ALIAS_FLAG);
            monetRim.setStyle(Paint.Style.STROKE);
            monetRim.setStrokeWidth(Math.max(1.0f, size * 0.012f));
            monetRim.setColor(AuroraTheme.withAlpha(accent, isLight ? 0x2A : 0x44));
            cv.drawPath(rimPath, monetRim);
            cv.restoreToCount(clipSave);
        } else {
            // 0 (超椭圆), 2 (One UI), 3 (正圆), 6 (极简黑白): 零灰黑脏边，仅加极微弱 0.8px 顶部玻璃感内折边
            int clipSave = cv.save();
            cv.clipPath(shapePath);
            Paint subtleEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
            subtleEdge.setStyle(Paint.Style.STROKE);
            subtleEdge.setStrokeWidth(Math.max(0.9f, size * 0.009f));
            subtleEdge.setShader(new LinearGradient(
                    0f, 0f, 0f, size,
                    isLight ? 0x22FFFFFF : 0x2CFFFFFF,
                    isLight ? 0x0C000000 : 0x18000000,
                    Shader.TileMode.CLAMP));
            cv.drawPath(rimPath, subtleEdge);
            cv.restoreToCount(clipSave);
        }
    }

    /** 徕卡高反差黑白滤镜：去饱和 + 1.18x 柔和 S 对比拉伸，保留深邃黑与通透白。 */
    private static ColorMatrix buildEditorialMonochromeMatrix() {
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(0f);
        float c = 1.18f;
        float t = 128f * (1f - c);
        ColorMatrix contrast = new ColorMatrix(new float[]{
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
        });
        sat.postConcat(contrast);
        return sat;
    }

    /** 柔彩莫奈兜底滤镜：保留明暗与细节反差，降低杂色饱和度并轻度向主题色偏色，告别发灰浑浊。 */
    private static ColorMatrix buildSoftMonetMatrix(int accent, boolean isLight) {
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(0.36f);
        float r = Color.red(accent) / 255f;
        float g = Color.green(accent) / 255f;
        float b = Color.blue(accent) / 255f;
        float mix = isLight ? 0.16f : 0.20f;
        float sr = (1f - mix) + mix * (0.72f + 0.42f * r);
        float sg = (1f - mix) + mix * (0.72f + 0.42f * g);
        float sb = (1f - mix) + mix * (0.72f + 0.42f * b);
        float c = 1.06f;
        float shift = 128f * (1f - c);
        ColorMatrix tint = new ColorMatrix(new float[]{
                sr * c, 0f, 0f, 0f, shift,
                0f, sg * c, 0f, 0f, shift,
                0f, 0f, sb * c, 0f, shift,
                0f, 0f, 0f, 1f, 0f
        });
        sat.postConcat(tint);
        return sat;
    }

    /**
     * 真实 G2 连续曲率超椭圆贝塞尔轮廓（复刻 iOS / ColorOS 与 One UI / HyperOS 图标曲线）：
     * - 四条中段保持利落平直，四角以三次贝塞尔平滑过渡，消除旧版多边形折线感与鹅蛋膨胀感。
     */
    static void buildContinuousSquirclePath(Path path, float offset, float span, float cornerSpanRatio, float handleRatio) {
        float x0 = offset;
        float y0 = offset;
        float x1 = offset + span;
        float y1 = offset + span;
        float d = span * cornerSpanRatio;
        float h = d * handleRatio;

        path.reset();
        path.moveTo(x0 + d, y0);
        // 顶边 → 右上角
        path.lineTo(x1 - d, y0);
        path.cubicTo(x1 - h, y0, x1, y0 + h, x1, y0 + d);
        // 右边 → 右下角
        path.lineTo(x1, y1 - d);
        path.cubicTo(x1, y1 - h, x1 - h, y1, x1 - d, y1);
        // 底边 → 左下角
        path.lineTo(x0 + d, y1);
        path.cubicTo(x0 + h, y1, x0, y1 - h, x0, y1 - d);
        // 左边 → 左上角
        path.lineTo(x0, y0 + d);
        path.cubicTo(x0, y0 + h, x0 + h, y0, x0 + d, y0);
        path.close();
    }
}
