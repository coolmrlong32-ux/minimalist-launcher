package com.niagara.local;

import android.app.ActivityOptions;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 应用仓库、快捷方式与文件夹/常用槽位数据中心 (AppRepository v3.0.0)：
 * - 异步扫描已安装应用、分身档案、系统固化快捷方式、WebAPK 与通用用户网页快捷方式 (`web_shortcuts_v1`)；
 * - 移除硬编码“反重力”注入，提供通用「添加网页快捷方式」功能；
 * - 统一托管常用应用筛选/排序、弹出式文件夹 CRUD、App Pop-up 子集合与隐藏/重命名配置。
 */
final class AppRepository {

    static final String K_WEB_SHORTCUTS = "web_shortcuts_v1";
    static final String K_FAVS = "favs";
    static final String K_HIDDEN = "hidden";
    static final String K_ALIASES = "aliases";
    static final String K_FOLDERS = "folders";
    static final String K_APP_POPUPS = "app_popups_v1";
    static final String K_LAUNCH_COUNTS = "launch_counts";
    static final String K_RECENT_KEYS = "recent_keys";

    static final class WebShortcutItem {
        final String id;
        final String name;
        final String url;
        final String pkg;

        WebShortcutItem(String id, String name, String url, String pkg) {
            this.id = id;
            this.name = name;
            this.url = url;
            this.pkg = pkg;
        }
    }

    private final MainActivity act;
    final List<MainActivity.AppEntry> allApps = new ArrayList<>();
    final Map<String, MainActivity.AppEntry> appByKeyMap = new HashMap<>();
    final List<MainActivity.ShortcutSearchEntry> cachedShortcuts = new ArrayList<>();
    final Map<UserHandle, Long> serialCache = new ConcurrentHashMap<>();
    final Map<Long, UserHandle> userCache = new ConcurrentHashMap<>();
    final Map<String, ShortcutInfo> pinnedShortcutMap = new HashMap<>();
    private final Object launchStatsLock = new Object();

    MainActivity.AppEntry virtualSettingsApp;
    JSONArray cachedFoldersArray = null;
    JSONObject cachedLaunchCountsJson = null;
    private Map<String, List<String>> appPopupsCache = null;

    boolean isLoadingApps = false;
    boolean pendingReloadApps = false;

    AppRepository(MainActivity act) {
        this.act = act;
    }

    long getUserSerial(UserHandle u) {
        Long s = serialCache.get(u);
        if (s == null && act.userManager != null) {
            s = act.userManager.getSerialNumberForUser(u);
            serialCache.put(u, s);
            userCache.put(s, u);
        }
        return s != null ? s : 0L;
    }

    UserHandle getUserBySerial(long serial) {
        UserHandle u = userCache.get(serial);
        if (u == null && act.userManager != null) {
            u = act.userManager.getUserForSerialNumber(serial);
            if (u != null) {
                userCache.put(serial, u);
                serialCache.put(u, serial);
            }
        }
        return u;
    }

    void assignAppSearchKeys(MainActivity.AppEntry a) {
        if (a == null) return;
        String[] keys = PinyinEngine.buildExpandedSearchKeys(a.label);
        a.fullPy = keys[0];
        a.iniPy = keys[1];
        a.t9Digits = keys[2];
        a.altFullPy = keys[3];
        a.altIniPy = keys[4];
        a.groupChar = PinyinEngine.groupLetter(a.label);
    }

    MainActivity.AppEntry createSettingsAppEntry() {
        MainActivity.AppEntry a = buildAppEntry(
                new ComponentName(act, MainActivity.class), Process.myUserHandle(), "流光桌面设置");
        a.idKey = "__niagara_settings__";
        a.label = "流光桌面设置";
        a.rawIcon = act.getDrawable(android.R.drawable.sym_def_app_icon);
        return a;
    }

    MainActivity.AppEntry buildAppEntry(ComponentName comp, UserHandle user, String rawLabel) {
        MainActivity.AppEntry a = new MainActivity.AppEntry();
        a.component = comp;
        a.user = user;
        a.userSerial = getUserSerial(user);
        a.isClone = !user.equals(Process.myUserHandle());
        a.idKey = comp.flattenToShortString() + "@" + a.userSerial;
        a.rawLabel = rawLabel;

        String customAlias = getAliasesJson().optString(a.idKey, "");
        if (!customAlias.isEmpty()) {
            a.label = customAlias;
        } else {
            a.label = a.isClone ? (rawLabel + " ²") : rawLabel;
        }
        assignAppSearchKeys(a);
        return a;
    }

    private MainActivity.AppEntry buildShortcutAppEntry(ShortcutInfo sc, UserHandle user) {
        if (sc == null) return null;
        CharSequence raw = sc.getShortLabel();
        if (raw == null || raw.length() == 0) raw = sc.getLongLabel();
        if (raw == null || raw.length() == 0) raw = sc.getId();
        String name = raw.toString().trim();
        MainActivity.AppEntry a = new MainActivity.AppEntry();
        a.component = sc.getActivity() != null ? sc.getActivity() : new ComponentName(sc.getPackage(), sc.getId());
        a.user = user;
        a.userSerial = getUserSerial(user);
        a.isClone = false;
        a.isShortcut = true;
        a.shortcutInfo = sc;
        a.idKey = "shortcut:" + sc.getPackage() + ":" + sc.getId() + "@" + a.userSerial;
        a.rawLabel = name;
        a.label = name;
        assignAppSearchKeys(a);
        try {
            int dpi = act.getResources().getDisplayMetrics().densityDpi;
            Drawable d = null;
            try {
                d = act.launcherApps.getShortcutIconDrawable(sc, dpi);
            } catch (Throwable ignored) {}
            if (d == null) {
                try {
                    d = act.launcherApps.getShortcutBadgedIconDrawable(sc, dpi);
                } catch (Throwable ignored) {}
            }
            if (name.contains("反重力")) {
                d = act.iconRenderer.createAntiGravityDrawable();
            }
            a.rawIcon = d;
        } catch (Throwable ignored) {}
        act.iconRenderer.getShapedIcon(a);
        return a;
    }

    // ---------- 通用网页快捷方式 (`web_shortcuts_v1`) ----------

