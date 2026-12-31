package ai.roleplay.domain.agent

import java.net.URI
import java.net.URISyntaxException

/** 只描述字段可以交给哪种显示位置，不是模型声明、网络访问或外部动作授权。 */
internal enum class BindingUse { TEXT, URL_TEXT, BUSINESS_RATING }

internal sealed interface BindingRead {
    data object InvalidPath : BindingRead
    data object Undeclared : BindingRead
    data object OutOfBounds : BindingRead
    data object Missing : BindingRead
    data object WrongUse : BindingRead

    sealed class Value(val use: BindingUse) : BindingRead
    class Text(val value: String) : Value(BindingUse.TEXT)
    class UrlText(val value: String) : Value(BindingUse.URL_TEXT)

    // 仅作商家评分组件的整体输入。组件尚未实现，不公开内部键、原文或 toString 转换。
    class BusinessRating(private val json: String) : Value(BindingUse.BUSINESS_RATING)
}

internal sealed interface BindingProjection {
    data object UnsupportedTool : BindingProjection
    data object InvalidPayload : BindingProjection
    data object LimitExceeded : BindingProjection

    /** 只用已核准的路径读取，绝不将行、Map 或 JSON 树返回给通用作用域。 */
    sealed interface Ready : BindingProjection {
        val root: String
        fun read(path: String, use: BindingUse): BindingRead
    }
}

private typealias Record = Map<String, BindingRead.Value?>

private class Projection(
    override val root: String,
    private val array: Boolean,
    private val rows: List<Record>,
) : BindingProjection.Ready {
    override fun read(path: String, use: BindingUse): BindingRead {
        if (path.length > 128) return BindingRead.InvalidPath
        val match = PATH.matchEntire(path) ?: return BindingRead.InvalidPath
        if (match.groupValues[1] != root) return BindingRead.Undeclared
        val index = match.groups[2]?.value?.toInt()
        if (array != (index != null)) return BindingRead.InvalidPath
        val record = if (index == null) rows.single() else rows.getOrNull(index) ?: return BindingRead.OutOfBounds
        val key = match.groupValues[3]
        if (key !in record) return BindingRead.Undeclared
        val value = record[key] ?: return BindingRead.Missing
        return if (value.use == use) value else BindingRead.WrongUse
    }

    private companion object {
        // 工具根是数组，实体根是对象。完整匹配；不求值，不允许符号、前导零或非 ASCII 数字。
        val PATH = Regex("""([a-zA-Z][a-zA-Z0-9]*)(?:\[(0|[1-9][0-9]{0,8})])?\.([a-zA-Z_]+(?:\.[a-zA-Z_]+)?)""")
    }
}

private fun invalid(): Nothing = throw BindingJson.Invalid()

private inline fun projectJson(raw: String, build: BindingJson.() -> Projection): BindingProjection = try {
    val json = BindingJson(raw)
    val projection = json.build()
    json.end() // 包括最后一项和尾部都成功，才允许读取任意一项
    projection
} catch (_: BindingJson.Invalid) {
    BindingProjection.InvalidPayload
} catch (_: BindingJson.Limit) {
    BindingProjection.LimitExceeded
}

private fun BindingJson.displayString(max: Int): String = text(max).also { value ->
    if (value.any { it.isISOControl() && it !in "\t\n\r" }) invalid()
}

private fun BindingJson.requiredText(max: Int = 1024): BindingRead.Text =
    BindingRead.Text(displayString(max).ifBlank { invalid() })

/** 保留原值；只验证网址文字的外形，不补协议、不跟随、不替代真正的网络守卫。 */
private fun BindingJson.url(allowBlank: Boolean = false): BindingRead.UrlText? {
    val value = displayString(4096)
    if (allowBlank && value.isBlank()) return null
    val uri = try { URI(value) } catch (_: URISyntaxException) { invalid() }
    if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank() ||
        uri.rawUserInfo != null || uri.rawAuthority.orEmpty().endsWith(':') || uri.port == 0 || uri.port > 65535) invalid()
    return BindingRead.UrlText(value)
}

/** 纯契约检查不授予来源权限；读侧只经 Matched.projection。禁止用短名或载荷形状猜测工具。 */
internal fun BindingStep.projectResources(payloadJson: String): BindingProjection {
    val image = when (toolName) {
        "web_search" -> false
        "image_search" -> true
        else -> return BindingProjection.UnsupportedTool
    }
    return projectJson(payloadJson) {
        val records = mutableListOf<Record>()
        items(20) { records += searchRecord(image) }
        if (records.isEmpty()) invalid()
        Projection(refName, array = true, records)
    }
}

private fun BindingJson.searchRecord(image: Boolean): Record {
    var kind: String? = null
    val row = mutableMapOf<String, BindingRead.Value?>()
    if (image) row["pageUrl"] = null
    fields { key ->
        when (key) {
            "kind" -> kind = text(16)
            "name" -> row[key] = requiredText()
            "uri" -> row[key] = url(allowBlank = !image)
            "snippet" -> if (image) invalid() else {
                row[key] = displayString(4096).takeUnless { it.isBlank() }?.let { BindingRead.Text(it) }
            }
            "pageUrl" -> if (!image) invalid() else row[key] = url()
            "desc" -> if (!image) invalid() else displayString(4096) // 工具未回填这个字段，不开放
            else -> invalid()
        }
    }
    if (kind != (if (image) "image" else "url") || "name" !in row || "uri" !in row ||
        (!image && "snippet" !in row)) invalid()
    return row
}

/** §11.3～5 的独立契约校验，不登记引用。当前没有向这些实体签发声明的生产工具。 */
internal enum class EntityContract(private val required: Set<String>) {
    PRODUCT(setOf("title", "displayed_price", "merchant", "product_page.uri")),
    BUSINESS(setOf("name", "address")),
    NEWS(setOf("title", "url.uri"));

    private val rootForm = Regex("turn[0-9]{1,10}${name.lowercase()}[0-9]{1,10}")

    fun check(root: String, raw: String): BindingProjection {
        if (!rootForm.matches(root)) return BindingProjection.InvalidPayload
        return projectJson(raw) {
            val row = mutableMapOf<String, BindingRead.Value?>()
            if (this@EntityContract == BUSINESS) row["rating"] = null
            fields { key ->
                when {
                    key == "rating" && this@EntityContract == BUSINESS ->
                        row[key] = BindingRead.BusinessRating(opaqueObject())
                    "$key.uri" in required -> fields { child ->
                        if (child != "uri") invalid()
                        row["$key.uri"] = url()
                    }
                    key in required && '.' !in key -> row[key] = requiredText(if (key == "address") 4096 else 1024)
                    else -> invalid()
                }
            }
            if (!row.keys.containsAll(required)) invalid()
            Projection(root, array = false, listOf(row))
        }
    }
}
