package com.niagara.local;

import android.app.Activity;
import android.app.Dialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.UserHandle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 原生 Android 桌面微件宿主引擎 (WidgetHostHelper v2.10.0)：
 * - 支持首页顶部 Widget Stack 横向堆叠（至多 4 个）与无框透明模式；
 * - 支持将系统小组件折叠嵌入任意应用/文件夹的 Pop-up 浮层；
 * - 修复配置回调高度漏除 density 的换算问题。
 */
final class WidgetHostHelper {

    static final int HOST_ID = 0x4E4947;
    static final int REQ_BIND_WIDGET = 301;
    static final int REQ_CONF_WIDGET = 302;
    static final int MAX_STACK_WIDGETS = 4;
    private static final String K_WIDGETS = "pinned_widgets_v1";
    private static final String K_POPUP_WIDGETS = "popup_widgets_v1";
    static final String K_WIDGET_FRAMELESS = "widget_frameless_v1";
    static final String K_WIDGET_STACK_PAGE = "widget_stack_page_v1";

    static final class PinnedWidget {
        int id;
        int heightDp;

        PinnedWidget(int id, int heightDp) {
            this.id = id;
            this.heightDp = heightDp;
        }
    }

    interface WidgetActionListener {
        void onWidgetLongPress(PinnedWidget widget, AppWidgetProviderInfo info);
    }

    private final Context appCtx;
    private final AppWidgetManager manager;
    private final AppWidgetHost host;
    private boolean listening = false;
    private int pendingWidgetId = -1;
    private AppWidgetProviderInfo pendingProvider;
    private String pendingPopupOwnerKey = null;

    WidgetHostHelper(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.manager = AppWidgetManager.getInstance(this.appCtx);
        this.host = new AppWidgetHost(this.appCtx, HOST_ID);
    }

    void startListeningSafe() {
        if (listening) return;
        try {
            host.startListening();
            listening = true;
        } catch (Throwable ignored) {}
    }

    void stopListeningSafe() {
        if (!listening) return;
        try {
            host.stopListening();
        } catch (Throwable ignored) {}
        listening = false;
    }

