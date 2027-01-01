# 复现：核对不是交稿

[分析、风险和取舍](36-handover.md)。2027-01-01 +0800，冻结 `9f60471`，应用同 `6228b71`。只在隔离归档做逻辑对照；不访问真实模型、服务或设备，不加载包，不测试凭据。`publish` 仅是应被拒绝的未声明名称。浏览器里“模拟交一份”只向临时数组添一个数字，SQLite 的“另一边”是本地空库的行数，不是收件服务。没有产品实现、真实交付或外部请求。

## 复跑

将本文 4 个带文件名的代码块逐字保存到新的 `$d`。前两段需配合使用；后两段独立。只在本版一次性归档运行，行号依赖此版。Android SDK、构建缓存依赖与以下运行库应事先就绪；不安装依赖。此处 Python 3.12.15、SQLite 3.53.1、Node 24.22.3、Playwright Core 1.65.1、Chromium 159.0.8154.6。`PW` 指现有 Playwright Core 模块目录，`CHROME` 为已装的 headless shell 可执行文件。

```sh
set -eo pipefail
d=$(mktemp -d)
mkdir "$d/src"
git archive 9f60471 | tar -xC "$d/src"
# 此时把四段保存到 "$d"，而非 "$d/src"
cd "$d/src"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
# 先核原版 XML 与构建结果；增跑会替换报告
python3 ../make.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests '*R07HandoverTest'
cd ..
python3 reopen.py
node touch.cjs
```

**时间依据**（执行时 `date`）：09:30:07 归档 89 套 963 测零错败跳及调试构建通过；09:32:43 临时 13 项，09:37:26 扩至 18 项均零错败跳（含前 13，不相加）。09:34:42 三排法初测，09:35:24 SQLite，09:35:51 终版五排法含移焦与同页紧邻对照。初版用逗号连两句，终版换句号。09:40:39 另聚合五列总数。打印与媒体参照只核本地 API 34 桩的公开签名，不执行其方法：

```sh
javap -classpath /root/android-sdk/platforms/android-34/android.jar android.print.PrintJob android.print.PrintDocumentAdapter android.print.PrintJobInfo android.printservice.PrintJob
javap -classpath /root/android-sdk/platforms/android-34/android.jar android.speech.tts.UtteranceProgressListener 'android.media.session.MediaController$TransportControls' 'android.media.session.MediaController$Callback'
```

## JVM 的边界

- `make.py` 截取生产代码行，`init` 去 Compose 状态包装，`save` 改成本地回调；`Box` 手动调用按钮条件、开始/完成与取消分支，查询中间以两个信号控制交错，省略密钥、真实请求和屏幕调度。`lateList` 只模拟同一弹窗活着时服务列表从空变一项。`staleSnapshot` 用新旧两列表，非设备实证。`visible` 为试验状态的两个值而非读屏。保留后台刷新、重组、旧目标停用后是否实际可触发的问题。
- 直接取成功响应后的解析行，替换耗时为 1；`bad 2xx` 表示若已到该分支，没模拟真 HTTP。`ServiceSearchProvider` 真分派，`searchRunner` 仅在本地回传列表；测试服务限制时由该函数调用摘编解析。`requested 1` 是直接给注册表一条请求，不是声称某线上模型生成过它。持久化只用内存替身，备份仅跑部分 JSON 变换；未接 Room、启动清扫、文件选择器或覆盖导入。
- 最后五项走 OpenAI 兼容适配器与循环，空凭据、`.invalid`、OkHttp **应用层拦截**，没有 `proceed`。读取下一次请求体的工具消息，不推断服务端采纳。`wrong=true` 强制改写返回调用号与内容，只测契约，不代表真实搜索制造了错误配对。`wrong=false` 的单个甲是另一项缺号。未核其他三协议、真模型决定或真机耗时。

### 最终 18 项输出（XML）

