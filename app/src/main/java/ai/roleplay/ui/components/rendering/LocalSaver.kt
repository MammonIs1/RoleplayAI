package ai.roleplay.ui.components.rendering

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.RequiresApi
import java.io.File

/**
 * 渲染结果本地保存（用户需求 2026-12-27：表格/图片/代码保存为图片或文件）。
 * API 29+ 走 MediaStore 公共目录（下载/RoleplayAI、图片/RoleplayAI）；
 * 低版本回退应用私有外部目录（免权限，adb 可取）。
 */
object LocalSaver {

    private const val DIR = "RoleplayAI"

    /** 仅从 pngGate 的工作线程调用。位图为借用；由创建它的调用方决定释放时机。 */
    internal fun savePng(
        context: Context,
        name: String,
        bmp: Bitmap,
        checkpoint: () -> Unit,
        gallery: Boolean = false,
    ): PngResult {
        val path = writePng(checkpoint, create = {
            if (Build.VERSION.SDK_INT >= 29) {
                publicPng(context, name, if (gallery) "RoleplayAI-render" else DIR)
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    ?.resolve(if (gallery) "render-capture" else DIR)
                privatePng(dir, name)
            }
        }) { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        return if (path == null) PngResult.Failed else PngResult.Saved(path)
    }

    @RequiresApi(29)
    private fun publicPng(context: Context, name: String, dir: String): PendingPng? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "image/png")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$dir")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        return object : PendingPng {
            override fun open() = resolver.openOutputStream(uri)
            override fun publish(): String? {
                // 供应方可能在重名时自行改名，只承诺目录。只有确实更新一行才算发布。
                val path = "下载/$dir"
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                return if (resolver.update(uri, done, null, null) == 1) path else null
            }
            override fun discard() { resolver.delete(uri, null, null) }
        }
    }

    /** 文本文件 → 下载/RoleplayAI。返回展示路径；失败 null。 */
    fun saveText(context: Context, name: String, mime: String, text: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$DIR")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
            context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } ?: return@runCatching null
            "下载/$DIR/$name"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), DIR).apply { mkdirs() }
            val f = File(dir, name)
            f.writeText(text)
            f.absolutePath
        }
    }.getOrNull()

    fun toast(context: Context, msg: String) {
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    /** 时间戳文件名后缀。 */
    fun stamp(): String = (System.currentTimeMillis() % 100_000_000L).toString()
}
