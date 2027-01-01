# 复现：正文里写着文件，谁手里有副本？

[结论、限制与设计取舍](34-parcel.md)。2027-01-01 +0800，冻结 `71046c8`，app 同 `6228b71`。只用隔离副本、假站、内存替身、合成像素与静音。不打开文件卡、调系统应用或接触真实会话。所有“站”都是 OkHttp **应用层拦截器**，不执行 `proceed`。下方浏览器只跑离线尺寸与字幕 API；“失去原件”是清掉假来源，不是动用户文件。

## 复跑

将以下五段有文件名的代码逐字另存到 `$d`（新临时目录，勿以已有目录代替）。先在无改动归档跑原基线，再生成一份临时 JVM 测试。第 1、2 段配合使用；余三段互相独立。`make.py` 按行取材，依赖本版生产代码和已核过的 [15](15-disclosure-probes.md)、[24](24-reviewer-probes.md)、[31](31-media-probes.md) 片段；不要对别的修订或真实检出执行。Android SDK 与构建依赖须已在本机，`PW` 指向 Playwright Core 模块，`CHROME` 指向已就绪的 headless shell。此处 Python 3.12.15、SQLite 3.53.1、Pillow 13.0.0、Node 24.22.3、Playwright Core 1.65.1、Chromium 159.0.8154.6。

```sh
set -eo pipefail
d=$(mktemp -d)
mkdir "$d/src"
git archive 71046c8 | tar -xC "$d/src"
# 此时保存五段脚本到 "$d"；不要在 "$d/src" 下保存
cd "$d/src"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
# 先核 XML 和 debug 调试构建，再运行以下步骤；增跑会替换测试报告
python3 ../make.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests '*R07ParcelTest'
cd ..
python3 copy.py.txt
node cue.cjs
node proof.cjs
```

**时间与范围**（执行结束 `date`）：09:01:34 原 89 套 963 测零错败跳及调试构建；09:03:43 临时八项，09:05:59 扩至十三项均零错败跳，09:09:26 比对两轮 XML 名称与输出，前一组为子集，不相加。`mixedCopy` 末尾首轮用一行辅助转调 `generate`，终轮直接调用。09:07:11 扩验字幕；09:08:00 输出副本；09:08:45 首轮排版，09:09:10 追加逐项说明和对齐。所有反例均是**验证现状或推翻假设**，不是修复验收。

**JVM 方法界限**：`range` 为界面中的行号字符串摘编，`history` 用固定的 AI 行映射，`backup` / `restore` 只截生产序列化、反序列化相关行并替换数据访问，不跑完整备份、真实 Room、SAF 或 Compose；`actualBytesNotDescription` 的读由假目标表完成，应用并不做此核对。`onlyPixels` 与 `repeatedInLoop` 直接调用编排器或传入编排器的回复函数，不走 VM。循环注入假执行器与合成调用事件，不代表编辑器声明了工具。`responseSides` 给四个解析器分别加一种非正文项，并非断言每个服务真实提供该格式。正文和图分开测试，`images` 只在实验内赋值。没有探测供应商或向外部发送数据。

### 最终十三项的标准输出（XML）

```text
loop 0 picture=false 2
loop 1 picture=false 2
loop 2 picture=false 2
loop 3 picture=false 2
loop 0 picture=true 2
loop 1 picture=true 2
loop 2 picture=true 2
loop 3 picture=true 2
extra 4 true
pixels SUCCESS SUCCESS commits=0
inline 72 bytes x4
tag AsyncVideo TEXT
tag async-video TEXT
tag asyncvideo TEXT
tag video TEXT
tag audio TEXT
same 简报.md Filled.VideoFile vs Filled.Description
```

## `make.py`

