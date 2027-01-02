# 极简桌面 (Minimalist Launcher · v3.2.4)

一款追求极致流畅与单手人体工学的 Android 原生桌面启动器（Home App），零第三方臃肿库依赖，支持 120Hz 高刷锁定、首页一体流（Unified Stream）、纯净系统后台交互、杂志衬线居中大时钟、毛玻璃微卡顶部媒体控制条、隐私极简通知到达提醒与点进自动消点、App Pop-up 关联子应用集合、带防遮挡悬浮字母气泡的拇指短字母导轨、高清满幅无白框全系列图标造型、120Hz 紧贴软键盘极速搜索、液态玻璃弹出式文件夹、日出日落护眼壁纸与零后台唤醒无障碍手势控制。

## v3.2.4 视觉美学重塑（杂志衬线大时钟 · 防遮挡悬浮字母气泡 · 高清满幅图标重做）
- **杂志封面级顶部大时钟与日落暮色配色修复 ([`NiagaraHeaderView`](src/com/niagara/local/NiagaraHeaderView.java) + [`HeroStatusBarView`](src/com/niagara/local/HeroStatusBarView.java) + [`AuroraTheme`](src/com/niagara/local/AuroraTheme.java))**：
  - 升级默认居中时钟为「杂志衬线 · 居中」：顶部居中合排 `日期 · 星期 · ☀ 温度`，正下方呈现 64sp 粗体衬线大时钟（`HH:mm`），农历与按需电量清爽收于下方、零重复信息；
  - 新增「锁屏粗体 · 无冒号 (`HHmm`)」风格，方便与 ColorOS 无冒号锁屏风格一键对齐；
  - 修复日落暮色时段（如山岚叠翠日落）深蓝天幕误配亮色黑字的 Bug，自动切换为通透暖白浅字配色。
- **字母波浪导轨防手指遮挡与深色山峦高对比升级 ([`WaveRailGeometry`](src/com/niagara/local/WaveRailGeometry.java) + [`NiagaraWaveView`](src/com/niagara/local/NiagaraWaveView.java))**：
  - 新增避让拇指的 `50dp` 磨砂悬浮大字母气泡（推离边缘 `126dp` 且相对触点上抬 `26dp`，向内深拉平滑延展为 `R · 应用名` 胶囊），手指绝不再压住当前字母；
  - 波浪振幅由 `46dp` 增至 `62dp`，波峰附带微圆托底，并在「山岚叠翠白昼下半屏深绿山谷」等底暗背景上自动切换亮白高对比字母与柔光阴影。
- **以「原样高清 · Native」为基准重构全部 8 套图标造型与液态玻璃文件夹 ([`IconContentAnalyzer`](src/com/niagara/local/IconContentAnalyzer.java) + [`IconShaper`](src/com/niagara/local/IconShaper.java) + [`IconPackManager`](src/com/niagara/local/IconPackManager.java))**：
  - 渲染基准提升至 `60dp` 高清画布 + 真实屏幕 `densityDpi` 拉取；`AdaptiveIconDrawable` 修正为 AOSP 标准 `0.25f` (`108dp/72dp`) 无损比例；
  - 新增纯 JVM `IconContentAnalyzer` 自动识别满幅图标（微信、支付宝、银行、ColorOS 预圆角图标等），彻底根除“套白框缩水 26%”问题，采用边缘同色补角实现 100% 满幅出血；
  - 全新四段三次贝塞尔 G2 连续曲率超椭圆（iOS / ColorOS 轮廓），并重做液态玻璃、One UI、Pixel 正圆、Material You（API 33+ 优先原生 `getMonochrome()`）、微立体 3D 浮空阴影、徕卡高反差黑白、晶莹色珠 Niagara Dots 与液态玻璃 2×2 文件夹。

