package com.niagara.local;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 120Hz 贴键盘极速搜索、系统快捷设置检索与计算引擎协调器 (SearchController v3.0.0)：
 * - 支持 22 项系统快捷设置即时检索（Wi-Fi/蓝牙/显示/声音/电池/通知/无障碍/关于手机等）；
 * - 支持可选「唯一应用命中自动启动」（search_auto_launch_single_v1，默认关闭）；
 * - 统一管理 220ms 丝滑搜索动画、IME 联动内边距与拼音多音字子序列高亮匹配。
 */
final class SearchController {

    static final String K_SEARCH_ENGINE = "search_engine_v1";
    static final String K_SEARCH_AUTO_LAUNCH = "search_auto_launch_single_v1";

    static final String[] SEARCH_ENGINE_NAMES = {"必应 (Bing)", "百度", "Google", "夸克"};
    static final String[] SEARCH_ENGINE_URLS = {
            "https://www.bing.com/search?q=",
            "https://www.baidu.com/s?wd=",
            "https://www.google.com/search?q=",
            "https://quark.sm.cn/s?q="
    };

    static final class QuickSettingEntry {
        final String title;
        final String keywords;
        final String action;
        final String fullPy;
        final String iniPy;

        QuickSettingEntry(String title, String keywords, String action) {
            this.title = title;
            this.keywords = keywords.toLowerCase(Locale.ROOT);
            this.action = action;
            String[] keys = PinyinEngine.buildSearchKeys(title);
            this.fullPy = keys[0];
            this.iniPy = keys[1];
        }
    }

    private static final List<QuickSettingEntry> QUICK_SETTINGS = buildQuickSettingsIndex();

