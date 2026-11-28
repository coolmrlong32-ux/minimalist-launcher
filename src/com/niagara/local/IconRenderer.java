package com.niagara.local;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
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
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 桌面图标重塑与自定义选择器引擎 (IconRenderer v3.0.0)：
 * - 支持 10 种造型模式：含 Shape Mode 9「极简符号 Anycons」与 Mode 4 真 Android 13+ AdaptiveIconDrawable 单色 Monet 着色；
 * - 支持全局图标缩放滑块 (`icon_size_scale_v1`: 0.80x..1.25x)；
 * - 提供可搜索 4 列可视缩略图网格自定义图标选择器（支持第三方图标包与 Anycons 语义符号）。
 */
final class IconRenderer {

    static final String K_CUSTOM_ICONS = "custom_app_icons_v1";
    static final String K_ICON_SIZE_SCALE = "icon_size_scale_v1";
    static final String K_ICON_SHAPE = "icon_shape";
    static final String K_SHOW_ICONS = "show_icons";
    static final String K_ICON_PACK = "icon_pack_pkg_v1";

    static final String[] ICON_SHAPES = {
            "超椭圆 · iOS / ColorOS 丝滑",
            "液态玻璃 · Liquid Glass 26",
            "圆润灵动 · One UI / HyperOS",
            "极简正圆 · Pixel 原生圆",
            "莫奈主题 · Material You 柔彩",
            "磨砂微立体 · 3D 质感",
            "极简黑白 · 禅意单色",
            "原样高清 · Native",
            "极简圆点 · Niagara Dots",
            "极简符号 · Anycons 统一矢量"
    };

    private final MainActivity act;
    final LruCache<String, Drawable> shapedIconCache = new LruCache<>(180);
    final Map<String, Drawable> folderIconCache = new HashMap<>();
    final Map<String, Drawable> pinnedShortcutIconMap = new HashMap<>();
    private final Set<String> pendingIconJobs = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private Map<String, String> customIconsCache = null;

    boolean cachedShowIcons = true;
    int cachedIconShape = 0;
    String cachedIconPack = "";
    float cachedIconSizeScale = 1.0f;

    IconRenderer(MainActivity act) {
        this.act = act;
    }

    void syncCachedDisplayPrefs(SharedPreferences prefs) {
        cachedShowIcons = prefs.getBoolean(K_SHOW_ICONS, true);
        cachedIconShape = Math.max(0, Math.min(ICON_SHAPES.length - 1, prefs.getInt(K_ICON_SHAPE, 0)));
        cachedIconPack = prefs.getString(K_ICON_PACK, "");
        float sc = prefs.getFloat(K_ICON_SIZE_SCALE, 1.0f);
        cachedIconSizeScale = Math.max(0.80f, Math.min(1.25f, sc));
    }

    JSONObject getCustomIconsJson() {
        try { return new JSONObject(act.prefs.getString(K_CUSTOM_ICONS, "{}")); }
        catch (Throwable t) { return new JSONObject(); }
    }