## v3.2.3 深度优化与设置瘦身（通知左滑/点进秒清 · 左侧防误触 · 短导轨轻松够 A · 设置去冗余）
- **彻底修复微信等应用左滑消不掉通知 & 点进自动清除系统通知 ([`NotificationHubService`](src/com/niagara/local/NotificationHubService.java) + [`MainActivity`](src/com/niagara/local/MainActivity.java))**：
  - 过滤不可清除通知（`!sbn.isClearable()`），根治 Google 等系统常驻卡片产生清不掉的幽灵绿点；
  - `cancelAllForPackage()` 改为直扫实时 `getActiveNotifications()`，一次性清掉超过前 5 条的历史消息与可清除群组摘要，彻底解决微信多条消息划不干净问题；
  - 有未读通知的应用行（如短名「微信」）支持从整行任意水平位置起手左滑（同时保留右侧空白双击锁屏），放宽触发距离与极角至 `14dp / 1.45f / 44dp`；
  - 从桌面点击启动应用后在后台线程静默清除该应用的可清除系统通知（0ms 启动延迟），回桌面主动异步校准一次快照，告别残留红点。
- **左侧字母导轨彻底可用 + 单手拇指区短导轨轻松够到 `★` / `A` ([`WaveRailGeometry`](src/com/niagara/local/WaveRailGeometry.java) + [`NiagaraWaveView`](src/com/niagara/local/NiagaraWaveView.java) + [`MainActivity`](src/com/niagara/local/MainActivity.java))**：
  - 修复 `NiagaraWaveView` 在首页左边缘轻微内滑时的手势死锁 Bug；静默左侧热区拓宽至 `26dp` 并在拇指中下段注册 `24dp` 宽系统返回排除区，同时将列表左内边距调整至 `28dp` 与应用图标物理隔离，静默态轻点不误触发；
  - 新增 `WaveRailGeometry`，将导轨高度压缩至 `250dp–380dp`（≤ 屏幕 46%）并贴底锚定于悬浮钮上方，使最上方的 `★` 与 `A` 落入单手大拇指自然弧区；支持「左手单手模式」一键同步切换悬浮钮与主圆点导轨侧。
- **控制中心大刀阔斧瘦身 ([`SettingsSheetController`](src/com/niagara/local/SettingsSheetController.java))**：
  - 彻底剔除 5 处臃肿二级折叠与 20+ 项低价值/微调开关（含使用情况权限、强力前台守护、24 小时制开关、近期日程、小组件管理、字号/暗化滑块等），24 小时制自动跟随系统，最佳默认行为直接固化；
  - 主体精简为 3 张清爽直给卡片（外观与排版 / 首页与交互 / 实用工具），导出/导入合并为「配置备份与还原」单行弹窗，完整兼容旧备份文件。

## v3.2.2 优化更新（设置中心降噪 · 通知隐私极简默认 · 桌面播放器比例重构）
- **控制中心与后台体检折叠降噪 ([`SettingsSheetController`](src/com/niagara/local/SettingsSheetController.java))**：
  - 将「系统权限与后台控制体检」卡片中 3 项非核心/低频进阶项（使用情况访问权限、强力前台守护、ColorOS 后台与自启动设置）折叠至「高级后台选项」，仅在检测到后台受限或手动开启强力守护时自动展开；
  - 将原错放在「手势与交互」末尾的「首页内嵌未读通知」升级为「通知显示方式」并归位至「首页、通知与常用」；
  - 将「手势与交互」中的 5 项低频微调折叠为「更多交互微调」，将「工具、隐私与数据」中的生物识别锁与 JSON 备份导入/导出折叠为「隐私锁与备份」，保留全部既有配置与备份兼容。
