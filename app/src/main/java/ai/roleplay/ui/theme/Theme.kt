package ai.roleplay.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val DarkScheme = darkColorScheme(
    primary = RColors.accent,
    onPrimary = Color.White,
    primaryContainer = RColors.accentDim,
    onPrimaryContainer = RColors.darkOnSurface,
    background = RColors.darkCanvas,
    onBackground = RColors.darkOnSurface,
    surface = RColors.darkSurface,
    onSurface = RColors.darkOnSurface,
    surfaceVariant = RColors.darkSurfaceHigh,
    onSurfaceVariant = RColors.darkOnSurfaceDim,
    outline = RColors.darkOutline,
    outlineVariant = RColors.darkOutline,
    error = RColors.error,
)

private val LightScheme = lightColorScheme(
    primary = RColors.accent,
    onPrimary = Color.White,
    primaryContainer = RColors.accentDim,
    onPrimaryContainer = RColors.lightOnSurface,
    background = RColors.lightCanvas,
    onBackground = RColors.lightOnSurface,
    surface = RColors.lightSurface,
    onSurface = RColors.lightOnSurface,
    surfaceVariant = RColors.lightSurfaceDim,
    onSurfaceVariant = RColors.lightOnSurfaceDim,
    outline = RColors.lightOutline,
    outlineVariant = RColors.lightOutline,
    error = RColors.error,
)

/**
 * 字阶（design-system.md §3）：标题 600 建立层级，正文 400 保证中文可读性，
 * 标签用 tabular 数字保证统计对齐。
 */
val RTypography = Typography(
    displaySmall = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp),
    labelMedium = TextStyle(
        fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp,
        letterSpacing = 0.2.sp, fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 15.sp,
        letterSpacing = 0.3.sp, fontFeatureSettings = "tnum",
    ),
)

@Composable
fun RPTheme(
    darkThemeOverride: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = darkThemeOverride ?: when (ThemeController.mode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    val accent = ThemeController.accentColor
    val base = if (darkTheme) DarkScheme else LightScheme
    val scheme = base.copy(
        primary = accent,
        // P2-2：onPrimary 按强调色亮度选黑/白，替代固定白字。
        onPrimary = onAccentFor(accent),
        primaryContainer = accent.copy(alpha = 0.16f),
        // P2-7：FilterChip 选中态映射到强调色系，不落回 M3 默认紫灰。
        secondaryContainer = accent.copy(alpha = 0.16f),
        onSecondaryContainer = base.onSurface,
        // P2-4：浅色背景用更深错误色。
        error = if (darkTheme) base.error else RColors.errorOnLight,
    )
    // P1-39：状态/导航栏图标明暗跟随应用内生效主题（enableEdgeToEdge 只读系统 uiMode）。
    val view = LocalView.current
    SideEffect {
        val ctx = view.context
        val activity = generateSequence(ctx) { c ->
            (c as? ContextWrapper)?.baseContext
        }.filterIsInstance<Activity>().firstOrNull()
        activity?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = RTypography,
        content = content,
    )
}
