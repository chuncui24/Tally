# 柏芸记账全量 UI 对齐 MIUIX OS4 最新设计 — 设计文档

## 1. 意图与背景
柏芸记账当前由两套 UI 架构混拼而成：
- 39 个 Jetpack Compose 文件（约 28,000 行）停留在 `miuix 0.8.8` + 第三方 `haze 1.5.2` + 大量手写毛玻璃/模糊代码（`MiuixWallpaperGlass`、`MiuixTopBarBlurView`、`MiuixGlassBackdropView`、`MiuixFloatingNavBar`、`MiuixSlidingTabRow`）。
- 4 个核心主 Tab（预算 `BudgetFragment`、资产 `AssetsFragment`、明细 `DetailsFragment`、统计 `StatsFragment`）及 `AiChatActivity`、`AutoTrackConfirmActivity`、`InstallmentDetailActivity` 等仍为 Java XML，依赖 2,906 行的 `MiuixViewStyler` 动态套壳。

本次改造以**当前工作区状态为基线**（保留未提交的 `SuperIslandNotifier`、去高级限制等改动），正式移除自定义壁纸模式，将全部应用 UI 统一升级至最新 **MIUIX OS4（`top.yukonga.miuix.kmp:*:0.9.5-rc05` 或实施时 Maven Central 最新 `0.9.5` 正式/RC 版）** 全套官方模块，实现原汁原味的液态玻璃（`miuix-glass`）、单遍实时背景模糊（`miuix-blur` `LayerBackdrop`）、陀螺仪动态边缘高光（`miuix-material` `TiltLight` / `EdgeStroke`）、真实超椭圆（`miuix-squircle`）、官方配色控制器（`ThemeController`）、新一代设置项（`miuix-preference`）、可变符号图标（`miuix-icons-symbol`）与原生导航栈（`miuix-nav`），彻底消除 Compose 与 XML 割裂。

## 2. 目标、非目标与反目标

### 目标（Goals）
1. **工具链与依赖全面升级**：升级至 `miuix 0.9.5-rc05`（或更新的 `0.9.5` 正式/RC 版）全套 Android 模块（`miuix-ui-android`、`miuix-glass-android`、`miuix-blur-android`、`miuix-material-android`、`miuix-preference-android`、`miuix-squircle-android`、`miuix-icons-symbol-android`、`miuix-nav-android`），对应升级 `Kotlin 2.5.0`、`AGP 9.1.1`、`Gradle 9.3.1`（`compileSdk` 对齐依赖要求），完全移除 `dev.chrisbanes.haze`。
2. **正式移除自定义壁纸模式并升级 OS4 主题体系**：清理全项目自定义壁纸与裸露文字极性/阴影分支；基于 `ThemeController` 实现「深浅色 + 配色来源（官方默认 / 系统 Monet / 自定义种子色）+ OS4 调色板风格（`ThemePaletteStyle`，默认 `Cmf`）+ 陀螺仪边缘高光开关」完整主题体验。
3. **全部既有 Compose 页面切换为 OS4 官方组件**：顶栏、底栏、弹窗、抽屉、分段标签、卡片、输入框、设置项、导航转场全部采用 `miuix-glass` / `miuix-preference` / `miuix-nav` / `miuix-squircle` / `miuix-icons-symbol`。
4. **首页统一 Compose 壳 + 4 个 XML 主 Tab + 剩余独立 XML 页全部迁至纯 Compose OS4**：5 个主 Tab 共享同一个根 `LayerBackdrop`，底部官方 `GlassNavigationBar` 对所有主界面提供真实实时液态折射。
5. **全业务能力零退化**：记账、三态日历、多账本、AA 多人同步、预算/详细预算/目标、资产/负债/借出/分期/转移/活期计息、明细筛选、统计图表、AI 记账（文本/语音/截图 OCR/草稿）、无障碍自动记账与向量学习、WebDAV 自动同步、极简模式、演示模式、隐藏加班开关、超级岛通知、触感反馈全部完整保留。

### 非目标（Non-Goals）
- 不改动 Room 数据库 Schema、Entity/DAO、`FinanceViewModel` 核心逻辑、WebDAV 同步协议、ONNX 向量引擎、Xposed Hook 或 `aa-sync-worker`。
- 不改造 5 个桌面微件（RemoteViews）及 `window_confirm_transaction.xml`（供 `QuickAddTileService` 与 `FloatingConfirmWindowHelper` 复用）。
- 不保留历史非 Miuix 传统主题和自定义壁纸模式（对用户旧 SharedPreferences 自动静默回落到标准 Miuix 主题，不崩溃）。

