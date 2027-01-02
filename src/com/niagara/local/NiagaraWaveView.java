package com.niagara.local;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * 流体字母波浪导轨 (NiagaraWaveView v1.4.6)：
 *
 * 1. 【全模式左右手丝滑字母检索】无论在第一页常用应用还是在全部应用列表下，右手右侧边缘与左手左侧边缘
 *    按住上下滑动、向内滑动或点按字母均 100% 灵敏响应字母快捷搜索，彻底解决所有应用页无法使用右手字母快捷搜索的 Bug；
 * 2. 【全高度防系统返回手势误抢】updateGestureExclusionRects 始终排除右侧字母导轨区域的系统边缘手势，确保所有应用模式下右手滑字母不被系统侧滑返回抢占；
 * 3. 【点按 ★ 瞬时返回首页】在全部应用模式下轻点顶部 ★ 即可一键回到首页常用应用；
 * 4. 【模式切换冷却锁】从搜索返回常用应用时开启短暂冷却锁，避免残余触控误触；
 * 5. 【v2.6.0 高斯正态波浪包络】波浪形变因数 f(y) = exp(-(y-y0)^2 / (2σ^2))，替代原分段折线，边缘无折角；
 * 6. 【v2.6.0 精准手势排除区】触点上下各 90dp 的系统边缘手势排除区实时跟随，松手 300ms 后回到拇指常驻区；
 * 7. 【v2.6.0 防抖微震】跨越字母临界点触发 EFFECT_TICK / CLOCK_TICK，12ms 最小窗口防止马达粘连；
 * 8. 【v2.6.0 主列表联动】通过 OnWaveScrubListener 向外同步擦拭状态，驱动主列表横向内推与回弹。
 */
final class NiagaraWaveView extends View {

    interface Listener {
        void onWaveScrub(int index, char letter, float normX, float normY, float strength, boolean pullArmed);
        void onWaveRelease(int index, char letter, boolean triggerPullLaunch);
        void onWaveBackSwipe();
    }

    /** 波浪擦拭状态监听：供主列表做高斯横向内推联动（仅回调主线程）。 */
    interface OnWaveScrubListener {
        void onWaveScrubStart();
        /**
         * @param currentLetter  当前命中的字母/符号
         * @param progress       触点在导轨内的归一化纵向进度 [0,1]
         * @param touchScreenY   触点的屏幕绝对 Y 坐标（px）
         */
        void onWaveScrub(char currentLetter, float progress, float touchScreenY);
        void onWaveScrubEnd();
    }

    /** 高斯波峰最大横向偏移 (dp) 与标准差 σ (dp)：拉大避让距离，避免手指压住当前字母。 */
    private static final float MAX_WAVE_PEAK_DP = 62f;
    private static final float WAVE_SIGMA_DP = 52f;
    /** 避让拇指悬浮大字母气泡直径 (dp)。 */
    private static final float FLOATING_BUBBLE_DP = 50f;
    /** 系统手势排除区：跟随时触点上下各 90dp（总高 180dp ≤ 系统 200dp 上限），常驻区 160dp。 */
    private static final float EXCLUSION_TRACK_HALF_DP = 90f;
    private static final float EXCLUSION_IDLE_HEIGHT_DP = 160f;
    private static final long EXCLUSION_RESET_DELAY_MS = 300L;
    /** 触觉防抖：相邻两次微震的最小间隔。 */
    private static final long HAPTIC_MIN_INTERVAL_MS = 12L;

    private String symbols;
    private final float dp;
    private final Paint letterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crestCirclePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crestStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crestTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    private AuroraTheme theme;
    private Typeface typeface = Typeface.DEFAULT;
    private Set<Character> availableLetters = Collections.emptySet();
    private Map<Character, String> topAppPreview = Collections.emptyMap();

    private boolean alignLeft = true;
    private boolean backSwipePreferred = false;
    private boolean pullLaunchEnabled = true;
    private Listener listener;
    private OnWaveScrubListener scrubListener;
    private boolean scrubActive = false;
    private long lastHapticUptimeMs = 0L;
    private Vibrator vibrator;
    private final int[] screenLoc = new int[2];

