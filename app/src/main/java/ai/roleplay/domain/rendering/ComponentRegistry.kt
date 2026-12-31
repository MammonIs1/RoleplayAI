package ai.roleplay.domain.rendering

/**
 * 组件注册表 v1——规范 PART 4/5/6 全量组件 + 属性白名单（逐条誊录自 specs/01，来源标注各小节）。
 * 实现 [JsxTagClassifier]：扫描器据此决定标签是否分词（注册表外 → 字面降级，PART 17.11/17.12）。
 */
object ComponentRegistry {

    /** PART 5.1 通用布局属性（box/col/flow-item/pressable/row/form 共享）。 */
    private val COMMON_LAYOUT = listOf(
        "align", "background", "border", "clip", "direction", "disableAutoSpacing",
        "flex", "flush", "gap", "height", "id", "justify", "key",
        "maxHeight", "maxWidth", "minHeight", "minWidth", "padding", "radius",
        "role", "scrollable", "theme", "width", "wrap",
    )

    private fun simpleSpec(
        tag: String,
        vararg attrs: String,
        parent: Set<String>? = null,
        void: Boolean = false,
        v1: Boolean = false,
    ) = ComponentSpec(tag, attrs.associateWith { AttrSpec() }, parent, void, v1)

    private fun withCommon(tag: String, vararg extra: String, v1: Boolean = false) =
        ComponentSpec(tag, (COMMON_LAYOUT + extra.toList()).associateWith { AttrSpec() }, null, false, v1)

    /** PART 5.8 placement 枚举（规范逐字列举九值）。 */
    private val PLACEMENT = listOf(
        "start-start", "start-center", "start-end",
        "center-start", "center-center", "center-end",
        "end-start", "end-center", "end-end",
    )

