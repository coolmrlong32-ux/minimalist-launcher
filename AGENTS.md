# 极简桌面 (Minimalist Launcher · v3.2.4) — AI Agent 开发与构建规范

## 1. 项目概览
- **仓库名称**: `极简桌面`
- **当前版本**: `v3.2.4` (`versionCode: 324`，在 `v3.2.3` 基础上升级杂志衬线居中大时钟与锁屏无冒号风格、修复日落暮色浅字配色、为字母波浪导轨新增避让拇指悬浮大字母气泡与深色山峦高对比显色，并以原样高清为基准重构全部 8 套图标造型及液态玻璃文件夹，完整保留全部历史 Release)
- **技术栈**: 纯原生 Android Java (JDK 17 编译目标 `--release 8`，`minSdkVersion 26`，`targetSdkVersion 34`)，**无 Gradle 依赖**，直接通过 Android Build Tools (`aapt` + `javac` + `d8` + `zipalign` + `apksigner`) 毫秒级打包。
- **核心设计哲学**: 极简零冗余、单手拇指人体工学、120Hz 原生丝滑交互、零底部冗余横杠与零横滑浮层干扰（100% 专注系统原生后台与一键系统多任务操作）、首页媒体控制条零空窗稳定直达与多级播控兜底、顺应潮汐引擎「记忆后台」的后台零唤醒架构。

