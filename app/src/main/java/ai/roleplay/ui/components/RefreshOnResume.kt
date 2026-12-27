package ai.roleplay.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * 每次页面回到前台（ON_RESUME）时执行刷新。
 * 用于：导入/编辑后返回列表实时反映；数据页操作后返回其他页同步。
 *
 * P3-10：首次组合时 addObserver 会立即派发一次 ON_RESUME——跳过它
 * （页面 init 已自行加载，避免双重刷新）；block 用 rememberUpdatedState
 * 跟踪最新引用，避免因 lambda 重建反复注册/注销观察者。
 */
@Composable
fun RefreshOnResume(key: Any? = null, block: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val currentBlock by rememberUpdatedState(block)
    DisposableEffect(owner, key) {
        var firstResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (firstResume) { firstResume = false; return@LifecycleEventObserver }
                currentBlock()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}