### 反目标（Anti-Goals）
- 不允许仅靠改色/改圆角或继续手写 `RenderNode` 模拟来替代官方 `miuix-glass` / `miuix-blur` / `miuix-material`。
- 不允许破坏 Android 8–12（API 26–32）的安装与运行稳定性。
- 不允许违反 `AGENTS.md` 约定（自动记账透明遮罩与卡片分离、渠道词过滤、写库触发 WebDAV 自动同步、不提交 `build.cmd` 和 `gradle.properties`）。
- 不允许跨里程碑堆积不可编译代码；每个里程碑结束都必须完整编译通过并验证。

## 3. 关键约束
- **工作区基线**：基于当前 `d:\Tally` 工作区（保留现有未提交改动）。
- **SDK 兼容**：`minSdk = 26` + `<uses-sdk tools:overrideLibrary="top.yukonga.miuix.kmp.blur" />`；所有调用 `miuix-blur` / `TiltLight` 的封装层在 API < 33 安全降级。
- **混编要求**：项目为 Java 11 + Kotlin 2.5.0 混编，Room 仍使用 Java `annotationProcessor`，升级 AGP 9.x / Gradle 9.x 时必须验证 Room 注解处理与 ViewBinding/Compose 协同正常。
- **跨应用透明浮窗约束**：`AutoTrackConfirmActivity` 浮于微信/支付宝等第三方 App 之上，无法通过应用内 `LayerBackdrop` 采集外部 App 画面；其 OS4 玻璃质感采用透明 Activity + 独立遮罩/卡片兄弟分层 + `Squircle` + `EdgeStroke` + Android 12+ 窗口级模糊或高通透玻璃材质实现，同时保留输入法优先返回、拖拽仅改遮罩 alpha 与边缘小把手最小化。

## 4. 方案对比与选定
- **方案一（已选定）：全量纯 Compose MIUIX OS4，分 3 个独立里程碑落地**
  - 彻底统一为纯 Compose + `miuix 0.9.5` 全套官方组件，首页 5 Tab 共享 `LayerBackdrop` 驱动底部 `GlassNavigationBar`，最终退休 `MiuixViewStyler` 与全部手写毛玻璃。
- **方案二（放弃）：仅升级 Compose 页，4 个主 Tab 保留 XML + `MiuixViewStyler` 换肤**
  - 4 个高频主 Tab 无法享受真实 `miuix-glass` 折射、`GlassPress`、`TiltLight` 与 `GlassSegmentedTabRow`，新旧割裂严重。

## 5. 架构与分阶段设计

### 5.1 OS4 核心组件与主题映射
| 模块 | 旧实现 (`0.8.8`) | OS4 新实现 (`0.9.5`) |
|---|---|---|
| 主题配色 | 手写 `resolveMiuixColors` | `ThemeController(colorSchemeMode, keyColor, colorSpec = Spec2025, paletteStyle)` + 保留 `FinanceColors`（收入红/支出绿/警告橙） |
| 主题设置项 | 深浅色 + Monet 开关 | **深浅色**（跟随系统/浅色/深色）+ **配色来源**（官方默认 / 系统 Monet / 自定义种子色）+ **种子色选择**（精选预设色板 + 官方 `ColorPalette` 自由取色，系统 Monet 下可选是否用系统强调色驱动调色板风格）+ **OS4 调色板风格**（`Cmf` 默认及全部官方风格）+ **动态边缘高光**（`TiltLight` 开关，API 33+） |
| 实时模糊源 | `Haze` + 手写 `MiuixWallpaperGlass` / `MiuixTopBarBlurView` / `MiuixGlassBackdropView` | `rememberLayerBackdrop()` + `Modifier.layerBackdrop()` 经由 `LocalMiuixBackdrop` 下发 |
| 顶栏 | `TopAppBar` + `HazeProgressive` + `MiuixTopBarCircleButton` | `GlassTopAppBar` + `GlassIconButton` |
| 底部悬浮栏 | 手写 `MiuixFloatingNavBar` | `GlassNavigationBar` + `GlassNavigationItem` |
| 分段标签 | 手写 `MiuixSlidingTabRow` | `GlassSegmentedTabRow` / `GlassTabRow` |
| 卡片与表单 | `Card` / `miuixLiveGlass` / `TextField` | `Card`（`miuix-squircle` 超椭圆）+ 强调浮层/容器 `GlassCard` / `GlassPanel` / `GlassSurface` + `GlassTextField` + `GlassFloatingActionButton` / `GlassFloatingToolbar` + `GlassPress` + `EdgeStroke`/`TiltLight` |
| 弹窗与菜单 | `SuperDialog` / `WindowDialog` / `SuperBottomSheet` | `GlassDialog`、`GlassBottomSheet`、`GlassPopup`、`GlassDropdownPopup`、`GlassTransformPopup` |
| 设置项 | `SuperArrow` / `SuperSwitch` / `SuperDropdown` | `ArrowPreference`、`SwitchPreference`、`CheckboxPreference`、`RadioButtonPreference`、`SliderPreference`、`GlassDropdownPreference` |
| 图标 | `MiuixIcons.Regular.*` | `MiuixIcons.Symbol.*` |
| 页面内导航 | 手写 `MiuixNavStack.kt` | `miuix-nav`（`NavDisplay`、`NavController`、预测返回与展开转场） |

