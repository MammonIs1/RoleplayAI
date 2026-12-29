# RoleplayAI 独立项目审视

> **身份澄清注记（2026-12-30 03:00 加，内容未改动）**：本报告作者为 **GPT-6.1 Sol 临时替代会话**（星驰 API，因星驰无法提供 GPT-6.3 Astra 而临时替代，见 docs/MODEL_IDENTITY.md §3）。本报告结论属 GPT-6.1 Sol 的专业判断，**不是** GPT-6.3 Astra 的成果；「Astra 专项子代理」的本次指定身份为 Pirten gpt-6.3-astra。历史记录如实保留，不追溯改写。

审视：Astra/GPT-6.1 Sol，2026-12-29 20:23:16（Asia/Shanghai，命令实取）。基线70e1a34/实现6d85190，后续修复不在内。未读主代理理解、未操作设备/改源码；抽样非全覆盖。

## ① 独立项目理解：架构、能力地图、真实完成度

【事实】这是“具有通用客户端底座、但执行入口仍高度角色化”的原生应用，而不是已经成形的通用Agent平台。[目标规格][P]要求Agent与Character分离、研究/创作/工作区并列；[聊天生成][C]的工具循环却只挂在群聊角色轮次，并用`web_search`开关决定是否进入Runtime（1047—1103行）。普通问答尚不能等价享用这一能力。

【事实】[容器][D]组装Room、四协议路由、搜索、Prompt与消息用例；[Prompt构建器][R]实际注入角色/世界/记忆/关系/知识。历史“领域完全没进聊天”已不能整体套用今天，但“纯件成立≠生产接线成立”仍是主要风险。

【事实】渲染链为Fold分段→扫描/注册校验/建树→块指令与表达式→Compose；消息/版本/分支pin、生成快照、流式监督器有实质资产。【判断】默认拒绝求值应保留；产品尚属工程样机。

【事实】执行`./gradlew :app:testDebugUnitTest --rerun-tasks`：exit 0，1分9秒，25任务执行；XML聚合55套/556测，失败/错误/跳过均0（rendering217、agent/runtime82）。首次增量全UP-TO-DATE不算重跑。schema=v14/31表。不代表Compose/迁移/真机验收。

## ② 关键发现与问题（按严重度）

以下为代码证据，非真机复现；P1应阻止宣称全清。

### P1-A：关键接线在主线程失效，并被容错掩盖

【事实】[聊天][C]:1506向组合树传同步`citationRegistry::lookupCitation`；[渲染器][N]:532/970/1034在组合期直接调用；[登记器][G]:106以`runCatching`吞同步DAO查询异常；[DAO][Q]:22—23不是suspend，而[容器][D]:24—31未允许主线程访问。

【判断】Room主线程限制使“已登记引用”被误报不存在，N-3的“模型ref→图片/引用显示闭环”并未在生产线程边界成立。同族：[应用入口][A]:14在主线程构建容器，[容器][D]:98—100同步清扫遗留Run且吞异常；启动清扫也不能视为有效。

【建议】IO加载引用快照并注入Compose，区分加载中/未找到/失败；启动清扫放受控IO生命周期。不能以`allowMainThreadQueries`补洞。

### P1-B：六控件至少两件与完成声明直接矛盾

【事实】[渲染器][N]的`renderButton`注释称无回调禁用，实际776—778行是`onClick={}`、`enabled=!disabled`：默认亮着却无动作。`renderSegmented`873行把`evaluateExpression`结果直接转`List`；[表达式][E]:295—298/384—385返回的是`EvalOutcome.Ok/Err`，未取`Ok.value`，合法options也必然失败。

【判断】这不是“待增强”而是已实现声明下的确定性缺陷，且证明现有556测未覆盖组件适配胶水。

### P1-C：表达式/块指令只在部分树位置生效

【事实】[渲染器][N]的`textContent`1260—1266将Expr重新拼成字面量；`renderStyledText`311和`renderBadge`278优先走该函数。因此`<text>{temp+1}</text>`不会消费作用域。块处理仅在121行作用于`tree.roots`；row/col/card在339/350/368行直接递归节点，内部指令没有走同一处理器。[表达式][E]:407—413先计算左右操作数，再处理`&&/||`，不具有短路语义。

