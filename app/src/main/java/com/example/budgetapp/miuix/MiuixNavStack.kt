package com.example.budgetapp.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey

@Stable
internal class MiuixNavStackState<T>(initialRoute: T) {
    val backStack: SnapshotStateList<T> = mutableStateListOf(initialRoute)

    val canPop: Boolean get() = backStack.size > 1
    val currentRoute: T get() = backStack.last()

    fun push(route: T) {
        backStack.add(route)
    }

    fun pop(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }
}

@Composable
internal fun <T> rememberMiuixNavStackState(initialRoute: T): MiuixNavStackState<T> =
    remember { MiuixNavStackState(initialRoute) }

/**
 * OS4 hierarchical navigation host powered by official `miuix-nav` [NavDisplay].
 */
@Suppress("UNCHECKED_CAST")
@Composable
internal fun <T : NavKey> MiuixNavStackHost(
    state: MiuixNavStackState<T>,
    modifier: Modifier = Modifier,
    onPoppedToRoot: () -> Unit = {},
    content: @Composable (route: T) -> Unit
) {
    NavDisplay(
        backStack = state.backStack as SnapshotStateList<NavKey>,
        modifier = modifier,
        onBack = {
            if (state.pop() && state.backStack.size == 1) {
                onPoppedToRoot()
            }
        }
    ) {
        entry<MiuixSettingsRoute.Root> { content(it as T) }
        entry<MiuixSettingsRoute.ThemeSettings> { content(it as T) }
        entry<MiuixSettingsRoute.DefaultPage> { content(it as T) }
        entry<MiuixSettingsRoute.HapticSettings> { content(it as T) }
        entry<MiuixSettingsRoute.CategorySettings> { content(it as T) }
        entry<MiuixSettingsRoute.BudgetManagement> { content(it as T) }
        entry<MiuixSettingsRoute.AutoAsset> { content(it as T) }
        entry<MiuixSettingsRoute.AssetCategorySettings> { content(it as T) }
        entry<MiuixSettingsRoute.CurrencySettings> { content(it as T) }
        entry<MiuixSettingsRoute.RecurringTransaction> { content(it as T) }
        entry<MiuixSettingsRoute.AutoRenewal> { content(it as T) }
        entry<MiuixSettingsRoute.OvertimeSettings> { content(it as T) }
        entry<MiuixSettingsRoute.AiSetting> { content(it as T) }
        entry<MiuixSettingsRoute.AiModelManager> { content(it as T) }
        entry<MiuixSettingsRoute.AiCategoryRule> { content(it as T) }
        entry<MiuixSettingsRoute.AiGuide> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackLog> { content(it as T) }
        entry<MiuixSettingsRoute.BackupRestore> { content(it as T) }
        entry<MiuixSettingsRoute.WebdavSettings> { content(it as T) }
        entry<MiuixSettingsRoute.PhotoBackup> { content(it as T) }
        entry<MiuixSettingsRoute.SecuritySettings> { content(it as T) }
        entry<MiuixSettingsRoute.About> { content(it as T) }
        entry<MiuixSettingsRoute.UserNotice> { content(it as T) }
        entry<MiuixSettingsRoute.PrivacyPolicy> { content(it as T) }
        entry<MiuixSettingsRoute.OpenSourceLicense> { content(it as T) }
        entry<MiuixSettingsRoute.Donate> { content(it as T) }
        entry<MiuixSettingsRoute.KeywordSetting> { content(it as T) }
    }
}

internal sealed interface MiuixSettingsRoute : NavKey {
    data object Root : MiuixSettingsRoute
    data object ThemeSettings : MiuixSettingsRoute
    data object DefaultPage : MiuixSettingsRoute
    data object HapticSettings : MiuixSettingsRoute
    data object CategorySettings : MiuixSettingsRoute
    data object BudgetManagement : MiuixSettingsRoute
    data object AutoAsset : MiuixSettingsRoute
    data object AssetCategorySettings : MiuixSettingsRoute
    data object CurrencySettings : MiuixSettingsRoute
    data object RecurringTransaction : MiuixSettingsRoute
    data object AutoRenewal : MiuixSettingsRoute
    data object OvertimeSettings : MiuixSettingsRoute
    data object AiSetting : MiuixSettingsRoute
    data class AiModelManager(val modelType: String = "") : MiuixSettingsRoute
    data object AiCategoryRule : MiuixSettingsRoute
    data object AiGuide : MiuixSettingsRoute
    data object AutoTrackLog : MiuixSettingsRoute
    data object ScreenshotSettings : MiuixSettingsRoute
    data object RecognitionSettings : MiuixSettingsRoute
    data object KeepAliveSettings : MiuixSettingsRoute
    data object McpSettings : MiuixSettingsRoute
    data object BackupRestore : MiuixSettingsRoute
    data object WebdavSettings : MiuixSettingsRoute
    data object PhotoBackup : MiuixSettingsRoute
    data object SecuritySettings : MiuixSettingsRoute
    data object About : MiuixSettingsRoute
    data object UserNotice : MiuixSettingsRoute
    data object PrivacyPolicy : MiuixSettingsRoute
    data object OpenSourceLicense : MiuixSettingsRoute
    data object KeywordSetting : MiuixSettingsRoute
}

internal val LocalMiuixSettingsNavigator = compositionLocalOf<((MiuixSettingsRoute) -> Unit)?> { null }
