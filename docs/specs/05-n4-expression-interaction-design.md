# 05 · N-4 表达式子集与交互控件设计（v3 波）

> v1.0 ｜ 2026-12-29 ｜ 主代理（天枢，N-4 设计先行）
> 依据：A3 盘点 docs/research/phase1/A3-spec-parts7-13.md §3（PART 9 交互控件）/§4（PART 10 表达式）/§5（PART 11 数据绑定）+ native-render 报告结论（MASTER_TASKS §3.8-C 固化：自研词法+求值，**不引 QuickJS**）+ N-3b-1 已交付的 bindings 登记表（N-4 数据绑定消费面就绪）。
> 原则：**表达式与控件联动交付**（9.12 第 4 条：控件改变→相关展示同步更新，依赖表达式求值）；**默认拒绝**求值环境（比黑名单拦截更稳）；**诚实降级**（不可解析/未声明/未注入 → 字面量或禁用态，不假装）。

## 1. 目标与范围

**N-4 交付**（宪章文件三最后一波，PART 9/10/11 求值侧）：
1. **表达式子集**：词法→AST→求值三段（`{2+3}`/`{value}`/`{cond ? "a" : "b"}`）+ 块级指令（`{#if}/{:else if}/{:else}/{/if}`、`{#each … as item, i}…{/each}`）；
2. **状态模型**：消息作用域 StateScope（受控组件 value+onChange / checkbox checked+onChange）；
3. **交互控件**：PART 9 九控件 + Form 注册与 Compose M3 渲染 + 状态接线；
4. **数据绑定路径引用**（PART 11）：`turn{N}{entity}{idx}.field.sub/array[0]` 路径解析，消费 N-3b-1 bindings 登记表（声明表语义落地）。

**明确不做**（如实边界）：
- 局部函数定义（10.4）——首版不支持，遇函数定义降级字面量+日志（A3 §4.4 建议，规范原文「可以」属可选能力）；
- 控件 onClick 触发工具调用（9.12 第 8 条）——v3+ 议题，超出渲染器范围（接 W2 工具体系另案）；
- 跨消息状态持久化/N-5 完整身份层——v1 消息作用域，身份派生留 seed+key 基础（N-5 对接后续）；
- Entity/FollowUp 组件（N-3 降级决策后置项，不随 N-4）。

## 2. 现状资产盘点（文件级，2026-12-29）

| 资产 | 位置 | 与 N-4 的关系 |
|---|---|---|
| Expression token | JsxScanner（N-0）：`{…}` 切分+isComment 判定 | 求值输入已就绪（raw 串） |
| ContentNode.Expr | ComponentTreeBuilder（N-1a） | 树挂点已就绪；块指令在树之上配对 |
| bindings 登记表 | RegistryDao/BindingEntity（N-3b-1，v14） | 数据绑定声明表+payload 消费面就绪 |
| CitationRegistry.lookup | N-3b-2 | 引用类绑定（ref）校验已通 |
| allowedParent 机制 | ComponentRegistry（stack-item∈stack 先例） | radio∈radio-group 父子校验直接复用 |
| popover Schema 词表 | ComponentRegistry（align/side/showCloseButton） | Select/DatePicker 弹层参数词表共享 |
| M3 控件 | material3 Button/Checkbox/Slider/SegmentedButton/DatePicker/ExposedDropdownMenu | 控件本体成本低（A3 §3 总述） |
| 花括号配对/字符串感知 | JsxScanner matchBrace | 表达式词法同源经验（A3 §4.1） |

## 3. 设计

### 3.1 表达式子集（PART 10，N-4-1）

**文法（v1 收窄）**：
```
expr      := ternary
ternary   := logic ('?' expr ':' expr)?
logic     := comparison (('&&'|'||') comparison)*
comparison:= additive (('=='|'!='|'==='|'!=='|'<'|'>'|'<='|'>=') additive)?
additive  := multiplicative (('+'|'-') multiplicative)*
multiplicative := unary (('*'|'/'|'%') unary)*
unary     := '!' unary | '-' unary | primary
primary   := NUMBER | STRING | 'true' | 'false' | 'null' | IDENT path | '(' expr ')'
path      := IDENT ('.' IDENT | '[' NUMBER ']')*     ← 绑定路径引用（§3.4）
```
- **不支持**：函数调用（IDENT 后跟 `(` → 词法/语法错误 → 降级字面量）、赋值、模板串、正则。对象和数组字面量已在 N-4-2 增补，当前边界见 §9。
- **词法**：对 Expr.raw 单遍扫描（数字/字符串单双引号+转义/标识符含路径点与下标/运算符/括号）；字符串感知与 JsxScanner matchBrace 同经验。
- **AST+求值**：递归下降建 AST；求值器 `EvalScope` 接口（标识符→值解析），**默认拒绝**：未注入标识符 = 求值失败 → 调用方降级字面量（诚实，不虚构值）。求值失败/语法错误 → 字面量原文呈现（N-0 容错范式）。
- **安全红线**（10.5 禁止清单落地）：作用域只注入状态/绑定/纯运算符——`{fetch("…")}`/`{eval(…)}`/`{globalThis}` 无注入即不可用（函数调用本身即语法错误）；验收测试：注入 attempt → 求值失败降级字面量（A3 §4.5 测试面）。
- **块级指令**（10.2/10.3，树之上配对）：
  - ComponentTreeBuilder 产出树后，`BlockDirectiveProcessor` 识别 Expr 节点 raw 以 `#if`/`:else if`/`:else`/`#each`/`/if`/`/each` 开头者，栈配对块区间；
  - `{#if}`：逐分支求值条件，命中分支的子树进入渲染，其余剔除；`:else if` 多分支；未闭合 `{#if` → 整块降级字面量（N-0 流式安全）；
  - `{#each items as item, i}`：items 求值（数组）→ 子树克隆 ×N + 作用域注入（item/i）；**稳定 key**：子组件有 key 属性用之，缺失 → 索引兜底+警告日志（A3 §4.3，carousel-item key 先例）；
  - 流式：指令未闭合期间字面量，闭合后重扫升级（与 JSX 块同一门控范式）。

