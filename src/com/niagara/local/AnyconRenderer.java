package com.niagara.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import java.util.Locale;

/**
 * Niagara Anycons 极简语义矢量图标引擎 (AnyconRenderer v3.0.0)：
 * - 零外部图标包依赖，按应用包名与名称语义自动归入 20 类极简线条符号；
 * - resolveCategory(pkg, label) 为纯 Java 实现，无任何 Android Stub 依赖，直接覆盖 JVM 单元测试。
 */
final class AnyconRenderer {

    static final int CAT_DEFAULT = 0;
    static final int CAT_CHAT = 1;
    static final int CAT_BROWSER = 2;
    static final int CAT_CAMERA = 3;
    static final int CAT_PHOTOS = 4;
    static final int CAT_MUSIC = 5;
    static final int CAT_VIDEO = 6;
    static final int CAT_MAPS = 7;
    static final int CAT_SHOPPING = 8;
    static final int CAT_FINANCE = 9;
    static final int CAT_MAIL = 10;
    static final int CAT_CALENDAR = 11;
    static final int CAT_CLOCK = 12;
    static final int CAT_PHONE = 13;
    static final int CAT_NOTES = 14;
    static final int CAT_FILES = 15;
    static final int CAT_SETTINGS = 16;
    static final int CAT_NEWS = 17;
    static final int CAT_GAMES = 18;
    static final int CAT_SOCIAL = 19;

    static final String[] CATEGORY_NAMES = {
            "默认极简方块", "聊天通讯", "网页浏览", "相机摄影", "相册图库",
            "音乐音频", "视频影音", "地图出行", "购物外卖", "金融支付",
            "电子邮件", "日历日程", "时钟闹铃", "电话短信", "笔记待办",
            "文件管理", "系统设置", "新闻阅读", "游戏娱乐", "社交社区"
    };

    private AnyconRenderer() {}

    static int resolveCategory(String pkg, String label) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        String l = label == null ? "" : label.toLowerCase(Locale.ROOT);
        String c = p + " " + l;

        if (containsAny(c, "wechat", "tencent.mm", "whatsapp", "telegram", "signal", "slack",
                "discord", "dingtalk", "feishu", "lark", "wework", "tencent.mobileqq", "微信", "钉钉", "飞书", "企业微信", "qq")) {
            return CAT_CHAT;
        }
        if (containsAny(c, "dialer", "telecom", "incallui", "mms", "messaging", "contacts", "电话", "拨号", "联系人", "短信", "信息")) {
            return CAT_PHONE;
        }
        if (containsAny(c, "browser", "chrome", "brave", "firefox", "edge", "via", "quark", "ucmobile", "opera", "浏览器", "夸克")) {
            return CAT_BROWSER;
        }
        if (containsAny(c, "camera", "gcam", "相机", "拍照")) {
            return CAT_CAMERA;
        }
        if (containsAny(c, "gallery", "photos", "album", "相册", "图库")) {
            return CAT_PHOTOS;
        }
        if (containsAny(c, "music", "netease.cloudmusic", "qqmusic", "spotify", "kugou", "kuwo",
                "ximalaya", "podcast", "audio", "音乐", "网易云", "喜马拉雅", "播客", "酷狗", "酷我")) {
            return CAT_MUSIC;
        }
        if (containsAny(c, "youtube", "bilibili", "youku", "iqiyi", "qqlive", "douyin", "tiktok",
                "kuaishou", "netflix", "video", "视频", "哔哩", "抖音", "快手", "爱奇艺", "腾讯视频")) {
            return CAT_VIDEO;
        }
        if (containsAny(c, "maps", "autonavi", "minimap", "baidumap", "uber", "didi", "sdu.didi",
                "导航", "地图", "高德", "滴滴", "出行", "铁路", "12306")) {
            return CAT_MAPS;
        }
        if (containsAny(c, "alipay", "wallet", "bank", "cmb", "icbc", "ccb", "unionpay", "paypal",
                "支付宝", "银行", "钱包", "理财", "证券")) {
            return CAT_FINANCE;
        }
        if (containsAny(c, "taobao", "tmall", "jingdong", "pinduoduo", "meituan", "eleme", "amazon",
                "shop", "store", "淘宝", "京东", "拼多多", "美团", "饿了么", "购物", "外卖", "盒马")) {
            return CAT_SHOPPING;
        }
        if (containsAny(c, "mail", "gmail", "outlook", "foxmail", "邮箱", "邮件")) {
            return CAT_MAIL;
        }
        if (containsAny(c, "calendar", "schedule", "日历", "日程")) {
            return CAT_CALENDAR;
        }
        if (containsAny(c, "deskclock", "clock", "alarm", "timer", "时钟", "闹钟")) {
            return CAT_CLOCK;
        }
        if (containsAny(c, "note", "keep", "notion", "obsidian", "todo", "onenote", "ticktick",
                "便签", "备忘", "笔记", "清单", "待办")) {
            return CAT_NOTES;
        }
        if (containsAny(c, "files", "filemanager", "documentsui", "explorer", "pan", "cloud", "drive",
                "文件", "网盘", "云盘")) {
            return CAT_FILES;
        }
        if (containsAny(c, "settings", "systemui", "packageinstaller", "设置", "控制中心")) {
            return CAT_SETTINGS;
        }
        if (containsAny(c, "news", "rss", "feedly", "toutiao", "zhihu", "kindle", "weread", "reader",
                "阅读", "知乎", "头条", "新闻", "微信读书")) {
            return CAT_NEWS;
        }
        if (containsAny(c, "game", "steam", "taptap", "genshin", "mihoyo", "pubg", "游戏", "王者", "原神")) {
            return CAT_GAMES;
        }
        if (containsAny(c, "weibo", "xiaohongshu", "xhs", "reddit", "twitter", "instagram", "facebook",
                "threads", "douban", "微博", "小红书", "豆瓣", "贴吧")) {
            return CAT_SOCIAL;
        }
        return CAT_DEFAULT;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    static Drawable renderAnycon(Context ctx, String pkg, String label, int size, AuroraTheme theme) {
        return renderByCategory(ctx, resolveCategory(pkg, label), size, theme);
    }

