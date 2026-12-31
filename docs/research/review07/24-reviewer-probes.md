# 研究附录：从「拟更正」到工具、群聊和中断的 34 个对照

[R07-3 结论与证据边界](23-reviewer.md) · 复现实装现象，并非应固定为产品标准的断言。只在新建临时归档跑，不向工作树加测试。冻结 `6d73ab5` 的 `app` 与 `6228b71` 一致，且含依赖的 [18 的生成器](18-attempt-probes.md)。需 Python 3、SDK 与已缓存的 Gradle 依赖，不用网络、账号、用户设备、备份或真实配置。

## 运行

在仓库根执行。下面 Python 与 Kotlin 分别存至 `$d/make.py` 和 `$d/cases.txt`，不是 `base` 内。SDK 按机器改，核对测试结果 XML。本批 `2027-01-01 +0800` 06:21:51 基线离线调试构建及 89 套 963 测绿；06:25:04 11 项绿；06:27:52 30 项（其中尾随错误帧只观察），06:29:21 扩到 **34 项全绿**（含错误帧断言和双角色归属对照）。中间一次缺 `ToolResult` 导入，另一次 `seeRoles` 用「晚八点」标记前人发言，和原通知正文撞词，改用独立标记。只报最终集合，不相加。

```sh
set -eo pipefail
d=$(mktemp -d) && mkdir "$d/base"
git archive 6d73ab5 | tar -x -C "$d/base"
# 存下方两段到临时目录，或从本附录按围栏提取
cd "$d/base"
printf 'sdk.dir=/root/android-sdk\n' >local.properties
bash gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
python3 ../make.py
bash gradlew --offline --no-build-cache :app:testDebugUnitTest --tests 'ai.roleplay.ui.chat.R07ReviewTest'
```

## 复用和替换范围

- `exec` 的唯一输入为**该冻结版本的 18** 的 Python 段前半；先核对版本和段落，不对不明文本执行。保留其 `Rig` 对聊天入口、路由、取消、重试、组装、四协议与落地的源码摘编，**补回** `ChatScreen:1332–1343` 的真实工具分支；生产版 `AgentRunUseCase`、`AgentLoopOrchestrator`、`ContractToolRegistry`、`SearchToolRegistry`、`ServiceSearchProvider`、`BuiltinSearchProvider`、`BingEngine`、`CitationRegistry` 和版本收据。测试里 `add` 默认 0 次额外重试，特别指定除外。`runBlocking` 非 Android 主线程，不测 Compose、调度频率或帧率。Android 日志、刷新、Room 事务、真实 DAO 及生命周期替换范围同 18；单纯 `throws` 代表提交前故障，不测事务回滚。时间戳为日志/执行时值，不用来区分角色。
- HTTP 体在应用拦截器内采集，直接返回合成文本，**无 `proceed`**。搜索服务用函数，内置搜索在生成 URL 后立即用内存函数代替下载，网页阅读不做真实 IO；未装图搜提供方，不测其运行。`DOC-ALPHA` 和 `SEARCH-ONLY` 是合成标记；SSE 给定参数，不代表模型自动选择或真实服务协议合规。控制组只验证本次观测量，不据此推断泄漏频率或真实外发。
- `FakeAgentRunDao`、`FakeRegistryDao` 和 `InMemoryMessageStore` 是项目已有内存替身。`cleanupInterleaving` 仅强制清掉与运行相关的四表，**没有**删除会话、取消 VM 或触发设备交互。`staleMark` 主动调用清扫测试原语，不是杀进程实测。`groupRetryWithTool`、`groupFirstMatching`、`capThenContinue` 和显式可见范围依赖手工构造的关联字段，当前编辑器不能直接创建这种绑定；`parallelHint` 是手工策略值；`serviceChangedDuringCall`、`routeChangedBetweenSteps` 在指定边界换模拟对象，非 UI 时序。`whoSaidThis` 比较的是同一协议下两个模型请求体序列的 JSON 字符串，不比较响应或推断模型理解。