    String getCustomIconSpecCached(String idKey) {
        if (customIconsCache == null) {
            Map<String, String> map = new HashMap<>();
            JSONObject obj = getCustomIconsJson();
            for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                String k = it.next();
                String v = obj.optString(k, "");
                if (!v.isEmpty()) map.put(k, v);
            }
            customIconsCache = map;
        }
        String val = customIconsCache.get(idKey);
        return val != null ? val : "";
    }

    void invalidateCustomIconsCache() {
        customIconsCache = null;
        folderIconCache.clear();
        shapedIconCache.evictAll();
        pinnedShortcutIconMap.clear();
    }

    String iconCacheKey(MainActivity.AppEntry app) {
        String customSpec = getCustomIconSpecCached(app.idKey);
        int modeSignature = cachedIconShape * 1000003 ^ cachedIconPack.hashCode() ^ customSpec.hashCode()
                ^ (act.theme != null ? act.theme.accent : 0);
        return app.idKey + "#" + modeSignature;
    }

    void bindShapedIconAsync(final MainActivity.AppEntry app, final ImageView iv) {
        if (app == null || iv == null) return;
        final String key = iconCacheKey(app);
        iv.setTag(R.id.tag_icon_key, key);
        Drawable cached = shapedIconCache.get(key);
        if (cached != null) {
            iv.setImageDrawable(cached);
            return;
        }
        String customSpec = getCustomIconSpecCached(app.idKey);
        int modeSignature = cachedIconShape * 1000003 ^ cachedIconPack.hashCode() ^ customSpec.hashCode()
                ^ (act.theme != null ? act.theme.accent : 0);
        if (app.shapedIcon != null && app.shapedMode == modeSignature) {
            shapedIconCache.put(key, app.shapedIcon);
            iv.setImageDrawable(app.shapedIcon);
            return;
        }
        if (app.rawIcon != null) {
            iv.setImageDrawable(app.rawIcon);
        }
        if (pendingIconJobs.add(key)) {
            final WeakReference<ImageView> ivRef = new WeakReference<>(iv);
            AppExecutors.getInstance().computation().execute(() -> {
                final Drawable rendered = getShapedIcon(app);
                pendingIconJobs.remove(key);
                if (rendered != null) {
                    shapedIconCache.put(key, rendered);
                    act.uiHandler.post(() -> {
                        ImageView target = ivRef.get();
                        if (target != null && key.equals(target.getTag(R.id.tag_icon_key))) {
                            target.setImageDrawable(rendered);
                        }
                    });
                }
            });
        }
    }

    Drawable getShapedIcon(MainActivity.AppEntry app) {
        if (app == null) return null;
        int shape = cachedIconShape;
        String activePack = cachedIconPack;
        String customSpec = getCustomIconSpecCached(app.idKey);
        int themeSig = act.theme != null ? act.theme.accent : 0;
        int modeSignature = shape * 1000003 ^ activePack.hashCode() ^ customSpec.hashCode() ^ themeSig;
        if (app.shapedIcon != null && app.shapedMode == modeSignature) return app.shapedIcon;
        String cacheKey = app.idKey + "#" + modeSignature;
        Drawable lruHit = shapedIconCache.get(cacheKey);
        if (lruHit != null) {
            app.shapedIcon = lruHit;
            app.shapedMode = modeSignature;
            return lruHit;
        }
        try {
            int size = Math.max(96, act.dp(48));

            if (customSpec.startsWith("anycon:")) {
                try {
                    int cat = Integer.parseInt(customSpec.substring("anycon:".length()));
                    app.shapedIcon = AnyconRenderer.renderByCategory(act, cat, size, act.theme);
                    app.shapedMode = modeSignature;
                    shapedIconCache.put(cacheKey, app.shapedIcon);
                    return app.shapedIcon;
                } catch (NumberFormatException ignored) {}
            }

            if (shape == 9 && customSpec.isEmpty() && activePack.isEmpty()) {
                String pkg = app.component != null ? app.component.getPackageName() : "";
                app.shapedIcon = AnyconRenderer.renderAnycon(act, pkg, app.label, size, act.theme);
                app.shapedMode = modeSignature;
                shapedIconCache.put(cacheKey, app.shapedIcon);
                return app.shapedIcon;
            }

            if (app.rawIcon == null) return app.shapedIcon;

            Drawable sourceDrawable = app.rawIcon;
            boolean fromPack = false;
            if (!customSpec.isEmpty() && customSpec.contains("|")) {
                int sep = customSpec.indexOf('|');
                Drawable cd = IconPackManager.loadDrawableByName(
                        act, customSpec.substring(0, sep), customSpec.substring(sep + 1));
                if (cd != null) {
                    sourceDrawable = cd;
                    fromPack = true;
                }
            } else if (!activePack.isEmpty() && app.component != null) {
                Drawable pd = IconPackManager.resolveIconFromActivePack(
                        act, activePack, app.component, app.rawIcon, size);
                if (pd != null) {
                    sourceDrawable = pd;
                    fromPack = true;
                }
            }

            if (shape == 8) {
                app.shapedIcon = IconPackManager.createNiagaraDotIcon(act, sourceDrawable, size, act.theme.accent);
                app.shapedMode = modeSignature;
                return app.shapedIcon;
            }

            if (shape == 7 || fromPack) {
                Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(bmp);
                sourceDrawable.setBounds(0, 0, size, size);
                sourceDrawable.draw(cv);
                app.shapedIcon = new BitmapDrawable(act.getResources(), bmp);
                app.shapedMode = modeSignature;
                return app.shapedIcon;
            }

            // Mode 4: 真 Android 13+ AdaptiveIconDrawable 单色 Monet 图标图层直出
            if (shape == 4 && Build.VERSION.SDK_INT >= 33 && sourceDrawable instanceof AdaptiveIconDrawable) {
                Drawable mono = ((AdaptiveIconDrawable) sourceDrawable).getMonochrome();
                if (mono != null) {
                    Bitmap monetBmp = renderTrueMonetIcon(mono, size, act.theme);
                    app.shapedIcon = new BitmapDrawable(act.getResources(), monetBmp);
                    app.shapedMode = modeSignature;
                    shapedIconCache.put(cacheKey, app.shapedIcon);
                    return app.shapedIcon;
                }
            }

            float pad = (shape == 5) ? size * 0.06f : size * 0.025f;
            float inner = size - pad * 2f;
            Path shapePath = new Path();
            if (shape == 3) {
                shapePath.addCircle(size * 0.5f, size * 0.5f, inner * 0.5f, Path.Direction.CW);
            } else if (shape == 2) {
                buildSuperEllipsePath(shapePath, pad, inner, 0.34);
            } else {
                buildSuperEllipsePath(shapePath, pad, inner, 0.42);
            }

            Bitmap contentBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas contentCv = new Canvas(contentBmp);
            if (sourceDrawable instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable ad = (AdaptiveIconDrawable) sourceDrawable;
                int inset = Math.round(size * 0.22f);
                Rect bounds = new Rect(-inset, -inset, size + inset, size + inset);
                Drawable bg = ad.getBackground(), fg = ad.getForeground();
                if (bg != null) { bg.setBounds(bounds); bg.draw(contentCv); }
                if (fg != null) { fg.setBounds(bounds); fg.draw(contentCv); }
            } else {
                contentCv.drawColor(act.theme.isLight ? 0xFFFDFEFE : 0xFF1E293B);
                int iconPad = Math.round(size * 0.13f);
                sourceDrawable.setBounds(iconPad, iconPad, size - iconPad, size - iconPad);
                sourceDrawable.draw(contentCv);
            }

            Bitmap maskBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas maskCv = new Canvas(maskBmp);
            Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            maskPaint.setColor(0xFFFFFFFF);
            maskCv.drawPath(shapePath, maskPaint);

            Bitmap maskedBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas maskedCv = new Canvas(maskedBmp);
            Paint xferPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            maskedCv.drawBitmap(maskBmp, 0f, 0f, xferPaint);
            xferPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            maskedCv.drawBitmap(contentBmp, 0f, 0f, xferPaint);
            contentBmp.recycle();
            maskBmp.recycle();

            Bitmap finalBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas finalCv = new Canvas(finalBmp);

            if (shape == 5) {
                Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                shadowPaint.setColor(0x01000000);
                shadowPaint.setShadowLayer(size * 0.055f, 0f, size * 0.032f, 0x55000000);
                finalCv.drawPath(shapePath, shadowPaint);
            }

            Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (shape == 6) {
                ColorMatrix cm = new ColorMatrix();
                cm.setSaturation(0f);
                drawPaint.setColorFilter(new ColorMatrixColorFilter(cm));
                drawPaint.setAlpha(232);
            } else if (shape == 4) {
                float r = Color.red(act.theme.accent) / 255f;
                float g = Color.green(act.theme.accent) / 255f;
                float b = Color.blue(act.theme.accent) / 255f;
                ColorMatrix cm = new ColorMatrix(new float[]{
                        0.299f * (0.45f + 0.55f * r), 0.587f * (0.45f + 0.55f * r), 0.114f * (0.45f + 0.55f * r), 0f, r * 36f,
                        0.299f * (0.45f + 0.55f * g), 0.587f * (0.45f + 0.55f * g), 0.114f * (0.45f + 0.55f * g), 0f, g * 36f,
                        0.299f * (0.45f + 0.55f * b), 0.587f * (0.45f + 0.55f * b), 0.114f * (0.45f + 0.55f * b), 0f, b * 36f,
                        0f, 0f, 0f, 1f, 0f
                });
                drawPaint.setColorFilter(new ColorMatrixColorFilter(cm));
            }
            finalCv.drawBitmap(maskedBmp, 0f, 0f, drawPaint);
            maskedBmp.recycle();

            if (shape == 1) {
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
                rimPaint.setColor(act.theme.isLight ? 0x18000000 : 0x28FFFFFF);
                finalCv.drawPath(shapePath, rimPaint);
            }

            app.shapedIcon = new BitmapDrawable(act.getResources(), finalBmp);
            app.shapedMode = modeSignature;
            shapedIconCache.put(cacheKey, app.shapedIcon);
            return app.shapedIcon;
        } catch (Throwable t) {
            return app.rawIcon;
        }
    }

    private static Bitmap renderTrueMonetIcon(Drawable monoLayer, int size, AuroraTheme theme) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Path squircle = new Path();
        float pad = size * 0.03f;
        buildSuperEllipsePath(squircle, pad, size - pad * 2f, 0.42);

        Paint bgP = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgP.setColor(theme.isLight
                ? AuroraTheme.blendColors(0xFFFFFFFF, theme.accent, 0.16f)
                : AuroraTheme.blendColors(0xFF182030, theme.accent, 0.24f));
        cv.drawPath(squircle, bgP);

        Drawable mutated = monoLayer.getConstantState() != null
                ? monoLayer.getConstantState().newDrawable().mutate()
                : monoLayer.mutate();
        mutated.setColorFilter(new PorterDuffColorFilter(theme.accent, PorterDuff.Mode.SRC_IN));
        int inset = Math.round(size * 0.16f);
        mutated.setBounds(-inset / 2, -inset / 2, size + inset / 2, size + inset / 2);
        cv.save();
        cv.clipPath(squircle);
        mutated.draw(cv);
        cv.restore();

        Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimP.setStyle(Paint.Style.STROKE);
        rimP.setStrokeWidth(Math.max(1.2f, size * 0.02f));
        rimP.setColor((theme.accent & 0x00FFFFFF) | 0x38000000);
        cv.drawPath(squircle, rimP);
        return out;
    }

    static void buildSuperEllipsePath(Path path, float offset, float span, double exp) {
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

    Drawable getFolderIcon(int folderIdx, List<Drawable> memberIcons, int iconStyle, JSONArray appsArr) {
        int cnt = appsArr != null ? appsArr.length() : 0;
        StringBuilder fk = new StringBuilder();
        fk.append(act.theme.isLight ? 'L' : 'D').append(':').append(cachedIconShape)
                .append(':').append(cachedIconPack).append(':').append(folderIdx)
                .append(':').append(iconStyle).append(':').append(act.theme.accent);
        for (int i = 0; i < Math.min(4, cnt); i++) {
            fk.append('|').append(appsArr.optString(i));
        }
        String cacheKey = fk.toString();
        Drawable cachedFolder = folderIconCache.get(cacheKey);
        if (cachedFolder == null) {
            cachedFolder = IconPackManager.createStyledFolderIcon(
                    act, memberIcons, iconStyle, Math.max(88, act.dp(44)), act.theme);
            folderIconCache.put(cacheKey, cachedFolder);
        }
        return cachedFolder;
    }

    Drawable getPinnedShortcutDrawable(String scToken, ShortcutInfo sc,
                                         MainActivity.AppEntry owner, LauncherApps launcherApps) {
        Drawable cached = pinnedShortcutIconMap.get(scToken);
        if (cached != null) return cached;
        Drawable raw = null;
        if (sc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && launcherApps != null) {
            try {
                raw = launcherApps.getShortcutIconDrawable(sc, act.getResources().getDisplayMetrics().densityDpi);
            } catch (Throwable ignored) {}
        }
        if (raw == null && owner != null) return getShapedIcon(owner);
        if (raw != null) {
            pinnedShortcutIconMap.put(scToken, raw);
            return raw;
        }
        return null;
    }

    /** 仅用于用户主动创建或固定名称包含“反重力”的快捷方式图标美化。 */
    Drawable createAntiGravityDrawable() {
        int size = act.dp(64);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);

        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(0xFF1E202E);
        RectF bgRect = new RectF(0, 0, size, size);
        float radius = size * 0.24f;
        canvas.drawRoundRect(bgRect, radius, radius, bgPaint);

        Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(size * 0.14f);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);

        int[] colors = new int[]{
                0xFF3B82F6, 0xFF06B6D4, 0xFFEAB308, 0xFFF97316, 0xFFEC4899, 0xFF8B5CF6
        };
        float[] positions = new float[]{0f, 0.2f, 0.45f, 0.65f, 0.85f, 1f};
        LinearGradient gradient = new LinearGradient(
                size * 0.24f, size * 0.82f, size * 0.76f, size * 0.82f,
                colors, positions, Shader.TileMode.CLAMP
        );
        strokePaint.setShader(gradient);

        Path archPath = new Path();
        float left = size * 0.25f;
        float top = size * 0.22f;
        float right = size * 0.75f;
        float bottom = size * 0.78f;

        archPath.moveTo(left, bottom);
        archPath.lineTo(left, top + (right - left) / 2f);
        RectF arcRect = new RectF(left, top, right, top + (right - left));
        archPath.arcTo(arcRect, 180, 180, false);
        archPath.lineTo(right, bottom);

        canvas.drawPath(archPath, strokePaint);
        return new BitmapDrawable(act.getResources(), bmp);
    }

    /** 通用网页快捷方式视觉徽标（柔和主题底衬 + 地球线性符号）。 */
    Drawable createWebShortcutDrawable(String name) {
        int size = Math.max(96, act.dp(48));
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Path squircle = new Path();
        float pad = size * 0.04f;
        buildSuperEllipsePath(squircle, pad, size - pad * 2f, 0.42);
        Paint bgP = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgP.setColor(act.theme.isLight
                ? AuroraTheme.blendColors(0xFFF8FAFC, act.theme.accent, 0.16f)
                : AuroraTheme.blendColors(0xFF1A2233, act.theme.accent, 0.24f));
        cv.drawPath(squircle, bgP);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(act.theme.accent);
        p.setStrokeWidth(Math.max(2.0f, size * 0.065f));
        float cx = size * 0.5f, cy = size * 0.5f, r = size * 0.23f;
        cv.drawCircle(cx, cy, r, p);
        cv.drawOval(cx - r * 0.46f, cy - r, cx + r * 0.46f, cy + r, p);
        cv.drawLine(cx - r, cy, cx + r, cy, p);
        return new BitmapDrawable(act.getResources(), bmp);
    }

    void showIconPackPickerDialog() {
        List<IconPackManager.PackInfo> packs = IconPackManager.discoverIconPacks(act);
        String curPkg = act.prefs.getString(K_ICON_PACK, "");
        String[] labels = new String[packs.size() + 1];
        final String[] pkgs = new String[packs.size() + 1];
        labels[0] = "系统默认（应用自带图标 + 造型重塑）";
        pkgs[0] = "";
        int sel = 0;
        for (int i = 0; i < packs.size(); i++) {
            IconPackManager.PackInfo p = packs.get(i);
            labels[i + 1] = p.label + "  (" + p.packageName + ")";
            pkgs[i + 1] = p.packageName;
            if (p.packageName.equals(curPkg)) sel = i + 1;
        }
        if (packs.isEmpty()) {
            Toast.makeText(act, "未检测到已安装的第三方图标包 APK（支持 Nova / ADW 规范图标包）", Toast.LENGTH_LONG).show();
        }
        act.showSingleChoiceDialog("选择第三方图标包", labels, sel, idx -> {
            String chosen = pkgs[idx];
            act.prefs.edit().putString(K_ICON_PACK, chosen).apply();
            syncCachedDisplayPrefs(act.prefs);
            IconPackManager.loadPack(act, chosen);
            invalidateCustomIconsCache();
            act.appRepo.loadInstalledAppsAsync();
            Toast.makeText(act, "已应用图标包：" + labels[idx].split("  \\(")[0], Toast.LENGTH_SHORT).show();
        });
    }

    /** 升级版：4 列可搜索可视缩略图网格 + 20 类 Anycons 语义符号直选。 */
    void showCustomAppIconDialog(final MainActivity.AppEntry app) {
        if (app == null) return;
        String activePkg = act.prefs.getString(K_ICON_PACK, "");
        if (activePkg == null || activePkg.isEmpty()) {
            List<IconPackManager.PackInfo> packs = IconPackManager.discoverIconPacks(act);
            if (!packs.isEmpty()) activePkg = packs.get(0).packageName;
        }
        final String packPkg = activePkg == null ? "" : activePkg;
        final List<String> names = !packPkg.isEmpty()
                ? getPackDrawablesSafe(packPkg)
                : Collections.<String>emptyList();

        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("为「" + app.label + "」自定义图标", 17.5f, act.theme.textPrimary, true));
        box.addView(act.makeText(packPkg.isEmpty()
                ? "未安装外部图标包，可直接选用内置 Anycons 语义符号"
                : ("图标包：" + packPkg + " · 支持搜索缩略图或选用 Anycons"),
                11.8f, act.theme.textSecondary, false));

        final EditText searchBox = new EditText(act);
        act.styleGlassEditText(searchBox, "搜索图标名或符号分类…");
        searchBox.setSingleLine(true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = act.dp(8);
        slp.bottomMargin = act.dp(6);
        box.addView(searchBox, slp);

        TextView resetBtn = act.makeSheetButton("恢复默认图标", () -> {
            try {
                JSONObject ci = getCustomIconsJson();
                ci.remove(app.idKey);
                act.prefs.edit().putString(K_CUSTOM_ICONS, ci.toString()).apply();
                invalidateCustomIconsCache();
                app.shapedIcon = null;
                if (act.streamAdapter != null) act.streamAdapter.notifyDataSetChanged();
            } catch (Throwable ignored) {}
            dismiss.run();
        });
        box.addView(resetBtn);

        final LinearLayout gridWrap = new LinearLayout(act);
        gridWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gwp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gwp.topMargin = act.dp(8);
        box.addView(gridWrap, gwp);

        final Runnable render = () -> {
            gridWrap.removeAllViews();
            String q = searchBox.getText().toString().trim().toLowerCase(Locale.ROOT);

            // 1. Anycons 语义符号区 (4 列)
            List<Integer> matchedCats = new ArrayList<>();
            for (int c = 1; c < AnyconRenderer.CATEGORY_NAMES.length; c++) {
                String cn = AnyconRenderer.CATEGORY_NAMES[c].toLowerCase(Locale.ROOT);
                String[] py = PinyinEngine.buildSearchKeys(cn);
                if (q.isEmpty() || cn.contains(q) || py[0].contains(q) || py[1].contains(q)) {
                    matchedCats.add(c);
                }
            }
            if (!matchedCats.isEmpty()) {
                act.addSheetSectionHeader(gridWrap, "Anycons 极简语义符号");
                List<View> anyconCells = new ArrayList<>();
                for (final int cat : matchedCats) {
                    Drawable preview = AnyconRenderer.renderByCategory(act, cat, act.dp(40), act.theme);
                    anyconCells.add(makeVisualIconTile(preview, AnyconRenderer.CATEGORY_NAMES[cat], () -> {
                        saveCustomIconSpec(app, "anycon:" + cat, AnyconRenderer.CATEGORY_NAMES[cat]);
                        dismiss.run();
                    }));
                }
                addFourColGrid(gridWrap, anyconCells);
            }

            // 2. 第三方图标包 4 列缩略图区
            if (!packPkg.isEmpty() && !names.isEmpty()) {
                List<String> filtered = new ArrayList<>();
                for (String n : names) {
                    if (q.isEmpty() || n.toLowerCase(Locale.ROOT).contains(q)) {
                        filtered.add(n);
                        if (filtered.size() >= 64) break;
                    }
                }
                if (!filtered.isEmpty()) {
                    act.addSheetSectionHeader(gridWrap, "图标包可选图案 (" + filtered.size() + ")");
                    List<View> cells = new ArrayList<>();
                    for (final String dName : filtered) {
                        View tile = makeVisualIconTile(null, dName, () -> {
                            saveCustomIconSpec(app, packPkg + "|" + dName, dName);
                            dismiss.run();
                        });
                        final ImageView thumb = (ImageView) tile.getTag();
                        AppExecutors.getInstance().computation().execute(() -> {
                            final Drawable d = IconPackManager.loadDrawableByName(act, packPkg, dName);
                            if (d != null) {
                                act.uiHandler.post(() -> thumb.setImageDrawable(d));
                            }
                        });
                        cells.add(tile);
                    }
                    addFourColGrid(gridWrap, cells);
                }
            }
        };

        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { render.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        render.run();
        holder[0] = act.showBottomSheetDialog(box);
    }

    private List<String> getPackDrawablesSafe(String packPkg) {
        IconPackManager.loadPack(act, packPkg);
        return IconPackManager.getSampleDrawableNames(120);
    }

    private void saveCustomIconSpec(MainActivity.AppEntry app, String spec, String toastLabel) {
        try {
            JSONObject ci = getCustomIconsJson();
            ci.put(app.idKey, spec);
            act.prefs.edit().putString(K_CUSTOM_ICONS, ci.toString()).apply();
            invalidateCustomIconsCache();
            app.shapedIcon = null;
            if (act.streamAdapter != null) act.streamAdapter.notifyDataSetChanged();
            Toast.makeText(act, "已更换图标：" + toastLabel, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    private View makeVisualIconTile(Drawable initialIcon, String label, final Runnable onClick) {
        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setBackground(act.theme.sheetTileCard(act.dpUnit, 12));
        cell.setPadding(act.dp(6), act.dp(9), act.dp(6), act.dp(7));

        ImageView iv = new ImageView(act);
        if (initialIcon != null) iv.setImageDrawable(initialIcon);
        cell.addView(iv, new LinearLayout.LayoutParams(act.dp(34), act.dp(34)));

        TextView tv = act.makeText(label, 10.2f, act.theme.textSecondary, false);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, act.dp(4), 0, 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        cell.setTag(iv);
        cell.setOnClickListener(v -> onClick.run());
        return cell;
    }

    private void addFourColGrid(LinearLayout parent, List<View> cells) {
        for (int i = 0; i < cells.size(); i += 4) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = act.dp(6);
            for (int c = 0; c < 4; c++) {
                if (i + c < cells.size()) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    if (c < 3) lp.rightMargin = act.dp(6);
                    row.addView(cells.get(i + c), lp);
                } else {
                    row.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
                }
            }
            parent.addView(row, rlp);
        }
    }
}
