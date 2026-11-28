package com.niagara.local;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 桌面全域手势路由、原地排序与悬浮圆钮双独立动作引擎 (HomeGestureRouter v3.0.0)：
 * - 处理首页行右滑 Pop-up / 左滑消通知 / 原地拖拽 ≡ 排序 / 上下边界橡皮筋导引 / 双击空白锁屏；
 * - 托管悬浮圆钮 10 种轻点与上滑独立动作绑定与目标选择器（应用 / 快捷方式 / 文件夹 / 手电 / 媒体 / 通知栏）。
 */
final class HomeGestureRouter {

    static final String K_COIN_TAP_ACTION = "coin_tap_action_v1";
    static final String K_COIN_TAP_TARGET = "coin_tap_target_v1";
    static final String K_COIN_UP_ACTION = "coin_up_action_v1";
    static final String K_COIN_UP_TARGET = "coin_up_target_v1";
    static final String K_COIN_LEFT = "coin_left_v1";

    static final int COIN_ACT_RECENTS = 0;
    static final int COIN_ACT_SEARCH = 1;
    static final int COIN_ACT_ASSIST = 2;
    static final int COIN_ACT_HIDE = 3;
    static final int COIN_ACT_LAUNCH_APP = 4;
    static final int COIN_ACT_LAUNCH_SHORTCUT = 5;
    static final int COIN_ACT_OPEN_FOLDER = 6;
    static final int COIN_ACT_FLASHLIGHT = 7;
    static final int COIN_ACT_NOTIF_SHADE = 8;
    static final int COIN_ACT_MEDIA_TOGGLE = 9;

    static final String[] COIN_ACTIONS = {
            "多任务后台卡片",
            "极速搜索（原生模式）",
            "唤醒小布语音助手",
            "隐藏悬浮按钮",
            "启动指定应用",
            "启动指定快捷方式",
            "弹出指定文件夹",
            "手电筒开关",
            "展开通知栏",
            "媒体播放 / 暂停"
    };
    private static final int[] COIN_UP_ACTION_CODES = {-1, 0, 1, 2, 4, 5, 6, 7, 8, 9};
    private static final String[] COIN_UP_ACTION_LABELS = {
            "切换首页 / 全部应用（默认）",
            "多任务后台卡片",
            "极速搜索（原生模式）",
            "唤醒小布语音助手",
            "启动指定应用",
            "启动指定快捷方式",
            "弹出指定文件夹",
            "手电筒开关",
            "展开通知栏",
            "媒体播放 / 暂停"
    };

    private final MainActivity act;
    final GestureDetector gestureDetector;
    private float touchStartX, touchStartY;
    private int swipedRowPos = -1;
    private View swipedRowView = null;
    private boolean rowSwiping = false;
    private boolean rightRowSwiping = false;
    private boolean rightSwipeThresholdTicked = false;
    private boolean leftSwipeThresholdTicked = false;
    private int touchSlopPx = 0;
    private boolean touchDownOnAppRow = false;
    private boolean touchDownInHeader = false;
    private boolean verticalPreludeDragging = false;
    private boolean verticalPreludeDirUp = false;
    private long lastDoubleTapLock = 0L;
    private boolean torchActive = false;

    interface StringPickCallback { void onPick(String value); }
    interface FolderPickCallback { void onPick(String folderId, String name); }

    HomeGestureRouter(MainActivity act) {
        this.act = act;
        this.gestureDetector = new GestureDetector(act, screenGestureListener);
    }

    // ---------- 悬浮圆钮双独立动作 ----------

    void applyCoinButtonConfig() {
        if (act.coinButton == null) return;
        int actCode = act.prefs.getInt(K_COIN_TAP_ACTION, COIN_ACT_SEARCH);
        if (actCode == COIN_ACT_SEARCH) act.coinButton.setIconMode(NiagaraCoinButton.ICON_SEARCH);
        else if (actCode == COIN_ACT_ASSIST) act.coinButton.setIconMode(NiagaraCoinButton.ICON_ASSIST);
        else if (actCode == COIN_ACT_NOTIF_SHADE) act.coinButton.setIconMode(NiagaraCoinButton.ICON_NOTIFS);
        else if (actCode == COIN_ACT_MEDIA_TOGGLE) act.coinButton.setIconMode(NiagaraCoinButton.ICON_MEDIA);
        else if (actCode == COIN_ACT_LAUNCH_APP || actCode == COIN_ACT_LAUNCH_SHORTCUT) {
            act.coinButton.setIconMode(NiagaraCoinButton.ICON_APPS);
        } else if (actCode == COIN_ACT_OPEN_FOLDER) act.coinButton.setIconMode(NiagaraCoinButton.ICON_FOLDER);
        else act.coinButton.setIconMode(NiagaraCoinButton.ICON_RECENTS);
        act.coinButton.setUserHidden(actCode == COIN_ACT_HIDE);
    }

