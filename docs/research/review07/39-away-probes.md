# 回来不重做：复现附录

[观察与取舍](38-away.md)。`68ee220`，应用同 `6228b71`，2027-01-01 +0800。下列六段只在一次性目录使用；不是真机测试、用户交付物或后台功能。无凭据、外部请求、设备连接、实际查证与通知。离线构建要求本地 Android SDK 和依赖已备齐。宿主 SQLite 3.53.1、Node 24.22.3、Playwright Core 1.65.1、Chromium 159.0.8154.6。`PW`、`CHROME` 分别指已有模块目录和 headless shell 可执行文件；本机默认 PATH 没有 `chromium`，用本地已装版本，不下载。

```sh
set -eo pipefail
d=$(mktemp -d)
mkdir "$d/src"
git archive 68ee220 | tar -xC "$d/src"
# 将 make.py、fixture.txt、cases.txt、same.py、once.py、rejoin.cjs 逐字另存到 "$d"，不要放进 "$d/src"；.out 是预期输出
cd "$d/src"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
# 先查 XML，限定增跑将替换结果
python3 ../make.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests ai.roleplay.ui.chat.R07AwayTest
cd ..
python3 same.py
python3 once.py
node rejoin.cjs
```

执行 `date`：09:49:55 原版 89 套 963 项零错败跳及调试构建过，09:53:29 额外 JVM 13 项过，09:57:21 扩到 17 项过（包含原 13，不累加）。09:53:55 五表，09:55:23 首次五排法，09:56:09 补整组对齐后七排法，09:57:13 双连接顺序模型。以下留最终脚本。不是用例数越多，结论就越强。

## 1　库与生产接线

对照本地调试合并清单 `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml:7–18,44–84`；不是仅从源清单推断。通过 `javap -p -c` 核对应依赖类。命令例：在一次性工作目录，将本地缓存中相应 Android AAR 的 `classes.jar` 各解出一份为 `$j`，`javap -p -c -classpath "$j" 'androidx.navigation.NavController$NavControllerNavigatorState'`。下列为类、方法和关键**指令偏移**，不是 Java 源码行。