    private float touchY = -1f;
    private float smoothY = -1f;
    private float velocityY = 0f;
    private float pullDepthPx = 0f;
    private float waveStrength = 0f;
    private int activeIdx = -1;
    private boolean pullArmed = false;
    private float pullExpandFrac = 0f;
    private boolean idleDotsMode = true;
    private boolean silentAtRest = false;
    private ValueAnimator releaseAnim;
    private ValueAnimator pullExpandAnim;

    private float downY = 0f;
    private float downDepthPx = 0f;
    private boolean waveEngaged = false;
    private boolean backSwipeHandled = false;
    private long cooldownUntilMs = 0L;
    private long lastPhysicsFrameMs = 0L;
    private boolean cachedHapticEnabled = true;
    private Typeface boldTypeface = Typeface.DEFAULT_BOLD;
    private String[] symbolStrings = new String[]{"★"};

    private final OvershootInterpolator engageInterp = new OvershootInterpolator(1.06f);
    private final PathInterpolator reboundInterp = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);

    private final Runnable resetExclusionTask = new Runnable() {
        @Override
        public void run() {
            restoreIdleExclusions();
        }
    };

    private final Runnable delayedEngageTask = new Runnable() {
        @Override
        public void run() {
            if (!waveEngaged && !backSwipeHandled && touchY >= 0 && SystemClock.uptimeMillis() >= cooldownUntilMs) {
                engageWaveNow(touchY, pullDepthPx, alignLeft);
            }
        }
    };

    NiagaraWaveView(Context ctx, String symbols) {
        super(ctx);
        this.symbols = (symbols == null || symbols.isEmpty()) ? "★" : symbols;
        rebuildSymbolStrings();
        this.dp = ctx.getResources().getDisplayMetrics().density;
        letterPaint.setTextAlign(Paint.Align.CENTER);
        crestTextPaint.setTextAlign(Paint.Align.CENTER);
        crestStrokePaint.setStyle(Paint.Style.STROKE);
        // 不再常驻 LAYER_TYPE_HARDWARE，彻底释放 ~8-9MB 闲置 GPU 离屏 FBO 纹理
    }

    private void rebuildSymbolStrings() {
        int n = this.symbols.length();
        String[] arr = new String[n];
        for (int i = 0; i < n; i++) {
            arr[i] = String.valueOf(this.symbols.charAt(i));
        }
        this.symbolStrings = arr;
    }

    /** 动态更新自适应字母表序列（如仅包含已安装应用实际存在的首字母）。 */
    void setSymbols(String activeSymbols) {
        String next = (activeSymbols == null || activeSymbols.isEmpty()) ? "★" : activeSymbols;
        if (next.equals(this.symbols)) return;
        this.symbols = next;
        rebuildSymbolStrings();
        if (activeIdx >= this.symbols.length()) {
            activeIdx = this.symbols.length() - 1;
        }
        invalidate();
    }

    String getSymbols() {
        return symbols;
    }

    void setPullLaunchEnabled(boolean enabled) {
        this.pullLaunchEnabled = enabled;
        if (!enabled && pullArmed) {
            pullArmed = false;
            animatePullExpand(0f);
        }
    }

    void bindStyle(AuroraTheme theme, Typeface tf) {
        this.theme = theme;
        this.typeface = tf != null ? tf : Typeface.DEFAULT;
        this.boldTypeface = Typeface.create(this.typeface, Typeface.BOLD);
        invalidate();
    }

    void setAlignLeft(boolean left) {
        this.alignLeft = left;
        invalidate();
    }

    /** 原生 Niagara 风格：静默态渲染极简圆点，触碰滑动时平滑形变为波浪字母。 */
    void setIdleDotsMode(boolean dots) {
        if (this.idleDotsMode != dots) {
            this.idleDotsMode = dots;
            invalidate();
        }
    }

    /** 静止态完全隐形、仅在触碰本侧边缘时在本侧展开镜像波浪（用于左手边缘导轨）。 */
    void setSilentAtRest(boolean silent) {
        if (this.silentAtRest != silent) {
            this.silentAtRest = silent;
            if (Build.VERSION.SDK_INT >= 29 && isLaidOut()) {
                updateSystemGestureExclusion(-1f, false);
            }
            invalidate();
        }
    }

    void setBackSwipePreferred(boolean preferred) {
        this.backSwipePreferred = preferred;
        if (Build.VERSION.SDK_INT >= 29 && isLaidOut()) {
            restoreIdleExclusions();
        }
    }

    void cancelAndCooldown(long durationMs) {
        cooldownUntilMs = SystemClock.uptimeMillis() + durationMs;
        removeCallbacks(delayedEngageTask);
        removeCallbacks(resetExclusionTask);
        dispatchScrubEnd();
        waveEngaged = false;
        backSwipeHandled = false;
        pullArmed = false;
        pullDepthPx = 0f;
        activeIdx = -1;
        touchY = -1f;
        smoothY = -1f;
        velocityY = 0f;
        lastPhysicsFrameMs = 0L;
        restoreIdleExclusions();
        if (releaseAnim != null) releaseAnim.cancel();
        if (pullExpandAnim != null) pullExpandAnim.cancel();
        pullExpandFrac = 0f;
        waveStrength = 0f;
        invalidate();
    }

    void setListener(Listener l) {
        this.listener = l;
    }

    void setOnWaveScrubListener(OnWaveScrubListener l) {
        this.scrubListener = l;
    }

    private void dispatchScrubEnd() {
        if (scrubActive) {
            scrubActive = false;
            if (scrubListener != null) scrubListener.onWaveScrubEnd();
        }
    }

    private float toScreenY(float localY) {
        getLocationOnScreen(screenLoc);
        return screenLoc[1] + localY;
    }

    void setAvailableData(Set<Character> available, Map<Character, String> previewMap) {
        this.availableLetters = available != null ? available : Collections.<Character>emptySet();
        this.topAppPreview = previewMap != null ? previewMap : Collections.<Character, String>emptyMap();
        invalidate();
    }

    boolean isScrubbing() {
        return waveEngaged || scrubActive;
    }

    private float railWidth() { return silentAtRest ? (26f * dp) : (42f * dp); }
    private float pullThreshold() { return 84f * dp; }

    private float slotHeight() {
        return Math.max(1f, getHeight() / (float) symbols.length());
    }

    /** 高斯正态包络：f = exp(-(Δy)^2 / (2σ^2))，返回 [0,1]。 */
    private float calculateGaussianFactor(float itemCenterY, float touchY, float sigma) {
        float d = itemCenterY - touchY;
        return (float) Math.exp(-(d * d) / (2.0f * sigma * sigma));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (Build.VERSION.SDK_INT >= 29) {
            updateSystemGestureExclusion(-1f, false);
        }
    }

    /**
     * 更新系统边缘手势排除区：
     * - 借助 WaveRailGeometry 严守 Android 200dp 单边上限；
     * - 静默侧导轨同样在拇指中下黄金段注册 24dp 宽排除区，避免左边缘竖滑字母被系统侧滑返回抢占，
     *   同时将导轨上方大片屏幕边缘留给系统原生侧滑返回。
     */
    void updateSystemGestureExclusion(float touchLocalY, boolean isTracking) {
        if (Build.VERSION.SDK_INT < 29) return;
        int h = getHeight();
        int w = getWidth();
        if (w <= 0 || h <= 0) return;
        int rw = Math.min(w, (int) (silentAtRest ? (24f * dp) : railWidth()));
        int[] range = WaveRailGeometry.computeExclusionRangePx(h, touchLocalY, isTracking, dp);
        if (range[1] <= range[0]) {
            setSystemGestureExclusionRects(Collections.<Rect>emptyList());
            return;
        }
        Rect r = alignLeft
                ? new Rect(0, range[0], rw, range[1])
                : new Rect(w - rw, range[0], w, range[1]);
        setSystemGestureExclusionRects(Collections.singletonList(r));
    }

    private void applyDynamicExclusion(float currentY, boolean fromLeft) {
        removeCallbacks(resetExclusionTask);
        updateSystemGestureExclusion(currentY, true);
    }

    private void restoreIdleExclusions() {
        updateSystemGestureExclusion(-1f, false);
    }

    /** 松手后延时 300ms 平滑回到常驻排除区，避免边缘手势死锁或瞬间放开造成误触返回。 */
    private void scheduleExclusionReset() {
        removeCallbacks(resetExclusionTask);
        postDelayed(resetExclusionTask, EXCLUSION_RESET_DELAY_MS);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (theme == null || symbols == null || symbols.isEmpty()) return;
        if (silentAtRest && waveStrength <= 0.01f) return;

        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float slot = slotHeight();
        float baseX = alignLeft ? (16f * dp) : (w - 16f * dp);
        float dir = alignLeft ? 1f : -1f;

        if (touchY >= 0 && waveEngaged) {
            long nowMs = SystemClock.uptimeMillis();
            if (smoothY < 0 || lastPhysicsFrameMs <= 0L) {
                smoothY = touchY;
                velocityY = 0f;
                lastPhysicsFrameMs = nowMs;
            } else {
                // 帧率无关指数阻尼积分：60Hz / 90Hz / 120Hz / LTPO 变频下手感完全一致
                float dtSec = Math.max(0.004f, Math.min(0.050f, (nowMs - lastPhysicsFrameMs) / 1000f));
                lastPhysicsFrameMs = nowMs;
                float diff = touchY - smoothY;
                float alpha = 1f - (float) Math.exp(-26.0 * dtSec);
                smoothY += diff * alpha;
                if (Math.abs(touchY - smoothY) > 0.35f) {
                    postInvalidateOnAnimation();
                } else {
                    smoothY = touchY;
                    velocityY = 0f;
                }
            }
        }

        float sigma = WAVE_SIGMA_DP * dp;
        float extraPull = Math.min(20f * dp, Math.max(0f, pullDepthPx - railWidth()) * 0.24f);
        float maxShiftPx = (MAX_WAVE_PEAK_DP * dp + extraPull) * waveStrength;
        boolean waving = waveStrength > 0.01f && smoothY >= 0;

        boolean useDots = idleDotsMode && !silentAtRest;
        float dotVis = useDots ? Math.max(0f, 1f - waveStrength * 2.4f) : 0f;
        float letterVis = useDots ? Math.min(1f, waveStrength * 1.9f) : 1f;

        String[] symArr = symbolStrings;
        int len = Math.min(symbols.length(), symArr.length);
        boolean splitDarkLower = theme.isLight && theme.lowerBackdropDark;

        for (int i = 0; i < len; i++) {
            char ch = symbols.charAt(i);
            float drawY = slot * i + slot * 0.5f;
            float factor = waving ? calculateGaussianFactor(drawY, smoothY, sigma) : 0f;
            float focus = Math.min(1f, factor * waveStrength);
            float drawX = baseX + dir * maxShiftPx * factor;
            boolean isActive = (i == activeIdx && waveStrength > 0.10f);
            boolean overDarkBg = !theme.isLight || (splitDarkLower && drawY >= h * 0.28f);

            boolean hasApp = ch == '★' || availableLetters.contains(ch);

            if (dotVis > 0.01f) {
                int baseDotCol;
                if (ch == '★') {
                    baseDotCol = overDarkBg ? (theme.isLight ? 0xFFF2F8F5 : theme.accent) : theme.accent;
                } else if (overDarkBg) {
                    baseDotCol = hasApp ? 0xFFF4F7F6 : 0xFFB8C9C3;
                } else {
                    baseDotCol = hasApp ? theme.textPrimary : theme.textSecondary;
                }
                int dotAlpha = hasApp ? (overDarkBg ? 0xBC : 0x9E) : (overDarkBg ? 0x42 : 0x2C);
                dotPaint.setColor(baseDotCol);
                dotPaint.setAlpha(Math.round(dotAlpha * dotVis));
                float dotR = (ch == '★') ? (2.25f * dp) : (hasApp ? 1.65f * dp : 0.90f * dp);
                canvas.drawCircle(drawX, drawY, dotR, dotPaint);
            }

            if (letterVis <= 0.01f) continue;

            // 波峰当前字母微圆托底：即使手指刚落上也能在导轨弧顶一眼定位
            if (isActive && waveStrength > 0.15f) {
                float badgeR = 13.5f * dp * (0.75f + 0.25f * waveStrength);
                crestCirclePaint.clearShadowLayer();
                crestCirclePaint.setColor(theme.isLight ? 0xE8FFFFFF : 0xE01E293B);
                crestCirclePaint.setAlpha(Math.round(225f * Math.min(1f, waveStrength)));
                canvas.drawCircle(drawX, drawY, badgeR, crestCirclePaint);
                crestStrokePaint.setStrokeWidth(Math.max(1f, 0.9f * dp));
                crestStrokePaint.setColor(theme.isLight ? ((theme.accent & 0x00FFFFFF) | 0x55000000) : 0x66FFFFFF);
                crestStrokePaint.setAlpha(Math.round(180f * Math.min(1f, waveStrength)));
                canvas.drawCircle(drawX, drawY, badgeR, crestStrokePaint);
            }

            int color;
            if (isActive) {
                color = theme.isLight ? theme.accent : 0xFFFFFFFF;
            } else if (hasApp) {
                if (overDarkBg) {
                    int alpha = waveStrength > 0.1f ? 0xF5000000 : 0xCC000000;
                    color = 0x00F8FAFC | alpha;
                } else {
                    int alpha = waveStrength > 0.1f ? 0xEE000000 : 0xCC000000;
                    color = (theme.textPrimary & 0x00FFFFFF) | alpha;
                }
            } else {
                color = overDarkBg
                        ? (0x00CBD5E1 | (waveStrength > 0.1f ? 0x70000000 : 0x3C000000))
                        : ((theme.textSecondary & 0x00FFFFFF) | (waveStrength > 0.1f ? 0x58000000 : 0x30000000));
            }
            float alphaMul = (1f - 0.36f * waveStrength * (1f - factor)) * letterVis;
            letterPaint.setColor(color);
            letterPaint.setAlpha(Math.round(((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, alphaMul))));
            letterPaint.setTextSize(11.0f * dp * (1f + 0.78f * focus));
            letterPaint.setTypeface(isActive ? boldTypeface : typeface);
            if (isActive) {
                letterPaint.clearShadowLayer();
            } else if (overDarkBg) {
                letterPaint.setShadowLayer(2.6f * dp, 0f, 0.9f * dp, 0x78000000);
            } else {
                letterPaint.setShadowLayer(2.0f * dp, 0f, 0.5f * dp, 0x66FFFFFF);
            }

            float baseline = drawY - (letterPaint.descent() + letterPaint.ascent()) * 0.5f;
            canvas.drawText(symArr[i], drawX, baseline, letterPaint);
        }
        letterPaint.clearShadowLayer();

        // 避让手指的独立悬浮磨砂大字母气泡（推离边缘 126dp + 相对触点上抬 26dp；向内深拉平滑延展为直达首应用胶囊）
        if (activeIdx >= 0 && activeIdx < symbols.length() && waveStrength > 0.12f && smoothY >= 0) {
            float bubbleVis = Math.max(0f, Math.min(1f, (waveStrength - 0.12f) / 0.55f));
            char ch = symbols.charAt(activeIdx);
            String activeSym = symArr[activeIdx];
            String previewApp = (pullLaunchEnabled && pullExpandFrac > 0.02f) ? topAppPreview.get(ch) : null;
            boolean expanding = previewApp != null && !previewApp.isEmpty();

            float bubbleH = FLOATING_BUBBLE_DP * dp;
            float halfH = bubbleH * 0.5f;
            float[] center = WaveRailGeometry.computeFloatingBubbleCenter(w, h, alignLeft, smoothY, bubbleH, dp);
            float cx = center[0];
            float cy = center[1];

            float curW = bubbleH;
            String launchLabel = "";
            if (expanding) {
                launchLabel = activeSym + " · " + previewApp;
                crestTextPaint.setTextSize(14.5f * dp);
                crestTextPaint.setTypeface(boldTypeface);
                float tw = crestTextPaint.measureText(launchLabel);
                float fullW = Math.max(bubbleH, Math.min(w - 20f * dp, tw + 28f * dp));
                curW = bubbleH + (fullW - bubbleH) * pullExpandFrac;
            }

            if (alignLeft) {
                float left = Math.max(8f * dp, Math.min(w - curW - 8f * dp, cx - halfH));
                pillRect.set(left, cy - halfH, left + curW, cy + halfH);
            } else {
                float right = Math.min(w - 8f * dp, Math.max(curW + 8f * dp, cx + halfH));
                pillRect.set(right - curW, cy - halfH, right, cy + halfH);
            }

            float scale = 0.84f + 0.16f * bubbleVis;
            int saveCnt = canvas.save();
            canvas.scale(scale, scale, pillRect.centerX(), pillRect.centerY());

            boolean useAccentFill = expanding && pullExpandFrac > 0.45f;
            int fillCol;
            int strokeCol;
            int textCol;
            if (useAccentFill) {
                fillCol = theme.accent;
                strokeCol = 0x77FFFFFF;
                textCol = AuroraTheme.isColorBright(theme.accent) ? 0xFF0F172A : 0xFFFFFFFF;
            } else if (theme.isLight) {
                fillCol = 0xF5FFFFFF;
                strokeCol = (theme.accent & 0x00FFFFFF) | 0x45000000;
                textCol = theme.accent;
            } else {
                fillCol = 0xEB1B2436;
                strokeCol = 0x55FFFFFF;
                textCol = 0xFFF8FAFC;
            }

            crestCirclePaint.setColor(fillCol);
            crestCirclePaint.setAlpha(Math.round(((fillCol >>> 24) & 0xFF) * bubbleVis));
            crestCirclePaint.setShadowLayer(8f * dp, 0f, 3f * dp, theme.isLight ? 0x2E000000 : 0x5C000000);
            canvas.drawRoundRect(pillRect, halfH, halfH, crestCirclePaint);
            crestCirclePaint.clearShadowLayer();
            crestCirclePaint.setAlpha(255);

            crestStrokePaint.setStrokeWidth(Math.max(1.2f, 1.1f * dp));
            crestStrokePaint.setColor(strokeCol);
            crestStrokePaint.setAlpha(Math.round(((strokeCol >>> 24) & 0xFF) * bubbleVis));
            canvas.drawRoundRect(pillRect, halfH, halfH, crestStrokePaint);
            crestStrokePaint.setAlpha(255);

            crestTextPaint.setTypeface(boldTypeface);
            crestTextPaint.setColor(textCol);
            if (expanding && pullExpandFrac > 0.35f) {
                float lblAlpha = Math.min(1f, (pullExpandFrac - 0.35f) / 0.45f) * bubbleVis;
                crestTextPaint.setTextSize(14.5f * dp);
                crestTextPaint.setAlpha(Math.round(255f * lblAlpha));
                float by = pillRect.centerY() - (crestTextPaint.descent() + crestTextPaint.ascent()) * 0.5f;
                canvas.drawText(launchLabel, pillRect.centerX(), by, crestTextPaint);
            } else {
                crestTextPaint.setTextSize(23.5f * dp);
                crestTextPaint.setAlpha(Math.round(255f * bubbleVis));
                float by = pillRect.centerY() - (crestTextPaint.descent() + crestTextPaint.ascent()) * 0.5f;
                canvas.drawText(activeSym, pillRect.centerX(), by, crestTextPaint);
            }
            crestTextPaint.setAlpha(255);
            canvas.restoreToCount(saveCnt);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (SystemClock.uptimeMillis() < cooldownUntilMs || symbols == null || symbols.isEmpty()) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            float x = event.getX();
            boolean inTouchZone = alignLeft
                    ? (x <= railWidth())
                    : (x >= getWidth() - railWidth());
            if (!inTouchZone) return false;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }
        float depth = alignLeft
                ? Math.max(0f, event.getX())
                : Math.max(0f, getWidth() - event.getX());
        return handleWaveMotion(action, event.getY(), depth, alignLeft);
    }

    private void engageWaveNow(float y, float inwardDepthPx, boolean fromLeft) {
        waveEngaged = true;
        pullArmed = false;
        smoothY = y;
        velocityY = 0f;
        lastPhysicsFrameMs = SystemClock.uptimeMillis();
        applyDynamicExclusion(y, fromLeft);
        animateStrength(1f);
        if (!scrubActive) {
            scrubActive = true;
            if (scrubListener != null) scrubListener.onWaveScrubStart();
        }
        updateActiveLetterAndNotify(y, inwardDepthPx, fromLeft);
    }

    /**
     * 跨越字母临界点的精准微震：Android 10+ 优先 EFFECT_TICK，8.0/9.0 使用 10ms 微脉冲，
     * 其余降级 CLOCK_TICK；触感系统开关在 ACTION_DOWN 缓存一次，零跨字母 Binder IPC。
     */
    void performWaveHapticFeedback() {
        if (!cachedHapticEnabled) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastHapticUptimeMs < HAPTIC_MIN_INTERVAL_MS) return;
        lastHapticUptimeMs = now;
        try {
            if (vibrator == null) {
                vibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 29) {
                    vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
                } else {
                    vibrator.vibrate(VibrationEffect.createOneShot(10L, 85));
                }
                return;
            }
        } catch (Throwable ignored) {}
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
    }

    /** 松手后波浪带物理阻尼回弹至静止态。 */
    void animateRebound() {
        animateStrength(0f);
    }

    private void updateActiveLetterAndNotify(float y, float inwardDepthPx, boolean fromLeft) {
        if (symbols == null || symbols.isEmpty()) return;
        touchY = Math.max(0f, Math.min(getHeight() - 1f, y));
        pullDepthPx = Math.max(0f, inwardDepthPx);

        float refY = smoothY >= 0 ? (smoothY * 0.5f + touchY * 0.5f) : touchY;
        int idx = (int) (refY / slotHeight());
        idx = Math.max(0, Math.min(symbols.length() - 1, idx));

        char ch = symbols.charAt(idx);
        boolean nowArmed = pullLaunchEnabled
                && pullDepthPx >= pullThreshold()
                && ch != '★'
                && topAppPreview.containsKey(ch);

        if (idx != activeIdx) {
            activeIdx = idx;
            if (pullArmed != nowArmed) {
                pullArmed = nowArmed;
                animatePullExpand(nowArmed ? 1f : 0f);
            }
            if (ch == '★' || availableLetters.contains(ch)) {
                performWaveHapticFeedback();
            }
        } else if (nowArmed != pullArmed) {
            pullArmed = nowArmed;
            animatePullExpand(nowArmed ? 1f : 0f);
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK,
                    HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
        }

        if (listener != null && getHeight() > 0) {
            listener.onWaveScrub(
                    activeIdx,
                    symbols.charAt(activeIdx),
                    fromLeft ? 0.15f : 0.85f,
                    touchY / getHeight(),
                    Math.max(0.3f, waveStrength),
                    pullArmed);
        }
        if (scrubListener != null && scrubActive && getHeight() > 0) {
            scrubListener.onWaveScrub(symbols.charAt(activeIdx), touchY / getHeight(), toScreenY(touchY));
        }
        postInvalidateOnAnimation();
    }

    boolean handleWaveMotion(int action, float y, float inwardDepthPx, boolean fromLeft) {
        if (SystemClock.uptimeMillis() < cooldownUntilMs || symbols == null || symbols.isEmpty()) {
            return false;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            removeCallbacks(delayedEngageTask);
            downY = y;
            downDepthPx = inwardDepthPx;
            touchY = Math.max(0f, Math.min(getHeight() - 1f, y));
            pullDepthPx = Math.max(0f, inwardDepthPx);
            waveEngaged = false;
            backSwipeHandled = false;
            pullArmed = false;
            try {
                cachedHapticEnabled = Settings.System.getInt(getContext().getContentResolver(),
                        Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0;
            } catch (Throwable ignored) {
                cachedHapticEnabled = true;
            }
            postDelayed(delayedEngageTask, 70L);
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (backSwipeHandled) return true;
            touchY = Math.max(0f, Math.min(getHeight() - 1f, y));
            pullDepthPx = Math.max(0f, inwardDepthPx);
            float dy = Math.abs(y - downY);
            float dxInward = inwardDepthPx - downDepthPx;

            if (!waveEngaged) {
                if (dxInward > 14.0f * dp && dxInward > dy * 1.15f) {
                    removeCallbacks(delayedEngageTask);
                    if (backSwipePreferred && listener != null) {
                        backSwipeHandled = true;
                        listener.onWaveBackSwipe();
                        cancelAndCooldown(320L);
                        return true;
                    }
                    // 首页主态下向内微推直接展开波浪（根治左边缘微内滑死锁无响应 Bug）
                    engageWaveNow(y, inwardDepthPx, fromLeft);
                    return true;
                }

                if (dy > 4.0f * dp && dy >= dxInward * 0.70f) {
                    removeCallbacks(delayedEngageTask);
                    engageWaveNow(y, inwardDepthPx, fromLeft);
                    return true;
                }
                return true;
            }

            applyDynamicExclusion(y, fromLeft);
            updateActiveLetterAndNotify(y, inwardDepthPx, fromLeft);
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(delayedEngageTask);
            scheduleExclusionReset();
            if (backSwipeHandled) {
                backSwipeHandled = false;
                return true;
            }
            if (!waveEngaged) {
                if (!silentAtRest && action == MotionEvent.ACTION_UP && getHeight() > 0) {
                    float dy = Math.abs(y - downY);
                    float dxInward = Math.abs(inwardDepthPx - downDepthPx);
                    if (dy < 14f * dp && dxInward < 20f * dp) {
                        int tapIdx = Math.max(0, Math.min(symbols.length() - 1, (int) (touchY / slotHeight())));
                        char tapChar = symbols.charAt(tapIdx);
                        if (backSwipePreferred && tapChar == '★' && listener != null) {
                            listener.onWaveBackSwipe();
                            return true;
                        }
                        if (listener != null) {
                            listener.onWaveScrub(tapIdx, tapChar, fromLeft ? 0.15f : 0.85f, touchY / getHeight(), 0.5f, false);
                            listener.onWaveRelease(tapIdx, tapChar, false);
                        }
                    }
                }
                touchY = -1f;
                return true;
            }

            int finalIdx = activeIdx;
            char finalChar = finalIdx >= 0 && finalIdx < symbols.length() ? symbols.charAt(finalIdx) : '★';
            boolean launch = (action == MotionEvent.ACTION_UP) && pullArmed;
            waveEngaged = false;
            pullArmed = false;
            pullDepthPx = 0f;
            animatePullExpand(0f);
            animateRebound();
            dispatchScrubEnd();
            if (listener != null) {
                listener.onWaveRelease(finalIdx, finalChar, launch);
            }
            return true;
        }
        return false;
    }

    private void animatePullExpand(final float target) {
        if (pullExpandAnim != null) pullExpandAnim.cancel();
        pullExpandAnim = ValueAnimator.ofFloat(pullExpandFrac, target);
        pullExpandAnim.setDuration(160);
        pullExpandAnim.addUpdateListener(va -> {
            pullExpandFrac = (float) va.getAnimatedValue();
            postInvalidateOnAnimation();
        });
        pullExpandAnim.start();
    }

    private void animateStrength(final float target) {
        if (releaseAnim != null) releaseAnim.cancel();
        releaseAnim = ValueAnimator.ofFloat(waveStrength, target);
        releaseAnim.setDuration(target > 0f ? 165 : 260);
        releaseAnim.setInterpolator(target > 0f ? engageInterp : reboundInterp);
        releaseAnim.addUpdateListener(va -> {
            waveStrength = (float) va.getAnimatedValue();
            if (waveStrength <= 0.01f && target == 0f) {
                touchY = -1f;
                smoothY = -1f;
                velocityY = 0f;
                lastPhysicsFrameMs = 0L;
                activeIdx = -1;
            }
            postInvalidateOnAnimation();
        });
        releaseAnim.start();
    }
}