    List<WebShortcutItem> loadWebShortcuts() {
        List<WebShortcutItem> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(act.prefs.getString(K_WEB_SHORTCUTS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                String name = o.optString("name", "").trim();
                String url = o.optString("url", "").trim();
                String pkg = o.optString("pkg", "").trim();
                if (id.isEmpty()) id = "ws_" + i + "_" + name.hashCode();
                if (!name.isEmpty() && !url.isEmpty()) {
                    out.add(new WebShortcutItem(id, name, url, pkg));
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void saveWebShortcuts(List<WebShortcutItem> items) {
        JSONArray arr = new JSONArray();
        for (WebShortcutItem item : items) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", item.id);
                o.put("name", item.name);
                o.put("url", item.url);
                o.put("pkg", item.pkg);
                arr.put(o);
            } catch (Throwable ignored) {}
        }
        act.prefs.edit().putString(K_WEB_SHORTCUTS, arr.toString()).apply();
    }

    MainActivity.AppEntry buildWebShortcutAppEntry(String id, String name, String uri, String pkg) {
        MainActivity.AppEntry a = new MainActivity.AppEntry();
        a.user = Process.myUserHandle();
        a.userSerial = getUserSerial(a.user);
        a.isClone = false;
        a.isShortcut = true;

        Intent targetIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        if (pkg != null && !pkg.isEmpty()) targetIntent.setPackage(pkg);
        targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        targetIntent.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
        targetIntent.putExtra("org.chromium.chrome.browser.webapp_url", uri);
        targetIntent.putExtra("org.chromium.chrome.browser.webapp_id", uri);
        targetIntent.putExtra("org.chromium.chrome.browser.webapp_title", name);
        targetIntent.putExtra("org.chromium.chrome.browser.webapp_display_mode", 1);
        targetIntent.putExtra("org.chromium.chrome.browser.theme_color", 0xFF18181B);
        Bundle cctBundle = new Bundle();
        cctBundle.putBinder("android.support.customtabs.extra.SESSION", null);
        cctBundle.putBinder("androidx.browser.customtabs.extra.SESSION", null);
        targetIntent.putExtras(cctBundle);
        targetIntent.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", 0xFF18181B);
        targetIntent.putExtra("androidx.browser.customtabs.extra.TOOLBAR_COLOR", 0xFF18181B);
        targetIntent.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        targetIntent.putExtra("android.support.customtabs.extra.ENABLE_URLBAR_HIDING", true);

        a.shortcutIntent = targetIntent;
        a.component = new ComponentName(
                pkg != null && !pkg.isEmpty() ? pkg : act.getPackageName(),
                "WebShortcut." + id);
        a.idKey = "webshortcut:" + id + "@" + a.userSerial;
        a.rawLabel = name;
        String customAlias = getAliasesJson().optString(a.idKey, "");
        a.label = customAlias.isEmpty() ? name : customAlias;
        assignAppSearchKeys(a);
        try {
            if (name.contains("反重力")) {
                a.rawIcon = act.iconRenderer.createAntiGravityDrawable();
            } else {
                a.rawIcon = act.iconRenderer.createWebShortcutDrawable(name);
            }
        } catch (Throwable ignored) {}
        act.iconRenderer.getShapedIcon(a);
        return a;
    }

    void showWebShortcutsDialog() {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("网页快捷方式 (Web Apps)", 18f, act.theme.textPrimary, true));
        TextView tip = act.makeText("将任意网页或 Web 工具添加为独立窗口快捷方式，并可自由固定到首页或文件夹。",
                12.2f, act.theme.textSecondary, false);
        tip.setPadding(0, act.dp(3), 0, act.dp(10));
        box.addView(tip);

        final List<WebShortcutItem> items = loadWebShortcuts();
        if (items.isEmpty()) {
            TextView empty = act.makeText("尚未添加网页快捷方式", 13f, act.theme.textSecondary, false);
            empty.setPadding(0, act.dp(4), 0, act.dp(10));
            box.addView(empty);
        } else {
            for (final WebShortcutItem item : items) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setBackground(act.theme.sheetTileCard(act.dpUnit, 14));
                row.setPadding(act.dp(12), act.dp(9), act.dp(8), act.dp(9));

                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                TextView t = act.makeText(item.name, 13.8f, act.theme.textPrimary, true);
                TextView u = act.makeText(item.url, 11.2f, act.theme.textSecondary, false);
                u.setSingleLine(true);
                u.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(t);
                col.addView(u);
                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView pinBtn = act.makeSheetButton("固定首页", () -> {
                    String idKey = "webshortcut:" + item.id + "@" + getUserSerial(Process.myUserHandle());
                    pinAppKeyToHome(idKey, item.name);
                });
                pinBtn.setPadding(act.dp(10), act.dp(6), act.dp(10), act.dp(6));
                row.addView(pinBtn);

                TextView delBtn = act.makeSheetButton("✕", () -> {
                    dismiss.run();
                    List<WebShortcutItem> next = loadWebShortcuts();
                    for (int i = next.size() - 1; i >= 0; i--) {
                        if (item.id.equals(next.get(i).id)) next.remove(i);
                    }
                    saveWebShortcuts(next);
                    String idKey = "webshortcut:" + item.id + "@" + getUserSerial(Process.myUserHandle());
                    JSONArray folders = getFoldersArray();
                    HomeSlotStore.ensureFolderIds(folders);
                    List<String> slots = HomeSlotStore.loadSlots(act.prefs, act.getStringList(K_FAVS), folders);
                    if (HomeSlotStore.removeSlot(slots, HomeSlotStore.makeAppSlot(idKey))) {
                        HomeSlotStore.saveSlots(act.prefs, slots, true);
                    }
                    loadInstalledAppsAsync();
                    showWebShortcutsDialog();
                });
                delBtn.setPadding(act.dp(10), act.dp(6), act.dp(10), act.dp(6));
                row.addView(delBtn);

                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = act.dp(6);
                box.addView(row, rlp);
            }
        }

        TextView addBtn = act.makeSheetButton("＋ 添加网页快捷方式", () -> {
            dismiss.run();
            promptAddWebShortcutDialog();
        });
        addBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        addBtn.setTextColor(0xFFFFFFFF);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = act.dp(10);
        box.addView(addBtn, alp);

        holder[0] = act.showBottomSheetDialog(box);
    }

    private void promptAddWebShortcutDialog() {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("添加网页快捷方式", 18f, act.theme.textPrimary, true));
        box.addView(act.makeText("输入名称与网址，支持默认浏览器或独立 PWA 模式打开", 12.2f, act.theme.textSecondary, false));