- **通知默认不显示内容，仅提示新通知到达 ([`NotificationDisplayPolicy`](src/com/niagara/local/NotificationDisplayPolicy.java) + [`LauncherPrefsStore`](src/com/niagara/local/LauncherPrefsStore.java) + [`MainActivity`](src/com/niagara/local/MainActivity.java) + [`PopupCardController`](src/com/niagara/local/PopupCardController.java))**：
  - 新增三态 `notif_display_mode_v1` 并默认切换为「仅提示有新通知（隐私极简）」：升级后首页列表、文件夹/关联集合成员行及 App Pop-up 通知区均屏蔽标题、正文与快捷回复；
  - 首页应用行右侧以带柔光外环的主题色圆点（单条未读）或紧凑数字角标（`2`–`9+`）提示到达；右滑/长按 Pop-up 展示「有 N 条新通知 · 点击进入应用查看详情」并保留「全部清除」；天气微标与媒体双通道不受影响。
- **桌面顶部媒体播放器比例重构与居中视觉对齐 ([`NiagaraHeaderView`](src/com/niagara/local/NiagaraHeaderView.java) + [`AuroraTheme`](src/com/niagara/local/AuroraTheme.java) + [`VectorGlyphView`](src/com/niagara/local/VectorGlyphView.java))**：
  - 重构为 `18dp` 圆角半透毛玻璃微卡，固定 `42dp` 圆角封面位并在无封面时展示线性 `IC_MUSIC` 音符占位，彻底消除无封面文字左飘与布局跳变；
  - 播控按钮调整为层级化 `34-38-34dp` 布局（播放/暂停配柔和圆形强调色底衬），`2.5dp` 圆角进度条仅在 `durMs > 0` 时显示；
  - 修复「极简居中」时钟排版下因列表左右内边距不对称（`22dp/34dp`）导致的 `6dp` 偏左偏移，使时钟、日期、天气与媒体微卡精准居于灵动岛正下方。

## v3.2.1 紧急修复（启动兼容加固 · 左边缘零遮挡 · 四级应用启动兜底链）
- **桌面冷启动兼容彻底加固 ([`MainActivity`](src/com/niagara/local/MainActivity.java) + [`NiagaraWaveView`](src/com/niagara/local/NiagaraWaveView.java) + [`PopupCardController`](src/com/niagara/local/PopupCardController.java) + [`LauncherPrefsStore`](src/com/niagara/local/LauncherPrefsStore.java))**：
  - 将 `WindowInsetsController` 状态栏/导航栏明暗设置移至 `setContentView()` 之后并增加全量 `try/catch` 与 `setSystemUiVisibility` 降级兜底，根治部分 OEM/ColorOS ROM 在 `DecorView` 未就绪前调用 `getInsetsController()` 导致的静默启动失败；
  - 将 `PathInterpolator`/`OvershootInterpolator` 从类静态初始化块（`<clinit>`）迁至实例字段，消除静态加载期 JNI 初始化风险；加固 `LauncherPrefsStore.refreshScalars()` 类型容错与 `AuroraBackdropView` 离屏回调释放。
- **左边缘隐形波浪零遮挡与触控防卡死**：将静默态左手波浪热区收窄至 `18dp`（严格位于列表 `22dp` 左边距内，不再遮挡左侧应用图标）；在 `onPause`/`onResume`/`onWindowFocusChanged(false)` 及非边缘按下时自动复位 `isWaveScrubbing`，并将波浪松手保护窗口缩短至 `120ms`。
- **四级应用启动安全兜底链 + 异步 WebAPK 恢复**：`launchApp()` 升级为「`LauncherApps(带过渡动画)` → `LauncherApps(无选项)` → 显式 `ACTION_MAIN/LAUNCHER` Intent → `PackageManager.getLaunchIntentForPackage`」四级启动链，快捷方式同步补齐兜底；后台 Stage-2 异步恢复 `org.chromium.webapk.*` PWA 发现，零冷启动耗时。

