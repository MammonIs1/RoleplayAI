# 研究附录：同一份通知的 20 个路由与中断反例

[范围、结论和设计约束](17-attempts.md)。这些断言用于复现**现有差距**，不是期望产品长期保持的行为，不进项目测试总数。不要用生产数据、真机、真实服务、备份或真实密钥。生成器依赖冻结代码行号。只在**新的临时目录**复现。先在仓库根执行以下前两行，在临时目录下按说明保存两个文本，再进入其 `b` 子目录。示例 SDK 路径按机器调整，Gradle 依赖需已离线可用。

```sh
d=$(mktemp -d) && mkdir "$d/b"
git archive 8f5ce43 | tar -x -C "$d/b"
# 下方 Python 块存为 $d/make.py，Kotlin 块存为 $d/cases.txt
cd "$d/b"
printf 'sdk.dir=/root/android-sdk\n' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
python3 ../make.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests 'ai.roleplay.ui.chat.R07RouteTest'
```

- `sliceof` 摘取冻结源码，聊天发送、标题、准备/流式和入库、普通停止、换模型、重试/重生/继续、群聊、独立智能体及统计的语句**不是根据预期重写的算法**。直接用项目的 `ChatTurnGate`、`TurnSearch`、`GenerationContext`、`InMemoryMessageStore`、`ContextBuilder`、`RoleplayPromptBuilder`、`ParamResolver`、`ProviderRouter.resolve/resolveChain`、四适配器、`AgentReply`、`extractionRequest` 等。`newProvider` 的协议分派也从生产函数摘取，仅替换 HTTP client。使用保留的 `.invalid` 测试名；所有请求在应用拦截器中直接返回，不调用 `proceed`，不读取凭据。响应内容、错误、代理 DAO 返回项与时间交错由试件控制。
- **替换点**：不是启动 Android VM。`runBlocking` 覆盖主线程调度角色，保留原代码的 IO 切换；不是 Android 主线程约束。无 Compose、真实 Room、事务回滚、生命周期、刷新与 UI 日志；内存消息库外另包一层可控 `setModelConfig`。`withTransaction`、`runInTransaction` 只执行块。其余 DAO 用内存代理；`Log` 空实现，带全限定名的 Android 日志仍在原 `runCatching`。智能体一律无工具并断言声明为空；提取摘到拿回字符串为止，只开关系更新模拟触发，**不执行**后续解析与写库。没有证明设备调度频率、真实协议的所有事件、线上发送、收件、计费或视觉体验。
- `stopBeforeDelta` 等首个应用拦截器进入后才停止，先取消再释放，校验 `isCanceled()`、调用数、内容、应用返回状态；其假 400 响应由客户端处理，和 `retryable` 无取消直接回 400 是不同对照。`switchInFlight` 延迟的是**写入前**，并非在模拟 DB 锁。`lateTitle` 用已经发起的标题任务与手改交错。`explicitErrorAfterDelta` 的末行刻意统一成同一种 JSON 形状，不声称每家线上都这样报错。

## 1　生成器