- [Navigation Compose 2.8.1 源码包](https://dl.google.com/dl/android/maven2/androidx/navigation/navigation-compose/2.8.1/navigation-compose-2.8.1-sources.jar)：复核先前留在本机的 `NavHost.kt:499,538–551,688–702`，宿主 store、可见条目、`LocalOwnersProvider`、转场结束。配合本地同版 `androidx.navigation.compose.NavBackStackEntryProviderKt` 偏移 156–170 附近，条目提供 VM 和生命周期。`androidx.navigation.NavController.popEntryFromBackStack` 269–291，保存或仍过渡时绕过直接清除；`NavController$NavControllerNavigatorState.markTransitionComplete` 7–26 读保存标志，189–208 保留判断。没在宿主运行整个 Android 导航、系统返回或多窗口。
- Lifecycle 2.8.6 `androidx.lifecycle.compose.FlowExtKt.collectAsStateWithLifecycle` 默认最低态 STARTED（偏移 69 或 16）。Compose runtime-saveable 1.7.3 `androidx.compose.runtime.saveable.RememberSaveableKt.rememberSaveable` 11–19、211–248，默认 `autoSaver`，恢复值非空跳过初始器。调试类 `app/build/tmp/kotlin-classes/debug` 的 `ai.roleplay.ui.chat.ChatScreenKt` 调用处 2504–2509，掩码 6，结果转 `MutableState`。这不证明哪一帧已序列化。

## 2　JVM：用生产逻辑喂一条迟到的回包

先核固定版本 [18](18-attempt-probes.md) 的 23–185 行。`exec` 仅用这一段已核的测试生成器，不给它未审阅输入。沿用 `Rig`、假 DAO、`InMemoryMessageStore`、事务只执行块、`refresh` 空实现，保留生产 IO 切换、普通生成、周期刷新、路由、停止和 OpenAI 兼容适配器。应用拦截器不 `proceed`。`Slow` 只在 Okio 第二段前卡住假来源，读取控制不是网络时延或真实断开；`updated` 等**实际写回**而非假定某个时刻一定有数据。只比较合成非敏感句子。本批未触发提取、标题、重试或真实工具。受控的两个门共享无锁内存库，对照的是指定的读写先后，不是高并发压力验证。

`ViewModelStore`、`ViewModelProvider`、`LifecycleRegistry.createUnsafe`、`repeatOnLifecycle`、`SaveableStateRegistry`、`ChatHistory`、`BranchUseCase`、`StreamSupervisor` 使用库或项目实现。`Keeper` 继承真实 `ViewModel`，用传入的作用域和摘编的清理桥，非应用 `ChatViewModel`。事件人工推进，测试主调度用 `Unconfined`，不推断真实帧、时钟或 Compose 生命周期。`watch` 摘编首次恢复过滤；`Editor` 只摘发送回执。注册表允许任意对象，引用与字值刻意分开；不是 Android 实际 Saver 往返。`live` 取生产可见性条件，`status` 摘历史提示的外部判断并在试件返回同文，没绘制气泡。`page()` 主动重读，`olderWindowAfterFinish` 是未刷新窗口对照。`secondSlotAction` 仅投影已有下一句、无待发限制及无绑定写入的两种分支，不是触摸事件。采样只算整数循环。

### `make.py`

~~~~~py
from pathlib import Path
# 68ee220 only; reuse the inspected 18 fixture before substitution of its tests
s=Path('docs/research/review07/18-attempt-probes.md').read_text().splitlines()
exec('\n'.join(s[22:185]))
code=code.replace('import java.util.UUID','''import java.util.UUID
import androidx.lifecycle.*
import androidx.lifecycle.Lifecycle.State
import androidx.compose.runtime.saveable.SaveableStateRegistry
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import okio.buffer''')
code=code.replace('conv:ConversationRow=start) {','conv:ConversationRow=start, reuse:InMemoryMessageStore?=null) {',1)
code=code.replace('private val memory=InMemoryMessageStore()', 'val memory=reuse ?: InMemoryMessageStore()')
code=code.replace('fun refresh()=Unit','''fun refresh()=Unit
    var beforeWrite:suspend ()->Unit={}
    val draftCache=ConcurrentHashMap<String,String>()
    val updates=CopyOnWriteArrayList<Pair<String,String>>()
    var slow:Slow?=null
    val index by lazy { ChatHistory("c",messageStore,dao(),::mapRow) }
    suspend fun page()=index.run { reload();window.value }
    fun live():String? {
        val isGenerating=isGenerating.value; val regeneratingId=_regeneratingId.value
        val streamingContent=streamingContent.value;val streamingReasoning=streamingReasoning.value
'''+chat((1566,1566))+'''        return streamingContent.takeIf { streamingVisible }
    }
    fun status(msg:ChatUiMessage):String? {
        val regenerating=!msg.isUser && msg.messageId==_regeneratingId.value
'''+chat((2241,2241))+'''             return msg.agentNotice ?: "生成已中断"
        }
        return null
    }
'''+chat((353,363),(718,722)))
code=code.replace('override fun setModelConfig(','''override fun updateVersionContent(versionId:String,content:String,metadataJson:String) {
            memory.updateVersionContent(versionId,content,metadataJson); updates.add(content to metadataJson)
        }
        override fun setModelConfig(''')
code=code.replace('"allPresets","fieldsOf"','"citationsOfConversation","allPresets","fieldsOf"')
code=code.replace('body(body.toResponseBody())','body(slow ?: body.toResponseBody())')
code=code.replace('suspend ()->T)=block()','suspend ()->T):T {beforeWrite();return block()}')
code=code.replace('class R07RouteTest {',Path('../fixture.txt').read_text().replace('@@resume@@',sliceof('ui/components/RefreshOnResume.kt',24,30)).replace('@@send@@',chat((1473,1483))).replace('@@clear@@',chat((711,714))).replace('@@sample@@',sliceof('ui/components/rendering/RichMarkdown.kt',325,326)))
code=code.replace('@@tests@@',Path('../cases.txt').read_text())
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07AwayTest.kt')
assert not t.exists() or 'class R07AwayTest' in t.read_text()
t.write_text(code)
~~~~~

### `fixture.txt`

~~~~~kotlin
private class Slow:ResponseBody() {
    val read=CompletableDeferred<Unit>(); val go=CountDownLatch(1)
    private var n=0
    private fun delta(s:String)=O.substringBefore("data: [DONE]").replace("晚八点",s)
    private val stream=object:okio.Source {
        override fun read(sink:okio.Buffer,byteCount:Long):Long {
            val txt=when(n++) {
                0 -> delta("八点")
                1 -> { read.complete(Unit);check(go.await(15,TimeUnit.SECONDS));delta("入场，八点半开场")+"data: [DONE]\n\n" }
                else -> return -1L
            }
            val bytes=txt.toByteArray(); check(bytes.size<=byteCount);sink.write(bytes);return bytes.size.toLong()
        }
        override fun timeout()=okio.Timeout.NONE
        override fun close()=Unit
    }.buffer()
    override fun contentType():MediaType?=null
    override fun contentLength()=-1L
    override fun source()=stream
}
private class Owner:LifecycleOwner {
    override val lifecycle=LifecycleRegistry.createUnsafe(this)
    fun move(s:State){lifecycle.currentState=s}
    fun watch(currentBlock:()->Unit): LifecycleEventObserver {
@@resume@@
        lifecycle.addObserver(observer);return observer
    }
}
private class Keeper(scope:CoroutineScope,val rig:Rig): ViewModel(scope) {
    var cleared=false
    fun stopGeneration(){cleared=true;rig.stopGeneration()}
@@clear@@
}
private class Entry(val scope:CoroutineScope) {
    val rig=Rig(scope).apply{add("X")}
    val store=ViewModelStore()
    fun get()=ViewModelProvider(store,object:ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T:ViewModel> create(modelClass:Class<T>)=Keeper(scope,rig) as T
    })[Keeper::class.java]
}
private class Editor(val vm:Rig,var input:String=vm.getDraft()) {
    val searchBlocked=false
@@send@@
}
@OptIn(ExperimentalCoroutinesApi::class)
class R07AwayTest {
    private fun road(f:suspend CoroutineScope.()->Unit)=runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try { withTimeout(20000){coroutineScope(f)} } finally {Dispatchers.resetMain()}
    }
    private fun CoroutineScope.entry()=Entry(CoroutineScope(coroutineContext+SupervisorJob()))
    private suspend fun Rig.held(f:suspend Rig.()->Unit) {
        val s=Slow();slow=s;send()
        try {s.read.await(); streamingContent.first{it=="八点"}; f()}
        finally {s.go.countDown()}
        settle();slow=null
    }
    private suspend fun Rig.updated(n:Int=1) {
        while(updates.size<n) delay(10)
    }
    private fun sample(w:Int,h:Int):Int {
@@sample@@
        return sample
    }