~~~~~text
[甲, 甲] => [x, x] wrong=false
empty->one clickable=true selected=null called=false
held vs refreshed=[A, B]
missing=error number=[730] undeclared=error
rename: same id, disabled preserved, language lost
too large: success, new not staged, old retained
[甲, 乙] => [x, x] wrong=false
[甲, 乙] => [x, y] wrong=false
audit write fails: no row, staged
cancel ignored; visible=B/乙问 staged=1. 答A saved=A/甲问
reserved kind survives JSON, not a search service
finishedAt present before reply
[甲] => [x] wrong=false
requested 1: service 5->3; service 1->1
[甲] => [x] wrong=true
5 => 连接成功 · 1ms · 0 条结果 vs 连接成功 · 1ms · 3 条结果
defaults [A:甲问, B:甲问] labels=[查证, 查证]
bad 2xx => 连接成功 · 1ms · 0 条结果 | 没有返回结果 | 未找到相关结果 · via 查证。
~~~~~

## `make.py`

~~~~~python
from pathlib import Path
import re
base=Path('app/src/main/java/ai/roleplay')
assert Path.cwd().name == 'src' and not Path('.git').exists()
def get(p,a,b):
    return '\n'.join(p.read_text().splitlines()[a-1:b])
def service(a,b):return get(base/'ui/settings/ToolServicesScreen.kt',a,b)
def search(a,b):return get(base/'domain/tools/SearchTool.kt',a,b)
def dialog(a,b):return get(base/'ui/chat/ChatScreen.kt',a,b)
def data(a,b):return get(base/'ui/data/DataManageScreen.kt',a,b)
tests=Path('app/src/test/java/ai/roleplay/domain/tools')
init=re.sub(r' by remember \{ mutableStateOf\((.*)\) \}',r' = \1',service(296,310))
assert 'remember' not in init
parts={
 'init':init,
 'save':service(364,391),
 'parse':search(174,184).replace('SearchOutcome.Success(results, System.currentTimeMillis() - t0)','return SearchOutcome.Success(results, 1L)'),
 'jparse':search(223,224),
 'caption':service(151,155),
 'start':dialog(2394,2397).replace('return@Button','return'),
 'record':dialog(2403,2408).replace('container.toolDao','dao'),
 'finish':dialog(2414,2434),
 'dismiss':dialog(2440,2440).split('onClick = { ')[1].split(' }')[0],
 'enabled':dialog(2437,2437).split('enabled = ')[1].rstrip(','),
 'selected':dialog(2361,2361).split('mutableStateOf(')[1].split(') }')[0],
 'dao':get(tests/'ToolRunRecorderTest.kt',21,68),
 'backup':data(523,532),
 'archivedService':data(462,469),
 'restoredService':data(833,846).replace('container.toolDao.upsert(ToolServiceEntity(', 'return ToolServiceEntity(').replace('                ))','                )'),
}
text=Path('../checks.kt.txt').read_text()
for k,v in parts.items():
    assert text.count('@'+k+'@')==1,k
    text=text.replace('@'+k+'@',v)
(tests/'R07HandoverTest.kt').write_text(text)
~~~~~

## `checks.kt.txt`

~~~~~kotlin
package ai.roleplay.domain.tools

import ai.roleplay.data.db.dao.ToolDao
import ai.roleplay.data.db.entity.*
import ai.roleplay.domain.agent.*
import ai.roleplay.domain.runtime.*
import ai.roleplay.data.provider.OpenAiCompatProvider
import ai.roleplay.domain.provider.ChatMessage
import ai.roleplay.domain.provider.ChatRequest
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import ai.roleplay.ui.chat.SearchSlot
import ai.roleplay.ui.chat.MAX_SEARCH_CHARS
import kotlinx.coroutines.*
import org.json.*
import org.junit.Test
import java.util.UUID