    val specs: Map<String, ComponentSpec> = buildMap {
        // ---- PART 4：原生文本组件 ----
        put("badge", simpleSpec("badge", "color", "id", "label", "maxWidth", "onHover", "padding", "pill", "size", "variant", "weight", v1 = true)) // 4.1
        put("bold", simpleSpec("bold", "id", "weight")) // 4.2
        put("italic", simpleSpec("italic", "id")) // 4.3
        put("underline", simpleSpec("underline", "id")) // 4.4
        put("strikethrough", simpleSpec("strikethrough", "id")) // 4.5
        put("text", simpleSpec("text", "color", "highlight", "id", "inline", "italic", "lineThrough", "maxLines", "minLines", "preserveWhitespace", "size", "strong", "tabularNums", "textAlign", "truncate", "underline", "weight", "width", v1 = true)) // 4.6
        put("title", simpleSpec("title", "color", "id", "italic", "maxLines", "size", "strong", "tabularNums", "textAlign", "truncate", "weight", "width", v1 = true)) // 4.7
        put("caption", simpleSpec("caption", "color", "id", "maxLines", "textAlign", "truncate", "weight", v1 = true)) // 4.8
        put("label", simpleSpec("label", "color", "htmlFor", "id", "size", "textAlign", "truncate", "weight", "width")) // 4.9
        put(
            "math",
            ComponentSpec("math", mapOf("block" to AttrSpec(), "id" to AttrSpec(), "value" to AttrSpec(required = true))),
        ) // 4.10（value 必填；渲染=LaTeX 短期原文降级，D-A）
        put(
            "icon",
            ComponentSpec("icon", mapOf("color" to AttrSpec(), "id" to AttrSpec(), "inline" to AttrSpec(), "name" to AttrSpec(required = true), "size" to AttrSpec())),
        ) // 4.11（name 必填，Lucide kebab-case；图标资产未就位前渲染降级）

        // ---- PART 5：布局组件 ----
        put("box", withCommon("box", "aspectRatio", "columnGap", "maxSize", "minSize", "rowGap", "size")) // 5.2
        put("row", withCommon("row", "aspectRatio", "maxSize", "minSize", "rowGap", "size", v1 = true)) // 5.3
        put("col", withCommon("col", "aspectRatio", "columnGap", "maxSize", "minSize", "size", v1 = true)) // 5.4
        put("grid", simpleSpec("grid", "columnGap", "columns", "gap", "id", "minChildWidth", "rowGap", "rows")) // 5.5
        put("grid-item", simpleSpec("grid-item")) // 5.5 子组件（规范未列举属性 → 空白名单，严格校验）
        put("flow", simpleSpec("flow", "columns", "gap", "id", "layout", "rows")) // 5.6
        put("flow-item", withCommon("flow-item", "aspectMode", "aspectRatio", "rowSpan", "span")) // 5.6
        put("card", simpleSpec("card", "background", "disableAutoSpacing", "gap", "height", "id", "justify", "padding", "shadow", "size", "theme", "variant", "width", v1 = true)) // 5.7
        put("stack", simpleSpec("stack", "block", "id")) // 5.8
        put(
            "stack-item",
            ComponentSpec(
                "stack-item",
                mapOf(
                    "decorative" to AttrSpec(),
                    "id" to AttrSpec(),
                    "inset" to AttrSpec(),
                    "placement" to AttrSpec(enumValues = PLACEMENT),
                ),
                allowedParent = setOf("stack"), // 5.8「必须是 Stack 的直接子组件」——规范明写「必须」，强制
            ),
        )
        put("divider", simpleSpec("divider", "color", "flush", "id", "size", "spacing", void = true, v1 = true)) // 5.9
        put("spacer", simpleSpec("spacer", "id", "minSize", void = true)) // 5.10
        put("list", simpleSpec("list", "connector", "gap", "id", "marker", "maxMarkerSize", "start", v1 = true)) // 5.11
        put("list-item", simpleSpec("list-item", "description", "disabled", "id", "label", "marker", "markerSize", v1 = true)) // 5.11 子组件
        put("blockquote", simpleSpec("blockquote", "id")) // 5.12
        put("carousel", simpleSpec("carousel", "activeIndex", "flush", "gap", "id", "onChange", "showArrows", "snap", "snapAlign", "visibleItems")) // 5.13
        put("carousel-item", simpleSpec("carousel-item", "aspectRatio", "background", "border", "gap", "height", "id", "key", "maxHeight", "maxWidth", "minHeight", "minWidth", "padding", "radius", "variant", "width")) // 5.13
        put("carousel-media-item", simpleSpec("carousel-media-item", "aspectRatio", "background", "border", "gap", "height", "id", "key", "maxHeight", "maxWidth", "minHeight", "minWidth", "media", "padding", "radius", "size", "variant", "width")) // 5.13
        put("popover", simpleSpec("popover", "hoverOpenDelay", "id", "open", "showOnHover")) // 5.14
        put("popover-trigger", simpleSpec("popover-trigger", "block", "id", "onClick")) // 5.14
        put("popover-content", simpleSpec("popover-content", "align", "id", "showCloseButton", "side", "sideOffset")) // 5.14
        put("pressable", withCommon("pressable", "aspectRatio", "capture", "disabled", "inline", "maxSize", "minSize", "onClick", "size", "tooltip")) // 5.15
        put("reveal", simpleSpec("reveal", "id", "targetId")) // 5.16
        put("form", withCommon("form", "aspectRatio", "maxSize", "minSize", "onSubmit", "size", v1 = true)) // 5.1 + 9.11

        // ---- PART 8.1：async-image（N-3a 静态 src 渲染；query/ref 来源诚实占位=N-3b） ----
        // Schema v1 不设必填（src/query/ref 三来源互斥+至少其一的完整校验=N-3b 绑定层；
        // 现在强制 src 必填会拒绝规范合法的 query/ref 形态——宁宽勿误杀）。
        put(
            "async-image",
            simpleSpec(
                "async-image",
                "alt", "aspectRatio", "fallback", "fit", "frame", "group", "height", "id",
                "maxHeight", "maxWidth", "minHeight", "minWidth", "mode", "query",
                "query_metadata", "radius", "ref", "src", "width",
                v1 = true,
            ),
        ) // 19 属性=PART 8.1 原文全列

        // ---- PART 8.2：async-image-group（N-3d 图片组：bento-four/bento-six 网格 + 只读轮播） ----
        // query/numPerQuery/ref/refs 来源（工具层图片搜索/引用登记）=N-3b 绑定层——本批渲染
        // 有子项（async-image/carousel-item）的静态组；query/refs 无子项 → 诚实占位。
        // carousel 交互（滑动/箭头/activeIndex）=锚定库就绪后（降级决策在案）——v1 只读首图+指示点。
        put(
            "async-image-group",
            simpleSpec(
                "async-image-group",
                "aspectRatio", "fallback", "id", "layout", "mode",
                "numPerQuery", "query", "ref", "refs", "size",
                v1 = true,
            ),
        ) // 10 属性=PART 8.2 原文全列

        // ---- PART 9：交互控件（N-4-2 首批六件；属性白名单=A3 各节原文表） ----
        // 受控接线语义（specs/05 §3.2/3.3）：value/defaultValue/defaultChecked=声明初值；
        // onChange=受控声明（渲染器以 scope 键写实现受控语义——模型回调表达式不求值=函数支持未决，诚实边界）；
        // button 仅允许表单内明确 submit 的本地草稿动作；onClick / onSubmit 不执行模型代码。
        put("button", simpleSpec("button", "block", "color", "disabled", "id", "label", "loading", "onClick", "pill", "size", "submit", "uniform", "variant", v1 = true)) // 9.2（12 属性）
        put("checkbox", simpleSpec("checkbox", "checked", "defaultChecked", "disabled", "id", "label", "lineThrough", "name", "onChange", "required", "shape", "value", v1 = true)) // 9.5（11 属性）
        put("input", simpleSpec("input", "autoSelect", "defaultValue", "disabled", "fontSize", "id", "inputType", "invalid", "label", "mask", "name", "onChange", "pill", "placeholder", "required", "size", "value", "variant", v1 = true)) // 9.3（16 列+隐含 label=17）
        put("textarea", simpleSpec("textarea", "autoResize", "autoSelect", "defaultValue", "disabled", "id", "invalid", "label", "maxRows", "name", "onChange", "placeholder", "required", "rows", "size", "value", "variant", v1 = true)) // 9.4（15 列+隐含 label=16）
        // 9.6：状态只属于组；radio 只由直接父组消费，不是独立表单字段。
        put("radio-group", simpleSpec("radio-group", "defaultValue", "direction", "disabled", "id", "label", "name", "onChange", "required", "value", v1 = true))
        put("radio", simpleSpec("radio", "disabled", "id", "required", "value", parent = setOf("radio-group"), v1 = true))
        put("select", simpleSpec("select", "align", "block", "clearable", "defaultValue", "disabled", "icon", "id", "name", "onChange", "options", "pill", "placeholder", "required", "side", "size", "value", "variant", v1 = true)) // 9.7（17 属性）
        put("segmented-control", simpleSpec("segmented-control", "defaultValue", "disabled", "id", "label", "onChange", "options", "pill", "size", "value", "variant", v1 = true)) // 9.8（10 属性）
        put("slider", simpleSpec("slider", "defaultValue", "disabled", "id", "label", "marks", "max", "min", "name", "onChange", "required", "sliderStyle", "step", "value", v1 = true)) // 9.9（12 列+label=13）
        put("date-picker", simpleSpec("date-picker", "align", "block", "clearable", "defaultValue", "disabled", "id", "max", "min", "onChange", "pill", "placeholder", "required", "side", "size", "value", "variant", v1 = true)) // 9.10（16 属性，无 name）

        // ---- PART 12：引用组件（N-3c：Link/Cite/CodeCite/FileCite/FileNavList 对齐 FileBlock/LinkPreviewCard） ----
        // Entity（12.5）/FollowUp（12.6）不注册：Entity 依赖工具层实体库（降级决策 v3 后，A3 §6.5）；
        // FollowUp=N-3 边缘/产品决策项（回填输入框 vs 直接发送未定，A3 §6.6）。
        // 引用登记表（ref/refs/citation_id 真实来源校验）=N-3b 绑定层——本批渲染「呈现端」卡片/徽标，
        // 点击/校验行为降级至登记表就绪（PART 18：交互回调缺失→不显示看似可操作的按钮）。
        put("link", simpleSpec("link", "id", "ref", "title", "url", v1 = true)) // 12.7
        put("cite", simpleSpec("cite", "id", "params", "ref", "refs", v1 = true)) // 12.1
        put("codecite", simpleSpec("codecite", "citation_id", "id", "line_range_end", "line_range_start", "tool", v1 = true)) // 12.2
        put("filecite", simpleSpec("filecite", "id", "line_range_end", "line_range_start", "ref", v1 = true)) // 12.3
        put("filenavlist", simpleSpec("filenavlist", "id", "items", v1 = true)) // 12.4

        // ---- PART 6：结构化表格组件（结构四件随 table 同入 v1 子集——渲染 table 必经其结构） ----
        put("table", simpleSpec("table", "columnSizing", "dividers", "emptyLabel", "id", "stickyHeader", v1 = true)) // 6.1
        put("table-section", simpleSpec("table-section", "header", "id", "rowDivider", v1 = true)) // 6.2
        put("table-row", simpleSpec("table-row", "header", "id", "label", "labelColSpan", v1 = true)) // 6.3
        put("table-cell", simpleSpec("table-cell", "align", "colSpan", "header", "id", "padding", "rowSpan", "vAlign", "width", v1 = true)) // 6.4（colSpan/rowSpan = R-3 数据钩子就位）
    }

    fun spec(tag: String): ComponentSpec? = specs[tag]

    fun known(tag: String): Boolean = tag in specs

    /** 供 JsxScanner 注入的判定器。 */
    fun classifier(): JsxTagClassifier = JsxTagClassifier { known(it) }

    /** N-1b 静态渲染子集（对账用：注册表认识 ∧ 渲染器能画）。 */
    val renderableV1Tags: Set<String>
        get() = specs.values.filter { it.renderableV1 }.map { it.tag }.toSet()
}