### 3.2 状态模型（9.1，N-4-2）

- **MessageScope**：每条消息一个状态容器（VM 层持有，`mutableStateMapOf<String, Any?>`），键 = 组件 id（或 seed+tag+序号派生——N-5 身份基础）；经 CompositionLocal 下发渲染器（LocalCitationLookup 同范式）。
- **受控组件**：`value`+`onChange` 成对绑定（9.12 #2）；Checkbox `checked`+`onChange`（#3）；onChange 写 MessageScope → Compose state 变更 → 重组 → 表达式重求值（#4 闭环天然由 Compose 状态驱动）。
- **声明式状态**（`{@body const [value, setValue] = DIL.useState(0)}`）：ChatGPT 宿主专有封装——我方等价物 = MessageScope 槽位（defaultValue 初始化一次）；DIL 语法本身不解析（宿主差异，如实登记）。
- **流式稳定**：同一 seed+key → 同一槽位（重扫不丢状态）；状态持久化（跨会话）= 后续（N-5）。

### 3.3 交互控件（PART 9，N-4-2/3）

**注册表新增**（属性白名单=A3 各节原文表；Schema 校验同 N-1 机制）：

| 标签 | 属性数 | M3 映射 | 备注 |
|---|---|---|---|
| button | 12 | Button/OutlinedButton | variant/color/pill/size 词表共享 badge 先例；**onClick 缺失/空 → 禁用态**（9.12 #5/#7：禁装饰性控件、不假装成功） |
| input | 17 | OutlinedTextField | inputType 枚举映射；invalid/required 视觉态 |
| textarea | 16 | BasicTextField+autoResize | rows/maxRows |
| checkbox | — | Checkbox | checked+onChange |
| radio-group / radio | 9+4 | RadioButton + 整行单选 | **radio allowedParent=radio-group**（按 PART 9.6 原文校正；现行子集见 §10） |
| select | 17 | ExposedDropdownMenu（或自组） | options 数据协议；popover 词表共享 align/side |
| segmented-control | 10 | SegmentedButton | 直接对应 |
| slider | 13 | Slider+marks | min/max/step |
| date-picker | 16 | DatePickerDialog | min/max 区间适配；弹层词表共享 select |
| form | 已注册 | 容器 | onSubmit 收集子控件值走 MessageScope（S） |

**接线**：控件 onChange → MessageScope 写 → 重组；表达式/绑定展示同步（#4）。

### 3.4 数据绑定路径引用（PART 11，N-4-4）

- **路径解析器**（纯函数）：`reference.field.subfield` / `reference.array[0]`——点分+常量下标；根标识符 = bindings.refName（turn{N}{entity}{idx}）；payload=BindingEntity.payloadJson（黑盒透传）。
- **声明表语义**（11.1）：路径根不在 bindings → 求值失败 → 字面量/占位（「数据不可用」明示，11 规则：不得猜测字段/不得构造不存在的引用）。
- **解析失败**（动态拼接/越界下标/不存在字段）→ 降级字面量（呼应「不假装成功」）。
- **契约校验**（11.3/11.4）：商品卡四字段（title/displayed_price/merchant/product_page.uri）+商家（name/address）校验规则——**电商卡片本体超范围，仅校验规则**（A3 §5.3 建议）；评分对象黑盒透传不拆解（§5.4）。

### 3.5 八条交互原则 → 验收测试面（9.12）

| 原则 | 验收 |
|---|---|
| 1 控件必须实际工作 | 每控件真机交互清单（设备验证） |
| 2 受控=value+onChange | Schema+接线测试（fake scope） |
| 3 checkbox=checked+onChange | 同上 |
| 4 改变后展示同步 | 表达式重求值测试（state→eval→render 链） |
| 5 禁装饰性控件 | onClick 缺失→禁用态测试 |
| 6 不声明不存在回调 | Schema 静态拦截未知回调名（注册表白名单天然覆盖） |
| 7 不假装成功 | 无回调/失败路径诚实态测试 |
| 8 外部行为走授权接口 | 超渲染器范围（v3+ 议题，登记不实现） |

## 4. 分期与任务拆解（每期独立可验证）

