package ai.roleplay.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.pow

/**
 * 设计令牌（docs/design-system.md §2–§5）。
 * 提炼自红果系 APK 代码分析（深色画布/4dp 网格/文字透明度层级/发丝线），自研实现。
 */
object RColors {
    // ---- 深色主题（更沉静的冷灰蓝，降低对比噪点） ----
    val darkCanvas = Color(0xFF101218)
    val darkSurface = Color(0xFF171A22)
    val darkSurfaceHigh = Color(0xFF21252F)
    val darkOnSurface = Color(0xFFF2F3F5)          // 柔白，非纯白
    val darkOnSurfaceDim = Color(0xA6F2F3F5)       // 65%
    val darkOnSurfaceFaint = Color(0x61F2F3F5)     // 38%
    val darkOutline = Color(0x1AF2F3F5)            // 10% 发丝线
    val darkOutlineStrong = Color(0x2EF2F3F5)      // 18% 输入框描边

    // ---- 浅色主题 ----
    val lightCanvas = Color(0xFFF6F6F7)
    val lightSurface = Color(0xFFFFFFFF)
    val lightSurfaceDim = Color(0xEDEEF0)
    val lightOnSurface = Color(0xFF17181C)
    val lightOnSurfaceDim = Color(0x9A17181C)      // 60%
    val lightOnSurfaceFaint = Color(0x5C17181C)    // 36%
    val lightOutline = Color(0x1A17181C)           // 10%
    val lightOutlineStrong = Color(0x2E17181C)     // 18%

    // ---- 强调色（暖珊瑚，饱和度略降） ----
    val accent = Color(0xFFE05D4B)
    val accentDim = Color(0x26E05D4B)              // 15% 选中背景

    // ---- 语义色 ----
    val success = Color(0xFF3FA874)
    val warning = Color(0xFFDE9A3A)
    val error = Color(0xFFD8574A)
    val info = Color(0xFF5B8DEF)
    // P2-4：浅色画布上的更深语义色（保证文本对比度 ≥ 4.5:1）。
    val errorOnLight = Color(0xFFB3261E)
    val infoOnLight = Color(0xFF1565C0)

    // P3-15：说话人色板单一事实来源（原在 ChatScreen 重复硬编码）。
    val speakerPalette = listOf(
        Color(0xFFE05D4B), Color(0xFF5B8DEF), Color(0xFF4CAF7D), Color(0xFFDE9A3A),
        Color(0xFF8F6FE8), Color(0xFFE86FA8), Color(0xFF2FA98C), Color(0xFFD4A94A),
    )
}

/**
 * P2-2：按强调色亮度选黑/白前景色（对比度最优 crossover ≈ 0.179：
 * 高于该亮度黑字对比度更高，低于则白字）。避免 8 色板固定白字导致金/琥珀等不达标。
 */
fun onAccentFor(accent: Color): Color {
    fun lin(c: Float): Float =
        if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    val l = 0.2126f * lin(accent.red) + 0.7152f * lin(accent.green) + 0.0722f * lin(accent.blue)
    return if (l > 0.179f) Color(0xFF17181C) else Color.White
}

/** 间距网格：4dp 基数（design-system.md §4）。 */
object RSpacing {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val x12 = 48.dp
    val screenH = 16.dp
    // 批次3阶段1：列表底部留白令牌（消除 72/88 魔法数字混用）。
    val listEnd = 72.dp // 无 FAB 页面
    val fabEnd = 88.dp  // 有 FAB 页面（FAB 区）
}

/** 圆角体系。 */
object RRadii {
    val button = 12.dp
    val card = 16.dp
    val sheet = 24.dp
    val input = 20.dp
    // 批次3阶段1：气泡圆角令牌（主体 / 说话人侧收角）。
    val bubble = 20.dp
    val bubbleTail = 6.dp
}

/** 动效规范：120/200/320ms + 统一曲线；尊重系统减少动态效果由组件层处理。 */
object RMotion {
    const val fast = 120
    const val normal = 200
    const val slow = 320
    val easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

// ================= T-VIS2 视觉令牌批次2（docs/research/08-visual.md §2 缺口落地） =================

/** 材质与遮罩令牌。玻璃仅限输入坞+顶栏；API 26-30 无实时模糊 → 同布局换实底填充。 */
object RMaterial {
    val scrim = Color.Black.copy(alpha = 0.32f)
    val glassFill = Color.White.copy(alpha = 0.72f)
    val glassBorder = Color.White.copy(alpha = 0.35f)
    val glassHighlight = Color.White.copy(alpha = 0.55f)
    val skeleton = Color.Gray.copy(alpha = 0.18f)
    val overlayPressed = Color.Black.copy(alpha = 0.08f)
}

/** 海拔令牌（深色禁投影：shadowAlpha 深色=0，由消费方按主题选取）。 */
object RElevation {
    val e1 = 1.dp
    val e2 = 3.dp
    val e3 = 6.dp
    val e4 = 8.dp
    val e5 = 12.dp
    val shadowAlphaLight = 0.10f
    val shadowAlphaDark = 0f
}

/** 语义容器族（浅色对比度合规变体）。 */
object RSemantic {
    val successContainer = RColors.success.copy(alpha = 0.14f)
    val warningContainer = RColors.warning.copy(alpha = 0.16f)
    val warningOnLight = Color(0xFF8A5A00)
    val successOnLight = Color(0xFF1B5E20)
}

/** 动效曲线对与 shimmer（M3 motion 规范）。 */
object RMotionExt {
    /** emphasized-decelerate（进入） */
    val enter = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** emphasized-accelerate（退出） */
    val exit = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    const val shimmerDurationMs = 1200
}

/** 布局度量。 */
object RLayout {
    val contentMaxW = 640.dp
    val bubbleMaxRatio = 0.85f
    // 头像尺寸档
    val avatar20 = 20.dp
    val avatar24 = 24.dp
    val avatar40 = 40.dp
    val avatar56 = 56.dp
    val avatar96 = 96.dp
}