~~~~~

### `cases.txt`

~~~~~kotlin
    @Test fun oneObserverAndTwoInstallations()=road {
        val o=Owner();o.move(State.RESUMED);var kept=0;var fresh=0
        o.watch{kept++};repeat(3){
            val old=o.watch{fresh++};o.move(State.CREATED);o.lifecycle.removeObserver(old);o.move(State.RESUMED)
        }
        check(kept==3 && fresh==0)
    }
    @Test fun stopObserving()=road {
        val o=Owner(); o.move(State.RESUMED);val e=entry();val k=e.get();val v=k.rig
        val changes=mutableListOf<Boolean>();val observer=launch(start=CoroutineStart.UNDISPATCHED){
            o.lifecycle.repeatOnLifecycle(State.STARTED){v.isGenerating.collect{changes+=it}}
        }
        yield();check(changes==listOf(false))
        val call=CompletableDeferred<Call>();val resume=CountDownLatch(1)
        v.respond={_,c->call.complete(c);check(resume.await(12,TimeUnit.SECONDS));200 to O}
        try {
            v.send();val c=call.await();yield();check(changes.last())
            o.move(State.STARTED);yield();check(!c.isCanceled());o.move(State.CREATED);yield()
            resume.countDown();v.settle()
            check(v.rows().last().content=="晚八点" && !v.isGenerating.value && !c.isCanceled())
            check(changes==listOf(false,true) && e.get()===k && !k.cleared)
            o.move(State.RESUMED);yield();check(changes==listOf(false,true,false) && v.shots.size==1)
        } finally {resume.countDown();observer.cancelAndJoin();e.store.clear()}
    }
    @Test fun clearBeforeFirstDelta()=road {
        val e=entry();val k=e.get();val v=k.rig
        val call=CompletableDeferred<Call>();val resume=CountDownLatch(1)
        v.respond={_,c->call.complete(c);check(resume.await(12,TimeUnit.SECONDS));200 to O}
        try { v.send();val c=call.await();e.store.clear();check(k.cleared && !e.scope.isActive && c.isCanceled()) }
        finally {resume.countDown()}
        e.scope.coroutineContext.job.join();check(v.shots.size==1 && v.rows().single().content==Q)
    }
    @Test fun clearAfterFirstDelta()=road {
        val e=entry();val k=e.get();val v=k.rig
        v.held { e.store.clear();check(k.cleared && !e.scope.isActive) }
        e.scope.coroutineContext.job.join()
        check(v.rows().size==2 && v.page().messages.last().partial && v.stats.isEmpty())
        check(v.rows().last().content!!.startsWith("八点"))
    }
    @Test fun controllerLostAtTypedWord()=road {
        val e=entry();val v=e.get().rig;v.stage();v.saveDraft(Q)
        val a=Editor(v);val b=Editor(v);e.store.clear()
        check(a.input==b.input && v.getDraft()==Q)
        val next=entry();val w=next.get().rig
        try {w.draftCache.putAll(v.draftCache);val fresh=Editor(w);check(fresh.input==Q)
            fresh.sendInput();w.settle();check(!w.shots.single().has("SEARCH-ONLY"))
        }finally{next.store.clear()}
    }
    @Test fun cancelThenAnotherQuestion()=scenario {
        add("X");held{stopGeneration()};val last=page().messages.last();check(last.partial && !isGenerating.value)
        sendUserMessage("就此起草"){};settle()
        check(shots.size==2 && shots.last().has(last.content) && shots.last().has("就此起草"))
    }
    @Test fun secondSlotAction()=scenario {
        add("X");val ui=Editor(this)
        fun slot(){if(isGenerating.value) stopGeneration() else if(ui.input.isNotBlank())ui.sendInput()}
        held{ui.input="先别发这句";saveDraft(ui.input);slot();check(isGenerating.value);slot();check(shots.size==1)}
        check(!isGenerating.value && ui.input.isNotBlank() && shots.size==1)
        slot();settle();check(ui.input=="" && shots.size==2 && shots.last().has("先别发这句"))
        slot();settle();check(shots.size==2)
    }
    @Test fun olderWindowAfterFinish()=scenario {
        add("X");held{updated();check(page().messages.last().partial)}
        val still=index.window.value.messages.last();val back=page().messages.last()
        check(status(still)=="生成已中断" && status(back)==null && still.id==back.id && still.content!=back.content)
    }
    @Test fun clearBeforeLocalReceipt()=road {
        val e=entry();val v=e.get().rig;v.saveDraft(Q);val editor=Editor(v)
        val go=CompletableDeferred<Unit>();v.beforeWrite={go.await()}
        editor.sendInput();e.store.clear();go.complete(Unit);e.scope.coroutineContext.job.join()
        check(v.rows().single().content==Q && v.shots.isEmpty() && editor.input=="" && v.getDraft()=="")
    }
    @Test fun savedBeforeReceipt()=road {
        val e=entry();val v=e.get().rig;v.saveDraft(Q);val editor=Editor(v)
        val go=CompletableDeferred<Unit>();v.beforeWrite={go.await()};editor.sendInput()
        val reg=SaveableStateRegistry(null){true};reg.registerProvider("ref"){editor};reg.registerProvider("value"){editor.input}
        val state=reg.performSave();e.store.clear();go.complete(Unit);e.scope.coroutineContext.job.join()
        val back=SaveableStateRegistry(state){true}
        check((back.consumeRestored("ref") as Editor).input=="" && back.consumeRestored("value")==Q)
        check(v.getDraft()=="" && v.rows().single().content==Q && v.shots.isEmpty())
    }
    @Test fun heldCopyOfLiveAnswer()=scenario {
        add("X");held {
            updated(2);val msg=page().messages.last();check(msg.partial && status(msg)=="生成已中断" && live()==msg.content)
            check(updates.map { it.first }.all{it=="八点"} && updates.toSet().size==1 && isGenerating.value)
            send();check(shots.size==1 && rows().size==2)
        }
        check(rows().size==2 && !page().messages.last().partial && updates.last().first=="八点入场，八点半开场")
    }
    @Test fun sameVersionChangesInCheckpoint()=scenario {
        add("X");var branch="";var vid=""
        held {
            updated();val m=page().messages.last();vid=m.versionId
            branch=BranchUseCase(messageStore).forkFrom("c",m.messageId,"检查点").id
            val mark=page().messages.last();check(mark.versionId==vid && mark.partial && mark.content=="八点")
        }
        val mark=page();val last=mark.messages.last();check(mark.branchId==branch && last.versionId==vid && !last.partial)
        check(last.content=="八点入场，八点半开场" && rows().last().versionId==vid)
    }
    @Test fun liveTailOnAnotherBranch()=scenario {
        add("X");val bc=BranchUseCase(messageStore);val other=bc.forkFrom("c",null,"空页").id;bc.switchTo("c","b")
        held {
            bc.switchTo("c",other);val to=page();check(to.branchId==other && to.messages.isEmpty() && live()=="八点")
        }
        check(page().messages.isEmpty() && rows().last().content=="八点入场，八点半开场" && live()==null)
    }
    @Test fun independentGateSeesFirstHalf()=road {
        val a=entry();val v=a.get().rig
        val b=Rig(CoroutineScope(coroutineContext+SupervisorJob()),reuse=v.memory).apply{add("X")}
        try {
            v.held {
                updated();val msg=b.page().messages.last();check(b.status(msg)=="生成已中断")
                b.sendUserMessage("据此写标题"){};b.settle()
                check(isGenerating.value && shots.size==1 && b.shots.single().has("八点") && !b.shots.single().has("八点半"))
            }
            check(v.rows().map{it.content}==listOf(Q,"八点入场，八点半开场","据此写标题","晚八点"))
        } finally {a.store.clear();b.viewModelScope.cancel()}
    }
    @Test fun equalFinalDifferentCosts() {
        fun work(times:Int):Long {
            var seen=0L;var count=0
            val s=ai.roleplay.domain.generation.StreamSupervisor({c,r-> seen+=c.length+r.length;count++})
            s.start();repeat(times){s.accept("字".repeat(65536/times),"");s.tick();s.tick()}
            check(count==times && s.drain().first.length==65536);return seen
        }
        check(work(1)==65536L && work(64)==2129920L && work(512)==16809984L)
    }
    @Test fun sampleCliffs() {
        check(sample(2039,4095)==1 && sample(2040,4095)==2 && sample(2039,4096)==2)
        check(sample(4079,8191)==2 && sample(4080,8191)==4)
    }
    @Test fun sameDraftOrNoOwner()=scenario {
        saveDraft(Q);stage();val old=Editor(this);val next=Rig(viewModelScope,reuse=memory)
        check(getDraft()==Q && Editor(next).input=="")
        next.add("X");Editor(next,old.input).sendInput();next.settle()
        check(next.shots.single().has(Q) && !next.shots.single().has("SEARCH-ONLY"))
    }
