package com.niagara.local;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 桌面高频配置与 JSON 状态内存缓存中心 (LauncherPrefsStore v3.2.0)：
 * - 为 favs / hidden / recentKeys / aliases / folders / appPopups / customIcons / launchCounts
 *   提供线程安全内存快照，彻底消除列表滚动与冷启动期间反复解析 JSON / 读取 SharedPreferences；
 * - 合并 recordAppLaunch() 原先 3 次独立写盘为单次批量 SharedPreferences.Editor.apply()；
 * - 提供纯逻辑备份 JSON 编解码方法，配合 AppExecutors.diskIO() 消除主线程文件 I/O。
 */
final class LauncherPrefsStore {

    static final String K_FAVS = "favs";
    static final String K_HIDDEN = "hidden";
    static final String K_ALIASES = "aliases";
    static final String K_FOLDERS = "folders";
    static final String K_APP_POPUPS = "app_popups_v1";
    static final String K_LAUNCH_COUNTS = "launch_counts";
    static final String K_RECENT_KEYS = "recent_keys";
    static final String K_SHOW_ICONS = "show_icons";
    static final String K_FAV_CARDS = "fav_cards_v2";
    static final String K_INLINE_NOTIF = "inline_notif";
    static final String K_NOTIF_DISPLAY_MODE = NotificationDisplayPolicy.K_NOTIF_DISPLAY_MODE;
    static final String K_ROW_DENSITY = "row_density";
    static final String K_ICON_SHAPE = "icon_shape";
    static final String K_ICON_PACK = "icon_pack_pkg_v1";
    static final String K_CUSTOM_ICONS = "custom_app_icons_v1";

    private final SharedPreferences prefs;

    private volatile List<String> favsCache;
    private volatile List<String> hiddenListCache;
    private volatile Set<String> hiddenSetCache;
    private volatile List<String> recentKeysCache;
    private volatile Map<String, String> aliasesCache;
    private volatile Map<String, String> customIconsCache;
    private volatile Map<String, List<String>> appPopupsCache;
    private volatile Map<String, Integer> launchCountsCache;
    private volatile JSONArray foldersCache;

    // 滚动热路径高频标量配置缓存
    private volatile boolean showIcons;
    private volatile boolean favCards;
    private volatile boolean inlineNotif;
    private volatile int notifDisplayMode;
    private volatile int rowDensity;
    private volatile int iconShape;
    private volatile String iconPackPkg;

    LauncherPrefsStore(SharedPreferences prefs) {
        this.prefs = prefs;
        refreshScalars();
    }

    SharedPreferences raw() {
        return prefs;
    }

    void refreshScalars() {
        try { showIcons = prefs.getBoolean(K_SHOW_ICONS, true); } catch (Throwable ignored) { showIcons = true; }
        try { favCards = prefs.getBoolean(K_FAV_CARDS, false); } catch (Throwable ignored) { favCards = false; }
        try {
            notifDisplayMode = NotificationDisplayPolicy.clampMode(
                    prefs.getInt(K_NOTIF_DISPLAY_MODE, NotificationDisplayPolicy.MODE_BADGE_ONLY));
        } catch (Throwable ignored) {
            notifDisplayMode = NotificationDisplayPolicy.MODE_BADGE_ONLY;
        }
        inlineNotif = NotificationDisplayPolicy.shouldShowContent(notifDisplayMode);
        try { rowDensity = prefs.getInt(K_ROW_DENSITY, 1); } catch (Throwable ignored) { rowDensity = 1; }
        try { iconShape = prefs.getInt(K_ICON_SHAPE, 0); } catch (Throwable ignored) { iconShape = 0; }
        try {
            String pk = prefs.getString(K_ICON_PACK, "");
            iconPackPkg = pk != null ? pk : "";
        } catch (Throwable ignored) {
            iconPackPkg = "";
        }
    }

    void invalidateAll() {
        favsCache = null;
        hiddenListCache = null;
        hiddenSetCache = null;
        recentKeysCache = null;
        aliasesCache = null;
        customIconsCache = null;
        appPopupsCache = null;
        launchCountsCache = null;
        foldersCache = null;
        refreshScalars();
    }

