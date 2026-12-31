package com.niagara.local;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地通知中心服务 (v3.1.0 ColorOS 17 后台零唤醒与断连自愈版)：
 * - 桌面不可见时（launcherVisible=false）仅置 snapshotDirty=true 立即返回，零 IPC、零正则扫描、零 UI 唤醒；
 * - 回到桌面瞬间单次合并重建快照，前台高频通知 180ms 防抖合并；
 * - 修复 onListenerDisconnected() 误清 uiCallback 导致重连后通知永久失灵的问题，并支持 requestRebind 一键自愈。
 */
public class NotificationHubService extends NotificationListenerService {

    static final class NotifItem {
        String pkg;
        String key;
        String title;
        String text;
        long postTime;
        boolean isClearable;
        PendingIntent contentIntent;
        Notification.Action quickReplyAction;
        /** 不含 RemoteInput 的常规动作（标记已读/暂停等），至多保留 2 个供 Pop-up 渲染为胶囊钮。 */
        List<Notification.Action> plainActions = Collections.emptyList();
    }

    /** 媒体通知双通道快照：为首页顶部媒体控制条提供 MediaSession.Token、标题/歌手与内容意图兜底。 */
    static final class MediaNotifInfo {
        final String pkg;
        final String title;
        final String artist;
        final android.media.session.MediaSession.Token token;
        final PendingIntent contentIntent;
        final long postTime;
        final boolean ongoing;

        MediaNotifInfo(String pkg, String title, String artist,
                       android.media.session.MediaSession.Token token,
                       PendingIntent contentIntent, long postTime, boolean ongoing) {
            this.pkg = pkg;
            this.title = title;
            this.artist = artist;
            this.token = token;
            this.contentIntent = contentIntent;
            this.postTime = postTime;
            this.ongoing = ongoing;
        }
    }

    static volatile Set<String> activePackages = Collections.emptySet();
    static volatile Map<String, NotifItem> latestByPkg = Collections.emptyMap();
    static volatile Map<String, List<NotifItem>> allByPkg = Collections.emptyMap();
    static volatile Map<String, Integer> countByPkg = Collections.emptyMap();
    static volatile MediaNotifInfo activeMediaNotif = null;
    static volatile String weatherSummary = "";
    static volatile String weatherPackage = "";
    static volatile PendingIntent weatherIntent = null;
    static volatile Runnable uiCallback;
    private static volatile Object uiCallbackOwnerToken;
    private static volatile Object visibleOwnerToken;
    static volatile NotificationHubService instance;

    private static volatile boolean launcherVisible = false;
    private static volatile boolean snapshotDirty = true;
    private static final long FOREGROUND_DEBOUNCE_MS = 180L;

    private final Handler coalesceHandler = new Handler(Looper.getMainLooper());
    private final Runnable debouncedRebuildTask = this::dispatchBackgroundRebuild;
    private final java.util.concurrent.atomic.AtomicBoolean rebuildInFlight =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private volatile boolean rebuildPendingAgain = false;

    private static final Pattern TEMP_PATTERN = Pattern.compile("(-?\\d{1,2})\\s*[°℃]");

    static boolean isConnected() {
        return instance != null;
    }

    /** 带实例令牌注册回调：防止 Activity recreate() 时旧实例 onDestroy() 误清新建实例回调。 */
    static void registerUiCallback(Object ownerToken, Runnable callback) {
        uiCallbackOwnerToken = ownerToken;
        uiCallback = callback;
    }

    static void unregisterUiCallback(Object ownerToken) {
        if (ownerToken == null || ownerToken == uiCallbackOwnerToken) {
            uiCallback = null;
            uiCallbackOwnerToken = null;
        }
    }

    static void setLauncherVisible(Object ownerToken, boolean visible) {
        if (visible) {
            visibleOwnerToken = ownerToken;
            setLauncherVisible(true);
        } else if (ownerToken == null || ownerToken == visibleOwnerToken) {
            setLauncherVisible(false);
        }
    }

