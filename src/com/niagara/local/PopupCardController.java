package com.niagara.local;

import android.app.Activity;
import android.app.Notification;
import android.content.pm.ShortcutInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 原生 Niagara 统一锚点 Pop-up 浮层控制器 (PopupCardController v2.8.0)：
 * - 将应用右滑 Pop-up、应用长按编辑工具条、App Pop-up 关联子应用集合与文件夹 Pop-up 统一为同一视觉语言；
 * - 全面采用自绘线性矢量图标，彻底淘汰满屏 Emoji 三列大抽屉；
 * - Android 12+ 展开浮层自动启用原生 RenderEffect 背景模糊，快捷回复弹出软键盘时卡片自动上移避让；
 * - 文件夹头部支持编辑应用（含去重）、重命名、内部排序、切换「点击直开首项 / 点开浮层」与删除。
 */
final class PopupCardController {

    interface Host {
        Activity getActivity();
        FrameLayout getWorkspaceRoot();
        View[] getBlurTargets();
        AuroraTheme getThemeObj();
        Typeface getTypeface();
        float getDp();
        float sp(float size);
        int getTopInsetPx();
        int getNavBottomPx();
        Drawable getAppIcon(MainActivity.AppEntry app);
        View findRowIconView(View rowView);
        boolean isFavorite(MainActivity.AppEntry app);
        boolean isInlineNotifEnabled();
        boolean isVirtualSettingsApp(MainActivity.AppEntry app);
        List<ShortcutInfo> queryPopupShortcuts(MainActivity.AppEntry app);
        Drawable loadShortcutIcon(ShortcutInfo sc);
        void startPopupShortcut(ShortcutInfo sc, MainActivity.AppEntry app);
        void launchApp(MainActivity.AppEntry app, View sourceView);
        void launchAppOrNotification(MainActivity.AppEntry app, View sourceView);
        void onPopupVisibilityChanged(boolean visible);
        void toggleFavorite(MainActivity.AppEntry app);
        void openRenameApp(MainActivity.AppEntry app);
        void openCustomAppIcon(MainActivity.AppEntry app);
        void openAppDetails(MainActivity.AppEntry app);
        void hideApp(MainActivity.AppEntry app);
        void uninstallApp(MainActivity.AppEntry app);
        void openAddAppToFolder(MainActivity.AppEntry app);
        void openControlCenter();
        void hideSoftKeyboard();
        List<MainActivity.AppEntry> getAppPopupChildren(MainActivity.AppEntry parent);
        void openEditAppPopupChildren(MainActivity.AppEntry parent);
        void removeAppPopupChild(MainActivity.AppEntry parent, MainActivity.AppEntry child);
        JSONObject getFolderJson(int folderIdx);
        MainActivity.AppEntry findAppByKey(String idKey);
        void openEditFolderApps(int folderIdx);
        void openRenameFolder(int folderIdx);
        void openReorderFolderApps(int folderIdx);
        boolean toggleFolderTapLaunchFirst(int folderIdx);
        void deleteFolder(int folderIdx);
        WidgetHostHelper.PinnedWidget getPopupWidget(String ownerKey);
        View createPopupWidgetView(WidgetHostHelper.PinnedWidget pw, int widthPx, Runnable onLongPress);
        void openBindPopupWidget(String ownerKey, String ownerLabel);
        void openManagePopupWidget(String ownerKey, String ownerLabel, WidgetHostHelper.PinnedWidget pw);
        void openFolderIconPicker(int folderIdx);
        void enterHomeReorderMode();
        void pinShortcutToHome(ShortcutInfo sc, MainActivity.AppEntry owner);
        void addShortcutToFolder(ShortcutInfo sc, MainActivity.AppEntry owner);
        void removeShortcutFromHome(String scToken);
        void addShortcutTokenToFolder(String scToken);
        ShortcutInfo resolveShortcutToken(String scToken);
        MainActivity.AppEntry resolveShortcutOwner(String scToken);
        void startShortcutToken(String scToken);
    }

    private final Host host;
    private FrameLayout activeScrim;
    private ScrollView activeCard;
    private int touchSlopPx = 0;

    PopupCardController(Host host) {
        this.host = host;
    }

    boolean isShowing() {
        return activeScrim != null;
    }

    void dismiss(boolean animate) {
        final FrameLayout scrim = activeScrim;
        final ScrollView card = activeCard;
        if (scrim == null) return;
        activeScrim = null;
        activeCard = null;
        applyBackdropBlur(false);
        host.onPopupVisibilityChanged(false);
        host.hideSoftKeyboard();
        final Runnable remove = () -> {
            if (card != null) card.setLayerType(View.LAYER_TYPE_NONE, null);
            ViewGroup p = (ViewGroup) scrim.getParent();
            if (p != null) p.removeView(scrim);
        };
        if (animate) {
            if (card != null) {
                card.setLayerType(View.LAYER_TYPE_HARDWARE, null);
                card.animate().alpha(0f).scaleX(0.91f).scaleY(0.91f).translationX(-dp(10))
                        .setDuration(145)
                        .setInterpolator(new PathInterpolator(0.4f, 0f, 1f, 1f))
                        .start();
            }
            scrim.animate().alpha(0f).setDuration(145).withEndAction(remove).start();
        } else {
            scrim.animate().cancel();
            if (card != null) card.animate().cancel();
            remove.run();
        }
    }

