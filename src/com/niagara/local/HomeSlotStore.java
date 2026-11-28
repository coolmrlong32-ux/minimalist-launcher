package com.niagara.local;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 首页混排槽位与稳定文件夹 ID 存储引擎 (v2.10.0)：
 * - 统一表示首页每一项：app:<idKey> | folder:<folderId> | sc:<pkg>|<shortcutId>|<userSerial>；
 * - 首次升级自动将旧版 K_FAVS + K_FOLDERS 无损迁移为混排槽位，同时镜像写入 K_FAVS 保障配置备份兼容；
 * - 文件夹采用稳定 ID（替代易漂移的数组下标），并支持图标风格（2x2 拼图 / 首应用图标 / 矢量类别符号）。
 */
final class HomeSlotStore {

    static final String K_HOME_SLOTS = "home_slots_v1";
    static final String PREFIX_APP = "app:";
    static final String PREFIX_FOLDER = "folder:";
    static final String PREFIX_SHORTCUT = "sc:";

    private static int idSeq = 1;

    private HomeSlotStore() {}

    static boolean isAppSlot(String token) {
        return token != null && token.startsWith(PREFIX_APP) && token.length() > PREFIX_APP.length();
    }

    static boolean isFolderSlot(String token) {
        return token != null && token.startsWith(PREFIX_FOLDER) && token.length() > PREFIX_FOLDER.length();
    }

    static boolean isShortcutSlot(String token) {
        return token != null && token.startsWith(PREFIX_SHORTCUT) && token.length() > PREFIX_SHORTCUT.length();
    }

    static String unwrapAppKey(String token) {
        return isAppSlot(token) ? token.substring(PREFIX_APP.length()) : "";
    }

    static String unwrapFolderId(String token) {
        return isFolderSlot(token) ? token.substring(PREFIX_FOLDER.length()) : "";
    }

    static String makeAppSlot(String idKey) {
        return PREFIX_APP + (idKey == null ? "" : idKey);
    }

    static String makeFolderSlot(String folderId) {
        return PREFIX_FOLDER + (folderId == null ? "" : folderId);
    }

    static String makeShortcutSlot(String pkg, String shortcutId, long userSerial) {
        return PREFIX_SHORTCUT + (pkg == null ? "" : pkg) + "|" + (shortcutId == null ? "" : shortcutId) + "|" + userSerial;
    }

    /** 解析 sc:<pkg>|<shortcutId>|<userSerial> -> {pkg, shortcutId, userSerial}；无效返回 null。 */
    static String[] parseShortcutToken(String token) {
        if (!isShortcutSlot(token)) return null;
        String raw = token.substring(PREFIX_SHORTCUT.length());
        int first = raw.indexOf('|');
        int last = raw.lastIndexOf('|');
        if (first <= 0 || last <= first || last >= raw.length() - 1) return null;
        String pkg = raw.substring(0, first);
        String id = raw.substring(first + 1, last);
        String serial = raw.substring(last + 1);
        if (pkg.isEmpty() || id.isEmpty()) return null;
        return new String[]{pkg, id, serial};
    }

    /** 纯 Java 无损迁移逻辑：将旧版常用列表 + 文件夹 ID 序列合成为统一混排槽位。 */
    static List<String> migrateLegacy(List<String> legacyFavs, List<String> folderIds) {
        Set<String> seen = new LinkedHashSet<>();
        if (legacyFavs != null) {
            for (String fk : legacyFavs) {
                if (fk != null && !fk.isEmpty()) {
                    seen.add(makeAppSlot(fk));
                }
            }
        }
        if (folderIds != null) {
            for (String fid : folderIds) {
                if (fid != null && !fid.isEmpty()) {
                    seen.add(makeFolderSlot(fid));
                }
            }
        }
        return new ArrayList<>(seen);
    }

    static boolean moveSlot(List<String> slots, int fromIdx, int toIdx) {
        if (slots == null || fromIdx < 0 || toIdx < 0
                || fromIdx >= slots.size() || toIdx >= slots.size() || fromIdx == toIdx) {
            return false;
        }
        String item = slots.remove(fromIdx);
        slots.add(toIdx, item);
        return true;
    }