~~~~~python
from pathlib import Path
from PIL import Image
import io,base64
assert not Path('.git').exists()
def cut(f,a,b):return ''.join(Path(f).read_text().splitlines(True)[a-1:b])
def old(f,a,b):return cut('docs/research/review07/'+f+'.md',a,b)
def src(f,a,b):return cut('app/src/main/java/ai/roleplay/ui/'+f+'.kt',a,b)
def n(a,b):return src('components/rendering/NativeComponents',a,b)
def d(a,b):return src('data/DataManageScreen',a,b)
def png():
    b=io.BytesIO();im=Image.new('RGB',(8,4));im.putpixel((0,0),(0,0,241));im.save(b,'PNG')
    assert Image.open(io.BytesIO(b.getvalue())).getpixel((0,0))==(0,0,241)
    return base64.b64encode(b.getvalue()).decode()
m='31-media-probes';q='15-disclosure-probes'
code=old(q,21,44)+old(m,53,55)+'''
import ai.roleplay.domain.runtime.ToolResult
import ai.roleplay.domain.runtime.RunStatus
import java.util.Base64
class R07ParcelTest {
'''+old(q,78,92)+old(m,127,135)+old('24-reviewer-probes',79,88)+'''
    private fun range(c:ComponentNode):String? {
'''+n(1073,1079)+'''        return rangeMeta
    }
    private fun backup(versions:List<MessageVersionEntity>,registry:FakeRegistryDao):JSONObject {
        val root=JSONObject()
'''+d(247,248)+d(269,277).replace('msgDao.allVersions()', 'versions')+d(488,504).replace('container.registryDao.', 'registry.')+'''        return JSONObject(root.toString())
    }
    private fun restore(root:JSONObject,registry:FakeRegistryDao):List<MessageVersionEntity> {
'''+d(540,545)+d(606,613)+d(872,890).replace('container.registryDao.','registry.')+'''        return versParsed
    }
'''+Path('../cases.txt').read_text().replace('@PNG@',png())
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07ParcelTest.kt')
assert not t.exists() or 'class R07ParcelTest' in t.read_text()
t.write_text(code)
~~~~~

## `cases.txt`