## v3.2.0 新特性（媒体条三症根治 · 纯净系统后台 · 120Hz 深度优化 · ColorOS 17 后台净化）
- **根治首页顶部媒体控制条三大顽疾 ([`MainActivity`](src/com/niagara/local/MainActivity.java) + [`NiagaraHeaderView`](src/com/niagara/local/NiagaraHeaderView.java) + [`NotificationHubService`](src/com/niagara/local/NotificationHubService.java))**：
  - **点击直达播放应用**：消除回桌面 900ms 绑定空窗（`onStart`/`onResume` 立即异步绑定 + 点击同步按需补绑），引入 API 34 BAL 显式授权与「`sessionActivity` → 媒体通知 `contentIntent` → `LauncherApps` 主入口 → `PackageManager`」四级兜底直达链；
  - **切歌与播放/暂停 100% 响应**：播控按钮热区扩大至 `40dp × 40dp` + 触感反馈 + 乐观即时图标切换；补齐 `STATE_BUFFERING`/`CONNECTING` 识别、`TransportControls` 失败降级 `dispatchMediaButtonEvent` 与 `AudioManager` 系统媒体按键兜底；
  - **彻底修复偶发不显示**：不再因切歌瞬间 `metadata == null` 跳过会话或丢弃监听；改用 `SessionToken` 判等；接入通知栏 `Notification.EXTRA_MEDIA_SESSION` 双通道采集，并建立 `TITLE → DISPLAY_TITLE → ALBUM → 通知标题 → 应用名` 五级标题兜底。
- **彻底移除滑动快启最后应用浮层，专注纯净系统后台体验**：
  - 删除 `EdgeQuickLaunchOverlay` 及桌面空白区横滑快启与设置开关；底部系统导航手势区完全放行（零抢占系统底条上推原生后台）；
  - 强化悬浮按钮/快捷手势一键呼出系统原生多任务后台（带触感反馈、先清理浮层/搜索与软键盘，未授权时引导零唤醒无障碍开启）。
- **120Hz 丝滑度、冷启动与 GPU/内存全链路优化 ([`IconShaper`](src/com/niagara/local/IconShaper.java) + [`LauncherPrefsStore`](src/com/niagara/local/LauncherPrefsStore.java))**：
  - 修复重载时图标缓存签名失配导致全量重塑的 Bug，并改用共享超椭圆 `Path` + `ALPHA_8` 遮罩单张 Bitmap 塑形管线（分配锐减 75%）；
  - 两阶段异步冷启动（图标包与磁盘缓存移出 `onCreate()` 主线程，主列表立即上屏，快捷方式异步后台索引）；`TRIM_MEMORY_BACKGROUND` 释放非首页 `rawIcon` 并按需异步懒加载；
  - 移除 `NiagaraWaveView` 常驻硬件层释放 ~8–9MB GPU 显存；Pop-up 模糊合并为单一场景容器 1 次 GPU Pass；`StreamAdapter` 全面接入 `ViewHolder` 与克隆独立卡片背景；`AuroraBackdropView` 接入 120Hz VSync 柔光与半分辨率异步场景位图。
- **ColorOS 17 后台卫生、搜索算法与细节修复 ([`AppSearchEngine`](src/com/niagara/local/AppSearchEngine.java) + [`PinyinEngine`](src/com/niagara/local/PinyinEngine.java) + [`QuickCalcEngine`](src/com/niagara/local/QuickCalcEngine.java) + [`LunarStatusEngine`](src/com/niagara/local/LunarStatusEngine.java))**：
  - 修复 `recreate()` 清空通知回调竞态、通知快照移至后台线程构建、修复群组摘要幽灵红点；`RecentAppsTracker` 改用增量 `UsageEvents` 查询；`WeatherSyncEngine` 切入独立 `networkIO` 线程池与 15 分钟失败退避且 `onDraw()` 零定位 IPC；
  - 词组级多音字（`zsyh` 招商银行 / `wyyyy` 网易云音乐 / `cq` 重庆）、T9 英文全词前缀（`247`→Chrome）、高频/近期决胜排序、多词快捷方式联合检索（`微信 扫一扫` / `wx sys`）；
  - 计算器支持真实百分比与 `g/mm/ml/l/oz/mb/gb` 换算并过滤 `1x1` 误触发；修复闰月农历边界与 3–12 月节气公式；新增 6 套纯 JVM 单元测试（共 8 套全绿）。