    private static List<QuickSettingEntry> buildQuickSettingsIndex() {
        List<QuickSettingEntry> list = new ArrayList<>();
        list.add(new QuickSettingEntry("Wi-Fi 无线网络", "wifi wlan wireless network internet", Settings.ACTION_WIFI_SETTINGS));
        list.add(new QuickSettingEntry("蓝牙连接", "bluetooth bt headset", Settings.ACTION_BLUETOOTH_SETTINGS));
        list.add(new QuickSettingEntry("显示与亮度", "display brightness screen refresh", Settings.ACTION_DISPLAY_SETTINGS));
        list.add(new QuickSettingEntry("声音与振动", "sound volume ringtone vibration", Settings.ACTION_SOUND_SETTINGS));
        list.add(new QuickSettingEntry("电池与省电", "battery power saver", Settings.ACTION_BATTERY_SAVER_SETTINGS));
        list.add(new QuickSettingEntry("应用管理", "apps manage permissions", Settings.ACTION_APPLICATION_SETTINGS));
        list.add(new QuickSettingEntry("存储空间", "storage disk space cleanup", Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
        list.add(new QuickSettingEntry("通知管理", "notification permissions",
                Build.VERSION.SDK_INT >= 33 ? Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS : Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        list.add(new QuickSettingEntry("定位服务", "location gps", Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        list.add(new QuickSettingEntry("安全与锁屏", "security lockscreen pin", Settings.ACTION_SECURITY_SETTINGS));
        list.add(new QuickSettingEntry("隐私设置", "privacy permissions",
                Build.VERSION.SDK_INT >= 29 ? Settings.ACTION_PRIVACY_SETTINGS : Settings.ACTION_SECURITY_SETTINGS));
        list.add(new QuickSettingEntry("无障碍服务", "accessibility gesture", Settings.ACTION_ACCESSIBILITY_SETTINGS));
        list.add(new QuickSettingEntry("语言与输入法", "keyboard language ime input", Settings.ACTION_INPUT_METHOD_SETTINGS));
        list.add(new QuickSettingEntry("日期与时间", "date time timezone 24h", Settings.ACTION_DATE_SETTINGS));
        list.add(new QuickSettingEntry("默认桌面应用", "home default launcher", Settings.ACTION_HOME_SETTINGS));
        list.add(new QuickSettingEntry("移动网络 / SIM 卡", "cellular mobile sim 5g", Settings.ACTION_NETWORK_OPERATOR_SETTINGS));
        list.add(new QuickSettingEntry("网络与飞行模式", "airplane hotspot wireless", Settings.ACTION_WIRELESS_SETTINGS));
        list.add(new QuickSettingEntry("NFC 设置", "nfc pay tap", Settings.ACTION_NFC_SETTINGS));
        list.add(new QuickSettingEntry("开发者选项", "developer usb adb debug", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        list.add(new QuickSettingEntry("关于手机", "about device model android version", Settings.ACTION_DEVICE_INFO_SETTINGS));
        list.add(new QuickSettingEntry("深色与护眼夜览", "night dark color eye", Settings.ACTION_NIGHT_DISPLAY_SETTINGS));
        list.add(new QuickSettingEntry("指纹与面部解锁", "biometric fingerprint face",
                Build.VERSION.SDK_INT >= 30 ? Settings.ACTION_BIOMETRIC_ENROLL : Settings.ACTION_SECURITY_SETTINGS));
        return Collections.unmodifiableList(list);
    }

    private static final long SEARCH_TRANSITION_MS = 220L;

    private final MainActivity act;
    LinearLayout searchBarCard;
    EditText searchInput;
    FrameLayout searchPasteBtn;
    float searchTransitionProgress = 0f;
    boolean searchTransitionTargetOn = false;
    private ValueAnimator searchTransitionAnim;
    private MainActivity.AppEntry pendingAutoLaunchApp = null;
    private final Runnable autoLaunchTask;

    SearchController(final MainActivity act) {
        this.act = act;
        this.autoLaunchTask = () -> {
            MainActivity.AppEntry target = pendingAutoLaunchApp;
            pendingAutoLaunchApp = null;
            if (target != null && act.searchActive && act.prefs.getBoolean(K_SEARCH_AUTO_LAUNCH, false)) {
                act.appRepo.launchApp(target);
            }
        };
    }

    LinearLayout buildSearchBarCard() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(act.theme.glassCard(act.dpUnit, 22));
        box.setPadding(act.dp(14), act.dp(10), act.dp(12), act.dp(10));
        box.setVisibility(View.GONE);
        box.setElevation(act.dp(10));

        LinearLayout inputRow = new LinearLayout(act);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        VectorGlyphView searchIc = new VectorGlyphView(act, VectorGlyphView.IC_SEARCH, act.theme.accent, act.dpUnit);
        LinearLayout.LayoutParams sicLp = new LinearLayout.LayoutParams(act.dp(18), act.dp(18));
        sicLp.rightMargin = act.dp(10);
        inputRow.addView(searchIc, sicLp);

        searchInput = new EditText(act);
        searchInput.setHint("搜索应用、系统设置、算式或网页…");
        searchInput.setHintTextColor((act.theme.textSecondary & 0x00FFFFFF) | 0x88000000);
        searchInput.setTextColor(act.theme.textPrimary);
        searchInput.setTypeface(act.typeface);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(15.2f));
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setPadding(0, act.dp(4), 0, act.dp(4));
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        inputRow.addView(searchInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout pasteWrap = new FrameLayout(act);
        pasteWrap.addView(new VectorGlyphView(act, VectorGlyphView.IC_CLIPBOARD, act.theme.textSecondary, act.dpUnit),
                new FrameLayout.LayoutParams(act.dp(16), act.dp(16), Gravity.CENTER));
        pasteWrap.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence clip = cm.getPrimaryClip().getItemAt(0).getText();
                if (clip != null && clip.length() > 0) {
                    searchInput.setText(clip.toString().trim());
                    searchInput.setSelection(searchInput.getText().length());
                    return;
                }
            }
            Toast.makeText(act, "剪贴板为空", Toast.LENGTH_SHORT).show();
        });
        pasteWrap.setVisibility(View.GONE);
        searchPasteBtn = pasteWrap;
        inputRow.addView(pasteWrap, new LinearLayout.LayoutParams(act.dp(34), act.dp(34)));

        FrameLayout closeWrap = new FrameLayout(act);
        closeWrap.addView(new VectorGlyphView(act, VectorGlyphView.IC_CLOSE, act.theme.textSecondary, act.dpUnit),
                new FrameLayout.LayoutParams(act.dp(15), act.dp(15), Gravity.CENTER));
        closeWrap.setOnClickListener(v -> {
            if (searchInput.getText().length() > 0) searchInput.setText("");
            else closeInstantSearch();
        });
        inputRow.addView(closeWrap, new LinearLayout.LayoutParams(act.dp(34), act.dp(34)));
        box.addView(inputRow);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                cancelPendingAutoLaunch();
                updateSearchPasteVisibility();
                act.rebuildStreamRows();
            }
        });

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean go = actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
            if (go) return executeBestSearchResult();
            return false;
        });