    boolean isShowIcons() { return showIcons; }
    void setShowIcons(boolean on) {
        showIcons = on;
        prefs.edit().putBoolean(K_SHOW_ICONS, on).apply();
    }

    boolean isFavCards() { return favCards; }
    void setFavCards(boolean on) {
        favCards = on;
        prefs.edit().putBoolean(K_FAV_CARDS, on).apply();
    }

    int getNotifDisplayMode() { return notifDisplayMode; }
    void setNotifDisplayMode(int mode) {
        int clamped = NotificationDisplayPolicy.clampMode(mode);
        notifDisplayMode = clamped;
        boolean preview = NotificationDisplayPolicy.shouldShowContent(clamped);
        inlineNotif = preview;
        prefs.edit()
                .putInt(K_NOTIF_DISPLAY_MODE, clamped)
                .putBoolean(K_INLINE_NOTIF, preview)
                .apply();
    }

    boolean isInlineNotif() { return inlineNotif; }
    void setInlineNotif(boolean on) {
        setNotifDisplayMode(on ? NotificationDisplayPolicy.MODE_PREVIEW : NotificationDisplayPolicy.MODE_BADGE_ONLY);
    }

    int getRowDensity() { return rowDensity; }
    void setRowDensity(int d) {
        rowDensity = d;
        prefs.edit().putInt(K_ROW_DENSITY, d).apply();
    }

    int getIconShape(int maxShapes) {
        return Math.max(0, Math.min(maxShapes - 1, iconShape));
    }
    void setIconShape(int shape) {
        iconShape = shape;
        prefs.edit().putInt(K_ICON_SHAPE, shape).apply();
    }

    String getIconPackPkg() { return iconPackPkg; }
    void setIconPackPkg(String pkg) {
        iconPackPkg = pkg != null ? pkg : "";
        prefs.edit().putString(K_ICON_PACK, iconPackPkg).apply();
    }

    List<String> getFavs() {
        List<String> c = favsCache;
        if (c == null) {
            c = readStringList(K_FAVS);
            favsCache = c;
        }
        return new ArrayList<>(c);
    }

    boolean isFavorite(String idKey) {
        if (idKey == null || idKey.isEmpty()) return false;
        List<String> c = favsCache;
        if (c == null) {
            c = readStringList(K_FAVS);
            favsCache = c;
        }
        return c.contains(idKey);
    }

    void saveFavs(List<String> list) {
        List<String> copy = list == null ? new ArrayList<String>() : new ArrayList<>(list);
        favsCache = copy;
        writeStringList(K_FAVS, copy);
    }

    List<String> getHiddenList() {
        List<String> c = hiddenListCache;
        if (c == null) {
            c = readStringList(K_HIDDEN);
            hiddenListCache = c;
            hiddenSetCache = Collections.unmodifiableSet(new HashSet<>(c));
        }
        return new ArrayList<>(c);
    }

    Set<String> getHiddenSet() {
        Set<String> s = hiddenSetCache;
        if (s == null) {
            List<String> c = readStringList(K_HIDDEN);
            hiddenListCache = c;
            s = Collections.unmodifiableSet(new HashSet<>(c));
            hiddenSetCache = s;
        }
        return s;
    }

    void saveHidden(List<String> list) {
        List<String> copy = list == null ? new ArrayList<String>() : new ArrayList<>(list);
        hiddenListCache = copy;
        hiddenSetCache = Collections.unmodifiableSet(new HashSet<>(copy));
        writeStringList(K_HIDDEN, copy);
    }

    List<String> getRecentKeys() {
        List<String> c = recentKeysCache;
        if (c == null) {
            c = readStringList(K_RECENT_KEYS);
            recentKeysCache = c;
        }
        return new ArrayList<>(c);
    }

