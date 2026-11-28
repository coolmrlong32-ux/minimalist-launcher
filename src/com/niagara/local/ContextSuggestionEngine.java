package com.niagara.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 情景智能推荐引擎 (ContextSuggestionEngine v3.0.0)：
 * - 零后台唤醒轮询，仅通过系统 AudioManager.AudioDeviceCallback 被动监听耳机 / 蓝牙音频连接；
 * - 连接耳机或蓝牙音频输出设备时在首页推荐最常使用的 1-2 个音乐/播客应用，断开或手动关闭后即时隐藏。
 */
final class ContextSuggestionEngine {

    static final String K_CONTEXT_SUGGESTIONS = "context_suggestions_v1";

    private static final String[] AUDIO_APP_KEYWORDS = {
            "cloudmusic", "netease", "qqmusic", "spotify", "kugou", "kuwo",
            "ximalaya", "apple.android.music", "youtube.music", "luna",
            "music", "podcast", "audio", "fm", "网易云", "qq音乐", "酷狗", "酷我", "喜马拉雅", "汽水音乐", "播客", "音乐"
    };

    interface Listener {
        void onContextChanged();
    }

    private final Context appCtx;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private AudioManager audioManager;
    private AudioDeviceCallback deviceCallback;
    private Listener listener;
    private volatile boolean audioConnected = false;
    private volatile boolean dismissedUntilDisconnect = false;

    ContextSuggestionEngine(Context ctx, SharedPreferences prefs) {
        this.appCtx = ctx.getApplicationContext();
        this.prefs = prefs;
    }

    void startListening(final Listener listener) {
        this.listener = listener;
        refreshAudioConnectionState();
        if (audioManager == null) {
            audioManager = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
        }
        if (audioManager == null || deviceCallback != null) return;
        deviceCallback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                refreshAudioConnectionState();
                notifyListener();
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                boolean was = audioConnected;
                refreshAudioConnectionState();
                if (was && !audioConnected) {
                    dismissedUntilDisconnect = false;
                }
                notifyListener();
            }
        };
        try {
            audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler);
        } catch (Throwable ignored) {}
    }

    void stopListening() {
        listener = null;
        if (audioManager != null && deviceCallback != null) {
            try {
                audioManager.unregisterAudioDeviceCallback(deviceCallback);
            } catch (Throwable ignored) {}
        }
        deviceCallback = null;
    }

    void dismissCurrentSession() {
        dismissedUntilDisconnect = true;
        notifyListener();
    }

    boolean isEnabled() {
        return prefs == null || prefs.getBoolean(K_CONTEXT_SUGGESTIONS, true);
    }

    boolean isAudioContextActive() {
        return isEnabled() && audioConnected && !dismissedUntilDisconnect;
    }

    private void notifyListener() {
        Listener l = listener;
        if (l != null) {
            mainHandler.post(l::onContextChanged);
        }
    }

    private void refreshAudioConnectionState() {
        boolean found = false;
        try {
            AudioManager am = audioManager != null
                    ? audioManager
                    : (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                for (AudioDeviceInfo dev : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                    if (dev != null && isExternalHeadphoneDevice(dev.getType())) {
                        found = true;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}
        audioConnected = found;
        if (!found) dismissedUntilDisconnect = false;
    }

    private static boolean isExternalHeadphoneDevice(int t) {
        if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= 28 && t == AudioDeviceInfo.TYPE_HEARING_AID) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= 31
                && (t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER)) {
            return true;
        }
        return false;
    }

    List<MainActivity.AppEntry> findSuggestedAudioApps(List<MainActivity.AppEntry> allApps,
                                                       Set<String> hiddenSet,
                                                       final JSONObject launchCounts) {
        if (!isAudioContextActive() || allApps == null || allApps.isEmpty()) {
            return Collections.emptyList();
        }
        List<MainActivity.AppEntry> matches = new ArrayList<>();
        for (MainActivity.AppEntry a : allApps) {
            if (a == null || a.isShortcut || a.component == null) continue;
            if (hiddenSet != null && hiddenSet.contains(a.idKey)) continue;
            String pkg = a.component.getPackageName().toLowerCase(Locale.ROOT);
            String lb = a.label != null ? a.label.toLowerCase(Locale.ROOT) : "";
            for (String kw : AUDIO_APP_KEYWORDS) {
                if (pkg.contains(kw) || lb.contains(kw)) {
                    matches.add(a);
                    break;
                }
            }
        }
        if (matches.size() > 1 && launchCounts != null) {
            Collections.sort(matches, (x, y) ->
                    Integer.compare(launchCounts.optInt(y.idKey, 0), launchCounts.optInt(x.idKey, 0)));
        }
        return matches.size() > 2 ? new ArrayList<>(matches.subList(0, 2)) : matches;
    }
}
