package com.example.budgetapp.util

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

object ThemeConfig {
    const val PREFS_NAME = "app_prefs"
    const val KEY_THEME_MODE = "theme_mode"
    const val KEY_MIUIX_COLOR_MODE = "miuix_color_mode"
    const val KEY_MIUIX_TOPBAR_STYLE = "miuix_topbar_style"
    const val KEY_MIUIX_CUSTOM_BG_ENABLED = "miuix_custom_bg_enabled"
    const val KEY_MIUIX_CUSTOM_BG_DAY = "miuix_custom_bg_day_uri"
    const val KEY_MIUIX_CUSTOM_BG_NIGHT = "miuix_custom_bg_night_uri"

    const val THEME_MODE_CUSTOM_BG = 3
    const val THEME_MODE_MIUIX = 4

    const val KEY_MIUIX_COLOR_SOURCE = "miuix_color_source"
    const val KEY_MIUIX_SEED_COLOR = "miuix_seed_color"
    const val KEY_MIUIX_PALETTE_STYLE = "miuix_palette_style"
    const val KEY_MIUIX_MONET_USE_PALETTE_STYLE = "miuix_monet_use_palette_style"
    const val KEY_MIUIX_TILT_LIGHT_ENABLED = "miuix_tilt_light_enabled"

    const val MIUIX_COLOR_SOURCE_DEFAULT = 0
    const val MIUIX_COLOR_SOURCE_MONET = 1
    const val MIUIX_COLOR_SOURCE_SEED = 2

    const val DEFAULT_MIUIX_SEED_COLOR = 0xFF3482FF.toInt()

    @JvmStatic
    val MIUIX_COLOR_SOURCE_LABELS = arrayOf(
        "官方默认",
        "系统 Monet",
        "自定义种子色"
    )

    @JvmStatic
    val MIUIX_PALETTE_STYLE_LABELS = arrayOf(
        "CMF (OS4)",
        "TonalSpot",
        "Vibrant",
        "Expressive",
        "Neutral",
        "Fidelity",
        "Monochrome",
        "Content",
        "Rainbow",
        "FruitSalad"
    )

    @JvmStatic
    val MIUIX_PRESET_SEED_COLORS = intArrayOf(
        0xFF3482FF.toInt(), // HyperOS Blue
        0xFF24B47E.toInt(), // Emerald
        0xFF7C4DFF.toInt(), // Iris Purple
        0xFFFF6B60.toInt(), // Coral Red
        0xFFFB8C00.toInt(), // Amber
        0xFF00ACC1.toInt()  // Cyan
    )

    const val MIUIX_TOPBAR_NONE = 0
    const val MIUIX_TOPBAR_GRADIENT_BLUR = 1

    @JvmStatic
    val MIUIX_TOPBAR_STYLE_LABELS = arrayOf(
        "无效果",
        "渐变模糊"
    )

    const val MIUIX_COLOR_SYSTEM = 0
    const val MIUIX_COLOR_LIGHT = 1
    const val MIUIX_COLOR_DARK = 2
    const val MIUIX_COLOR_MONET_SYSTEM = 3
    const val MIUIX_COLOR_MONET_LIGHT = 4
    const val MIUIX_COLOR_MONET_DARK = 5

    @JvmStatic
    val MIUIX_COLOR_MODE_LABELS = arrayOf(
        "跟随系统",
        "浅色模式",
        "深色模式",
        "Monet 动态取色（跟随系统）",
        "Monet 动态取色（浅色）",
        "Monet 动态取色（深色）"
    )

    @JvmStatic
    fun getSafeInt(prefs: SharedPreferences, key: String, defValue: Int): Int {
        return try {
            prefs.getInt(key, defValue)
        } catch (_: ClassCastException) {
            try {
                val parsed = prefs.getString(key, defValue.toString())?.toInt() ?: defValue
                prefs.edit().putInt(key, parsed).apply()
                parsed
            } catch (_: Exception) {
                defValue
            }
        }
    }

    @JvmStatic
    fun ensureMiuixMode(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureMiuixMode(prefs)
    }

