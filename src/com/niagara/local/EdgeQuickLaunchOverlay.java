package com.niagara.local;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.List;

/**
 * 桌面空白区双向滑出快启浮层 (EdgeQuickLaunchOverlay v3.1.2)：
 * - 零底部横杠：彻底移除桌面自带底部横杠，后台多任务完全交由系统底部手势条上推唤起；
 * - 双向对称跟手滑出：
 *   1) 在桌面空白区向左滑：毛玻璃预览胶囊从「屏幕左侧」随手指实时滑出，松手从左侧启动最后退出的应用；
 *   2) 在桌面空白区向右滑：毛玻璃预览胶囊从「屏幕右侧」随手指实时滑出，松手从右侧启动最后退出的应用；
 * - 持续同向拖动按 56dp 步进切换最近退出队列（#1 → #2 → #3...），往回退松手安全取消；
 * - 静默态保持 GONE，零绘制、零触摸拦截开销。
 */
final class EdgeQuickLaunchOverlay extends FrameLayout {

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
        void onQuickLaunch(QuickItem item, View sourceView, boolean fromLeft);
    }

    private static final PathInterpolator FLUID_EASE = new PathInterpolator(0.22f, 1f, 0.36f, 1f);

    private final float dp;
    private AuroraTheme theme;
    private Callback callback;
    private boolean userEnabled = true;

    private final LinearLayout previewCard;
    private final ImageView previewIcon;
    private final LinearLayout textCol;
    private final TextView previewTag;
    private final TextView previewName;
    private final LinearLayout previewDots;

    private List<QuickItem> activeQueue = Collections.emptyList();
    private boolean tracking = false;
    private boolean fromLeftSide = true;
    private int selectedIdx = -1;
    private int topInsetPx = 0;
    private int navBottomPx = 0;

    EdgeQuickLaunchOverlay(Context ctx) {
        super(ctx);
        this.dp = ctx.getResources().getDisplayMetrics().density;

        setClickable(false);
        setFocusable(false);
        setClipChildren(false);
        setClipToPadding(false);
        setVisibility(GONE);

        previewCard = new LinearLayout(ctx);
        previewCard.setOrientation(LinearLayout.HORIZONTAL);
        previewCard.setGravity(Gravity.CENTER_VERTICAL);
        previewCard.setPadding(dp(14), dp(10), dp(14), dp(10));
        previewCard.setElevation(12f * dp);

        previewIcon = new ImageView(ctx);
        previewIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);

        textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        previewTag = new TextView(ctx);
        previewTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.6f);
        previewTag.setSingleLine(true);

        previewName = new TextView(ctx);
        previewName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        previewName.setSingleLine(true);
        previewName.setEllipsize(TextUtils.TruncateAt.END);
        previewName.setMaxWidth(dp(168));

        previewDots = new LinearLayout(ctx);
        previewDots.setOrientation(LinearLayout.HORIZONTAL);
        previewDots.setGravity(Gravity.CENTER_VERTICAL);

        textCol.addView(previewTag, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        textCol.addView(previewName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams dtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dtLp.topMargin = dp(4);
        textCol.addView(previewDots, dtLp);

        arrangeCardForSide(true);
        addView(previewCard, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.TOP));
    }

    void bindTheme(AuroraTheme theme, Typeface tf, Typeface boldTf) {
        this.theme = theme;
        if (theme == null) return;

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(theme.isLight ? 0xF4FFFFFF : 0xEC141C2C);
        cardBg.setStroke(Math.max(1, dp(0.9f)),
                theme.isLight ? 0xAAFFFFFF : AuroraTheme.withAlpha(theme.accent, 0x58));
        cardBg.setCornerRadius(dp(22));
        previewCard.setBackground(cardBg);

        Typeface b = boldTf != null ? boldTf : Typeface.create(tf, Typeface.BOLD);
        previewTag.setTextColor(theme.accent);
        previewTag.setTypeface(b);
        previewName.setTextColor(theme.textPrimary);
        previewName.setTypeface(b);
    }

    void setCallback(Callback cb) {
        this.callback = cb;
    }

    void setUserEnabled(boolean enabled) {
        this.userEnabled = enabled;
        if (!enabled) cancelImmediately();
    }

    boolean isUserEnabled() {
        return userEnabled;
    }

    boolean isTracking() {
        return tracking;
    }

    void updateInsets(int topInset, int navBottom) {
        this.topInsetPx = Math.max(0, topInset);
        this.navBottomPx = Math.max(0, navBottom);
    }

    /** 开始桌面空白区横滑：fromLeft=true 从左侧滑出，fromLeft=false 从右侧滑出。 */
    void beginSwipe(boolean fromLeft, float anchorRawY, List<QuickItem> queue) {
        if (!userEnabled) return;
        this.tracking = true;
        this.fromLeftSide = fromLeft;
        this.activeQueue = queue != null ? queue : Collections.<QuickItem>emptyList();
        this.selectedIdx = -1;

        previewCard.animate().cancel();
        arrangeCardForSide(fromLeft);

        // 锚定在手指纵向附近（限制在状态栏与导航栏安全区内）
        int screenH = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        int estCardH = dp(64);
        int minTop = topInsetPx + dp(72);
        int maxTop = Math.max(minTop, screenH - navBottomPx - dp(96) - estCardH);
        int targetTop = Math.round(anchorRawY - estCardH * 0.5f);
        targetTop = Math.max(minTop, Math.min(maxTop, targetTop));

        LayoutParams lp = (LayoutParams) previewCard.getLayoutParams();
        lp.gravity = (fromLeft ? Gravity.START : Gravity.END) | Gravity.TOP;
        lp.leftMargin = fromLeft ? dp(12) : 0;
        lp.rightMargin = fromLeft ? 0 : dp(12);
        lp.topMargin = targetTop;
        previewCard.setLayoutParams(lp);

        // 初始贴边外侧，随手指拖动跟手滑入画面
        float offX = fromLeft ? -dp(92) : dp(92);
        previewCard.setTranslationX(offX);
        previewCard.setAlpha(0f);
        previewCard.setScaleX(0.92f);
        previewCard.setScaleY(0.92f);
        setVisibility(VISIBLE);
        bringToFront();

        if (!activeQueue.isEmpty()) {
            bindPreviewItem(activeQueue.get(0), 0, activeQueue.size());
        } else {
            previewIcon.setVisibility(GONE);
            previewTag.setText(fromLeft ? "左侧快启" : "右侧快启");
            previewName.setText("暂无最近退出应用");
            previewDots.removeAllViews();
        }
    }

    /** 实时跟随手指横向位移（120Hz 零布局重测，仅更新合成层属性）。 */
    void updateSwipe(float absDx) {
        if (!tracking) return;
        float progress = Math.max(0f, Math.min(1f, (absDx - dp(10)) / dp(64)));
        float overshoot = Math.max(0f, Math.min(dp(14), (absDx - dp(74)) * 0.12f));
        float tx = fromLeftSide
                ? (-dp(86) * (1f - progress) + overshoot)
                : (dp(86) * (1f - progress) - overshoot);
        previewCard.setTranslationX(tx);
        previewCard.setAlpha(Math.min(1f, progress * 1.25f));
        float sc = 0.92f + 0.08f * progress;
        previewCard.setScaleX(sc);
        previewCard.setScaleY(sc);

        if (activeQueue.isEmpty()) {
            selectedIdx = -1;
            return;
        }

        int nextIdx;
        if (absDx < dp(32)) {
            nextIdx = -1;
        } else {
            int step = (int) ((absDx - dp(32)) / dp(56));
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
                previewName.setText(fromLeftSide ? "继续左滑启动最近应用" : "继续右滑启动最近应用");
                previewDots.removeAllViews();
            }
        }
    }

    /** 结束横滑：commit=true 且越过阈值时，从对应边缘锚点启动目标应用。 */
    void finishSwipe(boolean commit) {
        if (!tracking) return;
        tracking = false;

        final QuickItem chosen = (commit && selectedIdx >= 0 && selectedIdx < activeQueue.size())
                ? activeQueue.get(selectedIdx) : null;
        final boolean launchLeft = fromLeftSide;
        selectedIdx = -1;

        if (chosen != null && callback != null) {
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            // 在浮层尚处于可见状态且坐标有效时传入 previewCard，保证系统动画从对应左/右边缘展开
            callback.onQuickLaunch(chosen, previewCard, launchLeft);
        }

        float exitX = launchLeft ? -dp(72) : dp(72);
        previewCard.animate().cancel();
        previewCard.animate()
                .alpha(0f)
                .translationX(exitX)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(145L)
                .setInterpolator(FLUID_EASE)
                .withLayer()
                .withEndAction(() -> {
                    if (!tracking) {
                        setVisibility(GONE);
                    }
                })
                .start();
    }

    void cancelImmediately() {
        tracking = false;
        selectedIdx = -1;
        previewCard.animate().cancel();
        setVisibility(GONE);
    }

    private void arrangeCardForSide(boolean left) {
        previewCard.removeAllViews();
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (left) {
            icLp.rightMargin = dp(11);
            textCol.setGravity(Gravity.START);
            previewTag.setGravity(Gravity.START);
            previewName.setGravity(Gravity.START);
            previewDots.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            previewCard.addView(previewIcon, icLp);
            previewCard.addView(textCol, colLp);
        } else {
            icLp.leftMargin = dp(11);
            textCol.setGravity(Gravity.END);
            previewTag.setGravity(Gravity.END);
            previewName.setGravity(Gravity.END);
            previewDots.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            previewCard.addView(textCol, colLp);
            previewCard.addView(previewIcon, icLp);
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
        if (TextUtils.isEmpty(badge)) badge = (idx == 0 ? "最后退出" : "最近 #" + (idx + 1));
        previewTag.setText(badge + " · 松手直达");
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