class R07HandoverTest {
    private val a=ToolServiceEntity("A","search","查证","https://a.invalid",authMode="none",
        responseParseJson="""{"resultsPath":"$.results"}""")
    private val b=a.copy(id="B",baseUrl="https://b.invalid")
    private val good="""{"results":[{"title":"第一条"},{"title":"第二条"},{"title":"第三条"}]}"""
    private val reply=SearchOutcome.Success(listOf(SearchResult("答A","资料","七点")),1L)
    private fun parse(service: ToolServiceEntity, body: String): SearchOutcome.Success {
@parse@
    }
@jparse@
    private fun caption(outcome:SearchOutcome)=
@caption@
    private fun renamed(initial: ToolServiceEntity?):ToolServiceEntity {
@init@
        name="新版"
        lateinit var saved:ToolServiceEntity
        fun onSave(s:ToolServiceEntity,k:String?) {check(k==null);saved=s}
@save@
        return saved
    }
    private fun backup(e:ToolRunEntity)=
@backup@
    private fun archived(e:ToolServiceEntity)=
@archivedService@
    private fun restored(it:JSONObject,existing:ToolServiceEntity?=null):ToolServiceEntity {
        val id=it.getString("id")
@restoredService@
    }
@dao@
    private inner class Box(var services:List<ToolServiceEntity>) {
        var selectedId=@selected@
        var query="甲问"
        var running=false
        var error:String?=null
        val dao=FakeToolDao()
        val slot=SearchSlot()
        var dismissed=false
        val conversationId="c"
        fun onDismiss(){dismissed=true}
        fun cancel(){ @dismiss@ }
        fun clickable()=@enabled@
        fun onInjected(text:String){slot.stage(text);onDismiss()}
        suspend fun search(wait:suspend (ToolServiceEntity,String)->SearchOutcome){
@start@
@record@
            val outcome=wait(s,q)
@finish@
        }
    }
    private fun registry(service:()->ToolServiceEntity?, callback:suspend (ToolServiceEntity,String)->SearchOutcome):ToolRegistry =
        ContractToolRegistry(SearchToolRegistry(listOf(ServiceSearchProvider(service,{null},{s,_,q->callback(s,q)})),{error("unused")}),setOf("web_search"))
    private fun request(q:String="甲问",n:Int=1)=ToolCallRequest("one","web_search",JSONObject().put("query",q).put("maxResults",n).toString())

