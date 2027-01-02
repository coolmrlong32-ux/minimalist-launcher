package com.niagara.local;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 第三方图标包加载引擎 + Niagara 极简圆点 / 文件夹图标生成器 (v2.5.0)：
 * - 兼容 ADW / Nova / Apex / Go 规范第三方图标包（appfilter.xml + iconback/iconmask/iconupon 兜底合成）；
 * - 支持单个应用独立自定义图标映射；
 * - 提供原生风格 Niagara Dots 极简色点图标与 2x2 文件夹聚合图标绘制。
 */
final class IconPackManager {

    static final class PackInfo {
        final String packageName;
        final String label;

        PackInfo(String pkg, String label) {
            this.packageName = pkg;
            this.label = label;
        }
    }

    private static final String[] PACK_ACTIONS = {
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.anddoes.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.dlto.atom.launcher.THEME"
    };

    private static String loadedPkg = "";
    private static Resources packRes;
    private static final Map<String, String> componentMap = new HashMap<>();
    private static final List<String> allDrawableNames = new ArrayList<>();
    private static final List<String> iconBackNames = new ArrayList<>();
    private static String iconMaskName = "";
    private static String iconUponName = "";
    private static float iconScale = 1.0f;

    static List<PackInfo> discoverIconPacks(Context ctx) {
        List<PackInfo> out = new ArrayList<>();
        if (ctx == null) return out;
        PackageManager pm = ctx.getPackageManager();
        Map<String, String> found = new LinkedHashMap<>();
        for (String act : PACK_ACTIONS) {
            try {
                List<ResolveInfo> list = pm.queryIntentActivities(new Intent(act), PackageManager.GET_META_DATA);
                if (list == null) continue;
                for (ResolveInfo ri : list) {
                    if (ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || found.containsKey(pkg)) continue;
                    CharSequence lb = ri.loadLabel(pm);
                    found.put(pkg, lb != null && lb.length() > 0 ? lb.toString().trim() : pkg);
                }
            } catch (Throwable ignored) {}
        }
        for (Map.Entry<String, String> e : found.entrySet()) {
            out.add(new PackInfo(e.getKey(), e.getValue()));
        }
        return out;
    }

