# 研究附录：记忆如何穿过版本、分支与归属

[R07-3 结论、路径与证据分级](20-corrections.md)。这是**复现问题**的脚本，不是产品应永久保持的行为，不计入应用测试数。只在新建临时目录内对冻结版本运行。无需真实设备、账号、用户备份或外部模型；**不要在开发工作树执行生成器**。

## 复现

1. 仓库根执行下方首块，保留同一 shell。需要可用的 SDK、Gradle 离线环境、Python 3 与本机已有的 `sqlite-jdbc 3.41.2.2`（Room 构建依赖的缓存，本批仅通过临时 init script 加到隔离 JVM 单测；需支持宿主架构）。根据机器路径调整 SDK 和 `test.sh` 中 jar 地址，避免多个路径拼到一起。`ea00fdb` 的 `app` 与 `6228b71` 相同，必须有该版的 [18](18-attempt-probes.md)，勿用后来的行号代替。

```sh
d=$(mktemp -d) && mkdir "$d/b"
git archive ea00fdb | tar -x -C "$d/b"
cd "$d/b"
printf 'sdk.dir=/root/android-sdk\n' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
cd ..
```

2. 按标题把下方五个代码块分别存到 `$d`（不是 `$d/b`），从 `$d` 执行 `bash test.sh verify`。脚本会在隔离副本生成一个测试文件和一份 `verify.log`。基线摘要先保存；按类过滤会替换报告。失败时先看日志或 XML，不把编译或夹具错误当产品问题。
3. 2027-01-01 +0800，05:22:46 归档基线离线禁缓存、89 套 963 测与 assembleDebug 通过。首轮临时 15 项有 1 项误用 `LIKE` 模糊结果的 `single`（空分类对应的标记是前一标记的前缀），改为命中后再按全文精确选，另将会话夹具的非空策略显式填 `fixed`。05:27:28 22 项绿，05:28:46 增到 **25** 项绿，均零跳过。最终 XML 摘录 `DEFAULT 2935  读书夜八点开场…` 与 `CROP 18 问` 后的 `[confirmed] 读书夜八点开场…`。时间和机器标识不是断言。

## 证据边界

- 生成器取 [18](18-attempt-probes.md) 的夹具模板文本，**不执行其生成器**，按行摘编普通发送、单智能体、重生成等函数。提取不再停在回包：含 `PostTurnUpdater:38–241`，使用生产伴生解析和请求构造、`MemoryEngine`、`RoleplayPromptBuilder`、`PromptEngine`。管理写入取 `MemoryScreens:88–133`，备份只取 `DataManageScreen` 的记忆和事件编解码，不跑整库事务或文档提供方。实际打开外键；v14 的五表和索引，内存 SQLite 执行 KSP Java 中的 SQL 字面量，手工绑定/读列，**不是 Room**。`deleteConversationSql` 仅执行会话父行写删，配合现码无记忆清理的静态核对。
- 聊天消息用 `InMemoryMessageStore`，与 SQLite 内的记忆、关系分开；配置与其余 DAO 合成，`insertBuild` 入内存数组。`settle` 等待协程子任务；不复现主线程、屏幕、刷新、生命周期、外层事务及日志，`runCatching` 内安卓日志可能仅为存根。控制器只验证应用拦截器中序列化的 JSON，不继续网络。`manualPublicAndControl` 对四协议核标记，其他请求反例主要用 OpenAI 兼容测试体；协议 `model` 临时相同，站点 X/Y 不同。无真实工具，`stage` 是直接暂存合成检索结果。所用 JSON 库是项目 JVM 测试依赖，安卓原生解析器容错、空值与数值转换另验。
- `active()` 直接调提取函数传合成回包；`send()` 和 `sendUserMessage` 才是摘编发送链，不把前者说成产品完整触发。`prompt()` 直接取构建的首条 system，并非请求或已发送。`correctionOnWire` 有显式更正通知；`explicitEchoAndTransfer` 的转述是脚本安排的另一段，未验证模型会复述。`echoChangesOwner` 强制置空角色列表，未找到该清空动作的界面入口。`deadlineAndPrivateHistory` 人工造旧字段，`auditCopies` 最后一段人为删备份字段，`missingIdWidens` 与 `stalePinnedRow` 强制传旧对象，`lostEvent` 强制事件失败，`lateExtractAfterDisable` 固定交错。`firstThirtyNotBoundary` 预置 31 条，比较空历史与短主请求。`realBudgetCrop` 用生产 3000 预算，`cropCorrection` 是小预算对照。**无用户事件概率与损失估计，不代表开发仓或产品已修。**