## v3.1.2 特性（Pop-up 网格居中修复 · 零底部横杠 · 桌面空白区左右双向快启）
- **修复 Pop-up 卡片 2×3 快捷工具网格文字偏左错位 ([`PopupCardController`](src/com/niagara/local/PopupCardController.java))**：为「重命名 / 换图标 / 进文件夹 / 详情 / 隐藏 / 卸载」及文件夹编辑工具条显式设置 `WRAP_CONTENT` 与水平居中对齐，图标与文字像素级对称居中。
- **彻底删除启动器自带底部横杠**：移除底部微胶囊条，界面底端 100% 留给系统原生白条，上推直接呼出 ColorOS 17 系统原生多任务后台，零双横条杂乱感。
- **历史方案（v3.2.0 已精简移除）**：曾在桌面空白区提供左右横滑预览快启最后退出应用，v3.2.0 起依极简纯粹原则移除并全面聚焦系统原生后台。

## v3.1.1 特性（关键视觉 Bug 修复 · 移除自绘堆叠 · 120Hz 丝滑度深度优化）
- **底部直呼系统原生多任务后台（移除自绘堆叠冗余层）**：移除自绘 `StackedRecentsOverlay`，精简内存与绘制链路；[`BottomQuickDockBar`](src/com/niagara/local/BottomQuickDockBar.java) 收窄为低存在感轻量微胶囊（消除与系统手势白条叠成「双横条」的杂乱感），上滑/轻点通过零事件唤醒无障碍服务直接呼出 ColorOS 17 系统原生真实缩略图堆叠后台，同时完整保留左右滑动秒启「最后关闭 / 刚离开」应用浮岛。
- **关键 UI 渲染 Bug 修复**：
  - 修复右侧字母波浪导轨滑动联动时应用图标左侧边缘被裁切的问题（容器禁用子项裁切、缩放锚点改为左边缘 `pivotX=0`、安全区微推且移除独立图标左移）；
  - 修复全部应用列表上滑时首行顶入状态栏并与时间/流体云重叠的问题（`workspaceMainColumn` 在状态栏下方精准裁切并叠加顶部柔和渐隐边缘）；
  - 修复长按弹出 App Pop-up 卡片时右下角悬浮圆钮遮挡「卸载」按钮且未随背景模糊的问题（提升 Pop-up 遮罩与卡片 `elevation`、将波浪导轨纳入模糊目标并在 Pop-up 展开期间优雅淡出悬浮圆钮与底部滑条）。
- **120Hz 丝滑度与零卡顿优化**：
  - 主动向系统窗口申请当前物理分辨率下最高刷新率模式（`preferredDisplayModeId` + `preferredRefreshRate`），抵御 ColorOS LTPO 桌面降频至 60Hz；
  - 消除列表滚动热路径 GC 抖动：内存缓存文件夹 `JSONArray`、`allAppsByKey` $O(1)$ 哈希查找、预缓存粗体 `Typeface` 与屏幕宽度；
  - 全链路补齐 `.withLayer()` 硬件合成层与 ColorOS 17 阻尼曲线 `PathInterpolator(0.22f, 1f, 0.36f, 1f)`。

