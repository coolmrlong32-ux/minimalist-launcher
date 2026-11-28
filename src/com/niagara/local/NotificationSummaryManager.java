package com.niagara.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 通知摘要批量收纳与隐私脱敏引擎 (NotificationSummaryManager v2.11.0)：
 * - 支持将非即时高优先级通知批量拦截并收纳至首页可折叠摘要胶囊，减少打扰；
 * - 通话、闹钟、导航、媒体控制及实时即时通讯应用自动豁免（并支持用户自定义白名单与投递时段）；
 * - 支持针对敏感应用开启首页/Pop-up 内容脱敏，仅保留未读提示圆点，不泄露原文内容。
 */
final class NotificationSummaryManager {

    static final String PREF_FILE = "niagara_local";
    static final String K_SUMMARY_ENABLED = "notif_summary_enabled_v1";
    static final String K_SUMMARY_HOURS = "notif_summary_hours_v1";
    static final String K_SUMMARY_WHITELIST = "notif_summary_whitelist_v1";
    static final String K_PRIVATE_PKGS = "notif_private_pkgs_v1";
    private static final String K_SUMMARY_ITEMS = "notif_summary_items_v1";

    private static final int MAX_STORED_ITEMS = 60;

    static final class BatchedNotif {
        final String pkg;
        final String title;
        final String text;
        final long postTime;

        BatchedNotif(String pkg, String title, String text, long postTime) {
            this.pkg = pkg == null ? "" : pkg;
            this.title = title == null ? "" : title;
            this.text = text == null ? "" : text;
            this.postTime = postTime;
        }
    }

    private NotificationSummaryManager() {}

    /**
     * 纯 Java 判定一条通知是否应当进入批量收纳摘要队列（不依赖任何 Android framework 类，供单测直接覆盖）。
     */
    static boolean shouldBatch(boolean enabled,
                               boolean isClearable,
                               boolean isOngoing,
                               String category,
                               String pkg,
                               Set<String> whitelist) {
        if (!enabled || !isClearable || isOngoing) return false;
        if (pkg == null || pkg.isEmpty()) return false;
        if ("com.niagara.local".equals(pkg) || "com.niagara.loca2".equals(pkg)) return false;
        if (whitelist != null && whitelist.contains(pkg)) return false;
        if ("call".equals(category)
                || "alarm".equals(category)
                || "transport".equals(category)
                || "navigation".equals(category)
                || "msg".equals(category)
                || "err".equals(category)
                || "progress".equals(category)
                || "sys".equals(category)) {
            return false;
        }
        return true;
    }

    /** 解析逗号分隔的投递小时列表（合法范围 0..23，升序去重；无效则回退 {9, 13, 19}）。 */
    static int[] parseDeliveryHours(String csv) {
        Set<Integer> set = new HashSet<>();
        if (csv != null) {
            String[] parts = csv.split("[,\\s]+");
            for (String p : parts) {
                if (p == null || p.isEmpty()) continue;
                try {
                    int h = Integer.parseInt(p.trim());
                    if (h >= 0 && h <= 23) set.add(h);
                } catch (NumberFormatException ignored) {}
            }
        }
        if (set.isEmpty()) return new int[]{9, 13, 19};
        int[] out = new int[set.size()];
        int i = 0;
        for (int h : set) out[i++] = h;
        Arrays.sort(out);
        return out;
    }

    /** 根据当前小时（0..23）计算下一个摘要投递时段（跨日自动回卷到首个时段）。 */
    static int nextDeliveryHour(int currentHour, int[] sortedHours) {
        if (sortedHours == null || sortedHours.length == 0) return 9;
        int cur = ((currentHour % 24) + 24) % 24;
        for (int h : sortedHours) {
            if (h > cur) return h;
        }
        return sortedHours[0];
    }

    /** 对隐私脱敏应用隐藏正文与标题，仅显示计数提醒；非敏感应用保留标准摘要格式。 */
    static String maskIfPrivate(String pkg, Set<String> privatePkgs, String title, String text, int count) {
        int safeCount = Math.max(1, count);
        if (pkg != null && privatePkgs != null && privatePkgs.contains(pkg)) {
            return "收到 " + safeCount + " 条新消息（已隐藏内容）";
        }
        String t = title == null ? "" : title.trim();
        String b = text == null ? "" : text.trim();
        String base;
        if (!t.isEmpty() && !b.isEmpty()) base = t + "：" + b;
        else base = t.isEmpty() ? b : t;
        if (safeCount > 1) {
            return base.isEmpty() ? (safeCount + " 条未读通知") : (base + " · +" + (safeCount - 1));
        }
        return base;
    }