    static boolean addSlotIfAbsent(List<String> slots, String token) {
        if (slots == null || token == null || token.isEmpty() || slots.contains(token)) return false;
        slots.add(token);
        return true;
    }

    static boolean removeSlot(List<String> slots, String token) {
        if (slots == null || token == null) return false;
        return slots.remove(token);
    }

    static List<String> extractAppIdsForLegacyFavs(List<String> slots) {
        List<String> out = new ArrayList<>();
        if (slots == null) return out;
        for (String t : slots) {
            if (isAppSlot(t)) {
                String k = unwrapAppKey(t);
                if (!k.isEmpty() && !out.contains(k)) out.add(k);
            }
        }
        return out;
    }

    static String nextFolderId() {
        return "f_" + System.currentTimeMillis() + "_" + (idSeq++);
    }

    /** 确保所有文件夹 JSON 对象均拥有稳定唯一 id；返回是否发生变更。 */
    static boolean ensureFolderIds(JSONArray folders) {
        if (folders == null) return false;
        boolean changed = false;
        Set<String> used = new HashSet<>();
        for (int i = 0; i < folders.length(); i++) {
            JSONObject fo = folders.optJSONObject(i);
            if (fo == null) continue;
            String id = fo.optString("id", "");
            if (id.isEmpty() || !used.add(id)) {
                id = nextFolderId();
                while (!used.add(id)) id = nextFolderId();
                try {
                    fo.put("id", id);
                    changed = true;
                } catch (Throwable ignored) {}
            }
        }
        return changed;
    }

    static int findFolderIndexById(JSONArray folders, String folderId) {
        if (folders == null || folderId == null || folderId.isEmpty()) return -1;
        for (int i = 0; i < folders.length(); i++) {
            JSONObject fo = folders.optJSONObject(i);
            if (fo != null && folderId.equals(fo.optString("id", ""))) {
                return i;
            }
        }
        return -1;
    }

    static List<String> loadSlots(SharedPreferences prefs, List<String> legacyFavs, JSONArray folders) {
        ensureFolderIds(folders);
        List<String> folderIds = new ArrayList<>();
        Set<String> validFolderIds = new HashSet<>();
        if (folders != null) {
            for (int i = 0; i < folders.length(); i++) {
                JSONObject fo = folders.optJSONObject(i);
                if (fo == null) continue;
                String fid = fo.optString("id", "");
                if (!fid.isEmpty()) {
                    folderIds.add(fid);
                    validFolderIds.add(fid);
                }
            }
        }

        if (prefs == null || !prefs.contains(K_HOME_SLOTS)) {
            List<String> migrated = migrateLegacy(legacyFavs, folderIds);
            if (prefs != null && !migrated.isEmpty()) {
                saveSlots(prefs, migrated, false);
            }
            return migrated;
        }

        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(K_HOME_SLOTS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String tok = arr.optString(i, "");
                if (tok.isEmpty() || !seen.add(tok)) continue;
                if (isFolderSlot(tok) && !validFolderIds.contains(unwrapFolderId(tok))) {
                    continue; // 剔除已删除的失效文件夹引用
                }
                out.add(tok);
            }
        } catch (Throwable ignored) {
            return migrateLegacy(legacyFavs, folderIds);
        }

        // 确保新建或外部导入的文件夹不会遗漏在首页外
        boolean patched = false;
        for (String fid : folderIds) {
            String ft = makeFolderSlot(fid);
            if (seen.add(ft)) {
                out.add(ft);
                patched = true;
            }
        }
        if (patched) {
            saveSlots(prefs, out, false);
        }
        return out;
    }

    static void saveSlots(SharedPreferences prefs, List<String> slots, boolean mirrorLegacyFavs) {
        if (prefs == null) return;
        JSONArray arr = new JSONArray();
        if (slots != null) {
            for (String s : slots) {
                if (s != null && !s.isEmpty()) arr.put(s);
            }
        }
        SharedPreferences.Editor ed = prefs.edit().putString(K_HOME_SLOTS, arr.toString());
        if (mirrorLegacyFavs) {
            List<String> favs = extractAppIdsForLegacyFavs(slots);
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < favs.size(); i++) {
                if (i > 0) joined.append('|');
                joined.append(favs.get(i));
            }
            ed.putString("favs", joined.toString());
        }
        ed.apply();
    }
}
