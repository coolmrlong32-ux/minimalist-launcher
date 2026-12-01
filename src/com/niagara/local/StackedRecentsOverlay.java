package com.niagara.local;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ColorOS 17 风格折叠/堆叠式后台应用视图 (StackedRecentsOverlay v3.1.0)：
 * - 扑克牌/折扇透视层叠：最新应用居前展示，历史应用在左后方呈非线性露边缩进与微 3D 折页倾角；
 * - 120Hz 跟手触控物理：横滑流畅翻阅并结合 VelocityTracker 惯性吸附、焦点卡上滑关闭、下拉锁定防清理；
 * - 凝光液态玻璃卡片：图标主色采样柔光基底 + 实时未读通知摘要预览 + 快捷动作胶囊；
 * - 底部 ColorOS 17 浮岛导航栏：一键清理未锁定卡片、一键切系统原生多任务、返回桌面。
 */
final class StackedRecentsOverlay extends FrameLayout {

    interface Host {
        AuroraTheme getThemeObj();
        Typeface getTypeface();
        float getDp();
        float sp(float size);
        Drawable resolveIcon(MainActivity.AppEntry app);
        List<ShortcutInfo> resolveShortcuts(MainActivity.AppEntry app);
        void onLaunchApp(MainActivity.AppEntry app, View sourceView);
        void onLaunchShortcut(ShortcutInfo sc, MainActivity.AppEntry app);
        void onCardDismissed(RecentAppsTracker.TaskRecord record);
        boolean onToggleLock(RecentAppsTracker.TaskRecord record);
        int onClearUnlocked(List<RecentAppsTracker.TaskRecord> active);
        void onOpenSystemRecents();
        void onOpenUsageAccessSettings();
        void onOverlayVisibilityChanged(boolean visible);
    }

    static final class CardEntry {
        final RecentAppsTracker.TaskRecord record;
        final MainActivity.AppEntry app;
        boolean locked;

        CardEntry(RecentAppsTracker.TaskRecord record, MainActivity.AppEntry app) {
            this.record = record;
            this.app = app;
            this.locked = record.locked;
        }
    }

    private static final class CardHolder {
        final CardEntry entry;
        final LinearLayout root;
        final FrameLayout body;
        final VectorGlyphView lockGlyph;
        final TextView timeView;
        final TextView lockBadge;

        CardHolder(CardEntry entry, LinearLayout root, FrameLayout body,
                   VectorGlyphView lockGlyph, TextView timeView, TextView lockBadge) {
            this.entry = entry;
            this.root = root;
            this.body = body;
            this.lockGlyph = lockGlyph;
            this.timeView = timeView;
            this.lockBadge = lockBadge;
        }
    }

    private static final int AXIS_NONE = 0;
    private static final int AXIS_HORIZONTAL = 1;
    private static final int AXIS_VERTICAL = 2;

    private final Host host;
    private final float dp;
    private final int touchSlop;

    private final View scrimView;
    private final LinearLayout topHeaderBox;
    private final TextView titleCounterTv;
    private final TextView hintSubTv;
    private final LinearLayout usageBannerPill;
    private final DeckContainer deckContainer;
    private final LinearLayout emptyBox;
    private final LinearLayout floatingIsland;

    private final List<CardHolder> cards = new ArrayList<>();
    private final Map<String, Integer> tintCache = new HashMap<>();

    private boolean showing = false;
    private boolean usageBannerDismissed = false;
    private int topInsetPx = 0;
    private int navBottomPx = 0;

    private float scrollPos = 0f;
    private int lastHapticFocus = 0;
    private ValueAnimator scrollAnimator;

    private float downX, downY;
    private float startScrollPos;
    private int dragAxis = AXIS_NONE;
    private int verticalTargetIdx = -1;
    private boolean lockThresholdTicked = false;
    private VelocityTracker velocityTracker;