## init.gradle

```groovy
gradle.projectsEvaluated {
  def app = gradle.rootProject.project(':app')
  app.dependencies.add('testImplementation', app.files(System.getenv('JDBC')))
}
```

## test.sh

```sh
set -e
cd "$(dirname "$0")/b"
export JDBC=$(printf '%s' "$HOME"/.gradle/caches/modules-2/files-2.1/org.xerial/sqlite-jdbc/3.41.2.2/*/sqlite-jdbc-3.41.2.2.jar)
test -f "$JDBC"
python3 ../make.py
./gradlew --offline --no-build-cache -I ../init.gradle :app:testDebugUnitTest --tests 'ai.roleplay.ui.chat.R07MemoryTest' > ../"$1".log 2>&1
python3 - <<'PY'
import xml.etree.ElementTree as E
print(E.parse('app/build/test-results/testDebugUnitTest/TEST-ai.roleplay.ui.chat.R07MemoryTest.xml').getroot().attrib)
PY
date '+%F %T %z'
```

## make.py

```python
from pathlib import Path
import re,json
p=Path('app/src/main/java/ai/roleplay')
def part(f,a,b):return '\n'.join(Path(f).read_text().splitlines()[a-1:b])+'\n'
def src(f,a,b):return part(p/(f+'.kt'),a,b)
def data(a,b):return src('ui/data/DataManageScreen',a,b)
code=part('docs/research/review07/18-attempt-probes.md',28,180).split("r'''",1)[1]
code=code.replace('private object Log','import ai.roleplay.domain.memory.PostTurnUpdater.Companion.extractJsonObject\nprivate object Log')
code=code.replace('val memoryAutoExtract=false','var memoryAutoExtract=false').replace('val autoUpdateWorldState=false','var autoUpdateWorldState=false')
code=code.replace('"insertBuild"->null','"insertBuild"->{builds.add(a!![0] as PromptBuildEntity);null}').replace('"all"->listOf(agent)','"all"->if(m.declaringClass==CharacterDao::class.java) listOf(ch) else listOf(agent)')
code=code.replace('val memoryDao=dao<MemoryDao>();','').replace('worldDao,memoryDao,dao(),','worldDao,memoryDao,relationshipDao,')
code=code.replace('    val roleplayPromptBuilder',Path('../sql.txt').read_text()+'\n    val roleplayPromptBuilder')
code=code.replace('@@provider@@',src('data/provider/ProviderRouter',82,96))
code=code.replace('@@extract@@\n        return Result(true)\n    }',src('domain/memory/PostTurnUpdater',38,241))
code=code.replace('@@chat@@',''.join(src('ui/chat/ChatScreen',a,b) for a,b in [(213,219),(229,230),(251,252),(259,281),(365,416),(418,707),(778,782),(804,805),(828,1051),(1147,1331)]))
code=code.replace('@@reply@@',src('ui/chat/ChatScreen',1344,1380)+src('ui/memory/MemoryScreens',88,133)+'''
    fun export():JSONObject {
        val root=JSONObject()
'''+data(247,248)+data(381,399)+'''
        return root
    }
    fun load(root: JSONObject) {
'''+data(540,545)+data(714,736)+'    }\n')
code=code.replace('@@tests@@',Path('../cases.txt').read_text()).replace('R07RouteTest','R07MemoryTest')
code=code.replace('Rig(this,c).f()', 'val rig=Rig(this,c);try{rig.f()}finally{rig.sql.close()}')
kp=Path('app/build/generated/ksp/debug/java/ai/roleplay/data/db/dao')
for s,n in [('M','Memory'),('R','Relationship'),('C','Message')]:
    def q(m):return part(kp/(n+'Dao_Impl.java'),int(m[1]),int(m[1])).split('"')[1]
    code=re.sub('@'+s+'(\\d+)@',q,code)
ents=json.loads(Path('app/schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']['entities']
init=[]
for e in ents:
    name=e['tableName']
    if name in ['memories','memory_events','relationships','relationship_history','conversations']:
        for t in [e]+e['indices']:init.append('        write("'+t['createSql'].replace('${TABLE_NAME}',name)+'")')
code=code.replace('@@init@@','\n'.join(init));assert '@@' not in code
out=Path('app/src/test/java/ai/roleplay/ui/chat/R07MemoryTest.kt')
assert not out.exists() or out.read_text().startswith('package ai.roleplay.ui.chat\n')
out.write_text(code)
```