    internal fun ensureMiuixMode(prefs: SharedPreferences) {
        val stored = getSafeInt(prefs, KEY_THEME_MODE, THEME_MODE_MIUIX)
        if (stored != THEME_MODE_MIUIX) {
            val editor = prefs.edit().putInt(KEY_THEME_MODE, THEME_MODE_MIUIX)
            if (!prefs.contains(KEY_MIUIX_COLOR_MODE)) {
                val mappedColorMode = when (stored) {
                    AppCompatDelegate.MODE_NIGHT_NO -> MIUIX_COLOR_LIGHT
                    AppCompatDelegate.MODE_NIGHT_YES -> MIUIX_COLOR_DARK
                    else -> MIUIX_COLOR_SYSTEM
                }
                editor.putInt(KEY_MIUIX_COLOR_MODE, mappedColorMode)
            }
            if (stored == THEME_MODE_CUSTOM_BG) {
                val legacyDay = prefs.getString("custom_bg_day_uri", null)
                val legacyNight = prefs.getString("custom_bg_night_uri", null)
                if (legacyDay != null && prefs.getString(KEY_MIUIX_CUSTOM_BG_DAY, null) == null) {
                    editor.putString(KEY_MIUIX_CUSTOM_BG_DAY, legacyDay)
                }
                if (legacyNight != null && prefs.getString(KEY_MIUIX_CUSTOM_BG_NIGHT, null) == null) {
                    editor.putString(KEY_MIUIX_CUSTOM_BG_NIGHT, legacyNight)
                }
                if (legacyDay != null || legacyNight != null) {
                    editor.putBoolean(KEY_MIUIX_CUSTOM_BG_ENABLED, true)
                }
            }
            editor.apply()
        }
    }