    StackedRecentsOverlay(Context ctx, Host host) {
        super(ctx);
        this.host = host;
        this.dp = host.getDp();
        this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();

        setVisibility(GONE);
        setClickable(true);
        setFocusable(true);
        setClipChildren(false);
        setClipToPadding(false);

        scrimView = new View(ctx);
        addView(scrimView, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部状态与可选使用情况引导
        topHeaderBox = new LinearLayout(ctx);
        topHeaderBox.setOrientation(LinearLayout.VERTICAL);
        topHeaderBox.setGravity(Gravity.CENTER_HORIZONTAL);
        topHeaderBox.setPadding(dp(20), dp(14), dp(20), dp(8));

        titleCounterTv = makeText(ctx, 16f, true, "后台应用");
        titleCounterTv.setGravity(Gravity.CENTER);
        topHeaderBox.addView(titleCounterTv);

        hintSubTv = makeText(ctx, 11.5f, false, "左右翻阅 · 上滑关闭 · 下拉锁定");
        hintSubTv.setGravity(Gravity.CENTER);
        hintSubTv.setPadding(0, dp(3), 0, 0);
        topHeaderBox.addView(hintSubTv);

        usageBannerPill = new LinearLayout(ctx);
        usageBannerPill.setOrientation(LinearLayout.HORIZONTAL);
        usageBannerPill.setGravity(Gravity.CENTER_VERTICAL);
        usageBannerPill.setPadding(dp(14), dp(7), dp(12), dp(7));
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ubLp.topMargin = dp(10);
        topHeaderBox.addView(usageBannerPill, ubLp);

        addView(topHeaderBox, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // 中央折叠堆叠卡片画布
        deckContainer = new DeckContainer(ctx);
        deckContainer.setClipChildren(false);
        deckContainer.setClipToPadding(false);
        addView(deckContainer, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 空状态面板
        emptyBox = new LinearLayout(ctx);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setVisibility(GONE);
        addView(emptyBox, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // 底部 ColorOS 17 浮岛控制胶囊
        floatingIsland = new LinearLayout(ctx);
        floatingIsland.setOrientation(LinearLayout.HORIZONTAL);
        floatingIsland.setGravity(Gravity.CENTER_VERTICAL);
        floatingIsland.setPadding(dp(10), dp(8), dp(10), dp(8));
        floatingIsland.setElevation(10f * dp);
        LayoutParams fiLp = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        fiLp.bottomMargin = dp(24);
        addView(floatingIsland, fiLp);

        rebuildStaticChrome();
    }

    boolean isShowing() {
        return showing;
    }

    void updateInsets(int topInsetPx, int navBottomPx) {
        this.topInsetPx = Math.max(0, topInsetPx);
        this.navBottomPx = Math.max(0, navBottomPx);
        topHeaderBox.setPadding(dp(20), this.topInsetPx + dp(14), dp(20), dp(8));
        LayoutParams fiLp = (LayoutParams) floatingIsland.getLayoutParams();
        fiLp.bottomMargin = this.navBottomPx + dp(20);
        floatingIsland.setLayoutParams(fiLp);
    }

    void applyTheme() {
        rebuildStaticChrome();
        if (showing) {
            layoutCardsForScrollPos();
        }
    }

    void clearTintCache() {
        tintCache.clear();
    }

    void show(List<CardEntry> entries) {
        AuroraTheme theme = host.getThemeObj();
        if (theme == null) return;

        cancelScrollAnimator();
        rebuildStaticChrome();
        rebuildCards(entries);
        updateUsageBanner();
        updateHeaderCounter();

        scrollPos = 0f;
        lastHapticFocus = 0;

        showing = true;
        setVisibility(VISIBLE);
        bringToFront();
        host.onOverlayVisibilityChanged(true);

        // ColorOS 17 流体渐进展开动效
        setAlpha(0f);
        deckContainer.setScaleX(0.92f);
        deckContainer.setScaleY(0.92f);
        deckContainer.setTranslationY(dp(24));
        floatingIsland.setAlpha(0f);
        floatingIsland.setTranslationY(dp(26));

        post(() -> {
            layoutCardsForScrollPos();
            animate().alpha(1f).setDuration(190).setInterpolator(new DecelerateInterpolator(2f)).start();
            deckContainer.animate()
                    .scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(260)
                    .setInterpolator(new DecelerateInterpolator(2.4f))
                    .start();
            floatingIsland.animate()
                    .alpha(1f).translationY(0f)
                    .setStartDelay(45)
                    .setDuration(240)
                    .setInterpolator(new DecelerateInterpolator(2.2f))
                    .start();
        });
    }

    void dismiss(boolean animated) {
        if (!showing) return;
        showing = false;
        cancelScrollAnimator();
        releaseVelocityTracker();
        host.onOverlayVisibilityChanged(false);

        if (!animated) {
            setVisibility(GONE);
            deckContainer.removeAllViews();
            cards.clear();
            return;
        }
        animate().alpha(0f).setDuration(170).setInterpolator(new DecelerateInterpolator(2f))
                .withEndAction(() -> {
                    if (!showing) {
                        setVisibility(GONE);
                        deckContainer.removeAllViews();
                        cards.clear();
                    }
                }).start();
        deckContainer.animate().scaleX(0.93f).scaleY(0.93f).translationY(dp(18)).setDuration(170).start();
    }

    private void rebuildStaticChrome() {
        AuroraTheme theme = host.getThemeObj();
        if (theme == null) return;

        scrimView.setBackgroundColor(theme.isLight ? 0xD2E5EDF7 : 0xD8080C15);
        titleCounterTv.setTextColor(theme.textPrimary);
        hintSubTv.setTextColor(theme.textSecondary);

        // 浮岛样式
        GradientDrawable islandBg = new GradientDrawable();
        islandBg.setColor(theme.isLight ? 0xF0FFFFFF : 0xE6151C2C);
        islandBg.setStroke(Math.max(1, dp(0.9f)), theme.isLight ? 0x80FFFFFF : 0x36FFFFFF);
        islandBg.setCornerRadius(dp(28));
        floatingIsland.setBackground(islandBg);

        floatingIsland.removeAllViews();
        floatingIsland.addView(makeIslandButton(VectorGlyphView.IC_LAYERS, "系统后台", false, () -> {
            dismiss(false);
            host.onOpenSystemRecents();
        }));
        floatingIsland.addView(makeIslandDivider(theme));
        floatingIsland.addView(makeIslandButton(VectorGlyphView.IC_TRASH, "一键清理", true, this::performClearAllUnlocked));
        floatingIsland.addView(makeIslandDivider(theme));
        floatingIsland.addView(makeIslandButton(VectorGlyphView.IC_CLOSE, "返回", false, () -> dismiss(true)));

        // 空状态重构
        emptyBox.removeAllViews();
        VectorGlyphView emptyGlyph = new VectorGlyphView(getContext(), VectorGlyphView.IC_LAYERS, theme.textSecondary, dp);
        emptyGlyph.setAlpha(0.55f);
        LinearLayout.LayoutParams egLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        egLp.bottomMargin = dp(12);
        emptyBox.addView(emptyGlyph, egLp);

        TextView emptyTitle = makeText(getContext(), 16f, true, "暂无最近后台卡片");
        emptyTitle.setTextColor(theme.textPrimary);
        emptyBox.addView(emptyTitle);

        TextView emptySub = makeText(getContext(), 12.2f, false, "打开任意应用后将按 ColorOS 17 折扇样式呈现");
        emptySub.setTextColor(theme.textSecondary);
        emptySub.setPadding(0, dp(4), 0, dp(16));
        emptyBox.addView(emptySub);

        TextView sysBtn = makeText(getContext(), 13f, true, "打开系统原生多任务");
        sysBtn.setTextColor(0xFFFFFFFF);
        sysBtn.setPadding(dp(20), dp(10), dp(20), dp(10));
        sysBtn.setBackground(theme.solidAccentButton(dp, 20));
        sysBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            dismiss(false);
            host.onOpenSystemRecents();
        });
        emptyBox.addView(sysBtn);
    }

    private void updateUsageBanner() {
        AuroraTheme theme = host.getThemeObj();
        if (theme == null) return;
        boolean granted = RecentAppsTracker.hasUsageAccessPermission(getContext());
        if (granted || usageBannerDismissed) {
            usageBannerPill.setVisibility(GONE);
            return;
        }
        usageBannerPill.setVisibility(VISIBLE);
        usageBannerPill.removeAllViews();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.isLight ? 0xCCFFFFFF : 0x33FFFFFF);
        bg.setStroke(Math.max(1, dp(0.8f)), AuroraTheme.withAlpha(theme.accent, 0x66));
        bg.setCornerRadius(dp(18));
        usageBannerPill.setBackground(bg);

        TextView tv = makeText(getContext(), 11.6f, true, "授权使用情况，精准同步跨应用最后关闭记录 ›");
        tv.setTextColor(theme.accent);
        usageBannerPill.addView(tv);
        usageBannerPill.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            dismiss(false);
            host.onOpenUsageAccessSettings();
        });
    }

    private void updateHeaderCounter() {
        int count = cards.size();
        if (count == 0) {
            titleCounterTv.setText("后台应用");
            hintSubTv.setText("点击底部可切换系统原生多任务");
            emptyBox.setVisibility(VISIBLE);
        } else {
            int locked = 0;
            for (CardHolder h : cards) if (h.entry.locked) locked++;
            String suffix = locked > 0 ? (" · 已锁定 " + locked) : "";
            titleCounterTv.setText("后台应用 · " + count + suffix);
            hintSubTv.setText("右滑展开折叠卡片 · 上滑关闭 · 下拉锁定");
            emptyBox.setVisibility(GONE);
        }
    }

    private void rebuildCards(List<CardEntry> entries) {
        deckContainer.removeAllViews();
        cards.clear();
        if (entries == null || entries.isEmpty()) return;

        int screenW = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int screenH = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        int cardW = Math.round(screenW * 0.68f);
        int cardBodyH = Math.round(screenH * 0.52f);
        int headerH = dp(34);
        int totalH = cardBodyH + headerH;
        long nowMs = System.currentTimeMillis();

        // 倒序添加到容器，使 index 0（最新应用）在默认绘制序位于最上层
        for (int i = 0; i < entries.size(); i++) {
            CardHolder h = buildCardView(entries.get(i), cardW, cardBodyH, headerH, nowMs);
            cards.add(h);
        }
        for (int i = cards.size() - 1; i >= 0; i--) {
            LayoutParams lp = new LayoutParams(cardW, totalH, Gravity.CENTER);
            lp.topMargin = dp(10);
            deckContainer.addView(cards.get(i).root, lp);
        }
    }

    private CardHolder buildCardView(final CardEntry entry, int cardW, int cardBodyH, int headerH, long nowMs) {
        Context ctx = getContext();
        AuroraTheme theme = host.getThemeObj();
        Drawable appIcon = host.resolveIcon(entry.app);
        int appTint = resolveDominantTint(entry.app.idKey, appIcon, theme.accent);

        LinearLayout cardRoot = new LinearLayout(ctx);
        cardRoot.setOrientation(LinearLayout.VERTICAL);
        cardRoot.setClipChildren(false);
        cardRoot.setClipToPadding(false);
        cardRoot.setCameraDistance(12000f * dp);

        // 1. 卡片顶部悬浮标题栏（ColorOS 17 规范：图标 + 名称 + 时间 + 锁状态）
        LinearLayout headRow = new LinearLayout(ctx);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        headRow.setPadding(dp(4), 0, dp(4), dp(6));

        ImageView miniIcon = new ImageView(ctx);
        miniIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (appIcon != null) miniIcon.setImageDrawable(appIcon);
        LinearLayout.LayoutParams miLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        miLp.rightMargin = dp(8);
        headRow.addView(miniIcon, miLp);

        TextView nameTv = makeText(ctx, 13.8f, true, entry.app.label);
        nameTv.setTextColor(theme.textPrimary);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        headRow.addView(nameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView timeTv = makeText(ctx, 11.2f, false,
                RecentAppsTracker.formatRelativeAgo(entry.record.lastActiveMs, nowMs));
        timeTv.setTextColor(theme.textSecondary);
        timeTv.setPadding(dp(6), 0, dp(6), 0);
        headRow.addView(timeTv);

        VectorGlyphView lockGlyph = new VectorGlyphView(ctx, VectorGlyphView.IC_LOCK, theme.accent, dp);
        lockGlyph.setVisibility(entry.locked ? VISIBLE : GONE);
        headRow.addView(lockGlyph, new LinearLayout.LayoutParams(dp(15), dp(15)));

        cardRoot.addView(headRow, new LinearLayout.LayoutParams(cardW, headerH));

        // 2. 凝光液态玻璃卡片主体
        FrameLayout body = new FrameLayout(ctx);
        body.setElevation(10f * dp);

        int topBg = theme.isLight
                ? AuroraTheme.withAlpha(AuroraTheme.blendColors(0xFFFFFFFF, appTint, 0.16f), 0xF4)
                : AuroraTheme.withAlpha(AuroraTheme.blendColors(0xFF151C2C, appTint, 0.24f), 0xF0);
        int botBg = theme.isLight
                ? AuroraTheme.withAlpha(AuroraTheme.blendColors(0xFFF4F7FB, appTint, 0.08f), 0xF4)
                : AuroraTheme.withAlpha(AuroraTheme.blendColors(0xFF0E1422, appTint, 0.10f), 0xF2);
        GradientDrawable bodyBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{topBg, botBg});
        bodyBg.setCornerRadius(dp(26));
        bodyBg.setStroke(Math.max(1, dp(1.0f)),
                theme.isLight ? 0xB8FFFFFF : AuroraTheme.withAlpha(AuroraTheme.blendColors(appTint, 0xFFFFFFFF, 0.45f), 0x48));
        body.setBackground(bodyBg);

        LinearLayout inner = new LinearLayout(ctx);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER_HORIZONTAL);
        inner.setPadding(dp(18), dp(22), dp(18), dp(18));

        // 状态角标行（刚离开 / 已锁定保护）
        LinearLayout tagRow = new LinearLayout(ctx);
        tagRow.setOrientation(LinearLayout.HORIZONTAL);
        tagRow.setGravity(Gravity.CENTER);
        TextView stateBadge = makeText(ctx, 11f, true, entry.record.badgeLabel);
        stateBadge.setTextColor(appTint);
        stateBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(AuroraTheme.withAlpha(appTint, theme.isLight ? 0x1E : 0x2E));
        sbBg.setCornerRadius(dp(12));
        stateBadge.setBackground(sbBg);
        tagRow.addView(stateBadge);

        TextView lockBadge = makeText(ctx, 11f, true, "已锁定保护");
        lockBadge.setTextColor(theme.isLight ? 0xFF059669 : 0xFF34D399);
        lockBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable lbBg = new GradientDrawable();
        lbBg.setColor(theme.isLight ? 0x1A10B981 : 0x2A34D399);
        lbBg.setCornerRadius(dp(12));
        lockBadge.setBackground(lbBg);
        lockBadge.setVisibility(entry.locked ? VISIBLE : GONE);
        LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbLp.leftMargin = dp(6);
        tagRow.addView(lockBadge, lbLp);
        inner.addView(tagRow);

        // 弹性上方留白
        inner.addView(new View(ctx), new LinearLayout.LayoutParams(1, 0, 1f));

        // 中心凝光光环 + 64dp 应用图标
        FrameLayout auraWrap = new FrameLayout(ctx);
        GradientDrawable auraBg = new GradientDrawable();
        auraBg.setShape(GradientDrawable.OVAL);
        auraBg.setColor(AuroraTheme.withAlpha(appTint, theme.isLight ? 0x1C : 0x28));
        auraBg.setStroke(Math.max(1, dp(1f)), AuroraTheme.withAlpha(appTint, 0x44));
        auraWrap.setBackground(auraBg);

        ImageView heroIcon = new ImageView(ctx);
        heroIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (appIcon != null) heroIcon.setImageDrawable(appIcon);
        auraWrap.addView(heroIcon, new LayoutParams(dp(64), dp(64), Gravity.CENTER));
        inner.addView(auraWrap, new LinearLayout.LayoutParams(dp(96), dp(96)));

        TextView bigName = makeText(ctx, 16.5f, true, entry.app.label);
        bigName.setTextColor(theme.textPrimary);
        bigName.setSingleLine(true);
        bigName.setEllipsize(TextUtils.TruncateAt.END);
        bigName.setPadding(0, dp(12), 0, 0);
        inner.addView(bigName);

        // 实时未读通知预览卡片（直接复用 NotificationHubService，零额外唤醒）
        String pkg = entry.app.component != null ? entry.app.component.getPackageName() : "";
        NotificationHubService.NotifItem notif = pkg.isEmpty() ? null : NotificationHubService.latestByPkg.get(pkg);
        if (notif != null && (!TextUtils.isEmpty(notif.title) || !TextUtils.isEmpty(notif.text))) {
            LinearLayout notifBox = new LinearLayout(ctx);
            notifBox.setOrientation(LinearLayout.VERTICAL);
            notifBox.setPadding(dp(12), dp(9), dp(12), dp(9));
            GradientDrawable nbBg = new GradientDrawable();
            nbBg.setColor(theme.isLight ? 0x80FFFFFF : 0x24FFFFFF);
            nbBg.setStroke(Math.max(1, dp(0.75f)), theme.isLight ? 0x66FFFFFF : 0x2EFFFFFF);
            nbBg.setCornerRadius(dp(14));
            notifBox.setBackground(nbBg);

            String nTitle = TextUtils.isEmpty(notif.title) ? "未读消息" : notif.title;
            TextView nt = makeText(ctx, 12f, true, nTitle);
            nt.setTextColor(theme.textPrimary);
            nt.setSingleLine(true);
            nt.setEllipsize(TextUtils.TruncateAt.END);
            notifBox.addView(nt);

            if (!TextUtils.isEmpty(notif.text)) {
                TextView nx = makeText(ctx, 11.4f, false, notif.text);
                nx.setTextColor(theme.textSecondary);
                nx.setMaxLines(2);
                nx.setEllipsize(TextUtils.TruncateAt.END);
                nx.setPadding(0, dp(2), 0, 0);
                notifBox.addView(nx);
            }
            LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nbLp.topMargin = dp(14);
            inner.addView(notifBox, nbLp);
        }

        // 弹性下方留白
        inner.addView(new View(ctx), new LinearLayout.LayoutParams(1, 0, 1f));

        // 快捷动作胶囊（最多 2 个，如扫一扫 / 付款码）
        List<ShortcutInfo> shortcuts = host.resolveShortcuts(entry.app);
        if (shortcuts != null && !shortcuts.isEmpty()) {
            LinearLayout scRow = new LinearLayout(ctx);
            scRow.setOrientation(LinearLayout.HORIZONTAL);
            scRow.setGravity(Gravity.CENTER);
            int added = 0;
            for (final ShortcutInfo sc : shortcuts) {
                if (sc == null || !sc.isEnabled()) continue;
                CharSequence lbl = sc.getShortLabel();
                if (TextUtils.isEmpty(lbl)) lbl = sc.getLongLabel();
                if (TextUtils.isEmpty(lbl)) continue;

                TextView pill = makeText(ctx, 11.5f, true, lbl.toString().trim());
                pill.setTextColor(theme.textPrimary);
                pill.setSingleLine(true);
                pill.setEllipsize(TextUtils.TruncateAt.END);
                pill.setPadding(dp(12), dp(7), dp(12), dp(7));
                GradientDrawable pBg = new GradientDrawable();
                pBg.setColor(theme.isLight ? 0x99FFFFFF : 0x26FFFFFF);
                pBg.setStroke(Math.max(1, dp(0.75f)), theme.isLight ? 0x66FFFFFF : 0x30FFFFFF);
                pBg.setCornerRadius(dp(16));
                pill.setBackground(pBg);
                pill.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    dismiss(false);
                    host.onLaunchShortcut(sc, entry.app);
                });
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (added > 0) plp.leftMargin = dp(8);
                pill.setGravity(Gravity.CENTER);
                scRow.addView(pill, plp);
                if (++added >= 2) break;
            }
            if (added > 0) {
                inner.addView(scRow, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        } else {
            TextView openHint = makeText(ctx, 11.8f, false, "轻点卡片继续使用");
            openHint.setTextColor(theme.textSecondary);
            openHint.setAlpha(0.75f);
            inner.addView(openHint);
        }

        body.addView(inner, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cardRoot.addView(body, new LinearLayout.LayoutParams(cardW, cardBodyH));

        return new CardHolder(entry, cardRoot, body, lockGlyph, timeTv, lockBadge);
    }

    /**
     * 核心折叠堆叠透视方程（ColorOS 17 折扇/扑克堆叠手感）：
     * - d == 0：当前焦点卡居中偏右，100% 尺寸与透明度；
     * - d > 0：后方折叠卡向左非线性收拢、逐层缩小并微幅 3D 旋转；
     * - d < 0：已被向右滑出的前排卡片平滑退场。
     */
    private void layoutCardsForScrollPos() {
        int n = cards.size();
        if (n == 0) return;

        int screenW = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        float cardW = screenW * 0.68f;
        float rightBias = screenW * 0.045f;

        for (int i = 0; i < n; i++) {
            CardHolder h = cards.get(i);
            View v = h.root;
            float d = i - scrollPos;

            if (d > 4.2f || d < -1.35f) {
                v.setVisibility(INVISIBLE);
                continue;
            }
            v.setVisibility(VISIBLE);

            float tx;
            float scale;
            float alpha;
            float rotY;

            if (d >= 0f) {
                // 非线性递减折叠间距：越往后露边越紧凑，形成立体扑克层叠
                float clamped = Math.min(d, 4.0f);
                tx = rightBias - cardW * (0.21f * clamped - 0.019f * clamped * clamped);
                scale = Math.max(0.74f, 1.0f - 0.068f * clamped);
                alpha = clamped <= 2.2f ? 1.0f : Math.max(0f, 1.0f - (clamped - 2.2f) * 0.52f);
                rotY = Math.min(7.5f, clamped * 2.1f);
            } else {
                // 向右侧退场卡片：平滑拉出视野
                tx = rightBias - d * cardW * 0.94f;
                scale = 1.0f + Math.min(0.035f, -d * 0.025f);
                alpha = Math.max(0f, 1.0f + d * 1.15f);
                rotY = Math.max(-4f, d * 2.5f);
            }

            v.setTranslationX(tx);
            if (dragAxis != AXIS_VERTICAL || i != verticalTargetIdx) {
                v.setTranslationY(0f);
            }
            v.setScaleX(scale);
            v.setScaleY(scale);
            v.setAlpha(alpha);
            v.setRotationY(rotY);
            v.setTranslationZ((n - i) * 2.0f * dp);
        }
    }

    private void animateScrollTo(float targetPos, long durationMs) {
        cancelScrollAnimator();
        final float clamped = cards.isEmpty() ? 0f : Math.max(0f, Math.min(cards.size() - 1, targetPos));
        scrollAnimator = ValueAnimator.ofFloat(scrollPos, clamped);
        scrollAnimator.setDuration(Math.max(120L, durationMs));
        scrollAnimator.setInterpolator(new DecelerateInterpolator(2.3f));
        scrollAnimator.addUpdateListener(anim -> {
            scrollPos = (Float) anim.getAnimatedValue();
            layoutCardsForScrollPos();
        });
        scrollAnimator.start();
    }

    private void cancelScrollAnimator() {
        if (scrollAnimator != null) {
            scrollAnimator.cancel();
            scrollAnimator = null;
        }
    }

    private void dismissCardAt(final int idx) {
        if (idx < 0 || idx >= cards.size()) return;
        final CardHolder target = cards.get(idx);
        final View v = target.root;
        v.animate()
                .translationY(-dp(360))
                .alpha(0f)
                .scaleX(0.84f)
                .scaleY(0.84f)
                .setDuration(190)
                .setInterpolator(new DecelerateInterpolator(1.8f))
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        v.animate().setListener(null);
                        if (idx >= 0 && idx < cards.size() && cards.get(idx) == target) {
                            cards.remove(idx);
                            deckContainer.removeView(v);
                            host.onCardDismissed(target.entry.record);
                            updateHeaderCounter();
                            if (cards.isEmpty()) {
                                scrollPos = 0f;
                            } else {
                                float nextTarget = Math.min(scrollPos, cards.size() - 1);
                                animateScrollTo(nextTarget, 220L);
                            }
                        }
                    }
                })
                .start();
    }

    private void performClearAllUnlocked() {
        if (cards.isEmpty()) {
            dismiss(true);
            return;
        }
        List<RecentAppsTracker.TaskRecord> activeRecords = new ArrayList<>(cards.size());
        final List<CardHolder> toRemove = new ArrayList<>();
        for (CardHolder h : cards) {
            activeRecords.add(h.entry.record);
            if (!h.entry.locked) toRemove.add(h);
        }
        if (toRemove.isEmpty()) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            Toast.makeText(getContext(), "当前卡片均已锁定保护，下拉卡片可解锁", Toast.LENGTH_SHORT).show();
            return;
        }

        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        final int clearedCount = host.onClearUnlocked(activeRecords);

        // ColorOS 17 渐进上飞清场动效
        for (int i = 0; i < toRemove.size(); i++) {
            final View rv = toRemove.get(i).root;
            rv.animate()
                    .translationY(-dp(380))
                    .alpha(0f)
                    .scaleX(0.82f)
                    .scaleY(0.82f)
                    .setStartDelay(i * 30L)
                    .setDuration(190)
                    .setInterpolator(new DecelerateInterpolator(2f))
                    .start();
        }
        long finishDelay = Math.min(280L, toRemove.size() * 30L + 190L);
        postDelayed(() -> {
            for (CardHolder h : toRemove) {
                cards.remove(h);
                deckContainer.removeView(h.root);
            }
            updateHeaderCounter();
            if (clearedCount > 0) {
                Toast.makeText(getContext(), "已清理 " + clearedCount + " 张卡片，底部滑动可快速重启最后关闭应用", Toast.LENGTH_SHORT).show();
            }
            if (cards.isEmpty()) {
                dismiss(true);
            } else {
                animateScrollTo(0f, 220L);
            }
        }, finishDelay);
    }

    private View makeIslandButton(int glyph, String label, boolean accentTint, final Runnable action) {
        Context ctx = getContext();
        AuroraTheme theme = host.getThemeObj();
        LinearLayout btn = new LinearLayout(ctx);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setPadding(dp(12), dp(8), dp(12), dp(8));

        int color = accentTint ? theme.accent : theme.textPrimary;
        VectorGlyphView iv = new VectorGlyphView(ctx, glyph, color, dp);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(16), dp(16));
        ilp.rightMargin = dp(6);
        btn.addView(iv, ilp);

        TextView tv = makeText(ctx, 12.6f, accentTint, label);
        tv.setTextColor(color);
        btn.addView(tv);

        btn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            action.run();
        });
        return btn;
    }

    private View makeIslandDivider(AuroraTheme theme) {
        View d = new View(getContext());
        d.setBackgroundColor(theme.isLight ? 0x1A141824 : 0x26FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, dp(0.8f)), dp(16));
        lp.leftMargin = dp(2);
        lp.rightMargin = dp(2);
        d.setLayoutParams(lp);
        return d;
    }

    private TextView makeText(Context ctx, float spSize, boolean bold, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, host.sp(spSize));
        Typeface tf = host.getTypeface();
        tv.setTypeface(bold ? Typeface.create(tf, Typeface.BOLD) : tf);
        return tv;
    }

    private int resolveDominantTint(String key, Drawable drawable, int fallback) {
        if (key != null && tintCache.containsKey(key)) {
            Integer cached = tintCache.get(key);
            if (cached != null) return cached;
        }
        int color = fallback;
        if (drawable != null) {
            Bitmap bmp = null;
            try {
                bmp = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                drawable.setBounds(0, 0, 12, 12);
                drawable.draw(c);
                long rSum = 0, gSum = 0, bSum = 0;
                int weight = 0;
                for (int y = 2; y < 10; y++) {
                    for (int x = 2; x < 10; x++) {
                        int px = bmp.getPixel(x, y);
                        int a = (px >>> 24) & 0xFF;
                        if (a < 140) continue;
                        int r = (px >> 16) & 0xFF;
                        int g = (px >> 8) & 0xFF;
                        int b = px & 0xFF;
                        int max = Math.max(r, Math.max(g, b));
                        int min = Math.min(r, Math.min(g, b));
                        int sat = max - min;
                        int w = sat > 28 ? 3 : 1;
                        rSum += (long) r * w;
                        gSum += (long) g * w;
                        bSum += (long) b * w;
                        weight += w;
                    }
                }
                if (weight > 0) {
                    color = Color.rgb((int) (rSum / weight), (int) (gSum / weight), (int) (bSum / weight));
                }
            } catch (Throwable ignored) {
            } finally {
                if (bmp != null && !bmp.isRecycled()) bmp.recycle();
            }
        }
        if (key != null) {
            if (tintCache.size() > 32) tintCache.clear();
            tintCache.put(key, color);
        }
        return color;
    }

    private void releaseVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private int hitTestCardIndex(float rawX, float rawY) {
        int[] loc = new int[2];
        // 按视觉从前到后命中（focusIndex 最优先）
        int focus = cards.isEmpty() ? -1 : Math.max(0, Math.min(cards.size() - 1, Math.round(scrollPos)));
        if (focus >= 0) {
            View fv = cards.get(focus).root;
            if (fv.getVisibility() == VISIBLE && pointInsideView(fv, rawX, rawY, loc)) {
                return focus;
            }
        }
        for (int i = 0; i < cards.size(); i++) {
            if (i == focus) continue;
            View v = cards.get(i).root;
            if (v.getVisibility() == VISIBLE && v.getAlpha() > 0.15f && pointInsideView(v, rawX, rawY, loc)) {
                return i;
            }
        }
        return -1;
    }

    private boolean pointInsideView(View v, float rawX, float rawY, int[] loc) {
        v.getLocationOnScreen(loc);
        float w = v.getWidth() * v.getScaleX();
        float h = v.getHeight() * v.getScaleY();
        return rawX >= loc[0] && rawX <= loc[0] + w && rawY >= loc[1] && rawY <= loc[1] + h;
    }

    private int dp(float v) {
        return Math.round(v * dp);
    }

    /**
     * 折叠堆叠专属手势容器：精确轴向锁定（横滑翻牌 / 纵滑关闭或锁定 / 轻点启动或切焦）。
     */
    private final class DeckContainer extends FrameLayout {

        DeckContainer(Context ctx) {
            super(ctx);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (!showing) return false;
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                cancelScrollAnimator();
                downX = ev.getRawX();
                downY = ev.getRawY();
                startScrollPos = scrollPos;
                dragAxis = AXIS_NONE;
                verticalTargetIdx = cards.isEmpty() ? -1
                        : Math.max(0, Math.min(cards.size() - 1, Math.round(scrollPos)));
                lockThresholdTicked = false;
                releaseVelocityTracker();
                velocityTracker = VelocityTracker.obtain();
                velocityTracker.addMovement(ev);
                return false;
            }
            if (act == MotionEvent.ACTION_MOVE) {
                float dx = ev.getRawX() - downX;
                float dy = ev.getRawY() - downY;
                if (Math.hypot(dx, dy) > touchSlop) {
                    if (Math.abs(dx) >= Math.abs(dy) * 0.9f) {
                        dragAxis = AXIS_HORIZONTAL;
                    } else {
                        dragAxis = AXIS_VERTICAL;
                    }
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!showing) return false;
            if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
            velocityTracker.addMovement(ev);

            int act = ev.getActionMasked();
            float dx = ev.getRawX() - downX;
            float dy = ev.getRawY() - downY;

            if (act == MotionEvent.ACTION_DOWN) {
                return true;
            }
            if (act == MotionEvent.ACTION_MOVE) {
                if (dragAxis == AXIS_NONE && Math.hypot(dx, dy) > touchSlop) {
                    dragAxis = (Math.abs(dx) >= Math.abs(dy) * 0.9f) ? AXIS_HORIZONTAL : AXIS_VERTICAL;
                }
                if (dragAxis == AXIS_HORIZONTAL && !cards.isEmpty()) {
                    int screenW = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
                    float stepPx = Math.max(dp(110), screenW * 0.34f);
                    // 右滑展开左侧折叠卡片（scrollPos 递增），左滑收回（scrollPos 递减）
                    float rawPos = startScrollPos + dx / stepPx;
                    float maxPos = cards.size() - 1;
                    if (rawPos < 0f) {
                        rawPos = rawPos * 0.28f;
                    } else if (rawPos > maxPos) {
                        rawPos = maxPos + (rawPos - maxPos) * 0.28f;
                    }
                    scrollPos = rawPos;
                    int nearFocus = Math.max(0, Math.min(cards.size() - 1, Math.round(scrollPos)));
                    if (nearFocus != lastHapticFocus) {
                        lastHapticFocus = nearFocus;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    layoutCardsForScrollPos();
                } else if (dragAxis == AXIS_VERTICAL && verticalTargetIdx >= 0 && verticalTargetIdx < cards.size()) {
                    CardHolder h = cards.get(verticalTargetIdx);
                    if (dy < 0f) {
                        if (h.entry.locked) {
                            float dampY = Math.max(-dp(54), dy * 0.24f);
                            h.root.setTranslationY(dampY);
                        } else {
                            h.root.setTranslationY(dy);
                            float ratio = Math.min(1f, -dy / dp(220));
                            h.root.setScaleX(1f - 0.10f * ratio);
                            h.root.setScaleY(1f - 0.10f * ratio);
                            h.root.setAlpha(Math.max(0.28f, 1f - 0.65f * ratio));
                        }
                    } else {
                        float pull = Math.min(dp(74), dy * 0.45f);
                        h.root.setTranslationY(pull);
                        if (dy > dp(52) && !lockThresholdTicked) {
                            lockThresholdTicked = true;
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        }
                    }
                }
                return true;
            }

            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                velocityTracker.computeCurrentVelocity(1000);
                float vx = velocityTracker.getXVelocity();
                float vy = velocityTracker.getYVelocity();
                releaseVelocityTracker();

                if (dragAxis == AXIS_HORIZONTAL && !cards.isEmpty()) {
                    float flingDelta = Math.max(-2.6f, Math.min(2.6f, vx * 0.00024f));
                    int target = Math.max(0, Math.min(cards.size() - 1, Math.round(scrollPos + flingDelta)));
                    lastHapticFocus = target;
                    animateScrollTo(target, 250L);
                } else if (dragAxis == AXIS_VERTICAL && verticalTargetIdx >= 0 && verticalTargetIdx < cards.size()) {
                    final CardHolder h = cards.get(verticalTargetIdx);
                    if (dy < -dp(92) || (vy < -1100f * dp && dy < -dp(36))) {
                        if (h.entry.locked) {
                            h.root.animate().translationY(0f).setDuration(220)
                                    .setInterpolator(new OvershootInterpolator(1.6f)).start();
                            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            Toast.makeText(getContext(), "已锁定保护，下拉卡片可解锁", Toast.LENGTH_SHORT).show();
                        } else {
                            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                            dismissCardAt(verticalTargetIdx);
                        }
                    } else if (dy > dp(52)) {
                        boolean nowLocked = host.onToggleLock(h.entry.record);
                        h.entry.locked = nowLocked;
                        h.lockGlyph.setVisibility(nowLocked ? VISIBLE : GONE);
                        h.lockBadge.setVisibility(nowLocked ? VISIBLE : GONE);
                        updateHeaderCounter();
                        h.root.animate().translationY(0f).setDuration(220)
                                .setInterpolator(new OvershootInterpolator(1.4f)).start();
                        Toast.makeText(getContext(),
                                nowLocked ? ("已锁定 " + h.entry.app.label) : ("已取消锁定 " + h.entry.app.label),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        h.root.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                                .setDuration(200).setInterpolator(new DecelerateInterpolator(2f)).start();
                    }
                } else if (act == MotionEvent.ACTION_UP) {
                    // 轻点处理：点焦点卡直接启动、点折叠后卡拉至焦点、点空白关闭浮层
                    int hit = hitTestCardIndex(ev.getRawX(), ev.getRawY());
                    if (hit >= 0 && hit < cards.size()) {
                        int focus = Math.max(0, Math.min(cards.size() - 1, Math.round(scrollPos)));
                        if (hit == focus) {
                            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                            CardHolder chosen = cards.get(hit);
                            dismiss(false);
                            host.onLaunchApp(chosen.entry.app, chosen.body);
                        } else {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            lastHapticFocus = hit;
                            animateScrollTo(hit, 240L);
                        }
                    } else {
                        dismiss(true);
                    }
                }
                dragAxis = AXIS_NONE;
                verticalTargetIdx = -1;
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }
}