| 期 | 内容 | 量 | 验收标准 |
|---|---|---|---|
| **N-4-1** | 表达式词法+AST+求值器（纯函数）+ 块指令处理器（树级，纯函数） | M | 规范原文锚点测试（{2+3}/{value}/{cond?a:b}/{#if}/{#each}）+ 安全红线测试（注入 attempt→降级）+ 未闭合降级测试——全量回归绿 |
| **N-4-2** | MessageScope+控件注册（button/checkbox/input/textarea/segmented/slider）+首批复控件渲染+受控接线 | M | fake scope 接线测试 + 禁用态测试 + Compose 渲染设备清单 |
| **N-4-3** | radio-group/radio（allowedParent）/select/date-picker/form + 八原则验收测试面 | M | 父子校验测试 + 原则 1-7 测试 + 设备清单 |
| **N-4-4** | 数据绑定路径解析器（消费 bindings 登记表）+ 契约校验规则 | S-M | 路径解析纯函数测试（命中/越界/未声明/动态拼接降级）+ 契约校验测试 |

依赖：4-1 → 4-2/4-3（展示同步依赖求值——9.12 #4 联动）；4-4 在 4-1 后可并行。**N-4 完成 = 宪章文件三全清**（PART 4-13 渲染面+求值面全交付）。

## 5. 风险与诚实边界

- 表达式子集 ≠ JS：无函数/闭包/异步/赋值——遇之降级字面量（文档化，不假装完整 JS）。
- MessageScope v1=消息作用域（VM 持有）：跨消息/跨会话持久化、N-5 完整身份层=后续。
- 块指令流式：未闭合期间字面量（N-0 门控），闭合后升级——重扫稳定性靠 seed+key。
- 控件触发工具调用=9.12 #8 超渲染器范围（v3+ 另案）。
- Compose 控件/渲染无法 JVM 单测（词法/求值/块配对/路径解析=纯函数全覆盖；控件交互列设备清单）。
- DIL.useState 语法不解析（宿主专有封装，MessageScope 等价承接，如实登记）。

## 6. 决策记录（本设计内裁决，入 DECISIONS 候选）

- **D-N4-1**：自研词法+求值，**不引 QuickJS**（native-render 报告结论重申；求值面刻意收窄=安全+体积+可测性）。
- **D-N4-2**：求值环境**默认拒绝**（只注入状态/绑定/纯运算符；未注入即不可用——比黑名单稳）。
- **D-N4-3**：MessageScope 消息作用域 v1（Compose state 天然驱动 #4 同步闭环；持久化后续）。
- **D-N4-4**：局部函数定义首版不支持（降级字面量+日志；规范「可以」=可选能力）。
- **D-N4-5**：表达式与控件**联动分期**（4-1 求值先行，4-2 控件紧随——9.12 #4 要求两块联动交付，分期粒度保证每期可验证）。
- **D-N4-6**：radio∈radio-group 走 allowedParent 强制（stack-item∈stack 先例复用）。

## 7. 表单提交回路（表单批，2026-12-30 补记——最小可提交闭环）

> 依据：GPT-6.1 Sol 02 报告 §3 建议（「最小集=input+checkbox+本地 submit；编辑→验证→预览结构化摘要→回填输入框→用户明确发送→模型消费。不自动发、不执行任意模型回调，协议仅白名单本地 action」）+ 用户模型身份规则（docs/MODEL_IDENTITY.md：该建议属 GPT-6.1 Sol 历史判断，待 GPT-6.3 Astra 重新定标确认）。

**交付**（585 测全绿）：
1. **form 容器渲染**（原走容器降级）：renderForm 下发 FormContext（collect 遍历子树读控件值 + submit 白名单动作）；无 onFormSubmit 处理器→不下发→submit 按钮禁用态（诚实）。
2. **submit 按钮**（AR-1 唯一例外）：button 带 submit 属性（≠false）且处于有处理器的 form 内→启用；onClick=collect→submit。**不自动发送、不执行模型任意回调**（9.12 #8 边界不变——submit=收集控件值回填输入框，用户明确发送）。
3. **值收集**（collectFormValues 纯函数）：遍历 form 子树，控件标签集（input/textarea/checkbox/segmented-control/slider）经 MessageScope 读交互值（初值兜底）；键名回退链 id→name→label→tag#序号。
4. **回填桥**：VM formDraftInsert StateFlow→输入框 LaunchedEffect 应用+saveDraft+consume（一次即清防重复回填）；formatFormSummary 纯函数格式化（【表单提交】+逐字段）。
5. **接线**：NativeJsxBlock.onFormSubmit→LocalFormSubmitHandler→renderForm；FoldableMarkdown/Bubble 透传；主聊天消息注入 vm::submitFormValues。

**诚实边界（登记）**：
- form 内 #each 控件：静态遍历共享键→单值收集（实例级收集待身份层迭代穿透——N-5 后续）；
- segmented-control A3 白名单无 name 属性→表单键名走 label 回退（与 input/checkbox/textarea 不对称，如实登记）；
- 无 key each 重排错位（specs/06 §5 同边界）；
- 提交不触发模型调用（用户审阅摘要后自行发送——模型消费在发送后）；
- Compose 接线（按钮 enabled/onClick/回填时序）无 JVM 测试→真机验证列设备清单。

**决策**：D-FORM-1 submit=唯一放行本地动作（白名单）；D-FORM-2 回填不自动发送（用户明确发送）；D-FORM-3 无处理器→禁用态（不假装可提交）。

## 8. AR-31 静态表单的回填契约（2026-12-31；替代 §7 对可提交范围的描述）

1. 按钮仅接受裸 `submit` 或 `submit="true"`。有未识别的禁用表达式、无作用域、块未闭合、无本地处理器、处于循环或未决分支时不开放回填。可执行动作固定标为“填入草稿”；不按模型的标签承诺外部操作，不执行模型回调，不自动发送。
2. `FormProjection` 是展示与点击间的契约。先判断是否可操作，点击时重新从实际控件键读取；`Ready` 才携带结果，`Blocked` 只有原因，不允许部分回填。静态表单支持直系字段和 row/col/card 容器，内层 form 自成边界。禁用字段不进入结果。名称冲突、无字段、必填缺失、未选有效值、声明无效、未支持的容器字段均不通过。
3. **消息不能替代凭据输入界面**：`inputType` 仅允许普通文本、数值、邮箱、网址、电话及相应别名；密码、动态/未知类型、带 mask 的字段不提供输入，其 id 不向表达式发布内容，含此类字段的表单不回填。这不等于识别普通文本框中的敏感文字；用户仍应在发送前核对草稿。
4. 滑块范围须为可表示的有限正跨度，显式步进仅支持均匀的 2–1001 个区间（Compose 最多 1000 个内部刻度）；展示、初值及回填均使用同一钳位/吸附规则。分段选择使用同一解析器，支持受限表达式和可解析的静态数组，拒绝空、超过 100 项、重复值及非有限数。阈值是保护值，不是真机性能结论。
5. 表单内条件/循环暂不回填；未决指令降级区只读，循环内控件在有可靠实例身份前只读。容器内别名注册按子树指令重建；这不等于已完成跨块歧义诊断、嵌套层级状态或动态表单（AR-26）。设备须另验点击、说明、草稿追加和零自动发送；纯函数测试不等于设备验收。

## 9. AR-15c：表达式有界求值（替代 §3.1 对预算和失败行为的旧说明）

1. **原文与词法**：按 UTF-16 单元计，单式 8,192，正文花括号内的指令含关键字和填充空白，先查后拆，静态或动态选项同限。只接受 1,024 个词元，按词元起点拦截，数字不超过 128 单元。常量路径最多向下 32 段，下标 0～4,095（至多 10 位）；缺失与显式 null 不混淆。数组与对象字面量合计最多 320 项，构树、求值各自先验再构造；兼容 100 个 `label`/`value` 选项合计 300 项。循环和选项的直接数组字面量按已知长度先检查，再求元素值。
2. **结构与语义**：嵌套、单目递归、真实 AST（含根与叶）、求值路径分别至多 64 层。同优先级连续运算存为一条链，迭代左折叠；保留本子集 `&&` / `||` 同级、操作数返回、三元与逻辑短路。数值比较与真假判断统一适配注入的 Number，拒绝非有限值。
3. **一次消息计划**：各块、条件、循环、内联、选项共享 10,000 步、524,288 单元处理量。节点、链运算、路径段、集合构造和选项项数计步，非随机访问 List 下标另计遍历。处理量计入路径、键、字符串读入、中间拼接以及选项键和标签检查。单标量和每次求值的累计拼接各限 65,536，分配前预留；不是只看最终长度。失败不退款，未选分支不求值；同一快照按模板缓存内联及选项语法结果，不缓存求值结果。与 specs/06 §9～10 的分段、节点、访问和展示量独立计量。
4. **降级与点击**：超限时只读整块原文并提示原因，不激活已展开的局部控件。不超预算的非法内联式保留字面，条件/循环未决按原契约只读，普通无效选项保留占位。只格式化有限标量；集合限于路径、迭代等结构化消费，不拼接、不递归转文字；失败原因不插入原文、变量名及值。选项先检查 100 项上限再取项，字符串先计量再判空、去重。静态表单复核在单次检查内共用独立同限额度，点击还须通过当前消息计划校验，拒绝部分回填；动态回填依然不开放。
5. 以上是本地规则，不是设备性能保证。完整绑定注册、跨块别名与实例身份（AR-26）、异步解析和流式计算（AR-15d）、真实 Compose 与设备验收分开追踪。

## 10. N-4-3a：单选组（2026-12-31，PART 9.6 与 9.12）

```jsx
<form><radio-group id="period" label="出发时间" direction="horizontal" defaultValue="清晨" required><radio value="清晨"/><radio value="午后"/><radio disabled value="深夜"/></radio-group><button submit/></form>
<text>当前选择：{period}</text>
```

1. `radio-group` 九属性按原文，`radio` 四属性且必须直属。只有组是字段，子项 id 不产生控件键、表达式别名或额外草稿字段。建树时由 `RadioGroupSpec` 一次分析**原始**子树，组内仅容许空白及 1～100 个静态单选项；子项文字只作纯文本，缺省显示值。标签和值不同则同时展示，避免用户只能看到别名而看不到要填入的实际值。横向 `horizontal` / `row` 自动换行，默认纵向；整行一个单选语义与点击入口。
2. 本地协议取去首尾空白的非空静态字符串；组的 id/name/label/value/defaultValue 及子项 value 不接受表达式、裸属性或含控制字符的值。大小写有别，禁用项也参与去重。`value` 优先于 `defaultValue`，显式初选必须命中可选项。`disabled`、`required` 只有缺省或静态 `false` 才关闭；禁用子项不可点击，不触发必选；组或任一可用子项声明必选，则必须选中某个可用项。禁用组不进入草稿，启用组须至少有一个可用项。
3. 孤儿项、错父、未知或重复属性、组内指令、嵌套标签、表达式标签、非法值域等到达展开器时整块保留原文，不能激活其中的按钮或导出局部别名。每份展开按组原文长度和实际全部节点记账，不能通过重复单选绕过消息额度。普通条件可控制整组可见性；循环内仍只读，涉及条件/循环的原树表单不回填。
4. 遵守 specs/06 §14：`onChange` 不执行模型代码，交互是本地 `BlockEvents.choose` 写唯一组键，不能经 `edit` 注入；单选、分段、勾选共用当前页 Ready、编辑代次及别名检查。在途展示旧树不允许离散写入。只有有效选项进入表达式、选中态及草稿；同一结构键若残存旧选项，值域外或已禁用时不回落为默认选择、不公布别名值、不能回填，须手动重选。可选且从未选择时不造表达式值，显式草稿记为“（空）”，与旧值失效区分。
5. 回填仍是用户点击“填入草稿”才执行的本地动作，不自动发送。生产投影额外按当前块准入键核对每个非禁用字段，避免不支持的外层容器使控件禁用却能填入其初值。渲染测试间增加单选专用、本页内存态样本，点击后仅在卡片内预览上次填入的测试草稿；不读写任何聊天。JVM 核实原树、计划、事件、表达式及草稿，不替代真实 Compose 与设备验收（specs/03）。
6. 此批不覆盖 `select`、`date-picker`、所有控件的八原则复核或 N-4-4。PART 9.12 #8 不因此放开外部操作；不识别 DIL Hook、不执行任意模型回调、不新增持久化。

## 11. N-4-3b / AR-38：下拉与分段的共同值域（PART 9.7、9.8）

```jsx
<form><segmented-control id='route' label='路线' options={['山线','海线']} defaultValue='山线'/><select id='pick' name='站点' block required clearable placeholder='请选择站点' defaultValue='松林' options={route == '山线' ? ['松林','石桥'] : ['海湾','灯塔']}/><button submit/></form>
```

1. `select` 按原文登记 17 属性，不臆造 label；字段名优先 id，次选 name，再用表单序号。展示可用 name、id、placeholder；下拉锚点由 Material 3 自动定位，支持 block、pill、必选提示、选中标识、清空。align、side、icon、size、variant 仅登记，不承诺定制弹出方位、图标与样式。分段改为可换行的单选语义，二者的标签不同于值时同时展示。任何 `onChange` 都不执行模型代码，改变只写当前控件位置键。
2. `options` 接受受限表达式或静态数组文本。`ChoiceDomain` 取 1～100 个非空单行有限标量或 `{label,value}`，实际值非 null，不支持单项 disabled 等扩展，按显示串去重，`[1,'1']` 不可选。普通无效选项占位，不能读、写、回填；嵌套正文或子控件、展开超限则拒整块。表达式、节点和显示量共享原预算，保留 §9 的静态表单整次复核额度；不调用第二套 JS/JSON 解析器。
3. `value` 优先于 `defaultValue`，仅声明初选，不写入 VM。静态引号属性按唯一显示串查实际值（例如 `value='1'` 配 `[1]` 发布数字），花括号形式仅支持同类型标量字面量。**交互和已写入的历史值不转型**。非法初选、旧选项失效和同形异型旧值不能借默认值复活，不导出表达式值，草稿不部分回填。用户可按当前选项重选。布尔 `false` 是合法选择，即使必选也不等于未勾选；草稿保留真实类型，到摘要显示时才格式化选项值，复选框保留勾选文案。
4. 状态分为未选、已选、显式清空、失效。未选不制造别名值；仅下拉的裸 `clearable` 或静态 `true` 允许从有值或失效状态显式清空，写入位置键的 null 遮蔽默认值，表达式可读 null。撤销清空权限后旧 null 视为失效。可选下拉未选或清空都可手动填为“（空）”；必选下拉及原分段必须命中选项。
5. 遵守 specs/06 §14。后台按实际展开项生成选中状态，别名比较已核验状态而非选项表引用，依赖修正仍至多一次，不稳定则保留原文。非法或不存在的别名在表达式中仍按旧约定保留字面。页面、代次、选项或权限变化时撤下弹层；事件另核活动块、已发布代次、唯一控件键及当前选项，不能经连续 `edit` 写入。回填复核当前计划并遍历原树；不开放循环编辑、条件/循环表单回填、持久化、自动发送或模型服务。
6. 渲染测试间「组件 · 分段与下拉联动」只预览本卡上次主动填入的草稿，各卡独立，不读写聊天。菜单开闭、屏幕阅读、回收与焦点、聊天草稿等仍需 specs/03 实机验证。日期控件、表单白名单及八原则全面对账、绑定来源契约仍分属后批。

## 12. N-4-3c：原生日期选择（PART 9.10）

```jsx
<form><date-picker id='day' block required clearable placeholder='请选择出发日' min='2028-02-28' max='2028-03-01' defaultValue='2028-02-29'/><button submit/></form>
<text>出发日：{day ? day : '未选择'}</text>
```

1. `date-picker` 只登记 §9.10 的 16 个属性，无 name 或 label，草稿字段名取 id 或无名字段序号。block、pill、静态 placeholder 和必填提示接线；align、side、size、variant 仅登记。使用 Material 3 `DatePickerDialog` 与日历，关闭文本模式切换。`onChange` 不求值、不调用外部服务；本地事件只写字段位置键，不把声明写回 VM。
2. **本地日期契约**：原文未规定格式，使用十位 ASCII `yyyy-MM-dd` 静态字符串，按 ISO 公历严格校验，不收空白、时刻、时区、时间戳或表达式。默认年界与实测 M3 `DatePickerDefaults.YearRange` 一致：1900～2100。min、max 含端点，可相等；缺边取该侧默认值，非法或反向范围不自行换序。建树时解析 `DateDomain`，无效范围、重复或未知属性、非静态或空 id、有内容的子树进入展开时整块保留原文；每次展开按完整标签和节点记账，不能靠循环绕过额度。
3. `value` 优先于 `defaultValue`，只作初选。已写入的历史必须仍是本范围内的规范字符串；初选或历史失效时显示错误，可重选，不回落默认值、不向表达式公布、不部分回填。未选择不造别名值。只有裸 clearable 或静态 true 才允许从已选或失效状态主动清空，写入可读的 null 遮蔽初选；撤销清空权限后旧 null 失效。可选字段未选或清空可回填“（空）”，必选则阻止整份回填。沿用 §§8～9 和 specs/06 §14：禁用字段排除、重复 id 不授权、循环只读、动态表单不回填；按原树和本块准入复核，必须手动填入，绝不自动发送。
4. **日期不表示本地时间瞬间**。在 M3 边界以 `LocalDate.toEpochDay()` 与 UTC 零点毫秒往返，拒绝非整日或界外值，不经设备时区转换。已选日定位其月份；无选中日时仅将本地今天限制到可选区间来定位日历，不制造初值。初始定位、年份列表、逐日可选性、确认与旧值复核来自同一闭区间。
5. 每次打开分配独立弹层身份，选日仅改本次日历草稿。确认、清空须同时持有当前弹层身份、当前展开节点、活动块、发布代次和字段准入；普通 `edit` / `choose` 不可代写日期。取消、点外、返回、离开组合不写入；重开、换页、计划替换或失效后，旧回调不可借同名或同代次重放。日历草稿不持久化。
6. 渲染测试间「组件 · 闰日与日期范围」只预览上次主动填入的本卡草稿，不与聊天或其他样本共享状态。设备闰日跨月、时区、弹层、回收、焦点、无障碍、真实聊天回填及性能仍待 specs/03；不据此签完 §9.12 八原则、form 属性或 PART 11 绑定来源。

## 13. N-4-3d：本地表单与 PART 9.12 八原则（2026-12-31，替代 §3.3、§7–8 的冲突处）

`form` 按 PART 5.1 的 24 项和 9.11 的 `aspectRatio/maxSize/minSize/onSubmit/size` 登记，计 29 项。`renderableV1` 表示有本地渲染路径，不代表全部样式可用：当前是纵向、占满可用宽度、固定间距；不按属性定制布局。`onSubmit` 不是可执行回调。`input/textarea/slider` 继续兼容原有 `label` 扩展，不把扩展误记为原文。下表只记录本地实现和 JVM 覆盖；真机步骤均见 specs/03，不能据此宣称完成设备验收。

| §9.12 | 实现与限制 |
|---|---|
| 1 控件实际工作 | 可输入单/多行文字，勾选、拖动滑块、单选、分段、下拉、选日。表单唯一动作是将当前完整字段追加到草稿。无 scope、未闭合、循环、歧义别名、禁用字段均无写权限。 |
| 2 受控绑定 | 由原生 `value` + 变更事件读写同一消息位置键。`value` 优先于 `defaultValue`，文本只收静态字符串，显式空串、空白都保留。文本与滑块只走连续 `edit`，离散选项、日期另有授权；不模拟模型声明的 JS Hook。 |
| 3 Checkbox | 整行一个 `toggleable` 入口，`checked` 优先于 `defaultChecked`（包括显式 false），只认裸属性、静态布尔串或花括号内的 true/false 字面量。仅布尔离散事件有效，`value` 不是勾选状态。 |
| 4 展示联动 | 标量声明在建树时解析。滑块写入、显示、页别名、原树与摘要按同一 Float 刻度钳位/吸附。历史类型失效不读不填，可重新输入；单选明确写入的 null 不是“从未选择”。只在确认的页面快照中发布表达式，异步展开期间不接受离散动作与回填。 |
| 5 禁装饰操作 | 非提交按钮显示“不支持”说明，不冒充可用按钮。仅裸 `submit` 或静态 true、无声明错误、无组件子项、`disabled/loading` 缺省或静态 false 的按钮可申请回填；文字固定为“填入草稿”。 |
| 6 不声明未知回调 | 仍按白名单处理，未知或重复表单、字段属性不能据首值回填；有错误的按钮不授权。`onChange/onClick/onSubmit` 只登记、不执行。无 DIL、函数求值、通用事件桥。 |
| 7 不假装成功 | 阻断时给字段/表单提示，不生成半份摘要；旧手势无副作用。聊天在点击内同步追加，不再经 VM 的单槽 StateFlow 合并/延后，保留已有原文包括空白。`【表单提交】` 是可编辑草稿的历史格式，不是发出或保存成功的通知。 |
| 8 外部服务 | 无授权接口，不启用。回填不调用工具、外部服务或发送入口；用户须自行审阅并另行发送。 |

**提交边界**：在实际计划中，只沿根、row/col/card 与 form 建立按钮实例 → 最近表单实例的对应关系，内层独立，不透传给降级或未支持的容器。控件键不能替代按钮授权；点击时复核当前活动块、处理器、计划代次、发布状态、别名、实例归属，再从原树核全部可操作字段。静态字段收集仍按 §8，变更的标量类型和无效声明不能回填。条件、循环表单不开放；禁止跨页借用回调。生产异步未发布前不可提交；同步 JVM 适配沿用原同帧连续输入校验。

**证据入口**：`FormContractTest` 覆盖标量冲突、历史与事件类型、按钮/表单归属、同代换计划、快速重复追加及「组件 · 本地行程表单」样本。`BlockEventsTest`、`ComponentAliasesTest`、`RadioGroupTest`、`OptionFieldsTest`、`DateFieldTest` 也按实际按钮实例驱动。样本仅预览本卡最后一次草稿，不读写聊天。真实组合、点击、输入法、焦点、回收、性能和聊天保存另验。未实现真实 DIL 回调、动态表单回填、循环编辑或状态持久化。

## 14. N-4-4a / AR-6：绑定的版本来源（2026-12-31，替代 §3.4 和 specs/04 中仅凭登记表存在性授权的描述）

**先判来源，再判字段。** `refName` 只是 run 内部可重用的短名。同一会话的两次搜索都可能叫 `turn1websearch0`，时间、顺序、模型正文、PART 12 的短引用 ID 均不能指明属于哪次生成。移除会话级首条查询和吞错回退。当前仅接通生产写侧，查询为 DI 可用的后台同步 API，未接渲染。

### 14.1 写入与恢复

- `CitationRegistry.register` 在 binding 写入成功后才返回 `BindingStep`。工具调用序号从 1 开始，每调用一次递增（包括失败、无资源），不等于模型工具轮数 `toolLoops`。沿用原有短名派生和行主键，另保留完整工具名和完整步骤 ID。PART 12 的逐项登记与本收据互不授权。单次登记失败不撤销模型回复。
- `AgentLoopOrchestrator` 只把成功登记的步骤交给成功的 `LoopResult`。单智能体和群聊共用 `AgentReplyTarget.append`：在 `InsertDeleteUseCase` 分配消息、版本 ID 后、首次 INSERT 前生成 metadata，同原回复事务落库。无需 REPLACE、补写或 Room 迁移。无工具的成功 W2 可有空清单；纯生成、停止、超时、编辑、重生成、旧版只有 runId 的记录没有本授权，不沿父版本反推。切回原版仍用原收据。
- 固定紧凑 JSON v1，键序为 `runId`（完整）、`agentStatus`（success）、`toolLoops`（0～64）、`bindingV1`。末项是 `[会话ID, 消息ID, 版本ID, 智能体ID, 角色ID或空串, [[调用序号, 完整工具名, 完整步骤ID], ...]]`。群聊发言者是角色，运行者是智能体（可能是 `char:<id>`），不相互替代。收据不复制正文、参数、工具载荷或思考。
- 最多 64 项，调用序号严格递增、步骤 ID 唯一；ID 为 1～128 个 ASCII 字母、数字或 `_.:-`，工具名 1～64 个字母、数字或 `_.-`。不支持的身份或过量时整份收据放弃，保留原回复和基本 metadata。读时先限 16,384 字符、深度 4、字符集，解析后按固定编码逐字核对；重复键、尾随、隐式类型转换、额外字段一律不授予。将来扩展须显式版本化。
- `DataManageScreen` 的备份 schemaVersion 3 透传 metadata 字符串、bindings、agentRuns、runSteps。导入可覆盖行，导出未保证同一快照；不能假定恢复后关联齐全。此契约校验本地关系一致性，不认证导入文件或原始数据真伪。旧记录不补猜。未执行真机导入导出。

### 14.2 查询结果

`AppContainer.versionBindings.lookup(会话ID, 消息ID, 版本ID, refName)` 应由后台调用。一次 Room 事务内先核消息与首版 AI 版本的关联、收据与说话人、成功 run 的会话/智能体/轮数，再按声明和候选查重。仅最后一步按完整行 ID、会话、run、step、refName、toolKind 与同 run 成功的 `tool_call` 联合读取载荷。前三步不取消息、工具结果或提示正文。事务保证单次查询一致，不代表页面还在显示该版本。

| 结果 | 含义 |
|---|---|
| UnknownSource | 未知、过旧、不匹配的版本、身份、run、步骤或行标识；禁止借用任何其他版本。 |
| Undeclared | 已核准的来源中没有这个根名，即便表内有同名行也不读。 |
| Ambiguous | 收据中短名重合，或同会话 + run + refName 有至少两行（只取至多两个 ID 判重，先于步骤过滤）。 |
| Missing | 收据有唯一声明，但指定会话与 run 下无候选。 |
| Oversized | N-4-4b 增补：已核准唯一来源，但资源超过 65,536 字节。不把整列放入游标，不截取前缀。 |
| LoadFailure | 查询或事务异常，不伪装缺失；协程取消单独透传。 |
| Matched | 仅证明单条登记与版本归属相符，返回完整工具名、run、步骤。N-4-4b 后不再暴露 payloadJson，离开事务后在后台读 `projection`，不可直接据此显示字段或触发动作。 |

### 14.3 后续边界

`web_search` 实际为 `[{kind:url,name,uri,snippet}]`，`image_search` 为 `[{kind:image,name,uri,pageUrl?,desc?}]`（形状示意），`web_fetch` 未在此声明这类资源。当前工具回填文本含 PART 12 引用而非 PART 11 字段声明。不得把搜索结果当商品、商家或新闻，不得自动取首项。N-4-4b 字段边界见 §15。N-4-4c 再处理模型可见声明、异步加载/失败、页面代次、命名冲突、预算与展示规则（含 §11.6）。不得向 MessageScope 或通用 JSON/Map 路径求值器直接注入原载荷。

证据入口：`AgentReplyTest`（真实循环 + 假工具与存储 → 回复提交 → 按版本读取）、`VersionBindingsTest`（重名、同毫秒、跨版本、编辑、备份字符串、空/损坏关联、失败与取消）、`CitationRegistryTest`。设备验收另见 specs/03 T4d。

## 15. N-4-4b：资源投影与只读路径（2026-12-31，细化 §14.3，替代 §3.4 的原载荷透传设想）

### 15.1 三道独立检查

1. **归属**仍按 §14。Room 以 `length(CAST(... AS BLOB))` 控制进入游标的列；不能用字符数或在 NUL 处停止的 SQLite TEXT 长度。ASCII 收据上限 16,384 字节；资源上限 65,536 字节，匹配但超限返回含空列的行，无匹配则无行。不据此声称 SQLite 内部不读取或不分配。
2. **契约**：一次 `Matched` 按完整工具名惰性解析一次，结果为 `UnsupportedTool`、`InvalidPayload`、`LimitExceeded` 或 `Ready`。只有整份合格才产出私有、只读的字段集合。已登记不等于合格。本层不读库、不做 DNS、不发请求。JSON 只用双引号、规范转义和有效 Unicode，拒绝重复键（包括转义别名）、尾随、注释。契约字段拒绝未知键、错误类型、显式 null；不透明对象内部只检查语法和限额。超长不截断，坏项不删除、不过滤重排。键最多 64 个 UTF-16 单元；总计至多 512 个对象成员和数组元素。无正文诊断。
3. **显示**：契约只给出候选用途，非模型可见声明。N-4-4c 尚须核定实际回填、声明交集、版本/页代次与 §11.6 后才可显示。不得通过普通 Map、JSON、MessageScope、循环变量、表单值或函数回调暴露内容。网址只作网址文字，非打开或加载授权；所有文字按纯文本消费，不重解析标签、表达式或 Markdown。错误用明确不可用态，不得代填模型硬编码或邻版值。

### 15.2 当前 W2 两种顶层数组

- 精确匹配 `web_search` 或 `image_search`，不用裁剪去符后的 toolKind 判契约。每份 1～20 条。以 `ref[0].name` 等常量下标选择，不自动取首项，不杜撰 `items` 键。路径不含外层花括号；最多 128 个 ASCII 字符，只收不带前导零的 1～9 位非负十进制常量下标，拒绝动态索引、字符串键、空白、计算或拼接。裸根、整行、任意容器均不可读。
- 网页：每项 `kind="url"`、`name`、`uri`、`snippet`，均须为字符串。网页生产侧可返回有标题但空网址，或空摘要；空白值算对应项缺失，不生成假网址或摘要。图片：`kind="image"`、`name`、`uri`，可省略 `pageUrl`、`desc`。`kind` 只判型；`desc` 未进入现有工具回填，验证后不开放显示。不得跨契约借用字段。
- `name` 非空白、最多 1,024 单元；摘要与描述最多 4,096 单元。网址非空时最多 4,096 单元，须是有主机、无用户信息、端口合法的绝对 HTTP(S) URI；不做补全。图片直链必填。结果区分非法路径、未声明、越界、缺失、用途不符；值不经隐式转型。

### 15.3 §11.3～5 独立契约

尚无此类生产工具。独立校验器只检查指定实体的输入，不从搜索、引用短名或正文推断。商品必需 `title`、`displayed_price`、`merchant`、`product_page.uri`；商家必需 `name`、`address`；新闻必需 `title`、`url.uri`。均为非空白字符串，网址的父级必须为真实对象而非含点的平面键。商家可附 `rating`，只检查对象外形、文法和限额（对象原文 8,192 单元、总容器深度 6），不解释内部字段，整体仅供商家评分组件。无通用字符串或分段读取接口。未实现评分组件、实体卡片、工具声明或交互。

实体根校验只接受 `turn` + 1～10 位数字 + `product` / `business` / `news` + 1～10 位数字，与指定契约一致；根名合规也不能证明声明存在。普通字段最多 1,024 单元，地址、网址与不透明对象内的字符串值最多 4,096 单元。评分对象内的数组限 64 项，非字符串标量限 128 单元。入口见 `BindingProjectionTest`、`SearchToolRegistryTest`、`AgentReplyTest`、`VersionBindingsTest`。

### 15.4 N-4-4c 预查（后续工作，不是已启用的声明）

- `ToolRegistry` 先构造全量资源，给模型的 `formatted.take(8000)` 可能在项目中间截断，图片说明本来就不回填。`ToolCallRequest` 有 run、step，无调用序号。`AgentLoopOrchestrator` 才持有序号：先 `finishStep(...outputJson = tr.content)`，后登记并取得收据，最后发 `ChatMessage(role="tool", content=tr.content)`。不可回搜自由文本认定哪些路径已可见，不在登记成功前承诺引用。
- 先做可独立验证的声明计划，限定实际回填的完整项目、允许字段和总预算，区别旧 bindingV1 与真的声明，预留明确版本。失败、截断、取消、声明或收据超限不承接授权。四协议要核序列化，特别是 Gemini 按名称关联、Codex 显式 `input_items` 优先于消息列表（未见生产传参，不据此报告线上事故）。
- 后做后台读取和页级版本闸门，最后同步开放模型与只读展示。未接就绪前，不引导生产模型输出无法显示的语法。禁止把所有投影字段视为已声明，禁止逐表达式查库、泄露隐藏字段或重放旧页结果。全局预算、取消、失败重试、遮蔽、§11.6 和设备证据仍待验证。
