# 极简桌面 (Minimalist Launcher · v3.0.0) — AI Agent 开发与构建规范

## 1. 项目概览
- **仓库名称**: `极简桌面`
- **当前版本**: `v3.0.0` (`versionCode: 300`)
- **技术栈**: 纯原生 Android Java (JDK 17 编译目标 `--release 8`，`minSdkVersion 26`，`targetSdkVersion 34`)，**无 Gradle 依赖**，直接通过 Android Build Tools (`aapt` + `javac` + `d8` + `zipalign` + `apksigner`) 毫秒级打包。
- **核心设计哲学**: 极简零冗余、单手拇指人体工学、120Hz 流体动画与过渡、零后台无谓唤醒。

## 2. 目录与模块化源码结构
- `AndroidManifest.xml` — 应用清单、权限声明与四大组件注册（桌面 Home、无障碍手势与防沉迷服务、通知监听与摘要服务、常驻保活服务）。
- `build.ps1` / `build.sh` — Windows PowerShell 与 Linux/GitHub Actions 自动编译脚本（输出双包名版本：`com.niagara.local` 与 `com.niagara.loca2`）。
- `res/` — 矢量图标 (`drawable/ic_launcher.xml`)、应用名称与文案 (`values/strings.xml`)、主题样式 (`values/styles.xml`)、无障碍配置 (`xml/accessibility.xml`)。
- `tests/` — 纯 JVM 单元测试 (`PinyinEngineTest` / `HomeSlotStoreTest` / `NotificationSummaryTest` / `QuickCalcEngineTest` / `AnyconCategoryTest` / `RunAllTests`)。
- `src/com/niagara/local/` — 全部核心 Java 源码：
  - `MainActivity.java`: 轻量生命周期协调器、Insets/IME 120Hz 联动、`WallpaperColors` 监听、Predictive Back 与协调中心宿主。
  - `IconRenderer.java` / `AnyconRenderer.java` / `IconPackManager.java`: 10 种图标造型、真 Material You 单色 Monet 着色、20 类语义 Anycons 符号、缩放滑块与可搜索 4 列自定义图标选择器。
  - `AppRepository.java` / `HomeSlotStore.java`: 应用扫描与磁盘缓存、分身隔离、弹出式文件夹/App Pop-up 集合与通用网页快捷方式 (`web_shortcuts_v1`)。
  - `SearchController.java` / `PinyinEngine.java` / `QuickCalcEngine.java`: 贴键盘搜索、22 项系统快捷设置直达、多音字拼音/T9 检索与科学计算/单位换算。
  - `HomeStreamAdapter.java` / `NiagaraWaveView.java` / `HomeGestureRouter.java`: 首页一体流适配器、字母波浪物理耦合、全域滑动手势、原地拖拽排序与悬浮圆钮双独立动作。
  - `MediaAgendaController.java` / `NiagaraHeaderView.java` / `GlanceDetailPopup.java`: 一览头部、指针表盘、7 日日程、Open-Meteo 天气城市搜索、媒体会话与通知摘要/防沉迷配置。
  - `ContextSuggestionEngine.java`: 基于 `AudioDeviceCallback` 的零轮询情景音频应用推荐。
  - `NotificationHubService.java` / `NotificationSummaryManager.java` / `GestureLockService.java` / `KeepAliveService.java`: 通知监听、按需摘要收纳、隐私脱敏、无障碍锁屏/多任务及可选 Usage Breaker。
  - `SettingsSheetController.java` / `PopupCardController.java` / `AppPickerSheet.java` / `VectorGlyphView.java` / `WidgetHostHelper.java` / `NiagaraWidgetStackView.java` / `AuroraTheme.java` / `AuroraBackdropView.java` / `HeroStatusBarView.java` / `LunarStatusEngine.java`: UI 浮层、控制中心、微件堆叠、动态壁纸取色与主题画布。

## 3. Agent 修改与编译规范
1. **Java 8 与 API <= 34 兼容性**：必须通过 `javac --release 8` 且仅使用 `android-34` 公开 API（高于 API 26 的 API 如 `WallpaperColors`、`AdaptiveIconDrawable.getMonochrome`、`AudioDeviceInfo.TYPE_BLE_HEADSET`、`OnBackAnimationCallback` 等均须显式 `Build.VERSION.SDK_INT` 守卫）。
2. **签名密钥说明**：仓库已排除生产签名文件 `release.keystore`；本地或 CI 首次运行 `build.ps1` / `build.sh` 时会自动生成测试签名完成打包。
3. **版本升级流程**：同步更新 `AndroidManifest.xml`、`build.sh`、`build.ps1`、`.github/workflows/build-apk.yml` 与 `SettingsSheetController.java` 默认版本号，并运行 `tests/RunAllTests` 与 `./build.sh` + `apksigner verify`。
