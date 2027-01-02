package com.niagara.local;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.Calendar;
import java.util.Locale;

/**
 * 原生 Niagara 一体流顶部一览组件 (NiagaraHeaderView v3.2.4)：
 * - 作为 ListView HeaderView 融入首页纵向滚动流（Unified Stream），内容少时自动留白下沉至单手拇指区，
 *   内容多或贴满微件/播放音乐时与常用列表整屏丝滑同滚；
 * - 支持 4 种原生时钟排版风格（经典纤巧 / 现代粗体圆润 / 杂志衬线居中 / 锁屏粗体无冒号）；
 * - 杂志衬线居中模式复刻封面构图：顶部居中「日期 · 星期 · 天气温度」+ 下方 64sp 粗体衬线大时钟；
 * - 日程、便签、无边框极简媒体条全面去 Emoji，改用纯矢量微图标与 2.5dp 细进度线；
 * - 提供 applySearchFadeProgress(p) 与搜索过渡 220ms 动画完整联动，由动画回调控制显隐。
 */
final class NiagaraHeaderView extends LinearLayout {

    static final int CLOCK_CLASSIC = 0;
    static final int CLOCK_BOLD = 1;
    static final int CLOCK_CENTERED = 2;
    static final int CLOCK_EDITORIAL = CLOCK_CENTERED;
    static final int CLOCK_LOCKSCREEN = 3;

    static final String[] CLOCK_STYLE_NAMES = {
            "经典纤巧 · 左对齐",
            "现代圆润 · 粗体",
            "杂志衬线 · 居中",
            "锁屏粗体 · 无冒号"
    };

    interface Callbacks {
        void onClockClick();
        void onDateClick();
        void onWeatherClick();
        void onDeviceStatusClick();
        void onAgendaClick();
        void onNoteClick();
        void onMediaClick();
        void onMediaTransport(int which);
        void onLongPress();
    }

    private final float dp;
    private final AuroraTheme theme;
    private final Typeface typeface;
    private float textScale;
    private int clockStyle = CLOCK_EDITORIAL;
    private boolean use24Hour = true;

    private final LinearLayout contentBox;
    private final LinearLayout topMetaRow;
    private final TextView topDateView;
    private final LinearLayout topWeatherSeg;
    private final HeroStatusBarView.WeatherGlyphView topWeatherIcon;
    private final TextView topTempView;
    private final TextClock mainClockView;
    private final TextView dateLunarView;
    private final HeroStatusBarView heroStatusBar;

    private String lastDateStr = "";
    private String lastLunarStr = "";
    private String lastWeatherSummary = "";

    private final LinearLayout agendaRow;
    private final TextView agendaText;

    private final LinearLayout noteRow;
    private final TextView noteText;

    private final LinearLayout mediaBar;
    private final VectorGlyphView mediaArtPlaceholder;
    private final ImageView mediaArtView;
    private final TextView mediaTitleView;
    private final TextView mediaSubtitleView;
    private final VectorGlyphView mediaPlayGlyph;
    private final FrameLayout mediaProgressTrack;
    private final View mediaProgressFill;

    private final LinearLayout homeWidgetsBox;
    private final View gravitySpacer;