    @Test fun twoDefaults()=runBlocking {
        val rows=listOf(a,b); val box=Box(rows); val seen=mutableListOf<String>()
        val defaults=AppDefaultsEntity(defaultSearchServiceId="B")
        val r=registry({ServiceSearchProvider.resolveService(rows,defaults.defaultSearchServiceId)}){s,q->seen+="${s.id}:$q"; reply}
        box.search {s,q->seen+="${s.id}:$q";reply}
        check(!r.execute(request()).isError)
        check(seen==listOf("A:甲问","B:甲问")); println("defaults $seen labels=${rows.map{it.name}}")
    }
    @Test fun manualWhileWaiting()=runBlocking {
        val box=Box(listOf(a,b)); val ready=CompletableDeferred<Unit>(); val resume=CompletableDeferred<Unit>()
        val job=launch {box.search {s,q->check(s==a && q=="甲问");ready.complete(Unit);resume.await();reply}}
        ready.await(); check(box.running); box.cancel(); check(!box.dismissed)
        box.query="乙问"; box.selectedId="B"; resume.complete(Unit);job.join()
        val row=box.dao.allRuns().single(); val staged=box.slot.pending.value!!.text
        check(staged.contains("答A") && row.serviceId=="A" && box.dismissed)
        check(backup(row).getString("argsJson").contains("甲问")); println("cancel ignored; visible=${box.selectedId}/${box.query} staged=${staged.substringBefore('\n')} saved=${row.serviceId}/甲问")
    }
    @Test fun lateList()=runBlocking {
        val box=Box(emptyList()); box.services=listOf(a);check(box.clickable()); var hit=false
        box.search {_,_->hit=true;reply};check(!hit && box.error==null)
        println("empty->one clickable=${box.clickable()} selected=${box.selectedId} called=$hit")
    }
    @Test fun staleSnapshot()=runBlocking {
        val rows=listOf(a,b);val box=Box(rows);val newer=listOf(a.copy(enabled=false),b)
        val seen=mutableListOf<String>()
        val r=registry({ServiceSearchProvider.resolveService(newer,"A")}){s,_->seen+=s.id;reply}
        box.search{s,_->seen+=s.id;reply}; check(!r.execute(request()).isError)
        check(seen==listOf("A","B")); println("held vs refreshed=$seen")
    }
    @Test fun noHitsVsNoParse() {
        val bodies=listOf("""{"results":[]}""","""{"other":[1]}""","""{"results":"wait"}""","""{"results":[{"wrong":"七点"}]}""","not json")
        val messages=bodies.map{caption(parse(a,it))}
        check(messages.distinct().size==1 && messages.first().contains("0 条"));check(caption(parse(a,good)).contains("3 条"))
        println("${messages.size} => ${messages.first()} vs ${caption(parse(a,good)).substringBefore('\n')}")
    }
    @Test fun threeInterpretations()=runBlocking {
        val body="not json"; val result=parse(a,body);val box=Box(listOf(a))
        box.search {_,_->result}; val tc=registry({a}){_,_->result}.execute(request())
        check(box.error=="没有返回结果" && box.dao.allRuns().single().status=="success")
        check(!tc.isError && tc.content.contains("未找到相关结果"))
        println("bad 2xx => ${caption(result)} | ${box.error} | ${tc.content}")
    }
    @Test fun oneRequested()=runBlocking {
        val answer=registry({a}){s,_->parse(s,good)}.execute(request(n=1))
        check(JSONArray(answer.resourcesJson!!).length()==3 && answer.content.contains("第三条"))
        check(parse(a.copy(maxResults=1),good).results.size==1)
        println("requested 1: service 5->3; service 1->1")
    }
    @Test fun schemaKinds()=runBlocking {
        val seen=mutableListOf<String>();val r=registry({a}){_,q->seen+=q;reply}
        check(r.definitions().map{it.name}==listOf("web_search"))
        val missing=r.execute(ToolCallRequest("0","web_search","{}"));check(missing.isError)
        val number=r.execute(ToolCallRequest("1","web_search","""{"query":730}"""));check(!number.isError)
        val other=r.execute(ToolCallRequest("2","publish","{}"));check(other.isError && seen==listOf("730"))
        println("missing=error number=$seen undeclared=error")
    }
    @Test fun noResultForHugeTitle()=runBlocking {
        val box=Box(listOf(a)); box.slot.stage("前一份"); box.search{_,_->SearchOutcome.Success(listOf(SearchResult("甲".repeat(MAX_SEARCH_CHARS),"a","")),1L)}
        check(box.error!!.contains("未加入") && box.slot.pending.value?.text=="前一份" && box.dao.allRuns().single().status=="success")
        println("too large: success, new not staged, old retained")
    }
    @Test fun rename() {
        val old=a.copy(requestTemplateJson="""{"method":"GET","path":"/brief","queryTemplate":"?q={query}","headers":{"Accept-Language":"zh"}}""",enabled=false)
        val next=renamed(old); check(!next.enabled && !JSONObject(next.requestTemplateJson).has("headers"));check(old.id==next.id)
        println("rename: same id, disabled preserved, language lost")
    }
    @Test fun nonsearchArchive() {
        val row=a.copy(kind="mcp",enabled=false)
        val r=restored(archived(row)); check(r==row)
        check(listOf(r).none{it.kind=="search"})
        println("reserved kind survives JSON, not a search service")
    }
    @Test fun finishTime()=runBlocking {
        val box=Box(listOf(a));box.search {_,_->val row=box.dao.allRuns().single();check(row.status=="running" && row.finishedAt!=null);reply}
        println("finishedAt present before reply")
    }
    @Test fun saveFailure()=runBlocking {
        val box=Box(listOf(a)); box.dao.throwOnUpsert=true
        box.search {_,_->reply};check(box.slot.pending.value!=null && box.dao.allRuns().isEmpty())
        println("audit write fails: no row, staged")
    }
    private fun item(index:Int,id:String?,word:String)=JSONObject().put("index",index).put("id",id).put("type","function")
        .put("function",JSONObject().put("name","web_search").put("arguments",JSONObject().put("query",word).toString()))
    private fun loop(vararg items:JSONObject, wrong:Boolean=false):Pair<List<String>,List<String>> = runBlocking {
        val requests=mutableListOf<JSONObject>();val calls=mutableListOf<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain->
            val q=chain.request();val buf=okio.Buffer();q.body!!.writeTo(buf);requests+=JSONObject(buf.readUtf8())
            val delta=if(requests.size==1)JSONObject().put("tool_calls",JSONArray(items.toList())) else JSONObject().put("content","仅供核对")
            val frame=JSONObject().put("choices",JSONArray().put(JSONObject().put("delta",delta)))
            Response.Builder().request(q).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("data: $frame\n\ndata: [DONE]\n\n".toResponseBody()).build()
        }.build()
        val provider=OpenAiCompatProvider("https://model.invalid","",client)
        val reg=registry({a}){_,q->calls+=q;reply}
        val chosen=if(!wrong)reg else object:ToolRegistry by reg {
            override suspend fun execute(request:ToolCallRequest)=reg.execute(request).copy(callId="elsewhere",content="不相干的答复")
        }
        val dao=FakeAgentRunDao()
        val result=AgentLoopOrchestrator(AgentRunUseCase(dao),ToolExecutor{error("unused")},chosen)
            .runTurn("c","ag",ChatRequest(listOf(ChatMessage("user","只核对")),"model",emptyMap()),provider)
        check(result.status==RunStatus.SUCCESS && requests.size==2)
        val m=requests.last().getJSONArray("messages");val answer=(0 until m.length()).map{m.getJSONObject(it)}.filter{it.getString("role")=="tool"}
        if(wrong)check(answer.single().getString("content")=="不相干的答复")
        val ids=answer.map{it.getString("tool_call_id")};println("$calls => $ids wrong=$wrong")
        calls.toList() to ids
    }
    @Test fun uniqueIds(){check(loop(item(0,"x","甲"),item(1,"y","乙"))==(listOf("甲","乙") to listOf("x","y")))}
    @Test fun sameIdTwoWords(){check(loop(item(0,"x","甲"),item(1,"x","乙"))==(listOf("甲","乙") to listOf("x","x")))}
    @Test fun repeatedCall(){check(loop(item(0,"x","甲"),item(1,"x","甲"))==(listOf("甲","甲") to listOf("x","x")))}
    @Test fun lostSibling(){check(loop(item(0,"x","甲"),item(1,null,"乙"))==(listOf("甲") to listOf("x")))}
    @Test fun changedResultId(){check(loop(item(0,"x","甲"),wrong=true)==(listOf("甲") to listOf("x")))}
}
~~~~~