    AppWidgetProviderInfo getInfo(int widgetId) {
        try {
            return manager != null && widgetId >= 0 ? manager.getAppWidgetInfo(widgetId) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    List<PinnedWidget> getPinnedWidgets(SharedPreferences prefs) {
        List<PinnedWidget> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(K_WIDGETS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                int id = o.optInt("id", -1);
                int h = Math.max(72, Math.min(340, o.optInt("heightDp", 136)));
                if (id >= 0) out.add(new PinnedWidget(id, h));
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void savePinnedWidgets(SharedPreferences prefs, List<PinnedWidget> list) {
        JSONArray arr = new JSONArray();
        for (PinnedWidget pw : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", pw.id);
                o.put("heightDp", pw.heightDp);
                arr.put(o);
            } catch (Throwable ignored) {}
        }
        prefs.edit().putString(K_WIDGETS, arr.toString()).apply();
    }

    private JSONObject getPopupWidgetsJson(SharedPreferences prefs) {
        try {
            return new JSONObject(prefs.getString(K_POPUP_WIDGETS, "{}"));
        } catch (Throwable ignored) {
            return new JSONObject();
        }
    }

    PinnedWidget getPopupWidget(SharedPreferences prefs, String ownerKey) {
        if (prefs == null || ownerKey == null || ownerKey.isEmpty()) return null;
        JSONObject obj = getPopupWidgetsJson(prefs).optJSONObject(ownerKey);
        if (obj == null) return null;
        int id = obj.optInt("id", -1);
        if (id < 0) return null;
        int h = Math.max(72, Math.min(320, obj.optInt("heightDp", 140)));
        return new PinnedWidget(id, h);
    }

    private void commitPopupWidget(SharedPreferences prefs, String ownerKey, int id, int heightDp) {
        if (prefs == null || ownerKey == null || ownerKey.isEmpty()) return;
        JSONObject root = getPopupWidgetsJson(prefs);
        JSONObject old = root.optJSONObject(ownerKey);
        if (old != null) {
            int oldId = old.optInt("id", -1);
            if (oldId >= 0 && oldId != id) safeDeleteWidgetId(oldId);
        }
        try {
            JSONObject node = new JSONObject();
            node.put("id", id);
            node.put("heightDp", Math.max(72, Math.min(320, heightDp)));
            root.put(ownerKey, node);
            prefs.edit().putString(K_POPUP_WIDGETS, root.toString()).apply();
        } catch (Throwable ignored) {}
    }

    void updatePopupWidgetHeight(SharedPreferences prefs, String ownerKey, int heightDp) {
        if (prefs == null || ownerKey == null) return;
        JSONObject root = getPopupWidgetsJson(prefs);
        JSONObject node = root.optJSONObject(ownerKey);
        if (node == null) return;
        try {
            node.put("heightDp", Math.max(72, Math.min(320, heightDp)));
            prefs.edit().putString(K_POPUP_WIDGETS, root.toString()).apply();
        } catch (Throwable ignored) {}
    }

    void removePopupWidget(SharedPreferences prefs, String ownerKey) {
        if (prefs == null || ownerKey == null) return;
        JSONObject root = getPopupWidgetsJson(prefs);
        JSONObject node = root.optJSONObject(ownerKey);
        if (node != null) {
            int id = node.optInt("id", -1);
            if (id >= 0) safeDeleteWidgetId(id);
            root.remove(ownerKey);
            prefs.edit().putString(K_POPUP_WIDGETS, root.toString()).apply();
        }
    }

    List<AppWidgetProviderInfo> getAllProviders() {
        try {
            List<AppWidgetProviderInfo> list = manager.getInstalledProviders();
            return list != null ? list : new ArrayList<>();
        } catch (Throwable t) {
            return new ArrayList<>();
        }
    }

    void requestAddWidget(Activity act, SharedPreferences prefs, AppWidgetProviderInfo info, Runnable onAdded) {
        requestAddWidgetInternal(act, prefs, null, info, onAdded);
    }

    void requestAddPopupWidget(Activity act, SharedPreferences prefs, String ownerKey, AppWidgetProviderInfo info, Runnable onAdded) {
        if (ownerKey == null || ownerKey.isEmpty()) return;
        requestAddWidgetInternal(act, prefs, ownerKey, info, onAdded);
    }

    private void requestAddWidgetInternal(Activity act, SharedPreferences prefs, String popupOwnerKey,
                                          AppWidgetProviderInfo info, Runnable onAdded) {
        if (act == null || info == null) return;
        if (popupOwnerKey == null && getPinnedWidgets(prefs).size() >= MAX_STACK_WIDGETS) {
            Toast.makeText(act, "首页微件堆叠最多支持 " + MAX_STACK_WIDGETS + " 个微件", Toast.LENGTH_SHORT).show();
            return;
        }
        int id = host.allocateAppWidgetId();
        pendingWidgetId = id;
        pendingProvider = info;
        pendingPopupOwnerKey = popupOwnerKey;

        boolean allowed = false;
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                UserHandle profile = info.getProfile();
                allowed = manager.bindAppWidgetIdIfAllowed(id, profile, info.provider, null);
            } else {
                allowed = manager.bindAppWidgetIdIfAllowed(id, info.provider);
            }
        } catch (Throwable ignored) {}

        if (allowed) {
            configureOrSaveWidget(act, prefs, id, info, onAdded);
        } else {
            try {
                Intent bindIntent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
                bindIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                bindIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
                if (Build.VERSION.SDK_INT >= 21) {
                    bindIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
                }
                act.startActivityForResult(bindIntent, REQ_BIND_WIDGET);
            } catch (Throwable t) {
                safeDeleteWidgetId(id);
                pendingWidgetId = -1;
                pendingProvider = null;
                pendingPopupOwnerKey = null;
                Toast.makeText(act, "当前系统禁止桌面直接绑定微件", Toast.LENGTH_SHORT).show();
            }
        }
    }

    boolean handleActivityResult(Activity act, SharedPreferences prefs, int requestCode, int resultCode, Intent data, Runnable onChanged) {
        if (requestCode == REQ_BIND_WIDGET) {
            int id = data != null ? data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) : pendingWidgetId;
            AppWidgetProviderInfo info = pendingProvider != null ? pendingProvider : (id >= 0 ? manager.getAppWidgetInfo(id) : null);
            if (resultCode == Activity.RESULT_OK && id >= 0 && info != null) {
                configureOrSaveWidget(act, prefs, id, info, onChanged);
            } else {
                if (id >= 0) safeDeleteWidgetId(id);
                pendingWidgetId = -1;
                pendingProvider = null;
                pendingPopupOwnerKey = null;
            }
            return true;
        }
        if (requestCode == REQ_CONF_WIDGET) {
            int id = data != null ? data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) : pendingWidgetId;
            if (resultCode == Activity.RESULT_OK && id >= 0) {
                AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
                float dens = Math.max(1f, act.getResources().getDisplayMetrics().density);
                int defaultH = info != null ? Math.max(88, Math.min(220, Math.round(info.minHeight / dens))) : 136;
                if (pendingPopupOwnerKey != null) {
                    commitPopupWidget(prefs, pendingPopupOwnerKey, id, defaultH);
                } else {
                    commitPinnedWidget(prefs, id, defaultH);
                }
                if (onChanged != null) onChanged.run();
            } else if (id >= 0) {
                safeDeleteWidgetId(id);
            }
            pendingWidgetId = -1;
            pendingProvider = null;
            pendingPopupOwnerKey = null;
            return true;
        }
        return false;
    }

    private void configureOrSaveWidget(Activity act, SharedPreferences prefs, int id, AppWidgetProviderInfo info, Runnable onAdded) {
        if (info.configure != null) {
            try {
                pendingWidgetId = id;
                pendingProvider = info;
                host.startAppWidgetConfigureActivityForResult(act, id, 0, REQ_CONF_WIDGET, null);
                return;
            } catch (Throwable ignored) {}
        }
        float dens = Math.max(1f, act.getResources().getDisplayMetrics().density);
        int defaultH = Math.max(88, Math.min(220, Math.round(info.minHeight / dens)));
        if (defaultH < 88) defaultH = 136;
        if (pendingPopupOwnerKey != null) {
            commitPopupWidget(prefs, pendingPopupOwnerKey, id, defaultH);
        } else {
            commitPinnedWidget(prefs, id, defaultH);
        }
        pendingWidgetId = -1;
        pendingProvider = null;
        pendingPopupOwnerKey = null;
        if (onAdded != null) onAdded.run();
    }

    private void commitPinnedWidget(SharedPreferences prefs, int id, int heightDp) {
        List<PinnedWidget> list = getPinnedWidgets(prefs);
        for (PinnedWidget pw : list) {
            if (pw.id == id) return;
        }
        list.add(new PinnedWidget(id, heightDp));
        savePinnedWidgets(prefs, list);
    }

    void updateWidgetHeight(SharedPreferences prefs, int widgetId, int heightDp) {
        List<PinnedWidget> list = getPinnedWidgets(prefs);
        for (PinnedWidget pw : list) {
            if (pw.id == widgetId) {
                pw.heightDp = heightDp;
                break;
            }
        }
        savePinnedWidgets(prefs, list);
    }

    void moveWidget(SharedPreferences prefs, int widgetId, int delta) {
        List<PinnedWidget> list = getPinnedWidgets(prefs);
        int idx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == widgetId) {
                idx = i;
                break;
            }
        }
        int target = idx + delta;
        if (idx >= 0 && target >= 0 && target < list.size()) {
            PinnedWidget item = list.remove(idx);
            list.add(target, item);
            savePinnedWidgets(prefs, list);
        }
    }

    void removeWidget(SharedPreferences prefs, int widgetId) {
        List<PinnedWidget> list = getPinnedWidgets(prefs);
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i).id == widgetId) list.remove(i);
        }
        savePinnedWidgets(prefs, list);
        safeDeleteWidgetId(widgetId);
    }

    private void safeDeleteWidgetId(int id) {
        try {
            host.deleteAppWidgetId(id);
        } catch (Throwable ignored) {}
    }

    View createWidgetView(Activity act, PinnedWidget pw, int widthDp, boolean frameless,
                          AuroraTheme theme, float dp, final WidgetActionListener actionListener) {
        if (act == null || pw == null) return null;
        final AppWidgetProviderInfo info = getInfo(pw.id);
        if (info == null) return null;
        try {
            AppWidgetHostView hv = host.createView(act, pw.id, info);
            hv.setAppWidget(pw.id, info);
            Bundle opts = new Bundle();
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, pw.heightDp);
            opts.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, pw.heightDp);
            hv.updateAppWidgetOptions(opts);

            FrameLayout wrap = new FrameLayout(act);
            if (frameless) {
                wrap.setBackground(null);
                wrap.setPadding(0, 0, 0, 0);
            } else {
                wrap.setBackground(theme.glassCard(dp, 18));
                wrap.setClipToPadding(true);
                int pad = Math.round(4 * dp);
                wrap.setPadding(pad, pad, pad, pad);
            }
            wrap.addView(hv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(pw.heightDp * dp), Gravity.CENTER));
            View.OnLongClickListener longL = v -> {
                if (actionListener != null) actionListener.onWidgetLongPress(pw, info);
                return true;
            };
            wrap.setOnLongClickListener(longL);
            hv.setOnLongClickListener(longL);
            return wrap;
        } catch (Throwable ignored) {
            return null;
        }
    }

    void populateWidgetStack(Activity act, SharedPreferences prefs, NiagaraWidgetStackView stackView,
                             AuroraTheme theme, float dp, final WidgetActionListener actionListener) {
        if (stackView == null) return;
        List<PinnedWidget> pinned = getPinnedWidgets(prefs);
        if (pinned.isEmpty()) {
            stackView.setPages(null, 0);
            return;
        }
        startListeningSafe();

        boolean frameless = prefs.getBoolean(K_WIDGET_FRAMELESS, true);
        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        int widthDp = Math.max(200, Math.round((screenW - 56 * dp) / dp));
        List<View> views = new ArrayList<>();
        for (final PinnedWidget pw : pinned) {
            View v = createWidgetView(act, pw, widthDp, frameless, theme, dp, actionListener);
            if (v != null) views.add(v);
        }
        int savedPage = prefs.getInt(K_WIDGET_STACK_PAGE, 0);
        stackView.setPageChangeListener(p -> prefs.edit().putInt(K_WIDGET_STACK_PAGE, p).apply());
        stackView.setPages(views, savedPage);
    }

    void populateWidgets(Activity act, SharedPreferences prefs, LinearLayout container, AuroraTheme theme, float dp,
                         final WidgetActionListener actionListener) {
        if (container == null) return;
        container.removeAllViews();
        List<PinnedWidget> pinned = getPinnedWidgets(prefs);
        if (pinned.isEmpty()) {
            container.setVisibility(View.GONE);
            return;
        }
        startListeningSafe();

        boolean frameless = prefs.getBoolean(K_WIDGET_FRAMELESS, true);
        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        int widthDp = Math.max(200, Math.round((screenW - 56 * dp) / dp));

        for (final PinnedWidget pw : pinned) {
            View wrap = createWidgetView(act, pw, widthDp, frameless, theme, dp, actionListener);
            if (wrap == null) continue;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Math.round(8 * dp);
            container.addView(wrap, lp);
        }
        container.setVisibility(container.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    // ---------- 微件管理器与分组搜索选择器 (从 MainActivity 抽离) ----------

    interface SingleAppPicker {
        void pickApp(String title, MainActivity.AppEntryCallback cb);
    }

    void showWidgetManagerDialog(final MainActivity act, final SingleAppPicker appPicker) {
        final SharedPreferences prefs = act.prefs;
        final AuroraTheme theme = act.theme;
        final float dpUnit = act.dpUnit;
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText("桌面微件中心 (Widget Stack)", 18f, theme.textPrimary, true));
        TextView tip = act.makeText("支持首页多微件横滑堆叠（最多 4 个）与无边框透明融入，或为任意应用/文件夹绑定专属 Pop-up 微件。",
                12.2f, theme.textSecondary, false);
        tip.setPadding(0, act.dp(3), 0, act.dp(10));
        box.addView(tip);

        final List<PinnedWidget> pinned = getPinnedWidgets(prefs);
        if (!pinned.isEmpty()) {
            act.addSheetSectionHeader(box, "首页微件堆叠 (" + pinned.size() + "/" + MAX_STACK_WIDGETS + ")");
            for (int i = 0; i < pinned.size(); i++) {
                final int pos = i;
                final PinnedWidget pw = pinned.get(i);
                AppWidgetProviderInfo info = getInfo(pw.id);
                String wName = info != null ? String.valueOf(info.loadLabel(act.getPackageManager())) : ("微件 #" + pw.id);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(theme.sheetTileCard(dpUnit, 14));
                row.setPadding(act.dp(12), act.dp(9), act.dp(8), act.dp(9));

                TextView tv = act.makeText((pos + 1) + ". " + wName + " (" + pw.heightDp + "dp)",
                        13.5f, theme.textPrimary, true);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setOnClickListener(v -> {
                    dismiss.run();
                    act.showSingleChoiceDialog("调整「" + wName + "」高度",
                            new String[]{"紧凑 (96dp)", "标准 (136dp)", "宽展 (196dp)"}, 1, w -> {
                                int h = w == 0 ? 96 : (w == 2 ? 196 : 136);
                                updateWidgetHeight(prefs, pw.id, h);
                                act.refreshHomeWidgets();
                            });
                });
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (pos > 0) {
                    TextView up = act.makeSheetButton("↑", () -> {
                        moveWidget(prefs, pw.id, -1);
                        act.refreshHomeWidgets();
                        dismiss.run();
                        showWidgetManagerDialog(act, appPicker);
                    });
                    up.setPadding(act.dp(10), act.dp(6), act.dp(10), act.dp(6));
                    row.addView(up);
                }
                if (pos < pinned.size() - 1) {
                    TextView dn = act.makeSheetButton("↓", () -> {
                        moveWidget(prefs, pw.id, 1);
                        act.refreshHomeWidgets();
                        dismiss.run();
                        showWidgetManagerDialog(act, appPicker);
                    });
                    dn.setPadding(act.dp(10), act.dp(6), act.dp(10), act.dp(6));
                    row.addView(dn);
                }
                TextView del = act.makeSheetButton("✕", () -> {
                    removeWidget(prefs, pw.id);
                    act.refreshHomeWidgets();
                    dismiss.run();
                    showWidgetManagerDialog(act, appPicker);
                });
                del.setPadding(act.dp(10), act.dp(6), act.dp(10), act.dp(6));
                row.addView(del);

                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = act.dp(6);
                box.addView(row, rlp);
            }
        }

        act.addSheetSectionHeader(box, "添加系统微件");
        final boolean[] targetPopup = {false};
        final TextView stackModeBtn = act.makeSheetButton("添加到首页堆叠", null);
        final TextView popupModeBtn = act.makeSheetButton("绑定到应用 Pop-up", null);
        Runnable syncModeBtns = () -> {
            stackModeBtn.setBackground(targetPopup[0] ? theme.sheetTileCard(dpUnit, 14) : theme.accentGlowPill(dpUnit, 14));
            stackModeBtn.setTextColor(targetPopup[0] ? theme.textPrimary : theme.accent);
            popupModeBtn.setBackground(targetPopup[0] ? theme.accentGlowPill(dpUnit, 14) : theme.sheetTileCard(dpUnit, 14));
            popupModeBtn.setTextColor(targetPopup[0] ? theme.accent : theme.textPrimary);
        };
        stackModeBtn.setOnClickListener(v -> { targetPopup[0] = false; syncModeBtns.run(); });
        popupModeBtn.setOnClickListener(v -> { targetPopup[0] = true; syncModeBtns.run(); });
        syncModeBtns.run();
        List<TextView> modeRow = new ArrayList<>();
        modeRow.add(stackModeBtn);
        modeRow.add(popupModeBtn);
        act.addGridButtons(box, modeRow, 2);

        TextView browseBtn = act.makeSheetButton("浏览并搜索全部系统微件（按应用分组） →", () -> {
            dismiss.run();
            if (targetPopup[0] && appPicker != null) {
                appPicker.pickApp("选择要绑定 Pop-up 微件的应用", app ->
                        showWidgetPickerForPopup(act, app.idKey, app.label));
            } else {
                openWidgetProviderPickerDialog(act, "添加微件到首页堆叠", null, () -> {
                    act.refreshHomeWidgets();
                    Toast.makeText(act, "已添加微件到首页堆叠", Toast.LENGTH_SHORT).show();
                });
            }
        });
        browseBtn.setBackground(theme.solidAccentButton(dpUnit, 15));
        browseBtn.setTextColor(0xFFFFFFFF);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = act.dp(8);
        box.addView(browseBtn, blp);

        holder[0] = act.showBottomSheetDialog(box);
    }

    void showWidgetPickerForPopup(final MainActivity act, final String ownerKey, final String ownerLabel) {
        openWidgetProviderPickerDialog(act, "为「" + ownerLabel + "」绑定 Pop-up 微件", ownerKey, () ->
                Toast.makeText(act, "已绑定「" + ownerLabel + "」Pop-up 微件，右滑该行即可展开", Toast.LENGTH_SHORT).show());
    }

    void showManagePopupWidgetDialog(final MainActivity act, final String ownerKey,
                                     final String ownerLabel, final PinnedWidget pw) {
        if (pw == null) return;
        act.showSingleChoiceDialog("管理「" + ownerLabel + "」Pop-up 微件 (" + pw.heightDp + "dp)",
                new String[]{"紧凑高度 (96dp)", "标准高度 (140dp)", "宽展高度 (200dp)", "更换其他微件", "移除此内嵌微件"},
                1, w -> {
                    if (w == 0) updatePopupWidgetHeight(act.prefs, ownerKey, 96);
                    else if (w == 1) updatePopupWidgetHeight(act.prefs, ownerKey, 140);
                    else if (w == 2) updatePopupWidgetHeight(act.prefs, ownerKey, 200);
                    else if (w == 3) {
                        showWidgetPickerForPopup(act, ownerKey, ownerLabel);
                        return;
                    } else if (w == 4) {
                        removePopupWidget(act.prefs, ownerKey);
                        Toast.makeText(act, "已移除内嵌微件", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Toast.makeText(act, "已调整 Pop-up 微件尺寸", Toast.LENGTH_SHORT).show();
                });
    }

    void openWidgetProviderPickerDialog(final MainActivity act, final String title,
                                        final String popupOwnerKey, final Runnable onAdded) {
        final List<AppWidgetProviderInfo> providers = getAllProviders();
        final PackageManager pm = act.getPackageManager();
        final Map<String, String> pkgLabelCache = new HashMap<>();

        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText(title, 17.5f, act.theme.textPrimary, true));
        final EditText searchBox = new EditText(act);
        act.styleGlassEditText(searchBox, "搜索微件或所属应用名称（共 " + providers.size() + " 个）");
        searchBox.setSingleLine(true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = act.dp(8);
        slp.bottomMargin = act.dp(6);
        box.addView(searchBox, slp);

        final LinearLayout listWrap = new LinearLayout(act);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        box.addView(listWrap);

        final Runnable render = () -> {
            listWrap.removeAllViews();
            String q = searchBox.getText().toString().trim().toLowerCase(Locale.ROOT);
            Map<String, List<AppWidgetProviderInfo>> grouped = new LinkedHashMap<>();
            List<AppWidgetProviderInfo> sorted = new ArrayList<>(providers);
            Collections.sort(sorted, (a, b) -> {
                String pa = getAppLabelByPkg(pm, pkgLabelCache, a.provider.getPackageName());
                String pb = getAppLabelByPkg(pm, pkgLabelCache, b.provider.getPackageName());
                int cmp = pa.compareToIgnoreCase(pb);
                if (cmp != 0) return cmp;
                return String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm)));
            });
            for (AppWidgetProviderInfo info : sorted) {
                if (info == null || info.provider == null) continue;
                String appLabel = getAppLabelByPkg(pm, pkgLabelCache, info.provider.getPackageName());
                String wLabel = String.valueOf(info.loadLabel(pm));
                if (wLabel.isEmpty()) wLabel = info.provider.getShortClassName();
                if (!q.isEmpty()) {
                    String al = appLabel.toLowerCase(Locale.ROOT);
                    String wl = wLabel.toLowerCase(Locale.ROOT);
                    String[] pyKeys = PinyinEngine.buildSearchKeys(appLabel + wLabel);
                    if (!al.contains(q) && !wl.contains(q) && !pyKeys[0].contains(q) && !pyKeys[1].contains(q)) {
                        continue;
                    }
                }
                List<AppWidgetProviderInfo> bucket = grouped.get(appLabel);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    grouped.put(appLabel, bucket);
                }
                bucket.add(info);
            }
            if (grouped.isEmpty()) {
                listWrap.addView(act.makeText("没有匹配的系统微件", 13f, act.theme.textSecondary, false));
                return;
            }
            for (Map.Entry<String, List<AppWidgetProviderInfo>> e : grouped.entrySet()) {
                act.addSheetSectionHeader(listWrap, e.getKey() + " (" + e.getValue().size() + ")");
                List<TextView> btns = new ArrayList<>();
                for (final AppWidgetProviderInfo info : e.getValue()) {
                    String wl = String.valueOf(info.loadLabel(pm));
                    if (wl.isEmpty()) wl = info.provider.getShortClassName();
                    btns.add(act.makeSheetButton(wl, () -> {
                        dismiss.run();
                        if (popupOwnerKey != null) {
                            requestAddPopupWidget(act, act.prefs, popupOwnerKey, info, onAdded);
                        } else {
                            requestAddWidget(act, act.prefs, info, onAdded);
                        }
                    }));
                }
                act.addGridButtons(listWrap, btns, 2);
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

    private static String getAppLabelByPkg(PackageManager pm, Map<String, String> cache, String pkg) {
        String hit = cache.get(pkg);
        if (hit != null) return hit;
        String label = pkg;
        try {
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (cs != null && cs.length() > 0) label = cs.toString().trim();
        } catch (Throwable ignored) {}
        cache.put(pkg, label);
        return label;
    }
}