【判断】引擎单测不能证明常见输出结构可用；`false && missing.field`会错误降级。应补嵌套容器/初值/短路/控件输出夹具。

### P1-D：图片防护没有覆盖真正的网络边界

【事实】[图片加载][I]:252—255与[渲染器][N]:592—595先验证初始URL，再用默认`HttpURLConnection`读取全部字节；未关闭自动重定向、未逐跳校验、无字节上限，降采样在完整读入后才发生。不是搜索抓取器的2MB路径。

【判断】“图片SSRF已收口”过度；重定向可绕过初始校验，大响应放大内存风险。【建议】共享具备大小上限/逐跳验证/取消桥的抓取层，不复制加载器。本次未做攻击复现。

### P1-E：请求减敏政策存在Run快照旁路

【事实】[Prompt构建器][R]:193—210默认只存计数摘要；[工具循环][L]:74—76/103/231—235却无条件把每条消息前2000字写入Run和各模型步骤输入，含system及其角色/知识/记忆注入，无诊断开关。

【判断】截断不是脱敏，多轮快照重复正文。【建议】统一默认摘要+来源ID策略及诊断期限/容量/删除语义；当前预览快照不等于可恢复checkpoint。

### P1-F（接线前修复）：作用域、身份与数据生命周期未闭合

【事实】[登记器][G]:86每个run重起`turn1websearch0`等名称；[DAO][Q]:36—37按refName全库`LIMIT 1`，无run/会话限定。N-4接bindings时将产生歧义，当前尚未接入，不能说已发生串读。

【事实】[渲染器][N]:208无id时用`tag@start`，但[分段器][F]:133—138传的是各段局部原文：同消息不同段可同键；each重复同节点也同键。[聊天][C]:1507仅按messageId取状态，版本切换可继承旧值。持久化会固化这些错误身份。

【事实】[备份][B]的`buildBackupJson`截至479行不导出citations/bindings/agent_runs/run_steps，而消息内容会导出ref；[删除][S]:118—130也未清理这些新增对象，登记实体没有外键级联。

【建议】把N-5身份前置：会话/消息版本/块/实例路径；绑定查询显式限定run。建立每张新增表的“创建—查询—备份—恢复—删除—保留期”契约。恢复丢引用已可由源码推导，真机往返与删除后数据库检查仍待验证。

## ③ 对既有设计与方向的质疑

1. 【判断】“N-4完成=宪章全清”是错误代理指标。[设计][H]:115其实只谈渲染/求值面，不能代表通用平台完成；甚至本批典型结构仍不工作。协议对账应是兼容性清单，不是产品路线发动机。
2. 【建议】补控件前先做：编辑→明确提交→预览回填输入框→用户发送→模型消费。不自动发送、不执行模型任意回调，本地联动与授权动作分层。身份/初值先于版本级持久化。
3. 【判断】不要把工具生态等同于更多连接器。先让普通会话选择工具、看到真实执行/失败/来源与成本，解绑“必须先建角色群聊”。[目标规格][P]:65已区分Agent和Character，生产入口应兑现。
4. 【建议】保留单模块和手工DI，不因行数强拆Gradle模块；但应按改动面提取生成服务、审计策略、呈现适配器。2198行聊天文件不是根因，“线程/策略/生命周期由UI自由决定”才是。拒绝一次性大重写，也拒绝以重构无功能收益为由无限后置最小接缝。

## ④ 任务体系评估：继续 / 停止 / 新增

【继续】消息/分支语义、默认拒绝求值、取消传播、真实usage、缺失数据不造零；N波先修缺陷与契约。

【停止/延期】新增控件、WebView/3D、完整MCP/Skills/Hooks生态及新表预建；停止无设备验收的APK交付计数，不再维护不可达协作室待办。目的不是砍需求，而是限制未验收库存。

【新增】生产胶水测试、Room真实线程/迁移测试、可控本地HTTP夹具、备份恢复引用一致性、应用重启后的运行/控件状态测试。把“Schema导出成功”与“旧库升级数据正确”分开。

【事实】[总账][T]:176—177已定义六证据字段，但210—213行仍把“真机待目检”与“已完成并验证/全清”混写；W0-05/08还保留过时“产生侧/取消未修”备注。【建议】任务行只存当前六字段与证据链接，历史移归档；恢复文档保留当前状态、最新包、三项下一动作即可。API账户诊断不应淹没产品恢复摘要。