## 2. 目录与关键文件说明
- `AndroidManifest.xml` — 应用清单、权限声明（含可选 `PACKAGE_USAGE_STATS` 与 ColorOS 包可见性 `<queries>`）与四大组件注册。
- `build.ps1` / `build.sh` — Windows PowerShell 与 Linux/GitHub Actions 跨平台自动编译脚本（自动生成双包名版本：`com.niagara.local` 与 `com.niagara.loca2`）。
- `res/` — 矢量图标 (`drawable/ic_launcher.xml`)、应用名称与文案 (`values/strings.xml`)、主题样式 (`values/styles.xml`)、零事件唤醒无障碍配置 (`xml/accessibility.xml`)。
- `tests/` — 11 套纯 JVM 单元测试 (`ColorOsBackgroundPolicyTest` / `NotificationDisplayPolicyTest` / `WaveRailGeometryTest` / `IconContentAnalyzerTest` / `RecentAppsTrackerTest` / `PinyinEngineTest` / `QuickCalcEngineTest` / `LunarStatusEngineTest` / `WeatherSyncEngineTest` / `AppSearchEngineTest` / `AuroraThemeTest` / `RunAllTests`)。
- `src/com/niagara/local/` — 全部核心 Java 源码：
  - `MainActivity.java`: 主桌面容器、120Hz 高刷窗口模式锁定、两阶段异步冷启动、一体流列表适配器 (`StreamAdapter`，含 `ViewHolder` / 克隆卡片背景 / 缓存优先文件夹图标)、零空窗媒体会话双通道绑定与 BAL 直达、底部系统导航安全区放行与纯系统多任务后台调用。
  - `LauncherPrefsStore.java`: 线程安全的高频配置与 JSON 内存缓存中心、单次批量启动记录 (`recordAppLaunchBatched`) 与纯逻辑备份编解码。
  - `IconContentAnalyzer.java` / `IconShaper.java`: 纯 JVM 满幅内容框与边缘色分析器、60dp 高分 G2 连续曲率超椭圆 `Path` + `ALPHA_8` 遮罩塑形管线（AOSP `0.25f` 自适应图标、零白框满幅出血、API 33+ 原生 Monochrome 莫奈、Liquid Glass 26 与 3D 微立体）及后台懒加载。
  - `AppSearchEngine.java`: 纯 JVM 搜索打分、频次/近期决胜排序、多词快捷方式联合匹配（如 `微信 扫一扫` / `wx sys`）与高亮区间引擎。
  - `RecentAppsTracker.java`: 零后台唤醒增量 `UsageEvents` 最近应用追踪引擎（辅助搜索空态与排序精准度）。
  - `ColorOsBackgroundPolicy.java`: ColorOS 17 / Android 17 后台策略中心（OPlus 设备识别、智能记忆模式一次性迁移、线程优先级 `[-20, 19]` 守卫、通知三态检测与 ColorOS 设置直达链）。
  - `NiagaraHeaderView.java`: 融入 ListView 一体流顶部一览组件（4 种时钟排版含杂志衬线居中与锁屏无冒号、顶部日期天气一体行、农历/智能电量、矢量日程/便签、毛玻璃极简媒体控制条、微件托管与单手留白）。
  - `PopupCardController.java`: 统一锚点 Pop-up 浮层控制器（单容器背景模糊、居中对称矢量工具网格、App Pop-up 关联子应用集合、文件夹 Pop-up、API 34 BAL 通知直达与键盘动态限高快捷回复）。
  - `AppPickerSheet.java`: 统一底部多选器与拖拽排序弹窗组件（吸顶标题/搜索/字母筛选 + 82% 最大高度限制 + 拖拽实时槽位高亮）。
  - `VectorGlyphView.java`: 全桌面统一线性矢量图标渲染视图。
  - `WaveRailGeometry.java` / `NiagaraWaveView.java`: 单手拇指区短字母波浪导轨与避让手指悬浮大字母气泡（62dp 波幅、深色山峦高对比显色、dt 阻尼物理、左手镜像展开与动态系统手势排除区）。
  - `NiagaraCoinButton.java`: 悬浮灵动圆钮（搜索过渡渐隐、一键系统多任务后台、四向手势与长按控制中心）。
  - `SettingsSheetController.java`: 分组卡片式控制中心、4 项核心权限与 ColorOS 17 后台控制体检中心（滑块松手落盘、调色盘对比度自适配）。
  - `AuroraBackdropView.java` / `AuroraTheme.java`: 日出日落护眼壁纸与昼夜主题引擎（120Hz VSync 柔光、半分辨率异步场景位图、`onTrimMemory` 按需释放）。
  - `HeroStatusBarView.java` / `LunarStatusEngine.java` / `WeatherSyncEngine.java`: 顶部状态栏、按需智能电量、精准闰月农历节气与 `networkIO` 失败退避气象同步。
  - `NotificationHubService.java` / `GestureLockService.java` / `KeepAliveService.java` / `AppExecutors.java`: 后台线程快照构建与 Token 防护通知监听（含媒体通知双通道采集）、零事件唤醒无障碍服务、Android 17 合规可选前台守护、45 秒空闲自回收线程池（含独立 `networkIO`）。
  - `PinyinEngine.java` / `QuickCalcEngine.java` / `IconPackManager.java` / `WidgetHostHelper.java`: 词组级多音字与 T9 全词搜索、真实百分比/多单位内联计算器、安全关闭解析器的图标包管理与密度适配小组件托管。

## 3. Agent 修改与编译规范
1. **Java 8 与 API <= 34 兼容性**：必须通过 `javac --release 8` 且仅使用 `android-34` 公开 API（高于 API 26 的 API 均须显式 `Build.VERSION.SDK_INT` 守卫）。
2. **Java 类文件命名限制**：`src/com/niagara/local/` 下的 `.java` 文件名必须与文件内顶层类声明保持一致。
3. **签名密钥说明**：仓库已排除生产签名文件 `release.keystore`；本地或 CI 首次运行 `build.ps1` / `build.sh` 时若未检测到 `release.keystore`，会自动通过 `keytool` 生成测试签名完成打包。
4. **版本升级流程**：修改功能后，同步更新 `AndroidManifest.xml`、`build.sh`、`build.ps1`、`.github/workflows/build-apk.yml` 与 `SettingsSheetController.java`，并运行 `tests/RunAllTests` 与 `./build.sh` + `apksigner verify`。
