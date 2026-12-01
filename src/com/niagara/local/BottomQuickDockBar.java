package com.niagara.local;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

/**
 * ColorOS 17 风格底部流体快启胶囊条 (BottomQuickDockBar v3.1.0)：
 * - 固定于系统底部导航栏正上方，彻底避开系统手势边沿截获与右下角悬浮圆钮；
 * - 静默态仅为极简凝光胶囊横条，不打扰桌面留白；
 * - 左右滑动：流畅形变展开为毛玻璃预览浮岛，轻划松手 0 延迟秒启「最后关闭 / 刚离开的应用」，
 *   继续横拖按 54dp 步进依次预览最近队列并伴触觉刻度反馈，滑回中心松手安全取消；
 * - 向上轻滑：直接呼出 ColorOS 17 折叠堆叠后台（StackedRecentsOverlay）。
 */
final class BottomQuickDockBar extends FrameLayout {

    static final class QuickItem {
        final RecentAppsTracker.TaskRecord record;
        final MainActivity.AppEntry app;
        final Drawable icon;

        QuickItem(RecentAppsTracker.TaskRecord record, MainActivity.AppEntry app, Drawable icon) {
            this.record = record;
            this.app = app;
            this.icon = icon;
        }
    }

    interface Callback {
        List<QuickItem> onPrepareQuickQueue();
        void onQuickLaunch(QuickItem item);
        void onOpenStackedRecents();
        void onTapPill();
    }

    private static final int MODE_NONE = 0;
    private static final int MODE_HORIZONTAL = 1;
    private static final int MODE_UP_TRIGGERED = 2;

    private final float dp;
    private final int touchSlop;

    private AuroraTheme theme;
    private Typeface typeface;
    private Callback callback;
    private boolean userEnabled = true;
    private float searchProgress = 0f;

    // 底部极简胶囊条与触发热区
    private final FrameLayout triggerStrip;
    private final View pillIndicator;

    // 横滑展开的 ColorOS 17 流体预览浮岛
    private final LinearLayout previewIsland;
    private final ImageView previewIcon;
    private final TextView previewTag;
    private final TextView previewName;
    private final LinearLayout previewDots;

    private List<QuickItem> activeQueue = Collections.emptyList();
    private int dragMode = MODE_NONE;
    private int selectedIdx = -1;
    private float downX, downY;

    BottomQuickDockBar(Context ctx) {
        super(ctx);
        this.dp = ctx.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();

        setClipChildren(false);
        setClipToPadding(false);

        // 1. 上方展开的流体预览浮岛（初始隐藏，不拦截空白区点击）
        previewIsland = new LinearLayout(ctx);
        previewIsland.setOrientation(LinearLayout.HORIZONTAL);
        previewIsland.setGravity(Gravity.CENTER_VERTICAL);
        previewIsland.setPadding(dp(12), dp(8), dp(14), dp(8));
        previewIsland.setElevation(10f * dp);
        previewIsland.setVisibility(GONE);

        previewIcon = new ImageView(ctx);
        previewIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        icLp.rightMargin = dp(10);
        previewIsland.addView(previewIcon, icLp);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        previewTag = new TextView(ctx);
        previewTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.4f);
        previewTag.setSingleLine(true);
        textCol.addView(previewTag);