## 生成器

```python
from pathlib import Path
p=Path('docs/research/review07/18-attempt-probes.md')
s=p.read_text().split('```python\n',1)[1].split('\n```')[0]
s=s.split("code=code.replace('@@tests@@'")[0]
exec(s)
def sub(a,b):
    global code
    assert code.count(a)==1,a
    code=code.replace(a,b)
sub('import ai.roleplay.domain.agent.*','''import ai.roleplay.domain.agent.*
import ai.roleplay.domain.tools.*
import ai.roleplay.domain.runtime.ToolResult
import ai.roleplay.domain.orchestrator.Orchestrator''')
sub('周五读书夜几点开始？','复核读书夜通知，先拟更正，不要发出去')
sub('check(declared.isEmpty()); val loop:AgentLoopOrchestrator?=null',chat((1332,1343)))
sub('else ch.takeIf{it.id==a!![0]}','else cast.firstOrNull{it.id==a!![0]}')
sub('"all"->listOf(agent)','"all"->crew ?: listOf(agent)')
sub('fun <T> runInTransaction(c:Callable<T>)=c.call()', '''var failCommit=false
    fun <T> runInTransaction(c:Callable<T>):T {check(!failCommit){"fixture"};return c.call()}''')
sub('    fun add(id:String',r'''    var cast=listOf(ch,ch.copy(id="s",name="青",modelConfigId="Z"))
    var crew:List<AgentEntity>?=null
    val agentRunDao=FakeAgentRunDao()
    val registry=FakeRegistryDao(messageStore,agentRunDao)
    val citationRegistry=CitationRegistry(registry)
    val hits=CopyOnWriteArrayList<String>()
    var selected:()->ToolServiceEntity?={null}
    var api:suspend(ToolServiceEntity,String)->SearchOutcome={_,_->SearchOutcome.Failure("模拟未成")}
    var page:suspend(String)->String={"""<h2><a href="https://doc.invalid/">公开演示</a></h2>"""}
    val searchToolRegistry=SearchToolRegistry(listOf(
        ServiceSearchProvider({selected()},{null},{svc,_,q->hits.add(svc.id+":"+q);api(svc,q)}),
        BuiltinSearchProvider(httpGet={url->hits.add(url);page(url)})
    ),webFetcher={hits.add("fetch");WebFetchOutcome.Failure("未取")})
    fun steps()=agentRunDao.allSteps().filter{it.kind=="tool_call"}
    fun state()=Triple(_runningAgents.value,_speakingAgent.value,_toolStatus.value)
    fun add(id:String''')
sub('@@tests@@',Path('../cases.txt').read_text())
sub('class R07RouteTest','class R07ReviewTest')
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07ReviewTest.kt')
assert not Path('.git').exists() and (not t.exists() or 'class R07ReviewTest' in t.read_text())
t.write_text(code)
```

## 试例