        searchBarCard = box;
        return box;
    }

    String getQueryText() {
        return searchInput == null ? "" : searchInput.getText().toString().trim();
    }

    void resetQueryImmediate() {
        cancelPendingAutoLaunch();
        if (searchInput != null) searchInput.setText("");
        if (searchBarCard != null) searchBarCard.setVisibility(View.GONE);
        searchTransitionTargetOn = false;
        searchTransitionProgress = 0f;
        updateSearchTransition(0f);
    }

    private void cancelPendingAutoLaunch() {
        pendingAutoLaunchApp = null;
        act.uiHandler.removeCallbacks(autoLaunchTask);
    }

    void updateSearchTransition(float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        searchTransitionProgress = p;
        if (act.backdropView != null) act.backdropView.setSearchTransitionProgress(p);
        if (act.niagaraHeaderView != null) act.niagaraHeaderView.applySearchFadeProgress(p);
        if (act.coinButton != null) act.coinButton.applySearchTransition(p);
        if (searchBarCard != null && searchBarCard.getVisibility() == View.VISIBLE) {
            searchBarCard.setAlpha(p);
            float baseLift = Build.VERSION.SDK_INT >= 30 ? -act.currentImeLiftPx : 0f;
            searchBarCard.setTranslationY(baseLift + (1f - p) * act.dp(18));
        }
    }

    void animateSearchTransition(final boolean on) {
        if (on == searchTransitionTargetOn && searchTransitionAnim == null
                && Math.abs(searchTransitionProgress - (on ? 1f : 0f)) < 0.001f) {
            return;
        }
        searchTransitionTargetOn = on;
        ValueAnimator prevAnim = searchTransitionAnim;
        searchTransitionAnim = null;
        if (prevAnim != null) prevAnim.cancel();
        if (on && searchBarCard != null) {
            searchBarCard.setVisibility(View.VISIBLE);
            searchBarCard.bringToFront();
        }
        if (!on && !act.inAllAppsMode && act.niagaraHeaderView != null) {
            act.niagaraHeaderView.setVisibility(View.VISIBLE);
        }
        updateSearchTransition(searchTransitionProgress);
        final ValueAnimator anim = ValueAnimator.ofFloat(searchTransitionProgress, on ? 1f : 0f);
        anim.setDuration(SEARCH_TRANSITION_MS);
        anim.setInterpolator(new PathInterpolator(0.25f, 0.1f, 0.25f, 1.0f));
        anim.addUpdateListener(va -> updateSearchTransition((float) va.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (searchTransitionAnim != anim) return;
                searchTransitionAnim = null;
                if (act.niagaraHeaderView != null) {
                    if (act.searchActive || act.inAllAppsMode) {
                        act.niagaraHeaderView.setVisibility(View.GONE);
                    } else {
                        act.niagaraHeaderView.setVisibility(View.VISIBLE);
                        act.niagaraHeaderView.resetSearchFade();
                    }
                }
                if (searchBarCard != null && !act.searchActive) {
                    searchBarCard.setVisibility(View.GONE);
                    searchBarCard.setAlpha(1f);
                    searchBarCard.setTranslationY(0f);
                }
            }
        });
        searchTransitionAnim = anim;
        anim.start();
    }

    void applySearchBarInsets() {
        if (searchBarCard == null) return;
        ViewGroup.LayoutParams rawLp = searchBarCard.getLayoutParams();
        if (rawLp instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) rawLp;
            if (Build.VERSION.SDK_INT >= 30) {
                int restBot = act.currentNavBottomPx + act.dp(10);
                if (lp.bottomMargin != restBot) {
                    lp.bottomMargin = restBot;
                    searchBarCard.setLayoutParams(lp);
                }
                if (searchBarCard.getVisibility() == View.VISIBLE) {
                    searchBarCard.setTranslationY(-act.currentImeLiftPx + (1f - searchTransitionProgress) * act.dp(18));
                }
            } else {
                int targetBot = Math.max(act.currentNavBottomPx, act.currentImeBottomPx) + act.dp(10);
                if (lp.bottomMargin != targetBot) {
                    lp.bottomMargin = targetBot;
                    searchBarCard.setLayoutParams(lp);
                }
            }
        }
    }

    void updateSearchPasteVisibility() {
        if (searchPasteBtn == null) return;
        boolean emptyQuery = searchInput == null || searchInput.getText().length() == 0;
        boolean hasTextClip = false;
        if (emptyQuery) {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipDescription desc = cm.getPrimaryClipDescription();
                hasTextClip = desc != null && (desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)
                        || desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML));
            }
        }
        searchPasteBtn.setVisibility(hasTextClip ? View.VISIBLE : View.GONE);
    }

    void openInstantSearch() {
        if (!act.searchActive) {
            act.searchActive = true;
            if (searchBarCard != null) {
                searchBarCard.setVisibility(View.VISIBLE);
                searchBarCard.bringToFront();
            }
            updateSearchPasteVisibility();
            act.updateFirstPageExtrasVisibility();
            act.applyImmersiveStatusBar();
            act.rebuildStreamRows();
            if (act.streamListView != null && act.streamListView.getCount() > 0) {
                act.streamListView.setSelection(act.streamListView.getCount() - 1);
            }
            act.streamAdapterCtrl.animateStreamListTransition();
        }
        if (searchInput != null) searchInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && searchInput != null) imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
    }

    void closeInstantSearch() {
        cancelPendingAutoLaunch();
        if (!act.searchActive) return;
        act.streamAdapterCtrl.cooldownWaveBars();
        act.streamAdapterCtrl.stopListFlingAndResetTop();
        act.searchActive = false;
        act.hideSoftKeyboard();
        if (searchInput != null) searchInput.setText("");
        act.updateFirstPageExtrasVisibility();
        act.applyImmersiveStatusBar();
        act.rebuildStreamRows();
        act.streamAdapterCtrl.stopListFlingAndResetTop();
        act.streamAdapterCtrl.animateStreamListTransition();
    }

    String getCurrentSearchEngineName() {
        int idx = Math.max(0, Math.min(SEARCH_ENGINE_NAMES.length - 1, act.prefs.getInt(K_SEARCH_ENGINE, 0)));
        return SEARCH_ENGINE_NAMES[idx];
    }

    void showSearchEnginePickerDialog() {
        int cur = Math.max(0, Math.min(SEARCH_ENGINE_NAMES.length - 1, act.prefs.getInt(K_SEARCH_ENGINE, 0)));
        act.showSingleChoiceDialog("默认网页搜索引擎", SEARCH_ENGINE_NAMES, cur, idx -> {
            act.prefs.edit().putInt(K_SEARCH_ENGINE, idx).apply();
            if (act.searchActive) act.rebuildStreamRows();
            Toast.makeText(act, "已设为：" + SEARCH_ENGINE_NAMES[idx], Toast.LENGTH_SHORT).show();
        });
    }

    void openWebSearch(String query) {
        if (query == null || query.trim().isEmpty()) return;
        int idx = Math.max(0, Math.min(SEARCH_ENGINE_URLS.length - 1, act.prefs.getInt(K_SEARCH_ENGINE, 0)));
        String url = SEARCH_ENGINE_URLS[idx] + Uri.encode(query.trim());
        act.startIntentSafely(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        closeInstantSearch();
    }

    void startSearchShortcut(ShortcutInfo sc, MainActivity.AppEntry owner) {
        try {
            act.launcherApps.startShortcut(sc, null, null);
            act.hideSoftKeyboard();
            act.uiHandler.postDelayed(() -> { if (act.searchActive) closeInstantSearch(); }, 350);
        } catch (Throwable t) {
            if (owner != null) act.appRepo.launchApp(owner);
        }
    }

    private boolean executeBestSearchResult() {
        List<MainActivity.StreamRow> rows = act.streamAdapterCtrl.streamRows;
        for (int i = rows.size() - 1; i >= 0; i--) {
            MainActivity.StreamRow r = rows.get(i);
            if (r.type == MainActivity.StreamRow.TYPE_CALC_RESULT) {
                act.copyToClipboard(r.text);
                return true;
            }
            if (r.type == MainActivity.StreamRow.TYPE_SHORTCUT_RESULT && r.shortcut != null) {
                startSearchShortcut(r.shortcut, r.app);
                return true;
            }
            if (r.app != null) {
                act.appRepo.launchApp(r.app);
                return true;
            }
            if (r.type == MainActivity.StreamRow.TYPE_QUICK_SETTING && r.actionIntent != null) {
                act.startIntentSafely(r.actionIntent);
                closeInstantSearch();
                return true;
            }
            if (r.type == MainActivity.StreamRow.TYPE_WEB_SEARCH && r.text != null && !r.text.isEmpty()) {
                openWebSearch(r.text);
                return true;
            }
        }
        String raw = getQueryText();
        if (!raw.isEmpty()) {
            openWebSearch(raw);
            return true;
        }
        return false;
    }

    void rebuildSearchRows(String rawQuery, Set<String> hiddenSet, List<MainActivity.StreamRow> streamRows) {
        cancelPendingAutoLaunch();
        String query = rawQuery.toLowerCase(Locale.ROOT);
        Map<String, MainActivity.AppEntry> byKey = act.appRepo.appByKeyMap;

        if (!query.isEmpty()) {
            String calcOut = QuickCalcEngine.evaluateOrConvert(query);
            if (!rawQuery.isEmpty() && calcOut == null) {
                streamRows.add(new MainActivity.StreamRow(MainActivity.StreamRow.TYPE_WEB_SEARCH, rawQuery, null));
            }
            String cleanQ = query.replace(" ", "");

            // 1. 系统快捷设置搜索（至多 3 条）
            List<QuickSettingEntry> qsMatches = new ArrayList<>();
            if (cleanQ.length() >= 2) {
                for (QuickSettingEntry qs : QUICK_SETTINGS) {
                    if (qs.title.toLowerCase(Locale.ROOT).contains(cleanQ)
                            || qs.keywords.contains(cleanQ)
                            || qs.iniPy.contains(cleanQ)
                            || qs.fullPy.contains(cleanQ)) {
                        qsMatches.add(qs);
                        if (qsMatches.size() >= 3) break;
                    }
                }
                for (int i = qsMatches.size() - 1; i >= 0; i--) {
                    QuickSettingEntry qs = qsMatches.get(i);
                    Intent si = new Intent(qs.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    streamRows.add(new MainActivity.StreamRow(qs.title, "系统设置直达", si));
                }
            }

            // 2. 应用内快捷方式搜索
            int scCount = 0;
            if (cleanQ.length() >= 2 && !act.appRepo.cachedShortcuts.isEmpty()) {
                for (MainActivity.ShortcutSearchEntry sc : act.appRepo.cachedShortcuts) {
                    if (hiddenSet.contains(sc.owner.idKey)) continue;
                    String sl = sc.label.toLowerCase(Locale.ROOT);
                    if (sl.contains(cleanQ) || sc.iniPy.startsWith(cleanQ) || sc.fullPy.contains(cleanQ)) {
                        streamRows.add(new MainActivity.StreamRow(
                                MainActivity.StreamRow.TYPE_SHORTCUT_RESULT, sc.label, sc.owner, sc.shortcut));
                        if (++scCount >= 5) break;
                    }
                }
            }

            // 3. 应用智能加权排序
            final Map<MainActivity.AppEntry, Integer> rankMap = new HashMap<>();
            final JSONObject launchCounts = act.appRepo.getLaunchCountsJson();
            final List<String> recentKeys = act.getStringList(AppRepository.K_RECENT_KEYS);
            final Map<String, Integer> recentIdx = new HashMap<>();
            for (int ri = 0; ri < recentKeys.size(); ri++) recentIdx.put(recentKeys.get(ri), ri);

            List<MainActivity.AppEntry> matches = new ArrayList<>();
            for (MainActivity.AppEntry a : act.appRepo.allApps) {
                if (hiddenSet.contains(a.idKey)) continue;
                int rank = matchRank(a, cleanQ);
                if (rank >= 0) {
                    rankMap.put(a, rank);
                    matches.add(a);
                }
            }
            if (act.appRepo.virtualSettingsApp != null) {
                int sRank = matchRank(act.appRepo.virtualSettingsApp, cleanQ);
                if (sRank >= 0) {
                    rankMap.put(act.appRepo.virtualSettingsApp, sRank);
                    matches.add(act.appRepo.virtualSettingsApp);
                }
            }
            Collections.sort(matches, (x, y) -> {
                int rx = rankMap.get(x);
                int ry = rankMap.get(y);
                if (rx != ry) return rx - ry;
                int ux = launchCounts.optInt(x.idKey, 0);
                int uy = launchCounts.optInt(y.idKey, 0);
                if (ux != uy) return uy - ux;
                Integer rix = recentIdx.get(x.idKey);
                Integer riy = recentIdx.get(y.idKey);
                if (rix != null || riy != null) return (rix != null ? rix : 99) - (riy != null ? riy : 99);
                return x.fullPy.compareTo(y.fullPy);
            });
            for (int i = matches.size() - 1; i >= 0; i--) {
                streamRows.add(new MainActivity.StreamRow(MainActivity.StreamRow.TYPE_ALL_APP, null, matches.get(i)));
            }
            if (calcOut != null) {
                streamRows.add(new MainActivity.StreamRow(MainActivity.StreamRow.TYPE_CALC_RESULT, calcOut, null));
            }

            if (act.prefs.getBoolean(K_SEARCH_AUTO_LAUNCH, false)
                    && cleanQ.length() >= 2
                    && matches.size() == 1
                    && calcOut == null
                    && qsMatches.isEmpty()
                    && scCount == 0) {
                pendingAutoLaunchApp = matches.get(0);
                act.uiHandler.postDelayed(autoLaunchTask, 120L);
            }
        } else {
            Set<String> shown = new HashSet<>();
            List<MainActivity.AppEntry> picks = new ArrayList<>();
            boolean hasRecents = false;
            for (String rk : act.getStringList(AppRepository.K_RECENT_KEYS)) {
                MainActivity.AppEntry a = byKey.get(rk);
                if (a != null && !hiddenSet.contains(rk) && shown.add(rk)) {
                    picks.add(a);
                    hasRecents = true;
                    if (picks.size() >= 6) break;
                }
            }
            if (picks.size() < 6) {
                for (String pkg : GestureLockService.getActivePackages()) {
                    MainActivity.AppEntry a = act.appRepo.findAppByPackage(pkg);
                    if (a != null && !hiddenSet.contains(a.idKey) && shown.add(a.idKey)) {
                        picks.add(a);
                        hasRecents = true;
                        if (picks.size() >= 6) break;
                    }
                }
            }
            if (picks.size() < 6) {
                for (String fk : act.getStringList(AppRepository.K_FAVS)) {
                    MainActivity.AppEntry a = byKey.get(fk);
                    if (a != null && !hiddenSet.contains(fk) && shown.add(fk)) {
                        picks.add(a);
                        if (picks.size() >= 6) break;
                    }
                }
            }
            if (!picks.isEmpty()) {
                streamRows.add(new MainActivity.StreamRow(
                        MainActivity.StreamRow.TYPE_SECTION, hasRecents ? "最近使用" : "常用推荐", null));
                for (int i = picks.size() - 1; i >= 0; i--) {
                    streamRows.add(new MainActivity.StreamRow(MainActivity.StreamRow.TYPE_ALL_APP, null, picks.get(i)));
                }
            }
        }
    }

    private static boolean anyAltStartsWith(String pipeJoined, String q) {
        if (pipeJoined == null || pipeJoined.isEmpty()) return false;
        int start = 0;
        while (start <= pipeJoined.length()) {
            int sep = pipeJoined.indexOf('|', start);
            String token = sep < 0 ? pipeJoined.substring(start) : pipeJoined.substring(start, sep);
            if (token.startsWith(q)) return true;
            if (sep < 0) break;
            start = sep + 1;
        }
        return false;
    }

    private static boolean anyAltContains(String pipeJoined, String q) {
        if (pipeJoined == null || pipeJoined.isEmpty()) return false;
        int start = 0;
        while (start <= pipeJoined.length()) {
            int sep = pipeJoined.indexOf('|', start);
            String token = sep < 0 ? pipeJoined.substring(start) : pipeJoined.substring(start, sep);
            if (token.contains(q)) return true;
            if (sep < 0) break;
            start = sep + 1;
        }
        return false;
    }

    private static boolean anyAltSubseq(String pipeJoined, String q) {
        if (pipeJoined == null || pipeJoined.isEmpty()) return false;
        int start = 0;
        while (start <= pipeJoined.length()) {
            int sep = pipeJoined.indexOf('|', start);
            String token = sep < 0 ? pipeJoined.substring(start) : pipeJoined.substring(start, sep);
            if (PinyinEngine.isSubsequenceMatch(token, q)) return true;
            if (sep < 0) break;
            start = sep + 1;
        }
        return false;
    }

    int matchRank(MainActivity.AppEntry a, String q) {
        String lb = a.label != null ? a.label.toLowerCase(Locale.ROOT) : "";
        if (lb.startsWith(q)) return 0;
        if (a.iniPy.startsWith(q) || anyAltStartsWith(a.altIniPy, q)) return 1;
        if (a.t9Digits.startsWith(q)) return 2;
        if (a.fullPy.startsWith(q) || anyAltStartsWith(a.altFullPy, q)) return 3;
        if (lb.contains(q)) return 4;
        if (a.iniPy.contains(q) || anyAltContains(a.altIniPy, q)) return 5;
        if (a.fullPy.contains(q) || anyAltContains(a.altFullPy, q)) return 6;
        if (a.component != null && a.component.getPackageName().toLowerCase(Locale.ROOT).contains(q)) return 7;
        if (q.length() >= 3) {
            if (PinyinEngine.isSubsequenceMatch(a.iniPy, q) || anyAltSubseq(a.altIniPy, q)) return 8;
            if (!a.fullPy.isEmpty() && q.charAt(0) == a.fullPy.charAt(0) && PinyinEngine.isSubsequenceMatch(a.fullPy, q)) return 9;
        }
        return -1;
    }

    CharSequence buildHighlightedLabel(String label, String cleanQuery) {
        if (label == null || cleanQuery == null || cleanQuery.isEmpty()) return label;
        String lower = label.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf(cleanQuery);
        if (idx >= 0) {
            SpannableString ss = new SpannableString(label);
            int end = Math.min(label.length(), idx + cleanQuery.length());
            ss.setSpan(new ForegroundColorSpan(act.theme.accent), idx, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new StyleSpan(Typeface.BOLD), idx, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return ss;
        }
        StringBuilder iniBuf = new StringBuilder();
        List<Integer> charPos = new ArrayList<>();
        boolean wordStart = true;
        for (int i = 0; i < label.length(); i++) {
            char ch = label.charAt(i);
            String py = PinyinEngine.charToPinyin(ch);
            if (py != null && !py.isEmpty()) {
                iniBuf.append(py.charAt(0));
                charPos.add(i);
                wordStart = true;
            } else if (Character.isLetterOrDigit(ch)) {
                if (wordStart || Character.isUpperCase(ch)) {
                    iniBuf.append(Character.toLowerCase(ch));
                    charPos.add(i);
                }
                wordStart = false;
            } else {
                wordStart = true;
            }
        }
        int iniIdx = iniBuf.toString().indexOf(cleanQuery);
        if (iniIdx >= 0 && iniIdx + cleanQuery.length() <= charPos.size()) {
            SpannableString ss = new SpannableString(label);
            for (int k = 0; k < cleanQuery.length(); k++) {
                int p = charPos.get(iniIdx + k);
                ss.setSpan(new ForegroundColorSpan(act.theme.accent), p, p + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ss.setSpan(new StyleSpan(Typeface.BOLD), p, p + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return ss;
        }
        return label;
    }
}
