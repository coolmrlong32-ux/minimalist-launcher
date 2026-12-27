package com.niagara.local;

/**
 * 通知展示与隐私策略中心 (NotificationDisplayPolicy v3.2.2)：
 * - 纯 JVM 可测策略逻辑（零 android.* 依赖），统一管理三态通知模式：
 *   MODE_BADGE_ONLY (默认 · 仅提示有新通知，不显示任何标题/正文/快捷回复)
 *   MODE_PREVIEW    (显示消息摘要与快捷回复，兼容旧版 inline_notif)
 *   MODE_OFF        (关闭桌面未读提示与动态浮现)
 */
final class NotificationDisplayPolicy {

    static final String K_NOTIF_DISPLAY_MODE = "notif_display_mode_v1";

    static final int MODE_BADGE_ONLY = 0;
    static final int MODE_PREVIEW = 1;
    static final int MODE_OFF = 2;

    static final String[] MODE_NAMES = {
            "仅提示有新通知（隐私极简 · 默认）",
            "显示消息摘要与快捷回复",
            "关闭桌面通知提示"
    };

    static final String[] MODE_SHORT_NAMES = {
            "仅提示新通知",
            "显示消息摘要",
            "关闭提示"
    };

    private NotificationDisplayPolicy() {}

    static int clampMode(int rawMode) {
        if (rawMode < MODE_BADGE_ONLY) return MODE_BADGE_ONLY;
        if (rawMode > MODE_OFF) return MODE_OFF;
        return rawMode;
    }

    static boolean shouldShowContent(int mode) {
        return clampMode(mode) == MODE_PREVIEW;
    }

    static boolean shouldShowUnreadIndicator(int mode, boolean hasUnread) {
        return hasUnread && clampMode(mode) != MODE_OFF;
    }

    static boolean shouldSurfaceUnreadApp(int mode, boolean surfaceEnabled) {
        return surfaceEnabled && clampMode(mode) != MODE_OFF;
    }

    static String formatCountBadge(int count) {
        if (count <= 1) return "";
        if (count > 9) return "9+";
        return String.valueOf(count);
    }

    static String formatPrivacyPopupTitle(int count) {
        int safe = Math.max(1, count);
        return "有 " + safe + " 条新通知";
    }

    static String formatPrivacyPopupHint() {
        return "点击进入应用查看详情";
    }
}
