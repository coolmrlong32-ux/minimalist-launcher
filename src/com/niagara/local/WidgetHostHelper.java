package com.niagara.local;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.UserHandle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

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
}
