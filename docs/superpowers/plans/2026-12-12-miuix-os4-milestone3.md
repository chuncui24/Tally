# MIUIX OS4 Milestone 3 Implementation Plan

- [ ] **Step 0**: Save Milestone 3 plan, wrap `MiuixMainShell` root `Scaffold` with `LocalMiuixInRootScaffold provides true`, add `applyOs4SystemBars` / `MiuixOs4SystemBars.apply` to `MiuixOs4Helpers.kt`, clean `MiuixDatePickerHelper.kt`.
- [ ] **Step 1**: Migrate the 4 simple utility Activities (`ImageViewerActivity`, `PhotoActionActivity` cleanup, `InstallmentDetailActivity`, `YearCalendarActivity`) to pure Compose OS4.
- [ ] **Step 2**: Migrate `AiChatActivity` (`MiuixAiChatScreen.kt` + `AiChatActivity.java`) to pure Compose OS4 with 1:1 feature parity (no top-bar model switcher).
- [ ] **Step 3**: Migrate `AutoTrackConfirmActivity` (`MiuixAutoTrackConfirmScreen.kt` + `AutoTrackConfirmActivity.java`) to pure Compose OS4 (sibling scrim & card, IME-first Back, 3 animated pages, `window_confirm_transaction.xml` untouched).
- [ ] **Step 4**: Safe legacy cleanup (extract `CalendarDateUtils.kt`, replace `DetailsAdapter` in `ThreeStateCalendar.kt`, remove legacy `MiuixRecordPage` View class, migrate `applySystemBars` & `ThemeConfig`, clean `CustomMarkerView` & `CategoryAdapter`, delete verified-dead Fragments/Views/glass helpers, slim `MiuixViewStyler.kt`).
- [ ] **Step 5**: Full end-to-end verification (`:app:testDebugUnitTest :app:assembleDebug`, static audit, widget/overlay untouched check, `adb` smoke test if attached).