    /** 通知服务可见性门控：切回前台主动异步校准一次系统快照，杜绝系统漏回调导致的幽灵红点；退后台立即取消待定防抖任务。 */
    static void setLauncherVisible(boolean visible) {
        launcherVisible = visible;
        NotificationHubService s = instance;
        if (s == null) return;
        if (!visible) {
            s.coalesceHandler.removeCallbacks(s.debouncedRebuildTask);
            return;
        }
        snapshotDirty = true;
        s.coalesceHandler.removeCallbacks(s.debouncedRebuildTask);
        s.coalesceHandler.post(s.debouncedRebuildTask);
    }

    private static boolean isListenerPermissionEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            String flat = android.provider.Settings.Secure.getString(
                    ctx.getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(ctx.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    /** 请求系统重新绑定通知监听服务（API 24+，仅在用户仍授予通知使用权时触发）。 */
    static boolean requestRebindSafe(Context ctx) {
        if (ctx == null || !isListenerPermissionEnabled(ctx)) return false;
        try {
            NotificationListenerService.requestRebind(
                    new ComponentName(ctx.getApplicationContext(), NotificationHubService.class));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean isWeatherNotification(String pkg, String title, String text) {
        String combined = ((title == null ? "" : title) + " " + (text == null ? "" : text));
        if (!TEMP_PATTERN.matcher(combined).find()) {
            return false;
        }
        if (pkg != null) {
            String p = pkg.toLowerCase(Locale.ROOT);
            if (p.contains("weather") || p.contains("meteo") || p.contains("moji")
                    || p.contains("caiyun") || p.contains("hefeng") || p.contains("qweather")
                    || p.contains("oplus.weather")) {
                return true;
            }
        }
        return combined.contains("晴") || combined.contains("多云") || combined.contains("阴")
                || combined.contains("雨") || combined.contains("雪") || combined.contains("雾")
                || combined.contains("霾") || combined.contains("风");
    }

    static String formatWeatherBadge(String title, String text) {
        String raw = ((title == null ? "" : title.trim()) + " " + (text == null ? "" : text.trim())).trim();
        if (raw.isEmpty()) return "";

        Matcher m = TEMP_PATTERN.matcher(raw);
        String tempStr = m.find() ? (m.group(1) + "°C") : "";

        String cond = "";
        String[] conds = {"雷阵雨", "暴雨", "大雨", "中雨", "小雨", "阵雨", "大雪", "中雪", "小雪", "雨夹雪", "雾霾", "大雾", "多云", "晴", "阴"};
        for (String c : conds) {
            if (raw.contains(c)) {
                cond = c;
                break;
            }
        }

        if (!tempStr.isEmpty() && !cond.isEmpty()) return tempStr + " · " + cond;
        if (!tempStr.isEmpty()) return tempStr;
        String clean = raw.replaceAll("\\s+", " ");
        if (clean.length() > 12) clean = clean.substring(0, 12);
        return clean;
    }

    @Override
    public void onListenerConnected() {
        instance = this;
        snapshotDirty = true;
        if (launcherVisible) {
            coalesceHandler.removeCallbacks(debouncedRebuildTask);
            dispatchBackgroundRebuild();
        }
    }

    @Override
    public void onListenerDisconnected() {
        coalesceHandler.removeCallbacks(debouncedRebuildTask);
        instance = null;
        snapshotDirty = true;
        activePackages = Collections.emptySet();
        latestByPkg = Collections.emptyMap();
        allByPkg = Collections.emptyMap();
        countByPkg = Collections.emptyMap();
        activeMediaNotif = null;
        weatherSummary = "";
        weatherPackage = "";
        weatherIntent = null;
        // 保留 uiCallback 不置空，确保系统重连后无需重启桌面即可自动恢复通知同步
        if (launcherVisible) {
            notifyLauncher();
        }
        if (isListenerPermissionEnabled(this)) {
            requestRebindSafe(this);
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        scheduleRebuildOrMarkDirty();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        scheduleRebuildOrMarkDirty();
    }

    private void scheduleRebuildOrMarkDirty() {
        snapshotDirty = true;
        if (!launcherVisible) {
            coalesceHandler.removeCallbacks(debouncedRebuildTask);
            return;
        }
        coalesceHandler.removeCallbacks(debouncedRebuildTask);
        coalesceHandler.postDelayed(debouncedRebuildTask, FOREGROUND_DEBOUNCE_MS);
    }

    private void dispatchBackgroundRebuild() {
        if (!rebuildInFlight.compareAndSet(false, true)) {
            rebuildPendingAgain = true;
            return;
        }
        AppExecutors.getInstance().computation().execute(() -> {
            try {
                rebuildSnapshot();
            } finally {
                rebuildInFlight.set(false);
                if (rebuildPendingAgain && launcherVisible) {
                    rebuildPendingAgain = false;
                    coalesceHandler.post(debouncedRebuildTask);
                } else {
                    rebuildPendingAgain = false;
                }
            }
        });
    }

    private void rebuildSnapshot() {
        snapshotDirty = false;
        Set<String> pkgs = new HashSet<>();
        Map<String, NotifItem> latestMap = new HashMap<>();
        Map<String, List<NotifItem>> listMap = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        MediaNotifInfo bestMedia = null;

        String ongoingWeatherText = "";
        String ongoingWeatherPkg = "";
        PendingIntent ongoingWeatherPi = null;
        String regularWeatherText = "";
        String regularWeatherPkg = "";
        PendingIntent regularWeatherPi = null;
        try {
            StatusBarNotification[] list = getActiveNotifications();
            if (list != null) {
                for (StatusBarNotification sbn : list) {
                    Notification n = sbn.getNotification();
                    if (n == null) continue;
                    Bundle ex = n.extras;
                    CharSequence t = ex == null ? null : ex.getCharSequence(Notification.EXTRA_TITLE);
                    CharSequence tx = ex == null ? null : ex.getCharSequence(Notification.EXTRA_TEXT);
                    CharSequence bigTx = ex == null ? null : ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
                    CharSequence subTx = ex == null ? null : ex.getCharSequence(Notification.EXTRA_SUB_TEXT);
                    String titleStr = t == null ? "" : t.toString();
                    String textStr = tx == null ? "" : tx.toString();
                    if (textStr.isEmpty() && bigTx != null) textStr = bigTx.toString();
                    if (textStr.isEmpty() && subTx != null) textStr = subTx.toString();
                    if (titleStr.isEmpty() && n.tickerText != null) titleStr = n.tickerText.toString();

                    // 双通道捕获媒体通知（含 MediaSession.Token / CATEGORY_TRANSPORT / MediaStyle）
                    android.media.session.MediaSession.Token mediaTok = null;
                    if (ex != null) {
                        try {
                            Object tokObj = ex.getParcelable(Notification.EXTRA_MEDIA_SESSION);
                            if (tokObj instanceof android.media.session.MediaSession.Token) {
                                mediaTok = (android.media.session.MediaSession.Token) tokObj;
                            }
                        } catch (Throwable ignored) {}
                    }
                    String template = ex != null ? ex.getString(Notification.EXTRA_TEMPLATE, "") : "";
                    boolean isMediaNotif = (mediaTok != null)
                            || Notification.CATEGORY_TRANSPORT.equals(n.category)
                            || (template != null && template.contains("MediaStyle"));
                    if (isMediaNotif) {
                        long mWhen = n.when > 0 ? n.when : sbn.getPostTime();
                        boolean mOngoing = sbn.isOngoing();
                        boolean better = (bestMedia == null)
                                || (mediaTok != null && bestMedia.token == null)
                                || (mOngoing && !bestMedia.ongoing && (mediaTok != null || bestMedia.token == null))
                                || (mOngoing == bestMedia.ongoing && mWhen > bestMedia.postTime);
                        if (better) {
                            bestMedia = new MediaNotifInfo(
                                    sbn.getPackageName(), titleStr, textStr, mediaTok, n.contentIntent, mWhen, mOngoing);
                        }
                    }

                    if (isWeatherNotification(sbn.getPackageName(), titleStr, textStr)) {
                        String badge = formatWeatherBadge(titleStr, textStr);
                        if (!badge.isEmpty()) {
                            if (sbn.isOngoing() && ongoingWeatherText.isEmpty()) {
                                ongoingWeatherText = badge;
                                ongoingWeatherPkg = sbn.getPackageName();
                                ongoingWeatherPi = n.contentIntent;
                            } else if (regularWeatherText.isEmpty()) {
                                regularWeatherText = badge;
                                regularWeatherPkg = sbn.getPackageName();
                                regularWeatherPi = n.contentIntent;
                            }
                        }
                    }

                    if (sbn.isOngoing() || !sbn.isClearable()) continue;
                    if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                    if (t == null && tx == null) continue;
                    String pkgName = sbn.getPackageName();
                    pkgs.add(pkgName);

                    long when = n.when > 0 ? n.when : sbn.getPostTime();
                    NotifItem item = new NotifItem();
                    item.pkg = pkgName;
                    item.key = sbn.getKey();
                    item.title = titleStr;
                    item.text = textStr;
                    item.postTime = when;
                    item.isClearable = sbn.isClearable();
                    item.contentIntent = n.contentIntent;
                    if (n.actions != null) {
                        List<Notification.Action> plain = null;
                        for (Notification.Action act : n.actions) {
                            if (act == null) continue;
                            RemoteInput[] ris = act.getRemoteInputs();
                            boolean hasRemoteInput = ris != null && ris.length > 0;
                            if (hasRemoteInput) {
                                if (item.quickReplyAction == null && act.actionIntent != null) {
                                    item.quickReplyAction = act;
                                }
                            } else if (act.actionIntent != null && act.title != null
                                    && act.title.length() > 0 && (plain == null || plain.size() < 2)) {
                                if (plain == null) plain = new ArrayList<>(2);
                                plain.add(act);
                            }
                        }
                        if (plain != null) item.plainActions = plain;
                    }

                    List<NotifItem> bucket = listMap.get(pkgName);
                    if (bucket == null) {
                        bucket = new ArrayList<>();
                        listMap.put(pkgName, bucket);
                    }
                    bucket.add(item);
                    counts.put(pkgName, bucket.size());

                    NotifItem prev = latestMap.get(pkgName);
                    if (prev == null || when >= prev.postTime) {
                        latestMap.put(pkgName, item);
                    }
                }
            }
        } catch (Throwable ignored) {}

        for (Map.Entry<String, List<NotifItem>> entry : listMap.entrySet()) {
            List<NotifItem> bucket = entry.getValue();
            Collections.sort(bucket, (a, b) -> Long.compare(b.postTime, a.postTime));
            if (bucket.size() > 5) {
                entry.setValue(new ArrayList<>(bucket.subList(0, 5)));
            }
        }

        activePackages = pkgs;
        latestByPkg = latestMap;
        allByPkg = listMap;
        countByPkg = counts;
        activeMediaNotif = bestMedia;
        if (!ongoingWeatherText.isEmpty()) {
            weatherSummary = ongoingWeatherText;
            weatherPackage = ongoingWeatherPkg;
            weatherIntent = ongoingWeatherPi;
        } else if (!regularWeatherText.isEmpty()) {
            weatherSummary = regularWeatherText;
            weatherPackage = regularWeatherPkg;
            weatherIntent = regularWeatherPi;
        } else {
            weatherSummary = "";
            weatherPackage = "";
            weatherIntent = null;
        }
        coalesceHandler.post(NotificationHubService::notifyLauncher);
    }

    static boolean cancelByKey(String key) {
        NotificationHubService s = instance;
        if (s == null || key == null) return false;
        try {
            s.cancelNotification(key);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------- v2.6.0 Pop-up 浮层辅助：查询 / 清除 / 快捷回复 ----------

    /** 按包名获取当前未被清除的活跃通知（最新在前，至多 5 条）。永不返回 null，返回只读快照。 */
    static List<NotifItem> getAllByPackage(String pkg) {
        if (pkg == null) return Collections.emptyList();
        List<NotifItem> list = allByPkg.get(pkg);
        if (list == null || list.isEmpty()) return Collections.emptyList();
        return Collections.unmodifiableList(new ArrayList<>(list));
    }

    /** 根据通知 Key 主动清除，并立即在本地快照中剔除，让桌面行摘要/计数即时刷新（系统回调随后会校准）。 */
    static boolean dismissNotification(String sbnKey) {
        if (sbnKey == null || !cancelByKey(sbnKey)) return false;
        Map<String, List<NotifItem>> src = allByPkg;
        Map<String, List<NotifItem>> nextAll = new HashMap<>();
        Map<String, NotifItem> nextLatest = new HashMap<>();
        Map<String, Integer> nextCounts = new HashMap<>();
        for (Map.Entry<String, List<NotifItem>> e : src.entrySet()) {
            List<NotifItem> kept = new ArrayList<>();
            for (NotifItem it : e.getValue()) {
                if (it != null && !sbnKey.equals(it.key)) kept.add(it);
            }
            if (kept.isEmpty()) continue;
            nextAll.put(e.getKey(), kept);
            nextCounts.put(e.getKey(), kept.size());
            nextLatest.put(e.getKey(), kept.get(0));
        }
        allByPkg = nextAll;
        latestByPkg = nextLatest;
        countByPkg = nextCounts;
        activePackages = new HashSet<>(nextAll.keySet());
        notifyLauncher();
        return true;
    }

    /** 提取支持直接回复的 RemoteInput 悬挂 Intent；逐层校验，结构不规范的第三方通知返回 null。 */
    static PendingIntent getQuickReplyAction(NotifItem info) {
        if (info == null || info.quickReplyAction == null) return null;
        try {
            RemoteInput[] ris = info.quickReplyAction.getRemoteInputs();
            if (ris == null || ris.length == 0) return null;
            return info.quickReplyAction.actionIntent;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 通过通知自带的 RemoteInput 直接发送回复文本。 */
    static boolean sendQuickReply(Context ctx, NotifItem info, String text) {
        PendingIntent pi = getQuickReplyAction(info);
        if (pi == null || ctx == null || text == null || text.trim().isEmpty()) return false;
        try {
            RemoteInput[] ris = info.quickReplyAction.getRemoteInputs();
            Intent fill = new Intent();
            Bundle results = new Bundle();
            for (RemoteInput r : ris) {
                if (r != null && r.getResultKey() != null) {
                    results.putCharSequence(r.getResultKey(), text);
                }
            }
            RemoteInput.addResultsToIntent(ris, fill, results);
            pi.send(ctx, 0, fill);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 相对时间文案：刚刚 / N分钟前 / N小时前 / N天前。 */
    static String formatRelativeTime(long whenMs) {
        long diff = System.currentTimeMillis() - whenMs;
        if (whenMs <= 0 || diff < 60_000L) return "刚刚";
        long min = diff / 60_000L;
        if (min < 60) return min + "分钟前";
        long hr = min / 60;
        if (hr < 24) return hr + "小时前";
        return (hr / 24) + "天前";
    }

    /** 返回该应用当前是否存在至少一条可清除的未读通知。 */
    static boolean hasClearableNotifications(String pkg) {
        if (pkg == null) return false;
        List<NotifItem> items = allByPkg.get(pkg);
        if (items == null || items.isEmpty()) return false;
        for (NotifItem it : items) {
            if (it != null && it.isClearable) return true;
        }
        return false;
    }

    /** 返回当前拥有可清除未读通知的包名列表，按最新消息时间倒序排列（供首页动态通知浮现使用）。 */
    static List<String> getNotifiedPackagesOrderedByTime() {
        Map<String, List<NotifItem>> src = allByPkg;
        if (src == null || src.isEmpty()) return Collections.emptyList();
        List<NotifItem> newestPerPkg = new ArrayList<>();
        for (Map.Entry<String, List<NotifItem>> e : src.entrySet()) {
            List<NotifItem> items = e.getValue();
            if (items == null || items.isEmpty()) continue;
            NotifItem best = null;
            for (NotifItem it : items) {
                if (it != null && it.isClearable) {
                    if (best == null || it.postTime > best.postTime) {
                        best = it;
                    }
                }
            }
            if (best != null) newestPerPkg.add(best);
        }
        if (newestPerPkg.isEmpty()) return Collections.emptyList();
        Collections.sort(newestPerPkg, (a, b) -> Long.compare(b.postTime, a.postTime));
        List<String> pkgs = new ArrayList<>(newestPerPkg.size());
        for (NotifItem it : newestPerPkg) {
            if (it.pkg != null) pkgs.add(it.pkg);
        }
        return pkgs;
    }

    static int cancelAllForPackage(String pkg) {
        NotificationHubService s = instance;
        if (s == null || pkg == null || pkg.isEmpty()) return 0;

        int cleared = 0;
        Set<String> clearedKeys = new HashSet<>();

        // 1. 优先实时遍历系统活跃通知，彻底清除超过前 5 条的历史消息及可清除群组摘要（根治微信多条消息划不干净）
        try {
            StatusBarNotification[] live = s.getActiveNotifications();
            if (live != null) {
                for (StatusBarNotification sbn : live) {
                    if (sbn == null || !pkg.equals(sbn.getPackageName())) continue;
                    if (sbn.isOngoing() || !sbn.isClearable()) continue;
                    Notification n = sbn.getNotification();
                    if (n != null && Notification.CATEGORY_TRANSPORT.equals(n.category)) continue;
                    String key = sbn.getKey();
                    if (key != null && clearedKeys.add(key)) {
                        try {
                            s.cancelNotification(key);
                            cleared++;
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2. 兜底遍历本地快照，确保快照内残留项也被请求取消
        List<NotifItem> items = allByPkg.get(pkg);
        if (items != null) {
            for (NotifItem it : items) {
                if (it != null && it.isClearable && it.key != null && clearedKeys.add(it.key)) {
                    try {
                        s.cancelNotification(it.key);
                        cleared++;
                    } catch (Throwable ignored) {}
                }
            }
        }

        if (cleared > 0 || allByPkg.containsKey(pkg) || activePackages.contains(pkg)) {
            Map<String, List<NotifItem>> src = allByPkg;
            Map<String, List<NotifItem>> nextAll = new HashMap<>();
            Map<String, NotifItem> nextLatest = new HashMap<>();
            Map<String, Integer> nextCounts = new HashMap<>();
            for (Map.Entry<String, List<NotifItem>> e : src.entrySet()) {
                String k = e.getKey();
                if (!pkg.equals(k)) {
                    List<NotifItem> list = e.getValue();
                    if (list != null && !list.isEmpty()) {
                        nextAll.put(k, list);
                        nextCounts.put(k, list.size());
                        nextLatest.put(k, list.get(0));
                    }
                }
            }
            allByPkg = nextAll;
            latestByPkg = nextLatest;
            countByPkg = nextCounts;
            activePackages = new HashSet<>(nextAll.keySet());
            s.coalesceHandler.post(NotificationHubService::notifyLauncher);
        }
        return cleared;
    }

    /** 启动应用后在后台线程静默清除该应用全部可清除系统通知，主线程零阻塞。 */
    static void cancelAllForPackageAsync(final String pkg) {
        if (pkg == null || pkg.isEmpty() || instance == null) return;
        if (!activePackages.contains(pkg) && !allByPkg.containsKey(pkg)) return;
        AppExecutors.getInstance().computation().execute(() -> cancelAllForPackage(pkg));
    }

    private static void notifyLauncher() {
        Runnable r = uiCallback;
        if (r != null) r.run();
    }
}