### 5.2 三阶段里程碑

#### 里程碑 1：工具链与 OS4 底座 + 全部 39 个现有 Compose 页 + 全局玻璃底栏
1. **升级构建栈**：更新 `gradle-wrapper.properties`、`libs.versions.toml`、`app/build.gradle.kts`、`AndroidManifest.xml`，接入 `miuix 0.9.5` 全部 8 个模块，移除 `haze`。
2. **重写主题与配置层**：重构 `ThemeConfig.kt`（新增配色来源、种子色 ARGB、调色板风格、`TiltLight` 开关持久化；移除自定义壁纸相关活动逻辑并兼容旧配置静默回落）、`BudgetMiuixTheme.kt`、`MiuixThemeColors.kt`、`MiuixThemeSettingsScreen.kt`。
3. **重写核心脚手架与通用控件**：重写 `MiuixAdaptiveScaffold.kt`、`MiuixFloatingNavBar.kt`、`MiuixSlidingTabRow.kt`、`MiuixNavStack.kt`。
4. **全量迁移 39 个既有 `.kt` 文件**：`MiuixRecordPage` 及 `miuix/record/*`、`MiuixSettingsScreen` 及全部 `MiuixSettingsSubPages*` / `MiuixExtraSubPages*` / `MiuixAboutSubPages` / `MiuixSettingsExtraPages`、9 个独立管理 Activity 以及全部弹窗助手。
5. **验收**：`assembleDebug` 编译通过，零 `0.8.8` 与 `haze` 残留；API 37 模拟器验证记账 Tab、设置树、所有独立管理页与主题种子色/`Cmf` 切换均正常。

#### 里程碑 2：首页统一 Compose 壳 + 4 个核心 XML 主 Tab 迁至纯 Compose OS4
1. **首页根容器统一（`MainActivity` → `MiuixMainShell`）**：顶层 `rememberLayerBackdrop()` 包裹 5 个主 Tab，底部 `GlassNavigationBar` 直接实时采样折射全部主 Tab。
2. **4 个主 Tab 按序纯 Compose 重写（1:1 既有功能对等）**：`MiuixBudgetPage.kt`、`MiuixAssetsPage.kt`、`MiuixDetailsPage.kt`、`MiuixStatsPage.kt`。

#### 里程碑 3：剩余独立 XML 页面收尾 & 历史换肤代码清理
1. `AiChatActivity` → `MiuixAiChatScreen.kt`
2. `AutoTrackConfirmActivity` → `MiuixAutoTrackConfirmScreen.kt`（保留 `window_confirm_transaction.xml` 原样）
3. `InstallmentDetailActivity`、`ImageViewerActivity`、`PhotoActionActivity`、`YearCalendarActivity` 迁至 Compose OS4
4. 清理旧 XML 换肤代码与已替代的 Java/XML 文件

## 6. 留给实施阶段决定的工程细节
- 实施前检查 Maven Central 是否有比本机已缓存 `0.9.5-rc05` 更新且可稳定编译的 `0.9.5*` 版本，若有则优先使用最新，否则锁定 `0.9.5-rc05`。
- 预算与统计底栏图标优先映射 `MiuixIcons.Symbol.*` 中语义清晰的官方图标（如 `Wallet` / `DigitalStatistics`）。
- 各 Compose 页面内部 State/UiModel 拆分、列表稳定 key、组件默认间距与动画曲线均遵循 `miuix-glass` / `miuix-ui` 官方默认值。
