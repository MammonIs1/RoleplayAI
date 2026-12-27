package ai.roleplay.ui.components

import android.content.Context
import java.io.File

/**
 * W0-13：URI 安全门——模型输出/导入内容引用的图片只允许：
 * - `data:` / `http(s):` / `content:`（SAF 系统授权即边界）
 * - `file://` 或裸路径：**仅限应用私有目录内**（filesDir / externalFilesDir / cacheDir / externalCacheDir）
 *
 * 沙箱外任意文件读取一律拦截（防提示注入经 Markdown 图片语法读设备文件）。
 * 路径包含判定用 canonicalFile 解析符号链接与 `../` 遍历。
 */
object UriGuard {

    fun isReadable(context: Context, uri: String): Boolean {
        return when {
            uri.startsWith("data:") -> true
            uri.startsWith("http://") || uri.startsWith("https://") -> true
            uri.startsWith("content://") -> true // SAF 授权由系统强制，应用层不再设卡
            uri.startsWith("file://") -> isAppPrivatePath(context, uri.removePrefix("file://"))
            uri.startsWith("/") -> isAppPrivatePath(context, uri)
            else -> false
        }
    }

    fun isAppPrivatePath(context: Context, path: String): Boolean {
        val roots = listOfNotNull(
            context.filesDir,
            context.getExternalFilesDir(null),
            context.cacheDir,
            context.externalCacheDir,
        )
        return isUnderPrivateRoots(File(path), roots)
    }

    /** 纯路径逻辑（可单测）：canonical 包含判定，防 ../ 遍历与符号链接逃逸。 */
    fun isUnderPrivateRoots(target: File, roots: List<File>): Boolean {
        if (roots.isEmpty()) return false
        val canon = runCatching { target.canonicalFile }.getOrNull() ?: return false
        return roots.any { root ->
            runCatching {
                val r = root.canonicalFile
                canon == r || canon.path.startsWith(r.path + File.separator)
            }.getOrDefault(false)
        }
    }
}