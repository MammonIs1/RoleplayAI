package ai.roleplay

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ai.roleplay.ui.RoleplayRoot
import ai.roleplay.ui.system.applySystemBarAdaptation
import ai.roleplay.ui.theme.RPTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Edge-to-Edge + 动态 Insets（方案来源：红果 APK 代码分析，见 docs/design-system.md §10）
        applySystemBarAdaptation(this)
        super.onCreate(savedInstanceState)
        setContent {
            RPTheme {
                RoleplayRoot()
            }
        }
    }
}