    NiagaraHeaderView(Context ctx, AuroraTheme theme, Typeface typeface, float textScale,
                      int clockStyle, boolean use24h, int statusBarMode, final Callbacks cb) {
        super(ctx);
        this.dp = ctx.getResources().getDisplayMetrics().density;
        this.theme = theme;
        this.typeface = typeface != null ? typeface : Typeface.DEFAULT;
        this.textScale = textScale;
        this.clockStyle = clockStyle;
        this.use24Hour = use24h;

        setOrientation(VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);

        contentBox = new LinearLayout(ctx);
        contentBox.setOrientation(VERTICAL);
        contentBox.setClipChildren(false);
        addView(contentBox, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 0. 封面式顶部副信息行（仅杂志衬线 / 锁屏风格显示于大时钟正上方：日期 星期  ☀ 温度）
        topMetaRow = new LinearLayout(ctx);
        topMetaRow.setOrientation(HORIZONTAL);
        topMetaRow.setGravity(Gravity.CENTER);
        topMetaRow.setVisibility(View.GONE);
        int metaInk = theme.isLight ? 0xD614241D : 0xDDF2ECE6;

        topDateView = new TextView(ctx);
        topDateView.setTextColor(metaInk);
        topDateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.0f * textScale);
        topDateView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        topDateView.setLetterSpacing(0.03f);
        topDateView.setIncludeFontPadding(false);
        topDateView.setShadowLayer(theme.isLight ? dp(1.0f) : dp(2.2f), 0f, dp(0.7f),
                theme.isLight ? 0x16000000 : 0x42000000);
        if (cb != null) {
            topDateView.setOnClickListener(v -> cb.onDateClick());
            topDateView.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        topMetaRow.addView(topDateView, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        topWeatherSeg = new LinearLayout(ctx);
        topWeatherSeg.setOrientation(HORIZONTAL);
        topWeatherSeg.setGravity(Gravity.CENTER_VERTICAL);
        topWeatherSeg.setVisibility(View.GONE);
        topWeatherIcon = new HeroStatusBarView.WeatherGlyphView(ctx, theme);
        topWeatherIcon.setMonochromeTint(metaInk);
        LayoutParams twiLp = new LayoutParams(dp(16), dp(16));
        twiLp.rightMargin = dp(4);
        topWeatherSeg.addView(topWeatherIcon, twiLp);

        topTempView = new TextView(ctx);
        topTempView.setTextColor(metaInk);
        topTempView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.0f * textScale);
        topTempView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        topTempView.setFontFeatureSettings("tnum");
        topTempView.setIncludeFontPadding(false);
        topTempView.setShadowLayer(theme.isLight ? dp(1.0f) : dp(2.2f), 0f, dp(0.7f),
                theme.isLight ? 0x16000000 : 0x42000000);
        topWeatherSeg.addView(topTempView, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (cb != null) {
            topWeatherSeg.setOnClickListener(v -> cb.onWeatherClick());
            topWeatherSeg.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        LayoutParams twsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        twsLp.leftMargin = dp(10);
        topMetaRow.addView(topWeatherSeg, twsLp);

        LayoutParams tmLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tmLp.gravity = Gravity.CENTER_HORIZONTAL;
        tmLp.bottomMargin = dp(2);
        contentBox.addView(topMetaRow, tmLp);

        // 1. 主时钟
        mainClockView = new TextClock(ctx);
        mainClockView.setTextColor(theme.textPrimary);
        mainClockView.setFontFeatureSettings("tnum");
        mainClockView.setIncludeFontPadding(false);
        mainClockView.setShadowLayer(theme.isLight ? dp(1.4f) : dp(3.2f), 0f, dp(1f),
                theme.isLight ? 0x16000000 : 0x52000000);
        if (cb != null) {
            mainClockView.setOnClickListener(v -> cb.onClockClick());
            mainClockView.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        contentBox.addView(mainClockView, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2. 日期 · 星期 · 农历（自然字距，无冗余符号）
        dateLunarView = new TextView(ctx);
        dateLunarView.setTextColor(theme.isLight ? 0xD9141824 : 0xD9F1F5F9);
        dateLunarView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f * textScale);
        dateLunarView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        dateLunarView.setLetterSpacing(0.02f);
        dateLunarView.setPadding(dp(2), dp(5), dp(2), 0);
        dateLunarView.setShadowLayer(theme.isLight ? dp(1.0f) : dp(2.0f), 0f, dp(0.6f),
                theme.isLight ? 0x14000000 : 0x44000000);
        if (cb != null) {
            dateLunarView.setOnClickListener(v -> cb.onDateClick());
            dateLunarView.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        contentBox.addView(dateLunarView, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3. 无边框极简天气 + 按需电量状态条
        heroStatusBar = new HeroStatusBarView(ctx, theme, this.typeface, textScale, statusBarMode,
                new HeroStatusBarView.Callbacks() {
                    @Override public void onWeatherClick() { if (cb != null) cb.onWeatherClick(); }
                    @Override public void onDeviceStatusClick() { if (cb != null) cb.onDeviceStatusClick(); }
                    @Override public void onLongPress() { if (cb != null) cb.onLongPress(); }
                });
        LayoutParams hsLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hsLp.topMargin = dp(4);
        contentBox.addView(heroStatusBar, hsLp);

        // 4. 矢量日程微行（去 Emoji，无厚框）
        agendaRow = new LinearLayout(ctx);
        agendaRow.setOrientation(HORIZONTAL);
        agendaRow.setGravity(Gravity.CENTER_VERTICAL);
        agendaRow.setPadding(dp(2), dp(5), dp(4), dp(2));
        agendaRow.setVisibility(View.GONE);
        VectorGlyphView agendaIc = new VectorGlyphView(ctx, VectorGlyphView.IC_CALENDAR,
                theme.isLight ? 0xAA141824 : 0xCCF1F5F9, dp);
        LayoutParams aicLp = new LayoutParams(dp(14), dp(14));
        aicLp.rightMargin = dp(6);
        agendaRow.addView(agendaIc, aicLp);
        agendaText = makeSubText(ctx, 12.6f, theme.isLight ? 0xCC141824 : 0xDCF1F5F9, false);
        agendaRow.addView(agendaText, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (cb != null) {
            agendaRow.setOnClickListener(v -> cb.onAgendaClick());
            agendaRow.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        LayoutParams agLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        agLp.topMargin = dp(2);
        contentBox.addView(agendaRow, agLp);

        // 5. 矢量便签微行（去 Emoji，无厚框）
        noteRow = new LinearLayout(ctx);
        noteRow.setOrientation(HORIZONTAL);
        noteRow.setGravity(Gravity.CENTER_VERTICAL);
        noteRow.setPadding(dp(2), dp(4), dp(4), dp(2));
        noteRow.setVisibility(View.GONE);
        VectorGlyphView noteIc = new VectorGlyphView(ctx, VectorGlyphView.IC_NOTE, theme.accent, dp);
        LayoutParams nicLp = new LayoutParams(dp(14), dp(14));
        nicLp.rightMargin = dp(6);
        noteRow.addView(noteIc, nicLp);
        noteText = makeSubText(ctx, 12.6f, theme.isLight ? 0xCC141824 : 0xDCF1F5F9, false);
        noteRow.addView(noteText, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (cb != null) {
            noteRow.setOnClickListener(v -> cb.onNoteClick());
            noteRow.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        LayoutParams ntLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ntLp.topMargin = dp(2);
        contentBox.addView(noteRow, ntLp);

        // 6. 极简毛玻璃媒体微卡（固定 42dp 封面/音符占位 + 层级化播控 + 按需 2.5dp 圆角进度线）
        mediaBar = new LinearLayout(ctx);
        mediaBar.setOrientation(VERTICAL);
        mediaBar.setBackground(theme.mediaCardSurface(dp));
        mediaBar.setPadding(dp(11), dp(10), dp(9), dp(10));
        mediaBar.setVisibility(View.GONE);

        LinearLayout mediaTop = new LinearLayout(ctx);
        mediaTop.setOrientation(HORIZONTAL);
        mediaTop.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout mediaLaunchArea = new LinearLayout(ctx);
        mediaLaunchArea.setOrientation(HORIZONTAL);
        mediaLaunchArea.setGravity(Gravity.CENTER_VERTICAL);
        mediaLaunchArea.setClickable(true);

        FrameLayout mediaArtBox = new FrameLayout(ctx);
        GradientDrawable artPlaceholderBg = new GradientDrawable();
        artPlaceholderBg.setColor((theme.accent & 0x00FFFFFF) | (theme.isLight ? 0x1A000000 : 0x2B000000));
        artPlaceholderBg.setCornerRadius(dp(11));
        mediaArtBox.setBackground(artPlaceholderBg);

        mediaArtPlaceholder = new VectorGlyphView(ctx, VectorGlyphView.IC_MUSIC, theme.accent, dp);
        mediaArtBox.addView(mediaArtPlaceholder, new FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER));

        mediaArtView = new ImageView(ctx);
        mediaArtView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mediaArtView.setVisibility(View.GONE);
        mediaArtView.setClipToOutline(true);
        mediaArtView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(11));
            }
        });
        mediaArtBox.addView(mediaArtView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LayoutParams artLp = new LayoutParams(dp(42), dp(42));
        artLp.rightMargin = dp(10);
        mediaLaunchArea.addView(mediaArtBox, artLp);

        LinearLayout mediaMeta = new LinearLayout(ctx);
        mediaMeta.setOrientation(VERTICAL);
        mediaTitleView = makeSubText(ctx, 13.8f, theme.textPrimary, true);
        mediaTitleView.setIncludeFontPadding(false);
        mediaSubtitleView = makeSubText(ctx, 11.4f, theme.textSecondary, false);
        mediaSubtitleView.setIncludeFontPadding(false);
        LayoutParams subLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(3);
        mediaMeta.addView(mediaTitleView);
        mediaMeta.addView(mediaSubtitleView, subLp);
        LayoutParams metaLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaLp.rightMargin = dp(6);
        mediaLaunchArea.addView(mediaMeta, metaLp);
        if (cb != null) {
            mediaLaunchArea.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                cb.onMediaClick();
            });
            mediaLaunchArea.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        mediaTop.addView(mediaLaunchArea, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int ctrlColor = theme.isLight ? 0xB8141824 : 0xCCF8FAFC;
        mediaTop.addView(makeMediaBtn(ctx, VectorGlyphView.IC_PREV, ctrlColor, 34, 15, false, () -> {
            if (cb != null) cb.onMediaTransport(0);
        }));
        FrameLayout playWrap = makeMediaBtn(ctx, VectorGlyphView.IC_PLAY, theme.accent, 38, 16, true, () -> {
            if (cb != null) cb.onMediaTransport(1);
        });
        LayoutParams playLp = (LayoutParams) playWrap.getLayoutParams();
        playLp.leftMargin = dp(2);
        playLp.rightMargin = dp(2);
        playWrap.setLayoutParams(playLp);
        mediaPlayGlyph = (VectorGlyphView) playWrap.getChildAt(0);
        mediaTop.addView(playWrap);
        mediaTop.addView(makeMediaBtn(ctx, VectorGlyphView.IC_NEXT, ctrlColor, 34, 15, false, () -> {
            if (cb != null) cb.onMediaTransport(2);
        }));

        mediaBar.addView(mediaTop, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2.5dp 细圆角进度线（仅在存在有效时长 durMs > 0 时呈现，避免直播/网页视频留空灰线）
        int trackH = Math.max(2, dp(2.5f));
        mediaProgressTrack = new FrameLayout(ctx);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(theme.isLight ? 0x1A141824 : 0x26FFFFFF);
        trackBg.setCornerRadius(trackH * 0.5f);
        mediaProgressTrack.setBackground(trackBg);

        mediaProgressFill = new View(ctx);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(theme.accent);
        fillBg.setCornerRadius(trackH * 0.5f);
        mediaProgressFill.setBackground(fillBg);
        mediaProgressFill.setPivotX(0f);
        mediaProgressTrack.addView(mediaProgressFill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, trackH));
        mediaProgressTrack.setVisibility(View.GONE);

        LayoutParams trLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, trackH);
        trLp.topMargin = dp(9);
        trLp.leftMargin = dp(1);
        trLp.rightMargin = dp(2);
        mediaBar.addView(mediaProgressTrack, trLp);

        if (cb != null) {
            mediaBar.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                cb.onMediaClick();
            });
            mediaBar.setOnLongClickListener(v -> { cb.onLongPress(); return true; });
        }
        LayoutParams mbLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mbLp.topMargin = dp(12);
        contentBox.addView(mediaBar, mbLp);

        // 7. 原生桌面微件宿主容器
        homeWidgetsBox = new LinearLayout(ctx);
        homeWidgetsBox.setOrientation(VERTICAL);
        homeWidgetsBox.setVisibility(View.GONE);
        LayoutParams hwLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hwLp.topMargin = dp(4);
        contentBox.addView(homeWidgetsBox, hwLp);

        // 8. 单手黄金区呼吸留白垫片（内容少时自然下沉常用列表，贴微件或多应用时自动收紧同滚）
        gravitySpacer = new View(ctx);
        addView(gravitySpacer, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14)));

        applyClockStyle(clockStyle);
    }

    View getMediaBarView() {
        return mediaBar;
    }

    void setOptimisticPlaying(boolean playing) {
        if (mediaPlayGlyph != null) {
            mediaPlayGlyph.setGlyphType(playing ? VectorGlyphView.IC_PAUSE : VectorGlyphView.IC_PLAY);
        }
    }

    private FrameLayout makeMediaBtn(Context ctx, int glyphType, int color,
                                     int sizeDp, int glyphDp, boolean accentPill, final Runnable onClick) {
        FrameLayout wrap = new FrameLayout(ctx);
        if (accentPill) {
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setShape(GradientDrawable.OVAL);
            pillBg.setColor((theme.accent & 0x00FFFFFF) | (theme.isLight ? 0x20000000 : 0x30000000));
            pillBg.setStroke(Math.max(1, dp(0.75f)), (theme.accent & 0x00FFFFFF) | (theme.isLight ? 0x3A000000 : 0x48000000));
            wrap.setBackground(pillBg);
        }
        VectorGlyphView gv = new VectorGlyphView(ctx, glyphType, color, dp);
        wrap.addView(gv, new FrameLayout.LayoutParams(dp(glyphDp), dp(glyphDp), Gravity.CENTER));
        wrap.setLayoutParams(new LayoutParams(dp(sizeDp), dp(sizeDp)));
        wrap.setClickable(true);
        wrap.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.88f).scaleY(0.88f).alpha(0.68f).setDuration(70).withLayer().start();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).withLayer().start();
            }
            return false;
        });
        wrap.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            if (onClick != null) onClick.run();
        });
        return wrap;
    }

    private TextView makeSubText(Context ctx, float spSize, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setTextColor(color);
        tv.setTypeface(bold ? Typeface.create(typeface, Typeface.BOLD) : typeface);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize * textScale);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setShadowLayer(theme.isLight ? dp(0.9f) : dp(2.0f), 0f, dp(0.6f),
                theme.isLight ? 0x16000000 : 0x48000000);
        return tv;
    }

    private int dp(float v) {
        return Math.round(v * dp);
    }

    void applyClockStyle(int style) {
        this.clockStyle = Math.max(CLOCK_CLASSIC, Math.min(CLOCK_LOCKSCREEN, style));
        boolean centered = (this.clockStyle == CLOCK_EDITORIAL || this.clockStyle == CLOCK_LOCKSCREEN);
        boolean editorial = (this.clockStyle == CLOCK_EDITORIAL);
        boolean lockscreen = (this.clockStyle == CLOCK_LOCKSCREEN);

        contentBox.setPadding(centered ? dp(6) : 0, 0, 0, 0);
        contentBox.setGravity(centered ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        heroStatusBar.setCentered(centered);
        heroStatusBar.setWeatherSegmentHidden(editorial);

        topMetaRow.setVisibility(centered ? View.VISIBLE : View.GONE);

        LayoutParams mbLp = (LayoutParams) mediaBar.getLayoutParams();
        if (mbLp != null) {
            mbLp.leftMargin = 0;
            mbLp.rightMargin = centered ? 0 : dp(2);
            mbLp.gravity = centered ? Gravity.CENTER_HORIZONTAL : Gravity.START;
            mediaBar.setLayoutParams(mbLp);
        }

        LayoutParams cLp = (LayoutParams) mainClockView.getLayoutParams();
        cLp.gravity = centered ? Gravity.CENTER_HORIZONTAL : Gravity.START;
        cLp.topMargin = centered ? dp(1) : 0;
        mainClockView.setLayoutParams(cLp);

        LayoutParams dLp = (LayoutParams) dateLunarView.getLayoutParams();
        dLp.gravity = centered ? Gravity.CENTER_HORIZONTAL : Gravity.START;
        dateLunarView.setLayoutParams(dLp);
        dateLunarView.setGravity(centered ? Gravity.CENTER : Gravity.START);

        LayoutParams aLp = (LayoutParams) agendaRow.getLayoutParams();
        aLp.gravity = centered ? Gravity.CENTER_HORIZONTAL : Gravity.START;
        agendaRow.setLayoutParams(aLp);

        LayoutParams nLp = (LayoutParams) noteRow.getLayoutParams();
        nLp.gravity = centered ? Gravity.CENTER_HORIZONTAL : Gravity.START;
        noteRow.setLayoutParams(nLp);

        if (editorial) {
            // 图 5 杂志封面构图：上方居中「日期 星期 ☀温度」+ 下方 64sp 粗体衬线大时钟
            mainClockView.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
            mainClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f * textScale);
            mainClockView.setLetterSpacing(0.03f);
            mainClockView.setTextColor(theme.isLight ? 0xEB14241D : 0xEBF3EFEA);
            mainClockView.setShadowLayer(theme.isLight ? dp(1.8f) : dp(4.2f), 0f, dp(1.2f),
                    theme.isLight ? 0x18000000 : 0x42000000);
            dateLunarView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.4f * textScale);
            dateLunarView.setPadding(dp(2), dp(4), dp(2), 0);
        } else if (lockscreen) {
            // 锁屏粗体 · 无冒号（对齐 ColorOS 锁屏 1548 大粗体）
            mainClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            mainClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f * textScale);
            mainClockView.setLetterSpacing(0.01f);
            mainClockView.setTextColor(theme.isLight ? 0xEB1F342A : 0xF0F4F1ED);
            mainClockView.setShadowLayer(theme.isLight ? dp(1.6f) : dp(3.8f), 0f, dp(1.1f),
                    theme.isLight ? 0x18000000 : 0x46000000);
            dateLunarView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.4f * textScale);
            dateLunarView.setPadding(dp(2), dp(4), dp(2), 0);
        } else if (this.clockStyle == CLOCK_BOLD) {
            mainClockView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            mainClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48f * textScale);
            mainClockView.setLetterSpacing(-0.01f);
            mainClockView.setTextColor(theme.textPrimary);
            mainClockView.setShadowLayer(theme.isLight ? dp(1.4f) : dp(3.2f), 0f, dp(1f),
                    theme.isLight ? 0x16000000 : 0x52000000);
            dateLunarView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f * textScale);
            dateLunarView.setPadding(dp(2), dp(5), dp(2), 0);
        } else {
            mainClockView.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            mainClockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 46f * textScale);
            mainClockView.setLetterSpacing(0.01f);
            mainClockView.setTextColor(theme.textPrimary);
            mainClockView.setShadowLayer(theme.isLight ? dp(1.4f) : dp(3.2f), 0f, dp(1f),
                    theme.isLight ? 0x16000000 : 0x52000000);
            dateLunarView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f * textScale);
            dateLunarView.setPadding(dp(2), dp(5), dp(2), 0);
        }

        applyClockFormat();
        renderDateLunarContent();
        renderTopWeatherContent();
    }

    private void applyClockFormat() {
        boolean omitColon = (clockStyle == CLOCK_LOCKSCREEN);
        String fmt = use24Hour
                ? (omitColon ? "HHmm" : "HH:mm")
                : (omitColon ? "hmm" : "h:mm");
        mainClockView.setFormat24Hour(fmt);
        mainClockView.setFormat12Hour(fmt);
    }

    void setUse24Hour(boolean use24h) {
        this.use24Hour = use24h;
        applyClockFormat();
    }

    void setStatusBarMode(int mode) {
        heroStatusBar.setStatusBarMode(mode);
    }

    void applyTextScale(float scale) {
        this.textScale = scale;
        topDateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.0f * textScale);
        topTempView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.0f * textScale);
        applyClockStyle(this.clockStyle);
        heroStatusBar.setTextScale(textScale);
        agendaText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f * textScale);
        noteText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f * textScale);
        mediaTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f * textScale);
        mediaSubtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.6f * textScale);
    }

    void updateDateLunar(String dateStr, String lunar) {
        this.lastDateStr = dateStr == null ? "" : dateStr;
        this.lastLunarStr = lunar == null ? "" : lunar;
        renderDateLunarContent();
    }

    private void renderDateLunarContent() {
        String safeDate = lastDateStr == null ? "" : lastDateStr;
        String safeLunar = (lastLunarStr != null && !lastLunarStr.isEmpty()) ? lastLunarStr : "清风徐来";
        topDateView.setText(safeDate);
        if (clockStyle == CLOCK_EDITORIAL || clockStyle == CLOCK_LOCKSCREEN) {
            dateLunarView.setTextColor(theme.isLight ? 0x9914241D : 0xA8EAE4DE);
            dateLunarView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            dateLunarView.setText(safeLunar);
        } else {
            dateLunarView.setTextColor(theme.isLight ? 0xD9141824 : 0xD9F1F5F9);
            dateLunarView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            SpannableStringBuilder dsb = new SpannableStringBuilder(safeDate);
            dsb.append("   ");
            int lunarStart = dsb.length();
            dsb.append(safeLunar);
            dsb.setSpan(new TypefaceSpan("sans-serif"), lunarStart, dsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            dsb.setSpan(new ForegroundColorSpan(theme.isLight ? 0x99141824 : 0x99F1F5F9),
                    lunarStart, dsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            dateLunarView.setText(dsb);
        }
    }

    void updateMetrics(int batteryPct, boolean charging, float batteryTempC, double ramAvailGb) {
        heroStatusBar.updateMetrics(batteryPct, charging, batteryTempC, ramAvailGb);
    }

    void updateWeather(String summary) {
        this.lastWeatherSummary = summary == null ? "" : summary;
        heroStatusBar.updateWeather(summary);
        renderTopWeatherContent();
    }

    private void renderTopWeatherContent() {
        if (clockStyle != CLOCK_EDITORIAL) {
            topWeatherSeg.setVisibility(View.GONE);
            return;
        }
        String compact = HeroStatusBarView.extractCompactTemp(lastWeatherSummary);
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean isDay = (hour >= 6 && hour < 18);
        topWeatherIcon.setCondition(HeroStatusBarView.parseWeatherCondition(lastWeatherSummary, isDay));
        if (compact.isEmpty()) {
            topTempView.setText("天气");
        } else {
            topTempView.setText(compact);
        }
        topWeatherSeg.setVisibility(View.VISIBLE);
    }

    void updateAgenda(String summary) {
        if (summary == null || summary.trim().isEmpty()) {
            agendaRow.setVisibility(View.GONE);
        } else {
            agendaText.setText(summary.trim());
            agendaRow.setVisibility(View.VISIBLE);
        }
    }

    void updateStickyNote(String note) {
        if (note == null || note.trim().isEmpty()) {
            noteRow.setVisibility(View.GONE);
        } else {
            noteText.setText(note.trim());
            noteRow.setVisibility(View.VISIBLE);
        }
    }

    void updateMedia(Bitmap art, String title, String artist, boolean playing, long posMs, long durMs) {
        if (TextUtils.isEmpty(title)) {
            mediaBar.setVisibility(View.GONE);
            return;
        }
        if (art != null) {
            mediaArtView.setImageBitmap(art);
            mediaArtView.setVisibility(View.VISIBLE);
            mediaArtPlaceholder.setVisibility(View.GONE);
        } else {
            mediaArtView.setImageDrawable(null);
            mediaArtView.setVisibility(View.GONE);
            mediaArtPlaceholder.setVisibility(View.VISIBLE);
        }
        mediaTitleView.setText(title);
        mediaSubtitleView.setText(TextUtils.isEmpty(artist) ? "正在播放" : artist);
        mediaPlayGlyph.setGlyphType(playing ? VectorGlyphView.IC_PAUSE : VectorGlyphView.IC_PLAY);
        if (durMs > 0) {
            long clamped = Math.max(0L, Math.min(posMs, durMs));
            mediaProgressFill.setScaleX(clamped / (float) durMs);
            mediaProgressTrack.setVisibility(View.VISIBLE);
        } else {
            mediaProgressFill.setScaleX(0f);
            mediaProgressTrack.setVisibility(View.GONE);
        }
        mediaBar.setVisibility(View.VISIBLE);
    }

    void clearTransientMediaArt() {
        if (mediaArtView != null) {
            mediaArtView.setImageDrawable(null);
            mediaArtView.setVisibility(View.GONE);
        }
        if (mediaArtPlaceholder != null) {
            mediaArtPlaceholder.setVisibility(View.VISIBLE);
        }
    }

    /** 随搜索过渡进度 0→1 平滑上移淡出，不抢先设 GONE，让动画完整呈现。 */
    void applySearchFadeProgress(float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        contentBox.setAlpha(1f - p);
        contentBox.setTranslationY(-dp(28) * p);
    }

    void resetSearchFade() {
        contentBox.setAlpha(1f);
        contentBox.setTranslationY(0f);
    }

    LinearLayout getWidgetsContainer() {
        return homeWidgetsBox;
    }

    int measureContentHeightWithoutSpacer(int widthPx) {
        if (widthPx <= 0) return contentBox.getHeight();
        contentBox.measure(
                MeasureSpec.makeMeasureSpec(widthPx, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return contentBox.getMeasuredHeight();
    }

    void setGravitySpacerHeight(int px) {
        int clamped = Math.max(dp(10), px);
        ViewGroup.LayoutParams lp = gravitySpacer.getLayoutParams();
        if (lp != null && lp.height != clamped) {
            lp.height = clamped;
            gravitySpacer.setLayoutParams(lp);
        }
    }

    boolean isMediaVisible() {
        return mediaBar.getVisibility() == View.VISIBLE;
    }

    boolean hasPinnedWidgetsVisible() {
        return homeWidgetsBox.getVisibility() == View.VISIBLE && homeWidgetsBox.getChildCount() > 0;
    }
}
