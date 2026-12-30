package ai.roleplay.ui.components.rendering

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

internal sealed interface PngResult {
    data class Saved(val path: String) : PngResult
    data object Busy : PngResult
    data object Failed : PngResult
    data object TooLarge : PngResult
}

/** 所有表格和图片共享一个槽，不排队保留过期页面。取消并不提前归还仍在原生压缩中的槽。 */
internal class PngGate {
    private val slot = Mutex()

    suspend fun run(task: suspend () -> PngResult): PngResult {
        val caller = currentCoroutineContext()
        caller.ensureActive()
        if (!slot.tryLock()) return PngResult.Busy
        return try {
            val result = try {
                task()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: OutOfMemoryError) {
                PngResult.TooLarge
            } catch (_: Exception) {
                PngResult.Failed
            }
            caller.ensureActive()
            result
        } finally {
            slot.unlock()
        }
    }
}

internal val pngGate = PngGate()

/** 只把结果传回主线程；位图绝不通过可取消的 withContext 返回。 */
internal suspend fun backgroundPng(task: (checkpoint: () -> Unit) -> PngResult): PngResult =
    withContext(Dispatchers.IO) {
        val worker = currentCoroutineContext()
        task { worker.ensureActive() }
    }

/** 在分配位图的同一作用域绘制和保存，覆盖绘制异常、取消、写入失败和正常返回。 */
internal inline fun <T, R> withOwnedImage(image: T, release: (T) -> Unit, use: (T) -> R): R =
    try { use(image) } finally { release(image) }
