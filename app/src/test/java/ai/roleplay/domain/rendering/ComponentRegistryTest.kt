package ai.roleplay.domain.rendering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-1 组件注册表对账测试——属性白名单誊录自 specs/01 PART 4/5/6，逐条核对。 */
class ComponentRegistryTest {

    @Test
    fun knownTagsCoverSpecParts456() {
        // PART 4 文本 / PART 5 布局 / PART 6 表格——规范组件全部在册
        val part4 = listOf("badge", "bold", "italic", "underline", "strikethrough", "text", "title", "caption", "label", "math", "icon")
        val part5 = listOf("box", "row", "col", "grid", "grid-item", "flow", "flow-item", "card", "stack", "stack-item", "divider", "spacer", "list", "list-item", "blockquote", "carousel", "carousel-item", "carousel-media-item", "popover", "popover-trigger", "popover-content", "pressable", "reveal", "form")
        val part6 = listOf("table", "table-section", "table-row", "table-cell")
        for (tag in part4 + part5 + part6) {
            assertTrue("规范组件未注册：$tag", ComponentRegistry.known(tag))
        }
    }

    @Test
    fun htmlAndUnknownTagsNotRegistered() {
        // PART 17.1：所有组件名称必须来自注册表——HTML/未知标签一律不认识（扫描器降级字面）
        for (tag in listOf("div", "script", "html", "body", "img", "meta", "p", "span", "unknownThing")) {
            assertFalse("非规范标签被误注册：$tag", ComponentRegistry.known(tag))
        }
    }

    @Test
    fun renderableV1SubsetMatchesLedger() {
        // MASTER_TASKS §3.8-C N-1 承诺子集：badge/card/row/col/text/title/caption/divider/list/table
        // + 结构子件（渲染 table/list 必经）：list-item/table-section/table-row/table-cell
        // + N-3a：async-image（静态 src 渲染，PART 8.1）
        // + N-3c：link/cite/codecite/filecite/filenavlist（PART 12 引用组件呈现端）
        // + N-3d：async-image-group（PART 8.2 图片组：bento 网格+只读轮播）
        // + N-4-2：button/checkbox/input/textarea/segmented-control/slider（PART 9 首批六控件）
        // + N-4-3a/b/c/d：radio-group 与其结构子件 radio、select、date-picker、form
        val expected = setOf(
            "badge", "text", "title", "caption", "row", "col", "card", "divider",
            "list", "list-item", "table", "table-section", "table-row", "table-cell",
            "async-image",
            "link", "cite", "codecite", "filecite", "filenavlist",
            "async-image-group",
            "button", "checkbox", "input", "textarea", "segmented-control", "slider",
            "radio-group", "radio", "select", "date-picker", "form",
        )
        assertEquals(32, expected.size)
        assertEquals(expected, ComponentRegistry.renderableV1Tags)
    }

    @Test fun formInheritsPart51AndOnlyAddsTheFivePart911Attributes() {
        val common = setOf("align", "background", "border", "clip", "direction", "disableAutoSpacing", "flex", "flush",
            "gap", "height", "id", "justify", "key", "maxHeight", "maxWidth", "minHeight", "minWidth", "padding",
            "radius", "role", "scrollable", "theme", "width", "wrap")
        assertEquals(common + setOf("aspectRatio", "maxSize", "minSize", "onSubmit", "size"),
            ComponentRegistry.spec("form")!!.attrs.keys)
    }

    @Test fun datePickerWhitelistMatchesPart910WithoutName() {
        assertEquals(setOf("align", "block", "clearable", "defaultValue", "disabled", "id", "max", "min",
            "onChange", "pill", "placeholder", "required", "side", "size", "value", "variant"),
            ComponentRegistry.spec("date-picker")?.attrs?.keys)
    }

    @Test fun selectWhitelistMatchesPart97() {
        assertEquals(setOf("align", "block", "clearable", "defaultValue", "disabled", "icon", "id", "name", "onChange",
            "options", "pill", "placeholder", "required", "side", "size", "value", "variant"),
            ComponentRegistry.spec("select")!!.attrs.keys)
    }

