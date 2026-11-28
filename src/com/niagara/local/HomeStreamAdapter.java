package com.niagara.local;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 首页一体流/全部应用流适配器与字母波浪物理引擎 (HomeStreamAdapter v3.0.0)：
 * - 统一渲染常用应用、文件夹（含多风格图标）、固定快捷方式、情景音频推荐胶囊与系统快捷设置直达行；
 * - 管理 120Hz 边缘波浪导轨物理缩放/微视差耦合（zero requestLayout）与单手黄金区重力下沉留白。
 */
final class HomeStreamAdapter extends BaseAdapter {

    private static final float WAVE_LIST_SIGMA_DP = 72f;
    private static final float WAVE_LIST_PUSH_RIGHT_DP = 0f;
    private static final float WAVE_LIST_PUSH_LEFT_DP = 7f;
    private static final float WAVE_LIST_ICON_PARALLAX_DP = 2.2f;
    private static final float WAVE_LIST_SCALE_GAIN = 0.028f;
    private static final long WAVE_REBOUND_MS = 180L;

    private final MainActivity act;
    final List<MainActivity.StreamRow> streamRows = new ArrayList<>();
    final Map<Character, Integer> letterRowIndex = new HashMap<>();
    final Map<Character, Integer> letterGroupSize = new HashMap<>();
    final Map<Character, String> letterTopPreview = new HashMap<>();
    final Map<Character, MainActivity.AppEntry> letterTopApp = new HashMap<>();
    final Set<Character> availableLetters = new HashSet<>();

    List<String> lastSurfacedKeys = Collections.emptyList();
    boolean cachedFavCards = false;
    boolean cachedInlineNotif = true;
    float cachedRowSpacingMul = 1.0f;

    char highlightedGroup = 0;
    boolean isWaveScrubbing = false;
    long lastWaveReleaseMs = 0L;
    int lastWaveSubOffset = -1;

    boolean waveCouplingActive = false;
    private boolean waveCouplingFromLeft = false;
    private float waveCouplingTouchY = -1f;
    private float waveCouplingPushDp = WAVE_LIST_PUSH_RIGHT_DP;
    private ValueAnimator waveReboundAnim;
    private final int[] waveListLoc = new int[2];

    final Runnable clearHighlightTask = new Runnable() {
        @Override
        public void run() {
            highlightedGroup = 0;
            notifyDataSetChanged();
        }
    };

    HomeStreamAdapter(MainActivity act) {
        this.act = act;
    }

    void syncCachedDisplayPrefs(SharedPreferences prefs) {
        cachedFavCards = prefs.getBoolean(MainActivity.K_FAV_CARDS, false);
        cachedInlineNotif = prefs.getBoolean(MainActivity.K_INLINE_NOTIF, true);
        int d = prefs.getInt(MainActivity.K_ROW_DENSITY, 1);
        cachedRowSpacingMul = d == 0 ? 0.72f : d == 2 ? 1.35f : 1.0f;
    }

    void resetLetterMetadata() {
        availableLetters.clear();
        letterTopPreview.clear();
        letterTopApp.clear();
    }

    @Override public int getCount() { return streamRows.size(); }
    @Override public Object getItem(int position) { return streamRows.get(position); }
    @Override public long getItemId(int position) { return position; }
    @Override public int getViewTypeCount() { return MainActivity.StreamRow.VIEW_TYPE_COUNT; }
    @Override public int getItemViewType(int position) { return streamRows.get(position).type; }
    @Override public boolean isEnabled(int position) {
        int t = streamRows.get(position).type;
        return t != MainActivity.StreamRow.TYPE_SECTION
                && t != MainActivity.StreamRow.TYPE_SURFACED_DIVIDER
                && t != MainActivity.StreamRow.TYPE_CONTEXT_SUGGEST;
    }

    // ---------- 波浪导轨物理耦合 ----------

    void setupWaveListCoupling() {
        bindWaveCoupling(act.rightWaveBar, WAVE_LIST_PUSH_RIGHT_DP, false);
        bindWaveCoupling(act.leftGhostWaveBar, WAVE_LIST_PUSH_LEFT_DP, true);
    }

    private void bindWaveCoupling(NiagaraWaveView bar, final float pushDp, final boolean fromLeft) {
        if (bar == null) return;
        bar.setOnWaveScrubListener(new NiagaraWaveView.OnWaveScrubListener() {
            @Override
            public void onWaveScrubStart() {
                cancelWaveRebound();
                waveCouplingActive = true;
                waveCouplingFromLeft = fromLeft;
                waveCouplingPushDp = pushDp;
            }
            @Override
            public void onWaveScrub(char currentLetter, float progress, float touchScreenY) {
                if (!waveCouplingActive) return;
                waveCouplingTouchY = touchScreenY;
                applyWaveDisplacementToVisibleItems();
            }
            @Override
            public void onWaveScrubEnd() {
                waveCouplingActive = false;
                waveCouplingTouchY = -1f;
                resetVisibleItemsDisplacement();
            }
        });
    }