    private void applyBackdropBlur(boolean enable) {
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            float radius = 12f * host.getDp();
            android.graphics.RenderEffect fx = enable
                    ? android.graphics.RenderEffect.createBlurEffect(
                            radius, radius, android.graphics.Shader.TileMode.CLAMP)
                    : null;
            View[] targets = host.getBlurTargets();
            if (targets != null) {
                for (View v : targets) {
                    if (v != null) v.setRenderEffect(fx);
                }
            }
        } catch (Throwable ignored) {}
    }

    private int dp(float v) {
        return Math.round(v * host.getDp());
    }

    private TextView makeText(String s, float spSize, int color, boolean bold) {
        Activity act = host.getActivity();
        TextView tv = new TextView(act);
        tv.setText(s);
        tv.setTextColor(color);
        Typeface tf = host.getTypeface();
        tv.setTypeface(bold ? Typeface.create(tf, Typeface.BOLD) : tf);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, host.sp(spSize));
        return tv;
    }

    private GradientDrawable popupCardBackground() {
        AuroraTheme theme = host.getThemeObj();
        GradientDrawable g = new GradientDrawable();
        g.setColor(theme.isLight ? 0xEEF4F6F9 : 0xEB181B22);
        g.setCornerRadius(dp(20));
        g.setStroke(Math.max(1, Math.round(0.6f * host.getDp())), theme.isLight ? 0x80FFFFFF : 0x28FFFFFF);
        return g;
    }

    /**
     * 展示应用统一锚点 Pop-up 浮层。
     * @param showFullTools true 时默认展开线性矢量编辑工具条（长按入口），false 时默认折叠（右滑入口，点 ⋯ 原地展开）。
     */
    void showAppPopup(final View anchorView, final MainActivity.AppEntry app, final boolean showFullTools) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        if (app == null || anchorView == null || root == null) return;
        if (host.isVirtualSettingsApp(app)) {
            host.openControlCenter();
            return;
        }
        dismiss(false);

        final AuroraTheme theme = host.getThemeObj();
        final String pkg = app.component != null ? app.component.getPackageName() : "";

        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(10));

        final ScrollView card = new ScrollView(act);
        final Runnable[] relayoutCard = new Runnable[1];

        // 1. 头部：图标 + 名称（点开主应用） + 紧凑线性矢量按钮（常用 / 集合 / 展开工具条）
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(0, 0, 0, dp(4));

        LinearLayout titleTap = new LinearLayout(act);
        titleTap.setOrientation(LinearLayout.HORIZONTAL);
        titleTap.setGravity(Gravity.CENTER_VERTICAL);
        ImageView hIcon = new ImageView(act);
        hIcon.setImageDrawable(host.getAppIcon(app));
        LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        hiLp.rightMargin = dp(10);
        titleTap.addView(hIcon, hiLp);

        TextView hTitle = makeText(app.label, 15.2f, theme.textPrimary, true);
        hTitle.setSingleLine(true);
        hTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleTap.addView(hTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleTap.setOnClickListener(v -> {
            dismiss(true);
            host.launchApp(app, anchorView);
        });
        hdr.addView(titleTap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final boolean isFav = host.isFavorite(app);
        hdr.addView(makeHeaderIconBtn(isFav ? VectorGlyphView.IC_STAR_FILLED : VectorGlyphView.IC_STAR,
                isFav ? theme.accent : theme.textSecondary, () -> {
                    dismiss(true);
                    host.toggleFavorite(app);
                }));
        hdr.addView(makeHeaderIconBtn(VectorGlyphView.IC_PLUS, theme.textSecondary, () -> {
            dismiss(false);
            host.openEditAppPopupChildren(app);
        }));

        final LinearLayout toolsPanel = buildAppEditToolbar(app);
        toolsPanel.setVisibility(showFullTools ? View.VISIBLE : View.GONE);

        final FrameLayout moreToggleBtn = makeHeaderIconBtn(VectorGlyphView.IC_MORE,
                showFullTools ? theme.accent : theme.textSecondary, null);
        moreToggleBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            toggleToolsPanelAnimated(toolsPanel, moreToggleBtn.getChildAt(0), relayoutCard[0], theme);
        });
        hdr.addView(moreToggleBtn);
        content.addView(hdr);

        // 1.5 可折叠线性矢量编辑工具条
        content.addView(toolsPanel);

        // 2. 未读通知区（至多 5 条，支持分身独立隔离与直达会话）
        final List<NotificationHubService.NotifItem> notifs = NotificationHubService.getAllForApp(pkg, app.user);
        if (!notifs.isEmpty()) {
            LinearLayout nHdr = buildSectionHeader(VectorGlyphView.IC_BELL, "未读通知 " + notifs.size(),
                    "全部清除", () -> {
                        int cleared = NotificationHubService.cancelAllForApp(pkg, app.user);
                        Toast.makeText(act, cleared > 0 ? "已清除全部通知" : "没有可清除的通知", Toast.LENGTH_SHORT).show();
                        dismiss(true);
                    });
            content.addView(nHdr);

            int shown = 0;
            for (NotificationHubService.NotifItem n : notifs) {
                if (shown++ >= 5) break;
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = dp(5);
                content.addView(buildPopupNotifRow(n, app), rlp);
            }
        }

        // 3. App Pop-up 关联子应用集合
        final List<MainActivity.AppEntry> popupChildren = host.getAppPopupChildren(app);
        if (!popupChildren.isEmpty()) {
            content.addView(buildSectionHeader(VectorGlyphView.IC_LAYERS, "关联集合", "管理", () -> {
                dismiss(false);
                host.openEditAppPopupChildren(app);
            }));
            for (final MainActivity.AppEntry child : popupChildren) {
                content.addView(buildMemberAppRow(child, v -> {
                    dismiss(true);
                    host.launchAppOrNotification(child, v);
                }, v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    host.removeAppPopupChild(app, child);
                    Toast.makeText(act, "已从「" + app.label + "」集合移出：" + child.label, Toast.LENGTH_SHORT).show();
                    showAppPopup(anchorView, app, showFullTools);
                    return true;
                }));
            }
        }

        // 3.5 Pop-up 内嵌可折叠微件
        final WidgetHostHelper.PinnedWidget appWidget = host.getPopupWidget(app.idKey);
        if (appWidget != null) {
            content.addView(buildSectionHeader(VectorGlyphView.IC_WIDGET, "内嵌微件", "管理", () -> {
                dismiss(false);
                host.openManagePopupWidget(app.idKey, app.label, appWidget);
            }));
            View wv = host.createPopupWidgetView(appWidget, dp(292), () -> {
                dismiss(false);
                host.openManagePopupWidget(app.idKey, app.label, appWidget);
            });
            if (wv != null) {
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                wlp.topMargin = dp(4);
                content.addView(wv, wlp);
            }
        }

        // 4. 原生动态快捷方式（至多 4 个，长按可固定到首页或加入文件夹）
        final List<ShortcutInfo> shortcuts = host.queryPopupShortcuts(app);
        if (!shortcuts.isEmpty()) {
            content.addView(buildSectionHeader(VectorGlyphView.IC_SHORTCUT, "快捷方式（长按可固定）", null, null));
            for (final ShortcutInfo sc : shortcuts) {
                LinearLayout sRow = new LinearLayout(act);
                sRow.setOrientation(LinearLayout.HORIZONTAL);
                sRow.setGravity(Gravity.CENTER_VERTICAL);
                sRow.setPadding(dp(2), dp(7), dp(4), dp(7));
                Drawable sIcon = host.loadShortcutIcon(sc);
                if (sIcon != null) {
                    ImageView siv = new ImageView(act);
                    siv.setImageDrawable(sIcon);
                    LinearLayout.LayoutParams silp = new LinearLayout.LayoutParams(dp(22), dp(22));
                    silp.rightMargin = dp(10);
                    sRow.addView(siv, silp);
                }
                TextView sLabel = makeText(String.valueOf(sc.getShortLabel()), 13.4f, theme.textPrimary, false);
                sLabel.setSingleLine(true);
                sLabel.setEllipsize(TextUtils.TruncateAt.END);
                sRow.addView(sLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                sRow.setOnClickListener(v -> {
                    dismiss(true);
                    host.startPopupShortcut(sc, app);
                });
                sRow.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    showShortcutPinChoiceCard(sRow, sc, app);
                    return true;
                });
                content.addView(sRow);
            }
        }

        // 5. 空集合轻量引导（仅在无通知、无子应用、无快捷方式、无微件且未展开编辑栏时呈现）
        if (notifs.isEmpty() && popupChildren.isEmpty() && shortcuts.isEmpty() && appWidget == null && !showFullTools) {
            LinearLayout addRow = new LinearLayout(act);
            addRow.setOrientation(LinearLayout.HORIZONTAL);
            addRow.setGravity(Gravity.CENTER_VERTICAL);
            addRow.setBackground(theme.subtleGhostPill(host.getDp(), 12));
            addRow.setPadding(dp(10), dp(8), dp(10), dp(8));
            VectorGlyphView plusIc = new VectorGlyphView(act, VectorGlyphView.IC_PLUS, theme.accent, host.getDp());
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(14), dp(14));
            plp.rightMargin = dp(8);
            addRow.addView(plusIc, plp);
            TextView hint = makeText("添加关联子应用到 Pop-up 集合", 12.2f, theme.textSecondary, false);
            hint.setSingleLine(true);
            hint.setEllipsize(TextUtils.TruncateAt.END);
            addRow.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            addRow.setOnClickListener(v -> {
                dismiss(false);
                host.openEditAppPopupChildren(app);
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = dp(6);
            content.addView(addRow, alp);
        }

        presentAnchoredCard(anchorView, card, content, true, relayoutCard);
    }

    /**
     * 展示原生 Niagara 风格文件夹锚点 Pop-up 浮层（点击 / 右滑 / 长按统一体系）。
     */
    void showFolderPopup(final View anchorView, final int folderIdx, final boolean showEditTools) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        final JSONObject fo = host.getFolderJson(folderIdx);
        if (fo == null || anchorView == null || root == null) return;
        dismiss(false);

        final AuroraTheme theme = host.getThemeObj();
        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(10));

        final ScrollView card = new ScrollView(act);
        final Runnable[] relayoutCard = new Runnable[1];

        // 头部：文件夹名称 + 快速添加应用 + 展开文件夹工具条
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(0, 0, 0, dp(4));

        VectorGlyphView fIcon = new VectorGlyphView(act, VectorGlyphView.IC_FOLDER, theme.accent, host.getDp());
        LinearLayout.LayoutParams fiLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        fiLp.rightMargin = dp(8);
        hdr.addView(fIcon, fiLp);

        TextView title = makeText(fo.optString("name", "文件夹"), 15.2f, theme.textPrimary, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        hdr.addView(makeHeaderIconBtn(VectorGlyphView.IC_PLUS, theme.textSecondary, () -> {
            dismiss(false);
            host.openEditFolderApps(folderIdx);
        }));

        final LinearLayout folderTools = buildFolderEditToolbar(folderIdx, fo.optBoolean("tapLaunchFirst", false));
        folderTools.setVisibility(showEditTools ? View.VISIBLE : View.GONE);

        final FrameLayout moreBtn = makeHeaderIconBtn(VectorGlyphView.IC_MORE,
                showEditTools ? theme.accent : theme.textSecondary, null);
        moreBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            toggleToolsPanelAnimated(folderTools, moreBtn.getChildAt(0), relayoutCard[0], theme);
        });
        hdr.addView(moreBtn);
        content.addView(hdr);

        content.addView(folderTools);

        final String folderId = fo.optString("id", "");
        final String folderOwnerKey = folderId.isEmpty() ? ("folder_idx:" + folderIdx) : ("folder:" + folderId);
        final String folderName = fo.optString("name", "文件夹");
        final WidgetHostHelper.PinnedWidget folderWidget = host.getPopupWidget(folderOwnerKey);
        if (folderWidget != null) {
            content.addView(buildSectionHeader(VectorGlyphView.IC_WIDGET, "内嵌微件", "管理", () -> {
                dismiss(false);
                host.openManagePopupWidget(folderOwnerKey, folderName, folderWidget);
            }));
            View fwv = host.createPopupWidgetView(folderWidget, dp(292), () -> {
                dismiss(false);
                host.openManagePopupWidget(folderOwnerKey, folderName, folderWidget);
            });
            if (fwv != null) {
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                wlp.topMargin = dp(4);
                content.addView(fwv, wlp);
            }
        }

        JSONArray apps = fo.optJSONArray("apps");
        int count = 0;
        if (apps != null) {
            for (int i = 0; i < apps.length(); i++) {
                final String tok = apps.optString(i);
                if (HomeSlotStore.isShortcutSlot(tok)) {
                    final ShortcutInfo sc = host.resolveShortcutToken(tok);
                    final MainActivity.AppEntry owner = host.resolveShortcutOwner(tok);
                    if (sc != null) {
                        count++;
                        content.addView(buildShortcutMemberRow(sc, owner, v -> {
                            dismiss(true);
                            host.startShortcutToken(tok);
                        }));
                    }
                    continue;
                }
                final MainActivity.AppEntry member = host.findAppByKey(tok);
                if (member == null) continue;
                count++;
                content.addView(buildMemberAppRow(member, v -> {
                    dismiss(true);
                    host.launchAppOrNotification(member, v);
                }, v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    showAppPopup(anchorView, member, true);
                    return true;
                }));
            }
        }
        if (count == 0 && folderWidget == null) {
            TextView empty = makeText("文件夹为空，点右上角 + 选择应用", 12.4f, theme.textSecondary, false);
            empty.setPadding(dp(2), dp(10), dp(2), dp(8));
            content.addView(empty);
        }

        presentAnchoredCard(anchorView, card, content, false, relayoutCard);
    }

    private LinearLayout buildShortcutMemberRow(ShortcutInfo sc, MainActivity.AppEntry owner, View.OnClickListener onClick) {
        Activity act = host.getActivity();
        AuroraTheme theme = host.getThemeObj();
        LinearLayout sRow = new LinearLayout(act);
        sRow.setOrientation(LinearLayout.HORIZONTAL);
        sRow.setGravity(Gravity.CENTER_VERTICAL);
        sRow.setPadding(dp(2), dp(7), dp(4), dp(7));
        Drawable d = host.loadShortcutIcon(sc);
        if (d == null && owner != null) d = host.getAppIcon(owner);
        if (d != null) {
            ImageView iv = new ImageView(act);
            iv.setImageDrawable(d);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(28), dp(28));
            ilp.rightMargin = dp(11);
            sRow.addView(iv, ilp);
        }
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        CharSequence sl = sc.getShortLabel();
        TextView nameTv = makeText(sl != null ? sl.toString() : sc.getId(), 14.0f, theme.textPrimary, false);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nameTv);
        if (owner != null) {
            TextView sub = makeText(owner.label + " · 快捷方式", 11.0f, theme.textSecondary, false);
            sub.setSingleLine(true);
            col.addView(sub);
        }
        sRow.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (onClick != null) sRow.setOnClickListener(onClick);
        return sRow;
    }

    private void showShortcutPinChoiceCard(final View anchorView, final ShortcutInfo sc, final MainActivity.AppEntry owner) {
        final Activity act = host.getActivity();
        final AuroraTheme theme = host.getThemeObj();
        dismiss(false);
        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(12));
        CharSequence sl = sc.getShortLabel();
        content.addView(makeText(sl != null ? sl.toString() : "快捷方式", 15f, theme.textPrimary, true));
        TextView tip = makeText("选择固定位置", 11.8f, theme.textSecondary, false);
        tip.setPadding(0, dp(2), 0, dp(8));
        content.addView(tip);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(makeToolCell(VectorGlyphView.IC_HOME, "固定到首页", theme.accent, () -> {
            dismiss(true);
            host.pinShortcutToHome(sc, owner);
        }));
        row.addView(makeToolCell(VectorGlyphView.IC_FOLDER, "加入文件夹", theme.textPrimary, () -> {
            dismiss(false);
            host.addShortcutToFolder(sc, owner);
        }));
        content.addView(row);

        final ScrollView card = new ScrollView(act);
        presentAnchoredCard(anchorView, card, content, false, null);
    }

    void showPinnedShortcutPopup(final View anchorView, final String scToken, final ShortcutInfo sc, final MainActivity.AppEntry owner) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        if (anchorView == null || root == null) return;
        dismiss(false);

        final AuroraTheme theme = host.getThemeObj();
        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        Drawable iconD = sc != null ? host.loadShortcutIcon(sc) : null;
        if (iconD == null && owner != null) iconD = host.getAppIcon(owner);
        if (iconD != null) {
            ImageView iv = new ImageView(act);
            iv.setImageDrawable(iconD);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(28), dp(28));
            ilp.rightMargin = dp(10);
            hdr.addView(iv, ilp);
        }
        String label = sc != null && sc.getShortLabel() != null ? sc.getShortLabel().toString() : "快捷方式";
        TextView title = makeText(label, 15.0f, theme.textPrimary, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hdr.setOnClickListener(v -> {
            dismiss(true);
            host.startShortcutToken(scToken);
        });
        content.addView(hdr);

        LinearLayout tools = new LinearLayout(act);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setBackground(theme.subtleGhostPill(host.getDp(), 14));
        tools.setPadding(dp(6), dp(8), dp(6), dp(6));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(8);
        tools.addView(makeToolCell(VectorGlyphView.IC_SHORTCUT, "立即打开", theme.accent, () -> {
            dismiss(true);
            host.startShortcutToken(scToken);
        }));
        tools.addView(makeToolCell(VectorGlyphView.IC_FOLDER, "进文件夹", theme.textPrimary, () -> {
            dismiss(false);
            host.addShortcutTokenToFolder(scToken);
        }));
        tools.addView(makeToolCell(VectorGlyphView.IC_SORT, "首页排序", theme.textPrimary, () -> {
            dismiss(true);
            host.enterHomeReorderMode();
        }));
        tools.addView(makeToolCell(VectorGlyphView.IC_TRASH, "移出首页", 0xFFEF4444, () -> {
            dismiss(true);
            host.removeShortcutFromHome(scToken);
        }));
        content.addView(tools, tlp);

        final ScrollView card = new ScrollView(act);
        presentAnchoredCard(anchorView, card, content, true, null);
    }

    private LinearLayout buildAppEditToolbar(final MainActivity.AppEntry app) {
        Activity act = host.getActivity();
        AuroraTheme theme = host.getThemeObj();
        LinearLayout panel = new LinearLayout(act);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(theme.subtleGhostPill(host.getDp(), 14));
        panel.setPadding(dp(6), dp(8), dp(6), dp(6));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(4);
        plp.bottomMargin = dp(6);
        panel.setLayoutParams(plp);

        LinearLayout row1 = new LinearLayout(act);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(makeToolCell(VectorGlyphView.IC_EDIT, "重命名", theme.textPrimary, () -> {
            dismiss(false);
            host.openRenameApp(app);
        }));
        row1.addView(makeToolCell(VectorGlyphView.IC_SHAPES, "换图标", theme.textPrimary, () -> {
            dismiss(false);
            host.openCustomAppIcon(app);
        }));
        row1.addView(makeToolCell(VectorGlyphView.IC_FOLDER, "进文件夹", theme.textPrimary, () -> {
            dismiss(false);
            host.openAddAppToFolder(app);
        }));
        row1.addView(makeToolCell(VectorGlyphView.IC_SORT, "首页排序", theme.textPrimary, () -> {
            dismiss(true);
            host.enterHomeReorderMode();
        }));
        panel.addView(row1);

        final WidgetHostHelper.PinnedWidget existingPw = host.getPopupWidget(app.idKey);
        LinearLayout row2 = new LinearLayout(act);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(4);
        row2.addView(makeToolCell(VectorGlyphView.IC_WIDGET, existingPw != null ? "管微件" : "微件",
                existingPw != null ? theme.accent : theme.textPrimary, () -> {
            dismiss(false);
            if (existingPw != null) host.openManagePopupWidget(app.idKey, app.label, existingPw);
            else host.openBindPopupWidget(app.idKey, app.label);
        }));
        row2.addView(makeToolCell(VectorGlyphView.IC_INFO, "详情", theme.textPrimary, () -> {
            dismiss(true);
            host.openAppDetails(app);
        }));
        row2.addView(makeToolCell(VectorGlyphView.IC_EYE_OFF, "隐藏", theme.textPrimary, () -> {
            dismiss(true);
            host.hideApp(app);
        }));
        row2.addView(makeToolCell(VectorGlyphView.IC_TRASH, "卸载", 0xFFEF4444, () -> {
            dismiss(true);
            host.uninstallApp(app);
        }));
        panel.addView(row2, r2lp);

        return panel;
    }

    private LinearLayout buildFolderEditToolbar(final int folderIdx, final boolean initialTapLaunchFirst) {
        Activity act = host.getActivity();
        AuroraTheme theme = host.getThemeObj();
        JSONObject fo = host.getFolderJson(folderIdx);
        final String folderId = fo != null ? fo.optString("id", "") : "";
        final String folderOwnerKey = folderId.isEmpty() ? ("folder_idx:" + folderIdx) : ("folder:" + folderId);
        final String folderName = fo != null ? fo.optString("name", "文件夹") : "文件夹";
        final WidgetHostHelper.PinnedWidget existingPw = host.getPopupWidget(folderOwnerKey);

        LinearLayout panel = new LinearLayout(act);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(theme.subtleGhostPill(host.getDp(), 14));
        panel.setPadding(dp(4), dp(8), dp(4), dp(6));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(4);
        plp.bottomMargin = dp(6);
        panel.setLayoutParams(plp);

        LinearLayout row1 = new LinearLayout(act);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(makeToolCell(VectorGlyphView.IC_EDIT, "重命名", theme.textPrimary, () -> {
            dismiss(false);
            host.openRenameFolder(folderIdx);
        }));
        row1.addView(makeToolCell(VectorGlyphView.IC_SHAPES, "换图标", theme.textPrimary, () -> {
            dismiss(false);
            host.openFolderIconPicker(folderIdx);
        }));
        row1.addView(makeToolCell(VectorGlyphView.IC_SORT, "内部排序", theme.textPrimary, () -> {
            dismiss(false);
            host.openReorderFolderApps(folderIdx);
        }));
        row1.addView(makeToolCell(VectorGlyphView.IC_HOME, "首页排序", theme.textPrimary, () -> {
            dismiss(true);
            host.enterHomeReorderMode();
        }));
        panel.addView(row1);

        LinearLayout row2 = new LinearLayout(act);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(4);

        row2.addView(makeToolCell(VectorGlyphView.IC_WIDGET, existingPw != null ? "管微件" : "微件",
                existingPw != null ? theme.accent : theme.textPrimary, () -> {
            dismiss(false);
            if (existingPw != null) host.openManagePopupWidget(folderOwnerKey, folderName, existingPw);
            else host.openBindPopupWidget(folderOwnerKey, folderName);
        }));

        final boolean[] tapFirst = new boolean[]{initialTapLaunchFirst};
        final LinearLayout tapModeCell = makeToolCell(VectorGlyphView.IC_SHORTCUT,
                tapFirst[0] ? "直开首项" : "点开浮层",
                tapFirst[0] ? theme.accent : theme.textPrimary, null);
        tapModeCell.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            tapFirst[0] = host.toggleFolderTapLaunchFirst(folderIdx);
            VectorGlyphView gv = (VectorGlyphView) tapModeCell.getChildAt(0);
            TextView tv = (TextView) tapModeCell.getChildAt(1);
            int c = tapFirst[0] ? theme.accent : theme.textPrimary;
            gv.setColor(c);
            tv.setText(tapFirst[0] ? "直开首项" : "点开浮层");
            tv.setTextColor(c);
            Toast.makeText(act, tapFirst[0]
                    ? "已切换：轻点直开首个应用，右滑展开文件夹"
                    : "已切换：轻点与右滑均展开文件夹", Toast.LENGTH_SHORT).show();
        });
        row2.addView(tapModeCell);

        row2.addView(makeToolCell(VectorGlyphView.IC_TRASH, "删除", 0xFFEF4444, () -> {
            dismiss(true);
            host.deleteFolder(folderIdx);
        }));
        panel.addView(row2, r2lp);
        return panel;
    }

    private FrameLayout makeHeaderIconBtn(int glyphType, int color, final Runnable onClick) {
        Activity act = host.getActivity();
        FrameLayout wrap = new FrameLayout(act);
        VectorGlyphView gv = new VectorGlyphView(act, glyphType, color, host.getDp());
        wrap.addView(gv, new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        wrap.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        if (onClick != null) {
            wrap.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                onClick.run();
            });
        }
        return wrap;
    }

    private LinearLayout makeToolCell(int glyphType, String label, int color, final Runnable onClick) {
        Activity act = host.getActivity();
        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(5), dp(2), dp(5));

        VectorGlyphView gv = new VectorGlyphView(act, glyphType, color, host.getDp());
        cell.addView(gv, new LinearLayout.LayoutParams(dp(17), dp(17)));

        TextView tv = makeText(label, 10.6f, color, false);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(0, dp(4), 0, 0);
        cell.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cell.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.92f).scaleY(0.92f).alpha(0.72f).setDuration(65).start();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(110).start();
            }
            return false;
        });
        if (onClick != null) {
            cell.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                onClick.run();
            });
        }
        return cell;
    }

    private LinearLayout buildSectionHeader(int glyphType, String title, String trailingAction, final Runnable onTrailing) {
        Activity act = host.getActivity();
        AuroraTheme theme = host.getThemeObj();
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(9), dp(2), dp(3));

        VectorGlyphView gv = new VectorGlyphView(act, glyphType, theme.accent, host.getDp());
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(13), dp(13));
        glp.rightMargin = dp(6);
        row.addView(gv, glp);

        TextView tv = makeText(title, 11.6f, theme.accent, true);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (trailingAction != null && onTrailing != null) {
            TextView actTv = makeText(trailingAction, 11.4f, theme.textSecondary, true);
            actTv.setPadding(dp(8), dp(2), dp(2), dp(2));
            actTv.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                onTrailing.run();
            });
            row.addView(actTv);
        }
        return row;
    }

    private LinearLayout buildMemberAppRow(final MainActivity.AppEntry a,
                                           View.OnClickListener onClick,
                                           View.OnLongClickListener onLongClick) {
        Activity act = host.getActivity();
        AuroraTheme theme = host.getThemeObj();
        LinearLayout aRow = new LinearLayout(act);
        aRow.setOrientation(LinearLayout.HORIZONTAL);
        aRow.setGravity(Gravity.CENTER_VERTICAL);
        aRow.setPadding(dp(2), dp(7), dp(4), dp(7));

        ImageView aiv = new ImageView(act);
        aiv.setImageDrawable(host.getAppIcon(a));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(30), dp(30));
        ilp.rightMargin = dp(11);
        aRow.addView(aiv, ilp);

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView nameTv = makeText(a.label, 14.0f, theme.textPrimary, false);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(nameTv);

        String pkg = a.component != null ? a.component.getPackageName() : "";
        NotificationHubService.NotifItem notif = host.isInlineNotifEnabled()
                ? NotificationHubService.getLatestForApp(pkg, a.user) : null;
        if (notif != null) {
            boolean isPrivate = NotificationHubService.isPackagePrivate(act, pkg);
            String preview = isPrivate
                    ? NotificationSummaryManager.maskIfPrivate(pkg, java.util.Collections.singleton(pkg), notif.title, notif.text, 1)
                    : ((notif.title.isEmpty() ? "" : notif.title + "：") + notif.text);
            TextView subTv = makeText(preview, 11.3f, theme.textSecondary, false);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(subTv);
        }
        aRow.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (notif == null && NotificationHubService.hasUnreadForApp(pkg, a.user)) {
            View dot = new View(act);
            GradientDrawable dbg = new GradientDrawable();
            dbg.setShape(GradientDrawable.OVAL);
            dbg.setColor(theme.accent);
            dot.setBackground(dbg);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(6), dp(6));
            dlp.leftMargin = dp(8);
            aRow.addView(dot, dlp);
        }

        if (onClick != null) aRow.setOnClickListener(onClick);
        if (onLongClick != null) aRow.setOnLongClickListener(onLongClick);
        return aRow;
    }

    /** 单条通知微卡片：标题/摘要/相对时间、矢量 × 与右滑清除、常规动作胶囊、内联快捷回复与深度跳转。 */
    private View buildPopupNotifRow(final NotificationHubService.NotifItem n, final MainActivity.AppEntry ownerApp) {
        final Activity act = host.getActivity();
        final AuroraTheme theme = host.getThemeObj();
        final String ownerPkg = (ownerApp != null && ownerApp.component != null) ? ownerApp.component.getPackageName() : n.pkg;
        final boolean isPrivate = NotificationHubService.isPackagePrivate(act, ownerPkg);
        final LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackground(theme.subtleGhostPill(host.getDp(), 14));
        row.setPadding(dp(11), dp(8), dp(8), dp(8));

        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        if (isPrivate) {
            TextView t = makeText("隐私通知内容已脱敏", 12.6f, theme.textPrimary, true);
            col.addView(t);
            TextView b = makeText("轻点进入应用查看详情", 11.6f, theme.textSecondary, false);
            col.addView(b);
        } else {
            if (n.title != null && !n.title.isEmpty()) {
                TextView t = makeText(n.title, 12.8f, theme.textPrimary, true);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(t);
            }
            if (n.text != null && !n.text.isEmpty()) {
                TextView t = makeText(n.text, 12.2f, theme.textPrimary, false);
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(t);
            }
        }
        col.addView(makeText(NotificationHubService.formatRelativeTime(n.postTime), 10.6f, theme.textSecondary, false));
        top.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (n.isClearable) {
            FrameLayout xBtn = makeHeaderIconBtn(VectorGlyphView.IC_CLOSE, theme.textSecondary,
                    () -> dismissPopupNotifRow(row, n));
            top.addView(xBtn);
        }
        row.addView(top);

        if (!isPrivate && n.plainActions != null && !n.plainActions.isEmpty()) {
            LinearLayout caps = new LinearLayout(act);
            caps.setOrientation(LinearLayout.HORIZONTAL);
            caps.setPadding(0, dp(6), 0, 0);
            for (final Notification.Action nAct : n.plainActions) {
                TextView cap = makeText(String.valueOf(nAct.title), 11.6f, theme.accent, true);
                cap.setBackground(theme.accentGlowPill(host.getDp(), 12));
                cap.setPadding(dp(10), dp(4), dp(10), dp(4));
                cap.setSingleLine(true);
                cap.setEllipsize(TextUtils.TruncateAt.END);
                cap.setOnClickListener(v -> {
                    boolean ok = NotificationHubService.sendPendingIntentCompat(act, nAct.actionIntent, null, v);
                    Toast.makeText(act, ok ? ("已执行：" + nAct.title) : "操作已失效", Toast.LENGTH_SHORT).show();
                    dismiss(true);
                });
                LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                capLp.rightMargin = dp(6);
                caps.addView(cap, capLp);
            }
            row.addView(caps);
        }

        if (!isPrivate && NotificationHubService.getQuickReplyAction(n) != null) {
            LinearLayout replyRow = new LinearLayout(act);
            replyRow.setOrientation(LinearLayout.HORIZONTAL);
            replyRow.setGravity(Gravity.CENTER_VERTICAL);
            replyRow.setPadding(0, dp(4), 0, 0);
            final EditText replyIn = new EditText(act);
            replyIn.setHint("直接回复…");
            replyIn.setTextColor(theme.textPrimary);
            replyIn.setHintTextColor((theme.textSecondary & 0x00FFFFFF) | 0x88000000);
            replyIn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            replyIn.setSingleLine(true);
            replyIn.setImeOptions(EditorInfo.IME_ACTION_SEND);
            replyIn.setBackground(null);
            replyIn.setPadding(0, dp(4), dp(6), dp(4));
            replyRow.addView(replyIn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView send = makeText("发送", 12.5f, theme.accent, true);
            send.setPadding(dp(8), dp(4), dp(6), dp(4));
            final Runnable sendAction = () -> {
                String msg = replyIn.getText().toString().trim();
                if (msg.isEmpty()) return;
                if (NotificationHubService.sendQuickReply(act, n, msg)) {
                    Toast.makeText(act, "已发送回复", Toast.LENGTH_SHORT).show();
                    dismiss(true);
                } else {
                    Toast.makeText(act, "回复失败，请进入应用回复", Toast.LENGTH_SHORT).show();
                }
            };
            replyIn.setOnEditorActionListener((v, actionId, event) -> {
                boolean submit = actionId == EditorInfo.IME_ACTION_SEND
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
                if (submit) {
                    sendAction.run();
                    return true;
                }
                return false;
            });
            send.setOnClickListener(v -> sendAction.run());
            replyRow.addView(send);
            row.addView(replyRow);
        }

        row.setOnClickListener(v -> {
            dismiss(true);
            boolean opened = NotificationHubService.openNotificationItem(act, n, v);
            if (!opened && ownerApp != null) {
                host.launchApp(ownerApp, v);
            }
        });
        if (n.isClearable) attachSwipeToDismiss(row, n);
        return row;
    }

    private void dismissPopupNotifRow(final View row, NotificationHubService.NotifItem n) {
        if (!NotificationHubService.dismissNotification(n.key)) {
            Toast.makeText(host.getActivity(), "无法清除该通知", Toast.LENGTH_SHORT).show();
            row.animate().translationX(0f).alpha(1f).setDuration(160).start();
            return;
        }
        row.animate().translationX(row.getWidth()).alpha(0f).setDuration(160).withEndAction(() -> {
            ViewGroup p = (ViewGroup) row.getParent();
            if (p != null) p.removeView(row);
        }).start();
    }

    private void attachSwipeToDismiss(final View row, final NotificationHubService.NotifItem n) {
        final float[] down = new float[2];
        final boolean[] swiping = new boolean[1];
        row.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                down[0] = e.getRawX();
                down[1] = e.getRawY();
                swiping[0] = false;
                return false;
            }
            float dx = e.getRawX() - down[0];
            float dy = e.getRawY() - down[1];
            if (a == MotionEvent.ACTION_MOVE) {
                if (!swiping[0]) {
                    if (touchSlopPx <= 0) touchSlopPx = ViewConfiguration.get(host.getActivity()).getScaledTouchSlop();
                    if (dx > touchSlopPx && dx > Math.abs(dy) * 2.0f) {
                        swiping[0] = true;
                        v.setPressed(false);
                        v.cancelLongPress();
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                if (swiping[0]) {
                    v.setTranslationX(Math.max(0f, dx));
                    v.setAlpha(1f - Math.min(0.6f, dx / dp(180)));
                    return true;
                }
                return false;
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                if (swiping[0]) {
                    swiping[0] = false;
                    if (a == MotionEvent.ACTION_UP && dx > dp(72)) {
                        dismissPopupNotifRow(v, n);
                    } else {
                        v.animate().translationX(0f).alpha(1f).setDuration(160).start();
                    }
                    return true;
                }
            }
            return false;
        });
    }

    private void presentAnchoredCard(final View anchorView, final ScrollView card, final LinearLayout content,
                                     final boolean anchorByIcon, final Runnable[] relayoutOut) {
        final Activity act = host.getActivity();
        final FrameLayout root = host.getWorkspaceRoot();
        final AuroraTheme theme = host.getThemeObj();

        card.setVerticalScrollBarEnabled(false);
        card.setOverScrollMode(View.OVER_SCROLL_NEVER);
        card.setBackground(popupCardBackground());
        card.setElevation(dp(14));
        card.setClipToOutline(true);
        card.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        card.setClickable(true);
        card.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final FrameLayout scrim = new FrameLayout(act);
        scrim.setBackgroundColor(theme.isLight ? 0x16000000 : 0x2E000000);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> dismiss(true));

        final int rootW = root.getWidth() > 0 ? root.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
        final int rootH = root.getHeight() > 0 ? root.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
        int[] rootLoc = new int[2];
        int[] aLoc = new int[2];
        root.getLocationOnScreen(rootLoc);
        anchorView.getLocationOnScreen(aLoc);
        final int anchorLeft = Math.round(aLoc[0] - anchorView.getTranslationX()) - rootLoc[0];
        final int anchorTop = aLoc[1] - rootLoc[1];
        final int anchorH = Math.max(anchorView.getHeight(), dp(42));

        int margin = dp(16);
        int left;
        final int width;
        if (anchorByIcon) {
            int iconCenterX = anchorLeft + dp(20);
            View iconView = host.findRowIconView(anchorView);
            if (iconView != null && iconView.getParent() instanceof View) {
                iconCenterX = anchorLeft + ((View) iconView.getParent()).getLeft()
                        + iconView.getLeft() + iconView.getWidth() / 2;
            }
            int minW = dp(256), maxW = dp(334);
            left = iconCenterX + dp(28);
            if (rootW - left - margin < minW) left = rootW - margin - minW;
            left = Math.max(dp(14), left);
            width = Math.max(minW, Math.min(maxW, rootW - left - margin));
        } else {
            width = Math.max(dp(256), Math.min(dp(328), rootW - dp(56)));
            left = Math.max(dp(16), Math.min(rootW - margin - width, dp(38)));
        }

        int topInset = host.getTopInsetPx();
        int botInset = host.getNavBottomPx();
        try {
            android.view.WindowInsets wi = root.getRootWindowInsets();
            if (wi != null) {
                if (Build.VERSION.SDK_INT >= 30) {
                    topInset = wi.getInsets(android.view.WindowInsets.Type.statusBars()).top;
                    botInset = wi.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom;
                } else {
                    topInset = wi.getSystemWindowInsetTop();
                    botInset = wi.getSystemWindowInsetBottom();
                }
            }
        } catch (Throwable ignored) {}
        final int availTop = topInset + dp(10);
        final int availBottom = rootH - botInset - dp(14);
        final int maxH = Math.max(dp(120), availBottom - availTop);

        final int[] curMetrics = new int[2]; // [finalTop, cardH]
        final int finalLeft = left;

        Runnable layoutCard = () -> {
            card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
            int ch = Math.min(maxH, card.getMeasuredHeight());
            int top = anchorTop - dp(6);
            if (top + ch > availBottom) {
                top = anchorTop + anchorH + dp(6) - ch;
            }
            top = Math.max(availTop, Math.min(top, availBottom - ch));
            curMetrics[0] = top;
            curMetrics[1] = ch;
            FrameLayout.LayoutParams lp = card.getLayoutParams() instanceof FrameLayout.LayoutParams
                    ? (FrameLayout.LayoutParams) card.getLayoutParams()
                    : new FrameLayout.LayoutParams(width, ch);
            lp.width = width;
            lp.height = ch;
            lp.leftMargin = finalLeft;
            lp.topMargin = top;
            card.setLayoutParams(lp);
        };
        if (relayoutOut != null && relayoutOut.length > 0) {
            relayoutOut[0] = layoutCard;
        }
        layoutCard.run();
        scrim.addView(card);

        scrim.setOnApplyWindowInsetsListener((sv, insets) -> {
            int imeBot = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    imeBot = insets.getInsets(android.view.WindowInsets.Type.ime()).bottom;
                } catch (Throwable ignored) {}
            } else {
                imeBot = insets.getSystemWindowInsetBottom();
            }
            int cardBottom = curMetrics[0] + curMetrics[1];
            int visibleBottom = rootH - imeBot - dp(12);
            float shiftY = 0f;
            if (imeBot > dp(100) && cardBottom > visibleBottom) {
                shiftY = -Math.min(cardBottom - visibleBottom, Math.max(0, curMetrics[0] - availTop));
            }
            card.animate().translationY(shiftY).setDuration(140).start();
            return insets;
        });

        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        activeScrim = scrim;
        activeCard = card;
        applyBackdropBlur(true);
        host.onPopupVisibilityChanged(true);

        card.setPivotX(0f);
        card.setPivotY(Math.max(0f, Math.min(curMetrics[1], anchorTop + anchorH * 0.5f - curMetrics[0])));
        card.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        card.setScaleX(0.88f);
        card.setScaleY(0.88f);
        card.setTranslationX(-dp(14));
        card.setAlpha(0f);
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(165).start();
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).translationX(0f).setDuration(210)
                .setInterpolator(new PathInterpolator(0.20f, 0.95f, 0.28f, 1.0f))
                .withEndAction(() -> card.setLayerType(View.LAYER_TYPE_NONE, null))
                .start();
    }

    private void toggleToolsPanelAnimated(final View panel, final View glyphIcon, final Runnable relayout, AuroraTheme theme) {
        final boolean nextVis = panel.getVisibility() != View.VISIBLE;
        if (glyphIcon instanceof VectorGlyphView) {
            ((VectorGlyphView) glyphIcon).setColor(nextVis ? theme.accent : theme.textSecondary);
        }
        panel.animate().cancel();
        if (nextVis) {
            panel.setVisibility(View.VISIBLE);
            panel.setAlpha(0f);
            panel.setTranslationY(-dp(6));
            if (relayout != null) relayout.run();
            panel.animate().alpha(1f).translationY(0f)
                    .setDuration(165)
                    .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                    .start();
        } else {
            panel.animate().alpha(0f).translationY(-dp(4))
                    .setDuration(120)
                    .withEndAction(() -> {
                        panel.setVisibility(View.GONE);
                        panel.setAlpha(1f);
                        panel.setTranslationY(0f);
                        if (relayout != null) relayout.run();
                    })
                    .start();
        }
    }
}
