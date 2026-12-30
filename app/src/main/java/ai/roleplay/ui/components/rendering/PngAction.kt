package ai.roleplay.ui.components.rendering

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** 在专用的主线程子协程内调用。导航动画可能保留退场组合，失去前台即撤销，不在恢复时重放。 */
internal suspend fun <T> Lifecycle.foregroundExport(block: suspend () -> T): T {
    val job = currentCoroutineContext().job
    job.ensureActive()
    if (currentState != Lifecycle.State.RESUMED) throw CancellationException("Page is not foreground")
    val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_DESTROY) job.cancel()
    }
    addObserver(observer)
    return try {
        job.ensureActive()
        block().also { job.ensureActive() }
    } finally {
        removeObserver(observer)
    }
}

/** 作用域随页面、表格或位图替换而注销。只捕获点击时的普通值，不在工作线程读 Compose 状态。 */
@Composable
internal fun pngAction(
    source: Any,
    label: String,
    export: (Context, checkpoint: () -> Unit) -> PngResult,
): () -> Unit {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = key(source, lifecycle) { rememberCoroutineScope() }
    val context = LocalContext.current.applicationContext
    return {
        scope.launch {
            val result = lifecycle.foregroundExport {
                pngGate.run { backgroundPng { check -> export(context, check) } }
            }
            ensureActive()
            val message = when (result) {
                is PngResult.Saved -> "${label}已保存：${result.path}"
                PngResult.Busy -> "正在保存图片，请稍后重试"
                PngResult.Failed -> "${label}保存失败"
                PngResult.TooLarge -> if (source is ParsedTable) {
                    "无法完整排版或图片过大，未保存。请拆分表格后重试。"
                } else "图片过大或内存不足，未保存"
            }
            LocalSaver.toast(context, message)
        }
    }
}

/** 屏上图片仍归 Image 持有，只借用压缩，不 recycle。 */
@Composable
internal fun imageSaveAction(bitmap: Bitmap): () -> Unit = pngAction(bitmap, "图片") { context, checkpoint ->
    LocalSaver.savePng(context, "image-${LocalSaver.stamp()}.png", bitmap, checkpoint)
}
