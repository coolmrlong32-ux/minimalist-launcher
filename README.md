# 极简桌面 (Minimalist Launcher · v3.1.2)

一款追求极致流畅与单手人体工学的 Android 原生桌面启动器（Home App），零第三方臃肿库依赖，支持 120Hz 高刷锁定、首页一体流（Unified Stream）、零底部冗余横杠（系统底条上推直呼原生后台）、桌面空白区双向对称横滑快启最后退出应用、App Pop-up 关联子应用集合、动态未读通知浮现、自适应流体字母波浪导轨、120Hz 紧贴软键盘极速搜索、弹出式文件夹、日出日落护眼壁纸与零后台唤醒无障碍手势控制。

## v3.1.2 新特性（Pop-up 网格居中修复 · 零底部横杠 · 桌面空白区左右双向快启）
- **修复 Pop-up 卡片 2×3 快捷工具网格文字偏左错位 ([`PopupCardController`](src/com/niagara/local/PopupCardController.java))**：为「重命名 / 换图标 / 进文件夹 / 详情 / 隐藏 / 卸载」及文件夹编辑工具条显式设置 `WRAP_CONTENT` 与水平居中对齐，图标与文字像素级对称居中。
- **彻底删除启动器自带底部横杠**：移除底部微胶囊条，界面底端 100% 留给系统原生白条，上推直接呼出 ColorOS 17 系统原生多任务后台，零双横条杂乱感。
- **桌面空白区双向对称横滑快启 ([`EdgeQuickLaunchOverlay`](src/com/niagara/local/EdgeQuickLaunchOverlay.java))**：
  - 在桌面空白区（含顶部留白、常用列表下方及右侧空白区）**向左滑**：毛玻璃预览胶囊随手指从**屏幕左侧**滑出，松手即从左侧启动最后退出的应用；
  - 在桌面空白区**向右滑**：毛玻璃预览胶囊随手指从**屏幕右侧**滑出，松手即从右侧启动最后退出的应用（直接按在应用图标/名称上右滑仍保留打开 Pop-up 浮层）；
  - 同向继续拖动按 `56dp` 步进切换最近退出队列，往回退松手安全取消，静默态保持 `GONE` 零绘制开销。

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
