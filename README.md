# 极简桌面 (Minimalist Launcher · v3.1.0)

一款追求极致流畅与单手人体工学的 Android 原生桌面启动器（Home App），零第三方臃肿库依赖，支持首页一体流（Unified Stream）、ColorOS 17 风格折叠堆叠后台、底部流体滑条快启最后关闭应用、App Pop-up 关联子应用集合、动态未读通知浮现、自适应流体字母波浪导轨、120Hz 紧贴软键盘极速搜索、弹出式文件夹、日出日落护眼壁纸与零后台唤醒无障碍手势控制。

## v3.1.0 新特性（基于 v2.9.0 精简基线 · ColorOS 17 折叠堆叠后台、底部快启与后台控制深度优化）
- **ColorOS 17 折叠/堆叠式后台应用视图 ([`StackedRecentsOverlay`](src/com/niagara/local/StackedRecentsOverlay.java))**：扑克/折扇透视层叠与 120Hz 跟手横滑翻阅，卡片采用凝光液态玻璃底衬并内嵌实时未读消息预览与快捷动作胶囊；支持上滑划掉关闭、下拉锁定保护防清理，底部 ColorOS 17 浮岛导航栏支持一键清理与无缝切入系统原生多任务。
- **ColorOS 17 底部流体滑条快启 ([`BottomQuickDockBar`](src/com/niagara/local/BottomQuickDockBar.java) + [`RecentAppsTracker`](src/com/niagara/local/RecentAppsTracker.java))**：位于系统导航栏正上方防手势冲突，左右轻滑实时展开流体预览浮岛，0 延迟秒启「最后关闭 / 刚离开的应用」并支持继续横拖切换最近队列；向上轻滑直达折叠堆叠后台；可选开启「使用情况访问权限」在前台按需同步跨应用真实切换顺序（零后台轮询）。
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