    @Test fun radioGroupWhitelistUsesPart96AndDirectParentOnly() {
        assertEquals(setOf("defaultValue", "direction", "disabled", "id", "label", "name", "onChange", "required", "value"),
            ComponentRegistry.spec("radio-group")!!.attrs.keys)
        val radio = ComponentRegistry.spec("radio")!!
        assertEquals(setOf("disabled", "id", "required", "value"), radio.attrs.keys)
        assertEquals(setOf("radio-group"), radio.allowedParent)
        val source = "<radio-group><radio value='a'/><row><radio value='b'/></row></radio-group><radio value='c'/>"
        val tree = ComponentTreeBuilder.build(source, JsxScanner.scan(source, ComponentRegistry.classifier()))
        assertEquals(listOf(source.indexOf("<radio value='b'"), source.indexOf("<radio value='c'")),
            tree.issues.filter { it.kind == IssueKind.PARENT_CONSTRAINT }.map { it.at })
    }

    @Test
    fun part9ControlsRegisteredWithA3Attrs() {
        // A3 §3.2-3.9 属性白名单逐条核对（首批六件）
        assertEquals(
            setOf("block", "color", "disabled", "id", "label", "loading", "onClick", "pill", "size", "submit", "uniform", "variant"),
            ComponentRegistry.spec("button")!!.attrs.keys,
        ) // 9.2（12 属性）
        assertEquals(11, ComponentRegistry.spec("checkbox")!!.attrs.size) // 9.5
        assertEquals(17, ComponentRegistry.spec("input")!!.attrs.size)    // 9.3（16 列+隐含 label）
        assertEquals(16, ComponentRegistry.spec("textarea")!!.attrs.size) // 9.4（15 列+隐含 label）
        assertEquals(
            setOf("defaultValue", "disabled", "id", "label", "onChange", "options", "pill", "size", "value", "variant"),
            ComponentRegistry.spec("segmented-control")!!.attrs.keys,
        ) // 9.8（10 属性）
        assertEquals(13, ComponentRegistry.spec("slider")!!.attrs.size) // 9.9（12 列+label）
        // 六件全部 renderableV1（渲染器已实现——对账一致）
        for (tag in listOf("button", "checkbox", "input", "textarea", "segmented-control", "slider")) {
            assertTrue("$tag 应 renderableV1", ComponentRegistry.spec(tag)!!.renderableV1)
        }
    }

    @Test
    fun imageGroupRegisteredWithPart82Attrs() {
        // PART 8.2 原文 10 属性全列
        assertEquals(
            setOf("aspectRatio", "fallback", "id", "layout", "mode", "numPerQuery", "query", "ref", "refs", "size"),
            ComponentRegistry.spec("async-image-group")!!.attrs.keys,
        )
    }

    @Test
    fun part12CitationComponentsRegistered() {
        // PART 12 五件（12.1-12.4/12.7）；Entity（12.5）/FollowUp（12.6）按降级决策不注册
        assertEquals(setOf("id", "ref", "title", "url"), ComponentRegistry.spec("link")!!.attrs.keys)
        assertEquals(setOf("id", "params", "ref", "refs"), ComponentRegistry.spec("cite")!!.attrs.keys)
        assertEquals(
            setOf("citation_id", "id", "line_range_end", "line_range_start", "tool"),
            ComponentRegistry.spec("codecite")!!.attrs.keys,
        )
        assertEquals(
            setOf("id", "line_range_end", "line_range_start", "ref"),
            ComponentRegistry.spec("filecite")!!.attrs.keys,
        )
        assertEquals(setOf("id", "items"), ComponentRegistry.spec("filenavlist")!!.attrs.keys)
        assertFalse("Entity 依赖工具层实体库（v3 后）", ComponentRegistry.known("entity"))
        assertFalse("FollowUp=产品决策项（N-3 后）", ComponentRegistry.known("followup"))
    }

