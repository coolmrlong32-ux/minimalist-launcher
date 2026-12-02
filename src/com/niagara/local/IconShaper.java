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
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 高性能图标塑形与懒加载管线 (IconShaper v3.2.0)：
 * - 统一 computeModeSignature()，彻底根治重载时签名不匹配导致全量图标废弃重塑的 Bug；
 * - 按 (shape, sizePx) 缓存超椭圆 Path（96 步三角函数仅算一次）与抗锯齿 Mask Bitmap，
 *   配合 Canvas.saveLayer + DST_IN，单图标分配从 4 张 ARGB_8888 Bitmap 锐减至 1 张；
 * - 支持后台 TRIM_MEMORY_BACKGROUND 释放非首页 rawIcon 后的后台异步无阻塞懒加载。
 */
final class IconShaper {

    private static final class ShapeMaskCache {
        final int shape;
        final int size;
        final Path path;
        final Bitmap maskBmp;

        ShapeMaskCache(int shape, int size, Path path, Bitmap maskBmp) {
            this.shape = shape;
            this.size = size;
            this.path = path;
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
        if (cur != null && cur.shape == maskGroup && cur.size == size
                && cur.maskBmp != null && !cur.maskBmp.isRecycled()) {
            return cur;
        }
        float pad = (shape == 5) ? size * 0.06f : size * 0.025f;
        float inner = size - pad * 2f;
        Path path = new Path();
        if (shape == 3) {
            path.addCircle(size * 0.5f, size * 0.5f, inner * 0.5f, Path.Direction.CW);
        } else if (shape == 2) {
            buildSuperEllipsePath(path, pad, inner, 0.34);
        } else {
            buildSuperEllipsePath(path, pad, inner, 0.42);
        }
        Bitmap mask = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8);
        Canvas cv = new Canvas(mask);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        cv.drawPath(path, p);
        ShapeMaskCache next = new ShapeMaskCache(maskGroup, size, path, mask);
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
                if (app.rawIcon == null && app.component != null && app.user != null) {
                    List<LauncherActivityInfo> list = launcherApps.getActivityList(
                            app.component.getPackageName(), app.user);
                    if (list != null) {
                        for (LauncherActivityInfo info : list) {
                            if (app.component.equals(info.getComponentName())) {
                                app.rawIcon = info.getBadgedIcon(0);
                                break;
                            }
                        }
                        if (app.rawIcon == null && !list.isEmpty()) {
                            app.rawIcon = list.get(0).getBadgedIcon(0);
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
            int size = Math.max(96, Math.round(48f * dpUnit));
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

            // 单张 ARGB_8888 位图完成绘制 + 共享 ALPHA_8 遮罩裁切 + 质感后处理
            Bitmap finalBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas finalCv = new Canvas(finalBmp);

            if (shape == 5) { // 5: 磨砂微立体 3D 质感（柔和投影）
                Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                shadowPaint.setColor(0x01000000);
                shadowPaint.setShadowLayer(size * 0.055f, 0f, size * 0.032f, 0x55000000);
                finalCv.drawPath(shapePath, shadowPaint);
            }

            Paint layerPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (shape == 6) {
                ColorMatrix cm = new ColorMatrix();
                cm.setSaturation(0f);
                layerPaint.setColorFilter(new ColorMatrixColorFilter(cm));
                layerPaint.setAlpha(232);
            } else if (shape == 4) {
                float r = Color.red(accent) / 255f;
                float g = Color.green(accent) / 255f;
                float b = Color.blue(accent) / 255f;
                ColorMatrix cm = new ColorMatrix(new float[]{
                        0.299f * (0.45f + 0.55f * r), 0.587f * (0.45f + 0.55f * r), 0.114f * (0.45f + 0.55f * r), 0f, r * 36f,
                        0.299f * (0.45f + 0.55f * g), 0.587f * (0.45f + 0.55f * g), 0.114f * (0.45f + 0.55f * g), 0f, g * 36f,
                        0.299f * (0.45f + 0.55f * b), 0.587f * (0.45f + 0.55f * b), 0.114f * (0.45f + 0.55f * b), 0f, b * 36f,
                        0f, 0f, 0f, 1f, 0f
                });
                layerPaint.setColorFilter(new ColorMatrixColorFilter(cm));
            }

            int outerLayer = finalCv.saveLayer(0f, 0f, size, size, layerPaint);
            int maskLayer = finalCv.saveLayer(0f, 0f, size, size, null);

            if (sourceDrawable instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable ad = (AdaptiveIconDrawable) sourceDrawable;
                int inset = Math.round(size * 0.22f);
                Rect bounds = new Rect(-inset, -inset, size + inset, size + inset);
                Drawable bg = ad.getBackground(), fg = ad.getForeground();
                if (bg != null) { bg.setBounds(bounds); bg.draw(finalCv); }
                if (fg != null) { fg.setBounds(bounds); fg.draw(finalCv); }
            } else {
                finalCv.drawColor(isLight ? 0xFFFDFEFE : 0xFF1E293B);
                int iconPad = Math.round(size * 0.13f);
                sourceDrawable.setBounds(iconPad, iconPad, size - iconPad, size - iconPad);
                sourceDrawable.draw(finalCv);
            }

            Paint dstInPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            dstInPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            finalCv.drawBitmap(sm.maskBmp, 0f, 0f, dstInPaint);
            finalCv.restoreToCount(maskLayer);
            finalCv.restoreToCount(outerLayer);

            if (shape == 1) { // 1: 液态玻璃 Liquid Glass 26
                Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                sheenPaint.setShader(new LinearGradient(
                        0f, 0f, size * 0.85f, size * 0.85f,
                        new int[]{0x58FFFFFF, 0x14FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.42f, 1f},
                        Shader.TileMode.CLAMP));
                finalCv.drawPath(shapePath, sheenPaint);

                Paint glassRim = new Paint(Paint.ANTI_ALIAS_FLAG);
                glassRim.setStyle(Paint.Style.STROKE);
                glassRim.setStrokeWidth(Math.max(1.8f, size * 0.032f));
                glassRim.setShader(new LinearGradient(
                        0f, 0f, size, size,
                        new int[]{0xD9FFFFFF, 0x38FFFFFF, 0x80FFFFFF},
                        new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
                finalCv.drawPath(shapePath, glassRim);
            } else if (shape == 5) {
                Paint bevelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                bevelPaint.setStyle(Paint.Style.STROKE);
                bevelPaint.setStrokeWidth(Math.max(1.5f, size * 0.028f));
                bevelPaint.setShader(new LinearGradient(
                        0f, 0f, 0f, size,
                        0x75FFFFFF, 0x26000000,
                        Shader.TileMode.CLAMP));
                finalCv.drawPath(shapePath, bevelPaint);
            } else {
                Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                rimPaint.setStyle(Paint.Style.STROKE);
                rimPaint.setStrokeWidth(Math.max(1.2f, size * 0.02f));
                rimPaint.setColor(isLight ? 0x18000000 : 0x28FFFFFF);
                finalCv.drawPath(shapePath, rimPaint);
            }

            app.shapedIcon = new BitmapDrawable(appContext.getResources(), finalBmp);
            app.shapedMode = modeSignature;
            return app.shapedIcon;
        } catch (Throwable t) {
            return app.rawIcon;
        }
    }

    private static void buildSuperEllipsePath(Path path, float offset, float span, double exp) {
        float half = span * 0.5f;
        float cx = offset + half;
        float cy = offset + half;
        int steps = 96;
        for (int i = 0; i <= steps; i++) {
            double ang = 2.0 * Math.PI * i / steps;
            double ct = Math.cos(ang), st = Math.sin(ang);
            float x = (float) (cx + half * Math.signum(ct) * Math.pow(Math.abs(ct), exp));
            float y = (float) (cy + half * Math.signum(st) * Math.pow(Math.abs(st), exp));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
    }
}