    Map<String, String> getAliasesMap() {
        Map<String, String> c = aliasesCache;
        if (c == null) {
            Map<String, String> map = new HashMap<>();
            try {
                JSONObject obj = new JSONObject(prefs.getString(K_ALIASES, "{}"));
                for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                    String k = it.next();
                    String v = obj.optString(k, "").trim();
                    if (!v.isEmpty()) map.put(k, v);
                }
            } catch (Throwable ignored) {}
            c = Collections.unmodifiableMap(map);
            aliasesCache = c;
        }
        return c;
    }

    String getAlias(String idKey) {
        if (idKey == null) return "";
        String v = getAliasesMap().get(idKey);
        return v != null ? v : "";
    }

    void setAlias(String idKey, String alias) {
        if (idKey == null || idKey.isEmpty()) return;
        Map<String, String> next = new HashMap<>(getAliasesMap());
        if (alias == null || alias.trim().isEmpty()) {
            next.remove(idKey);
        } else {
            next.put(idKey, alias.trim());
        }
        aliasesCache = Collections.unmodifiableMap(next);
        JSONObject obj = new JSONObject();
        for (Map.Entry<String, String> e : next.entrySet()) {
            try { obj.put(e.getKey(), e.getValue()); } catch (Throwable ignored) {}
        }
        prefs.edit().putString(K_ALIASES, obj.toString()).apply();
    }

    Map<String, String> getCustomIconsMap() {
        Map<String, String> c = customIconsCache;
        if (c == null) {
            Map<String, String> map = new HashMap<>();
            try {
                JSONObject obj = new JSONObject(prefs.getString(K_CUSTOM_ICONS, "{}"));
                for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                    String k = it.next();
                    String v = obj.optString(k, "");
                    if (!v.isEmpty()) map.put(k, v);
                }
            } catch (Throwable ignored) {}
            c = Collections.unmodifiableMap(map);
            customIconsCache = c;
        }
        return c;
    }

    String getCustomIconSpec(String idKey) {
        if (idKey == null) return "";
        String v = getCustomIconsMap().get(idKey);
        return v != null ? v : "";
    }

    void setCustomIconSpec(String idKey, String spec) {
        if (idKey == null || idKey.isEmpty()) return;
        Map<String, String> next = new HashMap<>(getCustomIconsMap());
        if (spec == null || spec.isEmpty()) next.remove(idKey);
        else next.put(idKey, spec);
        customIconsCache = Collections.unmodifiableMap(next);
        JSONObject obj = new JSONObject();
        for (Map.Entry<String, String> e : next.entrySet()) {
            try { obj.put(e.getKey(), e.getValue()); } catch (Throwable ignored) {}
        }
        prefs.edit().putString(K_CUSTOM_ICONS, obj.toString()).apply();
    }

    JSONArray getFoldersArray() {
        JSONArray c = foldersCache;
        if (c != null) return c;
        try {
            c = new JSONArray(prefs.getString(K_FOLDERS, "[]"));
        } catch (Throwable t) {
            c = new JSONArray();
        }
        foldersCache = c;
        return c;
    }

    void saveFoldersArray(JSONArray arr) {
        JSONArray safe = arr != null ? arr : new JSONArray();
        foldersCache = safe;
        prefs.edit().putString(K_FOLDERS, safe.toString()).apply();
    }

    Map<String, List<String>> getAppPopupsMap() {
        Map<String, List<String>> c = appPopupsCache;
        if (c == null) {
            Map<String, List<String>> map = new HashMap<>();
            try {
                JSONObject obj = new JSONObject(prefs.getString(K_APP_POPUPS, "{}"));
                for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                    String pk = it.next();
                    JSONArray arr = obj.optJSONArray(pk);
                    if (arr == null || arr.length() == 0) continue;
                    List<String> children = new ArrayList<>();
                    for (int i = 0; i < arr.length(); i++) {
                        String ck = arr.optString(i, "");
                        if (!ck.isEmpty() && !children.contains(ck)) children.add(ck);
                    }
                    if (!children.isEmpty()) map.put(pk, Collections.unmodifiableList(children));
                }
            } catch (Throwable ignored) {}
            c = Collections.unmodifiableMap(map);
            appPopupsCache = c;
        }
        return c;
    }

    void invalidateAppPopupsCache() {
        appPopupsCache = null;
    }

    Map<String, Integer> getLaunchCountsMap() {
        Map<String, Integer> c = launchCountsCache;
        if (c == null) {
            Map<String, Integer> map = new HashMap<>();
            try {
                JSONObject obj = new JSONObject(prefs.getString(K_LAUNCH_COUNTS, "{}"));
                for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                    String k = it.next();
                    int v = obj.optInt(k, 0);
                    if (v > 0) map.put(k, v);
                }
            } catch (Throwable ignored) {}
            c = Collections.unmodifiableMap(map);
            launchCountsCache = c;
        }
        return c;
    }

    int getLaunchCount(String idKey) {
        if (idKey == null) return 0;
        Integer v = getLaunchCountsMap().get(idKey);
        return v != null ? v : 0;
    }

    /** 合并启动计数、最近列表与 RecentAppsTracker 为单次批量 SharedPreferences 写盘。 */
    synchronized void recordAppLaunchBatched(String idKey, long nowMs) {
        if (idKey == null || idKey.isEmpty()) return;
        try {
            Map<String, Integer> nextCounts = new HashMap<>(getLaunchCountsMap());
            Integer cur = nextCounts.get(idKey);
            nextCounts.put(idKey, (cur != null ? cur : 0) + 1);
            launchCountsCache = Collections.unmodifiableMap(nextCounts);

            JSONObject countsJson = new JSONObject();
            for (Map.Entry<String, Integer> e : nextCounts.entrySet()) {
                countsJson.put(e.getKey(), e.getValue());
            }

            List<String> recents = getRecentKeys();
            recents.remove(idKey);
            recents.add(0, idKey);
            while (recents.size() > 12) recents.remove(recents.size() - 1);
            recentKeysCache = new ArrayList<>(recents);

            SharedPreferences.Editor ed = prefs.edit();
            ed.putString(K_LAUNCH_COUNTS, countsJson.toString());
            ed.putString(K_RECENT_KEYS, joinPipe(recents));
            RecentAppsTracker.recordLaunchIntoEditor(prefs, ed, idKey, nowMs);
            ed.apply();
        } catch (Throwable ignored) {}
    }

    /** 生成标准备份 JSON 字符串（纯逻辑，可在后台线程执行）。 */
    static String encodeBackupJson(Map<String, ?> allPrefs) throws Exception {
        JSONObject root = new JSONObject();
        root.put("launcher", "NiagaraLocal");
        root.put("version", 324);
        JSONObject pObj = new JSONObject();
        if (allPrefs != null) {
            for (Map.Entry<String, ?> entry : allPrefs.entrySet()) {
                Object v = entry.getValue();
                if (v == null) continue;
                JSONObject node = new JSONObject();
                node.put("t", v instanceof Boolean ? "b"
                        : v instanceof Integer ? "i"
                        : v instanceof Float ? "f"
                        : v instanceof Long ? "l" : "s");
                node.put("v", v instanceof Float ? (double) (Float) v : v);
                pObj.put(entry.getKey(), node);
            }
        }
        root.put("prefs", pObj);
        return root.toString(2);
    }

    /** 将备份 JSON 字符串应用至 SharedPreferences 并刷新内存缓存。 */
    void applyBackupJson(String jsonText) throws Exception {
        JSONObject root = new JSONObject(jsonText);
        JSONObject pObj = root.getJSONObject("prefs");
        SharedPreferences.Editor ed = prefs.edit().clear();
        for (Iterator<String> it = pObj.keys(); it.hasNext(); ) {
            String k = it.next();
            JSONObject node = pObj.getJSONObject(k);
            String t = node.getString("t");
            if ("b".equals(t)) ed.putBoolean(k, node.getBoolean("v"));
            else if ("i".equals(t)) ed.putInt(k, node.getInt("v"));
            else if ("f".equals(t)) ed.putFloat(k, (float) node.getDouble("v"));
            else if ("l".equals(t)) ed.putLong(k, node.getLong("v"));
            else ed.putString(k, node.getString("v"));
        }
        ed.commit();
        invalidateAll();
    }

    private List<String> readStringList(String key) {
        String raw = prefs.getString(key, "");
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            out.addAll(Arrays.asList(raw.split("\\|")));
        }
        return out;
    }

    private void writeStringList(String key, List<String> list) {
        prefs.edit().putString(key, joinPipe(list)).apply();
    }

    private static String joinPipe(List<String> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append('|');
            sb.append(list.get(i));
        }
        return sb.toString();
    }
}