~~~~~

## 3　宿主 SQLite：原表关系与拟议权利分开

`same.py` 只从冻结 schema 建五张表（含外键，不复现全部索引、迁移或事务）。合成一条普通答的部分版本，手工按检查点复制关系，用源 DAO 更新和窗口查询；不做用户数据库操作。`rowcount` 是匹配行数，不能换算物理写放大。

### `same.py`

~~~~~py
from pathlib import Path
import sqlite3,json,tempfile
app=Path('src/app')
items=json.loads((app/'schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']['entities']
dao=(app/'src/main/java/ai/roleplay/data/db/dao/MessageDao.kt').read_text().splitlines()
update=dao[158].split('"')[1]; window='\n'.join(dao[218:228]);print(sqlite3.sqlite_version)
with tempfile.TemporaryDirectory() as t:
    db=str(Path(t)/'draft.db')
    def connect():
        c=sqlite3.connect(db);c.execute('pragma foreign_keys=on');return c
    c=connect()
    for item in items:
        name=item['tableName']
        if name in ('conversations','branches','messages','message_versions','branch_messages'):
            c.execute(item['createSql'].replace('${TABLE_NAME}',name))
    c.execute("insert into conversations(id,title,mode,activeBranchId,archived,createdAt,updatedAt) values ('c','题','CHAT','a',0,1,1)")
    c.execute("insert into branches values('a','c','甲',null,null,null,1,1)")
    c.execute("insert into messages values('m','c',null,'AGENT',2)")
    c.execute("insert into message_versions values('v','m','八点','TEXT',?,'AI_GENERATION',null,null,null,2)",('{"partial":true}',))
    c.execute("insert into branch_messages values ('a',1,'m','v',0,2,0)")
    c.commit()
    c.execute("insert into branches values('b','c','检查点','a','m',1,0,3)")
    c.execute("insert into branch_messages values ('b',1,'m','v',0,3,0)")
    c.execute("update conversations set activeBranchId='b'");c.commit()
    def both():
        result=[]
        for key in ('a','b'):
            r,=c.execute(window,{'bid':key,'from':0}).fetchall()
            result.append((r[2],r[5],r[6],r[7],r[8]))
        assert result[0]==result[1] and not c.execute('pragma foreign_key_check').fetchall()
        print('a=b',result[0]);return result[0]
    before=both();c.close();c=connect()
    assert before==both()
    stats=[]
    for text,meta in [('八点','{"partial":true}')]*2+[('八点入场，八点半开场','{}')]:
        stats.append(c.execute(update,dict(id='v',content=text,metadataJson=meta)).rowcount);c.commit()
    print('matched',stats);c.close();c=connect()
    after=both();assert before[0]==after[0] and before[1]!=after[1] and before[3:]==after[3:]==(2,1)
    c.close()
~~~~~

### `same.out`

~~~~~text
3.53.1
a=b ('v', '八点', '{"partial":true}', 2, 1)
a=b ('v', '八点', '{"partial":true}', 2, 1)
matched [1, 1, 1]
a=b ('v', '八点入场，八点半开场', '{}', 2, 1)
~~~~~

`once.py` 是另一个全新的模拟库，拟议契约：已经得到**明确的一次**许可，才容许持有者在离页后处理原稿、原站、本次工作。这里 `allowed=0` 的行是拒绝测试输入，实际仅留草稿不应建执行任务。A、B 是两个候选执行者，轮换谁先领取，串行注入顺序，不模拟同一时刻写锁。`seal` 只示意归属；模拟外部执行次数由注入切点给定，非观测。`partial` 不另存正文或服务凭据。回看从不调用执行器，另主动尝试领取以反驳重复。只关第一连接，第二连接仍在，不是断电或重装。停止发生在领取前；领取后停止的发起边界、是否保留迟到结果、进程租期、远端收件和内部重试都要另验。

### `once.py`

~~~~~py
# Proposed state transitions only; no scheduler, service, or application tables.
import sqlite3,tempfile,itertools
from pathlib import Path
with tempfile.TemporaryDirectory() as tmp:
    path=Path(tmp)/'local.db'
    def db(): return sqlite3.connect(path,isolation_level=None)
    a,b=db(),db()
    a.execute('create table turn(id primary key, sender, rev, allowed, phase, holder)')
    def mark(c,key,worker):
        return c.execute("update turn set phase='maybe', holder=? where id=? and sender='甲' and rev=7 and allowed=1 and phase='ready'",(worker,key)).rowcount
    def seal(c,key,worker):
        return c.execute("update turn set phase='saved' where id=? and phase='maybe' and holder=?",(key,worker)).rowcount
    def state(c,key):return c.execute('select phase from turn where id=?',(key,)).fetchone()[0]
    ran=0;allowed=0
    for permit,rev,station,stopped,worker in itertools.product([0,1],[7,8],['甲','乙'],[0,1],['A','B']):
        ran+=1
        a.execute('insert into turn values (?,?,?,?,?,NULL)',(ran,station,rev,permit,'ready'))
        if stopped:b.execute("update turn set phase='paused' where id=?",(ran,))
        rival='A' if worker=='B' else 'B'
        n=mark(a,ran,worker);other=mark(b,ran,rival);allowed+=n
        assert (n,other)==(int(bool(permit and rev==7 and station=='甲' and not stopped)),0)
        if n:assert (seal(b,ran,rival),seal(a,ran,worker),seal(a,ran,worker))==(0,1,0)
    print('staged orders',ran,'claimed',allowed)
    for key,cut,effect in [(101,'before',0),(102,'marked',0),(103,'accepted',1),(104,'partial',1),(105,'saved',1)]:
        a.execute("insert into turn values (?,'甲',7,1,'ready',NULL)",(key,))
        calls=[];draft='第八稿';pin='第七稿'
        if cut!='before':assert mark(a,key,'A')==1
        if effect:calls.append(pin)
        if cut=='saved':assert seal(a,key,'A')==1
        a.close();a=db()
        for _ in range(3):
            # stale owner has gone; opening a surface never starts work
            s=state(a,key)
            if s=='ready':a.execute("update turn set phase='paused' where id=? and phase='ready'",(key,))
            assert not mark(b,key,'B')
        end=state(a,key);assert end==('paused' if cut=='before' else 'saved' if cut=='saved' else 'maybe')
        print(cut,end,'simulated',len(calls),'new-on-return',len(calls)-effect)
    a.close();b.close()
~~~~~

### `once.out`

~~~~~text
staged orders 32 claimed 2
before paused simulated 0 new-on-return 0
marked maybe simulated 0 new-on-return 0
accepted maybe simulated 1 new-on-return 0
partial maybe simulated 1 new-on-return 0
saved saved simulated 1 new-on-return 0
~~~~~

## 4　可见性不等于可理解

`rejoin.cjs` 只跑预写文本和状态，写作意图 w、查证意图 r。两处切换键固定。W/R 始终单页；I 直接打开意图对应的独立页；WR/RW 按书写顺序同屏排两段、焦点只找控件；WG/RG 相同顺序，整组能装下才改对齐整组。320×300、360×400 是短窗口，不是 IME 测量。32px 是字体放大对照，不模拟 Android 字体曲线。每行依次为方案、意图、组数，然后**初排、聚焦、必要时再换页**三时点，各列为两组均全、目的组全、核心元素全，末列为因错误默认页而额外切换次数之和。控件最小尺寸及单次改稿、切走切回的值和选区也断言了。`min` 是该例按钮较短边最小值，非 Android 热区。脚本焦点和 `.click()` 不是触控、朗读、原生无障碍树、推荐偏好或人类理解。仅就这份材料的几何作比较；未通过者仍可能滚动读全。

### `rejoin.cjs`

~~~~~js
const {chromium}=require(process.env.PW),assert=require('node:assert/strict');
(async()=>{
const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
try{
 const page=await browser.newPage({offline:true,isMobile:true,hasTouch:true,deviceScaleFactor:2,reducedMotion:'reduce'});let net=0;
 page.on('request',()=>net++);console.log(browser.version());
 await page.setContent(`<!doctype html><html lang=zh-CN><meta name=viewport content="width=device-width, initial-scale=1"><style>
 *{box-sizing:border-box}body{margin:0;color:#272634;background:#fdfff9;font:1rem/1.5 sans-serif;overflow-wrap:anywhere;display:grid;grid-template-rows:auto minmax(0,1fr);height:100dvh}
 nav{display:grid;grid-template-columns:1fr 1fr;background:#efeee3}button{color:#292943;background:none;font:inherit;min-height:48px;border:0;padding:4px 0;border-bottom:3px solid transparent}button[aria-current]{border-color:#053a47;background:#e0edec}
 main{overflow:auto;overflow-anchor:none;padding:0 14px}article,section{padding:10px 0}h2{font:inherit;font-weight:700;margin:0}p{margin:8px 0}em{font-style:normal;color:#813503}
 textarea{font:inherit;line-height:1.45;color:inherit;width:100%;padding:6px;border:0;border-left:4px solid #754d26;resize:none;background:#f5f4eb;display:block}article{border-block:1px solid #686a70}
 </style><nav aria-label="工作与查询"><button id=w>写第八稿</button><button id=r>查第七稿</button></nav><main></main>`);
 const windows=[[320,568],[360,800],[412,892],[600,600],[320,300],[360,400]];let results=[];
 for(const [width,height] of windows) {
  await page.setViewportSize({width,height});
  for(const font of [16,32])for(const plan of ['W','R','WR','RW','I','WG','RG'])for(const intent of ['w','r']) {
   const row=await page.evaluate(({font,plan,intent})=>{
    const $=s=>document.querySelector(s),main=$('main');document.documentElement.style.fontSize=font+'px';
    const model=JSON.parse(JSON.stringify({text:'八点入场，八点半开场。',start:5,end:8}));
    const w='<section><h2 id=title>第八稿 · 还没发</h2><p id=quote>原句：周五八点开场。</p><textarea aria-labelledBy=title rows=3 id=next></textarea></section>',
          r='<article><h2 id=task tabindex=-1>第七稿 · 向甲站查开场时间</h2><p id=state><em>只收到“八点”。</em>之后是否查完，不确定。没有再查。</p><p id=effect>第八稿没用这半句。</p></article>';
    const full=el=>{if(!el)return false;const b=el.getBoundingClientRect(),m=main.getBoundingClientRect();return b.top>=m.top-1 && b.bottom<=m.bottom+1 && b.left>=0 && b.right<=innerWidth+1 && el.scrollHeight<=el.clientHeight+1};
    const metrics=()=>{const a=full($('#title'))&&full($('#quote'))&&full($('#next')),b=full($('#task'))&&full($('#state'))&&full($('#effect'));
     return [+a,+b,+(a&&b),+(intent=='w'?a:b),+(intent=='w'?full($('#next')):full($('#state')))];};
    function open(place,entry=false){
      main.innerHTML=entry&&['WR','WG'].includes(plan)?w+r:entry&&['RW','RG'].includes(plan)?r+w:place=='w'?w:r;main.scrollTop=0;
      for(const k of ['w','r']){const el=$('#'+k);el.toggleAttribute('aria-current',k==place);if(k==place)el.setAttribute('aria-current','page');el.onclick=()=>{stash();open(k);focusPlace(k)}}
      const t=$('#next');if(t){t.value=model.text;t.setSelectionRange(model.start,model.end)}
    }
    function stash(){const t=$('#next');if(t){model.start=t.selectionStart;model.end=t.selectionEnd;model.text=t.value}}
    function focusPlace(k){const el=$(k=='w'?'#next':'#task');el.focus({preventScroll:true});
      const unit=plan.endsWith('G')&&el.parentElement.offsetHeight<=main.clientHeight?el.parentElement:el;
      if(!full(unit))unit.scrollIntoView({block:'nearest'})}
    const place=plan=='I'?intent:plan.length==2?intent:plan.toLowerCase();open(place,true);const before=metrics(),steps=+(place!=intent);
    focusPlace(place);const after=metrics();if(steps)$('#'+intent).click(); const chosen=metrics();
    const anchorOK=$(intent=='w'?'#next':'#task')===document.activeElement;
    const narrow=document.documentElement.scrollWidth>innerWidth+1||main.scrollWidth>main.clientWidth+1;
    if(intent=='r')$('#w').click();const t=$('#next');t.setRangeText('八点四十',5,8,'end');const saved=t.value,pos=t.selectionEnd;
    $('#r').click();$('#w').click();const back=$('#next');
    return {before,after,chosen,steps,anchorOK,narrow,round:back.value==saved&&back.selectionEnd==pos&&back===document.activeElement,min:Math.min(...[...document.querySelectorAll('button')].map(b=>Math.min(b.offsetHeight,b.offsetWidth)))}
   },{font,plan,intent});
   assert(row.round&&row.anchorOK&&!row.narrow&&row.min>=48);results.push({width,height,font,plan,intent,...row});
  }
 }
 for(const plan of ['W','R','WR','RW','I','WG','RG'])for(const intent of ['w','r']){
  const s=results.filter(r=>r.plan==plan&&r.intent==intent),sum=f=>s.reduce((n,r)=>n+f(r),0);
  console.log(plan,intent,s.length,...['before','after','chosen'].flatMap(k=>[2,3,4].map(i=>sum(r=>r[k][i]))),sum(r=>r.steps));
 }
 console.log('WR 320x568 32 r',JSON.stringify(results.find(r=>r.width==320&&r.height==568&&r.font==32&&r.plan=='WR'&&r.intent=='r')));
 console.log('I partial',results.filter(r=>r.plan=='I'&&!r.chosen[3]).map(r=>[r.width,r.height,r.font,r.intent].join('/')).join(' '));
 console.log('total',results.length,'requests',net);assert(!net);
}finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
~~~~~

### `groups.out`

~~~~~text
159.0.8154.6
W w 12 0 11 11 0 11 12 0 11 12 0
W r 12 0 0 0 0 0 0 0 11 11 12
R w 12 0 0 0 0 0 0 0 11 12 12
R r 12 0 11 11 0 11 11 0 11 11 0
WR w 12 8 11 11 8 11 12 8 11 12 0
WR r 12 8 8 8 8 8 8 8 8 8 0
RW w 12 8 8 8 8 11 12 8 11 12 0
RW r 12 8 11 11 8 11 11 8 11 11 0
I w 12 0 11 11 0 11 12 0 11 12 0
I r 12 0 11 11 0 11 11 0 11 11 0
WG w 12 8 11 11 8 11 12 8 11 12 0
WG r 12 8 8 8 8 11 11 8 11 11 0
RG w 12 8 8 8 8 11 12 8 11 12 0
RG r 12 8 11 11 8 11 11 8 11 11 0
WR 320x568 32 r {"width":320,"height":568,"font":32,"plan":"WR","intent":"r","before":[1,0,0,0,0],"after":[1,0,0,0,0],"chosen":[1,0,0,0,0],"steps":0,"anchorOK":true,"narrow":false,"round":true,"min":59}
I partial 320/300/32/w 320/300/32/r
total 168 requests 0
~~~~~