```python
from pathlib import Path
p = Path('app/src/main/java/ai/roleplay')
def sliceof(file,a,b):
    return '\n'.join((p/file).read_text().splitlines()[a-1:b])+'\n'
def chat(*ranges): return ''.join(sliceof('ui/chat/ChatScreen.kt',a,b) for a,b in ranges)
code = r'''package ai.roleplay.ui.chat
import ai.roleplay.core.model.*
import ai.roleplay.core.token.TokenEstimator
import ai.roleplay.data.db.dao.*
import ai.roleplay.data.db.entity.*
import ai.roleplay.data.provider.*
import ai.roleplay.data.security.SecretCipher
import ai.roleplay.domain.agent.*
import ai.roleplay.domain.context.ContextBuilder
import ai.roleplay.domain.generation.GenerationContext
import ai.roleplay.domain.memory.MemoryEngine
import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractionRequest
import ai.roleplay.domain.prompt.RoleplayPromptBuilder
import ai.roleplay.domain.provider.*
import ai.roleplay.domain.repo.*
import ai.roleplay.domain.runtime.RunStatus
import ai.roleplay.domain.settings.ParamResolver
import ai.roleplay.domain.usecase.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.*
import org.junit.Test
import java.util.UUID
import java.util.concurrent.*
import java.lang.reflect.Proxy
import kotlinx.coroutines.CancellationException

private object Log { fun i(tag:String,text:String)=Unit;fun w(tag:String,text:String)=Unit }
private const val Q="周五读书夜几点开始？"
private const val DOC="本周五读书夜改为晚八点入场，旧通知作废。DOC-ALPHA"
private const val OK="""{"choices":[{"message":{"content":"晚八点"}}],"content":[{"type":"text","text":"晚八点"}],"candidates":[{"content":{"parts":[{"text":"晚八点"}]}}],"output":[{"type":"message","content":[{"type":"output_text","text":"晚八点"}]}]}"""
private const val O="data: {\"choices\":[{\"delta\":{\"content\":\"晚八点\"}}]}\n\ndata: [DONE]\n\n"
private const val A="data: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"晚八点\"}}\n\n"
private const val E="data: {\"type\":\"error\",\"error\":{\"message\":\"interrupted\"}}\n\n"
private const val C="data: {\"type\":\"response.output_text.delta\",\"delta\":\"晚八点\"}\n\n"
private const val G="data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"晚八点\"}]}}]}\n\n"
private const val BIND="""{"agentId":"a"}"""
private val modes=listOf("openai_compat","anthropic","gemini","codex")
private val start=ConversationRow("c","排期",ConversationMode.CHAT,"b",modelConfigId="X")
private data class Shot(val host:String, val path:String, val json:JSONObject, val trace:String?) {
    fun has(s:String)=s in json.toString()
}
private class Rig(val viewModelScope:CoroutineScope, conv:ConversationRow=start) {
    val conversationId="c"
    val container get()=this
    val settings get()=this
    val appSettings get()=this
    val postTurnUpdater get()=this
    val providerRouter get()=this
    val database get()=this
    val chatHistory get()=this
    fun <T> runInTransaction(c:Callable<T>)=c.call()
    fun refresh()=Unit
    fun refreshCitations()=Unit
    val diagKeepFullPrompts=false
    val memoryAutoExtract=false
    var autoUpdateRelationship=false
    val autoUpdateWorldState=false
    var extractModelConfigId:String?=null
    private val memory=InMemoryMessageStore().apply {
        createConversation(conv);createBranch(BranchRow("b","c","主",null,null,true))
    }
    var beforeSet:()->Unit={}
    val messageStore=object:MessageStore by memory {
        override fun setModelConfig(conversationId:String,modelConfigId:String?){
            beforeSet();memory.setModelConfig(conversationId,modelConfigId)
        }
    }
    val contextBuilder=ContextBuilder(messageStore)
    val insertDelete=InsertDeleteUseCase(messageStore)
    fun regenerateUseCase(provider:ModelProvider)=RegenerateUseCase(messageStore,contextBuilder,provider)
    val providers=linkedMapOf<String,ProviderEntity>()
    val configs=linkedMapOf<String,ModelConfigEntity>()
    val stats=mutableListOf<GenerationStatsEntity>()
    var rejectStats=false
    val shots=CopyOnWriteArrayList<Shot>()
    var respond:(Shot,Call)->Pair<Int,String> = { s,_-> 200 to if(s.json.optBoolean("stream")) O else OK }
    var agent=AgentEntity("a","排期",null,"custom","只回答时间。","Y",genParamsJson="""{"temperature":0.8}""")
    val ch=CharacterEntity("r","白",null,null,"Y",null,null,genParamsJson="""{"temperature":0.4,"top_p":0.8}""")
    fun add(id:String,proto:String=modes[0],fallback:String?=null,enabled:Boolean=true,retries:Int=0,
        model:String="same-wire",params:String="""{"temperature":0.2}""",caps:String="{}",extras:String="{}") {
        providers[id]=ProviderEntity(id,"服务$id","https://${id.lowercase()}.invalid",proto,null,null,maxRetries=retries,
            enabled=enabled,headersJson="""{"X-Fixture":"p"}""",extraParamsJson=extras)
        configs[id]=ModelConfigEntity(id,"排期",id,model,params,caps,fallback)
    }
    inline fun <reified T> dao():T=Proxy.newProxyInstance(T::class.java.classLoader,arrayOf(T::class.java)){ _,m,a ->
        when(m.name){
            "getModelConfig"->configs[a!![0]]
            "getProvider"->providers[a!![0]]
            "allModelConfigs"->configs.values.toList()
            "allEnabled"->listOf(KnowledgeFileEntity("d","通知.md",DOC))
            "insertBuild"->null
            "get"->if(m.declaringClass==AgentDao::class.java) agent.takeIf{it.id==a!![0]} else ch.takeIf{it.id==a!![0]}
            "all"->listOf(agent)
            "insert"->{ check(!rejectStats){"stats-only"};stats.add(a!![0] as GenerationStatsEntity);null }
            "forConversation"->if(m.declaringClass==StatsDao::class.java) stats.reversed() else emptyList<Any>()
            "allPresets","fieldsOf","of","scenesOf"->emptyList<Any>()
            else->error(m.name)
        }
    } as T
    val statsDao=dao<StatsDao>();val providerDao=dao<ProviderDao>();val agentDao=dao<AgentDao>()
    val characterDao=dao<CharacterDao>();val memoryDao=dao<MemoryDao>();val worldDao=dao<WorldDao>()
    val roleplayPromptBuilder=RoleplayPromptBuilder(characterDao,worldDao,memoryDao,dao(),dao(),dao())
    val router=ProviderRouter(providerDao,dao<SecretCipher>())
    fun resolve(id:String)=router.resolve(id)
    fun resolveChain(id:String,maxHops:Int=4)=router.resolveChain(id,maxHops)
    fun newProvider(r:ProviderRouter.Resolved):ModelProvider {
        val client=OkHttpClient.Builder().addInterceptor{ chain->
            val q=chain.request();val b=Buffer();q.body!!.writeTo(b)
            val s=Shot(q.url.host,q.url.encodedPath,JSONObject(b.readUtf8()),q.header("X-Fixture"));shots.add(s)
            val (code,body)=respond(s,chain.call())
            Response.Builder().request(q).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body.toResponseBody()).build()
        }.build()
@@provider@@
    }
@@extract@@
        return Result(true)
    }
    var canRetryGeneration=true
    val turns=ChatTurnGate()
    private val _regeneratingId=MutableStateFlow<String?>(null)
    private val _characterNames=MutableStateFlow<Map<String,String>>(emptyMap())
    private val _runningAgents=MutableStateFlow(false)
    private val _speakingAgent=MutableStateFlow<String?>(null)
    private val _toolStatus=MutableStateFlow<String?>(null)
    private val searchSlot=SearchSlot()
    suspend fun <T> withTransaction(block:suspend ()->T)=block()
    fun stage()=searchSlot.stage("SEARCH-ONLY")
    fun rows()=messageStore.branchMessagesWithContent("b")
    fun version()=messageStore.getVersion(rows().last().versionId)!!
    fun total():String? {loadStatsLine();return contextStatsLine.value}
    fun hosts()=shots.map{it.host.first().uppercaseChar()}.joinToString("")
    fun send()=sendUserMessage(Q){}
@@chat@@
            check(declared.isEmpty()); val loop:AgentLoopOrchestrator?=null
@@reply@@
}
class R07RouteTest {
    private fun scenario(c:ConversationRow=start, f:suspend Rig.()->Unit)=runBlocking {
        withTimeout(20000){coroutineScope { Rig(this,c).f() }}
    }
    private suspend fun Rig.settle() {
        while(true) {
            val jobs=viewModelScope.coroutineContext.job.children.toList()
            if(jobs.isEmpty()) return
            jobs.joinAll()
        }
    }
@@tests@@
}
'''
code=code.replace('@@provider@@',sliceof('data/provider/ProviderRouter.kt',82,96))
code=code.replace('@@extract@@',sliceof('domain/memory/PostTurnUpdater.kt',38,90))
code=code.replace('@@chat@@',chat((213,219),(229,230),(251,252),(259,281),(365,416),(418,707),(778,782),(804,805),(828,1051),(1147,1331)))
code=code.replace('@@reply@@',chat((1344,1380)))
code=code.replace('@@tests@@',Path('../cases.txt').read_text())
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07RouteTest.kt')
assert not t.exists()
t.write_text(code)
```