## sql.txt

```kotlin
    val builds=mutableListOf<PromptBuildEntity>()
    val sql=java.sql.DriverManager.getConnection("jdbc:sqlite::memory:")
    fun write(q:String,vararg vals:Any?)=sql.prepareStatement(q).use { s->
        vals.forEachIndexed{i,v->s.setObject(i+1,v)};s.executeUpdate()
    }
    fun <T> read(q:String,vararg vals:Any?,map:(java.sql.ResultSet)->T):List<T> = sql.prepareStatement(q).use{s->
        vals.forEachIndexed{i,v->s.setObject(i+1,v)};s.executeQuery().use{r->buildList {while(r.next()) add(map(r))}}
    }
    init {
        write("PRAGMA foreign_keys=ON")
        check(read("PRAGMA foreign_keys"){it.getInt(1)}.single()==1)
@@init@@
    }
    var failEvent=false
    fun mem(q:String,vararg v:Any?)=read(q,*v){ r->
        MemoryEntity(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),
            r.getString(7),r.getDouble(8),r.getBoolean(9),r.getString(10),r.getString(11),r.getString(12),
            r.getLong(13),r.getLong(14),r.getObject(15)?.let{r.getLong(15)}) }
    fun ev(q:String,vararg v:Any?)=read(q,*v){r->MemoryEventEntity(r.getString(1),r.getString(2),r.getString(3),
        r.getString(4),r.getString(5),r.getString(6),r.getLong(7))}
    fun cols(e:MemoryEntity)=with(e){arrayOf<Any?>(id,scope,ownerId,conversationId,worldId,factClass,content,weight,
        pinned,source,subject,predicate,createdAt,updatedAt,expiresAt)}
    val memoryDao=object:MemoryDao {
        override fun upsert(e:MemoryEntity){write("@M44@",*cols(e))}
        override fun update(e:MemoryEntity){write("@M123@",*cols(e),e.id)}
        override fun insertEvent(e:MemoryEventEntity){check(!failEvent){"event-only"};with(e){write("@M96@",id,memoryId,action,beforeJson,afterJson,source,createdAt)}}
        override fun delete(id:String){write("@M176@",id)}
        override fun all()=mem("@M239@")
        override fun search(q:String)=mem("@M516@",q,q)
        override fun get(id:String)=mem("@M611@",id).singleOrNull()
        override fun forConversation(cid:String)=mem("@M330@",cid)
        override fun ofOwner(owner:String)=mem("@M423@",owner)
        override fun bySubject(owner:String,subject:String)=mem("@M804@",owner,subject)
        override fun allEvents()=ev("@M755@")
        override fun eventsOf(mid:String)=ev("@M704@",mid)
    }
    val memoryEngine=MemoryEngine(memoryDao)
    val relationshipDao=Proxy.newProxyInstance(RelationshipDao::class.java.classLoader,arrayOf(RelationshipDao::class.java)){_,m,a->
        when(m.name){
            "upsert"->with(a!![0] as RelationshipEntity){write("@R43@",id,worldId,conversationId,fromId,toId,relType,dimsJson,stage,updatedAt);null}
            "insertHistory"->with(a!![0] as RelationshipHistoryEntity){write("@R72@",id,relationshipId,dim,oldValue,newValue,evidence,sourceMessageId,createdAt);null}
            "of","allRelationships"->read(if(a==null) "@R264@" else "@R197@",*(a?.reversedArray()?:emptyArray())){r->
                RelationshipEntity(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8),r.getLong(9))}
            else->error(m.name)
        }
    } as RelationshipDao
```

## cases.txt