    static Drawable renderByCategory(Context ctx, int cat, int size, AuroraTheme theme) {
        int s = Math.max(64, size);
        Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);

        float pad = s * 0.04f;
        RectF bgRect = new RectF(pad, pad, s - pad, s - pad);
        float radius = s * 0.28f;

        Paint bgP = new Paint(Paint.ANTI_ALIAS_FLAG);
        int bgCol = theme.isLight
                ? AuroraTheme.blendColors(0xFFFDFEFE, theme.accent, 0.14f)
                : AuroraTheme.blendColors(0xFF181F2E, theme.accent, 0.22f);
        bgP.setColor(bgCol);
        cv.drawRoundRect(bgRect, radius, radius, bgP);

        Paint rimP = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimP.setStyle(Paint.Style.STROKE);
        rimP.setStrokeWidth(Math.max(1.2f, s * 0.025f));
        rimP.setColor((theme.accent & 0x00FFFFFF) | (theme.isLight ? 0x36000000 : 0x48000000));
        cv.drawRoundRect(bgRect, radius, radius, rimP);

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(theme.accent);
        stroke.setStrokeWidth(Math.max(2.0f, s * 0.072f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);

        float cx = s * 0.5f, cy = s * 0.5f, u = s * 0.23f;
        drawCategoryGlyph(cv, cx, cy, u, cat, stroke);
        return new BitmapDrawable(ctx.getResources(), bmp);
    }