    void applyWaveDisplacementToVisibleItems() {
        if (act.streamListView == null || waveCouplingTouchY < 0f) return;
        act.streamListView.getLocationOnScreen(waveListLoc);
        float sigma = WAVE_LIST_SIGMA_DP * act.dpUnit;
        int count = act.streamListView.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = act.streamListView.getChildAt(i);
            if (child == null || child == act.headerHolder) continue;
            float centerY = waveListLoc[1] + child.getTop() + child.getHeight() * 0.5f;
            float d = centerY - waveCouplingTouchY;
            float factor = (float) Math.exp(-(d * d) / (2.0f * sigma * sigma));
            applyItemWaveDisplacement(child, factor);
        }
    }

    private void applyItemWaveDisplacement(View itemView, float factor) {
        float f = Math.max(0f, Math.min(1f, factor));
        itemView.setPivotX(waveCouplingFromLeft ? 0f : itemView.getWidth() * 0.15f);
        itemView.setPivotY(itemView.getHeight() * 0.5f);
        itemView.setTranslationX(act.dpUnit * waveCouplingPushDp * f);
        float scale = 1.0f + WAVE_LIST_SCALE_GAIN * f;
        itemView.setScaleX(scale);
        itemView.setScaleY(scale);
        View icon = findRowIconView(itemView);
        if (icon != null) {
            float dir = waveCouplingFromLeft ? 1f : -0.9f;
            icon.setTranslationX(act.dpUnit * WAVE_LIST_ICON_PARALLAX_DP * dir * f);
        }
    }

    View findRowIconView(View itemView) {
        if (itemView == null) return null;
        Object h = itemView.getTag(R.id.tag_row_holder);
        if (h instanceof AppRowHolder) return ((AppRowHolder) h).iconView;
        if (h instanceof FolderRowHolder) return ((FolderRowHolder) h).iv;
        if (h instanceof ShortcutRowHolder) return ((ShortcutRowHolder) h).iv;
        return null;
    }

    private void resetItemWaveTransform(View itemView) {
        if (itemView.getTranslationX() != 0f) itemView.setTranslationX(0f);
        if (itemView.getScaleX() != 1f) itemView.setScaleX(1f);
        if (itemView.getScaleY() != 1f) itemView.setScaleY(1f);
        View icon = findRowIconView(itemView);
        if (icon != null && icon.getTranslationX() != 0f) icon.setTranslationX(0f);
    }

    private void cancelWaveRebound() {
        if (waveReboundAnim != null) {
            ValueAnimator a = waveReboundAnim;
            waveReboundAnim = null;
            a.cancel();
        }
    }

    private void resetVisibleItemsDisplacement() {
        cancelWaveRebound();
        if (act.streamListView == null) return;
        int count = act.streamListView.getChildCount();
        final List<View> views = new ArrayList<>();
        final List<float[]> from = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            View child = act.streamListView.getChildAt(i);
            if (child == null || child == act.headerHolder) continue;
            View icon = findRowIconView(child);
            float tx = child.getTranslationX();
            float sc = child.getScaleX();
            float itx = icon != null ? icon.getTranslationX() : 0f;
            if (tx == 0f && sc == 1f && itx == 0f) continue;
            views.add(child);
            from.add(new float[]{tx, sc, itx});
        }
        if (views.isEmpty()) return;

        final ValueAnimator anim = ValueAnimator.ofFloat(1f, 0f);
        anim.setDuration(WAVE_REBOUND_MS);
        anim.setInterpolator(new PathInterpolator(0.25f, 1.0f, 0.5f, 1.0f));
        anim.addUpdateListener(va -> {
            float v = (float) va.getAnimatedValue();
            for (int i = 0; i < views.size(); i++) {
                View child = views.get(i);
                float[] f = from.get(i);
                child.setTranslationX(f[0] * v);
                float s = 1f + (f[1] - 1f) * v;
                child.setScaleX(s);
                child.setScaleY(s);
                View icon = findRowIconView(child);
                if (icon != null) icon.setTranslationX(f[2] * v);
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (waveReboundAnim != anim) return;
                waveReboundAnim = null;
                for (View child : views) resetItemWaveTransform(child);
            }
        });
        waveReboundAnim = anim;
        anim.start();
    }

    void updateWaveBarVerticalMargins(boolean allApps) {
        int targetTop = act.currentTopInsetPx + act.dp(allApps ? 36 : 164);
        for (NiagaraWaveView wb : new NiagaraWaveView[]{act.leftGhostWaveBar, act.rightWaveBar}) {
            if (wb == null || !(wb.getLayoutParams() instanceof FrameLayout.LayoutParams)) continue;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) wb.getLayoutParams();
            if (lp.topMargin != targetTop) {
                lp.topMargin = targetTop;
                wb.setLayoutParams(lp);
            }
        }
    }

    void syncWaveBarSymbolsAndData(Set<String> hiddenSet) {
        availableLetters.clear();
        letterTopPreview.clear();
        letterTopApp.clear();
        for (MainActivity.AppEntry a : act.appRepo.allApps) {
            if (hiddenSet.contains(a.idKey)) continue;
            availableLetters.add(a.groupChar);
            if (!letterTopPreview.containsKey(a.groupChar)) {
                letterTopPreview.put(a.groupChar, a.label);
                letterTopApp.put(a.groupChar, a);
            }
        }
        String symbols = MainActivity.WAVE_SYMBOLS;
        if (act.prefs.getBoolean(MainActivity.K_WAVE_ADAPTIVE_ALPHA, true)) {
            StringBuilder sb = new StringBuilder();
            sb.append('★');
            for (int i = 0; i < MainActivity.WAVE_SYMBOLS.length(); i++) {
                char c = MainActivity.WAVE_SYMBOLS.charAt(i);
                if (c != '★' && availableLetters.contains(c)) sb.append(c);
            }
            symbols = sb.toString();
        }
        if (act.rightWaveBar != null) {
            act.rightWaveBar.setSymbols(symbols);
            act.rightWaveBar.setAvailableData(availableLetters, letterTopPreview);
        }
        if (act.leftGhostWaveBar != null) {
            act.leftGhostWaveBar.setSymbols(symbols);
            act.leftGhostWaveBar.setAvailableData(availableLetters, letterTopPreview);
        }
    }

    private Integer findNearestLetterPosition(int idx) {
        String syms = act.rightWaveBar != null ? act.rightWaveBar.getSymbols() : MainActivity.WAVE_SYMBOLS;
        if (syms == null || syms.isEmpty()) return null;
        int clamped = Math.max(0, Math.min(syms.length() - 1, idx));
        for (int i = clamped; i < syms.length(); i++) {
            Integer p = letterRowIndex.get(syms.charAt(i));
            if (p != null) return p;
        }
        for (int i = clamped; i >= 0; i--) {
            Integer p = letterRowIndex.get(syms.charAt(i));
            if (p != null) return p;
        }
        return null;
    }

    void stopListFlingAndResetTop() {
        if (act.streamListView == null) return;
        try {
            act.streamListView.smoothScrollBy(0, 0);
            act.streamListView.setSelectionFromTop(0, 0);
        } catch (Throwable ignored) {}
    }

    void cooldownWaveBars() {
        isWaveScrubbing = false;
        lastWaveReleaseMs = SystemClock.uptimeMillis();
        if (act.rightWaveBar != null) act.rightWaveBar.cancelAndCooldown(420L);
        if (act.leftGhostWaveBar != null) act.leftGhostWaveBar.cancelAndCooldown(420L);
        if (act.backdropView != null) act.backdropView.onWaveInteract(0.85f, 0.5f, 0f);
    }

    void switchStreamMode(boolean allApps) {
        if (act.inAllAppsMode != allApps) {
            if (!allApps) cooldownWaveBars();
            stopListFlingAndResetTop();
            act.inAllAppsMode = allApps;
            lastWaveSubOffset = -1;
            highlightedGroup = 0;
            updateWaveBarVerticalMargins(allApps);
            act.updateFirstPageExtrasVisibility();
            act.applyImmersiveStatusBar();
            rebuildStreamRows();
            stopListFlingAndResetTop();
            animateStreamListTransition(allApps);
        }
    }

    void animateStreamListTransition() {
        animateStreamListTransition(act.inAllAppsMode || act.searchActive);
    }

    void animateStreamListTransition(boolean forward) {
        if (act.streamListView == null) return;
        act.streamListView.animate().cancel();
        act.streamListView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        act.streamListView.setAlpha(0.32f);
        act.streamListView.setTranslationY(act.dp(forward ? 18 : -14));
        act.streamListView.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(210L)
                .setInterpolator(new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f))
                .withEndAction(() -> act.streamListView.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();

        int childCount = Math.min(7, act.streamListView.getChildCount());
        float rowShift = act.dp(forward ? 12 : -8);
        PathInterpolator rowInterp = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
        for (int i = 0; i < childCount; i++) {
            final View child = act.streamListView.getChildAt(i);
            if (child == null || child == act.headerHolder) continue;
            child.animate().cancel();
            child.setAlpha(0f);
            child.setTranslationY(rowShift);
            child.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(i * 11L)
                    .setDuration(195L)
                    .setInterpolator(rowInterp)
                    .start();
        }
    }

    void jumpToLetterApplications(int idx, char ch, float subFrac, float normY) {
        if (ch == '★') {
            lastWaveSubOffset = -1;
            if (act.inAllAppsMode || act.searchActive) act.returnToHomeFavorites();
            return;
        }
        if (act.searchActive) {
            act.searchActive = false;
            act.searchCtrl.resetQueryImmediate();
        }
        boolean wasInAllApps = act.inAllAppsMode;
        if (!act.inAllAppsMode) {
            act.inAllAppsMode = true;
            lastWaveSubOffset = -1;
            updateWaveBarVerticalMargins(true);
            act.updateFirstPageExtrasVisibility();
            rebuildStreamRows();
        }
        Integer basePos = letterRowIndex.get(ch);
        if (basePos == null) basePos = findNearestLetterPosition(idx);
        Integer grpSizeObj = letterGroupSize.get(ch);
        int grpSize = grpSizeObj != null ? grpSizeObj : 1;
        int subOffset = grpSize >= 4
                ? Math.max(0, Math.min(grpSize - 1, Math.round(subFrac * (grpSize - 1))))
                : 0;

        boolean letterChanged = (ch != highlightedGroup) || !wasInAllApps;
        if (letterChanged) {
            highlightedGroup = ch;
            notifyDataSetChanged();
        }
        if ((letterChanged || subOffset != lastWaveSubOffset) && basePos != null) {
            lastWaveSubOffset = subOffset;
            int targetPos = basePos + subOffset;
            int listH = act.streamListView.getHeight();
            int anchorOffset = Math.max(0, Math.min(Math.round(listH * 0.55f), Math.round(normY * listH) - act.dp(44)));
            final int targetAdapterPos = targetPos + act.streamListView.getHeaderViewsCount();
            act.streamListView.smoothScrollBy(0, 0);
            act.streamListView.setSelectionFromTop(targetAdapterPos, anchorOffset);
        }
        act.hideSoftKeyboard();
    }

    void applyOneHandedListPadding() {
        if (act.streamListView == null) return;
        int left = act.dp(22);
        int right = act.dp(34);
        int navBot = act.currentNavBottomPx;

        if (act.searchActive) {
            int searchTopPad = act.dp(10);
            int searchBotPad = Math.max(navBot, act.currentImeBottomPx) + act.dp(82);
            if (act.streamListView.getPaddingLeft() != left || act.streamListView.getPaddingRight() != right
                    || act.streamListView.getPaddingTop() != searchTopPad || act.streamListView.getPaddingBottom() != searchBotPad) {
                act.streamListView.setPadding(left, searchTopPad, right, searchBotPad);
            }
            return;
        }
        int botPad = navBot + act.dp(82);
        if (act.inAllAppsMode) {
            int topP = act.dp(8);
            if (act.streamListView.getPaddingLeft() != left || act.streamListView.getPaddingRight() != right
                    || act.streamListView.getPaddingTop() != topP || act.streamListView.getPaddingBottom() != botPad) {
                act.streamListView.setPadding(left, topP, right, botPad);
            }
            return;
        }
        int homeTopPad = act.dp(18);
        if (act.streamListView.getPaddingLeft() != left || act.streamListView.getPaddingRight() != right
                || act.streamListView.getPaddingTop() != homeTopPad || act.streamListView.getPaddingBottom() != botPad) {
            act.streamListView.setPadding(left, homeTopPad, right, botPad);
        }
        if (act.niagaraHeaderView == null) return;
        if (!act.prefs.getBoolean(MainActivity.K_ONE_HAND_GRAVITY, true)) {
            act.niagaraHeaderView.setGravitySpacerHeight(act.dp(16));
            return;
        }
        int listH = act.streamListView.getHeight();
        int listW = act.streamListView.getWidth() - left - right;
        if (listH <= 0 || listW <= 0) {
            act.niagaraHeaderView.setGravitySpacerHeight(act.dp(18));
            return;
        }
        int availH = listH - homeTopPad - botPad;
        int headerContentH = act.niagaraHeaderView.measureContentHeightWithoutSpacer(listW);
        float rowHeightPx = act.dp(56f * cachedRowSpacingMul);
        int estRowsH = Math.round(streamRows.size() * rowHeightPx);
        int extraSpace = availH - headerContentH - estRowsH;

        int spacer;
        if (extraSpace <= act.dp(24)) {
            spacer = act.dp(12);
        } else if (act.niagaraHeaderView.hasPinnedWidgetsVisible() || act.niagaraHeaderView.isMediaVisible()) {
            spacer = Math.max(act.dp(12), Math.min(act.dp(32), Math.round(extraSpace * 0.25f)));
        } else {
            spacer = Math.max(act.dp(18), Math.min(Math.round(extraSpace * 0.62f), availH / 2));
            int skyMin = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.14f);
            spacer = Math.max(spacer, Math.min(skyMin, Math.min(extraSpace, availH / 2)));
        }
        act.niagaraHeaderView.setGravitySpacerHeight(spacer);
    }

    // ---------- 列表流重建（首页混排 / 未读浮现 / 情景建议 / 搜索 / 全应用） ----------

    void rebuildStreamRows() {
        streamRows.clear();
        letterRowIndex.clear();
        letterGroupSize.clear();

        String rawQuery = act.searchCtrl != null ? act.searchCtrl.getQueryText() : "";
        Set<String> hiddenSet = new HashSet<>(act.getStringList(AppRepository.K_HIDDEN));
        Map<String, MainActivity.AppEntry> byKey = act.appRepo.appByKeyMap;
        if (byKey.isEmpty() && !act.appRepo.allApps.isEmpty()) act.appRepo.rebuildAppKeyIndex();

        if (act.searchActive) {
            act.searchCtrl.rebuildSearchRows(rawQuery, hiddenSet, streamRows);
            if (act.rightWaveBar != null) act.rightWaveBar.setVisibility(View.GONE);
            if (act.leftGhostWaveBar != null) act.leftGhostWaveBar.setVisibility(View.GONE);
            notifyDataSetChanged();
            if (act.streamListView != null && act.streamListView.getCount() > 0) {
                act.streamListView.setSelection(act.streamListView.getCount() - 1);
            }
            return;
        }

        if (act.rightWaveBar != null) {
            act.rightWaveBar.setVisibility(View.VISIBLE);
            act.rightWaveBar.setBackSwipePreferred(act.inAllAppsMode);
        }
        if (act.leftGhostWaveBar != null) {
            act.leftGhostWaveBar.setBackSwipePreferred(act.inAllAppsMode);
            act.leftGhostWaveBar.setVisibility(View.VISIBLE);
        }
        syncWaveBarSymbolsAndData(hiddenSet);

        if (!act.inAllAppsMode) {
            List<String> favs = act.getStringList(AppRepository.K_FAVS);
            if (favs.isEmpty()) {
                act.appRepo.autoPopulateInitialFavoritesIfEmpty();
                favs = act.getStringList(AppRepository.K_FAVS);
            }
            JSONArray folders = act.appRepo.getFoldersArray();
            if (HomeSlotStore.ensureFolderIds(folders)) {
                act.appRepo.cachedFoldersArray = folders;
                act.prefs.edit().putString(AppRepository.K_FOLDERS, folders.toString()).apply();
            }
            List<String> slots = HomeSlotStore.loadSlots(act.prefs, favs, folders);
            act.homeSlots.clear();
            act.homeSlots.addAll(slots);

            Set<String> homeKeys = new HashSet<>();
            Set<String> homeScopes = new HashSet<>();
            collectHomeKeysAndScopes(hiddenSet, byKey, slots, folders, homeKeys, homeScopes);

            // 情景耳机音乐推荐胶囊（无打扰、断开自动隐藏、支持一键关闭）
            if (!act.homeReorderMode && act.contextEngine != null) {
                List<MainActivity.AppEntry> suggestedAudio = act.contextEngine.findSuggestedAudioApps(
                        act.appRepo.allApps, hiddenSet, act.appRepo.getLaunchCountsJson());
                if (!suggestedAudio.isEmpty()) {
                    streamRows.add(new MainActivity.StreamRow(suggestedAudio));
                }
            }

            for (String slot : slots) {
                if (HomeSlotStore.isAppSlot(slot)) {
                    String fk = HomeSlotStore.unwrapAppKey(slot);
                    if (hiddenSet.contains(fk)) continue;
                    MainActivity.AppEntry a = byKey.get(fk);
                    if (a != null) {
                        streamRows.add(new MainActivity.StreamRow(
                                MainActivity.StreamRow.TYPE_FAV_APP, null, a, -1, null, slot));
                    }
                } else if (HomeSlotStore.isFolderSlot(slot)) {
                    String fid = HomeSlotStore.unwrapFolderId(slot);
                    int fi = HomeSlotStore.findFolderIndexById(folders, fid);
                    JSONObject fo = fi >= 0 ? folders.optJSONObject(fi) : null;
                    if (fo != null) {
                        streamRows.add(new MainActivity.StreamRow(
                                MainActivity.StreamRow.TYPE_FOLDER, fo.optString("name", "文件夹"), null, fi, null, slot));
                    }
                } else if (HomeSlotStore.isShortcutSlot(slot)) {
                    ShortcutInfo sc = act.appRepo.resolvePinnedShortcut(slot);
                    MainActivity.AppEntry owner = act.appRepo.resolveShortcutOwner(slot);
                    String[] parts = HomeSlotStore.parseShortcutToken(slot);
                    String label = (sc != null && sc.getShortLabel() != null)
                            ? sc.getShortLabel().toString() : (parts != null ? parts[1] : "快捷方式");
                    if (sc != null || owner != null) {
                        streamRows.add(new MainActivity.StreamRow(
                                MainActivity.StreamRow.TYPE_PINNED_SHORTCUT, label, owner, -1, sc, slot));
                    }
                }
            }

            if (!act.homeReorderMode) {
                List<MainActivity.AppEntry> surfaced = computeSurfacedUnreadApps(hiddenSet, byKey, homeKeys, homeScopes);
                if (!surfaced.isEmpty()) {
                    List<String> sKeys = new ArrayList<>(surfaced.size());
                    streamRows.add(new MainActivity.StreamRow(MainActivity.StreamRow.TYPE_SURFACED_DIVIDER, null, null));
                    for (MainActivity.AppEntry sa : surfaced) {
                        sKeys.add(sa.idKey);
                        streamRows.add(new MainActivity.StreamRow(MainActivity.StreamRow.TYPE_FAV_APP, null, sa));
                    }
                    lastSurfacedKeys = sKeys;
                } else {
                    lastSurfacedKeys = Collections.emptyList();
                }
            } else {
                lastSurfacedKeys = Collections.emptyList();
            }
            notifyDataSetChanged();
            applyOneHandedListPadding();
            return;
        }

        // 全部应用流
        final JSONObject launchCounts = act.appRepo.getLaunchCountsJson();
        Map<Character, List<MainActivity.AppEntry>> grouped = new LinkedHashMap<>();
        for (MainActivity.AppEntry a : act.appRepo.allApps) {
            if (hiddenSet.contains(a.idKey)) continue;
            char g = a.groupChar;
            List<MainActivity.AppEntry> list = grouped.get(g);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(g, list);
            }
            list.add(a);
        }
        for (Map.Entry<Character, List<MainActivity.AppEntry>> entry : grouped.entrySet()) {
            char g = entry.getKey();
            List<MainActivity.AppEntry> list = entry.getValue();
            letterRowIndex.put(g, streamRows.size());
            letterGroupSize.put(g, list.size());
            List<MainActivity.AppEntry> sortedList = new ArrayList<>(list);
            Collections.sort(sortedList, (x, y) -> {
                int ux = launchCounts.optInt(x.idKey, 0);
                int uy = launchCounts.optInt(y.idKey, 0);
                if (ux != uy) return uy - ux;
                int c = x.fullPy.compareTo(y.fullPy);
                return c != 0 ? c : x.label.compareTo(y.label);
            });
            for (int i = 0; i < sortedList.size(); i++) {
                streamRows.add(new MainActivity.StreamRow(
                        MainActivity.StreamRow.TYPE_ALL_APP, i == 0 ? String.valueOf(g) : "", sortedList.get(i)));
            }
        }
        if (act.appRepo.virtualSettingsApp != null) {
            streamRows.add(new MainActivity.StreamRow(
                    MainActivity.StreamRow.TYPE_ALL_APP, "·", act.appRepo.virtualSettingsApp));
        }
        notifyDataSetChanged();
        applyOneHandedListPadding();
    }

    private static boolean userMatchesApp(android.os.UserHandle u1, android.os.UserHandle u2) {
        if (u1 == null || u2 == null) return true;
        return u1.equals(u2);
    }

    void collectHomeKeysAndScopes(Set<String> hiddenSet, Map<String, MainActivity.AppEntry> byKey,
                                  List<String> slots, JSONArray folders,
                                  Set<String> homeKeys, Set<String> homeScopes) {
        for (String slot : slots) {
            if (HomeSlotStore.isAppSlot(slot)) {
                String fk = HomeSlotStore.unwrapAppKey(slot);
                if (hiddenSet.contains(fk)) continue;
                MainActivity.AppEntry a = byKey.get(fk);
                if (a != null) {
                    homeKeys.add(a.idKey);
                    if (a.component != null) homeScopes.add(a.component.getPackageName() + "#" + a.userSerial);
                }
            } else if (HomeSlotStore.isFolderSlot(slot)) {
                int fi = HomeSlotStore.findFolderIndexById(folders, HomeSlotStore.unwrapFolderId(slot));
                JSONObject fo = fi >= 0 ? folders.optJSONObject(fi) : null;
                JSONArray apps = fo != null ? fo.optJSONArray("apps") : null;
                if (apps != null) {
                    for (int j = 0; j < apps.length(); j++) {
                        String entry = apps.optString(j, "");
                        MainActivity.AppEntry ma = HomeSlotStore.isShortcutSlot(entry)
                                ? act.appRepo.resolveShortcutOwner(entry) : byKey.get(entry);
                        if (ma != null) {
                            homeKeys.add(ma.idKey);
                            if (ma.component != null) homeScopes.add(ma.component.getPackageName() + "#" + ma.userSerial);
                        }
                    }
                }
            } else if (HomeSlotStore.isShortcutSlot(slot)) {
                MainActivity.AppEntry owner = act.appRepo.resolveShortcutOwner(slot);
                if (owner != null) {
                    homeKeys.add(owner.idKey);
                    if (owner.component != null) homeScopes.add(owner.component.getPackageName() + "#" + owner.userSerial);
                }
            }
        }
    }

    List<MainActivity.AppEntry> computeSurfacedUnreadApps(Set<String> hiddenSet, Map<String, MainActivity.AppEntry> byKey,
                                                          Set<String> homeKeys, Set<String> homeScopes) {
        if (!act.prefs.getBoolean(MainActivity.K_SURFACE_UNREAD_HOME, true)) return Collections.emptyList();
        List<NotificationHubService.NotifScope> scopes = NotificationHubService.getNotifiedScopesOrderedByTime();
        if (scopes.isEmpty()) return Collections.emptyList();
        List<MainActivity.AppEntry> out = new ArrayList<>();
        Set<String> addedKeys = new HashSet<>();
        for (NotificationHubService.NotifScope sc : scopes) {
            if (sc.pkg == null) continue;
            long us = sc.user != null ? act.appRepo.getUserSerial(sc.user) : 0L;
            String scopeId = sc.pkg + "#" + us;
            if (homeScopes.contains(scopeId)) continue;
            MainActivity.AppEntry match = null;
            for (MainActivity.AppEntry a : act.appRepo.allApps) {
                if (a.isShortcut || a.component == null) continue;
                if (hiddenSet.contains(a.idKey) || homeKeys.contains(a.idKey)) continue;
                if (sc.pkg.equals(a.component.getPackageName()) && userMatchesApp(sc.user, a.user)) {
                    match = a;
                    break;
                }
            }
            if (match != null && addedKeys.add(match.idKey)) {
                out.add(match);
                if (out.size() >= 4) break;
            }
        }
        return out;
    }

    List<String> computeSurfacedUnreadKeys() {
        Set<String> hiddenSet = new HashSet<>(act.getStringList(AppRepository.K_HIDDEN));
        Map<String, MainActivity.AppEntry> byKey = act.appRepo.appByKeyMap;
        JSONArray folders = act.appRepo.getFoldersArray();
        HomeSlotStore.ensureFolderIds(folders);
        List<String> slots = HomeSlotStore.loadSlots(act.prefs, act.getStringList(AppRepository.K_FAVS), folders);
        Set<String> homeKeys = new HashSet<>();
        Set<String> homeScopes = new HashSet<>();
        collectHomeKeysAndScopes(hiddenSet, byKey, slots, folders, homeKeys, homeScopes);
        List<MainActivity.AppEntry> apps = computeSurfacedUnreadApps(hiddenSet, byKey, homeKeys, homeScopes);
        if (apps.isEmpty()) return Collections.emptyList();
        List<String> keys = new ArrayList<>(apps.size());
        for (MainActivity.AppEntry a : apps) keys.add(a.idKey);
        return keys;
    }

    // ---------- ViewHolders & getView ----------

    static final class AppRowHolder {
        LinearLayout cardRow;
        TextView gutterView;
        ImageView iconView;
        LinearLayout textCol;
        TextView titleView;
        TextView subNotifView;
        View popupIndicator;
        View unreadBadge;
        TextView dragHandle;
    }

    static final class FolderRowHolder {
        ImageView iv;
        TextView t1;
        TextView t2;
        View dot;
        TextView dragHandle;
    }

    static final class ShortcutRowHolder {
        ImageView iv;
        TextView t1;
        TextView t2;
        TextView dragHandle;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        MainActivity.StreamRow row = streamRows.get(position);
        if (convertView != null && !waveCouplingActive && waveReboundAnim == null) {
            resetItemWaveTransform(convertView);
        }

        if (row.type == MainActivity.StreamRow.TYPE_SURFACED_DIVIDER) {
            LinearLayout wrap = convertView instanceof LinearLayout && "surf_div".equals(convertView.getTag())
                    ? (LinearLayout) convertView : null;
            if (wrap == null) {
                wrap = new LinearLayout(act);
                wrap.setTag("surf_div");
                wrap.setOrientation(LinearLayout.HORIZONTAL);
                wrap.setGravity(Gravity.CENTER_VERTICAL);
                wrap.setPadding(act.dp(4), act.dp(10), act.dp(4), act.dp(6));
                View bar = new View(act);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor((act.theme.accent & 0x00FFFFFF) | (act.theme.isLight ? 0x48000000 : 0x62000000));
                bg.setCornerRadius(act.dp(1f));
                bar.setBackground(bg);
                wrap.addView(bar, new LinearLayout.LayoutParams(act.dp(26), Math.max(2, act.dp(1.5f))));
            }
            return wrap;
        }

        if (row.type == MainActivity.StreamRow.TYPE_CONTEXT_SUGGEST) {
            LinearLayout wrap = new LinearLayout(act);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setBackground(act.theme.subtleGhostPill(act.dpUnit, 16));
            wrap.setPadding(act.dp(12), act.dp(9), act.dp(10), act.dp(9));

            LinearLayout top = new LinearLayout(act);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            VectorGlyphView mic = new VectorGlyphView(act, VectorGlyphView.IC_MUSIC, act.theme.accent, act.dpUnit);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(act.dp(14), act.dp(14));
            mlp.rightMargin = act.dp(6);
            top.addView(mic, mlp);
            top.addView(act.makeText("已连接耳机 · 推荐播放", 11.8f, act.theme.accent, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView close = act.makeText("✕", 12.5f, act.theme.textSecondary, true);
            close.setPadding(act.dp(8), act.dp(2), act.dp(4), act.dp(2));
            close.setOnClickListener(v -> {
                if (act.contextEngine != null) act.contextEngine.dismissCurrentSession();
            });
            top.addView(close);
            wrap.addView(top);

            if (row.contextApps != null && !row.contextApps.isEmpty()) {
                LinearLayout pills = new LinearLayout(act);
                pills.setOrientation(LinearLayout.HORIZONTAL);
                pills.setPadding(0, act.dp(7), 0, 0);
                for (final MainActivity.AppEntry a : row.contextApps) {
                    LinearLayout pill = new LinearLayout(act);
                    pill.setOrientation(LinearLayout.HORIZONTAL);
                    pill.setGravity(Gravity.CENTER_VERTICAL);
                    pill.setBackground(act.theme.accentGlowPill(act.dpUnit, 12));
                    pill.setPadding(act.dp(9), act.dp(6), act.dp(11), act.dp(6));
                    if (act.iconRenderer.cachedShowIcons) {
                        ImageView iv = new ImageView(act);
                        act.iconRenderer.bindShapedIconAsync(a, iv);
                        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(act.dp(20), act.dp(20));
                        ilp.rightMargin = act.dp(6);
                        pill.addView(iv, ilp);
                    }
                    TextView tv = act.makeText(a.label, 12.6f, act.theme.textPrimary, true);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    pill.addView(tv);
                    pill.setOnClickListener(v -> act.appRepo.launchApp(a, v));
                    LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    plp.rightMargin = act.dp(8);
                    pills.addView(pill, plp);
                }
                wrap.addView(pills);
            }
            FrameLayout outer = new FrameLayout(act);
            outer.setPadding(0, act.dp(2), 0, act.dp(8));
            outer.addView(wrap, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return outer;
        }

        if (row.type == MainActivity.StreamRow.TYPE_QUICK_SETTING) {
            FrameLayout wrap = convertView instanceof FrameLayout && "qs_row".equals(convertView.getTag())
                    ? (FrameLayout) convertView : null;
            LinearLayout pill;
            TextView t1, t2;
            if (wrap == null) {
                wrap = new FrameLayout(act);
                wrap.setTag("qs_row");
                wrap.setPadding(0, act.dp(3), 0, act.dp(3));
                pill = new LinearLayout(act);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER_VERTICAL);
                pill.setBackground(act.theme.subtleGhostPill(act.dpUnit, 15));
                pill.setPadding(act.dp(13), act.dp(10), act.dp(13), act.dp(10));
                VectorGlyphView ic = new VectorGlyphView(act, VectorGlyphView.IC_SHAPES, act.theme.accent, act.dpUnit);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(act.dp(17), act.dp(17));
                ilp.rightMargin = act.dp(10);
                pill.addView(ic, ilp);
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                t1 = new TextView(act);
                t2 = new TextView(act);
                col.addView(t1);
                col.addView(t2);
                pill.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                wrap.addView(pill, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                pill = (LinearLayout) wrap.getChildAt(0);
                LinearLayout col = (LinearLayout) pill.getChildAt(1);
                t1 = (TextView) col.getChildAt(0);
                t2 = (TextView) col.getChildAt(1);
            }
            t1.setText(row.text);
            t1.setTextColor(act.theme.textPrimary);
            t1.setTypeface(act.typefaceBold);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(14f));
            t2.setText(row.slotToken != null ? row.slotToken : "系统快捷设置");
            t2.setTextColor(act.theme.accent);
            t2.setTypeface(act.typeface);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(11.2f));
            final Intent intent = row.actionIntent;
            pill.setOnClickListener(v -> {
                if (intent != null && act.startIntentSafely(intent)) act.searchCtrl.closeInstantSearch();
            });
            return wrap;
        }

        if (row.type == MainActivity.StreamRow.TYPE_CALC_RESULT) {
            FrameLayout wrap = convertView instanceof FrameLayout && "calc_row".equals(convertView.getTag())
                    ? (FrameLayout) convertView : null;
            TextView tv;
            if (wrap == null) {
                wrap = new FrameLayout(act);
                wrap.setTag("calc_row");
                wrap.setPadding(0, act.dp(3), 0, act.dp(3));
                LinearLayout pill = new LinearLayout(act);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER_VERTICAL);
                pill.setBackground(act.theme.accentGlowPill(act.dpUnit, 18));
                pill.setPadding(act.dp(14), act.dp(11), act.dp(14), act.dp(11));
                VectorGlyphView ic = new VectorGlyphView(act, VectorGlyphView.IC_CALC, act.theme.accent, act.dpUnit);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(act.dp(18), act.dp(18));
                ilp.rightMargin = act.dp(10);
                pill.addView(ic, ilp);
                tv = new TextView(act);
                pill.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                wrap.addView(pill, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                LinearLayout pill = (LinearLayout) wrap.getChildAt(0);
                tv = (TextView) pill.getChildAt(1);
            }
            tv.setText("= " + row.text + "   · 点击复制");
            tv.setTextColor(act.theme.accent);
            tv.setTypeface(act.typefaceBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(17));
            return wrap;
        }

        if (row.type == MainActivity.StreamRow.TYPE_WEB_SEARCH) {
            FrameLayout wrap = convertView instanceof FrameLayout && "web_row".equals(convertView.getTag())
                    ? (FrameLayout) convertView : null;
            LinearLayout pill;
            TextView tv;
            if (wrap == null) {
                wrap = new FrameLayout(act);
                wrap.setTag("web_row");
                wrap.setPadding(0, act.dp(3), 0, act.dp(3));
                pill = new LinearLayout(act);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER_VERTICAL);
                pill.setBackground(act.theme.subtleGhostPill(act.dpUnit, 16));
                pill.setPadding(act.dp(14), act.dp(11), act.dp(14), act.dp(11));
                VectorGlyphView ic = new VectorGlyphView(act, VectorGlyphView.IC_GLOBE, act.theme.accent, act.dpUnit);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(act.dp(17), act.dp(17));
                ilp.rightMargin = act.dp(10);
                pill.addView(ic, ilp);
                tv = new TextView(act);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                pill.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                wrap.addView(pill, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                pill = (LinearLayout) wrap.getChildAt(0);
                tv = (TextView) pill.getChildAt(1);
            }
            tv.setText("使用 " + act.searchCtrl.getCurrentSearchEngineName() + " 搜索「" + row.text + "」");
            tv.setTextColor(act.theme.textPrimary);
            tv.setTypeface(act.typefaceBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(13.8f));
            final String qText = row.text;
            pill.setOnClickListener(v -> act.searchCtrl.openWebSearch(qText));
            return wrap;
        }

        final String cleanSearchQ = act.searchActive
                ? act.searchCtrl.getQueryText().toLowerCase(Locale.ROOT).replace(" ", "")
                : "";

        if (row.type == MainActivity.StreamRow.TYPE_SHORTCUT_RESULT) {
            LinearLayout rowView = convertView instanceof LinearLayout && "sc_row".equals(convertView.getTag())
                    ? (LinearLayout) convertView : null;
            ImageView iv;
            TextView t1, t2;
            if (rowView == null) {
                rowView = new LinearLayout(act);
                rowView.setTag("sc_row");
                rowView.setOrientation(LinearLayout.HORIZONTAL);
                rowView.setGravity(Gravity.CENTER_VERTICAL);
                rowView.setPadding(act.dp(4), act.dp(8), act.dp(12), act.dp(8));
                iv = new ImageView(act);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(act.dp(34), act.dp(34));
                ilp.rightMargin = act.dp(13);
                rowView.addView(iv, ilp);
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                t1 = new TextView(act);
                t1.setSingleLine(true);
                t1.setEllipsize(TextUtils.TruncateAt.END);
                t2 = new TextView(act);
                t2.setSingleLine(true);
                t2.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(t1);
                col.addView(t2);
                rowView.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                iv = (ImageView) rowView.getChildAt(0);
                LinearLayout col = (LinearLayout) rowView.getChildAt(1);
                t1 = (TextView) col.getChildAt(0);
                t2 = (TextView) col.getChildAt(1);
            }
            if (row.app != null) iv.setImageDrawable(act.iconRenderer.getShapedIcon(row.app));
            t1.setText(cleanSearchQ.isEmpty() ? row.text : act.searchCtrl.buildHighlightedLabel(row.text, cleanSearchQ));
            t1.setTextColor(act.theme.textPrimary);
            t1.setTypeface(act.typeface);
            t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(14.5f));
            t2.setText(row.app != null ? (row.app.label + " · 快捷方式") : "应用快捷方式");
            t2.setTextColor(act.theme.accent);
            t2.setTypeface(act.typeface);
            t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(11.5f));
            rowView.setOnClickListener(v -> {
                if (row.shortcut != null) act.searchCtrl.startSearchShortcut(row.shortcut, row.app);
            });
            return rowView;
        }

        final float iconScale = act.iconRenderer.cachedIconSizeScale;
        final boolean showIcons = act.iconRenderer.cachedShowIcons;

        if (row.type == MainActivity.StreamRow.TYPE_PINNED_SHORTCUT) {
            LinearLayout rowView = convertView instanceof LinearLayout
                    && "pinned_sc_row".equals(convertView.getTag(R.id.tag_row_type))
                    ? (LinearLayout) convertView : null;
            ShortcutRowHolder sh;
            if (rowView == null) {
                rowView = new LinearLayout(act);
                rowView.setTag("pinned_sc_row");
                rowView.setTag(R.id.tag_row_type, "pinned_sc_row");
                rowView.setOrientation(LinearLayout.HORIZONTAL);
                rowView.setGravity(Gravity.CENTER_VERTICAL);
                sh = new ShortcutRowHolder();
                sh.iv = new ImageView(act);
                rowView.addView(sh.iv, new LinearLayout.LayoutParams(act.dp(40), act.dp(40)));
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                sh.t1 = new TextView(act);
                sh.t1.setSingleLine(true);
                sh.t1.setEllipsize(TextUtils.TruncateAt.END);
                sh.t1.setShadowLayer(act.theme.isLight ? act.dp(1.0f) : act.dp(2.2f), 0f, act.dp(0.6f),
                        act.theme.isLight ? 0x20FFFFFF : 0x48000000);
                sh.t2 = new TextView(act);
                sh.t2.setSingleLine(true);
                sh.t2.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(sh.t1);
                col.addView(sh.t2);
                rowView.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                sh.dragHandle = act.makeText("≡", 18f, act.theme.accent, true);
                sh.dragHandle.setGravity(Gravity.CENTER);
                rowView.addView(sh.dragHandle, new LinearLayout.LayoutParams(act.dp(38), act.dp(36)));
                rowView.setTag(R.id.tag_row_holder, sh);
            } else {
                sh = (ShortcutRowHolder) rowView.getTag(R.id.tag_row_holder);
            }
            int scIconPx = act.dp(40 * iconScale);
            LinearLayout.LayoutParams ilp = (LinearLayout.LayoutParams) sh.iv.getLayoutParams();
            if (ilp.width != scIconPx || ilp.height != scIconPx) {
                ilp.width = scIconPx;
                ilp.height = scIconPx;
                ilp.rightMargin = act.dp(15);
                sh.iv.setLayoutParams(ilp);
            }
            sh.iv.setVisibility(showIcons ? View.VISIBLE : View.GONE);
            if (showIcons) {
                sh.iv.setImageDrawable(act.iconRenderer.getPinnedShortcutDrawable(
                        row.slotToken, row.shortcut, row.app, act.launcherApps));
            }
            sh.t1.setText(row.text != null ? row.text : "快捷方式");
            sh.t1.setTextColor(act.theme.textPrimary);
            sh.t1.setTypeface(act.typeface);
            sh.t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(15.5f));
            sh.t2.setText(row.app != null ? (row.app.label + " · 固定快捷方式") : "固定快捷方式");
            sh.t2.setTextColor(act.theme.textSecondary);
            sh.t2.setTypeface(act.typeface);
            sh.t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(11.4f));
            sh.t2.setVisibility(View.VISIBLE);

            boolean canDrag = act.homeReorderMode && row.slotToken != null;
            sh.dragHandle.setVisibility(canDrag ? View.VISIBLE : View.GONE);
            rowView.setAlpha(act.homeDraggingRow == position ? 0.85f : 1f);
            rowView.setScaleX(act.homeDraggingRow == position ? 1.02f : 1f);
            rowView.setScaleY(act.homeDraggingRow == position ? 1.02f : 1f);

            float mul = cachedRowSpacingMul;
            int vPad = act.dp(8.5f * mul);
            rowView.setPadding(act.dp(2), vPad, act.dp(12), vPad);
            if (cachedFavCards) {
                rowView.setBackground(act.cachedFavCardNormal);
                rowView.setPadding(act.dp(10), act.dp(6.5f * mul), act.dp(14), act.dp(6.5f * mul));
            } else {
                rowView.setBackground(null);
            }
            final String tok = row.slotToken;
            final ShortcutInfo fSc = row.shortcut;
            final MainActivity.AppEntry fOwner = row.app;
            rowView.setOnClickListener(v -> {
                if (act.homeReorderMode) return;
                if (tok != null) act.appRepo.startShortcutToken(tok);
            });
            rowView.setOnLongClickListener(v -> {
                if (act.homeReorderMode) return true;
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (act.popupController != null && tok != null) {
                    act.popupController.showPinnedShortcutPopup(v, tok, fSc, fOwner);
                }
                return true;
            });
            return rowView;
        }

        if (row.type == MainActivity.StreamRow.TYPE_FOLDER) {
            LinearLayout rowView = convertView instanceof LinearLayout
                    && "folder_row".equals(convertView.getTag(R.id.tag_row_type))
                    ? (LinearLayout) convertView : null;
            FolderRowHolder fh;
            if (rowView == null) {
                rowView = new LinearLayout(act);
                rowView.setTag("folder_row");
                rowView.setTag(R.id.tag_row_type, "folder_row");
                rowView.setOrientation(LinearLayout.HORIZONTAL);
                rowView.setGravity(Gravity.CENTER_VERTICAL);
                fh = new FolderRowHolder();
                fh.iv = new ImageView(act);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(act.dp(40), act.dp(40));
                ilp.rightMargin = act.dp(15);
                rowView.addView(fh.iv, ilp);
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                fh.t1 = new TextView(act);
                fh.t1.setSingleLine(true);
                fh.t1.setEllipsize(TextUtils.TruncateAt.END);
                fh.t1.setShadowLayer(act.theme.isLight ? act.dp(1.0f) : act.dp(2.2f), 0f, act.dp(0.6f),
                        act.theme.isLight ? 0x20FFFFFF : 0x48000000);
                fh.t2 = new TextView(act);
                fh.t2.setSingleLine(true);
                fh.t2.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(fh.t1);
                col.addView(fh.t2);
                rowView.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                fh.dot = new View(act);
                GradientDrawable dbg = new GradientDrawable();
                dbg.setShape(GradientDrawable.OVAL);
                dbg.setColor(act.theme.accent);
                fh.dot.setBackground(dbg);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(act.dp(7), act.dp(7));
                dlp.leftMargin = act.dp(8);
                rowView.addView(fh.dot, dlp);
                fh.dragHandle = act.makeText("≡", 18f, act.theme.accent, true);
                fh.dragHandle.setGravity(Gravity.CENTER);
                rowView.addView(fh.dragHandle, new LinearLayout.LayoutParams(act.dp(38), act.dp(36)));
                rowView.setTag(R.id.tag_row_holder, fh);
            } else {
                fh = (FolderRowHolder) rowView.getTag(R.id.tag_row_holder);
            }

            int fIconPx = act.dp(40 * iconScale);
            LinearLayout.LayoutParams filp = (LinearLayout.LayoutParams) fh.iv.getLayoutParams();
            if (filp.width != fIconPx || filp.height != fIconPx) {
                filp.width = fIconPx;
                filp.height = fIconPx;
                filp.rightMargin = act.dp(15);
                fh.iv.setLayoutParams(filp);
            }

            JSONObject fo = act.appRepo.getFoldersArray().optJSONObject(row.folderIdx);
            JSONArray appsArr = fo != null ? fo.optJSONArray("apps") : null;
            boolean tapLaunchFirst = fo != null && fo.optBoolean("tapLaunchFirst", false);
            int iconStyle = fo != null ? fo.optInt("iconStyle", 0) : 0;
            List<Drawable> memberIcons = new ArrayList<>();
            MainActivity.AppEntry firstValidApp = null;
            boolean anyUnread = false;
            NotificationHubService.NotifItem newestMemberNotif = null;
            MainActivity.AppEntry newestMemberApp = null;
            int cnt = appsArr != null ? appsArr.length() : 0;
            for (int i = 0; i < cnt; i++) {
                String itemTok = appsArr.optString(i, "");
                MainActivity.AppEntry ma = HomeSlotStore.isShortcutSlot(itemTok)
                        ? act.appRepo.resolveShortcutOwner(itemTok) : act.appRepo.findAppByKey(itemTok);
                if (HomeSlotStore.isShortcutSlot(itemTok) && memberIcons.size() < 4) {
                    Drawable sd = act.iconRenderer.getPinnedShortcutDrawable(
                            itemTok, act.appRepo.resolvePinnedShortcut(itemTok), ma, act.launcherApps);
                    if (sd != null) memberIcons.add(sd);
                }
                if (ma != null) {
                    if (firstValidApp == null && !HomeSlotStore.isShortcutSlot(itemTok)) firstValidApp = ma;
                    if (!HomeSlotStore.isShortcutSlot(itemTok) && memberIcons.size() < 4) {
                        Drawable d = act.iconRenderer.getShapedIcon(ma);
                        if (d != null) memberIcons.add(d);
                    }
                    if (ma.component != null) {
                        String mPkg = ma.component.getPackageName();
                        if (NotificationHubService.hasUnreadForApp(mPkg, ma.user)) {
                            anyUnread = true;
                            if (cachedInlineNotif) {
                                NotificationHubService.NotifItem ni = NotificationHubService.getLatestForApp(mPkg, ma.user);
                                if (ni != null && (newestMemberNotif == null || ni.postTime > newestMemberNotif.postTime)) {
                                    newestMemberNotif = ni;
                                    newestMemberApp = ma;
                                }
                            }
                        }
                    }
                }
            }
            fh.iv.setVisibility(showIcons ? View.VISIBLE : View.GONE);
            if (showIcons) {
                fh.iv.setImageDrawable(act.iconRenderer.getFolderIcon(row.folderIdx, memberIcons, iconStyle, appsArr));
            }
            fh.t1.setText(row.text);
            fh.t1.setTextColor(act.theme.textPrimary);
            fh.t1.setTypeface(act.typeface);
            fh.t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(15.5f));
            boolean hasNotifPreview = newestMemberNotif != null && newestMemberApp != null;
            if (hasNotifPreview) {
                String mp = newestMemberApp.component != null ? newestMemberApp.component.getPackageName() : "";
                String preview = NotificationHubService.isPackagePrivate(act, mp)
                        ? NotificationSummaryManager.maskIfPrivate(mp, Collections.singleton(mp),
                                newestMemberNotif.title, newestMemberNotif.text, 1)
                        : ((newestMemberNotif.title.isEmpty() ? "" : newestMemberNotif.title + "：") + newestMemberNotif.text);
                fh.t2.setText(newestMemberApp.label + " · " + preview);
                fh.t2.setTextColor(act.theme.isLight ? 0xB8141824 : 0xCCE2E8F0);
                fh.t2.setVisibility(View.VISIBLE);
            } else if (cnt == 0) {
                fh.t2.setText("空文件夹 · 长按选应用");
                fh.t2.setTextColor(act.theme.textSecondary);
                fh.t2.setVisibility(View.VISIBLE);
            } else if (tapLaunchFirst) {
                fh.t2.setText("轻点直开 · " + cnt + " 项");
                fh.t2.setTextColor(act.theme.textSecondary);
                fh.t2.setVisibility(View.VISIBLE);
            } else {
                fh.t2.setVisibility(View.GONE);
            }
            fh.t2.setTypeface(act.typeface);
            fh.t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(11.6f));
            fh.dot.setVisibility((!act.homeReorderMode && anyUnread && !hasNotifPreview) ? View.VISIBLE : View.GONE);
            fh.dragHandle.setVisibility(act.homeReorderMode && row.slotToken != null ? View.VISIBLE : View.GONE);
            rowView.setAlpha(act.homeDraggingRow == position ? 0.85f : 1f);
            rowView.setScaleX(act.homeDraggingRow == position ? 1.02f : 1f);
            rowView.setScaleY(act.homeDraggingRow == position ? 1.02f : 1f);

            float mul = cachedRowSpacingMul;
            int vPad = act.dp(8.5f * mul);
            rowView.setPadding(act.dp(2), vPad, act.dp(12), vPad);
            if (cachedFavCards) {
                rowView.setBackground(hasNotifPreview ? act.cachedFavCardNotif : act.cachedFavCardNormal);
                rowView.setPadding(act.dp(10), act.dp(6.5f * mul), act.dp(14), act.dp(6.5f * mul));
            } else {
                rowView.setBackground(null);
            }
            final int fIdx = row.folderIdx;
            final MainActivity.AppEntry fFirst = firstValidApp;
            final boolean fTapFirst = tapLaunchFirst;
            rowView.setOnClickListener(v -> {
                if (act.homeReorderMode) return;
                if (fTapFirst && fFirst != null) act.appRepo.launchApp(fFirst, v);
                else if (act.popupController != null) act.popupController.showFolderPopup(v, fIdx, false);
            });
            rowView.setOnLongClickListener(v -> {
                if (act.homeReorderMode) return true;
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (act.popupController != null) act.popupController.showFolderPopup(v, fIdx, true);
                return true;
            });
            return rowView;
        }

        if (row.type == MainActivity.StreamRow.TYPE_SECTION) {
            TextView tv = convertView instanceof TextView ? (TextView) convertView : new TextView(act);
            tv.setText(row.text);
            tv.setTextColor(act.theme.textPrimary);
            boolean isHighlighted = highlightedGroup != 0 && row.text != null
                    && row.text.length() == 1 && row.text.charAt(0) == highlightedGroup;
            tv.setAlpha(highlightedGroup == 0 ? 0.65f : (isHighlighted ? 1.0f : 0.25f));
            tv.setTypeface(act.typefaceBold);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(13.0f));
            tv.setPadding(act.dp(4), act.dp(14 * cachedRowSpacingMul), 0, act.dp(4));
            return tv;
        }

        // TYPE_FAV_APP / TYPE_ALL_APP
        boolean isFav = (row.type == MainActivity.StreamRow.TYPE_FAV_APP);
        LinearLayout outerWrap;
        AppRowHolder h;
        if (convertView instanceof LinearLayout && "app_row_v2".equals(convertView.getTag())) {
            outerWrap = (LinearLayout) convertView;
            h = (AppRowHolder) outerWrap.getTag(R.id.tag_row_holder);
        } else {
            outerWrap = new LinearLayout(act);
            outerWrap.setOrientation(LinearLayout.VERTICAL);
            outerWrap.setTag("app_row_v2");
            h = new AppRowHolder();
            h.cardRow = new LinearLayout(act);
            h.cardRow.setOrientation(LinearLayout.HORIZONTAL);
            h.cardRow.setGravity(Gravity.CENTER_VERTICAL);
            h.gutterView = new TextView(act);
            h.gutterView.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            h.gutterView.setSingleLine(true);
            h.gutterView.setTypeface(act.typefaceBold);
            h.iconView = new ImageView(act);
            h.textCol = new LinearLayout(act);
            h.textCol.setOrientation(LinearLayout.VERTICAL);
            h.titleView = new TextView(act);
            h.titleView.setMaxLines(2);
            h.titleView.setHorizontallyScrolling(false);
            h.titleView.setEllipsize(TextUtils.TruncateAt.END);
            h.titleView.setShadowLayer(act.theme.isLight ? act.dp(1.0f) : act.dp(2.2f), 0f, act.dp(0.6f),
                    act.theme.isLight ? 0x20FFFFFF : 0x48000000);
            h.subNotifView = new TextView(act);
            h.subNotifView.setMaxLines(1);
            h.subNotifView.setHorizontallyScrolling(false);
            h.subNotifView.setEllipsize(TextUtils.TruncateAt.END);
            h.textCol.addView(h.titleView);
            h.textCol.addView(h.subNotifView);
            h.popupIndicator = new PopupChevronView(act, act.theme.textSecondary, act.dpUnit);
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(act.dp(10), act.dp(12));
            chevLp.leftMargin = act.dp(6);
            h.unreadBadge = new View(act);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(act.theme.accent);
            h.unreadBadge.setBackground(dotBg);
            h.dragHandle = act.makeText("≡", 18f, act.theme.accent, true);
            h.dragHandle.setGravity(Gravity.CENTER);
            h.dragHandle.setVisibility(View.GONE);
            h.cardRow.addView(h.gutterView, new LinearLayout.LayoutParams(act.dp(26), ViewGroup.LayoutParams.WRAP_CONTENT));
            h.cardRow.addView(h.iconView);
            h.cardRow.addView(h.textCol, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            h.cardRow.addView(h.popupIndicator, chevLp);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(act.dp(7), act.dp(7));
            dotLp.leftMargin = act.dp(8);
            h.cardRow.addView(h.unreadBadge, dotLp);
            h.cardRow.addView(h.dragHandle, new LinearLayout.LayoutParams(act.dp(38), act.dp(36)));

            final LinearLayout rowAnchor = outerWrap;
            final ImageView rowIconRef = h.iconView;
            h.cardRow.setOnTouchListener((v, ev) -> {
                int a = ev.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.975f).scaleY(0.975f).setDuration(65).start();
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(135)
                            .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f)).start();
                }
                return false;
            });
            h.cardRow.setOnClickListener(v -> {
                if (act.homeReorderMode || isWaveScrubbing
                        || (SystemClock.uptimeMillis() - lastWaveReleaseMs) < 220L) return;
                Object tag = v.getTag();
                if (!(tag instanceof MainActivity.AppEntry)) return;
                View anchorSrc = (act.iconRenderer.cachedShowIcons && rowIconRef.getVisibility() == View.VISIBLE)
                        ? rowIconRef : v;
                act.appRepo.openAppOrNotificationTarget((MainActivity.AppEntry) tag, anchorSrc, true);
            });
            h.cardRow.setOnLongClickListener(v -> {
                if (act.homeReorderMode || isWaveScrubbing) return true;
                Object tag = v.getTag();
                if (!(tag instanceof MainActivity.AppEntry)) return true;
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (act.popupController != null) act.popupController.showAppPopup(rowAnchor, (MainActivity.AppEntry) tag, true);
                return true;
            });
            outerWrap.addView(h.cardRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            outerWrap.setTag(R.id.tag_row_holder, h);
        }

        final MainActivity.AppEntry app = row.app;
        h.cardRow.setTag(app);

        boolean showGutter = !isFav && row.text != null;
        boolean isGroupHead = showGutter && !row.text.isEmpty();
        if (showGutter) {
            h.gutterView.setVisibility(View.VISIBLE);
            h.gutterView.setText(row.text);
            h.gutterView.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(13.5f));
            boolean isGutterHighlight = highlightedGroup != 0 && row.text.length() == 1 && row.text.charAt(0) == highlightedGroup;
            h.gutterView.setTextColor(isGutterHighlight ? act.theme.accent : act.theme.textPrimary);
            h.gutterView.setAlpha(highlightedGroup == 0 ? 0.62f : (isGutterHighlight ? 1.0f : 0.22f));
        } else {
            h.gutterView.setVisibility(View.GONE);
        }

        int iconBaseDp = isFav ? 40 : 35;
        int iconSize = act.dp(iconBaseDp * iconScale * Math.min(act.textScale, 1.15f));
        int iconRightMargin = act.dp(isFav ? 15 : 13);
        ViewGroup.LayoutParams curIlp = h.iconView.getLayoutParams();
        if (!(curIlp instanceof LinearLayout.LayoutParams)
                || curIlp.width != iconSize || curIlp.height != iconSize
                || ((LinearLayout.LayoutParams) curIlp).rightMargin != iconRightMargin) {
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(iconSize, iconSize);
            ilp.rightMargin = iconRightMargin;
            h.iconView.setLayoutParams(ilp);
        }
        if (showIcons) {
            h.iconView.setVisibility(View.VISIBLE);
            act.iconRenderer.bindShapedIconAsync(app, h.iconView);
        } else {
            h.iconView.setVisibility(View.GONE);
        }

        boolean isGroupActive = highlightedGroup != 0 && !isFav && app.groupChar == highlightedGroup;
        boolean isDimmed = highlightedGroup != 0 && !isFav && !isGroupActive;

        h.titleView.setTextColor(act.theme.textPrimary);
        h.titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(isFav ? 15.5f : 14.5f));
        h.titleView.setLetterSpacing(0.01f);
        h.titleView.setTypeface(isGroupActive ? act.typefaceBold : act.typeface);
        h.titleView.setText(cleanSearchQ.isEmpty() ? app.label : act.searchCtrl.buildHighlightedLabel(app.label, cleanSearchQ));

        String pkg = app.component != null ? app.component.getPackageName() : "";
        boolean useFavCards = isFav && cachedFavCards;
        boolean hasUnread = !pkg.isEmpty() && NotificationHubService.hasUnreadForApp(pkg, app.user);
        boolean hasPopupChildren = isFav && act.appRepo.hasAppPopupChildren(app.idKey);
        int screenW = act.getResources().getDisplayMetrics().widthPixels;
        int reservedW = act.dp(38 + 24 + (showGutter ? 26 : 0)
                + (showIcons ? (iconBaseDp * iconScale * Math.min(act.textScale, 1.15f) + 14) : 0)
                + (useFavCards ? 28 : 12) + (hasUnread ? 15 : 0) + (hasPopupChildren ? 16 : 0));
        int availTextW = Math.max(act.dp(185), screenW - reservedW);
        h.titleView.setMaxWidth(availTextW);
        h.subNotifView.setMaxWidth(availTextW);

        outerWrap.setAlpha(isDimmed ? 0.30f : 1.0f);

        NotificationHubService.NotifItem notif = (!pkg.isEmpty() && cachedInlineNotif)
                ? NotificationHubService.getLatestForApp(pkg, app.user) : null;
        int notifCount = !pkg.isEmpty() ? NotificationHubService.getCountForApp(pkg, app.user) : 0;
        boolean hasNotif = (notif != null);
        if (hasNotif) {
            String summary;
            if (NotificationHubService.isPackagePrivate(act, pkg)) {
                summary = NotificationSummaryManager.maskIfPrivate(
                        pkg, Collections.singleton(pkg), notif.title, notif.text, notifCount);
            } else {
                String extraCount = notifCount > 1 ? (" · +" + (notifCount - 1)) : "";
                summary = (notif.title.isEmpty() ? "" : notif.title + "：") + notif.text + extraCount;
            }
            h.subNotifView.setText(summary);
            h.subNotifView.setTextColor(act.theme.isLight ? 0xB8141824 : 0xCCE2E8F0);
            h.subNotifView.setTypeface(act.typeface);
            h.subNotifView.setTextSize(TypedValue.COMPLEX_UNIT_SP, act.sp(11.8f));
            h.subNotifView.setVisibility(View.VISIBLE);
        } else {
            h.subNotifView.setVisibility(View.GONE);
        }

        h.popupIndicator.setVisibility(!act.homeReorderMode && hasPopupChildren ? View.VISIBLE : View.GONE);
        h.unreadBadge.setVisibility((!act.homeReorderMode && hasUnread && !hasNotif) ? View.VISIBLE : View.GONE);

        boolean canDragApp = act.homeReorderMode && row.slotToken != null;
        h.dragHandle.setVisibility(canDragApp ? View.VISIBLE : View.GONE);
        ViewGroup.LayoutParams cardLp = h.cardRow.getLayoutParams();
        int targetCardW = canDragApp ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        if (cardLp.width != targetCardW) {
            cardLp.width = targetCardW;
            h.cardRow.setLayoutParams(cardLp);
        }
        LinearLayout.LayoutParams tLp = (LinearLayout.LayoutParams) h.textCol.getLayoutParams();
        int targetTextW = canDragApp ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
        float targetTextWeight = canDragApp ? 1f : 0f;
        if (tLp.width != targetTextW || tLp.weight != targetTextWeight) {
            tLp.width = targetTextW;
            tLp.weight = targetTextWeight;
            h.textCol.setLayoutParams(tLp);
        }
        if (!isDimmed) outerWrap.setAlpha(act.homeDraggingRow == position ? 0.85f : 1.0f);
        outerWrap.setScaleX(act.homeDraggingRow == position ? 1.02f : 1f);
        outerWrap.setScaleY(act.homeDraggingRow == position ? 1.02f : 1f);

        float mul = cachedRowSpacingMul;
        if (useFavCards) {
            h.cardRow.setBackground(hasNotif ? act.cachedFavCardNotif : act.cachedFavCardNormal);
            int vPad = act.dp(6.5f * mul);
            h.cardRow.setPadding(act.dp(10), vPad, act.dp(14), vPad);
            outerWrap.setPadding(0, act.dp(2.2f * mul), act.dp(4), act.dp(2.2f * mul));
        } else {
            h.cardRow.setBackground(null);
            int vPad = act.dp((isFav ? 8.5f : 6.0f) * mul);
            h.cardRow.setPadding(act.dp(2), vPad, act.dp(12), vPad);
            int groupTopGap = (isGroupHead && position > 0) ? act.dp(7f * mul) : 0;
            outerWrap.setPadding(0, groupTopGap, 0, 0);
        }
        return outerWrap;
    }

    private static final class PopupChevronView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        PopupChevronView(android.content.Context ctx, int color, float dp) {
            super(ctx);
            paint.setColor(color);
            paint.setAlpha(112);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.3f * dp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight();
            float cx = w * 0.5f, cy = h * 0.5f;
            float dx = w * 0.22f, dy = h * 0.26f;
            path.reset();
            path.moveTo(cx - dx, cy - dy);
            path.lineTo(cx + dx, cy);
            path.lineTo(cx - dx, cy + dy);
            c.drawPath(path, paint);
        }
    }
}