```kotlin
    private val rp=start.copy(mode=ConversationMode.ROLEPLAY,characterIdsJson="[\"r\"]")
    private val old="读书夜八点开场"; private val fix="读书夜八点半开场";private val marker="来自手记M34"
    private fun obj(text:String=old,cls:String?=null,key:String="开场")=JSONObject().put("subject","读书夜").put("predicate",key).put("content",text).put("factClass",cls)
    private fun wrapped(vararg os:JSONObject)=JSONObject().put("memories",JSONArray(os.toList())).toString()
    private fun output(raw:String)=200 to OK.replace("\"晚八点\"",JSONObject.quote(raw))
    private fun Rig.prepare(raw:String=wrapped(obj())) {
        add("X");add("Y");memoryAutoExtract=true
        respond={s,_->if(s.json.optBoolean("stream")) 200 to O.replace("晚八点",old) else output(raw)}
    }
    private fun Rig.active(raw:String=wrapped(obj()),cid:String="c",owner:String?="r"):MemoryEngine.CommitSummary {
        prepare(raw);return run(cid,listOf(ChatMessage("user",Q)),owner,null,"X").memory!!
    }
    private fun Rig.prompt(cid:String="c",chId:String?="r",ag:String?=null,scope:String?=null)=
        roleplayPromptBuilder.buildFor(cid,chId,emptyList(),agentId=ag,memoryScopeJson=scope).messages.first().content
    private fun Shot.role(r:String):String {
        val a=json.getJSONArray("messages");return (0 until a.length()).map{a.getJSONObject(it)}.filter{it.getString("role")==r}.joinToString("\n"){it.getString("content")}
    }
    @Test fun manualPublicAndControl() {
        for(mode in modes) scenario(start.copy(settingsJson=BIND)) {
            add("X");add("Y",mode);saveMemory(null,marker,"confirmed",1.0,false,"long");settle()
            val row=memoryDao.all().single();check(row.ownerId==null && row.conversationId==null && memoryDao.allEvents().isEmpty())
            check(marker in prompt("other",null,"b","""{"ownerOnly":true}"""));check(marker !in prompt("other",null,"b","""{"scopes":["short"]}"""))
            send();settle();check(hosts()=="Y" && shots.single().has("[confirmed] $marker") && !memoryAutoExtract)
        }
        scenario {add("X");saveMemory(null,marker,"confirmed",1.0,false,"long");settle();send();settle();check(!shots.single().has(marker))}
    }
    @Test fun unsupportedClass()=scenario(rp){
        for(cls in listOf(null,"", "INFERRED", "expired", "maybe")) {
            val txt="标记-$cls";active(wrapped(obj(txt,cls,txt)));check(memoryDao.search(txt).single{it.content==txt}.factClass=="confirmed")
        }
        for(cls in listOf("confirmed","subjective","inferred","unconfirmed")){
            active(wrapped(obj(cls,cls,cls)));check("[$cls] $cls" in prompt())
        }
    }
    @Test fun pipesAndEnvelope()=scenario(rp){
        check(active("主体|谓词|内容|分类\n读书夜|开场|八点|unknown").added==2)
        check(memoryDao.all().all{it.factClass=="confirmed"})
        val wrong=JSONObject().put("states",JSONArray().put(JSONObject().put("value","甲|乙|丙|丁")))
        check(active(wrong.toString()).added==1 && "[confirmed] 丙" in prompt())
        check(active(wrong.put("memories",JSONArray()).toString()).added==0)
        check(active("{}\n"+wrapped(obj(fix))).added==0 && !prompt().contains(fix))
    }
    @Test fun repeatedWithoutOwner()=scenario {
        prepare();send();settle();send();settle();check(shots.size==4 && memoryDao.all().size==2)
        check(memoryDao.all().all{it.ownerId==null && it.conversationId=="c"})
        check(memoryDao.bySubject("global","读书夜").isEmpty())
        check(old !in shots[2].role("system") && shots[3].has("[confirmed] $old"))
        check(old in prompt("c",null,"a") && old !in prompt("other",null,"a"))
    }
    @Test fun sameRoleOtherConversation()=scenario(rp){
        active();val prior=memoryDao.all().single()
        check(active(cid="other").unchanged==1 && old !in prompt("other"))
        check(active(wrapped(obj(fix)),cid="other").conflicts==1)
        check("[unconfirmed] $fix" in prompt("other") && old !in prompt("other"))
        check(fix !in prompt() && memoryDao.eventsOf(prior.id).single{it.action=="conflict"}.afterJson==fix)
        check(!shots.last().has(old))
    }
    @Test fun twoClaimsAndAdoption()=scenario(rp){
        active();check(active(wrapped(obj(fix))).conflicts==1);val c=memoryDao.all().single{it.content==fix}
        check("[confirmed] $old" in prompt() && "[unconfirmed] $fix" in prompt())
        check(active(wrapped(obj(fix,"confirmed"))).unchanged==1 && memoryDao.get(c.id)!!.factClass=="unconfirmed")
        saveMemory(c.id,fix,"confirmed",c.weight,c.pinned,c.scope);settle()
        check("[confirmed] $old" in prompt() && "[confirmed] $fix" in prompt())
        check(memoryDao.eventsOf(c.id).single().action=="create" && memoryDao.get(c.id)!!.source=="rule:auto_extract")
    }
    @Test fun changeReplyAndForkBeforeAnswer()=scenario(rp){
        prepare();send();settle();check(shots.size==2 && shots[1].has(old) && shots[1].has(DOC))
        val m=rows().last();val first=rows().first();memoryAutoExtract=false
        EditMessageUseCase(messageStore).saveEdit("c",m.messageId,fix)
        send();settle();check(old in shots.last().role("system") && shots.last().role("assistant")==fix)
        val branch=BranchUseCase(messageStore).forkFrom("c",first.messageId,"开场未定")
        check(messageStore.branchMessages(branch.id).size==1)
        send();settle();check(shots.size==4 && shots.last().role("assistant").isEmpty() && old in shots.last().role("system"))
    }
    @Test fun explicitExpiryReturnsAsNew()=scenario(rp){
        active();val m=memoryDao.all().single();saveMemory(m.id,old,"expired",1.0,false,"long");settle()
        check(old !in prompt() && memoryDao.eventsOf(m.id).single().action=="create")
        check(active().added==1 && !shots.last().has(old));check(memoryDao.all().size==2)
        check(memoryDao.all().single{it.id!=m.id}.factClass=="confirmed" && old in prompt())
        check(memoryDao.allEvents().none{it.action=="restore"})
    }
    @Test fun deadlineAndPrivateHistory()=scenario(rp){
        active();val m=memoryDao.all().single();memoryDao.update(m.copy(expiresAt=1L))
        check(old !in prompt() && active().unchanged==1 && shots.last().has(old))
        memoryDao.update(m.copy(scope="private",worldId="other-world"));check(old in prompt())
        check(old !in prompt(ag="a",scope="""{"ownerOnly":true}"""))
        check(old in prompt(ag="a",scope="{") && old in prompt(ag="a",scope="""{"scopes":[]}"""))
    }
    @Test fun relationshipList()=scenario(rp){
        val raw="""{"relationships":[{"from":"用户","to":"白","relType":"阅友","dims":{"trust":66}}]}"""
        prepare(raw);memoryAutoExtract=false;autoUpdateRelationship=true;send();settle()
        check(relationshipDao.allRelationships().single().conversationId=="c")
        check(relationshipDao.of(null,null).isEmpty() && relationshipDao.of(null,"c").size==1)
        autoUpdateRelationship=false;send();settle();check("阅友" in shots.last().role("system"))
    }
    @Test fun auditCopies()=scenario(rp){
        active();val m=memoryDao.all().single();memoryAutoExtract=false;send();settle()
        val b=builds.single();check(old in b.modulesJson && old !in b.finalMessagesJson)
        saveMemory(m.id,fix,"confirmed",1.0,false,"long");settle()
        val blob=export();check(old in blob.getJSONArray("memoryEvents").toString() && old !in blob.getJSONArray("memories").toString())
        check(memoryDao.eventsOf(m.id).size==2);deleteMemory(m.id);settle()
        check(memoryDao.allEvents().isEmpty() && old in b.modulesJson && fix !in prompt())
        load(blob);check(memoryDao.eventsOf(m.id).size==2 && fix in prompt())
        blob.getJSONArray("memories").getJSONObject(0).apply{remove("conversationId");remove("ownerId");remove("factClass")}
        blob.remove("memoryEvents");load(blob);check(memoryDao.allEvents().isEmpty() && "[confirmed] $fix" in prompt("other",null,"b"))
    }
    @Test fun deleteConversationSql()=scenario(rp){
        write("@C97@","c","读书夜","ROLEPLAY",null,null,null,null,false,"[]","fixed",null,false,"{}",1L,1L)
        active();check(write("@C363@","c")==1 && old in export().toString())
        check(active(cid="other").unchanged==1 && old !in prompt("other"))
    }
    @Test fun missingIdWidens()=scenario(rp){
        active();val m=memoryDao.all().single();deleteMemory(m.id);settle();check(memoryDao.all().isEmpty())
        saveMemory(m.id,fix,"confirmed",1.0,false,"long");settle()
        val x=memoryDao.get(m.id)!!;check(x.ownerId==null && x.conversationId==null && fix in prompt("other",null,"b"))
    }
    @Test fun lateExtractAfterDisable()=scenario(rp){
        prepare();val entered=CompletableDeferred<Unit>();val release=CountDownLatch(1)
        respond={s,_->if(s.json.optBoolean("stream"))200 to O else {entered.complete(Unit);check(release.await(8,TimeUnit.SECONDS));output(wrapped(obj()))}}
        send();entered.await();memoryAutoExtract=false;release.countDown();settle()
        check(memoryDao.all().single().content==old && memoryDao.allEvents().size==1)
    }
    @Test fun lostEvent()=scenario(rp){
        prepare();failEvent=true;send();settle();check(memoryDao.all().single().content==old && memoryDao.allEvents().isEmpty())
        check(error.value==null && old in prompt())
    }
    @Test fun explicitEchoAndTransfer()=scenario {
        prepare();val echo="回复转述M34";stage()
        respond={s,_->when {
            s.has("幕后记录员")->output(wrapped(obj(echo)))
            s.json.optBoolean("stream")->200 to O.replace("晚八点",echo)
            else->200 to OK
        }}
        send();settle();check(hosts()=="XX" && shots.first().has("SEARCH-ONLY"))
        check(!shots[1].has("SEARCH-ONLY") && shots[1].has(echo))
        memoryAutoExtract=false;messageStore.setConversationAgentId("c","a")
        BranchUseCase(messageStore).forkFrom("c",rows().first().messageId,"只留提问")
        send();settle();check(hosts()=="XXY" && "[confirmed] $echo" in shots.last().role("system"))
        check(!shots.last().has("SEARCH-ONLY") && shots.last().role("assistant").isEmpty())
    }
    @Test fun regenerationHistoryHole()=scenario(rp){
        prepare();send();settle();val m=rows().last();regenerateMessage(m.messageId);settle()
        check(shots.size==3 && version().id!=m.versionId && shots.last().role("assistant").isEmpty())
        check("[confirmed] $old" in shots.last().role("system") && memoryDao.allEvents().size==1)
    }
    @Test fun erasedButSpokenAgain()=scenario(rp){
        prepare();send();settle();val m=memoryDao.all().single();deleteMemory(m.id);settle()
        check(old !in prompt() && memoryDao.allEvents().isEmpty());send();settle()
        check(old !in shots[2].role("system") && old in shots[2].role("assistant"))
        check(shots[3].has(old) && memoryDao.all().single().id!=m.id && old in prompt())
    }
    @Test fun firstThirtyNotBoundary()=scenario(rp){
        prepare();for(i in 0..30)memoryDao.upsert(MemoryEntity("m$i","long",null,"c",null,content="记录[$i]",weight=5.0-i*0.1,source="manual"))
        run("c",emptyList(),"r",null,"X");check(shots.single().has("记录[29]") && !shots.single().has("记录[30]"))
        send();settle();val u=shots.last().role("user");check("记录[30]" !in u.substringBefore("最近对话："))
        check("记录[30]" in u.substringAfter("最近对话：") && u.contains("system:"))
    }
    @Test fun eightSwitches() {
        for(i in 0..7)scenario {
            prepare();saveMemory(null,marker,"confirmed",1.0,false,"long");settle()
            memoryAutoExtract=i and 1!=0;autoUpdateRelationship=i and 2!=0;autoUpdateWorldState=i and 4!=0
            send();settle();check(!shots.first().has(marker));check(shots.size==if(i==0)1 else 2)
            if(i!=0)check(shots.last().has(marker) && shots.last().has("本次不要提取 states"))
            check((old in prompt())==memoryAutoExtract)
        }
    }
    @Test fun cropCorrection()=scenario(rp){
        val first=old+"。"+"已撤回。".repeat(25)+"其实通知只写入场。"
        saveMemory(null,first,"confirmed",4.0,true,"long");saveMemory(null,fix,"confirmed",1.0,false,"long");settle()
        val result=(1..300).map{b->roleplayPromptBuilder.buildFor("c",null,emptyList(),systemBase="问",budgetTokens=b)}
            .first{r->r.messages.any{old in it.content && "已撤回" !in it.content} && r.modules.any{it.type=="memory" && it.truncated}}
        check(result.messages.none{fix in it.content} && result.modules.single{it.type=="memory"}.details.any{fix in it})
        println("CROP ${result.budgetTokens} ${result.messages.first().content}")
    }
    @Test fun stalePinnedRow()=scenario(rp){
        active();val m=memoryDao.all().single();saveMemory(m.id,fix,"expired",1.0,false,"long");settle()
        check(old !in prompt() && memoryDao.eventsOf(m.id).size==2)
        togglePin(m);settle();check(old in prompt() && memoryDao.eventsOf(m.id).isEmpty() && memoryDao.get(m.id)!!.pinned)
    }
    @Test fun realBudgetCrop()=scenario(rp){
        add("X");val fixed=roleplayPromptBuilder.buildFor("c","r",emptyList()).modules.sumOf{it.tokens}
        val text="问".repeat(3000-fixed-17)
        saveMemory(null,old+"。"+"已撤回。".repeat(25),"confirmed",4.0,true,"long");settle()
        saveMemory(null,fix,"confirmed",1.0,false,"long");settle()
        sendUserMessage(text){};settle();val s=shots.single();val b=builds.single()
        check(b.budgetTokens==3000 && s.role("user")==text && s.has(old) && !s.has(fix) && !s.has("已撤回"))
        check(fix in b.modulesJson && "已撤回" in b.modulesJson && "截断模块[记忆" in b.truncationsJson)
        println("DEFAULT ${text.length} ${s.role("system").substringAfter("[confirmed]")}")
    }
    @Test fun correctionOnWire()=scenario(rp){
        prepare();send();settle();prepare(wrapped(obj(fix)))
        respond={s,_->if(s.json.optBoolean("stream"))200 to O.replace("晚八点",fix) else output(wrapped(obj(fix)))}
        val update="更正通知：八点入场，八点半开场。";sendUserMessage(update){};settle()
        check(shots[3].has(update) && shots[3].has(fix));memoryAutoExtract=false;send();settle()
        val c=memoryDao.all().single{it.content==fix};val sys=shots[4].role("system")
        check("[confirmed] $old" in sys && "[unconfirmed] $fix" in sys && DOC in sys)
        saveMemory(c.id,fix,"confirmed",1.0,false,"long");settle();send();settle();val s=shots[5].role("system")
        check("[confirmed] $old" in s && "[confirmed] $fix" in s && memoryDao.eventsOf(c.id).size==1)
    }
    @Test fun echoChangesOwner()=scenario(rp){
        prepare();send();settle();check(memoryDao.all().single().ownerId=="r")
        messageStore.setMode("c",ConversationMode.CHAT);messageStore.setCharacterIds("c",emptyList())
        BranchUseCase(messageStore).forkFrom("c",rows().first().messageId,"仅问题")
        respond={s,_->if(s.json.optBoolean("stream"))200 to O else output(wrapped(obj()))}
        send();settle();check(!shots[2].has(old) && shots[3].has(old) && old !in shots[3].role("user").substringAfter("最近对话："))
        check(memoryDao.all().map{it.ownerId}.toSet()==setOf("r",null))
        memoryAutoExtract=false;messageStore.setConversationAgentId("c","a");send();settle()
        check(hosts()=="XXXXY" && "[confirmed] $old" in shots.last().role("system"))
        check(old !in prompt("other",null,"a"))
    }
```