```kotlin
    private val bound=start.copy(settingsJson=BIND)
    private val group=start.copy(mode=ConversationMode.GROUP,characterIdsJson="""["r","s"]""")
    private val web="""["web_search"]"""
    private val svc=ToolServiceEntity("api-1","search","甲站")
    private fun call(i:Int=0,name:String="web_search",q:String="DOC-ALPHA"):String {
        val args=JSONObject().put("query",q);val a=JSONObject.quote(args.toString())
        fun line(j:String)="data: $j\n\n"
        return when(i){
            0->line("""{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"cc","type":"function","function":{"name":"$name","arguments":$a}}]}}]}""")
            1->line("""{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"cc","name":"$name","input":{}}}""")+line("""{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":$a}}""")
            2->line("""{"candidates":[{"content":{"parts":[{"functionCall":{"name":"$name","args":$args}}]}}]}""")
            else->line("""{"type":"response.completed","response":{"output":[{"type":"function_call","call_id":"cc","name":"$name","arguments":$a}]}}""")
        }
    }
    private fun Rig.prepare(i:Int=0,tool:String=call(i),last:String=listOf(O,A,G,C)[i]){
        add("X");add("Y",modes[i]);agent=agent.copy(toolIdsJson=web)
        respond={_,_->200 to if(shots.size==1)tool else last}
    }
    @Test fun noServiceConfigured(){modes.indices.forEach{i->scenario(bound){
        prepare(i);send();settle()
        check(shots.size==2 && shots.first().has(Q) && shots.first().has("DOC-ALPHA") && shots.first().has("web_search")){"$i ${hosts()} ${error.value}"}
        check(hits.single().startsWith("https://www.bing.com/search?q=DOC-ALPHA&"))
        check(shots.last().has("公开演示") && rows().last().speakerId=="a" && rows().last().content=="晚八点")
        check(steps().single().status=="success" && registry.citations.size==1)
        check(agentRunDao.allRuns().single().status=="success" && error.value==null)
    }}}
    @Test fun noAgentOrNoTool(){listOf(start,bound).forEach{conv->scenario(conv){
        add("X");add("Y");send();settle()
        check(hosts()==if(conv==start)"X" else "Y")
        check(!shots.single().has("web_search") && hits.isEmpty() && agentRunDao.runs.isEmpty())
    }}}
    @Test fun failedApi(){scenario(bound){
        prepare();selected={svc};send();settle()
        check(hits.size==2 && hits.first()=="api-1:DOC-ALPHA" && hits.last().contains("bing.com/search?q=DOC-ALPHA"))
        check(steps().single().outputJson!!.contains("内置搜索") && !shots.last().has("模拟未成"))
        check(error.value==null && agentRunDao.allRuns().single().status=="success")
    }}
    @Test fun emptyDoesNotFallBack()=scenario(bound){
        prepare();selected={svc};api={_,_->SearchOutcome.Success(emptyList(),1)};send();settle()
        check(hits.size==1 && shots.last().has("未找到相关结果") && steps().single().status=="success" && registry.citations.isEmpty())
    }
    @Test fun serviceChangedDuringCall()=scenario(bound){
        prepare();var current=svc;selected={current}
        api={_,_->current=svc.copy(id="api-2",name="乙站");SearchOutcome.Success(listOf(SearchResult("甲结果","https://doc.invalid","甲摘要")),1)}
        send();settle();check(hits.single()=="api-1:DOC-ALPHA" && shots.last().has("甲结果") && shots.last().has("via 乙站"))
    }
    @Test fun noHitsCanStillFinish()=scenario(bound){
        prepare(last=O.replace("晚八点","已核对并发出"));selected={svc};page={""};send();settle()
        check(hits.size==2 && steps().single().status=="failed" && shots.last().has("搜索失败"))
        check(agentRunDao.allRuns().single().status=="success" && rows().last().content=="已核对并发出")
        check(JSONObject(version().metadataJson).getString("agentStatus")=="success" && error.value==null && stats.single().errorCategory==null)
    }
    @Test fun undeclaredIsRejected(){listOf("send_notice","web_fetch").forEach{n->scenario(bound){
        prepare(tool=call(name=n));send();settle()
        check(hits.isEmpty() && steps().single().status=="failed" && shots.last().has("未在 Agent 契约中声明"))
        check(agentRunDao.allRuns().single().status=="success" && error.value==null)
    }}}
    @Test fun stopDuringTool()=scenario(bound){
        prepare();val entered=CompletableDeferred<Unit>();page={entered.complete(Unit);awaitCancellation()}
        send();entered.await();check(state()==Triple(true,"排期","工具调用 ×1：web_search"))
        stopGeneration();settle();check(agentRunDao.allRuns().single().status=="cancelled" && steps().single().status=="cancelled")
        check(shots.size==1 && hits.size==1 && rows().size==1 && stats.isEmpty() && error.value==null && state()==Triple(false,null,null))
    }
    @Test fun storageNotRun()=scenario(bound){
        prepare();failCommit=true;send();settle()
        check(rows().size==1 && agentRunDao.allRuns().single().status=="success" && !canRetryGeneration && error.value!!.contains("未保存"))
        check(registry.citations.size==1 && stats.isEmpty())
    }
    @Test fun blankAfterTool()=scenario(bound){
        prepare(last="data: [DONE]\n\n");send();settle()
        check(rows().size==1 && shots.size==2 && agentRunDao.allRuns().single().status=="success" && stats.isEmpty() && error.value==null)
    }
    @Test fun invalidDeclaration()=scenario(bound){
        prepare();agent=agent.copy(toolIdsJson="[not-json");respond={_,_->200 to OK};send();settle()
        check(shots.size==1 && !shots.single().has("web_search") && hits.isEmpty() && agentRunDao.runs.isEmpty())
    }
    @Test fun groupSelection()=scenario(group.copy(settingsJson=BIND)){
        add("Y");add("Z");agent=agent.copy(name="校核员",role="judge",prompt="不得越级",toolIdsJson=web)
        send();settle();check(hosts()=="YZ" && rows().map{it.speakerId}==listOf(null,"r","s"))
        check(shots.none{it.has("web_search")||it.has("不得越级")} && shots.last().has("晚八点"))
    }
    @Test fun groupSkip(){listOf(0,1).forEach{enabled->scenario(group){
        if(enabled==1)add("Y");send();settle()
        check(shots.size==enabled && rows().size==enabled+1 && stats.size==enabled && error.value==null)
    }}}
    @Test fun groupRetry()=scenario(group){
        add("Y");add("Z");respond={s,_->if(s.host=="z.invalid")400 to "bad" else 200 to OK}
        send();settle();check(hosts()=="YZ" && rows().size==2 && error.value!=null && canRetryGeneration)
        respond={_,_->200 to OK};retryLastGeneration();settle()
        check(hosts()=="YZYZ" && shots[2].has("晚八点") && rows().map{it.speakerId}==listOf(null,"r","r","s"))
    }
    @Test fun groupRetryWithTool()=scenario(group){
        prepare();add("Z");agent=agent.copy(characterId="r")
        respond={s,_->when {shots.size==1||shots.size==4->200 to call();shots.size==3->400 to "bad";s.host=="z.invalid"->200 to OK;else->200 to O}}
        send();settle();check(hosts()=="YYZ" && hits.size==1 && error.value!=null && canRetryGeneration)
        retryLastGeneration();settle();check(hosts()=="YYZYYZ" && hits.size==2 && hits.distinct().size==1)
        check(agentRunDao.allRuns().map{it.status}==listOf("success","success") && rows().size==4)
    }
    @Test fun groupDirector()=scenario(group.copy(orchestratorPolicy="director")){
        add("X");add("Y");add("Z");cast=listOf(ch,ch.copy(id="s",name="白羽",modelConfigId="Z"))
        respond={s,_->200 to if(s.has("你是导演"))OK.replace("晚八点","白羽") else OK}
        send();settle();check(hosts()=="XY" && rows().last().speakerId=="r")
    }
    @Test fun noDirectorResult()=scenario(group.copy(orchestratorPolicy="director")){
        add("X");add("Y");add("Z");respond={_,_->400 to "bad"};send();settle()
        check(hosts()=="X" && rows().size==1 && stats.isEmpty() && error.value==null)
    }
    @Test fun directorOldestPrefix()=scenario(group.copy(orchestratorPolicy="director")){
        add("X");add("Y");add("Z");insertDelete.appendMessage("c","前情"+"序".repeat(600),SpeakerType.USER,branchId="b")
        send();settle();check(shots.first().has("前情") && !shots.first().has(Q) && hosts()=="X")
    }
    @Test fun whoSaidThis(){modes.forEach{proto->val bodies=mutableListOf<String>()
        listOf("r","s").forEach{who->scenario(group){
            add("Y",proto);add("Z",proto);insertDelete.appendMessage("c","他说是八点半",SpeakerType.CHARACTER,speakerId=who,branchId="b")
            check(contextBuilder.buildRequestMessages("c").single().speakerId==who)
            send();settle();check(hosts()=="YZ" && shots.all{it.has("他说是八点半")});bodies.add(shots.map{it.json.toString()}.toString())
        }};check(bodies.distinct().size==1){proto}
    }}
    @Test fun seeRoles(){listOf("{}","""{"seeAll":false}""","""{"seeAll":false,"seeRoles":["character"]}""","""{"seeAll":false,"seeRoles":["user"]}""").forEachIndexed{i,j->scenario(group){
        add("Y");add("Z");agent=agent.copy(characterId="s",modelConfigId="Z",visibilityJson=j)
        respond={_,_->200 to OK.replace("晚八点","前一人发言")}
        send();settle();check(hosts()=="YZ" && shots.last().has("前一人发言")== (i<2) && shots.last().has(Q)==(i!=2)){"$i ${hosts()}"}
    }}}
    @Test fun boundDoesNotReadVisibility()=scenario(bound){
        add("Y");agent=agent.copy(characterId="r",visibilityJson="""{"seeAll":false,"seeRoles":[]}""")
        insertDelete.appendMessage("c","别人的话",SpeakerType.CHARACTER,speakerId="s",branchId="b");send();settle()
        check(shots.single().has("别人的话") && shots.single().has(Q))
    }
    @Test fun roleLabel(){val bodies=mutableListOf<String>();listOf("judge","director").forEach{label->scenario(bound){
        add("Y");agent=agent.copy(role=label,name=label,behaviorRulesJson="""["$label"]""");send();settle()
        bodies.add(shots.single().json.toString())
    }};check(bodies.distinct().size==1)}
    @Test fun samePairAlwaysStarts()=scenario(group.copy(orchestratorPolicy="round_robin",mode=ConversationMode.ARENA,characterIdsJson="""["r","s","t"]""")){
        add("Y");add("Z");add("W");cast=listOf(ch.copy(name="A"),ch.copy(id="s",name="B",modelConfigId="Z"),ch.copy(id="t",name="C",modelConfigId="W"))
        repeat(3){send();settle()};check(hosts()=="ZWZWZW"){hosts()}
    }
    @Test fun staleMark(){
        var tick=1L;val db=FakeAgentRunDao();val use=AgentRunUseCase(db,clock={tick++})
        val a=use.startRun("c","a");use.transition(a.id,RunStatus.RUNNING);val step=use.beginStep(a.id,"tool_call","{}")
        db.failStaleRuns(now=tick++,before=tick);val old=use.findInterruptedRuns("c").single()
        check(old.id==a.id && old.finishedAt==null && use.resumePoint(a.id)==step && step.status=="running")
        val b=use.startRun("c","a");use.transition(b.id,RunStatus.FAILED,"非进程中断")
        check(use.findInterruptedRuns("c").map{it.id}==listOf(b.id,a.id))
        repeat(200){use.startRun("c","a")};check(use.findInterruptedRuns("c").isEmpty())
    }
    @Test fun searchResultInOrder()=scenario(bound){
        prepare(tool=call(q="SEARCH-ONLY"));stage();send();settle()
        check(shots.first().has("SEARCH-ONLY") && hits.single().contains("q=SEARCH-ONLY"))
        check(agentRunDao.allSteps().filter{it.kind=="model_call"}.none{it.inputJson.contains("SEARCH-ONLY")})
        check(steps().single().inputJson.contains("SEARCH-ONLY") && rows().none{it.content?.contains("SEARCH-ONLY")==true})
    }
    @Test fun stopAfterTool()=scenario(bound){
        prepare();val entered=CompletableDeferred<Call>();val hold=CountDownLatch(1)
        respond={_,c->if(shots.size==1)200 to call() else {entered.complete(c);check(hold.await(5,TimeUnit.SECONDS));400 to "fixture"}}
        send();val second=entered.await();stopGeneration();hold.countDown();settle()
        check(second.isCanceled() && shots.size==2 && hits.size==1 && registry.citations.size==1 && rows().size==1)
        check(agentRunDao.allRuns().single().status=="cancelled" && steps().single().status=="success" && stats.isEmpty())
    }
    @Test fun errorAfterCall(){modes.indices.forEach{i->scenario(bound){
        prepare(i,call(i)+E);send();settle()
        val status=agentRunDao.allRuns().single().status
        if(i==3)check(hosts()=="Y" && hits.isEmpty() && status=="failed")
        else check(hosts()=="YY" && hits.size==1 && status=="success")
    }}}
    @Test fun extraKey(){modes.forEachIndexed{i,m->scenario(bound){
        add("Y",m,params="""{"extra":{"tools":[{"name":"demo"}]}}""");send();settle()
        check(shots.single().has("demo") && shots.single().json.has("tools")== (i!=2))
        check(hits.isEmpty() && agentRunDao.runs.isEmpty())
    }}}
    @Test fun groupFirstMatching(){scenario(group){
        add("Y");add("Z");crew=listOf(agent.copy(characterId="r",prompt="先入"),agent.copy(characterId="r",id="a2",prompt="后入",toolIdsJson=web))
        send();settle();check(shots.first().has("先入") && !shots.first().has("后入") && !shots.first().has("web_search"))
    }}
    @Test fun capThenContinue()=scenario(group){
        prepare();add("Z");agent=agent.copy(characterId="r")
        respond={s,_->200 to if(s.host=="z.invalid") OK else call()};send();settle()
        check(hosts()=="Y".repeat(9)+"Z" && rows().size==3 && rows()[1].isAgentDraft() && hits.size==8)
        check(!canRetryGeneration && error.value!!.contains("耗尽") && agentRunDao.allRuns().single().status=="timeout")
    }
    @Test fun cleanupInterleaving()=scenario(bound){
        prepare();page={
            agentRunDao.deleteStepsOfConversation("c");agentRunDao.deleteRunsOfConversation("c")
            registry.deleteCitationsOfConversation("c");registry.deleteBindingsOfConversation("c")
            """<h2><a href="https://doc.invalid/">晚到</a></h2>"""
        };send();settle()
        check(hosts()=="YY" && shots.last().has("晚到") && agentRunDao.runs.isEmpty())
        check(agentRunDao.allSteps().single().kind=="model_call" && rows().size==1 && error.value!=null)
        check(registry.citations.size==1 && registry.bindings.size==1)
    }
    @Test fun parallelHint()=scenario(group.copy(orchestratorPolicy="parallel")){
        add("Y");add("Z");respond={_,_->200 to OK.replace("晚八点","白先讲")};send();settle()
        check(hosts()=="YZ" && shots.last().has("白先讲"))
    }
    @Test fun routeChangedBetweenSteps()=scenario(bound){
        prepare();var current=svc;selected={current};api={_,_->SearchOutcome.Success(emptyList(),1)}
        respond={_,_->200 to when(shots.size){1->call();2->{current=svc.copy(id="api-2",name="乙站");call()};else->O}}
        send();settle();check(hits==listOf("api-1:DOC-ALPHA","api-2:DOC-ALPHA") && steps().size==2)
    }
    @Test fun cancellingToolModel(){modes.forEach{m->scenario(bound){
        add("Y",m,retries=1);agent=agent.copy(toolIdsJson=web)
        val entered=CompletableDeferred<Call>();val hold=CountDownLatch(1)
        respond={_,c->entered.complete(c);check(hold.await(5,TimeUnit.SECONDS));400 to "bad"}
        send();val first=entered.await();stopGeneration();hold.countDown();settle()
        check(first.isCanceled() && hosts()=="Y" && hits.isEmpty() && agentRunDao.allRuns().single().status=="cancelled")
    }}}
```
