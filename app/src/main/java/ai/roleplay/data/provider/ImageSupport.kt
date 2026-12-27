package ai.roleplay.data.provider

import java.io.File
import java.net.URI

/** 多模态图片辅助：把 data URL / 本地文件路径转成 (mime, base64) 或 URL。 */
internal object ImageSupport {

    fun parseDataUrl(url: String): Pair<String, String>? {
        if (!url.startsWith("data:")) return null
        val comma = url.indexOf(',')
        if (comma < 0) return null
        val meta = url.substring(5, comma)
        val b64 = url.substring(comma + 1)
        val mime = meta.substringBefore(';').ifBlank { "image/jpeg" }
        return mime to b64
    }

    /** 本地文件 → (mime, base64)。失败返回 null。 */
    fun readLocal(url: String): Pair<String, String>? {
        val path = when {
            url.startsWith("file://") -> runCatching { URI(url).path }.getOrNull() ?: url.removePrefix("file://")
            else -> url
        }
        return runCatching {
            val f = File(path)
            if (!f.exists()) return null
            val mime = when (f.extension.lowercase()) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                else -> "image/jpeg"
            }
            mime to java.util.Base64.getEncoder().encodeToString(f.readBytes())
        }.getOrNull()
    }

    /** 统一转成 (mime, base64)；http(s) 返回 null（调用方按 URL 处理）。 */
    fun toBase64(url: String): Pair<String, String>? =
        parseDataUrl(url) ?: if (url.startsWith("http://") || url.startsWith("https://")) null else readLocal(url)

    /** OpenAI 风格 image_url.url：http(s)/data URL 原样；本地文件转 data URL。 */
    fun toOpenAiImageUrl(url: String): String {
        if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("data:")) return url
        val (mime, b64) = readLocal(url) ?: return url
        return "data:$mime;base64,$b64"
    }
}
