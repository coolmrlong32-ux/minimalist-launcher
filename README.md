# 极简桌面 (Minimalist Launcher · v3.0.0)

一款追求极致 120Hz 流畅与单手人体工学的 Android 原生桌面启动器（Home App），零第三方库依赖。支持动态壁纸取色自适应、真 Material You 单色图标与 Anycons 极简语义符号、首页一体流（Unified Stream）、桌面微件堆叠与 App Pop-up 微件、情景音频推荐、开放 7 日日程与天气详情浮层、通知摘要批量收纳与隐私脱敏、防沉迷使用提醒，以及通用网页快捷方式。

## v3.0.0 新特性（Niagara Parity 四阶段全量落地）
- **Phase 4 · 视觉工艺、情景智能与模块化重构**：
  - **动态壁纸色彩适配与昼夜响应**：`AuroraTheme` / `AuroraBackdropView` 通过 `WallpaperColors`（API 27+）与 `HINT_SUPPORTS_DARK_TEXT` 实时抽取系统壁纸主辅色并自动调节文字对比度；`MainActivity` 监听壁纸色彩变化无缝刷新配色。
  - **真 Material You 单色图标 & Anycons 极简符号（Shape Mode 9）**：`IconRenderer` 支持 Android 13+ `AdaptiveIconDrawable.getMonochrome()` 单色着色与 `icon_size_scale_v1`（`80%–125%` 滑块调节）；新增 [`AnyconRenderer`](src/com/niagara/local/AnyconRenderer.java) 为 20 类常见应用语义绘制统一线性矢量符号，并提供可搜索 4 列自定义图标网格选择器。
  - **情景智能推荐与搜索增强**：[`ContextSuggestionEngine`](src/com/niagara/local/ContextSuggestionEngine.java) 通过 `AudioDeviceCallback` 被动监听有线/蓝牙耳机连接，在首页动态呈现最常使用的音乐/播客胶囊；[`SearchController`](src/com/niagara/local/SearchController.java) 支持 22 项系统快捷设置直达与可选唯一命中自动启动（默认关闭）。
  - **通用「添加网页快捷方式」& `MainActivity` 架构瘦身**：移除早期的硬编码网页快捷方式自动注入，在控制中心与 [`AppRepository`](src/com/niagara/local/AppRepository.java) 提供通用的网页快捷方式添加与管理；`MainActivity.java` 拆分为 7 大高内聚控制器，核心协调器由 7,700 余行大幅精简至约 2,130 行。
- **Phase 3 (v2.11.0) · 天气选城、7 日日程、指针时钟、通知摘要与防沉迷**：[`WeatherSyncEngine`](src/com/niagara/local/WeatherSyncEngine.java) 接入 Open-Meteo 城市搜索与 12 小时/5 日预报缓存；[`GlanceDetailPopup`](src/com/niagara/local/GlanceDetailPopup.java) 呈现天气、7 日日程与通知摘要浮层；[`NiagaraHeaderView`](src/com/niagara/local/NiagaraHeaderView.java) 新增经典指针表盘与无时钟模式；[`NotificationSummaryManager`](src/com/niagara/local/NotificationSummaryManager.java) 与 [`GestureLockService`](src/com/niagara/local/GestureLockService.java) 分别提供按需通知收纳/隐私脱敏及默认关闭的防沉迷提醒（Usage Breaker），首页系统状态栏隐藏同样默认关闭按需开启。
- **Phase 2 (v2.10.0) · 首页混排、微件堆叠、Pop-up 微件与双独立绑定**：[`HomeSlotStore`](src/com/niagara/local/HomeSlotStore.java) 支持应用/文件夹/固定快捷方式混排与原地拖拽排序；[`NiagaraWidgetStackView`](src/com/niagara/local/NiagaraWidgetStackView.java) 支持顶部最多 4 页横向微件堆叠；Pop-up 浮层支持每应用/文件夹独立绑定微件，悬浮圆钮轻点与上滑各支持 10 项动作独立绑定。
- **Phase 1 (v2.9.2) · 稳定性、120Hz 物理手感与深色通知打磨**：全面收敛空指针与内存泄漏风险，升级 `NiagaraWaveView` 物理插值与首页边缘耦合视差，补全通知深度直达兼容。

## 云端与本地构建
- **本地一键编译**：安装 Android SDK（`build-tools/34.0.0`、`platforms/android-34`）并配置 `ANDROID_HOME` 后运行 `./build.sh`（Linux/macOS）或 `./build.ps1`（Windows），自动输出 `com.niagara.local` 与 `com.niagara.loca2` 双版本 APK。
- **纯净 JVM 单元测试**：无需 Gradle 或模拟器，使用 `javac --release 8` 编译并运行 `tests/RunAllTests.java`，覆盖拼音检索引擎、首页混排槽位、通知摘要规则、即时计算单位换算及 Anycons 语义分类。
- **AI Agent 协作**：请参阅 [`AGENTS.md`](AGENTS.md) 了解模块化源码结构与 `--release 8` 编译规范。