    // ---------- 运行期持久化与服务联动 ----------

    static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        return sp.getBoolean(K_SUMMARY_ENABLED, false);
    }

    static Set<String> getEffectiveWhitelist(Context ctx) {
        Set<String> out = new HashSet<>();
        out.add("com.tencent.mm");
        out.add("com.eg.android.AlipayGphone");
        out.add("com.android.mms");
        out.add("com.android.dialer");
        out.add("com.android.incallui");
        out.add("com.android.deskclock");
        out.add("com.android.calendar");
        if (ctx == null) return out;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        String raw = sp.getString(K_SUMMARY_WHITELIST, "");
        if (!raw.isEmpty()) {
            for (String p : raw.split("\\|")) {
                if (!p.isEmpty()) out.add(p);
            }
        }
        String favsRaw = sp.getString("favs", "");
        if (!favsRaw.isEmpty()) {
            for (String fk : favsRaw.split("\\|")) {
                int slash = fk.indexOf('/');
                if (slash > 0) out.add(fk.substring(0, slash));
            }
        }
        return out;
    }

    static Set<String> getPrivatePackages(Context ctx) {
        if (ctx == null) return Collections.emptySet();
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        String raw = sp.getString(K_PRIVATE_PKGS, "");
        if (raw.isEmpty()) return Collections.emptySet();
        Set<String> out = new LinkedHashSet<>();
        for (String p : raw.split("\\|")) {
            if (!p.isEmpty()) out.add(p);
        }
        return out;
    }

    static boolean isPackagePrivate(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return false;
        return getPrivatePackages(ctx).contains(pkg);
    }

    static void setPrivatePackages(Context ctx, Set<String> pkgs) {
        if (ctx == null) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        if (pkgs == null || pkgs.isEmpty()) {
            sp.edit().remove(K_PRIVATE_PKGS).apply();
        } else {
            sp.edit().putString(K_PRIVATE_PKGS, TextUtils.join("|", pkgs)).apply();
        }
    }

    static synchronized void recordBatched(Context ctx, String pkg, String title, String text, long postTime) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return;
        List<BatchedNotif> list = new ArrayList<>(getBatchedItems(ctx));
        list.add(0, new BatchedNotif(pkg, title, text, postTime > 0 ? postTime : System.currentTimeMillis()));
        if (list.size() > MAX_STORED_ITEMS) {
            list = new ArrayList<>(list.subList(0, MAX_STORED_ITEMS));
        }
        saveBatchedItems(ctx, list);
    }

    static synchronized List<BatchedNotif> getBatchedItems(Context ctx) {
        if (ctx == null) return Collections.emptyList();
        SharedPreferences sp = ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
        String raw = sp.getString(K_SUMMARY_ITEMS, "[]");
        List<BatchedNotif> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String pkg = o.optString("p", "");
                if (pkg.isEmpty()) continue;
                out.add(new BatchedNotif(pkg, o.optString("t", ""), o.optString("x", ""), o.optLong("ts", 0L)));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    static synchronized int getBatchedCount(Context ctx) {
        return getBatchedItems(ctx).size();
    }

    static synchronized void clearAll(Context ctx) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .edit().putString(K_SUMMARY_ITEMS, "[]").apply();
    }

    static synchronized void clearPackage(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return;
        List<BatchedNotif> cur = getBatchedItems(ctx);
        List<BatchedNotif> next = new ArrayList<>();
        for (BatchedNotif b : cur) {
            if (!pkg.equals(b.pkg)) next.add(b);
        }
        saveBatchedItems(ctx, next);
    }

    private static void saveBatchedItems(Context ctx, List<BatchedNotif> list) {
        JSONArray arr = new JSONArray();
        for (BatchedNotif b : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("p", b.pkg);
                o.put("t", b.title);
                o.put("x", b.text);
                o.put("ts", b.postTime);
                arr.put(o);
            } catch (Throwable ignored) {}
        }
        ctx.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .edit().putString(K_SUMMARY_ITEMS, arr.toString()).apply();
    }
}