    private static void drawCategoryGlyph(Canvas cv, float cx, float cy, float u, int cat, Paint p) {
        Path path = new Path();
        switch (cat) {
            case CAT_CHAT:
                cv.drawRoundRect(cx - u, cy - u * 0.78f, cx + u, cy + u * 0.62f, u * 0.42f, u * 0.42f, p);
                path.moveTo(cx - u * 0.36f, cy + u * 0.62f);
                path.lineTo(cx - u * 0.64f, cy + u * 1.02f);
                path.lineTo(cx + u * 0.06f, cy + u * 0.62f);
                cv.drawPath(path, p);
                break;
            case CAT_BROWSER:
                cv.drawCircle(cx, cy, u, p);
                cv.drawOval(cx - u * 0.46f, cy - u, cx + u * 0.46f, cy + u, p);
                cv.drawLine(cx - u, cy, cx + u, cy, p);
                break;
            case CAT_CAMERA:
                cv.drawRoundRect(cx - u, cy - u * 0.66f, cx + u, cy + u * 0.82f, u * 0.25f, u * 0.25f, p);
                cv.drawCircle(cx, cy + u * 0.08f, u * 0.40f, p);
                cv.drawLine(cx - u * 0.35f, cy - u * 0.86f, cx + u * 0.35f, cy - u * 0.86f, p);
                break;
            case CAT_PHOTOS:
                cv.drawRoundRect(cx - u, cy - u * 0.82f, cx + u, cy + u * 0.82f, u * 0.24f, u * 0.24f, p);
                path.moveTo(cx - u * 0.78f, cy + u * 0.52f);
                path.lineTo(cx - u * 0.18f, cy - u * 0.10f);
                path.lineTo(cx + u * 0.20f, cy + u * 0.30f);
                path.lineTo(cx + u * 0.52f, cy - u * 0.02f);
                path.lineTo(cx + u * 0.82f, cy + u * 0.52f);
                cv.drawPath(path, p);
                break;
            case CAT_MUSIC:
                path.moveTo(cx - u * 0.12f, cy + u * 0.56f);
                path.lineTo(cx - u * 0.12f, cy - u * 0.86f);
                path.lineTo(cx + u * 0.68f, cy - u * 0.60f);
                cv.drawPath(path, p);
                cv.drawCircle(cx - u * 0.42f, cy + u * 0.56f, u * 0.32f, p);
                break;
            case CAT_VIDEO:
                cv.drawCircle(cx, cy, u, p);
                path.moveTo(cx - u * 0.28f, cy - u * 0.44f);
                path.lineTo(cx + u * 0.50f, cy);
                path.lineTo(cx - u * 0.28f, cy + u * 0.44f);
                path.close();
                cv.drawPath(path, p);
                break;
            case CAT_MAPS:
                cv.drawCircle(cx, cy - u * 0.18f, u * 0.66f, p);
                cv.drawCircle(cx, cy - u * 0.18f, u * 0.22f, p);
                path.moveTo(cx - u * 0.52f, cy + u * 0.22f);
                path.lineTo(cx, cy + u * 0.96f);
                path.lineTo(cx + u * 0.52f, cy + u * 0.22f);
                cv.drawPath(path, p);
                break;
            case CAT_SHOPPING:
                cv.drawRoundRect(cx - u * 0.85f, cy - u * 0.42f, cx + u * 0.85f, cy + u * 0.90f, u * 0.22f, u * 0.22f, p);
                cv.drawArc(cx - u * 0.44f, cy - u * 0.96f, cx + u * 0.44f, cy - u * 0.08f, 180f, 180f, false, p);
                break;
            case CAT_FINANCE:
                cv.drawRoundRect(cx - u, cy - u * 0.68f, cx + u, cy + u * 0.68f, u * 0.22f, u * 0.22f, p);
                cv.drawLine(cx - u, cy - u * 0.16f, cx + u, cy - u * 0.16f, p);
                cv.drawLine(cx - u * 0.55f, cy + u * 0.32f, cx - u * 0.05f, cy + u * 0.32f, p);
                break;
            case CAT_MAIL:
                cv.drawRoundRect(cx - u, cy - u * 0.68f, cx + u, cy + u * 0.68f, u * 0.22f, u * 0.22f, p);
                path.moveTo(cx - u * 0.90f, cy - u * 0.52f);
                path.lineTo(cx, cy + u * 0.16f);
                path.lineTo(cx + u * 0.90f, cy - u * 0.52f);
                cv.drawPath(path, p);
                break;
            case CAT_CALENDAR:
                cv.drawRoundRect(cx - u * 0.88f, cy - u * 0.68f, cx + u * 0.88f, cy + u * 0.86f, u * 0.22f, u * 0.22f, p);
                cv.drawLine(cx - u * 0.88f, cy - u * 0.18f, cx + u * 0.88f, cy - u * 0.18f, p);
                cv.drawLine(cx - u * 0.44f, cy - u * 0.94f, cx - u * 0.44f, cy - u * 0.54f, p);
                cv.drawLine(cx + u * 0.44f, cy - u * 0.94f, cx + u * 0.44f, cy - u * 0.54f, p);
                break;
            case CAT_CLOCK:
                cv.drawCircle(cx, cy, u * 0.95f, p);
                path.moveTo(cx, cy - u * 0.48f);
                path.lineTo(cx, cy);
                path.lineTo(cx + u * 0.40f, cy + u * 0.24f);
                cv.drawPath(path, p);
                break;
            case CAT_PHONE:
                path.moveTo(cx - u * 0.72f, cy - u * 0.68f);
                path.quadTo(cx - u * 0.88f, cy + u * 0.64f, cx + u * 0.68f, cy + u * 0.72f);
                path.lineTo(cx + u * 0.72f, cy + u * 0.34f);
                path.lineTo(cx + u * 0.28f, cy + u * 0.28f);
                path.moveTo(cx - u * 0.72f, cy - u * 0.68f);
                path.lineTo(cx - u * 0.34f, cy - u * 0.72f);
                cv.drawPath(path, p);
                break;
            case CAT_NOTES:
                cv.drawRoundRect(cx - u * 0.80f, cy - u * 0.90f, cx + u * 0.80f, cy + u * 0.90f, u * 0.22f, u * 0.22f, p);
                cv.drawLine(cx - u * 0.42f, cy - u * 0.34f, cx + u * 0.42f, cy - u * 0.34f, p);
                cv.drawLine(cx - u * 0.42f, cy + u * 0.04f, cx + u * 0.42f, cy + u * 0.04f, p);
                cv.drawLine(cx - u * 0.42f, cy + u * 0.42f, cx + u * 0.14f, cy + u * 0.42f, p);
                break;
            case CAT_FILES:
                path.moveTo(cx - u * 0.90f, cy - u * 0.38f);
                path.lineTo(cx - u * 0.90f, cy - u * 0.74f);
                path.lineTo(cx - u * 0.15f, cy - u * 0.74f);
                path.lineTo(cx + u * 0.08f, cy - u * 0.42f);
                path.lineTo(cx + u * 0.90f, cy - u * 0.42f);
                path.lineTo(cx + u * 0.90f, cy + u * 0.78f);
                path.lineTo(cx - u * 0.90f, cy + u * 0.78f);
                path.close();
                cv.drawPath(path, p);
                break;
            case CAT_SETTINGS:
                cv.drawCircle(cx, cy, u * 0.38f, p);
                cv.drawCircle(cx, cy, u * 0.84f, p);
                break;
            case CAT_NEWS:
                cv.drawRoundRect(cx - u * 0.88f, cy - u * 0.78f, cx + u * 0.88f, cy + u * 0.78f, u * 0.20f, u * 0.20f, p);
                cv.drawLine(cx, cy - u * 0.74f, cx, cy + u * 0.74f, p);
                cv.drawLine(cx - u * 0.56f, cy - u * 0.20f, cx - u * 0.22f, cy - u * 0.20f, p);
                cv.drawLine(cx + u * 0.22f, cy + u * 0.20f, cx + u * 0.56f, cy + u * 0.20f, p);
                break;
            case CAT_GAMES:
                cv.drawRoundRect(cx - u, cy - u * 0.52f, cx + u, cy + u * 0.56f, u * 0.48f, u * 0.48f, p);
                cv.drawLine(cx - u * 0.54f, cy, cx - u * 0.16f, cy, p);
                cv.drawLine(cx - u * 0.35f, cy - u * 0.19f, cx - u * 0.35f, cy + u * 0.19f, p);
                cv.drawCircle(cx + u * 0.44f, cy - u * 0.04f, u * 0.12f, p);
                break;
            case CAT_SOCIAL:
                cv.drawCircle(cx, cy, u * 0.92f, p);
                cv.drawLine(cx - u * 0.36f, cy - u * 0.60f, cx - u * 0.36f, cy + u * 0.60f, p);
                cv.drawLine(cx + u * 0.36f, cy - u * 0.60f, cx + u * 0.36f, cy + u * 0.60f, p);
                cv.drawLine(cx - u * 0.60f, cy, cx + u * 0.60f, cy, p);
                break;
            default:
                cv.drawRoundRect(cx - u * 0.78f, cy - u * 0.78f, cx + u * 0.78f, cy + u * 0.78f, u * 0.36f, u * 0.36f, p);
                cv.drawCircle(cx, cy, u * 0.22f, p);
                break;
        }
    }
}