    static synchronized void loadPack(Context ctx, String pkg) {
        if (pkg == null) pkg = "";
        if (pkg.equals(loadedPkg) && (pkg.isEmpty() || packRes != null)) return;

        loadedPkg = pkg;
        packRes = null;
        componentMap.clear();
        allDrawableNames.clear();
        iconBackNames.clear();
        iconMaskName = "";
        iconUponName = "";
        iconScale = 1.0f;

        if (pkg.isEmpty() || ctx == null) return;
        XmlPullParser parser = null;
        InputStream assetStream = null;
        try {
            packRes = ctx.getPackageManager().getResourcesForApplication(pkg);
            int xmlId = packRes.getIdentifier("appfilter", "xml", pkg);
            if (xmlId != 0) {
                parser = packRes.getXml(xmlId);
            } else {
                try {
                    assetStream = packRes.getAssets().open("appfilter.xml");
                    XmlPullParserFactory f = XmlPullParserFactory.newInstance();
                    f.setNamespaceAware(true);
                    parser = f.newPullParser();
                    parser.setInput(assetStream, "UTF-8");
                } catch (Throwable ignored) {}
            }
            if (parser == null) return;

            Set<String> seenDrawables = new LinkedHashSet<>();
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if ("item".equals(tag)) {
                        String comp = parser.getAttributeValue(null, "component");
                        String draw = parser.getAttributeValue(null, "drawable");
                        if (comp != null && draw != null && !draw.isEmpty()) {
                            componentMap.put(comp.toLowerCase(Locale.ROOT), draw);
                            seenDrawables.add(draw);
                        }
                    } else if ("iconback".equals(tag)) {
                        for (int i = 0; i < parser.getAttributeCount(); i++) {
                            String v = parser.getAttributeValue(i);
                            if (v != null && !v.isEmpty()) iconBackNames.add(v);
                        }
                    } else if ("iconmask".equals(tag)) {
                        String v = parser.getAttributeValue(null, "img1");
                        if (v == null && parser.getAttributeCount() > 0) v = parser.getAttributeValue(0);
                        if (v != null) iconMaskName = v;
                    } else if ("iconupon".equals(tag)) {
                        String v = parser.getAttributeValue(null, "img1");
                        if (v == null && parser.getAttributeCount() > 0) v = parser.getAttributeValue(0);
                        if (v != null) iconUponName = v;
                    } else if ("scale".equals(tag)) {
                        String v = parser.getAttributeValue(null, "factor");
                        if (v != null) {
                            try { iconScale = Math.max(0.4f, Math.min(1.2f, Float.parseFloat(v))); }
                            catch (Throwable ignored) {}
                        }
                    }
                }
                event = parser.next();
            }
            allDrawableNames.addAll(seenDrawables);
        } catch (Throwable ignored) {
            packRes = null;
        } finally {
            if (parser instanceof android.content.res.XmlResourceParser) {
                try { ((android.content.res.XmlResourceParser) parser).close(); } catch (Throwable ignored) {}
            }
            if (assetStream != null) {
                try { assetStream.close(); } catch (Throwable ignored) {}
            }
        }
    }

    static List<String> getSampleDrawableNames(int maxCount) {
        if (allDrawableNames.isEmpty()) return Collections.emptyList();
        int end = Math.min(maxCount, allDrawableNames.size());
        return new ArrayList<>(allDrawableNames.subList(0, end));
    }

    static Drawable loadDrawableByName(Context ctx, String pkg, String drawableName) {
        if (ctx == null || pkg == null || pkg.isEmpty() || drawableName == null || drawableName.isEmpty()) {
            return null;
        }
        try {
            Resources r = pkg.equals(loadedPkg) && packRes != null
                    ? packRes
                    : ctx.getPackageManager().getResourcesForApplication(pkg);
            int id = r.getIdentifier(drawableName, "drawable", pkg);
            if (id != 0) return r.getDrawable(id, null);
        } catch (Throwable ignored) {}
        return null;
    }

    static synchronized Drawable resolveIconFromActivePack(Context ctx, String activePkg, ComponentName comp, Drawable rawFallback, int sizePx) {
        if (activePkg == null || activePkg.isEmpty() || comp == null) return null;
        loadPack(ctx, activePkg);
        if (packRes == null) return null;

        String key = ("ComponentInfo{" + comp.getPackageName() + "/" + comp.getClassName() + "}").toLowerCase(Locale.ROOT);
        String drawName = componentMap.get(key);
        if (drawName != null) {
            Drawable d = loadDrawableByName(ctx, activePkg, drawName);
            if (d != null) return d;
        }

        // 若图标包未收录此应用，但提供了 iconback / iconmask，则执行自动合成蒙版兜底
        if (rawFallback != null && (!iconBackNames.isEmpty() || !iconMaskName.isEmpty())) {
            return compositeFallbackIcon(ctx, activePkg, comp, rawFallback, sizePx);
        }
        return null;
    }

    private static Drawable compositeFallbackIcon(Context ctx, String pkg, ComponentName comp, Drawable raw, int size) {
        try {
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);

            if (!iconBackNames.isEmpty()) {
                int idx = Math.abs(comp.getPackageName().hashCode()) % iconBackNames.size();
                Drawable back = loadDrawableByName(ctx, pkg, iconBackNames.get(idx));
                if (back != null) {
                    back.setBounds(0, 0, size, size);
                    back.draw(cv);
                }
            }

            Bitmap fgBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas fgCv = new Canvas(fgBmp);
            int pad = Math.round(size * (1f - iconScale) * 0.5f);
            raw.setBounds(pad, pad, size - pad, size - pad);
            raw.draw(fgCv);

            if (!iconMaskName.isEmpty()) {
                Drawable mask = loadDrawableByName(ctx, pkg, iconMaskName);
                if (mask != null) {
                    Bitmap maskBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    Canvas mCv = new Canvas(maskBmp);
                    mask.setBounds(0, 0, size, size);
                    mask.draw(mCv);
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
                    fgCv.drawBitmap(maskBmp, 0f, 0f, p);
                    maskBmp.recycle();
                }
            }
            cv.drawBitmap(fgBmp, 0f, 0f, null);
            fgBmp.recycle();

            if (!iconUponName.isEmpty()) {
                Drawable upon = loadDrawableByName(ctx, pkg, iconUponName);
                if (upon != null) {
                    upon.setBounds(0, 0, size, size);
                    upon.draw(cv);
                }
            }
            return new BitmapDrawable(ctx.getResources(), out);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 生成晶莹立体 Niagara Dots 极简色珠图标：鲜活品牌色提取 + 柔和体积渐变 + 精致高光与底晕。
     */
    static Drawable createNiagaraDotIcon(Context ctx, Drawable rawIcon, int size, int accentFallback) {
        int domColor = extractDominantColor(rawIcon, accentFallback);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        float cx = size * 0.5f, cy = size * 0.5f;

        // 外围极克制柔光晕
        Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        halo.setShader(new android.graphics.RadialGradient(
                cx, cy, size * 0.36f,
                new int[]{AuroraTheme.withAlpha(domColor, 0x3A), AuroraTheme.withAlpha(domColor, 0x00)},
                new float[]{0.45f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, size * 0.36f, halo);

        // 晶莹渐变核心色珠
        int lightCore = AuroraTheme.blendColors(domColor, 0xFFFFFFFF, 0.32f);
        int deepRim = AuroraTheme.blendColors(domColor, 0xFF0A0E17, 0.24f);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setShader(new android.graphics.RadialGradient(
                cx - size * 0.06f, cy - size * 0.07f, size * 0.28f,
                new int[]{lightCore, 0xFF000000 | domColor, deepRim},
                new float[]{0f, 0.62f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawCircle(cx, cy, size * 0.235f, dot);

        // 精致左上月牙高光
        Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
        highlight.setColor(0x5EFFFFFF);
        cv.drawCircle(cx - size * 0.065f, cy - size * 0.070f, size * 0.052f, highlight);

        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    private static int extractDominantColor(Drawable d, int fallback) {
        if (d == null) return fallback;
        try {
            int s = 32;
            Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            if (d instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable ad = (AdaptiveIconDrawable) d;
                int inset = Math.round(s * 0.25f);
                Rect b = new Rect(-inset, -inset, s + inset, s + inset);
                Drawable bg = ad.getBackground();
                Drawable fg = ad.getForeground();
                if (bg != null) { bg.setBounds(b); bg.draw(cv); }
                if (fg != null) { fg.setBounds(b); fg.draw(cv); }
            } else {
                d.setBounds(0, 0, s, s);
                d.draw(cv);
            }
            int[] pixels = new int[s * s];
            bmp.getPixels(pixels, 0, s, 0, 0, s, s);
            bmp.recycle();
            IconContentAnalyzer.Metrics m = IconContentAnalyzer.analyze(pixels, s, s, fallback);
            return m.dominantColor;
        } catch (Throwable ignored) {}
        return fallback;
    }

    /**
     * 生成图 5 风格液态玻璃 2x2 文件夹聚合图标（G2 连续超椭圆半透明磨砂底板 + 方向性玻璃亮边 + 高清子图标）。
     */
    static Drawable createFolderIcon(Context ctx, List<Drawable> icons, int size, AuroraTheme theme) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);

        float pad = size * 0.02f;
        float inner = size - pad * 2f;
        android.graphics.Path outerPath = new android.graphics.Path();
        IconShaper.buildContinuousSquirclePath(outerPath, pad, inner, 0.305f, 0.240f);

        // 柔和通透磨砂渐变玻璃底
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        int topFill = theme.isLight ? 0x9EFFFFFF : 0x3EFFFFFF;
        int botFill = theme.isLight ? 0x6EFFFFFF : 0x22FFFFFF;
        bg.setShader(new android.graphics.LinearGradient(
                0f, 0f, size, size,
                topFill, botFill, android.graphics.Shader.TileMode.CLAMP));
        cv.drawPath(outerPath, bg);

        int count = icons == null ? 0 : Math.min(4, icons.size());
        if (count > 0) {
            int cell = Math.round(size * 0.32f);
            int gap = Math.round(size * 0.07f);
            int start = (size - cell * 2 - gap) / 2;
            for (int i = 0; i < count; i++) {
                Drawable d = icons.get(i);
                if (d == null) continue;
                int col = i % 2;
                int row = i / 2;
                int x = start + col * (cell + gap);
                int y = start + row * (cell + gap);
                d.setBounds(new Rect(x, y, x + cell, y + cell));
                d.draw(cv);
            }
        } else {
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(theme.accent);
            cv.drawCircle(size * 0.5f, size * 0.5f, size * 0.14f, dot);
        }

        // 方向性液态玻璃亮边（左上通透亮高光 → 右下细腻折光）
        float rimPad = pad + Math.max(0.8f, size * 0.010f);
        android.graphics.Path rimPath = new android.graphics.Path();
        IconShaper.buildContinuousSquirclePath(rimPath, rimPad, size - rimPad * 2f, 0.305f, 0.240f);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1.2f, size * 0.018f));
        stroke.setShader(new android.graphics.LinearGradient(
                0f, 0f, size, size,
                new int[]{theme.isLight ? 0xD8FFFFFF : 0x99FFFFFF,
                          theme.isLight ? 0x44FFFFFF : 0x26FFFFFF,
                          theme.isLight ? 0x88FFFFFF : 0x5EFFFFFF},
                new float[]{0f, 0.52f, 1f},
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawPath(rimPath, stroke);

        return new BitmapDrawable(ctx.getResources(), bmp);
    }
}