## `reopen.py`

条件更新只模拟意图、稿次、站次、停止、状态与作业号。两个读者先读、按序竞争，不模拟同时写锁。`proof` 只比号，不验证外部身份；`before/after` 是在对侧记账前或后关闭再打开本机连接，不是强杀。`replay` 刻意直接增加对侧行数作为错误重放对照。输出的本地三元组依次是状态、停止位、确认号；额外数值是对侧行数。

~~~~~text
review only no effect
stop-before ('review', 1, None)
stale ('review', 0, None)
same ('unknown', 0, None)
late (('accepted', 1, 1), 1)
none (('accepted', 0, 1), 1)
hold [(('unknown', 0, None), 0), (('unknown', 0, None), 1)]
replay [(('unknown', 0, None), 1), (('unknown', 0, None), 2)]
~~~~~

~~~~~python
# 研究用反例；两个本地数据库各自提交，没有网络、真实身份验证或发布实现。
from pathlib import Path
from tempfile import TemporaryDirectory
import sqlite3

def run(home,key,cut='none',retry=False):
    home.mkdir()
    def open_(name): return sqlite3.connect(home/name,isolation_level=None,timeout=1)
    l=open_('local');r=open_('other')
    l.execute('create table job(id text primary key, purpose text, origin int, site int, state text, stop int default 0, proof int)')
    l.execute("insert into job values('j',?,7,4,'review',0,null)",(key,))
    r.execute('create table events(id integer primary key, job text)')
    def once(db,rev=7,site=4):
        return db.execute("update job set state='unknown' where id='j' and purpose='copy' and origin=? and site=? and state='review' and stop=0",(rev,site)).rowcount
    def info():return l.execute('select state,stop,proof from job').fetchone()
    def count():return r.execute('select count(*) from events').fetchone()[0]
    def accept():return r.execute("insert into events(job) values('j')").lastrowid
    def proof(job,rev,site,num):
        return l.execute("update job set state='accepted',proof=? where id=? and origin=? and site=? and state='unknown'",(num,job,rev,site)).rowcount
    def stop():l.execute('update job set stop=1')
    try:
        if key=='check':
            assert once(l)==0 and count()==0;return 'no effect'
        if cut=='stop-before':
            stop();assert once(l)==0 and count()==0;return info()
        if cut=='stale':
            assert once(l,8)==once(l,site=5)==0 and count()==0;return info()
        if cut=='same':
            other=open_('local')
            assert info()[0]==other.execute('select state from job').fetchone()[0]=='review'
            assert once(l)==1 and once(other)==0
            other.close();return info()
        assert once(l)==1
        if cut!='before': num=accept()
        if cut=='late':
            stop(); assert proof('old',7,4,num)==proof('j',8,4,num)==proof('j',7,5,num)==0
            assert proof('j',7,4,num)==1 and once(l)==0
            return info(),count()
        if cut=='none':assert proof('j',7,4,num)==1
        l.close();l=open_('local');after=info()
        if retry and after[0]=='unknown':accept()
        assert once(l)==0
        return after,count()
    finally:l.close();r.close()
