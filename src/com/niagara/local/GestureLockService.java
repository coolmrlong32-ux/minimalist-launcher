package com.niagara.local;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/**
 * 手势锁屏、通知栏与多任务辅助服务 (v3.1.0 ColorOS 17 零唤醒版)：
 * - 仅响应用户主动触发的全局动作（双击锁屏、单手拉通知栏、系统原生多任务）；
 * - 静态与运行时双重将 eventTypes 置 0，彻底消除跨应用切换时的后台无障碍 IPC 唤醒，
 *   完美配合 ColorOS 17 cgroup v2 墓碑冻结，根治「无障碍异常关闭」与后台耗电判定。
 */
public class GestureLockService extends AccessibilityService {
    static volatile GestureLockService instance;
    static volatile long lastLockTimestamp;

    public static boolean isRunning() {
        return instance != null;
    }

    public static boolean openRecentsOverview() {
        GestureLockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        // 运行时双保险：显式屏蔽全部事件监听，确保后台 0 事件投递
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.eventTypes = 0;
                info.notificationTimeout = 0;
                info.flags = 0;
                info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
                setServiceInfo(info);
            }
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 零事件监听模式，不执行任何后台处理
    }

    @Override
    public void onInterrupt() {}

    static boolean lockScreenNow() {
        GestureLockService s = instance;
        if (s == null || Build.VERSION.SDK_INT < 28) return false;
        long now = SystemClock.uptimeMillis();
        if (now - lastLockTimestamp < 2400) return true;
        lastLockTimestamp = now;
        return s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    static boolean expandNotificationShade() {
        GestureLockService s = instance;
        return s != null && s.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }
}
