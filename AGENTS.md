# 极简桌面 (Minimalist Launcher · v3.1.0) — AI Agent 开发与构建规范

## 1. 项目概览
- **仓库名称**: `极简桌面`
- **当前版本**: `v3.1.0` (`versionCode: 310`，基于 `v2.9.0` 精简基线升级，完整保留历史 Release)
- **技术栈**: 纯原生 Android Java (JDK 17 编译目标 `--release 8`，`minSdkVersion 26`，`targetSdkVersion 34`)，**无 Gradle 依赖**，直接通过 Android Build Tools (`aapt` + `javac` + `d8` + `zipalign` + `apksigner`) 毫秒级打包。
- **核心设计哲学**: 极简零冗余、单手拇指人体工学、ColorOS 17 流体折叠堆叠多任务与底部快启、顺应潮汐引擎「记忆后台」的后台零唤醒架构。

## 2. 目录与关键文件说明
- `AndroidManifest.xml` — 应用清单、权限声明（含可选 `PACKAGE_USAGE_STATS` 与 ColorOS 包可见性 `<queries>`）与四大组件注册。
- `build.ps1` / `build.sh` — Windows PowerShell 与 Linux/GitHub Actions 跨平台自动编译脚本（自动生成双包名版本：`com.niagara.local` 与 `com.niagara.loca2`）。
- `res/` — 矢量图标 (`drawable/ic_launcher.xml`)、应用名称与文案 (`values/strings.xml`)、主题样式 (`values/styles.xml`)、零事件唤醒无障碍配置 (`xml/accessibility.xml`)。
- `tests/` — 纯 JVM 单元测试 (`ColorOsBackgroundPolicyTest` / `RecentAppsTrackerTest` / `RunAllTests`)。
- `src/com/niagara/local/` — 全部核心 Java 源码：
  - `MainActivity.java`: 主桌面容器、一体流列表适配器 (`StreamAdapter`)、可见期严格门控生命周期 (`onStart`/`onStop`/`onTrimMemory`)、折叠堆叠与底部快启协调。
  - `StackedRecentsOverlay.java`: ColorOS 17 风格折叠/堆叠式后台应用视图（扑克折扇透视、120Hz 跟手滑览、上滑关闭、下拉锁定、卡片未读通知与快捷胶囊、底部浮岛清理/系统后台切换）。
  - `BottomQuickDockBar.java`: ColorOS 17 风格底部流体滑条快启（防系统手势冲突，左右滑展开浮岛秒启「最后关闭/刚离开」应用与多步切最近应用，上滑拉出堆叠后台）。
  - `RecentAppsTracker.java`: 零后台唤醒最近应用与「最后关闭」队列追踪引擎（本地启动栈 + 划掉记录 + 前台按需 `UsageStatsManager` 融合）。
  - `ColorOsBackgroundPolicy.java`: ColorOS 17 / Android 17 后台策略中心（OPlus 设备识别、智能记忆模式一次性迁移、线程优先级 `[-20, 19]` 守卫、通知三态检测与 ColorOS 设置直达链）。
  - `NiagaraHeaderView.java`: 融入 ListView 一体流顶部一览组件（3 种时钟排版、农历/天气/智能电量、矢量日程/便签/极简媒体条、微件托管与单手留白）。
  - `PopupCardController.java`: 统一锚点 Pop-up 浮层控制器（App Pop-up 关联子应用集合、文件夹 Pop-up、通知与内联快捷回复、矢量工具条与背景模糊）。
  - `AppPickerSheet.java`: 统一底部多选器与拖拽排序弹窗组件（吸顶标题/搜索/字母筛选 + 82% 最大高度限制）。
  - `VectorGlyphView.java`: 全桌面统一线性矢量图标渲染视图。
  - `NiagaraWaveView.java`: 自适应字母流体波浪导轨、左手镜像展开与动态系统手势排除区。
  - `NiagaraCoinButton.java`: 悬浮灵动圆钮（搜索过渡渐隐、四向手势与长按控制中心）。
  - `SettingsSheetController.java`: 分组卡片式控制中心、4 项核心权限与 ColorOS 17 后台控制体检中心。
  - `AuroraBackdropView.java` / `AuroraTheme.java`: 日出日落护眼壁纸与昼夜主题引擎（支持 `onTrimMemory` 按需释放壁纸缓存位图）。
  - `HeroStatusBarView.java` / `LunarStatusEngine.java` / `WeatherSyncEngine.java`: 顶部状态栏、按需智能电量、农历节气与本地气象同步。
  - `NotificationHubService.java` / `GestureLockService.java` / `KeepAliveService.java` / `AppExecutors.java`: 前台门控通知监听与断连自愈、零事件唤醒无障碍服务、Android 17 合规可选前台守护、45 秒空闲自回收线程池。
  - `PinyinEngine.java` / `QuickCalcEngine.java` / `IconPackManager.java` / `WidgetHostHelper.java`: 拼音/T9 搜索、内联计算器、图标造型重塑与小组件托管。

## 3. Agent 修改与编译规范
1. **Java 8 与 API <= 34 兼容性**：必须通过 `javac --release 8` 且仅使用 `android-34` 公开 API（高于 API 26 的 API 均须显式 `Build.VERSION.SDK_INT` 守卫）。
2. **Java 类文件命名限制**：`src/com/niagara/local/` 下的 `.java` 文件名必须与文件内顶层类声明保持一致。
3. **签名密钥说明**：仓库已排除生产签名文件 `release.keystore`；本地或 CI 首次运行 `build.ps1` / `build.sh` 时若未检测到 `release.keystore`，会自动通过 `keytool` 生成测试签名完成打包。
4. **版本升级流程**：修改功能后，同步更新 `AndroidManifest.xml`、`build.sh`、`build.ps1`、`.github/workflows/build-apk.yml` 与 `SettingsSheetController.java`，并运行 `tests/RunAllTests` 与 `./build.sh` + `apksigner verify`。