    void setupCoinButtonCallbacks() {
        act.coinButton.setCallback(new NiagaraCoinButton.ActionCallback() {
            @Override public void onTap() {
                executeCoinAction(act.prefs.getInt(K_COIN_TAP_ACTION, COIN_ACT_SEARCH),
                        act.prefs.getString(K_COIN_TAP_TARGET, ""));
            }
            @Override public void onSwipeUp() {
                int upAct = act.prefs.getInt(K_COIN_UP_ACTION, -1);
                if (upAct < 0) act.streamAdapterCtrl.switchStreamMode(!act.inAllAppsMode);
                else executeCoinAction(upAct, act.prefs.getString(K_COIN_UP_TARGET, ""));
            }
            @Override public void onSwipeDown() {
                if (act.searchActive || act.inAllAppsMode) act.returnToHomeFavorites();
                else expandSystemNotificationPanel();
            }
            @Override public void onSwipeLeft() {
                if (act.searchActive || act.inAllAppsMode) act.returnToHomeFavorites();
                else if (act.prefs.getInt(K_COIN_TAP_ACTION, COIN_ACT_SEARCH) == COIN_ACT_SEARCH) {
                    quickLaunchRecentsOverview();
                } else {
                    act.searchCtrl.openInstantSearch();
                }
            }
            @Override public void onLongPress() {
                act.openControlCenterSheet();
            }
        });
    }

    void executeCoinAction(int actCode, String target) {
        if (actCode == COIN_ACT_SEARCH) {
            if (act.searchActive) act.searchCtrl.closeInstantSearch();
            else act.searchCtrl.openInstantSearch();
        } else if (actCode == COIN_ACT_ASSIST) {
            if (!act.appRepo.launchColorOsXiaoBu()) act.searchCtrl.openInstantSearch();
        } else if (actCode == COIN_ACT_LAUNCH_APP) {
            MainActivity.AppEntry app = act.appRepo.findAppByKey(target);
            if (app != null) act.appRepo.launchApp(app, act.coinButton);
            else Toast.makeText(act, "请在控制中心绑定悬浮按钮的目标应用", Toast.LENGTH_SHORT).show();
        } else if (actCode == COIN_ACT_LAUNCH_SHORTCUT) {
            if (!act.appRepo.startShortcutToken(target)) {
                Toast.makeText(act, "未能启动所选快捷方式，请重新绑定", Toast.LENGTH_SHORT).show();
            }
        } else if (actCode == COIN_ACT_OPEN_FOLDER) {
            int fi = HomeSlotStore.findFolderIndexById(act.appRepo.getFoldersArray(), target);
            if (fi >= 0 && act.popupController != null) {
                if (act.inAllAppsMode || act.searchActive) act.returnToHomeFavorites();
                act.popupController.showFolderPopup(findFolderRowViewOrFallback(fi), fi, false);
            } else {
                Toast.makeText(act, "未找到目标文件夹，请重新绑定", Toast.LENGTH_SHORT).show();
            }
        } else if (actCode == COIN_ACT_FLASHLIGHT) {
            toggleFlashlight();
        } else if (actCode == COIN_ACT_NOTIF_SHADE) {
            expandSystemNotificationPanel();
        } else if (actCode == COIN_ACT_MEDIA_TOGGLE) {
            toggleMediaPlaybackFromCoin();
        } else {
            quickLaunchRecentsOverview();
        }
    }

    private View findFolderRowViewOrFallback(int folderIdx) {
        if (act.streamListView != null && act.streamAdapterCtrl != null) {
            int first = act.streamListView.getFirstVisiblePosition();
            int headerCount = act.streamListView.getHeaderViewsCount();
            List<MainActivity.StreamRow> rows = act.streamAdapterCtrl.streamRows;
            for (int i = 0; i < act.streamListView.getChildCount(); i++) {
                int pos = (first + i) - headerCount;
                if (pos >= 0 && pos < rows.size()) {
                    MainActivity.StreamRow r = rows.get(pos);
                    if (r.type == MainActivity.StreamRow.TYPE_FOLDER && r.folderIdx == folderIdx) {
                        return act.streamListView.getChildAt(i);
                    }
                }
            }
        }
        return act.coinButton != null ? act.coinButton : act.workspaceMainColumn;
    }