~~~~~kotlin
    private val png="@PNG@"
    private val data="data:image/png;base64,$png"
    private val a="https://a.invalid/rev/1"
    private val b="https://b.invalid/rev/2"
    private val q="只改时间，保留封面。"
    private val t=AgentReplyTarget("c","b","a","fixture")
    private val req=ChatRequest(listOf(ChatMessage("user",q)),"fixture")
    private fun store()=InMemoryMessageStore().apply {
        createConversation(ConversationRow("c","排期",ConversationMode.CHAT,"b"))
        createBranch(BranchRow("b","c","一",null,null,true))
    }
    private fun card(where:String?,extra:Boolean=false):String {
        val j=JSONObject().put("name","简报.md").put("size","23 MB").put("type","video")
            .put("desc","已保存").put("uri",where)
        if(extra)j.put("content","EXTRA-BRIEF")
        return "```file\n$j\n```"
    }
    private fun spec(text:String):FileSpec {
        val s=FoldParser.parse(text,"turn").single()
        check(s.kind==FoldParser.Kind.FILE)
        return checkNotNull(parseFileSpec(s.rawText))
    }
    @Test fun sameFace(){
        val x=spec(card(a));val y=spec(card(b));val z=spec(card(null))
        check(x!=y && x.copy(uri=null)==z && y.copy(uri=null)==z)
        check(fileIconFor(x)==fileIconFor(y) && fileIconFor(x)==fileIconFor(z))
        check(fileIconFor(x)!=fileIconFor(x.copy(type=null)))
        check(spec(card("pending" )).uri=="pending" && spec(card("   ")).uri==null)
        println("same ${x.name} ${fileIconFor(x).name} vs ${fileIconFor(x.copy(type=null)).name}")
    }
    @Test fun namesWithoutDestinations(){
        val source="""<filenavlist items='[{"name":"简报.md","uri":"$a"},{"name":"简报.md","uri":"$b"}]'/>"""
        val p=plan(source);check(p.fileNames==listOf("简报.md","简报.md"))
        check(p.original.a("items")!!.contains(a));check(p.original.a("items")!!.contains(b))
        val onlyRef=plan("""<filenavlist items='[{"ref":"BRIEF"}]'/>""").fileNames.single()
        check(onlyRef.contains("BRIEF") && onlyRef.contains("ref"))
    }
    @Test fun differentKindAndRange()=runBlocking {
        val reg=FakeRegistryDao(); val id=CitationRegistry.deriveCitationId("url","runA","stepA",0)!!
        val entry="""[{"name":"简报.md","kind":"url","uri":"$a"}]"""
        check(CitationRegistry(reg).register("c","runA","stepA","web_search",1,entry).citations==1)
        val text="<filecite ref='$id' line_range_start='12' line_range_end='3'/>"
        val s=store(); t.append(InsertDeleteUseCase(s),AgentReply(text,null))
        val h=history(s,reg); h.reload()
        val c=plan(h.window.value.messages.single().content).original
        val hit=h.window.value.lookup(c.a("ref")!!) as CitationOutcome.Found
        check(hit.entity.kind=="url" && hit.entity.name=="简报.md" && range(c)=="L12-3")
        check(range(plan("<filecite ref='$id' line_range_end='10'/>").original)==null)
        check(range(plan("<filecite ref='$id' line_range_start='尾页'/>").original)=="L尾页")
        check(h.window.value.lookup("no-such-id")==CitationOutcome.Missing)
    }
    @Test fun cardVsRaw()=runBlocking {
        val text=card(a,true);val s=store();t.append(InsertDeleteUseCase(s),AgentReply(text,null))
        val h=history(s,FakeRegistryDao());h.reload()
        check(h.window.value.messages.single().content==text && spec(text)==spec(card(a)))
        val md=ConversationExporter.buildMarkdown("排期",s.branchMessagesWithContent("b"),{null},0)
        check(text in md)
        val v=MessageVersionEntity("v","m",text,source="AI_GENERATION",parentVersionId=null)
        val restored=restore(backup(listOf(v),FakeRegistryDao()),FakeRegistryDao()).single()
        check(restored.content==text && spec(restored.content)==spec(text))
        val next=ContextBuilder(s).buildRequestMessages("c"); check(next.single().images.isEmpty())
        providers().forEach{it.generate(ChatRequest(next,"fixture"))}
        check(captured.size==4 && captured.all{"EXTRA-BRIEF" in it.toString()})
        println("extra ${captured.size} ${md.contains("EXTRA-BRIEF")}")
    }
    private val part="""{"inlineData":{"mimeType":"image/png","data":"$png"}}"""
    private fun gem(parts:String)="""{"candidates":[{"content":{"parts":[$parts]},"finishReason":"STOP"}]}"""
    private fun line(j:String)="data: $j\n\n"
    @Test fun onlyPixels()=runBlocking {
        val raw=gem(part);val s=store();val api=GeminiProvider(url,"unused",client(raw))
        var commits=0;var errors=0
        val r=runAgentReply(t,req,api,null,onFailure={errors++}){commits++;t.append(InsertDeleteUseCase(s),it)}
        check(r.status==RunStatus.SUCCESS && !r.hasCard && errors==0 && commits==0)
        check(ContextBuilder(s).buildRequestMessages("c").isEmpty())
        val db=FakeAgentRunDao(); val loop=AgentLoopOrchestrator(AgentRunUseCase(db),ToolExecutor {error("unexpected")})
        val p=GeminiProvider(url,"unused",client(line(raw)))
        val r2=runAgentReply(t,req,p,loop){error("should have no commit")}
        check(!r2.hasCard && db.allRuns().single().status=="success" && db.allSteps().single().status=="success")
        println("pixels ${r.status} ${r2.status} commits=$commits")
    }
    @Test fun mixedCopy()=runBlocking {
        val parts="""{"text":"第2"},$part,{"text":"0页"}"""
        val s=store();val api=GeminiProvider(url,"unused",client(gem(parts)))
        runAgentReply(t,req,api,null){t.append(InsertDeleteUseCase(s),it)}
        val h=history(s,FakeRegistryDao());h.reload();check(h.window.value.messages.single().content=="第20页")
        val next=ContextBuilder(s).buildRequestMessages("c");check(next.single().content=="第20页" && next.single().images.isEmpty())
        val mixed=GeminiProvider(url,"unused",client(line(gem(parts)))).stream(req){_,_->}
        check(mixed.content=="第20页" && mixed.reasoning.isEmpty() && mixed.toolCalls.isEmpty())
        val plain=GeminiProvider(url,"unused",client(gem("""{"text":"第20页"}"""))).generate(req)
        check(plain==mixed.content)
    }
    @Test fun responseSides(){
        val variants=listOf(
            """{"choices":[{"message":{"content":"校好","audio":{"data":"U0FNUExF"}}}]}""",
            """{"content":[{"type":"text","text":"校好"},{"type":"image","source":{"type":"base64","media_type":"image/png","data":"$png"}}]}""",
            gem("""{"text":"校好"},$part"""),
            """{"output":[{"type":"image_generation_call","result":"$png"},{"type":"message","content":[{"type":"output_text","text":"校好"}]}]}"""
        )
        val ps=listOf(OpenAiCompatProvider(url,"unused",client(variants[0])),AnthropicProvider(url,"unused",client(variants[1])),
            GeminiProvider(url,"unused",client(variants[2])),CodexResponsesProvider(url,"unused",client(variants[3])))
        check(ps.map{it.generateWithUsage(req).content}==List(4){"校好"})
    }
    @Test fun inlineVsMention(){
        fun run(msg:ChatMessage){captured.clear();providers().forEach{it.generate(ChatRequest(listOf(msg),"fixture"))};check(captured.size==4)}
        run(ChatMessage("user","$q 封面.png"));check(captured.none{png in it.toString()})
        run(ChatMessage("user",q,images=listOf(data)))
        val(o,a,g,c)=captured
        val payloads=listOf(o.first("messages").getJSONArray("content").getJSONObject(1).getJSONObject("image_url").getString("url").substringAfter(','),
            a.first("messages").getJSONArray("content").getJSONObject(1).getJSONObject("source").getString("data"),
            g.first("contents").getJSONArray("parts").getJSONObject(1).getJSONObject("inline_data").getString("data"),
            c.first("input").getJSONArray("content").getJSONObject(1).getString("image_url").substringAfter(','))
        val bytes=Base64.getDecoder().decode(png)
        check(payloads.all{Base64.getDecoder().decode(it).contentEquals(bytes)})
        println("inline ${bytes.size} bytes x${payloads.size}")
    }
    @Test fun mediaNames(){
        for(tag in listOf("AsyncVideo","async-video","asyncvideo","video","audio")){
            val src="<$tag ref='clip'/>";val seg=FoldParser.parse(src,"x").single()
            check(tag !in ComponentRegistry.specs && seg.rawText.trim()==src && seg.jsx==null)
            println("tag $tag ${seg.kind}")
        }
    }
    private fun textPart(x:String)=JSONObject().put("text",x).toString()
    @Test fun mediaBetweenWordsCreatesCard()=runBlocking {
        val text=card(a);val pos=text.indexOf("file")+2
        val left=text.substring(0,pos);val right=text.substring(pos)
        check(listOf(left,right).all{v->FoldParser.parse(v,"x").none{it.kind==FoldParser.Kind.FILE}})
        val body=gem(textPart(left)+","+part+","+textPart(right))
        val s=store();val api=GeminiProvider(url,"unused",client(body))
        runAgentReply(t,req,api,null){t.append(InsertDeleteUseCase(s),it)}
        val h=history(s,FakeRegistryDao());h.reload()
        val row=h.window.value.messages.single();check(row.content==text && spec(row.content).uri==a)
        val separated=left+"\n〔未读取图片〕\n"+right
        check(FoldParser.parse(separated,"x").none{it.kind==FoldParser.Kind.FILE})
    }
    private fun sequence(vararg replies:Pair<Int,String>)=OkHttpClient.Builder().addInterceptor { chain->
        val buf=Buffer();checkNotNull(chain.request().body).writeTo(buf)
        val (code,result)=replies[captured.size];captured+=JSONObject(buf.readUtf8())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
            .code(code).message("fixture").body(result.toResponseBody()).build()
    }.build()
    private fun provider(i:Int,cl:OkHttpClient,r:Int)=when(i){
        0->OpenAiCompatProvider(url,"unused",cl,maxRetries=r)
        1->AnthropicProvider(url,"unused",cl,maxRetries=r)
        2->GeminiProvider(url,"unused",cl,maxRetries=r)
        else->CodexResponsesProvider(url,"unused",cl,maxRetries=r)
    }
    private val marker="ONE-TURN-ONLY"
    private fun stage(withImage:Boolean):TurnMessages {
        val user=ChatMessage("user",q,sourceVersionId="v",images=if(withImage)listOf(data) else emptyList())
        return TurnMessages(listOf(user),TurnSearch("v",marker))
    }
    @Test fun attemptVsMessage(){
        val turn=stage(false);check(turn.request.single().requestOnly)
        for(i in 0..3){
            captured.clear();val p=provider(i,sequence(503 to "test",200 to success),1)
            check(p.generateWithUsage(ChatRequest(turn.request,"fixture")).content=="晚八点")
            check(captured.size==2 && captured.all{marker in it.toString()} && captured[0].similar(captured[1]))
        }
        check(turn.afterReply("晚八点").none{marker in it.content})
        check(turn.afterReply(marker).single{marker in it.content}.role=="assistant")
    }
    @Test fun repeatedInLoop()=runBlocking {
        val last=listOf(line("""{"choices":[{"delta":{"content":"好"}}]}"""),
            line("""{"type":"content_block_delta","delta":{"type":"text_delta","text":"好"}}"""),
            line(gem(textPart("好"))),line("""{"type":"response.output_text.delta","delta":"好"}"""))
        for(picture in listOf(false,true)) for(i in 0..3){
            val turn=stage(picture);val db=FakeAgentRunDao();captured.clear()
            val p=provider(i,sequence(200 to call(i,q="ordinary"),200 to last[i]),0)
            val loop=AgentLoopOrchestrator(AgentRunUseCase(db),ToolExecutor { ToolResult(it.id,"TOOL-FIXTURE") },redactSnapshots=false)
            val result=loop.runTurn("c","a",ChatRequest(turn.request,"fixture"),p)
            check(result.finalContent=="好" && result.toolCallCount==1 && captured.size==2)
            check(captured.all{marker in it.toString() && (png in it.toString())==picture})
            check("TOOL-FIXTURE" !in captured[0].toString() && "TOOL-FIXTURE" in captured[1].toString())
            check(db.allSteps().all{marker !in it.inputJson && png !in it.inputJson})
            check(turn.afterReply("好").first().images.isNotEmpty()==picture)
            println("loop $i picture=$picture ${captured.size}")
        }
    }
    @Test fun actualBytesNotDescription()=runBlocking {
        val file=card(a,true);val bytes="20:30\n".toByteArray();val disk=mutableMapOf(a to bytes)
        val s=store(); t.append(InsertDeleteUseCase(s),AgentReply(file,null))
        val h=history(s,FakeRegistryDao());h.reload()
        fun named()=spec(h.window.value.messages.single().content)
        fun read()=disk[named().uri]?.decodeToString()
        check(read()=="20:30\n");val first=named()
        disk[a]="20:00\n".toByteArray();h.reload();check(read()=="20:00\n" && first==named())
        disk.clear();h.reload();check(read()==null && first==named())
        val messages=ContextBuilder(s).buildRequestMessages("c");check(messages.single().content==file)
        check(messages.none{"20:30" in it.content || "20:00" in it.content})
    }
}
~~~~~