        final EditText nameIn = new EditText(act);
        act.styleGlassEditText(nameIn, "名称（如：Notion / 每日新闻）");
        nameIn.setSingleLine(true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = act.dp(10);
        box.addView(nameIn, nlp);

        final EditText urlIn = new EditText(act);
        act.styleGlassEditText(urlIn, "网址（如：https://example.com）");
        urlIn.setSingleLine(true);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = act.dp(8);
        box.addView(urlIn, ulp);

        final String[] chosenPkg = {""};
        final TextView browserBtn = act.makeSheetButton("打开方式：系统默认浏览器", null);
        browserBtn.setOnClickListener(v -> {
            List<String> labels = new ArrayList<>();
            final List<String> pkgs = new ArrayList<>();
            labels.add("系统默认浏览器");
            pkgs.add("");
            for (MainActivity.AppEntry a : allApps) {
                if (a.isShortcut || a.component == null) continue;
                String p = a.component.getPackageName().toLowerCase(Locale.ROOT);
                if (p.contains("browser") || p.contains("chrome") || p.contains("brave")
                        || p.contains("firefox") || p.contains("edge") || p.contains("quark") || p.contains("via")) {
                    labels.add(a.label);
                    pkgs.add(a.component.getPackageName());
                }
            }
            act.showSingleChoiceDialog("选择打开浏览器", labels.toArray(new String[0]), 0, idx -> {
                chosenPkg[0] = pkgs.get(idx);
                browserBtn.setText("打开方式：" + labels.get(idx));
            });
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = act.dp(8);
        box.addView(browserBtn, blp);

        final boolean[] pinHome = {true};
        final TextView pinToggle = act.makeSheetButton("✓ 添加后同时固定到首页", null);
        pinToggle.setBackground(act.theme.accentGlowPill(act.dpUnit, 14));
        pinToggle.setTextColor(act.theme.accent);
        pinToggle.setOnClickListener(v -> {
            pinHome[0] = !pinHome[0];
            pinToggle.setText(pinHome[0] ? "✓ 添加后同时固定到首页" : "○ 仅添加到全部应用列表");
            pinToggle.setBackground(pinHome[0] ? act.theme.accentGlowPill(act.dpUnit, 14) : act.theme.sheetTileCard(act.dpUnit, 14));
            pinToggle.setTextColor(pinHome[0] ? act.theme.accent : act.theme.textPrimary);
        });
        LinearLayout.LayoutParams ptlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptlp.topMargin = act.dp(8);
        box.addView(pinToggle, ptlp);

        List<TextView> btns = new ArrayList<>();
        btns.add(act.makeSheetButton("取消", dismiss));
        TextView saveBtn = act.makeSheetButton("保存快捷方式", () -> {
            String name = nameIn.getText().toString().trim();
            String url = urlIn.getText().toString().trim();
            if (name.isEmpty() || url.isEmpty()) {
                Toast.makeText(act, "请填写名称和有效网址", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                url = "https://" + url;
            }
            String id = "ws_" + System.currentTimeMillis();
            List<WebShortcutItem> next = loadWebShortcuts();
            next.add(new WebShortcutItem(id, name, url, chosenPkg[0]));
            saveWebShortcuts(next);
            if (pinHome[0]) {
                String idKey = "webshortcut:" + id + "@" + getUserSerial(Process.myUserHandle());
                pinAppKeyToHome(idKey, name);
            }
            dismiss.run();
            loadInstalledAppsAsync();
            Toast.makeText(act, "已添加网页快捷方式：" + name, Toast.LENGTH_SHORT).show();
        });
        saveBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        saveBtn.setTextColor(0xFFFFFFFF);
        btns.add(saveBtn);
        act.addGridButtons(box, btns, 2);

        holder[0] = act.showBottomSheetDialog(box);
    }

    private void pinAppKeyToHome(String idKey, String label) {
        JSONArray folders = getFoldersArray();
        HomeSlotStore.ensureFolderIds(folders);
        List<String> slots = HomeSlotStore.loadSlots(act.prefs, act.getStringList(K_FAVS), folders);
        if (HomeSlotStore.addSlotIfAbsent(slots, HomeSlotStore.makeAppSlot(idKey))) {
            HomeSlotStore.saveSlots(act.prefs, slots, true);
        }
        act.rebuildStreamRows();
        Toast.makeText(act, "已固定「" + label + "」到首页", Toast.LENGTH_SHORT).show();
    }

    // ---------- 应用读取与缓存 ----------

    void rebuildAppKeyIndex() {
        appByKeyMap.clear();
        for (MainActivity.AppEntry a : allApps) {
            if (a != null && a.idKey != null) appByKeyMap.put(a.idKey, a);
        }
    }

    MainActivity.AppEntry findAppByKey(String idKey) {
        if (idKey == null) return null;
        MainActivity.AppEntry hit = appByKeyMap.get(idKey);
        if (hit != null) return hit;
        for (MainActivity.AppEntry a : allApps) if (a.idKey.equals(idKey)) return a;
        return null;
    }

    MainActivity.AppEntry findAppByPackage(String pkgName) {
        if (pkgName == null) return null;
        for (MainActivity.AppEntry a : allApps) {
            if (a.component != null && pkgName.equals(a.component.getPackageName())) return a;
        }
        return null;
    }

    private void sortAppList(List<MainActivity.AppEntry> list) {
        final JSONObject usage = getLaunchCountsJson();
        Collections.sort(list, (x, y) -> {
            int gx = MainActivity.WAVE_SYMBOLS.indexOf(x.groupChar);
            int gy = MainActivity.WAVE_SYMBOLS.indexOf(y.groupChar);
            if (gx != gy) return gx - gy;
            int ux = usage.optInt(x.idKey, 0);
            int uy = usage.optInt(y.idKey, 0);
            if (ux != uy) return uy - ux;
            int c = x.fullPy.compareTo(y.fullPy);
            return c != 0 ? c : x.label.compareTo(y.label);
        });
    }

    void loadInstalledAppsAsync() {
        if (isLoadingApps) {
            pendingReloadApps = true;
            return;
        }
        isLoadingApps = true;
        final Map<String, MainActivity.AppEntry> existingMap = new HashMap<>();
        for (MainActivity.AppEntry a : allApps) existingMap.put(a.idKey, a);
        final int shapeMode = act.prefs.getInt(IconRenderer.K_ICON_SHAPE, 0);

        AppExecutors.getInstance().computation().execute(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            final List<MainActivity.AppEntry> loaded = new ArrayList<>();
            try {
                for (UserHandle u : act.launcherApps.getProfiles()) {
                    for (LauncherActivityInfo info : act.launcherApps.getActivityList(null, u)) {
                        String pkg = info.getComponentName().getPackageName();
                        if (act.getPackageName().equals(pkg)) continue;
                        CharSequence lb = info.getLabel();
                        MainActivity.AppEntry a = buildAppEntry(
                                info.getComponentName(), u, lb == null ? pkg : lb.toString().trim());
                        MainActivity.AppEntry old = existingMap.get(a.idKey);
                        if (old != null && old.shapedIcon != null && old.shapedMode == shapeMode) {
                            a.rawIcon = old.rawIcon;
                            a.shapedIcon = old.shapedIcon;
                            a.shapedMode = old.shapedMode;
                        } else {
                            try { a.rawIcon = info.getBadgedIcon(0); } catch (Throwable ignored) {}
                            act.iconRenderer.getShapedIcon(a);
                        }
                        loaded.add(a);
                    }
                }
            } catch (Throwable ignored) {}

            // 1. 系统固化 Pinned Shortcuts
            try {
                if (act.launcherApps.hasShortcutHostPermission()) {
                    for (UserHandle u : act.launcherApps.getProfiles()) {
                        LauncherApps.ShortcutQuery sq = new LauncherApps.ShortcutQuery();
                        sq.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
                        List<ShortcutInfo> pinned = act.launcherApps.getShortcuts(sq, u);
                        if (pinned != null) {
                            for (ShortcutInfo sc : pinned) {
                                if (sc == null || !sc.isPinned()) continue;
                                MainActivity.AppEntry sa = buildShortcutAppEntry(sc, u);
                                if (sa != null) loaded.add(sa);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}

            // 1.1 Chrome/Chromium WebAPK PWA
            try {
                PackageManager pm = act.getPackageManager();
                List<PackageInfo> installedPackages = pm.getInstalledPackages(0);
                for (PackageInfo pi : installedPackages) {
                    if (pi.packageName != null && pi.packageName.startsWith("org.chromium.webapk.")) {
                        boolean alreadyLoaded = false;
                        for (MainActivity.AppEntry ex : loaded) {
                            if (ex.component != null && pi.packageName.equals(ex.component.getPackageName())) {
                                alreadyLoaded = true;
                                break;
                            }
                        }
                        if (!alreadyLoaded) {
                            Intent launchIntent = pm.getLaunchIntentForPackage(pi.packageName);
                            if (launchIntent != null) {
                                ComponentName cn = launchIntent.getComponent();
                                if (cn == null) cn = new ComponentName(pi.packageName, "Main");
                                CharSequence lb = pi.applicationInfo.loadLabel(pm);
                                MainActivity.AppEntry wa = buildAppEntry(
                                        cn, Process.myUserHandle(), lb != null ? lb.toString().trim() : pi.packageName);
                                try { wa.rawIcon = pi.applicationInfo.loadIcon(pm); } catch (Throwable ignored) {}
                                act.iconRenderer.getShapedIcon(wa);
                                loaded.add(wa);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}

            // 2. 加载用户自定义添加的通用网页快捷方式（不再硬编码注入任何默认网址）
            for (WebShortcutItem ws : loadWebShortcuts()) {
                loaded.add(buildWebShortcutAppEntry(ws.id, ws.name, ws.url, ws.pkg));
            }

            // 3. 注入 ColorOS 小布助手 AI
            injectXiaoBuIfAvailable(loaded);
            sortAppList(loaded);

            // 4. 预索引应用内快捷方式供搜索直达
            final List<MainActivity.ShortcutSearchEntry> shortcutEntries = new ArrayList<>();
            try {
                if (act.launcherApps.hasShortcutHostPermission()) {
                    for (MainActivity.AppEntry a : loaded) {
                        if (a.isShortcut || a.component == null || a.user == null) continue;
                        List<ShortcutInfo> scs = queryAppShortcuts(a);
                        int cap = 0;
                        for (ShortcutInfo sc : scs) {
                            if (sc == null || !sc.isEnabled()) continue;
                            CharSequence sl = sc.getShortLabel();
                            if (sl == null || sl.length() == 0) sl = sc.getLongLabel();
                            if (sl == null || sl.length() == 0) continue;
                            shortcutEntries.add(new MainActivity.ShortcutSearchEntry(sc, a, sl.toString().trim()));
                            if (++cap >= 4) break;
                        }
                    }
                }
            } catch (Throwable ignored) {}

            act.uiHandler.post(() -> {
                isLoadingApps = false;
                allApps.clear();
                allApps.addAll(loaded);
                rebuildAppKeyIndex();
                cachedShortcuts.clear();
                cachedShortcuts.addAll(shortcutEntries);
                if (act.streamAdapterCtrl != null) {
                    act.streamAdapterCtrl.resetLetterMetadata();
                }
                autoPopulateInitialFavoritesIfEmpty();
                act.rebuildStreamRows();
                writeDiskAppCache();
                if (pendingReloadApps) {
                    pendingReloadApps = false;
                    loadInstalledAppsAsync();
                }
            });
        });
    }

    void autoPopulateInitialFavoritesIfEmpty() {
        if (act.prefs.getBoolean("auto_fav_seeded", false)) return;
        List<String> currentFavs = act.getStringList(K_FAVS);
        if (!currentFavs.isEmpty() || allApps.isEmpty()) {
            act.prefs.edit().putBoolean("auto_fav_seeded", true).apply();
            return;
        }
        String[] preferredKeywords = {
                "mm", "wechat", "微信", "alipay", "支付宝", "chrome", "browser", "浏览器",
                "camera", "相机", "gallery", "photos", "相册", "dialer", "contacts", "电话",
                "mms", "messaging", "短信", "files", "文件", "settings", "设置"
        };
        List<String> seeded = new ArrayList<>();
        for (String kw : preferredKeywords) {
            for (MainActivity.AppEntry a : allApps) {
                if (seeded.contains(a.idKey)) continue;
                String pkg = a.component != null ? a.component.getPackageName().toLowerCase(Locale.ROOT) : "";
                String lb = a.label != null ? a.label.toLowerCase(Locale.ROOT) : "";
                if (pkg.contains(kw) || lb.contains(kw)) {
                    seeded.add(a.idKey);
                    break;
                }
            }
            if (seeded.size() >= 7) break;
        }
        for (MainActivity.AppEntry a : allApps) {
            if (seeded.size() >= 6) break;
            if (!seeded.contains(a.idKey)) seeded.add(a.idKey);
        }
        if (!seeded.isEmpty()) act.putStringList(K_FAVS, seeded);
        act.prefs.edit().putBoolean("auto_fav_seeded", true).apply();
    }

    boolean isXiaoBuApp(MainActivity.AppEntry a) {
        if (a == null) return false;
        if ("virtual_xiaobu_ai".equals(a.idKey)) return true;
        if (a.component != null) {
            String p = a.component.getPackageName().toLowerCase(Locale.ROOT);
            if (p.contains("speechassist") || p.contains("breeno") || "com.oppo.quicksearchbox".equals(p)) return true;
        }
        if (a.label != null) {
            String lb = a.label.toLowerCase(Locale.ROOT);
            if (lb.contains("小布") || lb.contains("breeno") || lb.contains("speech assist")) return true;
        }
        return false;
    }

    boolean launchColorOsXiaoBu() {
        String[] actions = new String[]{
                "heytap.intent.action.ACTIVATE_SPEECH_ASSIST",
                "com.heytap.speechassist.ACTION_START_SPEECH",
                Intent.ACTION_ASSIST,
                Intent.ACTION_VOICE_COMMAND
        };
        for (String s : actions) {
            try {
                Intent it = new Intent(s);
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(it);
                return true;
            } catch (Throwable ignored) {}
        }
        String[] pkgs = new String[]{
                "com.heytap.speechassist", "com.coloros.speechassist", "com.heytap.breeno", "com.oppo.quicksearchbox"
        };
        for (String p : pkgs) {
            try {
                Intent it = act.getPackageManager().getLaunchIntentForPackage(p);
                if (it != null) {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    act.startActivity(it);
                    return true;
                }
            } catch (Throwable ignored) {}
            try {
                Intent it = new Intent(Intent.ACTION_ASSIST).setPackage(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(it);
                return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private void injectXiaoBuIfAvailable(List<MainActivity.AppEntry> loaded) {
        for (MainActivity.AppEntry a : loaded) if (isXiaoBuApp(a)) return;
        try {
            Intent it = new Intent("heytap.intent.action.ACTIVATE_SPEECH_ASSIST");
            List<ResolveInfo> resolves = act.getPackageManager().queryIntentActivities(it, 0);
            if (resolves != null && !resolves.isEmpty()) {
                ResolveInfo ri = resolves.get(0);
                MainActivity.AppEntry xb = new MainActivity.AppEntry();
                xb.idKey = "virtual_xiaobu_ai";
                CharSequence cs = ri.loadLabel(act.getPackageManager());
                xb.rawLabel = (cs != null && cs.length() > 0) ? cs.toString() : "小布助手";
                xb.label = xb.rawLabel;
                assignAppSearchKeys(xb);
                try { xb.rawIcon = ri.loadIcon(act.getPackageManager()); } catch (Throwable ignored) {}
                if (xb.rawIcon == null) xb.rawIcon = act.getDrawable(android.R.drawable.sym_def_app_icon);
                act.iconRenderer.getShapedIcon(xb);
                loaded.add(xb);
                return;
            }
        } catch (Throwable ignored) {}

        String[] pkgs = new String[]{"com.heytap.speechassist", "com.coloros.speechassist", "com.heytap.breeno", "com.oppo.quicksearchbox"};
        for (String p : pkgs) {
            try {
                PackageInfo pi = act.getPackageManager().getPackageInfo(p, 0);
                if (pi != null) {
                    MainActivity.AppEntry xb = new MainActivity.AppEntry();
                    xb.idKey = "virtual_xiaobu_ai";
                    xb.rawLabel = "小布助手";
                    xb.label = "小布助手";
                    assignAppSearchKeys(xb);
                    try { xb.rawIcon = pi.applicationInfo.loadIcon(act.getPackageManager()); } catch (Throwable ignored) {}
                    if (xb.rawIcon == null) xb.rawIcon = act.getDrawable(android.R.drawable.sym_def_app_icon);
                    act.iconRenderer.getShapedIcon(xb);
                    loaded.add(xb);
                    return;
                }
            } catch (Throwable ignored) {}
        }

        String mfg = (Build.MANUFACTURER != null ? Build.MANUFACTURER : "").toLowerCase(Locale.ROOT);
        String brand = (Build.BRAND != null ? Build.BRAND : "").toLowerCase(Locale.ROOT);
        if (mfg.contains("oppo") || mfg.contains("oneplus") || brand.contains("realme") || mfg.contains("realme")) {
            MainActivity.AppEntry xb = new MainActivity.AppEntry();
            xb.idKey = "virtual_xiaobu_ai";
            xb.rawLabel = "小布助手";
            xb.label = "小布助手";
            assignAppSearchKeys(xb);
            xb.rawIcon = act.getDrawable(android.R.drawable.sym_def_app_icon);
            act.iconRenderer.getShapedIcon(xb);
            loaded.add(xb);
        }
    }

    private boolean launchWebShortcutAsStandalone(MainActivity.AppEntry app, Bundle opts) {
        if (app == null) return false;
        String label = app.label != null ? app.label : "";
        String pkg = null;
        if (app.shortcutInfo != null) pkg = app.shortcutInfo.getPackage();
        else if (app.shortcutIntent != null && app.shortcutIntent.getPackage() != null) pkg = app.shortcutIntent.getPackage();
        else if (app.component != null && !act.getPackageName().equals(app.component.getPackageName())) {
            pkg = app.component.getPackageName();
        }
        String targetUrl = null;
        if (app.shortcutIntent != null && app.shortcutIntent.getData() != null) {
            targetUrl = app.shortcutIntent.getData().toString();
        } else if (app.shortcutInfo != null) {
            String id = app.shortcutInfo.getId();
            if (id != null && (id.startsWith("http://") || id.startsWith("https://"))) targetUrl = id;
        }
        if (targetUrl == null || targetUrl.isEmpty()) return false;

        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl));
        if (pkg != null && !pkg.isEmpty()) intent.setPackage(pkg);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK | Intent.FLAG_ACTIVITY_NEW_DOCUMENT);
        intent.putExtra("org.chromium.chrome.extra.LAUNCH_AS_PWA", true);
        intent.putExtra("org.chromium.chrome.browser.webapp_url", targetUrl);
        intent.putExtra("org.chromium.chrome.browser.webapp_id", targetUrl);
        intent.putExtra("org.chromium.chrome.browser.webapp_title", label.isEmpty() ? "Web App" : label);
        intent.putExtra("org.chromium.chrome.browser.webapp_display_mode", 1);
        intent.putExtra("org.chromium.chrome.browser.theme_color", 0xFF18181B);
        Bundle cctBundle = new Bundle();
        cctBundle.putBinder("android.support.customtabs.extra.SESSION", null);
        cctBundle.putBinder("androidx.browser.customtabs.extra.SESSION", null);
        intent.putExtras(cctBundle);
        intent.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", 0xFF18181B);
        intent.putExtra("androidx.browser.customtabs.extra.TOOLBAR_COLOR", 0xFF18181B);
        intent.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1);
        intent.putExtra("android.support.customtabs.extra.ENABLE_URLBAR_HIDING", true);
        intent.putExtra("android.support.customtabs.extra.EXTRA_ENABLE_INSTANT_APPS", true);
        try {
            act.startActivity(intent, opts);
            return true;
        } catch (Throwable t) {
            try {
                intent.setPackage(null);
                act.startActivity(intent, opts);
                return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    void openAppOrNotificationTarget(MainActivity.AppEntry app, View sourceView, boolean preferNotification) {
        if (app == null) return;
        if (preferNotification && app != virtualSettingsApp && !app.isShortcut && app.component != null) {
            String pkg = app.component.getPackageName();
            NotificationHubService.NotifItem notif = NotificationHubService.getLatestForApp(pkg, app.user);
            if (notif != null && notif.contentIntent != null) {
                boolean opened = NotificationHubService.openNotificationItem(act, notif, sourceView);
                if (opened) {
                    final MainActivity.AppEntry launchedApp = app;
                    AppExecutors.getInstance().diskIO().execute(() -> recordAppLaunch(launchedApp));
                    act.hideSoftKeyboard();
                    act.uiHandler.postDelayed(() -> {
                        if (act.searchActive && act.searchCtrl != null) act.searchCtrl.closeInstantSearch();
                    }, 380);
                    return;
                }
            }
        }
        launchApp(app, sourceView);
    }

    void launchApp(MainActivity.AppEntry app) {
        launchApp(app, null);
    }

    void launchApp(MainActivity.AppEntry app, View sourceView) {
        if (app == virtualSettingsApp) {
            act.hideSoftKeyboard();
            act.openControlCenterSheet();
            return;
        }
        if (isXiaoBuApp(app) && launchColorOsXiaoBu()) {
            final MainActivity.AppEntry launchedApp = app;
            AppExecutors.getInstance().diskIO().execute(() -> recordAppLaunch(launchedApp));
            act.hideSoftKeyboard();
            act.uiHandler.postDelayed(() -> {
                if (act.searchActive && act.searchCtrl != null) act.searchCtrl.closeInstantSearch();
            }, 380);
            return;
        }
        try {
            Rect sourceBounds = null;
            Bundle opts = null;
            if (sourceView != null && sourceView.getWidth() > 0 && sourceView.getHeight() > 0) {
                int[] loc = new int[2];
                sourceView.getLocationOnScreen(loc);
                sourceBounds = new Rect(loc[0], loc[1], loc[0] + sourceView.getWidth(), loc[1] + sourceView.getHeight());
                if (Build.VERSION.SDK_INT >= 23) {
                    opts = ActivityOptions.makeClipRevealAnimation(
                            sourceView, 0, 0, sourceView.getWidth(), sourceView.getHeight()).toBundle();
                }
            } else if (Build.VERSION.SDK_INT >= 24) {
                opts = ActivityOptions.makeBasic().toBundle();
            }

            if (app.isShortcut) {
                boolean launched = false;
                if (app.shortcutInfo != null) {
                    try {
                        act.launcherApps.startShortcut(app.shortcutInfo, null, opts);
                        launched = true;
                    } catch (Throwable t1) {
                        try {
                            act.launcherApps.startShortcut(app.shortcutInfo.getPackage(), app.shortcutInfo.getId(),
                                    null, opts, app.user != null ? app.user : Process.myUserHandle());
                            launched = true;
                        } catch (Throwable ignored) {}
                    }
                }
                if (!launched) {
                    if (launchWebShortcutAsStandalone(app, opts)) launched = true;
                    else if (app.shortcutIntent != null) {
                        act.startActivity(app.shortcutIntent, opts);
                    }
                }
            } else {
                act.launcherApps.startMainActivity(app.component, app.user, sourceBounds, opts);
            }

            final MainActivity.AppEntry launchedApp = app;
            AppExecutors.getInstance().diskIO().execute(() -> recordAppLaunch(launchedApp));
            act.hideSoftKeyboard();
            act.uiHandler.postDelayed(() -> {
                if (act.searchActive && act.searchCtrl != null) act.searchCtrl.closeInstantSearch();
            }, 380);
        } catch (Throwable t) {
            if (isXiaoBuApp(app) && launchColorOsXiaoBu()) {
                final MainActivity.AppEntry launchedApp = app;
                AppExecutors.getInstance().diskIO().execute(() -> recordAppLaunch(launchedApp));
                act.hideSoftKeyboard();
                return;
            }
            Toast.makeText(act, "无法启动 " + app.label, Toast.LENGTH_SHORT).show();
        }
    }

    void recordAppLaunch(MainActivity.AppEntry app) {
        if (app == null || app.idKey == null) return;
        synchronized (launchStatsLock) {
            try {
                JSONObject counts = getLaunchCountsJson();
                counts.put(app.idKey, counts.optInt(app.idKey, 0) + 1);
                cachedLaunchCountsJson = counts;
                act.prefs.edit().putString(K_LAUNCH_COUNTS, counts.toString()).apply();

                List<String> recents = act.getStringList(K_RECENT_KEYS);
                recents.remove(app.idKey);
                recents.add(0, app.idKey);
                while (recents.size() > 8) recents.remove(recents.size() - 1);
                act.putStringList(K_RECENT_KEYS, recents);
            } catch (Throwable ignored) {}
        }
    }

    JSONObject getAliasesJson() {
        try { return new JSONObject(act.prefs.getString(K_ALIASES, "{}")); }
        catch (Throwable t) { return new JSONObject(); }
    }

    JSONObject getLaunchCountsJson() {
        synchronized (launchStatsLock) {
            if (cachedLaunchCountsJson != null) return cachedLaunchCountsJson;
            try { cachedLaunchCountsJson = new JSONObject(act.prefs.getString(K_LAUNCH_COUNTS, "{}")); }
            catch (Throwable t) { cachedLaunchCountsJson = new JSONObject(); }
            return cachedLaunchCountsJson;
        }
    }

    // ---------- 快捷方式读取与首页槽位关联 ----------

    List<ShortcutInfo> queryAppShortcuts(MainActivity.AppEntry app) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1 || act.launcherApps == null
                || app == null || app.component == null) {
            return Collections.emptyList();
        }
        try {
            if (!act.launcherApps.hasShortcutHostPermission()) return Collections.emptyList();
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setPackage(app.component.getPackageName());
            q.setActivity(app.component);
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                    | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                    | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            List<ShortcutInfo> res = act.launcherApps.getShortcuts(
                    q, app.user != null ? app.user : Process.myUserHandle());
            return res == null ? Collections.<ShortcutInfo>emptyList() : res;
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }

    List<ShortcutInfo> queryPopupShortcuts(MainActivity.AppEntry app) {
        List<ShortcutInfo> all = queryAppShortcuts(app);
        List<ShortcutInfo> out = new ArrayList<>();
        for (ShortcutInfo s : all) {
            if (s != null && s.isEnabled() && s.getShortLabel() != null) out.add(s);
        }
        try {
            Collections.sort(out, (a, b) -> Integer.compare(a.getRank(), b.getRank()));
        } catch (Throwable ignored) {}
        return out.size() > 4 ? new ArrayList<>(out.subList(0, 4)) : out;
    }

    void startPopupShortcut(ShortcutInfo sc, MainActivity.AppEntry app) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1 || act.launcherApps == null) {
                throw new IllegalStateException("shortcuts unsupported");
            }
            UserHandle uh = sc.getUserHandle() != null ? sc.getUserHandle()
                    : (app.user != null ? app.user : Process.myUserHandle());
            act.launcherApps.startShortcut(sc.getPackage(), sc.getId(), null, null, uh);
        } catch (Throwable t) {
            Toast.makeText(act, "无法打开该快捷方式", Toast.LENGTH_SHORT).show();
        }
    }

    ShortcutInfo resolvePinnedShortcut(String scToken) {
        if (scToken == null || !HomeSlotStore.isShortcutSlot(scToken)) return null;
        ShortcutInfo cached = pinnedShortcutMap.get(scToken);
        if (cached != null) return cached;
        String[] parts = HomeSlotStore.parseShortcutToken(scToken);
        if (parts == null) return null;
        String pkg = parts[0], sid = parts[1];
        long serial = 0L;
        try { serial = Long.parseLong(parts[2]); } catch (Throwable ignored) {}
        for (MainActivity.ShortcutSearchEntry s : cachedShortcuts) {
            if (s.shortcut != null && pkg.equals(s.shortcut.getPackage())
                    && sid.equals(s.shortcut.getId())
                    && (s.owner == null || s.owner.userSerial == serial)) {
                pinnedShortcutMap.put(scToken, s.shortcut);
                return s.shortcut;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && act.launcherApps != null) {
            try {
                UserHandle uh = userCache.get(serial);
                if (uh == null) uh = Process.myUserHandle();
                LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
                q.setPackage(pkg);
                q.setShortcutIds(Collections.singletonList(sid));
                q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST);
                List<ShortcutInfo> res = act.launcherApps.getShortcuts(q, uh);
                if (res != null && !res.isEmpty()) {
                    pinnedShortcutMap.put(scToken, res.get(0));
                    return res.get(0);
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    MainActivity.AppEntry resolveShortcutOwner(String scToken) {
        String[] parts = HomeSlotStore.parseShortcutToken(scToken);
        if (parts == null) return null;
        String pkg = parts[0];
        long serial = 0L;
        try { serial = Long.parseLong(parts[2]); } catch (Throwable ignored) {}
        MainActivity.AppEntry fallback = null;
        for (MainActivity.AppEntry a : allApps) {
            if (a.isShortcut || a.component == null) continue;
            if (pkg.equals(a.component.getPackageName())) {
                if (a.userSerial == serial) return a;
                if (fallback == null) fallback = a;
            }
        }
        return fallback;
    }

    boolean startShortcutToken(String scToken) {
        ShortcutInfo sc = resolvePinnedShortcut(scToken);
        MainActivity.AppEntry owner = resolveShortcutOwner(scToken);
        if (sc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && act.launcherApps != null) {
            try {
                UserHandle uh = sc.getUserHandle() != null ? sc.getUserHandle()
                        : (owner != null && owner.user != null ? owner.user : Process.myUserHandle());
                act.launcherApps.startShortcut(sc.getPackage(), sc.getId(), null, null, uh);
                return true;
            } catch (Throwable ignored) {}
        }
        if (owner != null) {
            launchApp(owner);
            return true;
        }
        return false;
    }

    // ---------- 常用 / 文件夹 / App Pop-up 子集合 & 重命名 / 隐藏管理 ----------

    Drawable getSlotReorderIcon(String key) {
        MainActivity.AppEntry a = findAppByKey(key);
        return a != null ? act.iconRenderer.getShapedIcon(a) : null;
    }

    void toggleFavoriteQuickly(MainActivity.AppEntry app) {
        List<String> favs = act.getStringList(K_FAVS);
        JSONArray folders = getFoldersArray();
        HomeSlotStore.ensureFolderIds(folders);
        List<String> slots = HomeSlotStore.loadSlots(act.prefs, favs, folders);
        String slotToken = HomeSlotStore.makeAppSlot(app.idKey);
        if (favs.contains(app.idKey)) {
            favs.remove(app.idKey);
            HomeSlotStore.removeSlot(slots, slotToken);
            Toast.makeText(act, "已移出常用应用：" + app.label, Toast.LENGTH_SHORT).show();
        } else {
            favs.add(app.idKey);
            HomeSlotStore.addSlotIfAbsent(slots, slotToken);
            Toast.makeText(act, "已加入第一页常用应用：" + app.label, Toast.LENGTH_SHORT).show();
        }
        act.putStringList(K_FAVS, favs);
        HomeSlotStore.saveSlots(act.prefs, slots, true);
        act.rebuildStreamRows();
    }

    void showPickFavoritesDialog() {
        final Set<String> hidden = new HashSet<>(act.getStringList(K_HIDDEN));
        final List<MainActivity.AppEntry> candidates = new ArrayList<>();
        for (MainActivity.AppEntry a : allApps) if (!hidden.contains(a.idKey)) candidates.add(a);
        final List<String> curFavs = act.getStringList(K_FAVS);

        act.currentSheetDialog = AppPickerSheet.showMultiSelect(
                act.appPickerHost(),
                "勾选第一页常用应用",
                "点击下方字母栏快速筛选，或直接输入拼音查找",
                candidates,
                curFavs,
                "调整顺序",
                this::showReorderFavoritesDialog,
                "保存常用",
                updated -> {
                    JSONArray folders = getFoldersArray();
                    HomeSlotStore.ensureFolderIds(folders);
                    List<String> existingSlots = HomeSlotStore.loadSlots(act.prefs, curFavs, folders);
                    Set<String> updatedSet = new LinkedHashSet<>(updated);
                    List<String> nextSlots = new ArrayList<>();
                    Set<String> keptApps = new HashSet<>();
                    for (String tok : existingSlots) {
                        if (HomeSlotStore.isAppSlot(tok)) {
                            String ak = HomeSlotStore.unwrapAppKey(tok);
                            if (updatedSet.contains(ak) && keptApps.add(ak)) nextSlots.add(tok);
                        } else {
                            nextSlots.add(tok);
                        }
                    }
                    for (String ak : updated) {
                        if (keptApps.add(ak)) nextSlots.add(HomeSlotStore.makeAppSlot(ak));
                    }
                    act.putStringList(K_FAVS, updated);
                    HomeSlotStore.saveSlots(act.prefs, nextSlots, true);
                    act.inAllAppsMode = false;
                    act.updateFirstPageExtrasVisibility();
                    act.rebuildStreamRows();
                    Toast.makeText(act, "已更新常用应用（共 " + updated.size() + " 个）", Toast.LENGTH_SHORT).show();
                });
    }

    void showReorderFavoritesDialog() {
        final List<String> favs = act.getStringList(K_FAVS);
        act.currentSheetDialog = AppPickerSheet.showDragReorder(
                act.appPickerHost(),
                "调整常用应用顺序",
                "按住左侧 ≡ 上下拖拽或箭头微调（混排文件夹请用「首页原地排序」）",
                favs,
                allApps,
                this::getSlotReorderIcon,
                ordered -> {
                    JSONArray folders = getFoldersArray();
                    HomeSlotStore.ensureFolderIds(folders);
                    List<String> existingSlots = HomeSlotStore.loadSlots(act.prefs, favs, folders);
                    List<String> nextSlots = new ArrayList<>();
                    int ordIdx = 0;
                    for (String tok : existingSlots) {
                        if (HomeSlotStore.isAppSlot(tok) && ordIdx < ordered.size()) {
                            nextSlots.add(HomeSlotStore.makeAppSlot(ordered.get(ordIdx++)));
                        } else if (!HomeSlotStore.isAppSlot(tok)) {
                            nextSlots.add(tok);
                        }
                    }
                    while (ordIdx < ordered.size()) {
                        nextSlots.add(HomeSlotStore.makeAppSlot(ordered.get(ordIdx++)));
                    }
                    act.putStringList(K_FAVS, ordered);
                    HomeSlotStore.saveSlots(act.prefs, nextSlots, true);
                    act.rebuildStreamRows();
                });
    }

    private JSONObject getAppPopupsJson() {
        try { return new JSONObject(act.prefs.getString(K_APP_POPUPS, "{}")); }
        catch (Throwable t) { return new JSONObject(); }
    }

    void invalidateAppPopupsCache() { appPopupsCache = null; }

    List<String> getAppPopupChildKeysCached(String parentKey) {
        if (parentKey == null || parentKey.isEmpty()) return Collections.emptyList();
        if (appPopupsCache == null) {
            Map<String, List<String>> map = new HashMap<>();
            JSONObject obj = getAppPopupsJson();
            for (Iterator<String> it = obj.keys(); it.hasNext(); ) {
                String pk = it.next();
                JSONArray arr = obj.optJSONArray(pk);
                if (arr == null || arr.length() == 0) continue;
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    String ck = arr.optString(i, "");
                    if (!ck.isEmpty() && !ck.equals(pk) && !list.contains(ck)) list.add(ck);
                }
                if (!list.isEmpty()) map.put(pk, list);
            }
            appPopupsCache = map;
        }
        List<String> keys = appPopupsCache.get(parentKey);
        return keys != null ? keys : Collections.emptyList();
    }

    boolean hasAppPopupChildren(String parentKey) {
        return !getAppPopupChildKeysCached(parentKey).isEmpty();
    }

    List<MainActivity.AppEntry> getAppPopupChildren(MainActivity.AppEntry parent) {
        if (parent == null) return Collections.emptyList();
        List<String> keys = getAppPopupChildKeysCached(parent.idKey);
        if (keys.isEmpty()) return Collections.emptyList();
        List<MainActivity.AppEntry> out = new ArrayList<>(keys.size());
        for (String ck : keys) {
            MainActivity.AppEntry ca = findAppByKey(ck);
            if (ca != null) out.add(ca);
        }
        return out;
    }

    void removeAppPopupChild(MainActivity.AppEntry parent, MainActivity.AppEntry child) {
        if (parent == null || child == null) return;
        try {
            JSONObject obj = getAppPopupsJson();
            JSONArray arr = obj.optJSONArray(parent.idKey);
            if (arr == null) return;
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                String k = arr.optString(i, "");
                if (!k.isEmpty() && !k.equals(child.idKey)) next.put(k);
            }
            if (next.length() == 0) obj.remove(parent.idKey);
            else obj.put(parent.idKey, next);
            act.prefs.edit().putString(K_APP_POPUPS, obj.toString()).apply();
            invalidateAppPopupsCache();
            if (act.streamAdapter != null) act.streamAdapter.notifyDataSetChanged();
        } catch (Throwable ignored) {}
    }

    void promptEditAppPopupChildren(final MainActivity.AppEntry parent) {
        if (parent == null) return;
        final List<MainActivity.AppEntry> candidates = new ArrayList<>();
        for (MainActivity.AppEntry a : allApps) {
            if (a == virtualSettingsApp || a.idKey.equals(parent.idKey)) continue;
            candidates.add(a);
        }
        final List<String> curKeys = new ArrayList<>(getAppPopupChildKeysCached(parent.idKey));
        act.currentSheetDialog = AppPickerSheet.showMultiSelect(
                act.appPickerHost(),
                "管理「" + parent.label + "」Pop-up",
                "在首页对「" + parent.label + "」右滑即可原地展开所选关联应用",
                candidates,
                curKeys,
                "取消",
                null,
                "保存关联",
                updated -> {
                    try {
                        JSONObject obj = getAppPopupsJson();
                        JSONArray next = new JSONArray();
                        for (String k : updated) next.put(k);
                        if (next.length() == 0) obj.remove(parent.idKey);
                        else obj.put(parent.idKey, next);
                        act.prefs.edit().putString(K_APP_POPUPS, obj.toString()).apply();
                        invalidateAppPopupsCache();
                        if (act.streamAdapter != null) act.streamAdapter.notifyDataSetChanged();
                        Toast.makeText(act, next.length() == 0
                                        ? "已清空「" + parent.label + "」关联 Pop-up"
                                        : "已更新「" + parent.label + "」关联 Pop-up（" + next.length() + " 个应用）",
                                Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {}
                });
    }

    JSONArray getFoldersArray() {
        if (cachedFoldersArray != null) return cachedFoldersArray;
        try { cachedFoldersArray = new JSONArray(act.prefs.getString(K_FOLDERS, "[]")); }
        catch (Throwable t) { cachedFoldersArray = new JSONArray(); }
        return cachedFoldersArray;
    }

    void saveFoldersArray(JSONArray arr) {
        cachedFoldersArray = arr;
        act.prefs.edit().putString(K_FOLDERS, arr.toString()).apply();
        act.iconRenderer.folderIconCache.clear();
        act.rebuildStreamRows();
    }

    void promptCreateFolder(final MainActivity.AppEntry initialApp) {
        promptCreateFolderWithToken(initialApp != null ? initialApp.idKey : null);
    }

    private void promptCreateFolderWithToken(final String initialToken) {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("新建弹出式文件夹", 18f, act.theme.textPrimary, true));
        TextView tip = act.makeText("输入文件夹名称（如：高频办公、金融支付、影音娱乐）", 12.2f, act.theme.textSecondary, false);
        tip.setPadding(0, act.dp(3), 0, act.dp(10));
        box.addView(tip);

        final EditText input = new EditText(act);
        act.styleGlassEditText(input, "例如：金融支付 / 常用工具");
        input.setSingleLine(true);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<TextView> btns = new ArrayList<>();
        btns.add(act.makeSheetButton("取消", dismiss));
        TextView createBtn = act.makeSheetButton("创建文件夹", () -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) return;
            dismiss.run();
            try {
                JSONArray arr = getFoldersArray();
                HomeSlotStore.ensureFolderIds(arr);
                String fid = HomeSlotStore.nextFolderId();
                JSONObject fo = new JSONObject();
                fo.put("id", fid);
                fo.put("name", name);
                fo.put("iconStyle", 0);
                JSONArray aList = new JSONArray();
                if (initialToken != null && !initialToken.isEmpty()) aList.put(initialToken);
                fo.put("apps", aList);
                arr.put(fo);
                List<String> slots = HomeSlotStore.loadSlots(act.prefs, act.getStringList(K_FAVS), arr);
                HomeSlotStore.addSlotIfAbsent(slots, HomeSlotStore.makeFolderSlot(fid));
                HomeSlotStore.saveSlots(act.prefs, slots, true);
                saveFoldersArray(arr);
                if (initialToken == null) promptSelectFolderApps(arr.length() - 1);
            } catch (Throwable ignored) {}
        });
        createBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        createBtn.setTextColor(0xFFFFFFFF);
        btns.add(createBtn);
        act.addGridButtons(box, btns, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }

    void addShortcutTokenToFolder(final String scToken) {
        if (scToken == null || !HomeSlotStore.isShortcutSlot(scToken)) return;
        final JSONArray arr = getFoldersArray();
        String[] items = new String[arr.length() + 1];
        for (int i = 0; i < arr.length(); i++) {
            items[i] = arr.optJSONObject(i).optString("name", "文件夹");
        }
        items[arr.length()] = "＋ 新建弹出式文件夹…";
        act.showSingleChoiceDialog("将快捷方式加入文件夹", items, 0, w -> {
            if (w == arr.length()) {
                promptCreateFolderWithToken(scToken);
                return;
            }
            try {
                JSONObject fo = arr.getJSONObject(w);
                JSONArray aList = fo.optJSONArray("apps");
                if (aList == null) { aList = new JSONArray(); fo.put("apps", aList); }
                for (int i = 0; i < aList.length(); i++) {
                    if (scToken.equals(aList.optString(i))) {
                        Toast.makeText(act, "该快捷方式已在此文件夹中", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                aList.put(scToken);
                saveFoldersArray(arr);
                Toast.makeText(act, "已加入「" + fo.optString("name") + "」", Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        });
    }

    void promptFolderIconPicker(final int folderIdx) {
        final JSONArray arr = getFoldersArray();
        final JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return;
        int curStyle = Math.max(0, Math.min(IconPackManager.FOLDER_ICON_STYLE_NAMES.length - 1,
                fo.optInt("iconStyle", 0)));
        act.showSingleChoiceDialog("选择「" + fo.optString("name", "文件夹") + "」图标风格",
                IconPackManager.FOLDER_ICON_STYLE_NAMES, curStyle, idx -> {
                    try {
                        fo.put("iconStyle", idx);
                        saveFoldersArray(arr);
                        Toast.makeText(act, "已设为：" + IconPackManager.FOLDER_ICON_STYLE_NAMES[idx], Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) {}
                });
    }

    void promptSelectFolderApps(final int folderIdx) {
        final JSONArray arr = getFoldersArray();
        final JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return;
        final List<MainActivity.AppEntry> candidates = new ArrayList<>();
        for (MainActivity.AppEntry a : allApps) if (a != virtualSettingsApp) candidates.add(a);
        final List<String> curOrdered = new ArrayList<>();
        final List<String> preservedShortcuts = new ArrayList<>();
        JSONArray cur = fo.optJSONArray("apps");
        if (cur != null) {
            for (int i = 0; i < cur.length(); i++) {
                String k = cur.optString(i, "");
                if (k.isEmpty()) continue;
                if (HomeSlotStore.isShortcutSlot(k)) {
                    if (!preservedShortcuts.contains(k)) preservedShortcuts.add(k);
                } else if (!curOrdered.contains(k)) {
                    curOrdered.add(k);
                }
            }
        }
        act.currentSheetDialog = AppPickerSheet.showMultiSelect(
                act.appPickerHost(),
                "勾选「" + fo.optString("name") + "」内应用",
                "按字母或名称快速筛选",
                candidates,
                curOrdered,
                "取消",
                null,
                "保存文件夹",
                updated -> {
                    try {
                        JSONArray next = new JSONArray();
                        for (String k : updated) next.put(k);
                        for (String scTok : preservedShortcuts) next.put(scTok);
                        fo.put("apps", next);
                        saveFoldersArray(arr);
                    } catch (Throwable ignored) {}
                });
    }

    void promptRenameFolder(final int folderIdx) {
        final JSONArray arr = getFoldersArray();
        final JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return;
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("重命名文件夹", 18f, act.theme.textPrimary, true));
        final EditText input = new EditText(act);
        act.styleGlassEditText(input, "输入新的文件夹名称");
        input.setText(fo.optString("name", "文件夹"));
        input.setSelection(input.getText().length());
        input.setSingleLine(true);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = act.dp(10);
        box.addView(input, ilp);

        List<TextView> btns = new ArrayList<>();
        btns.add(act.makeSheetButton("取消", dismiss));
        TextView saveBtn = act.makeSheetButton("保存名称", () -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) return;
            try {
                fo.put("name", name);
                saveFoldersArray(arr);
            } catch (Throwable ignored) {}
            dismiss.run();
        });
        saveBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        saveBtn.setTextColor(0xFFFFFFFF);
        btns.add(saveBtn);
        act.addGridButtons(box, btns, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }

    void promptReorderFolderApps(final int folderIdx) {
        final JSONArray arr = getFoldersArray();
        final JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return;
        final List<String> keys = new ArrayList<>();
        final List<String> preservedShortcuts = new ArrayList<>();
        JSONArray cur = fo.optJSONArray("apps");
        if (cur != null) {
            for (int i = 0; i < cur.length(); i++) {
                String k = cur.optString(i, "");
                if (k.isEmpty()) continue;
                if (HomeSlotStore.isShortcutSlot(k)) {
                    if (!preservedShortcuts.contains(k)) preservedShortcuts.add(k);
                } else if (!keys.contains(k)) {
                    keys.add(k);
                }
            }
        }
        act.currentSheetDialog = AppPickerSheet.showDragReorder(
                act.appPickerHost(),
                "调整「" + fo.optString("name", "文件夹") + "」内应用顺序",
                "按住左侧手柄上下拖拽，或点击右侧箭头调整顺序（首位将用于点击直开）",
                keys,
                allApps,
                this::getSlotReorderIcon,
                ordered -> {
                    try {
                        JSONArray next = new JSONArray();
                        for (String k : ordered) next.put(k);
                        for (String scTok : preservedShortcuts) next.put(scTok);
                        fo.put("apps", next);
                        saveFoldersArray(arr);
                    } catch (Throwable ignored) {}
                });
    }

    boolean toggleFolderTapLaunchFirst(int folderIdx) {
        JSONArray arr = getFoldersArray();
        JSONObject fo = arr.optJSONObject(folderIdx);
        if (fo == null) return false;
        boolean next = !fo.optBoolean("tapLaunchFirst", false);
        try {
            fo.put("tapLaunchFirst", next);
            saveFoldersArray(arr);
        } catch (Throwable ignored) {}
        return next;
    }

    void promptAddAppToFolder(final MainActivity.AppEntry app) {
        final JSONArray arr = getFoldersArray();
        String[] items = new String[arr.length() + 1];
        for (int i = 0; i < arr.length(); i++) items[i] = arr.optJSONObject(i).optString("name", "文件夹");
        items[arr.length()] = "＋ 新建弹出式文件夹…";
        act.showSingleChoiceDialog("将「" + app.label + "」加入文件夹", items, 0, w -> {
            if (w == arr.length()) {
                promptCreateFolder(app);
                return;
            }
            try {
                JSONObject fo = arr.getJSONObject(w);
                JSONArray aList = fo.optJSONArray("apps");
                if (aList == null) { aList = new JSONArray(); fo.put("apps", aList); }
                for (int i = 0; i < aList.length(); i++) {
                    if (app.idKey.equals(aList.optString(i))) {
                        Toast.makeText(act, "「" + app.label + "」已在该文件夹中", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                aList.put(app.idKey);
                saveFoldersArray(arr);
                Toast.makeText(act, "已加入「" + fo.optString("name") + "」", Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {}
        });
    }

    void promptRenameApp(final MainActivity.AppEntry app) {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("自定义应用名称", 18f, act.theme.textPrimary, true));
        TextView tip = act.makeText("原名：" + app.rawLabel + "（留空保存即可恢复默认名称）", 12.2f, act.theme.textSecondary, false);
        tip.setPadding(0, act.dp(3), 0, act.dp(10));
        box.addView(tip);

        final EditText input = new EditText(act);
        act.styleGlassEditText(input, app.rawLabel);
        input.setText(getAliasesJson().optString(app.idKey, ""));
        input.setSingleLine(true);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<TextView> btns = new ArrayList<>();
        btns.add(act.makeSheetButton("恢复原名", () -> {
            try {
                JSONObject aliases = getAliasesJson();
                aliases.remove(app.idKey);
                act.prefs.edit().putString(K_ALIASES, aliases.toString()).apply();
                loadInstalledAppsAsync();
            } catch (Throwable ignored) {}
            dismiss.run();
        }));
        TextView saveBtn = act.makeSheetButton("保存名称", () -> {
            try {
                JSONObject aliases = getAliasesJson();
                String val = input.getText().toString().trim();
                if (val.isEmpty()) aliases.remove(app.idKey);
                else aliases.put(app.idKey, val);
                act.prefs.edit().putString(K_ALIASES, aliases.toString()).apply();
                loadInstalledAppsAsync();
            } catch (Throwable ignored) {}
            dismiss.run();
        });
        saveBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        saveBtn.setTextColor(0xFFFFFFFF);
        btns.add(saveBtn);
        act.addGridButtons(box, btns, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }

    void showHiddenAppsDialog() {
        final List<String> hid = act.getStringList(K_HIDDEN);
        if (hid.isEmpty()) {
            Toast.makeText(act, "没有隐藏的应用", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[hid.size()];
        for (int i = 0; i < hid.size(); i++) {
            MainActivity.AppEntry a = findAppByKey(hid.get(i));
            names[i] = a == null ? hid.get(i) : a.label;
        }
        act.showSingleChoiceDialog("已隐藏的应用（点选恢复显示到桌面）", names, 0, w -> {
            hid.remove(w);
            act.putStringList(K_HIDDEN, hid);
            act.rebuildStreamRows();
            Toast.makeText(act, "已恢复显示", Toast.LENGTH_SHORT).show();
        });
    }

    private File appCacheFile() {
        return new File(act.getFilesDir(), "niagara_apps_cache.json");
    }

    void writeDiskAppCache() {
        final List<MainActivity.AppEntry> copy = new ArrayList<>(allApps);
        AppExecutors.getInstance().diskIO().execute(() -> {
            try {
                JSONArray arr = new JSONArray();
                for (MainActivity.AppEntry a : copy) {
                    if (a.component == null) continue;
                    JSONArray item = new JSONArray();
                    item.put(a.component.flattenToString()).put(a.userSerial).put(a.rawLabel);
                    arr.put(item);
                }
                try (OutputStream out = new FileOutputStream(appCacheFile())) {
                    out.write(arr.toString().getBytes("UTF-8"));
                }
            } catch (Throwable ignored) {}
        });
    }

    void readDiskAppCache() {
        try {
            File f = appCacheFile();
            if (!f.exists()) return;
            byte[] buf = new byte[(int) f.length()];
            try (InputStream in = new FileInputStream(f)) {
                int off = 0, n;
                while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
            }
            JSONArray arr = new JSONArray(new String(buf, "UTF-8"));
            List<MainActivity.AppEntry> cached = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONArray r = arr.getJSONArray(i);
                ComponentName cn = ComponentName.unflattenFromString(r.getString(0));
                UserHandle u = getUserBySerial(r.getLong(1));
                if (cn != null && u != null) {
                    cached.add(buildAppEntry(cn, u, r.getString(2)));
                }
            }
            sortAppList(cached);
            allApps.clear();
            allApps.addAll(cached);
            rebuildAppKeyIndex();
            act.rebuildStreamRows();
        } catch (Throwable ignored) {}
    }
}