    private void toggleFlashlight() {
        try {
            CameraManager cm = (CameraManager) act.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Boolean hasFlash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash)
                        && (facing == null || facing == CameraCharacteristics.LENS_FACING_BACK)) {
                    torchActive = !torchActive;
                    cm.setTorchMode(id, torchActive);
                    Toast.makeText(act, torchActive ? "手电筒已开启" : "手电筒已关闭", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            Toast.makeText(act, "当前设备不支持闪光灯控制", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(act, "无法切换手电筒", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleMediaPlaybackFromCoin() {
        if (act.mediaAgendaCtrl.activeMediaController == null) act.mediaAgendaCtrl.bindActiveMediaSession();
        if (act.mediaAgendaCtrl.activeMediaController == null) {
            Toast.makeText(act, "当前无活跃媒体会话", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            PlaybackState st = act.mediaAgendaCtrl.activeMediaController.getPlaybackState();
            boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
            if (playing) act.mediaAgendaCtrl.activeMediaController.getTransportControls().pause();
            else act.mediaAgendaCtrl.activeMediaController.getTransportControls().play();
        } catch (Throwable ignored) {}
    }

    void quickLaunchRecentsOverview() {
        boolean ok = GestureLockService.openRecentsOverview();
        if (!ok) {
            Toast.makeText(act, "提示：开启无障碍服务即可一键呼出系统多任务后台", Toast.LENGTH_SHORT).show();
            try { act.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable ignored) {}
        }
    }

    String formatCoinActionName(int actCode, String target, boolean isUpGesture) {
        if (isUpGesture && actCode < 0) return COIN_UP_ACTION_LABELS[0];
        String base = (actCode >= 0 && actCode < COIN_ACTIONS.length) ? COIN_ACTIONS[actCode] : COIN_ACTIONS[0];
        if (actCode == COIN_ACT_LAUNCH_APP && target != null && !target.isEmpty()) {
            MainActivity.AppEntry app = act.appRepo.findAppByKey(target);
            if (app != null) return "启动：" + app.label;
        } else if (actCode == COIN_ACT_LAUNCH_SHORTCUT && target != null && !target.isEmpty()) {
            ShortcutInfo sc = act.appRepo.resolvePinnedShortcut(target);
            if (sc != null && sc.getShortLabel() != null) return "快捷方式：" + sc.getShortLabel();
        } else if (actCode == COIN_ACT_OPEN_FOLDER && target != null && !target.isEmpty()) {
            int fi = HomeSlotStore.findFolderIndexById(act.appRepo.getFoldersArray(), target);
            JSONObject fo = fi >= 0 ? act.appRepo.getFoldersArray().optJSONObject(fi) : null;
            if (fo != null) return "弹出：" + fo.optString("name", "文件夹");
        }
        return base;
    }

    void showCoinActionPickerDialog() {
        showCoinActionConfigurator("悬浮按钮轻点动作", COIN_ACTIONS, null,
                K_COIN_TAP_ACTION, K_COIN_TAP_TARGET, COIN_ACT_SEARCH, this::applyCoinButtonConfig);
    }

    void showCoinUpActionPickerDialog() {
        showCoinActionConfigurator("悬浮按钮上滑动作", COIN_UP_ACTION_LABELS, COIN_UP_ACTION_CODES,
                K_COIN_UP_ACTION, K_COIN_UP_TARGET, -1, null);
    }

    private void showCoinActionConfigurator(final String title, final String[] labels, final int[] codes,
                                            final String actionKey, final String targetKey,
                                            final int defaultCode, final Runnable afterChange) {
        int curCode = act.prefs.getInt(actionKey, defaultCode);
        int curIdx = 0;
        if (codes == null) {
            curIdx = Math.max(0, Math.min(labels.length - 1, curCode));
        } else {
            for (int i = 0; i < codes.length; i++) if (codes[i] == curCode) { curIdx = i; break; }
        }
        act.showSingleChoiceDialog(title, labels, curIdx, idx -> {
            final int chosen = codes == null ? idx : codes[idx];
            if (chosen == COIN_ACT_LAUNCH_APP) {
                pickSingleAppForBinding("选择「" + title + "」要启动的应用", app -> {
                    act.prefs.edit().putInt(actionKey, chosen).putString(targetKey, app.idKey).apply();
                    if (afterChange != null) afterChange.run();
                    Toast.makeText(act, "已绑定：" + app.label, Toast.LENGTH_SHORT).show();
                });
            } else if (chosen == COIN_ACT_LAUNCH_SHORTCUT) {
                pickShortcutTokenForBinding("选择要绑定的应用快捷方式", tok -> {
                    act.prefs.edit().putInt(actionKey, chosen).putString(targetKey, tok).apply();
                    if (afterChange != null) afterChange.run();
                    Toast.makeText(act, "已绑定快捷方式", Toast.LENGTH_SHORT).show();
                });
            } else if (chosen == COIN_ACT_OPEN_FOLDER) {
                pickFolderIdForBinding("选择要弹出的文件夹", (fid, name) -> {
                    act.prefs.edit().putInt(actionKey, chosen).putString(targetKey, fid).apply();
                    if (afterChange != null) afterChange.run();
                    Toast.makeText(act, "已绑定文件夹：" + name, Toast.LENGTH_SHORT).show();
                });
            } else {
                act.prefs.edit().putInt(actionKey, chosen).remove(targetKey).apply();
                if (afterChange != null) afterChange.run();
                Toast.makeText(act, "已设为：" + labels[idx], Toast.LENGTH_SHORT).show();
            }
        });
    }

    void pickSingleAppForBinding(final String title, final MainActivity.AppEntryCallback cb) {
        final Set<String> hidden = new HashSet<>(act.getStringList(AppRepository.K_HIDDEN));
        final List<MainActivity.AppEntry> candidates = new ArrayList<>();
        for (MainActivity.AppEntry a : act.appRepo.allApps) {
            if (a != act.appRepo.virtualSettingsApp && !hidden.contains(a.idKey)) candidates.add(a);
        }
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText(title, 17.5f, act.theme.textPrimary, true));
        final EditText searchBox = new EditText(act);
        act.styleGlassEditText(searchBox, "输入应用名或拼音筛选…");
        searchBox.setSingleLine(true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = act.dp(8);
        slp.bottomMargin = act.dp(6);
        box.addView(searchBox, slp);

        final LinearLayout grid = new LinearLayout(act);
        grid.setOrientation(LinearLayout.VERTICAL);
        box.addView(grid);

        final Runnable render = () -> {
            grid.removeAllViews();
            String q = searchBox.getText().toString().trim().toLowerCase(Locale.ROOT).replace(" ", "");
            List<TextView> btns = new ArrayList<>();
            for (final MainActivity.AppEntry a : candidates) {
                if (!q.isEmpty() && act.searchCtrl.matchRank(a, q) < 0) continue;
                btns.add(act.makeSheetButton(a.label, () -> {
                    dismiss.run();
                    cb.onSelect(a);
                }));
            }
            act.addGridButtons(grid, btns, 2);
        };
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { render.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        render.run();
        holder[0] = act.showBottomSheetDialog(box);
    }

    private void pickShortcutTokenForBinding(final String title, final StringPickCallback cb) {
        final List<String> tokens = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        for (String s : act.homeSlots) {
            if (HomeSlotStore.isShortcutSlot(s)) {
                ShortcutInfo sc = act.appRepo.resolvePinnedShortcut(s);
                MainActivity.AppEntry owner = act.appRepo.resolveShortcutOwner(s);
                String lbl = sc != null && sc.getShortLabel() != null ? sc.getShortLabel().toString() : s;
                tokens.add(s);
                labels.add((owner != null ? owner.label + " · " : "") + lbl);
            }
        }
        for (MainActivity.ShortcutSearchEntry e : act.appRepo.cachedShortcuts) {
            if (e.shortcut == null || e.owner == null) continue;
            String tok = HomeSlotStore.makeShortcutSlot(e.shortcut.getPackage(), e.shortcut.getId(), e.owner.userSerial);
            if (tokens.contains(tok)) continue;
            tokens.add(tok);
            labels.add(e.owner.label + " · " + e.label);
            if (tokens.size() >= 30) break;
        }
        if (tokens.isEmpty()) {
            Toast.makeText(act, "当前暂无可用应用快捷方式，请先在应用列表右滑固定一个快捷方式", Toast.LENGTH_LONG).show();
            return;
        }
        act.showSingleChoiceDialog(title, labels.toArray(new String[0]), 0, idx -> cb.onPick(tokens.get(idx)));
    }

    private void pickFolderIdForBinding(final String title, final FolderPickCallback cb) {
        JSONArray arr = act.appRepo.getFoldersArray();
        HomeSlotStore.ensureFolderIds(arr);
        if (arr.length() == 0) {
            Toast.makeText(act, "暂无弹出式文件夹，请先在控制中心新建一个文件夹", Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] names = new String[arr.length()];
        final String[] ids = new String[arr.length()];
        for (int i = 0; i < arr.length(); i++) {
            JSONObject fo = arr.optJSONObject(i);
            names[i] = fo != null ? fo.optString("name", "文件夹") : "文件夹";
            ids[i] = fo != null ? fo.optString("id", "") : "";
        }
        act.showSingleChoiceDialog(title, names, 0, idx -> cb.onPick(ids[idx], names[idx]));
    }

    // ---------- 首页原地混排拖拽 ----------

    void enterHomeReorderMode() {
        if (act.homeReorderMode) return;
        if (act.popupController != null && act.popupController.isShowing()) act.popupController.dismiss(false);
        if (act.glancePopup != null && act.glancePopup.isShowing()) act.glancePopup.dismiss(false);
        if (act.currentSheetDialog != null && act.currentSheetDialog.isShowing()) act.currentSheetDialog.dismiss();
        if (act.inAllAppsMode || act.searchActive) act.returnToHomeFavorites();
        act.homeReorderMode = true;
        act.homeDraggingRow = -1;
        if (act.homeReorderDonePill != null) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) act.homeReorderDonePill.getLayoutParams();
            lp.bottomMargin = act.currentNavBottomPx + act.dp(22);
            act.homeReorderDonePill.setLayoutParams(lp);
            act.homeReorderDonePill.setVisibility(View.VISIBLE);
            act.homeReorderDonePill.bringToFront();
        }
        if (act.coinButton != null) act.coinButton.animate().alpha(0f).scaleX(0.8f).scaleY(0.8f).setDuration(150).start();
        act.rebuildStreamRows();
        Toast.makeText(act, "已进入首页原地排序：拖拽右侧 ≡ 手柄，或点按底部完成", Toast.LENGTH_SHORT).show();
    }

    void exitHomeReorderMode(boolean save) {
        if (!act.homeReorderMode) return;
        act.homeReorderMode = false;
        act.homeDraggingRow = -1;
        if (save) HomeSlotStore.saveSlots(act.prefs, act.homeSlots, true);
        if (act.homeReorderDonePill != null) act.homeReorderDonePill.setVisibility(View.GONE);
        if (act.coinButton != null) act.coinButton.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        act.rebuildStreamRows();
    }

    private void swapHomeDragRows(int fromPos, int toPos) {
        List<MainActivity.StreamRow> rows = act.streamAdapterCtrl.streamRows;
        if (fromPos < 0 || toPos < 0 || fromPos >= rows.size() || toPos >= rows.size()) return;
        String fromTok = rows.get(fromPos).slotToken;
        String toTok = rows.get(toPos).slotToken;
        if (fromTok == null || toTok == null) return;
        int si = act.homeSlots.indexOf(fromTok);
        int ti = act.homeSlots.indexOf(toTok);
        if (si >= 0 && ti >= 0) HomeSlotStore.moveSlot(act.homeSlots, si, ti);
        Collections.swap(rows, fromPos, toPos);
        act.streamAdapter.notifyDataSetChanged();
    }

    // ---------- 触摸手势分流 ----------

    interface SuperDispatcher { boolean callSuper(MotionEvent ev); }

    private static boolean hasClearableNotification(MainActivity.AppEntry app) {
        if (app == null || app.component == null) return false;
        return NotificationHubService.hasClearableForApp(app.component.getPackageName(), app.user);
    }

    boolean dispatchTouchEvent(MotionEvent ev, SuperDispatcher superCall) {
        if ((act.popupController != null && act.popupController.isShowing())
                || (act.glancePopup != null && act.glancePopup.isShowing())) {
            return superCall.callSuper(ev);
        }
        int action = ev.getActionMasked();
        List<MainActivity.StreamRow> rows = act.streamAdapterCtrl.streamRows;

        if (action == MotionEvent.ACTION_DOWN) {
            rightRowSwiping = false;
            rightSwipeThresholdTicked = false;
            leftSwipeThresholdTicked = false;
            rowSwiping = false;
            swipedRowPos = -1;
            swipedRowView = null;
            touchDownOnAppRow = false;
            touchDownInHeader = false;
            verticalPreludeDragging = false;
            act.homeDraggingRow = -1;
            touchStartX = ev.getRawX();
            touchStartY = ev.getRawY();

            if (act.streamListView != null) {
                int[] loc = new int[2];
                act.streamListView.getLocationOnScreen(loc);
                if (touchStartY < loc[1]) touchDownInHeader = true;
                int w = act.getWindow().getDecorView().getWidth();
                int edgeGuard = (act.inAllAppsMode || act.searchActive) ? act.dp(48) : act.dp(38);
                boolean inWaveEdge = (touchStartX > w - edgeGuard) || (touchStartX < edgeGuard);

                if (act.homeReorderMode && act.homeReorderDonePill != null
                        && act.homeReorderDonePill.getVisibility() == View.VISIBLE) {
                    int[] pLoc = new int[2];
                    act.homeReorderDonePill.getLocationOnScreen(pLoc);
                    if (touchStartX >= pLoc[0] - act.dp(8) && touchStartX <= pLoc[0] + act.homeReorderDonePill.getWidth() + act.dp(8)
                            && touchStartY >= pLoc[1] - act.dp(8) && touchStartY <= pLoc[1] + act.homeReorderDonePill.getHeight() + act.dp(8)) {
                        return superCall.callSuper(ev);
                    }
                }
                if (act.coinButton != null && act.coinButton.getVisibility() == View.VISIBLE) {
                    int[] cLoc = new int[2];
                    act.coinButton.getLocationOnScreen(cLoc);
                    if (touchStartX >= cLoc[0] - act.dp(8) && touchStartX <= cLoc[0] + act.coinButton.getWidth() + act.dp(8)
                            && touchStartY >= cLoc[1] - act.dp(8) && touchStartY <= cLoc[1] + act.coinButton.getHeight() + act.dp(8)) {
                        return superCall.callSuper(ev);
                    }
                }
                if (act.homeReorderMode) {
                    int rawPos = act.streamListView.pointToPosition(
                            (int) (touchStartX - loc[0]), (int) (touchStartY - loc[1]));
                    int headerCount = act.streamListView.getHeaderViewsCount();
                    if (rawPos != AdapterView.INVALID_POSITION && rawPos >= headerCount) {
                        int pos = rawPos - headerCount;
                        if (pos >= 0 && pos < rows.size()) {
                            MainActivity.StreamRow row = rows.get(pos);
                            View child = act.streamListView.getChildAt(rawPos - act.streamListView.getFirstVisiblePosition());
                            if (row.slotToken != null && child != null && touchStartX > loc[0] + child.getWidth() - act.dp(64)) {
                                act.homeDraggingRow = pos;
                                act.homeDragAnchorY = touchStartY;
                                act.streamListView.requestDisallowInterceptTouchEvent(true);
                                child.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                                act.streamAdapter.notifyDataSetChanged();
                                return true;
                            }
                        }
                    }
                } else if (!inWaveEdge && !act.searchActive) {
                    int rawPos = act.streamListView.pointToPosition(
                            (int) (touchStartX - loc[0]), (int) (touchStartY - loc[1]));
                    int headerCount = act.streamListView.getHeaderViewsCount();
                    if (rawPos != AdapterView.INVALID_POSITION && rawPos < headerCount) {
                        touchDownInHeader = true;
                    } else if (rawPos != AdapterView.INVALID_POSITION) {
                        int pos = rawPos - headerCount;
                        if (pos >= 0 && pos < rows.size()) {
                            MainActivity.StreamRow row = rows.get(pos);
                            if (row.app != null || row.type == MainActivity.StreamRow.TYPE_FOLDER
                                    || row.type == MainActivity.StreamRow.TYPE_PINNED_SHORTCUT) {
                                View child = act.streamListView.getChildAt(rawPos - act.streamListView.getFirstVisiblePosition());
                                swipedRowPos = pos;
                                swipedRowView = child;
                                touchDownOnAppRow = true;
                                if (row.app != null && row.type != MainActivity.StreamRow.TYPE_PINNED_SHORTCUT
                                        && child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0) {
                                    View content = ((ViewGroup) child).getChildAt(0);
                                    int[] cLoc = new int[2];
                                    content.getLocationOnScreen(cLoc);
                                    if (touchStartX > cLoc[0] + content.getWidth() + act.dp(12)) {
                                        touchDownOnAppRow = false;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (act.homeDraggingRow >= 0 && act.streamListView != null) {
            if (action == MotionEvent.ACTION_MOVE) {
                int headerCount = act.streamListView.getHeaderViewsCount();
                int visIdx = (act.homeDraggingRow + headerCount) - act.streamListView.getFirstVisiblePosition();
                View activeChild = (visIdx >= 0 && visIdx < act.streamListView.getChildCount())
                        ? act.streamListView.getChildAt(visIdx) : null;
                float stepPx = Math.max(act.dp(48), activeChild != null ? activeChild.getHeight() : act.dp(56));
                float dy = ev.getRawY() - act.homeDragAnchorY;
                if (dy > stepPx * 0.65f && act.homeDraggingRow + 1 < rows.size()
                        && rows.get(act.homeDraggingRow + 1).slotToken != null) {
                    swapHomeDragRows(act.homeDraggingRow, act.homeDraggingRow + 1);
                    act.homeDraggingRow++;
                    act.homeDragAnchorY += stepPx;
                    act.getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                } else if (dy < -stepPx * 0.65f && act.homeDraggingRow - 1 >= 0
                        && rows.get(act.homeDraggingRow - 1).slotToken != null) {
                    swapHomeDragRows(act.homeDraggingRow, act.homeDraggingRow - 1);
                    act.homeDraggingRow--;
                    act.homeDragAnchorY -= stepPx;
                    act.getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                }
                visIdx = (act.homeDraggingRow + headerCount) - act.streamListView.getFirstVisiblePosition();
                View curView = (visIdx >= 0 && visIdx < act.streamListView.getChildCount())
                        ? act.streamListView.getChildAt(visIdx) : null;
                if (curView != null) {
                    curView.setTranslationY(Math.max(-stepPx * 0.45f, Math.min(stepPx * 0.45f, ev.getRawY() - act.homeDragAnchorY)));
                }
                return true;
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                act.homeDraggingRow = -1;
                HomeSlotStore.saveSlots(act.prefs, act.homeSlots, true);
                act.streamAdapter.notifyDataSetChanged();
                return true;
            }
        } else if (!act.homeReorderMode && swipedRowPos >= 0) {
            MainActivity.StreamRow swipedRow = swipedRowPos < rows.size() ? rows.get(swipedRowPos) : null;
            if (!(rowSwiping && !rightRowSwiping) && handleItemSwipeRight(swipedRowView, swipedRow, ev, superCall)) {
                return true;
            }
            MainActivity.AppEntry targetApp = (swipedRow != null) ? swipedRow.app : null;
            boolean canLeftClear = targetApp != null && targetApp != act.appRepo.virtualSettingsApp
                    && hasClearableNotification(targetApp);
            float dx = ev.getRawX() - touchStartX;
            float dy = ev.getRawY() - touchStartY;
            if (!rowSwiping && canLeftClear && action == MotionEvent.ACTION_MOVE
                    && -dx > act.dp(20) && -dx > Math.abs(dy) * 2.0f) {
                rowSwiping = true;
                leftSwipeThresholdTicked = false;
                if (act.streamListView != null) act.streamListView.requestDisallowInterceptTouchEvent(true);
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                superCall.callSuper(cancel);
                gestureDetector.onTouchEvent(cancel);
                cancel.recycle();
            }
            if (rowSwiping && !rightRowSwiping) {
                if (action == MotionEvent.ACTION_MOVE) {
                    if (swipedRowView != null) {
                        float clamped = Math.max(-act.dp(90), Math.min(0f, dx)) * 0.56f;
                        swipedRowView.setTranslationX(clamped);
                        if (!leftSwipeThresholdTicked && dx < -act.dp(56)) {
                            leftSwipeThresholdTicked = true;
                            swipedRowView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                        } else if (leftSwipeThresholdTicked && dx > -act.dp(46)) {
                            leftSwipeThresholdTicked = false;
                        }
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (swipedRowView != null) swipedRowView.animate().translationX(0f).setDuration(190).start();
                    if (action == MotionEvent.ACTION_UP && targetApp != null && dx < -act.dp(56)) {
                        act.getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        int cleared = NotificationHubService.cancelAllForApp(
                                targetApp.component.getPackageName(), targetApp.user);
                        if (cleared > 0) {
                            Toast.makeText(act, "已清除「" + targetApp.label + "」" + cleared + " 条通知", Toast.LENGTH_SHORT).show();
                        }
                    }
                    rowSwiping = false;
                    leftSwipeThresholdTicked = false;
                    swipedRowPos = -1;
                }
                return true;
            }
        }

        boolean flingHandled = gestureDetector.onTouchEvent(ev);
        if (!rowSwiping && !act.searchActive && !act.streamAdapterCtrl.isWaveScrubbing && act.streamListView != null) {
            float dx = ev.getRawX() - touchStartX;
            float dy = ev.getRawY() - touchStartY;
            if (touchSlopPx <= 0) touchSlopPx = ViewConfiguration.get(act).getScaledTouchSlop();
            if (action == MotionEvent.ACTION_MOVE) {
                if (!verticalPreludeDragging && Math.abs(dy) > touchSlopPx * 1.4f && Math.abs(dy) > Math.abs(dx) * 1.6f) {
                    if (!act.inAllAppsMode && dy < 0 && isListAtBottom()) {
                        verticalPreludeDragging = true;
                        verticalPreludeDirUp = true;
                    } else if (act.inAllAppsMode && dy > 0 && isListAtTop()) {
                        verticalPreludeDragging = true;
                        verticalPreludeDirUp = false;
                    }
                    if (verticalPreludeDragging) {
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        superCall.callSuper(cancel);
                        cancel.recycle();
                    }
                }
                if (verticalPreludeDragging) {
                    float signedDamped = verticalPreludeDirUp
                            ? Math.max(-act.dp(44), Math.min(0f, dy * 0.18f))
                            : Math.min(act.dp(44), Math.max(0f, dy * 0.18f));
                    act.streamListView.setTranslationY(signedDamped);
                    act.streamListView.setAlpha(1f - Math.min(0.28f, Math.abs(signedDamped) / act.dp(120)));
                    return true;
                }
            } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && verticalPreludeDragging) {
                verticalPreludeDragging = false;
                if (flingHandled) return true;
                boolean crossed = action == MotionEvent.ACTION_UP
                        && (verticalPreludeDirUp ? dy < -act.dp(68) : dy > act.dp(68));
                if (crossed) {
                    if (verticalPreludeDirUp && !act.inAllAppsMode) act.streamAdapterCtrl.switchStreamMode(true);
                    else if (!verticalPreludeDirUp && act.inAllAppsMode) act.returnToHomeFavorites();
                } else {
                    act.streamListView.animate().translationY(0f).alpha(1f).setDuration(180L)
                            .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f)).start();
                }
                return true;
            }
        }
        return superCall.callSuper(ev);
    }

    private boolean handleItemSwipeRight(View itemView, MainActivity.StreamRow row,
                                         MotionEvent event, SuperDispatcher superCall) {
        if (act.homeReorderMode || row == null || itemView == null) return false;
        if (row.app == null && row.type != MainActivity.StreamRow.TYPE_FOLDER
                && row.type != MainActivity.StreamRow.TYPE_PINNED_SHORTCUT) {
            return false;
        }
        int action = event.getActionMasked();
        float dx = event.getRawX() - touchStartX;
        float dy = event.getRawY() - touchStartY;

        if (!rightRowSwiping) {
            if (action != MotionEvent.ACTION_MOVE) return false;
            if (touchSlopPx <= 0) touchSlopPx = ViewConfiguration.get(act).getScaledTouchSlop();
            if (!(dx > touchSlopPx && dx > Math.abs(dy) * 2.0f)) return false;
            rightRowSwiping = true;
            rightSwipeThresholdTicked = false;
            rowSwiping = true;
            if (act.streamListView != null) act.streamListView.requestDisallowInterceptTouchEvent(true);
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            superCall.callSuper(cancel);
            gestureDetector.onTouchEvent(cancel);
            cancel.recycle();
        }
        if (action == MotionEvent.ACTION_MOVE) {
            itemView.setTranslationX(Math.max(0f, Math.min(dx * 0.42f, act.dp(48))));
            if (!rightSwipeThresholdTicked && dx > act.dp(56)) {
                rightSwipeThresholdTicked = true;
                itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                        HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
            } else if (rightSwipeThresholdTicked && dx < act.dp(46)) {
                rightSwipeThresholdTicked = false;
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            itemView.animate().translationX(0f).setDuration(190).start();
            boolean trigger = action == MotionEvent.ACTION_UP && dx > act.dp(56);
            rightRowSwiping = false;
            rightSwipeThresholdTicked = false;
            rowSwiping = false;
            swipedRowPos = -1;
            if (trigger && act.popupController != null) {
                act.getWindow().getDecorView().performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                if (row.type == MainActivity.StreamRow.TYPE_FOLDER) {
                    act.popupController.showFolderPopup(itemView, row.folderIdx, false);
                } else if (row.type == MainActivity.StreamRow.TYPE_PINNED_SHORTCUT && row.slotToken != null) {
                    act.popupController.showPinnedShortcutPopup(itemView, row.slotToken, row.shortcut, row.app);
                } else {
                    act.popupController.showAppPopup(itemView, row.app, false);
                }
            }
            return true;
        }
        return true;
    }

    private final GestureDetector.SimpleOnGestureListener screenGestureListener = new GestureDetector.SimpleOnGestureListener() {
        @Override
        public boolean onDoubleTapEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return false;
            if (act.searchActive || !act.prefs.getBoolean(MainActivity.K_DOUBLE_TAP_LOCK, true)) return false;
            if (touchDownOnAppRow) return false;
            int w = act.getWindow().getDecorView().getWidth();
            if (e.getRawX() > w - act.dp(38) || e.getRawX() < act.dp(32)) return false;
            long now = SystemClock.uptimeMillis();
            if (now - lastDoubleTapLock < 2000) return true;
            lastDoubleTapLock = now;
            act.uiHandler.postDelayed(HomeGestureRouter.this::triggerScreenLock, 50);
            return true;
        }

        @Override
        public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
            if (e1 == null || e2 == null) return false;
            int w = act.getWindow().getDecorView().getWidth();
            if (act.streamAdapterCtrl.isWaveScrubbing || e1.getRawX() > w - act.dp(50) || e1.getRawX() < act.dp(42)) {
                return false;
            }
            float dy = e2.getY() - e1.getY();
            float dx = e2.getX() - e1.getX();
            if ((act.inAllAppsMode || act.searchActive) && !rowSwiping
                    && Math.abs(dx) > act.dp(64) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                act.returnToHomeFavorites();
                return true;
            }
            if (Math.abs(dy) < act.dp(52) || Math.abs(dy) < Math.abs(dx) * 1.35f) return false;
            if (dy > 0 && (isListAtTop() || touchDownInHeader)) {
                if (act.searchActive || act.inAllAppsMode) {
                    act.returnToHomeFavorites();
                    return true;
                }
                if (act.prefs.getBoolean(MainActivity.K_PULL_DOWN_SEARCH, true)) {
                    act.searchCtrl.openInstantSearch();
                    return true;
                }
                expandSystemNotificationPanel();
                return true;
            }
            if (dy < 0 && !act.inAllAppsMode && !act.searchActive && isListAtBottom()) {
                act.streamAdapterCtrl.switchStreamMode(true);
                return true;
            }
            return false;
        }
    };

    private boolean isListAtTop() {
        if (act.streamListView == null || act.streamListView.getChildCount() == 0) return true;
        return act.streamListView.getFirstVisiblePosition() == 0
                && act.streamListView.getChildAt(0).getTop() >= act.streamListView.getPaddingTop() - act.dp(2);
    }

    private boolean isListAtBottom() {
        if (act.streamListView == null || act.streamListView.getChildCount() == 0) return true;
        int lastVis = act.streamListView.getLastVisiblePosition();
        int total = act.streamListView.getCount();
        if (lastVis < total - 1) return false;
        View lastChild = act.streamListView.getChildAt(act.streamListView.getChildCount() - 1);
        return lastChild == null
                || lastChild.getBottom() <= act.streamListView.getHeight() - act.streamListView.getPaddingBottom() + act.dp(4);
    }

    private void triggerScreenLock() {
        if (GestureLockService.lockScreenNow()) return;
        promptAccessibilitySetup("双击锁屏");
    }

    void expandSystemNotificationPanel() {
        try {
            Object sb = act.getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb);
        } catch (Throwable t) {
            if (!GestureLockService.expandNotificationShade()) {
                promptAccessibilitySetup("单手下滑通知栏");
            }
        }
    }

    private void promptAccessibilitySetup(String featureName) {
        final LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];
        final Runnable dismiss = () -> { if (holder[0] != null) holder[0].dismiss(); };

        box.addView(act.makeText(featureName + " · 辅助手势授权", 17.5f, act.theme.textPrimary, true));
        TextView msg = act.makeText(
                "请在「无障碍 → 已下载的应用」中开启「流光桌面 · 手势双击锁屏与通知栏」。\n\n"
                        + "• 该服务 100% 本地运行，仅执行锁屏与拉开通知栏动作，绝不读取屏幕内容。\n"
                        + "• 如遇系统提示“受限制的设置”，请先点下方「解除受限设置」→ 右上角 ⋮ → 允许受限制的设置。",
                13f, act.theme.textSecondary, false);
        msg.setPadding(0, act.dp(8), 0, act.dp(12));
        box.addView(msg);

        List<TextView> btns = new ArrayList<>();
        btns.add(act.makeSheetButton("解除受限设置", () -> {
            dismiss.run();
            act.startIntentSafely(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + act.getPackageName())));
            Toast.makeText(act, "请点右上角 ⋮ → 允许受限制的设置", Toast.LENGTH_LONG).show();
        }));
        TextView goBtn = act.makeSheetButton("去开启无障碍", () -> {
            dismiss.run();
            String cn = new ComponentName(act, GestureLockService.class).flattenToString();
            Intent i = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                    .putExtra(Intent.EXTRA_COMPONENT_NAME, cn);
            if (!act.startIntentSafely(i)) act.startIntentSafely(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        });
        goBtn.setBackground(act.theme.solidAccentButton(act.dpUnit, 14));
        goBtn.setTextColor(0xFFFFFFFF);
        btns.add(goBtn);
        act.addGridButtons(box, btns, 2);
        holder[0] = act.showBottomSheetDialog(box);
    }
}