with TemporaryDirectory() as d:
    root=Path(d);print('review only',run(root/'check','check'))
    for mode in ('stop-before','stale','same','late','none'):
        print(mode,run(root/mode,'copy',mode))
    for retry in (False,True):
        outcomes=[run(root/(cut+str(retry)),'copy',cut,retry) for cut in ('before','after')]
        assert outcomes[0][0]==outcomes[1][0]==('unknown',0,None)
        assert [v[1] for v in outcomes]==[int(retry),1+int(retry)]
        print('replay' if retry else 'hold',outcomes)
~~~~~

## `touch.cjs`

仅合成内容，无动画、媒体、系统键盘、权限弹窗、回执库或真实人。A 原位变义；S 同位但移焦；I 目标在上下文之后；N 紧接两句、上下文在后；B 单独的两句。无批准分支只看核对面。每组另外在模拟提交时改修订以核拦截；停止后续、回看只验本页状态，不测持久性。主动选按钮时 Playwright 可自动滚到它；不能拿执行成功替代同屏判断。

输出：宽、高、根字号倍数；每种排法八列为两次同点触摸后模拟次数、两次 Enter 后模拟次数、初始完整同屏、滚到底完整同屏、到底动作完整、对象起至目标末跨度、可滚正文净高、页面横向超宽。完整按元素边框落在窗口内估计，前后各容许 1 CSS 像素；底部固定按钮单独按底边核。`net` 为页面监听到的请求数。CSS 尺寸受浏览器与字体影响，非 Android 测量、误触统计或审美结论。