## 2　用例

```kotlin
    @Test fun modelAndProtocolMatrix() {
        modes.forEachIndexed { i,m->scenario(start.copy(temperature=0.6,reasoningLevel="high")) {
            add("X",m,model="gpt-5-fixture",params="""{"temperature":0.2,"top_p":0.7,"seed":7,"max_tokens":21,"stop":"END","presence_penalty":0.1,"frequency_penalty":0.2,"extra":{"top_k":12,"mark":"cfg"}}""",extras="""{"mark":"prov"}""")
            respond={_,_->200 to listOf(O,A,G,C)[i]};send();settle()
            val s=shots.single();val body=s.json;val d=body.optJSONObject("generationConfig")?:body
            check(d.getDouble("temperature")==0.6 && d.getDouble(if(i==2)"topP" else "top_p")==0.7)
            check(d.getInt(listOf("max_tokens","max_tokens","maxOutputTokens","max_output_tokens")[i])==21)
            check(if(i==2) !body.has("model") && s.path.contains("gpt-5-fixture") else body.getString("model")=="gpt-5-fixture")
            check(d.getInt("top_k")==12 && d.getString("mark")==if(i==0||i==3)"prov" else "cfg")
            check((s.trace=="p")== (i==0||i==3));check(s.has("END")== (i!=3))
            listOf("seed","presence_penalty","frequency_penalty").forEach{check(d.has(it)==(i==0))}
            check(s.has("high")== (i==0||i==3));check(stats.single().reasoningLevel=="high")
            check(version().modelConfigId=="gpt-5-fixture" && stats.single().modelConfigId=="X")
            check(rows().last().content=="晚八点" && total()=="本会话 1 轮 · 0 tok")
        }}
    }
    @Test fun layers() {
        fun t(n:Int)=mapOf("temperature" to n)
        check(ParamResolver.assemble(ParamResolver.Inputs(t(1),t(2),t(3),t(4),t(5)))["temperature"]==5)
        check(ParamResolver.assemble(ParamResolver.Inputs(t(1),t(2)))["temperature"]==2)
        scenario(start.copy(mode=ConversationMode.ROLEPLAY,characterIdsJson="[\"r\"]",temperature=0.6)) {
            add("X");add("Y");send();settle();val x=shots.single()
            check(x.json.getDouble("top_p")==0.8 && x.json.getDouble("temperature")==0.6 && hosts()=="X" && x.has(DOC))
        }
        scenario(start.copy(settingsJson=BIND,title="新对话")) {
            add("X");add("Y");send();settle()
            check(hosts()=="Y" && shots.single().json.getDouble("temperature")==0.2 && shots.single().has(DOC))
            check(stats.single().providerId=="Y" && version().modelConfigId=="same-wire" && resolve("same-wire")==null)
        }
    }
    @Test fun offDoesNotRemoveExtra()=scenario(start.copy(reasoningLevel="off")) {
        add("X",model="gpt-5-fixture",params="""{"extra":{"reasoning_effort":"high"}}""");send();settle()
        check(shots.single().json.getString("reasoning_effort")=="high" && stats.single().reasoningLevel=="off")
    }
    @Test fun disabledOrMissing(){
        scenario {add("X",fallback="Y",enabled=false);add("Y",fallback="X");send();settle()
            check(hosts()=="Y" && stats.single().modelConfigId=="Y" && error.value==null)}
        scenario {add("X",fallback="Y",enabled=false);add("Y");stage();send();settle()
            check(shots.isEmpty() && error.value!=null && rows().size==1);retryLastGeneration();settle()
            check(hosts()=="Y" && !shots.single().has("SEARCH-ONLY") && shots.single().has(Q))}
        scenario {add("Y");send();settle();check(shots.isEmpty() && error.value!=null)}
    }
    @Test fun lateTitle()=scenario(start.copy(title="新对话")) {
        add("X");val title=CompletableDeferred<Unit>();val release=CountDownLatch(1)
        respond={s,_->if(s.json.optBoolean("stream")) 200 to O else {
            title.complete(Unit);check(release.await(5,TimeUnit.SECONDS));200 to OK }}
        send();title.await();messageStore.renameConversation("c","手改");release.countDown();settle()
        check(messageStore.getConversation("c")!!.title=="晚八点" && stats.size==1)
        check(shots.size==2 && shots.single{it.has("中文标题")}.has(Q))
    }
    @Test fun fallbackThenExtract()=scenario(start.copy(mode=ConversationMode.ROLEPLAY)) {
        add("X",fallback="Y");add("Y",modes[1]);autoUpdateRelationship=true
        respond={s,_->when {s.has("幕后记录员")->200 to OK;s.host=="x.invalid"->401 to "rejected";else->200 to A}}
        send();settle();check(hosts()=="XYX" && shots.all{it.has(DOC) && it.has(Q)})
        check(shots.last().has("assistant: 晚八点") && shots.last().json.getInt("max_tokens")==700)
        check(stats.single().providerId=="Y" && stats.single().modelConfigId=="Y")
    }
    @Test fun explicitExtraction()=scenario(start.copy(mode=ConversationMode.ROLEPLAY)) {
        add("X");add("Y",fallback="Z",enabled=false);add("Z");autoUpdateRelationship=true;extractModelConfigId="Y"
        stage();send();settle();check(hosts()=="XZ" && shots.all{it.has(Q) && it.has(DOC)})
        check(shots.first().has("SEARCH-ONLY") && !shots.last().has("SEARCH-ONLY") && stats.single().providerId=="X")
    }
    @Test fun groupTitleAndDirector()=scenario(start.copy(mode=ConversationMode.GROUP,title="新对话",characterIdsJson="[\"r\"]",orchestratorPolicy="director")) {
        agent=agent.copy(name="白",characterId="r",modelConfigId="Z");add("X");add("Y");add("Z")
        respond={s,_->200 to if(s.has("你是导演")) OK.replace("晚八点","白") else OK}
        send();settle();check(hosts().toList().sorted()==listOf('X','X','Z'))
        check(shots.all{it.has(Q)} && shots.single{it.has("中文标题")}.host=="x.invalid" && shots.single{it.has("你是导演")}.host=="x.invalid")
        check(shots.single{it.has(DOC)}.host=="z.invalid" && stats.single().providerId=="Z")
        check(shots.single{it.has(DOC)}.json.getDouble("temperature")==0.4)
    }
    @Test fun failureAttribution()=scenario {
        add("X",fallback="Y",enabled=false);add("Y",fallback="Z");add("Z",caps="""{"reasoning_level":"high"}""")
        respond={s,_->if(s.host=="y.invalid") 400 to "Y-first" else 503 to "Z-last"}
        send();settle();check(hosts()=="YZ" && stats.size==1)
        val t=stats.single();check(t.providerId=="Y" && t.modelConfigId=="X" && t.errorMessage!!.contains("Z-last"))
        check(t.durationMs==0L && t.reasoningLevel=="high" && rows().size==1)
    }
    @Test fun statsFailureThenRetry()=scenario {
        add("X",fallback="Y");add("Y");rejectStats=true;send();settle()
        check(rows().size==2 && hosts()=="X" && error.value=="stats-only" && canRetryGeneration)
        rejectStats=false;messageStore.setModelConfig("c","Y");retryLastGeneration();settle()
        check(hosts()=="XY" && shots.last().has("晚八点") && rows().size==3 && stats.size==1)
    }
    @Test fun failedRegenerateThenRetry()=scenario(start.copy(settingsJson=BIND)) {
        add("X");add("Y");send();settle();val id=rows().last().messageId
        respond={s,_->if(s.host=="x.invalid") 400 to "bad" else 200 to OK}
        regenerateMessage(id);settle();check(hosts()=="YX" && error.value!=null && canRetryGeneration)
        retryLastGeneration();settle();check(hosts()=="YXY" && shots.last().has(DOC) && shots.last().has("晚八点"))
        check(rows().size==3 && rows().last().messageId!=id && stats.size==2)
        respond={_,_->200 to O};continueGeneration(rows().last().messageId);settle()
        check(hosts()=="YXYX" && shots.last().has("续写") && !shots.last().has(DOC) && stats.size==2)
        check(rows().size==4 && rows().last().speakerId=="a")
    }
    @Test fun retryable(){
        modes.forEachIndexed{i,m->listOf(400,503).forEach{code->scenario {
            add("X",m,retries=1);respond={_,_->code to "fixture"};send();settle()
            val n=if(code==400 && (i==0||i==3))1 else 2
            check(shots.size==n && stats.single().errorMessage!!.contains(code.toString()))
            val p=newProvider(resolve("X")!!);val req=ChatRequest(listOf(ChatMessage("user",Q)),"m")
            check(runCatching{p.generate(req)}.isFailure && shots.size==2*n)
        }}}
    }
    @Test fun stopBeforeDelta(){
        modes.forEachIndexed{i,m->listOf(false,true).forEach{bound->scenario(start.copy(settingsJson=if(bound) BIND else "{}")) {
            add("X",m,retries=1);agent=agent.copy(modelConfigId="X")
            val entered=CompletableDeferred<Call>();val release=CountDownLatch(1)
            respond={_,call->
                if(entered.complete(call)) {check(release.await(5,TimeUnit.SECONDS));check(call.isCanceled())}
                400 to "fixture"
            }
            send();val first=entered.await();stopGeneration();release.countDown();settle()
            check(first.isCanceled() && error.value==null && rows().size==1 && stats.isEmpty())
            check(shots.size==if(i==1||i==2)2 else 1)
            check(shots.all{it.has(Q) && it.has(DOC)==bound} && shots.map{it.json.toString()}.distinct().size==1)
        }}}
    }
    @Test fun explicitErrorAfterDelta(){
        modes.forEachIndexed{i,m->scenario {
            add("X",m,fallback="Y");add("Y");respond={_,_->200 to (listOf(O.substringBefore("data: [DONE]"),A,G,C)[i]+E)}
            send();settle();check(hosts()=="X" && rows().last().content=="晚八点")
            check(JSONObject(version().metadataJson).optBoolean("partial")== (i==3))
            check((stats.single().errorCategory!=null)==(i==3))
            check(contextBuilder.buildRequestMessages("c",branchId="b").last().content=="晚八点")
        }}
    }
    @Test fun noReplyOrCancelledWord(){
        scenario {add("X",fallback="Y");add("Y");respond={_,_->200 to ""};send();settle()
            check(hosts()=="X" && error.value!=null && stats.single().errorCategory!=null)}
        scenario(start.copy(settingsJson=BIND)) {add("Y");respond={_,_->200 to "{}"};send();settle()
            check(hosts()=="Y" && error.value==null && stats.isEmpty() && rows().size==1)}
        scenario {add("X",fallback="Y");add("Y");respond={_,_->400 to "Canceled by remote"};send();settle()
            check(hosts()=="X" && error.value==null && stats.isEmpty() && rows().size==1)}
    }
    @Test fun switchInFlight()=scenario {
        add("X");add("Y");val entered=CompletableDeferred<Unit>();val release=CountDownLatch(1)
        beforeSet={entered.complete(Unit);check(release.await(5,TimeUnit.SECONDS))}
        setModelConfig("Y");entered.await();stage();val accepted=CompletableDeferred<Unit>()
        sendUserMessage(Q){accepted.complete(Unit)};accepted.await();release.countDown();settle()
        check(messageStore.getConversation("c")!!.modelConfigId=="Y" && hosts()=="X" && shots.single().has("SEARCH-ONLY"))
        send();settle();check(hosts()=="XY" && !shots.last().has("SEARCH-ONLY"))
    }
    @Test fun stopWithZeroRetries(){
        modes.forEach{m->scenario {
            add("X",m,fallback="Y");add("Y");val entered=CompletableDeferred<Call>();val release=CountDownLatch(1)
            respond={_,call->entered.complete(call);check(release.await(5,TimeUnit.SECONDS));400 to "fixture"}
            send();val first=entered.await();stopGeneration();release.countDown();settle()
            check(first.isCanceled() && error.value==null && hosts()=="X" && stats.isEmpty())
        }}
    }
    @Test fun unspecifiedDirector()=scenario(start.copy(mode=ConversationMode.GROUP,modelConfigId=null,characterIdsJson="[\"r\"]",orchestratorPolicy="director")) {
        add("X");add("Y");respond={s,_->200 to if(s.has("你是导演")) OK.replace("晚八点","白") else OK}
        send();settle();check(hosts()=="XY" && shots.first().has(Q) && shots.first().has("你是导演"))
        check(shots.last().has(DOC) && stats.single().providerId=="Y")
    }
    @Test fun echoAndPartialUsage(){
        scenario {add("X");respond={_,_->400 to "ECHO-$Q"};send();settle()
            check(error.value!!.contains(Q) && stats.single().errorMessage!!.contains(Q))}
        scenario {add("X");respond={_,_->200 to O.replace("[DONE]","{\"usage\":{\"prompt_tokens\":17}}")};send();settle()
            val t=stats.single();check(t.promptTokens==17 && t.completionTokens!!>0 && t.totalTokens==null)
            val s=JSONObject(version().metadataJson).getJSONObject("stats")
            check(s.getBoolean("tokensFromApi") && s.getInt("completionTokens")==t.completionTokens)}
    }
    @Test fun probeWithoutAnswer(){
        val bodies=mutableListOf<JSONObject>()
        val client=OkHttpClient.Builder().addInterceptor{chain->
            val q=chain.request();val b=Buffer();q.body!!.writeTo(b);bodies+=JSONObject(b.readUtf8())
            check(q.url.encodedPath=="/chat/completions")
            Response.Builder().request(q).protocol(Protocol.HTTP_1_1).code(200).message("fixture").body("{}".toResponseBody()).build()
        }.build()
        val outcome=ReasoningProber(client).probe("https://x.invalid","","demo")
        check(bodies.size==5 && outcome.supported==bodies.map{it.getString("reasoning_effort")})
    }
```