        previewName = new TextView(ctx);
        previewName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.6f);
        previewName.setSingleLine(true);
        previewName.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(previewName);

        previewDots = new LinearLayout(ctx);
        previewDots.setOrientation(LinearLayout.HORIZONTAL);
        previewDots.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtLp.topMargin = dp(3);
        textCol.addView(previewDots, dtLp);

        previewIsland.addView(textCol, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LayoutParams piLp = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        piLp.bottomMargin = dp(34);
        addView(previewIsland, piLp);

        // 2. 底部触发热区（仅占底端 32dp，其余上方区域透明穿透）
        triggerStrip = new FrameLayout(ctx);
        pillIndicator = new View(ctx);
        LayoutParams indLp = new LayoutParams(dp(74), Math.max(dp(4), 4), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        indLp.bottomMargin = dp(10);
        triggerStrip.addView(pillIndicator, indLp);

        LayoutParams tsLp = new LayoutParams(dp(188), dp(32), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addView(triggerStrip, tsLp);
    }

    void bindTheme(AuroraTheme theme, Typeface tf) {
        this.theme = theme;
        this.typeface = tf;
        if (theme == null) return;

        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(dp(4));
        if (theme.isLight) {
            pillBg.setColor(theme.useSystemWallpaper ? 0xB8141824 : 0x66141824);
        } else {
            pillBg.setColor(theme.useSystemWallpaper ? 0xCCFFFFFF : 0x80FFFFFF);
        }
        pillIndicator.setBackground(pillBg);

        GradientDrawable islandBg = new GradientDrawable();
        islandBg.setColor(theme.isLight ? 0xF2FFFFFF : 0xE8151D2E);
        islandBg.setStroke(Math.max(1, dp(0.9f)),
                theme.isLight ? 0x99FFFFFF : AuroraTheme.withAlpha(theme.accent, 0x55));
        islandBg.setCornerRadius(dp(22));
        previewIsland.setBackground(islandBg);

        previewTag.setTextColor(theme.accent);
        previewTag.setTypeface(Typeface.create(tf, Typeface.BOLD));
        previewName.setTextColor(theme.textPrimary);
        previewName.setTypeface(Typeface.create(tf, Typeface.BOLD));
    }

    void setCallback(Callback cb) {
        this.callback = cb;
    }

    void setUserEnabled(boolean enabled) {
        this.userEnabled = enabled;
        if (!enabled) {
            hidePreviewImmediately();
            setVisibility(GONE);
        } else {
            applySearchTransition(searchProgress);
        }
    }

    void applySearchTransition(float progress) {
        this.searchProgress = Math.max(0f, Math.min(1f, progress));
        if (!userEnabled) {
            setVisibility(GONE);
            return;
        }
        if (searchProgress >= 0.92f) {
            hidePreviewImmediately();
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        float a = Math.max(0f, 1f - searchProgress * 1.4f);
        setAlpha(a);
        setTranslationY(dp(12) * searchProgress);
    }

    /** 精准判定屏幕触点是否位于底部胶囊触发条内（上方区域完全不拦截桌面列表）。 */
    boolean isInTriggerZone(float rawX, float rawY) {
        if (!userEnabled || getVisibility() != VISIBLE || getAlpha() < 0.25f) return false;
        int[] loc = new int[2];
        triggerStrip.getLocationOnScreen(loc);
        return rawX >= loc[0] - dp(6) && rawX <= loc[0] + triggerStrip.getWidth() + dp(6)
                && rawY >= loc[1] - dp(6) && rawY <= loc[1] + triggerStrip.getHeight() + dp(10);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!userEnabled || getVisibility() != VISIBLE) return false;
        int act = ev.getActionMasked();

        if (act == MotionEvent.ACTION_DOWN) {
            if (!isInTriggerZone(ev.getRawX(), ev.getRawY())) return false;
            downX = ev.getRawX();
            downY = ev.getRawY();
            dragMode = MODE_NONE;
            selectedIdx = -1;
            activeQueue = callback != null ? callback.onPrepareQuickQueue() : Collections.<QuickItem>emptyList();
            if (activeQueue == null) activeQueue = Collections.emptyList();
            pillIndicator.animate().scaleX(1.18f).scaleY(1.25f).setDuration(110).start();
            return true;
        }

        if (act == MotionEvent.ACTION_MOVE) {
            if (dragMode == MODE_UP_TRIGGERED) return true;
            float dx = ev.getRawX() - downX;
            float dy = ev.getRawY() - downY;

            if (dragMode == MODE_NONE) {
                if (dy < -dp(32) && Math.abs(dy) > Math.abs(dx) * 1.15f) {
                    dragMode = MODE_UP_TRIGGERED;
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    restorePillVisual();
                    if (callback != null) callback.onOpenStackedRecents();
                    return true;
                }
                if (Math.abs(dx) > Math.max(touchSlop, dp(12)) && Math.abs(dx) >= Math.abs(dy) * 0.9f) {
                    dragMode = MODE_HORIZONTAL;
                    showPreviewIsland();
                }
            }

            if (dragMode == MODE_HORIZONTAL) {
                updateHorizontalSelection(dx);
            }
            return true;
        }

        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            boolean isUp = (act == MotionEvent.ACTION_UP);
            if (isUp && dragMode == MODE_HORIZONTAL) {
                if (selectedIdx >= 0 && selectedIdx < activeQueue.size()) {
                    QuickItem chosen = activeQueue.get(selectedIdx);
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    hidePreviewAnimated();
                    restorePillVisual();
                    dragMode = MODE_NONE;
                    selectedIdx = -1;
                    if (callback != null) callback.onQuickLaunch(chosen);
                    return true;
                }
            } else if (isUp && dragMode == MODE_NONE) {
                float dx = ev.getRawX() - downX;
                float dy = ev.getRawY() - downY;
                if (Math.hypot(dx, dy) < touchSlop * 1.4f) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    restorePillVisual();
                    if (callback != null) callback.onTapPill();
                    return true;
                }
            }
            hidePreviewAnimated();
            restorePillVisual();
            dragMode = MODE_NONE;
            selectedIdx = -1;
            return true;
        }
        return super.onTouchEvent(ev);
    }

    private void showPreviewIsland() {
        previewIsland.animate().cancel();
        previewIsland.setVisibility(VISIBLE);
        previewIsland.setAlpha(0f);
        previewIsland.setScaleX(0.86f);
        previewIsland.setScaleY(0.86f);
        previewIsland.setTranslationY(dp(14));
        previewIsland.animate()
                .alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(170)
                .setInterpolator(new OvershootInterpolator(1.2f))
                .start();
    }

    private void hidePreviewAnimated() {
        if (previewIsland.getVisibility() != VISIBLE) return;
        previewIsland.animate().cancel();
        previewIsland.animate()
                .alpha(0f).scaleX(0.88f).scaleY(0.88f).translationY(dp(10))
                .setDuration(140)
                .setInterpolator(new DecelerateInterpolator(2f))
                .withEndAction(() -> previewIsland.setVisibility(GONE))
                .start();
    }

    private void hidePreviewImmediately() {
        previewIsland.animate().cancel();
        previewIsland.setVisibility(GONE);
        dragMode = MODE_NONE;
        selectedIdx = -1;
    }

    private void restorePillVisual() {
        pillIndicator.animate().scaleX(1f).scaleY(1f).translationX(0f).setDuration(150).start();
    }

    private void updateHorizontalSelection(float dx) {
        float nudge = Math.max(-dp(14), Math.min(dp(14), dx * 0.10f));
        pillIndicator.setTranslationX(nudge);
        previewIsland.setTranslationX(nudge * 0.7f);

        if (activeQueue.isEmpty()) {
            selectedIdx = -1;
            previewIcon.setVisibility(GONE);
            previewTag.setText("底部快启");
            previewName.setText("暂无最近关闭应用");
            previewDots.removeAllViews();
            return;
        }

        float absDx = Math.abs(dx);
        int nextIdx;
        if (absDx < dp(20)) {
            nextIdx = -1;
        } else {
            int step = (int) ((absDx - dp(20)) / dp(54));
            nextIdx = Math.max(0, Math.min(activeQueue.size() - 1, step));
        }

        if (nextIdx != selectedIdx) {
            selectedIdx = nextIdx;
            if (selectedIdx >= 0) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                bindPreviewItem(activeQueue.get(selectedIdx), selectedIdx, activeQueue.size());
            } else {
                previewIcon.setVisibility(GONE);
                previewTag.setText("松手取消");
                previewName.setText("继续横滑切换最近应用");
                previewDots.removeAllViews();
            }
        }
    }

    private void bindPreviewItem(QuickItem item, int idx, int total) {
        if (item.icon != null) {
            previewIcon.setImageDrawable(item.icon);
            previewIcon.setVisibility(VISIBLE);
        } else {
            previewIcon.setVisibility(GONE);
        }
        String badge = item.record.badgeLabel;
        if (TextUtils.isEmpty(badge)) badge = (idx == 0 ? "最后关闭" : "最近 #" + (idx + 1));
        previewTag.setText(badge + " · 松手即启");
        previewName.setText(item.app.label);

        previewDots.removeAllViews();
        int dotsCount = Math.min(total, 6);
        int accent = theme != null ? theme.accent : 0xFF38BDF8;
        int dimCol = (theme != null && theme.isLight) ? 0x33141824 : 0x44FFFFFF;
        for (int i = 0; i < dotsCount; i++) {
            View dot = new View(getContext());
            boolean active = (i == idx) || (i == dotsCount - 1 && idx >= dotsCount);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(3));
            g.setColor(active ? accent : dimCol);
            dot.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    active ? dp(12) : dp(4), dp(4));
            if (i > 0) lp.leftMargin = dp(4);
            previewDots.addView(dot, lp);
        }
    }

    private int dp(float v) {
        return Math.round(v * dp);
    }
}