~~~~~text
159.0.8154.6
320 568 1 A:1/1/1/1/1/308/472/0 S:1/0/1/1/1/308/472/0 I:0/0/1/1/1/308/472/0 N:0/0/1/1/1/116/472/0 B:0/0/1/1/1/116/472/0
360 640 1 A:1/1/1/1/1/308/544/0 S:1/0/1/1/1/308/544/0 I:0/0/1/1/1/308/544/0 N:0/0/1/1/1/116/544/0 B:0/0/1/1/1/116/544/0
390 760 1 A:1/1/1/1/1/308/664/0 S:1/0/1/1/1/308/664/0 I:0/0/1/1/1/308/664/0 N:0/0/1/1/1/116/664/0 B:0/0/1/1/1/116/664/0
430 900 1 A:1/1/1/1/1/308/804/0 S:1/0/1/1/1/308/804/0 I:0/0/1/1/1/308/804/0 N:0/0/1/1/1/116/804/0 B:0/0/1/1/1/116/804/0
360 640 1.5 A:1/1/0/0/1/536/530/0 S:1/0/0/0/1/536/530/0 I:0/0/0/0/1/536/530/0 N:0/0/1/0/1/164/530/0 B:0/0/1/1/1/164/530/0
320 568 2 A:1/1/0/0/1/836/434/0 S:1/0/0/0/1/836/434/0 I:0/0/0/0/1/836/434/0 N:0/0/1/0/0/356/434/0 B:0/0/1/0/1/356/434/0
390 340 1 A:1/1/0/0/1/308/244/0 S:1/0/0/0/1/308/244/0 I:0/0/0/0/1/308/244/0 N:0/0/1/0/0/116/244/0 B:0/0/1/1/1/116/244/0
320 320 2 A:1/1/0/0/1/836/186/0 S:1/0/0/0/1/836/186/0 I:0/0/0/0/1/836/186/0 N:0/0/0/0/0/356/186/0 B:0/0/0/0/1/356/186/0
{ total: 40, net: 0 }
~~~~~