    @JvmStatic
    fun getThemeMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return resolveThemeMode(prefs)
    }

    internal fun resolveThemeMode(prefs: SharedPreferences): Int {
        ensureMiuixMode(prefs)
        return THEME_MODE_MIUIX
    }

    @JvmStatic
    fun setThemeMode(context: Context, mode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_THEME_MODE, THEME_MODE_MIUIX).apply()
    }

    @JvmStatic
    fun isMiuixMode(context: Context): Boolean {
        ensureMiuixMode(context)
        return true
    }

    @JvmStatic
    fun getMiuixColorMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
    }

    @JvmStatic
    fun setMiuixColorMode(context: Context, colorMode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_MIUIX_COLOR_MODE, colorMode).apply()
    }

    const val MIUIX_DARK_SYSTEM = 0
    const val MIUIX_DARK_LIGHT = 1
    const val MIUIX_DARK_DARK = 2

    @JvmStatic
    val MIUIX_DARK_MODE_LABELS = arrayOf(
        "跟随系统",
        "浅色模式",
        "深色模式"
    )

    /** 深浅色档位：与 Monet 取色开关正交，两者组合后写回 [KEY_MIUIX_COLOR_MODE] */
    @JvmStatic
    fun getMiuixDarkMode(context: Context): Int = when (getMiuixColorMode(context)) {
        MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> MIUIX_DARK_LIGHT
        MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> MIUIX_DARK_DARK
        else -> MIUIX_DARK_SYSTEM
    }

    @JvmStatic
    fun isMiuixMonetEnabled(context: Context): Boolean =
        getMiuixColorMode(context) >= MIUIX_COLOR_MONET_SYSTEM

    @JvmStatic
    fun setMiuixAppearance(context: Context, darkMode: Int, monetEnabled: Boolean) {
        val base = if (monetEnabled) MIUIX_COLOR_MONET_SYSTEM else MIUIX_COLOR_SYSTEM
        setMiuixColorMode(context, base + darkMode.coerceIn(MIUIX_DARK_SYSTEM, MIUIX_DARK_DARK))
    }

    @JvmStatic
    fun getMiuixTopBarStyle(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_TOPBAR_STYLE, MIUIX_TOPBAR_GRADIENT_BLUR)
    }

    @JvmStatic
    fun setMiuixTopBarStyle(context: Context, style: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_MIUIX_TOPBAR_STYLE, style).apply()
    }

    @JvmStatic
    fun isMiuixCustomBgEnabled(context: Context): Boolean = false

    @JvmStatic
    fun setMiuixCustomBgEnabled(context: Context, enabled: Boolean) {
        // 自定义壁纸模式已在 OS4 改造中下线
    }

    @JvmStatic
    fun getMiuixCustomBgDayUri(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MIUIX_CUSTOM_BG_DAY, null)
    }

    @JvmStatic
    fun setMiuixCustomBgDayUri(context: Context, uri: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (uri == null) prefs.edit().remove(KEY_MIUIX_CUSTOM_BG_DAY).apply()
        else prefs.edit().putString(KEY_MIUIX_CUSTOM_BG_DAY, uri).apply()
    }

    @JvmStatic
    fun getMiuixCustomBgNightUri(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_MIUIX_CUSTOM_BG_NIGHT, null)
    }

    @JvmStatic
    fun setMiuixCustomBgNightUri(context: Context, uri: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (uri == null) prefs.edit().remove(KEY_MIUIX_CUSTOM_BG_NIGHT).apply()
        else prefs.edit().putString(KEY_MIUIX_CUSTOM_BG_NIGHT, uri).apply()
    }

    @JvmStatic
    fun isMiuixEffectiveDark(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val colorMode = getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
        val systemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        return when (colorMode) {
            MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> false
            MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> true
            else -> systemDark
        }
    }

    @JvmStatic
    fun resolveActiveMiuixCustomBgUri(context: Context): String? = null

    @JvmStatic
    fun resolveMiuixCustomBgUri(context: Context, isDark: Boolean): String? = null

    @JvmStatic
    fun isMiuixCustomBgActive(context: Context): Boolean = false

    const val KEY_MIUIX_CUSTOM_BG_TEXT_MODE = "miuix_custom_bg_text_mode"
    const val MIUIX_BG_TEXT_AUTO = 0
    const val MIUIX_BG_TEXT_DARK = 1
    const val MIUIX_BG_TEXT_LIGHT = 2

    @JvmStatic
    fun getMiuixCustomBgTextMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_CUSTOM_BG_TEXT_MODE, MIUIX_BG_TEXT_AUTO)
            .coerceIn(MIUIX_BG_TEXT_AUTO, MIUIX_BG_TEXT_LIGHT)
    }

    @JvmStatic
    fun setMiuixCustomBgTextMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_CUSTOM_BG_TEXT_MODE, mode.coerceIn(MIUIX_BG_TEXT_AUTO, MIUIX_BG_TEXT_LIGHT))
            .apply()
    }

    const val KEY_UNIFIED_REMARK_MODE = "unified_remark_mode"
    const val KEY_SINGLE_LINE_REMARK = "single_line_remark"
    const val KEY_HIDE_OVERTIME = "hide_overtime"

    /**
     * 统一备注与资产原色模式：
     * - Miuix 主题下强制开启；
     * - 传统主题下由用户开关控制（默认关闭）。
     */
    @JvmStatic
    fun isUnifiedRemarkMode(context: Context): Boolean {
        if (isMiuixMode(context)) return true
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNIFIED_REMARK_MODE, false)
    }

    @JvmStatic
    fun isUnifiedRemarkPrefEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNIFIED_REMARK_MODE, false)
    }

    @JvmStatic
    fun setUnifiedRemarkPrefEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UNIFIED_REMARK_MODE, enabled)
            .apply()
    }

    /** 账单备注单行显示开关（开启后长备注仅显示 1 行，超出用 ... 省略） */
    @JvmStatic
    fun isSingleLineRemarkEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SINGLE_LINE_REMARK, false)
    }

    @JvmStatic
    fun setSingleLineRemarkEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SINGLE_LINE_REMARK, enabled)
            .apply()
    }

    /** 隐藏加班开关（开启后隐藏项目中所有加班相关元素与入口） */
    @JvmStatic
    fun isHideOvertimeEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_OVERTIME, false)
    }

    @JvmStatic
    fun setHideOvertimeEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().putBoolean(KEY_HIDE_OVERTIME, enabled)
        if (enabled && prefs.getInt("default_record_mode", 0) >= 3) {
            editor.putInt("default_record_mode", 0)
        }
        editor.apply()
    }

    private val LEADING_NOTE_TIME_REGEX = Regex("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*")

    /**
     * 从账单的 note / remark 中提取可编辑或展示的纯备注文字（剥离前导 MM-dd HH:mm 时间前缀）。
     */
    @JvmStatic
    fun stripLeadingNoteTime(note: String?): String {
        val raw = note?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return raw.replaceFirst(LEADING_NOTE_TIME_REGEX, "").trim()
    }

    @JvmStatic
    fun extractEditableRemark(note: String?, remark: String?): String {
        val r = remark?.trim().orEmpty()
        if (r.isNotEmpty() && r != "PREVIEW_BILL") return r
        return stripLeadingNoteTime(note)
    }

    /**
     * 按用户在「资产」模块中为该资产设定的颜色返回展示色值。
     */
    @JvmStatic
    fun resolveAssetDisplayColor(
        context: Context,
        asset: com.example.budgetapp.database.AssetAccount?
    ): Int {
        val isDark = isMiuixEffectiveDark(context)
        val scheme = com.example.budgetapp.miuix.resolveMiuixColors(
            context,
            getMiuixColorMode(context),
            isDark
        )
        val defaultColor = scheme.onSurfaceVariantSummary.hashCode()
        val fallbackDefault = android.graphics.Color.argb(
            (scheme.onSurfaceVariantSummary.alpha * 255).toInt(),
            (scheme.onSurfaceVariantSummary.red * 255).toInt(),
            (scheme.onSurfaceVariantSummary.green * 255).toInt(),
            (scheme.onSurfaceVariantSummary.blue * 255).toInt()
        )
        if (asset == null) return fallbackDefault
        return when (asset.colorType) {
            1 -> {
                val c = if (isDark) com.example.budgetapp.miuix.FinanceColors.RedDark else com.example.budgetapp.miuix.FinanceColors.RedLight
                android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
            }
            2 -> {
                val c = if (isDark) com.example.budgetapp.miuix.FinanceColors.GreenDark else com.example.budgetapp.miuix.FinanceColors.GreenLight
                android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
            }
            3 -> {
                val raw = asset.customColorHex?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    try {
                        android.graphics.Color.parseColor(if (raw.startsWith("#")) raw else "#$raw")
                    } catch (_: Exception) {
                        fallbackDefault
                    }
                } else fallbackDefault
            }
            else -> fallbackDefault
        }
    }

    @JvmStatic
    fun getMiuixColorSource(context: Context): Int =
        resolveColorSource(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveColorSource(prefs: SharedPreferences): Int {
        if (prefs.contains(KEY_MIUIX_COLOR_SOURCE)) {
            return getSafeInt(prefs, KEY_MIUIX_COLOR_SOURCE, MIUIX_COLOR_SOURCE_DEFAULT)
                .coerceIn(MIUIX_COLOR_SOURCE_DEFAULT, MIUIX_COLOR_SOURCE_SEED)
        }
        val legacyMode = getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
        return if (legacyMode >= MIUIX_COLOR_MONET_SYSTEM) MIUIX_COLOR_SOURCE_MONET else MIUIX_COLOR_SOURCE_DEFAULT
    }

    @JvmStatic
    fun setMiuixColorSource(context: Context, source: Int) {
        val clamped = source.coerceIn(MIUIX_COLOR_SOURCE_DEFAULT, MIUIX_COLOR_SOURCE_SEED)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_COLOR_SOURCE, clamped)
            .apply()
        setMiuixAppearance(context, getMiuixDarkMode(context), clamped != MIUIX_COLOR_SOURCE_DEFAULT)
    }

    @JvmStatic
    fun getMiuixSeedColor(context: Context): Int =
        resolveSeedColor(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveSeedColor(prefs: SharedPreferences): Int =
        getSafeInt(prefs, KEY_MIUIX_SEED_COLOR, DEFAULT_MIUIX_SEED_COLOR)

    @JvmStatic
    fun setMiuixSeedColor(context: Context, argb: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_SEED_COLOR, argb)
            .apply()
    }

    @JvmStatic
    fun getMiuixPaletteStyleIndex(context: Context): Int =
        resolvePaletteStyleIndex(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolvePaletteStyleIndex(prefs: SharedPreferences): Int =
        getSafeInt(prefs, KEY_MIUIX_PALETTE_STYLE, 0)
            .coerceIn(0, MIUIX_PALETTE_STYLE_LABELS.lastIndex)

    @JvmStatic
    fun setMiuixPaletteStyleIndex(context: Context, index: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_PALETTE_STYLE, index.coerceIn(0, MIUIX_PALETTE_STYLE_LABELS.lastIndex))
            .apply()
    }

    @JvmStatic
    fun isMiuixMonetUsePaletteStyle(context: Context): Boolean =
        resolveMonetUsePaletteStyle(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveMonetUsePaletteStyle(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_MIUIX_MONET_USE_PALETTE_STYLE, false)

    @JvmStatic
    fun setMiuixMonetUsePaletteStyle(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MIUIX_MONET_USE_PALETTE_STYLE, enabled)
            .apply()
    }

    @JvmStatic
    fun isMiuixTiltLightEnabled(context: Context): Boolean =
        resolveTiltLightEnabled(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveTiltLightEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_MIUIX_TILT_LIGHT_ENABLED, true)

    @JvmStatic
    fun setMiuixTiltLightEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MIUIX_TILT_LIGHT_ENABLED, enabled)
            .apply()
    }

    @JvmStatic
    fun getMiuixCustomBgStateSignature(context: Context): String {
        val source = getMiuixColorSource(context)
        val seed = getMiuixSeedColor(context)
        val style = getMiuixPaletteStyleIndex(context)
        val monetPalette = isMiuixMonetUsePaletteStyle(context)
        val tiltLight = isMiuixTiltLightEnabled(context)
        return "$source|$seed|$style|$monetPalette|$tiltLight"
    }

    @JvmStatic
    fun applyNightMode(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureMiuixMode(prefs)
        val delegateMode = when (getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)) {
            MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(delegateMode)
    }
}