## ⑤ 优先级建议

【建议】下一大波次是“可信执行与交付闭环”，不是“N-4剩余组件清零”。价值排序：

1. **现有关键链路修复+风险驱动设备验收**：先A—F，再验迁移/停止/重启/版本/导入恢复；可靠性是所有新增价值的乘数。
2. **最小控件提交回路**：选输入+checkbox+提交，验初始值/重组/版本隔离/恢复；能真实完成问卷或创作参数收集，比四种新外观有价值。
3. **通用会话Agent入口**：工具选择、明确状态、来源追踪、失败恢复；复用现有Runtime而非再建一套。
4. **轻量成果工作区**：先把一份报告/创作稿从聊天独立保存、版本化、再次引用和导出；先测用户流程，不先建“18张表”。
5. **UX与多模态**：UX随前四项验收（键盘、暗色、大字体、无障碍、长文滚动）；附件理解先于音视频/设备自动化的大扩展。

固定候选包，先离线fixture画廊、后低成本真实模型；用户在场先验高风险10—15条，记录build/hash、输入、预期、实际、截图。JVM/真实Room/设备门槛分列；高风险波次未过设备门不继续累加。

## ⑥ 主代理团队可能遗漏的问题

【判断】共同模式是**将错误容错成不存在、将接口当接线、将测数当验收**：Room异常被吃掉、Ok未解包、Expr被重新串化，都在胶水层。应按用户动作跨层追踪，不按目录审完即认闭环。

【建议】另补三项跨域契约：①模型可控渲染的深度/节点数/each展开量/解析时间预算（目前组合期解析与展开直接执行，极端负载未测）；②普通会话仍默认“沉浸式角色扮演引擎”system（[Prompt构建器][R]:229—230），与通用定位的冲突应有显式场景默认值；③工具循环上限TIMEOUT被[聊天][C]:1091—1094当普通GenerateResult写入，用户能否区分“完成”与“耗尽预算”应先验，不能只在DB状态诚实。

## ⑦ 待验证事项

【待验证】主线程引用/启动清扫需真实Room用例；状态碰撞需UI夹具；v13→v14及备份恢复需空库/历史库往返；四协议真工具调用（尤其Gemini签名/同名调用）、长文性能、停止后网络取消均未由556测证明。旧审计不作为现存缺陷证据。

---

### 证据索引（行号固定于审视基线；实现修复后以函数/代码特征定位）

[P]: </root/Qwen4/docs/specs/phase2-architecture-v0.2/03_PRODUCT_SPECIFICATION.md#L9-L29>
[C]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/chat/ChatScreen.kt#L1047-L1133>
[D]: </root/Qwen4/app/src/main/java/ai/roleplay/di/AppContainer.kt#L24-L100>
[R]: </root/Qwen4/app/src/main/java/ai/roleplay/domain/prompt/RoleplayPromptBuilder.kt#L42-L131>
[N]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/NativeComponents.kt#L110-L208>
[G]: </root/Qwen4/app/src/main/java/ai/roleplay/domain/agent/CitationRegistry.kt#L84-L109>
[Q]: </root/Qwen4/app/src/main/java/ai/roleplay/data/db/dao/RegistryDao.kt#L19-L40>
[A]: </root/Qwen4/app/src/main/java/ai/roleplay/RoleplayApp.kt#L11-L15>
[E]: </root/Qwen4/app/src/main/java/ai/roleplay/domain/rendering/Expression.kt#L295-L413>
[I]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/RichMarkdown.kt#L244-L264>
[L]: </root/Qwen4/app/src/main/java/ai/roleplay/domain/agent/AgentLoopOrchestrator.kt#L65-L113>
[F]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/components/rendering/FoldableMarkdown.kt#L129-L138>
[B]: </root/Qwen4/app/src/main/java/ai/roleplay/ui/data/DataManageScreen.kt#L232-L479>
[S]: </root/Qwen4/app/src/main/java/ai/roleplay/data/db/RoomMessageStore.kt#L118-L130>
[H]: </root/Qwen4/docs/specs/05-n4-expression-interaction-design.md#L106-L124>
[T]: </root/Qwen4/docs/MASTER_TASKS.md#L174-L224>