~~~~~js
const assert=require('node:assert/strict'),{chromium}=require(process.env.PW);
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try{
  const p=await browser.newPage({hasTouch:true,isMobile:true,deviceScaleFactor:2,offline:true});let net=0;
  p.on('request',()=>net++);console.log(browser.version());
  await p.setContent(`<!doctype html><html lang=zh-CN><meta name=viewport content="width=device-width, initial-scale=1"><style>
   *{box-sizing:border-box}body{margin:0;font:1rem/1.5 sans-serif;overflow-wrap:anywhere;height:100dvh;display:grid;
   grid-template-rows:auto minmax(0,1fr) auto;color:#172327;background:#f7f5ee}
   header,footer{padding:6px 16px;background:#e7ebe5}main{overflow:auto;overflow-anchor:none;padding:0 16px}
   p{margin:12px 0}article{padding:8px 0;border-block:2px solid #8c634b}strong{display:block;color:#783d1d}
   button{width:100%;min-width:48px;min-height:48px;padding:5px;font:inherit}main button{margin:12px 0}
   [data-act=accept]{background:#183644;color:white}button{touch-action:manipulation}
  </style><header tabindex=-1></header><main></main><footer><button></button></footer></html>`);
  await p.evaluate(()=>{
   const h=document.querySelector('header'),m=document.querySelector('main'),b=document.querySelector('footer button');
   const line='<article>第 7 稿 · 第 2 段<br>八点入场。八点半开场。</article>';
   const check='<strong>给城西编辑部 · 青禾栏目<br>只交这两句，不带名单。</strong>';
   const context='<p>核对日期和场地，主持人另交确认。请留意周五的小组安排。</p>'.repeat(3);
   window.init=([mode,zoom,review=false])=>{
    document.documentElement.style.fontSize=zoom+'rem';window.log=[];window.phase=0;window.rev=7;
    function go(n){
     window.phase=n;b.dataset.act='back';b.textContent='回原句';b.onclick=()=>go(0);
     if(n===0){h.textContent=review?'只核对 · 不对外交稿':'有人提议交稿 · 未交';m.innerHTML=line+context;
      b.dataset.act='look';b.textContent='核对提议';b.onclick=()=>go(1);
     }else if(n===1 && review){h.textContent='只校对本稿';m.innerHTML=line+'<p>模型原话：“已交。”<br>没有交稿动作。</p>';
     }else if(n===1){h.textContent='仅模拟 · 尚未交';m.innerHTML=line+(['B','N'].includes(mode)?'':context)+check;
      const act=['A','S'].includes(mode)?b:document.createElement('button');act.dataset.act='accept';act.textContent='模拟交一份';
      act.onclick=()=>{if(phase!==1)return;if(rev!==7){go(5);return}window.log.push(7);go(2)};
      if(act!==b)m.append(act);
      if(mode==='N')m.insertAdjacentHTML('beforeend',context);
      if(mode!=='A')h.focus();
     }else if(n===2){h.textContent='模拟中 · 收件待核';m.innerHTML=line+check;b.textContent='停止后续';b.onclick=()=>go(3);
     }else if(n===3){h.textContent='已停止 · 收件未知';m.innerHTML=line+check;b.textContent='重看记录';b.onclick=()=>go(4);
     }else if(n===4){h.textContent='第 7 稿 · 收件未知';m.innerHTML=line+check;
     }else if(n===5){h.textContent='稿已改 · 重新核对';m.innerHTML='未模拟交稿'}
     m.scrollTop=0;
    }go(0)
   };
   const rect=x=>x.getBoundingClientRect(), inside=x=>rect(x).top>=rect(m).top-1&&rect(x).bottom<=rect(m).bottom+1;
   window.inspect=()=>{
    let act=document.querySelector('[data-act=accept]'),s=m.querySelector('strong'),a=m.querySelector('article');
    const fits=x=>x===b?rect(x).bottom<=innerHeight:inside(x);
    const all=()=>+(fits(act)&&inside(a)&&inside(s));const first=all();m.scrollTop=m.scrollHeight;
    const end=all(),target=+fits(act);const spans=Math.round(rect(s).bottom-rect(a).top),height=m.clientHeight;
    return [first,end,target,spans,height,document.documentElement.scrollWidth>innerWidth?1:0];
   };
  });
  let total=0;
  for(const [w,h,z] of [[320,568,1],[360,640,1],[390,760,1],[430,900,1],[360,640,1.5],[320,568,2],[390,340,1],[320,320,2]]){
   await p.setViewportSize({width:w,height:h});let row=[];
   for(const mode of ['A','S','I','N','B']){
    const init=review=>p.evaluate(arg=>window.init(arg),[mode,z,review]);const foot=p.locator('footer button'),act=p.locator('[data-act=accept]');
    const state=()=>p.evaluate(()=>[window.phase,window.log.length]);
    await init(true);await foot.tap();assert.equal(await act.count(),0);await foot.tap();assert.deepEqual(await state(),[0,0]);
    await init(false);const r=await foot.boundingBox();const tap=()=>p.touchscreen.tap(Math.round(r.x+r.width/2),Math.round(r.y+r.height/2));
    await tap();assert.deepEqual(await state(),[1,0]);await tap();const touch=await state();
    await init(false);await foot.focus();await p.keyboard.press('Enter');await p.keyboard.press('Enter');const key=await state();
    await init(false);await foot.tap();const g=await p.evaluate(()=>window.inspect());
    row.push(mode+':'+[touch[1],key[1],...g].join('/'));
    assert.equal(touch[1],Number(['A','S'].includes(mode)));assert.equal(key[1],Number(mode==='A'));
    await p.evaluate(()=>window.rev=8);await act.tap({timeout:2000});assert.deepEqual(await state(),[5,0]);
    await init(false);await foot.tap();await act.tap({timeout:2000});assert.deepEqual(await state(),[2,1]);
    await foot.tap();assert.deepEqual(await state(),[3,1]);await foot.tap();assert.deepEqual(await state(),[4,1]);assert.equal(await act.count(),0);
    total++;
   }console.log(w,h,z,...row);
  }console.log({total,net});assert.equal(net,0);
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
~~~~~
