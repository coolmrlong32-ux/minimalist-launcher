package com.niagara.local;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * 原生 Niagara 顶部微件堆叠容器 (NiagaraWidgetStackView v2.10.0)：
 * - 零第三方依赖，支持单坑位横向滑动切换最多 4 个系统桌面小组件；
 * - 水平拖拽拦截与 ListView 垂直滚动互不干扰；
 * - 附带底部极克制 4dp 胶囊指示器与 220ms Cubic-Bezier 阻尼回弹对齐。
 */
final class NiagaraWidgetStackView extends LinearLayout {

    interface PageChangeListener {
        void onPageChanged(int pageIndex);
    }

    private final float dp;
    private final AuroraTheme theme;
    private final StackPager pager;
    private final LinearLayout dotsRow;
    private final List<View> pages = new ArrayList<>();
    private final List<View> dotViews = new ArrayList<>();
    private int currentPage = 0;
    private PageChangeListener pageChangeListener;

    NiagaraWidgetStackView(Context ctx, AuroraTheme theme, float dp) {
        super(ctx);
        this.dp = dp;
        this.theme = theme;
        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);

        pager = new StackPager(ctx);
        pager.setClipChildren(true);
        addView(pager, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dotsRow = new LinearLayout(ctx);
        dotsRow.setOrientation(HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        dotsRow.setVisibility(View.GONE);
        LayoutParams dlp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dpx(6f);
        addView(dotsRow, dlp);
    }

    void setPageChangeListener(PageChangeListener l) {
        this.pageChangeListener = l;
    }

    void setPages(List<View> widgetViews, int initialPage) {
        pager.cancelAnim();
        pager.removeAllViews();
        pages.clear();
        dotsRow.removeAllViews();
        dotViews.clear();

        if (widgetViews == null || widgetViews.isEmpty()) {
            setVisibility(View.GONE);
            return;
        }
        setVisibility(View.VISIBLE);
        int maxH = 0;
        for (View v : widgetViews) {
            if (v == null) continue;
            pages.add(v);
            v.measure(MeasureSpec.makeMeasureSpec(
                    Math.max(1, getResources().getDisplayMetrics().widthPixels - dpx(56f)), MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            if (v.getMeasuredHeight() > maxH) maxH = v.getMeasuredHeight();
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
            pager.addView(v, lp);
        }
        if (pages.isEmpty()) {
            setVisibility(View.GONE);
            return;
        }
        currentPage = Math.max(0, Math.min(pages.size() - 1, initialPage));
        applyPagePositions(currentPage, 0f);

        if (pages.size() > 1) {
            dotsRow.setVisibility(View.VISIBLE);
            for (int i = 0; i < pages.size(); i++) {
                View dot = new View(getContext());
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dpx(2.5f));
                dot.setBackground(bg);
                LayoutParams lp = new LayoutParams(dpx(i == currentPage ? 14f : 5f), dpx(4.5f));
                if (i > 0) lp.leftMargin = dpx(5f);
                dotsRow.addView(dot, lp);
                dotViews.add(dot);
            }
            updateDots(currentPage);
        } else {
            dotsRow.setVisibility(View.GONE);
        }
    }

    private void updateDots(int active) {
        for (int i = 0; i < dotViews.size(); i++) {
            View dot = dotViews.get(i);
            boolean sel = (i == active);
            ViewGroup.LayoutParams lp = dot.getLayoutParams();
            int targetW = dpx(sel ? 14f : 5f);
            if (lp.width != targetW) {
                lp.width = targetW;
                dot.setLayoutParams(lp);
            }
            if (dot.getBackground() instanceof GradientDrawable) {
                int col = sel ? theme.accent : (theme.isLight ? 0x44141824 : 0x55FFFFFF);
                ((GradientDrawable) dot.getBackground()).setColor(col);
            }
        }
    }

    private void applyPagePositions(int anchorPage, float dragOffsetPx) {
        int w = pager.getWidth();
        if (w <= 0) w = Math.max(1, getResources().getDisplayMetrics().widthPixels - dpx(56f));
        for (int i = 0; i < pages.size(); i++) {
            View p = pages.get(i);
            float x = (i - anchorPage) * w + dragOffsetPx;
            p.setTranslationX(x);
            float distFrac = Math.min(1f, Math.abs(x) / (float) w);
            float sc = 1f - 0.045f * distFrac;
            p.setScaleX(sc);
            p.setScaleY(sc);
            p.setAlpha(1f - 0.30f * distFrac);
            p.setVisibility(distFrac >= 0.995f ? View.INVISIBLE : View.VISIBLE);
        }
    }

    private int dpx(float v) {
        return Math.round(v * dp);
    }

    private final class StackPager extends FrameLayout {
        private final int touchSlop;
        private float downX, downY;
        private float currentOffsetPx = 0f;
        private boolean dragging = false;
        private VelocityTracker vt;
        private ValueAnimator snapAnim;

        StackPager(Context ctx) {
            super(ctx);
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        }

        void cancelAnim() {
            if (snapAnim != null) {
                snapAnim.cancel();
                snapAnim = null;
            }
            currentOffsetPx = 0f;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && !pages.isEmpty()) {
                applyPagePositions(currentPage, currentOffsetPx);
            }
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (pages.size() <= 1) return false;
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                cancelAnim();
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(ev);
                return false;
            }
            if (act == MotionEvent.ACTION_MOVE) {
                if (vt != null) vt.addMovement(ev);
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                    dragging = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                if (vt != null) {
                    vt.recycle();
                    vt = null;
                }
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (pages.size() <= 1) return false;
            int act = ev.getActionMasked();
            if (vt == null) vt = VelocityTracker.obtain();
            vt.addMovement(ev);
            if (act == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                return true;
            }
            if (act == MotionEvent.ACTION_MOVE) {
                float dx = ev.getX() - downX;
                // 首尾边界阻尼橡皮筋
                if ((currentPage == 0 && dx > 0) || (currentPage == pages.size() - 1 && dx < 0)) {
                    dx *= 0.28f;
                }
                currentOffsetPx = dx;
                applyPagePositions(currentPage, currentOffsetPx);
                return true;
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                vt.computeCurrentVelocity(1000);
                float vx = vt.getXVelocity();
                vt.recycle();
                vt = null;

                int w = Math.max(1, getWidth());
                int target = currentPage;
                if (act == MotionEvent.ACTION_UP) {
                    if ((currentOffsetPx < -w * 0.26f || vx < -420f * dp) && currentPage < pages.size() - 1) {
                        target = currentPage + 1;
                    } else if ((currentOffsetPx > w * 0.26f || vx > 420f * dp) && currentPage > 0) {
                        target = currentPage - 1;
                    }
                }
                animateSnapTo(target);
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void animateSnapTo(final int targetPage) {
            int w = Math.max(1, getWidth());
            final int prevPage = currentPage;
            float startOffset = currentOffsetPx + (prevPage - targetPage) * w;
            currentPage = targetPage;
            updateDots(currentPage);
            if (prevPage != targetPage && pageChangeListener != null) {
                pageChangeListener.onPageChanged(targetPage);
            }
            if (snapAnim != null) snapAnim.cancel();
            snapAnim = ValueAnimator.ofFloat(startOffset, 0f);
            snapAnim.setDuration(220L);
            snapAnim.setInterpolator(new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f));
            snapAnim.addUpdateListener(va -> {
                currentOffsetPx = (float) va.getAnimatedValue();
                applyPagePositions(currentPage, currentOffsetPx);
            });
            snapAnim.start();
        }
    }
}