## `cue.cjs`

首测错误假设：`activeCues` 与左闭右开的编辑选区逐时相等。2.5、3、4.25 秒均被反证，未改业务或播放器。终版记录两个集合，另查三处前后各 1 毫秒、正反向跳转与换版。该断言描述本次浏览器行为，不规定其他播放器必须相同。一次只改字幕时间，静音字节未改。

~~~~~js
const assert=require('node:assert/strict'),{chromium}=require(process.env.PW);
// Generate a 6 s silent mono PCM WAV; neither speech nor a recording.
function silent(){
 const n=6*8000*2,b=Buffer.alloc(44+n);
 b.write('RIFF');b.writeUInt32LE(n+36,4);b.write('WAVEfmt ',8);
 b.writeUInt32LE(16,16);b.writeUInt16LE(1,20);b.writeUInt16LE(1,22);
 b.writeUInt32LE(8000,24);b.writeUInt32LE(16000,28);b.writeUInt16LE(2,32);
 b.writeUInt16LE(16,34);b.write('data',36);b.writeUInt32LE(n,40);return b.toString('base64');
}
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try {
  const page=await browser.newPage({offline:true,deviceScaleFactor:2});let net=0;
  page.on('request',r=>{if(/^https?:/.test(r.url()))net++});
  console.log(browser.version());
  const result=await page.evaluate(async b64=>{
   const audio=document.createElement('audio');document.body.append(audio);
   const loaded=new Promise((ok,bad)=>{audio.onloadedmetadata=ok;audio.onerror=()=>bad(Error('audio'))});
   const blob=new Blob([Uint8Array.from(atob(b64),x=>x.charCodeAt(0))],{type:'audio/wav'});
   const url=URL.createObjectURL(blob);audio.src=url;await loaded;
   const t=audio.addTextTrack('captions','更正','zh');t.mode='hidden';
   const lines=[[1,2.5,'原话','八点开场'],[2.25,3,'改口','不'],[3,4.25,'新话','是八点半']];
   function set(shift){
    for(const c of [...t.cues])t.removeCue(c);
    for(const [a,b,id,x] of lines){const c=new VTTCue(a+shift,b+shift,x);c.id=id;t.addCue(c)}
   }
   async function seek(x){
    const done=new Promise(ok=>{audio.onseeked=ok});audio.currentTime=x;await done;
    const now=audio.currentTime;
    return [now,[...t.activeCues].map(c=>c.id),[...t.cues].filter(c=>c.startTime<=now && now<c.endTime).map(c=>c.id)];
   }
   set(0);const out=[],rev=[],times=[0.5,1.5,2.375,2.499,2.5,2.501,2.75,2.999,3,3.001,3.5,4.249,4.25,4.251];
   for(const x of times)out.push(await seek(x));
   await seek(5);for(const x of times.reverse())rev.unshift(await seek(x));
   set(1);const old=await seek(3.5),mapped=await seek(4.5);
   URL.revokeObjectURL(url);return {len:audio.duration,out,rev,old,mapped};
  },silent());
  console.log(JSON.stringify(result),'http',net);assert.equal(net,0);assert.equal(result.len,6);
  assert.deepEqual(result.out,result.rev);
  const diff=result.out.filter(([x,a,b])=>a.join()!=b.join()).map(([x])=>x);
  console.log('boundary',diff);assert.deepEqual(diff,[2.5,3,4.25]);
  assert.deepEqual(result.out[2][1],['原话','改口']);assert.deepEqual(result.out[8][1],['改口','新话']);
  assert.deepEqual(result.old[1],['原话','改口']);assert.deepEqual(result.old[2],['改口']);
  assert.deepEqual(result.mapped[1],['新话']);
 } finally {await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
~~~~~

## `copy.py.txt`

只对照稿件保留策略。测试数据只在独立临时目录中，路径、版本、父子与形状固定；不自动保留透明度。显式白底转 RGB 只代表这一种交付规格。

~~~~~python
from PIL import Image,PngImagePlugin
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
import sqlite3

def encode(pic,note=None):
    b=BytesIO();meta=PngImagePlugin.PngInfo()
    if note:meta.add_text('note',note)
    pic.save(b,'PNG',pnginfo=meta)
    return b.getvalue()

def pixels(raw):
    with Image.open(BytesIO(raw)) as im:
        im.load();return im.copy()

def on_white(im):
    paper=Image.new('RGBA',im.size,'white');paper.alpha_composite(im)
    return paper.convert('RGB')

def plate(im):
    # Reconstruct only approved RGB pixels on paper, not original alpha or notes.
    col=on_white(im);return encode(Image.frombytes('RGB',col.size,col.tobytes()))

original=Image.new('RGBA',(8,4),'white')
original.putpixel((0,0),(11,12,13,255));original.putpixel((2,0),(17,33,49,0))
original.putpixel((3,2),(0,80,210,255));original.putpixel((7,2),(239,88,7,255))
raw=encode(original,'SYNTH-NOTE');src=pixels(raw)
frame=(2,0,6,4);cut=src.crop(frame);naive=encode(cut);ink=plate(cut)
assert 'SYNTH-NOTE'==src.info['note'] and 'note' not in pixels(ink).info
assert pixels(naive).getpixel((0,0))==(17,33,49,0)
assert pixels(ink).getpixel((0,0))==(255,255,255)
assert on_white(pixels(naive)).tobytes()==pixels(ink).tobytes()
print('bytes',len(raw),len(naive),len(ink),'white proof equal')

# Three storage choices. Lookup, handoff and revision numbers are deliberately explicit.
with TemporaryDirectory() as d:
    for mode in ['link','full','cut']:
        path=Path(d)/mode
        con=sqlite3.connect(path)
        con.execute('create table rev(v integer primary key,old integer,body text,ref text,img blob)')
        text='读书夜 · 20:30';parent='A/v2/s9';supplier={parent:raw}
        data={'link':None,'full':raw,'cut':ink}[mode]
        con.execute('insert into rev values(1,null,?,?,?)',(text,parent if mode=='link' else None,data))
        con.commit();con.close()
        # Retire original; same name elsewhere is not a replacement.
        supplier={"B/v2/s9":encode(Image.new('RGBA',(8,4),'red'))}
        con=sqlite3.connect(path);row=con.execute('select * from rev where v=1').fetchone()
        v,_,body,ref,img=row;available=img or supplier.get(ref)
        complete=widens=with_note=False
        if available:
            p=pixels(available);wide=p.width>4;with_note='note' in p.info
            thumb=plate(p.crop(frame)) if wide else available
            complete=pixels(thumb).tobytes()==pixels(ink).tobytes()
            widens=wide and p.crop((0,0,6,4)).getpixel((0,0))==(11,12,13,255)
        con.execute('insert into rev values(2,1,?,?,?)',(body.replace('读书夜','周五读书夜'),ref,img))
        con.commit();con.close();con=sqlite3.connect(path)
        old,new=con.execute('select * from rev order by v').fetchall();con.close()
        assert old==row and new[1]==old[0] and new[2]!=old[2] and old[3:]==new[3:]
        print(mode,'same cover',complete,'extend left',widens,'note',with_note,'edit body',True)
        assert (complete,widens,with_note)=={'link':(False,False,False),'full':(True,True,True),'cut':(True,False,False)}[mode]
~~~~~

```text
bytes 131 93 87 white proof equal
link same cover False extend left False note False edit body True
full same cover True extend left True note True edit body True
cut same cover True extend left False note False edit body True
```

## `proof.cjs`

只测所用中文与几何，不作 Android / 审美外推。图为 128×64 与 64 方格占位而非实图。初轮的横向色块为百分比宽，未测试逐项文案和末句对齐。终版每行依次为宽、高、字号倍数、正文净高、五种三段跨度，最后五组布尔值分别为首屏三段全见、末元素全见、滚到底更正全见、滚到底首段全见、直接对齐更正末边后更正全见。前四列方案尾元素为说明，末列无单独说明、末元素为更正段。不可把滚动后全见计作首屏可见。

~~~~~js
const assert=require('node:assert/strict'),{chromium}=require(process.env.PW);
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try {
  const p=await browser.newPage({offline:true,deviceScaleFactor:2});let net=0;
  p.on('request',()=>net++);console.log(browser.version());
  await p.setContent(`<!doctype html><html lang="zh-CN"><style>
   *{box-sizing:border-box}body{margin:0;font:1rem/1.5 sans-serif;color:#191b1c;background:#faf9f4;
    overflow-wrap:anywhere;display:grid;height:100dvh;grid-template-rows:auto minmax(0,1fr) auto}
   header,footer{padding:8px 16px;background:#ebeee7}main{overflow:auto;padding:0 16px;overflow-anchor:none}
   section{padding:8px 0;border-block-end:1px solid #898a83}em{font-style:normal;font-size:.875rem}
   b{display:block;color:#25432e}article{padding:8px 0}aside{font-size:.875rem;margin:12px 0}
   button{font:inherit;min-height:48px;min-width:48px;width:100%;padding:0 4px}
   .image{height:64px;width:128px;margin-inline:auto;background:linear-gradient(to right,#edece7 25%,#3e616c 25% 75%,#edece7 75%)}
   .paper .image{background:#3e616c;width:64px}
  </style><header>甲站 · 核对一份请求</header><main></main><footer><button>返回修改</button></footer></html>`);
  for(const [w,h,z] of [[320,568,1],[360,640,1],[390,760,1],[430,900,1],[360,640,1.5],[320,568,2],[390,340,1],[320,320,2]]){
   await p.setViewportSize({width:w,height:h});
   const r=await p.evaluate(z=>{
    document.documentElement.style.fontSize=z+'rem';const main=document.querySelector('main');
    const rect=x=>x.getBoundingClientRect(),view=x=>rect(x).top-rect(main).top;
    const inside=x=>view(x)>=-1 && view(x)+rect(x).height<=main.clientHeight+1;
    function run(paper,space,local=false){
     const gap='<article>场次、楼层和接待名单另行核实。不要改动人名。</article>'.repeat(space);
     main.className=paper?'paper':'';
     const first='<section><em>简报 · 第二段</em><b>周五读书夜，八点开场。</b></section>';
     const middle='<section><em>海报 · 正中方图</em><div class="image"></div></section>';
     const last='<section><em>更正 · 转写</em><b>不，是八点半。</b></section>';
     main.innerHTML=local?first.replace('第二段','只取第二段')+middle.replace('正中方图','只取正中方图')+last.replace('转写','转写，不带原声'):
      first+(paper?'':gap)+middle+(paper?'':gap)+last+'<aside>不带全文、图外两边和原声。</aside>';
     main.scrollTop=0;const parts=[...main.querySelectorAll('section')];
     const height=main.clientHeight,all=parts.every(inside),foot=inside(main.lastChild);
     const span=Math.ceil(view(parts[2])+rect(parts[2]).height);
     main.scrollTop=main.scrollHeight;
     const tail=inside(parts[2]),top=inside(parts[0]),excess=Math.max(0,span-height);
     if(main.scrollWidth>main.clientWidth+1||document.body.scrollWidth>innerWidth+1||height<=0||rect(document.querySelector('button')).height<48)throw Error('bounds');
     parts[2].scrollIntoView({block:'end'});
     return {height,span,all,foot,tail,top,excess,aligned:inside(parts[2])};
    }
    return [run(false,0),run(false,1),run(false,4),run(true,4),run(true,4,true)];
   },z);
   assert.deepEqual(r[0],r[3]);console.log(w,h,z,r[0].height,r.map(x=>x.span).join('/'),
      r.map(x=>[x.all,x.foot,x.tail,x.top,x.aligned].map(Number).join('')).join('/'));
  }
  console.log('net',net);assert.equal(net,0);
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
~~~~~

```text
159.0.8154.6
320 568 1 464 235/363/747/235/235 11111/11111/00101/11111/11111
360 640 1 536 235/363/747/235/235 11111/11111/00101/11111/11111
390 760 1 656 235/315/555/235/235 11111/11111/11111/11111/11111
430 900 1 796 235/315/555/235/235 11111/11111/11111/11111/11111
360 640 1.5 524 295/471/999/295/295 11111/11101/00101/11111/11111
320 568 2 436 403/723/1683/403/403 10101/00101/00101/10101/11111
390 340 1 236 235/315/555/235/235 10101/00101/00101/10101/11111
320 320 2 188 403/723/1683/403/403 00001/00001/00001/00001/00101
net 0
```
