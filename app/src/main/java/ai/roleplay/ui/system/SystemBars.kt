package ai.roleplay.ui.system

import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge

/**
 * 系统栏与 Insets 适配（方案来源与等价性论证见 docs/design-system.md §10）。
 *
 * 红果 APK 代码分析结论（novelread_work，4.5GB smali 全量扫描，rg 实测）：
 * - WindowInsetsCompat 1726 次 / WindowInsetsController 447 次 /
 *   setOnApplyWindowInsetsListener 79 次 / setDecorFitsSystemWindows 26 次
 *   → 全部走动态 Insets，无固定像素值；
 * - 主题 11 处 statusBarColor=transparent + windowLayoutInDisplayCutoutMode=shortEdges
 *   → 透明状态栏 + 内容延伸至刘海/挖孔区；
 * - status_bar_height 反射 119 次 → 需要高度时读设备真实值，从不写死。
 *
 * 本应用为 Compose，等价实现：
 * - enableEdgeToEdge() ≙ setDecorFitsSystemWindows(false) + 透明系统栏 + 图标对比度自动；
 * - WindowInsets 由 Scaffold/Modifier 提供 ≙ WindowInsetsCompat 消费（均动态、含 displayCutout）；
 * - 此处额外显式声明 cutout shortEdges（API 28+），与红果主题配置一致。
 */
fun applySystemBarAdaptation(activity: ComponentActivity) {
    // 1) Edge-to-Edge：透明状态栏/导航栏，状态栏图标对比度随主题自动
    activity.enableEdgeToEdge()

    // 2) 刘海/挖孔屏：允许内容进入切割区（红果 style「m7」同款配置）
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        activity.window.attributes = activity.window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
}