    @Test
    fun asyncImageRegisteredWithPart81Attrs() {
        // PART 8.1 原文 19 属性全列
        val spec = ComponentRegistry.spec("async-image")!!
        assertEquals(
            setOf(
                "alt", "aspectRatio", "fallback", "fit", "frame", "group", "height", "id",
                "maxHeight", "maxWidth", "minHeight", "minWidth", "mode", "query",
                "query_metadata", "radius", "ref", "src", "width",
            ),
            spec.attrs.keys,
        )
        assertTrue(spec.renderableV1)
        // Schema v1 不设必填（src/query/ref 互斥+至少其一的完整校验=N-3b；强制 src 会拒绝规范合法形态）
        assertFalse(spec.attrs.values.any { it.required })
    }

    @Test
    fun attrWhitelistsMatchSpecTranscription() {
        // 抽查关键组件属性白名单（与规范逐条对应，防誊录漂移）
        assertEquals(
            setOf("color", "id", "label", "maxWidth", "onHover", "padding", "pill", "size", "variant", "weight"),
            ComponentRegistry.spec("badge")!!.attrs.keys,
        ) // PART 4.1：10 属性
        assertEquals(17, ComponentRegistry.spec("text")!!.attrs.size) // PART 4.6
        assertEquals(24 + 5, ComponentRegistry.spec("row")!!.attrs.size) // PART 5.1 通用 24 + 5.3 额外 5
        assertEquals(
            setOf("align", "colSpan", "header", "id", "padding", "rowSpan", "vAlign", "width"),
            ComponentRegistry.spec("table-cell")!!.attrs.keys,
        ) // PART 6.4
    }

    @Test
    fun requiredAttrsAndEnums() {
        assertTrue(ComponentRegistry.spec("math")!!.attrs.getValue("value").required) // PART 4.10
        assertTrue(ComponentRegistry.spec("icon")!!.attrs.getValue("name").required) // PART 4.11
        assertFalse(ComponentRegistry.spec("badge")!!.attrs.values.any { it.required })
        // PART 5.8 placement 九值枚举 + StackItem 必须是 Stack 直接子组件
        val si = ComponentRegistry.spec("stack-item")!!
        assertEquals(
            listOf("start-start", "start-center", "start-end", "center-start", "center-center", "center-end", "end-start", "end-center", "end-end"),
            si.attrs.getValue("placement").enumValues,
        )
        assertEquals(setOf("stack"), si.allowedParent)
    }

    @Test
    fun tableCellSpanHooksPresentForR3() {
        // R-3（表格 colspan/rowspan）数据钩子：table-cell 属性白名单已含 colSpan/rowSpan
        val cell = ComponentRegistry.spec("table-cell")!!.attrs
        assertTrue("colSpan" in cell)
        assertTrue("rowSpan" in cell)
    }

    @Test
    fun voidElementsAreDividerAndSpacerOnly() {
        val voids = ComponentRegistry.specs.values.filter { it.voidElement }.map { it.tag }.toSet()
        assertEquals(setOf("divider", "spacer"), voids)
    }

    @Test
    fun classifierAgreesWithRegistryForScanner() {
        // 扫描器集成：注册表判定器与扫描器降级行为一致
        val classifier = ComponentRegistry.classifier()
        assertTrue(classifier.isKnown("badge"))
        assertFalse(classifier.isKnown("div"))
        val tokens = JsxScanner.scan("<div>x</div><badge>y</badge>", classifier)
        // div 降级为字面（Text），badge 正常分词
        assertTrue(tokens[0] is JsxToken.Text)
        assertTrue(tokens.any { it is JsxToken.Element && (it as JsxToken.Element).tag == "badge" })
    }

    @Test
    fun specLookupsAreNullSafe() {
        assertNotNull(ComponentRegistry.spec("row"))
        assertNull(ComponentRegistry.spec("nope"))
    }
}
