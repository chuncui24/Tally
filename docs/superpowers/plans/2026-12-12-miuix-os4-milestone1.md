# MIUIX OS4 全量 UI 升级 — 里程碑 1 实施计划

> **Goal:** 将构建工具链、OS4 主题底座、全局底部玻璃导航以及全部 39 个现有 Compose 页面与弹窗助手升级至 `miuix 0.9.5` OS4 官方实现，并保持 `minSdk = 26` 与全业务零退化。

- [x] Task 0: 落盘设计文档与里程碑 1 实施计划
- [x] Task 1: 升级 Gradle/AGP/Kotlin 与 `miuix 0.9.5` 全套 8 个模块，移除 `haze`，配置 `AndroidManifest.xml`
- [x] Task 2: 重写 OS4 主题配置 (`ThemeConfig.kt` + `ThemeConfigTest.kt`)、`ThemeController` (`MiuixThemeColors.kt`, `BudgetMiuixTheme.kt`) 与主题设置页 (`MiuixThemeSettingsScreen.kt`)
- [x] Task 3: 重写 OS4 核心基础设施 (`MiuixOs4Helpers.kt`, `MiuixAdaptiveScaffold.kt`, `MiuixSlidingTabRow.kt`, `MiuixFloatingNavBar.kt`, `MiuixNavStack.kt`, `MiuixHazeScrollHost.kt`, `MiuixViewStyler.kt`, `MainActivity.java`)
- [x] Task 4: 迁移记账主 Tab (`miuix/record/*`) 并删除 `RecordWallpaperStyle.kt`
- [x] Task 5: 迁移全部设置页与二/三级子页面 (`MiuixSettingsScreen.kt` 及 `MiuixSettingsSubPages*` / `MiuixExtraSubPages*` / `MiuixAboutSubPages` / `MiuixSettingsExtraPages`)
- [x] Task 6: 迁移全部 9 个独立 Compose Activity 与 5 个弹窗助手
- [x] Task 7: 全量静态检查、单元测试 (`testDebugUnitTest`) 与 Debug 构建 (`assembleDebug`) 验证