## v3.1.0 特性（基于 v2.9.0 精简基线 · ColorOS 17 后台控制深度适配与底部快启）
- **ColorOS 17 底部流体滑条快启 ([`BottomQuickDockBar`](src/com/niagara/local/BottomQuickDockBar.java) + [`RecentAppsTracker`](src/com/niagara/local/RecentAppsTracker.java))**：位于系统导航栏正上方防手势冲突，左右轻滑实时展开流体预览浮岛，0 延迟秒启「最后关闭 / 刚离开的应用」并支持继续横拖切换最近队列；可选开启「使用情况访问权限」在前台按需同步跨应用真实切换顺序（零后台轮询）。
- **ColorOS 17（Android 17）后台控制与墓碑冻结深度适配 ([`ColorOsBackgroundPolicy`](src/com/niagara/local/ColorOsBackgroundPolicy.java))**：
  - 默认切入「ColorOS 17 智能记忆模式」（不默认挂冗余前台服务，保留手动「强力前台守护（可选）」开关并在 `onCreate` 立即 `startForeground` + `START_NOT_STICKY` 加固防崩溃）；
  - 无障碍服务静态+运行时双重零事件唤醒（`eventTypes=0`），彻底杜绝跨应用切换高频破冻与掉无障碍；
  - 通知监听后台仅置脏标记零 IPC 唤醒、前台 180ms 防抖合并，修复断连误清回调 Bug 并支持体检区一键 `requestRebind` 自愈；
  - 媒体会话、日期广播、应用变更回调严格绑定可见期；线程池 45 秒空闲自动回收；接入 `onTrimMemory()` 分级释放缓存与 ColorOS 专属耗电/自启动/受限设置引导。

## v2.9.0 新特性（全栈架构精简与极简 UI 降噪）
- **后台与渲染架构精简**：移除历史遗留死代码与静态壁纸 Bitmap 内存泄漏；抽出 [`AppPickerSheet`](src/com/niagara/local/AppPickerSheet.java) 与 [`VectorGlyphView`](src/com/niagara/local/VectorGlyphView.java) 统一 5 处多选/排序弹窗与全桌面线性矢量图标渲染；移除 `AuroraBackdropView` 闲置 360ms 自刷新循环，停留在桌面时实现零额外后台轮询唤醒。
- **控制中心视觉折叠降噪**：将 5 项权限与保活体检收拢为顶部单行动态状态胶囊（5/5 就绪时默认折叠，缺失项自动展开提醒）；将状态栏 3 项开关合并为单一三档模式选择器；将低频外观与排版细节归入可展开二级区。
- **全系统零 Emoji 统一排版与空间克制**：移除弹窗、状态卡片、工具条与媒体时间副标题中的冗余 Emoji 与装饰文字；Pop-up 浮层工具条去重并放大头部热区至 `36dp`；所有底部选择器严格限高 82% 并吸顶搜索与吸底保存按钮。

## v2.8.0 特性（Niagara 原生灵魂架构全面重构）
- **首页一体流（Unified Stream）与极简顶部一览**：`NiagaraHeaderView` 将时钟、日期/农历、天气/智能电量、矢量日程/便签、无边框极简媒体条及桌面微件融入 `ListView` 纵向滚动流；支持 3 种时钟排版风格、按需智能电量显示与跨午夜日期实时监听。
- **原生 Niagara 流体波浪导轨与 120Hz 贴键盘搜索**：自适应字母表（支持静默圆点模式与左手镜像防冲突），`WindowInsetsAnimation.Callback` 逐帧紧贴输入法升落。
- **统一锚点 Pop-up 体系与动态未读通知**：`PopupCardController` 统一应用右滑/长按与文件夹 Pop-up，支持 App Pop-up 关联子应用集合、内联快捷回复与非首页未读通知动态浮现。

## 云端与本地构建
- **云端自动打包与发布 Release（公开仓库免费）**：每次推送或合并更新了版本号的代码至 `main` 分支，或推送 `v*` 标签（如 `v2.9.0`），GitHub Actions 将自动编译并同步创建 **GitHub Release**（附带 `极简桌面-v${versionName}.apk` 与 `极简桌面-v${versionName}-direct.apk` 双安装包）；PR 与手动触发也会生成 Actions 产物。
- **AI Agent 协作**：仓库内置 `AGENTS.md` 架构与构建指南，其他 AI Agent 接入仓库后可直接读取完整源码结构并完成修改与验证。
