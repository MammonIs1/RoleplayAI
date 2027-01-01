# 配图实验复现：同一张图和同一次使用不是一回事

[结论与适用范围](30-media.md)。基线 `e012732`，业务同 `6228b71`。仅对隔离归档、虚构会话和合成素材。用例主要断言反例成立，绿不代表产品修好。未动仓库代码、设备、原有配置、用户数据或外部媒体。

## 运行

用已就绪的 Android SDK、离线 Gradle 依赖和 Python 3 + Pillow（本次 13.0.0）。下方四段分别按标题存入 `$d`，不放进 `$d/src`，不要把生成器用于真实检出。行号依赖冻结版，包括 [15](15-disclosure-probes.md) 的 import 和四适配器拦截脚手架，换版先重读核对。可自行改 `sdk.dir` 为本机 SDK 位置。

```sh
set -eo pipefail
d=$(mktemp -d) && mkdir "$d/src"
git archive e012732 | tar -x -C "$d/src"
# 在 $d 放下列四个文件
cd "$d/src"
printf 'sdk.dir=/root/android-sdk\n' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
python3 ../make.py
python3 ../links.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests 'ai.roleplay.ui.chat.R07MediaTest'
python3 ../proof.py
```

## 读数限制

- `make.py` 取 `RichMarkdown` 的目标查找和采样循环、`NativeComponents` 的 data 分支、组项收集和缩放模式、`ChatScreen` 的日期和索引算式、`DataManageScreen` 的版本/引用/绑定三组 JSON 段。**不是**调用 Android View、组合、实际解码、流式网络、系统授权、压缩器或整库导入。使用已解析的 GFM、组件解析与展开、Compose 的纯缩放/居中算法、编辑用例、上下文、多协议构造、内存消息库和登记 DAO、ChatHistory、Markdown 分享。`single` 只投影能得到地址与说明的两条成功分支；`null` 不区分界面占位的各种文案。`strip` 不加加载或翻页行，模拟尾项，测试时间是虚构的相邻两日。
- 8×4 的两张 PNG 仅左上角不同，Pillow 自制并重读。JVM `color` 比较完整字节，不调 Android 位图 API。`oneAddressTwoByteSets` 用内存表人为切换同址内容，不代表实际缓存失效顺序。`newNamesAtSameDestination` 用独占临时目录和已生成 PNG 写入，结束清理，仅覆盖旧版文件函数；不代表 Android 真实可写性。`citationRemovedDuringRead` 仅清内存假登记，故意留旧快照作对照，不模拟删除真实会话或 Room 通知。
- 请求在 OkHttp 应用层拦截，合成主机，直接返回假答、无 `proceed`；配图历史来自 `ContextBuilder`，人为加前后 user 以观察协议文本字段，不含 UI 发起、预算裁剪、模型识图或在线协议验收。没有经过网络加载任何图。
- `links.py` 第一部分核生成 DAO 两条 SQL 与 v14，仅在宿主空内存库操作 `citations`，假设指定的长标识同前缀；第二部分是**另一个设计假设**，预先给定正确目标，枚举失效事件，不是生产实现或实际并发发生率。
- `proof.py` 手工标两块矩形，底部四分之一只给题字。用整型画布与最近邻模拟图层，在**缩放后、裁切前**量两块，再合成裁切并清空题字带，用两种唯一灰度的像素数交叉验算。未测圆角、色域、滤镜、画质、实际阅读、真实图片识别或人类审美。采样表假设向上取整、每像素四字节，未申请同尺寸位图。

## `make.py`

~~~~~python
from pathlib import Path
from PIL import Image
import io,base64
def png(color):
    b=io.BytesIO(); im=Image.new('RGB',(8,4)); im.putpixel((0,0),color); im.save(b,'PNG')
    assert Image.open(io.BytesIO(b.getvalue())).getpixel((0,0))==color
    return base64.b64encode(b.getvalue()).decode()
assert not Path('.git').exists()
def cut(f,a,b):
    p=Path(f); lines=p.read_text().splitlines(True)
    return ''.join(lines[a-1:b])
def ui(f,a,b):return cut('app/src/main/java/ai/roleplay/ui/'+f+'.kt',a,b)
def n(a,b):return ui('components/rendering/NativeComponents',a,b)
def r(a,b):return ui('components/rendering/RichMarkdown',a,b)
def d(a,b):return ui('data/DataManageScreen',a,b)
def c(a,b):return ui('chat/ChatScreen',a,b)
def old(a,b):return cut('docs/research/review07/15-disclosure-probes.md',a,b)
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07MediaTest.kt')
code=old(21,44)+'''
import ai.roleplay.domain.rendering.*
import ai.roleplay.domain.rendering.ExpandedNode.Element
import ai.roleplay.ui.components.rendering.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.*
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.IElementType
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import java.io.*
import java.util.Base64

class R07MediaTest {
'''+old(78,92)+r(307,314)+'''
    private fun sample(w:Int,h:Int):Int {
'''+r(325,326)+'''        return sample
    }
    private fun inline(url:String):ByteArray {
'''+n(1251,1258)+'''        error("inline only")
    }
    private fun group(c:Element):List<ComponentNode> {
'''+n(636,646)+'''        return items
    }
    private fun draw(fit:String?,cellMode:Boolean):ContentScale {
'''+n(590,595)+'''        return contentScale
    }
    private fun strip(messages:List<ChatUiMessage>,streamingVisible:Boolean=false,
        runningAgents:Boolean=false,speaking:String?=null):Pair<Int,List<Any>> {
'''+c(1567,1567)+c(1647,1653)+'''        if (streamingVisible) out.add("streaming")
        if (runningAgents && speaking!=null) out.add("speaking")
        return itemCount-1 to out
    }
    private fun backup(versions:List<MessageVersionEntity>, registry:FakeRegistryDao):JSONObject {
        val root = JSONObject()
'''+d(247,248)+d(269,277).replace('msgDao.allVersions()', 'versions')+d(488,504).replace('container.registryDao.', 'registry.')+'''        return JSONObject(root.toString())
    }
    private fun restore(root:JSONObject,registry:FakeRegistryDao):List<MessageVersionEntity> {
'''+d(540,545)+d(606,613)+d(872,890).replace('container.registryDao.','registry.')+'''        return versParsed
    }
'''+Path('../cases.txt').read_text().replace('@R@',png((255,0,0))).replace('@G@',png((0,255,0)))
assert not t.exists() or 'class R07MediaTest' in t.read_text()
t.write_text(code)
~~~~~

## `cases.txt`

~~~~~kotlin
    private val u="https://unit.invalid/print/harbor.png"
    private val v="https://unit.invalid/b/harbor.png"
    private val r1="common-A-001"
    private val s1="screen-A-001"
    private val key=CitationRegistry.deriveCitationId("image",r1,s1,0)!!
    private val one="<async-image ref='$key' alt='左边是红灯'/>"
    private fun put(g:FakeRegistryDao, cid:String="c", src:String=u,
        run:String=r1, step:String=s1, kind:String="image"):String {
        val j=JSONArray().put(JSONObject().put("name","港口").put("kind",kind)
            .put("uri",src).put("pageUrl","https://unit.invalid/story"))
        check(CitationRegistry(g){1L}.register(cid,run,step,"image_search",1,j.toString()).citations==1)
        return CitationRegistry.deriveCitationId(kind,run,step,0)!!
    }
    private fun story(body:String=one)=InMemoryMessageStore().apply {
        createConversation(ConversationRow("c","排稿",ConversationMode.CHAT,"A"))
        createBranch(BranchRow("A","c","主稿",null,null,true))
        createBranch(BranchRow("B","c","主稿","A",null,false))
        listOf("简报","海报").forEach { name->
            createMessage(MessageRow(name,"c",null,SpeakerType.AGENT))
            createVersion(MessageVersionRow(name+"0",name,body,VersionSource.AI_GENERATION,null,createdAt=864000000L))
            listOf("A","B").forEach { appendToBranch(it,name,name+"0") }
        }
    }
    private fun history(s:InMemoryMessageStore,g:FakeRegistryDao)=ChatHistory("c",s,g,{
        ChatUiMessage(it.messageId,it.content!!,false,SpeakerType.AGENT,
            messageId=it.messageId,versionId=it.versionId,time=it.createdAt!!)
    })
    private fun plan(source:String):Element {
        val b=FoldParser.parse(source,"proof").single().jsx as JsxBlock.Parsed
        return (expandJsx(listOf(b)).getValue(b) as JsxPlan.Ready).roots.single() as Element
    }
    private fun ComponentNode.a(x:String)=staticText(attrs[x])
    // Only the successful source and description branches, not Compose calls.
    private fun single(c:ComponentNode,w:ChatWindow?):Pair<String,String>? {
        c.a("src")?.let{return it to (c.a("alt")?:"图片")}
        val e=(w?.lookup(c.a("ref")?:return null) as? CitationOutcome.Found)?.entity?:return null
        return e.uri?.takeIf{it.isNotBlank()}?.let{it to e.name}
    }
    private fun bento(x:String)=plan("<async-image-group layout='bento-four'>$x</async-image-group>")
    private fun destination(s:String):String? {
        val seg=FoldParser.parse(s,"m")
        val md=MarkdownRun(seg).text
        val tree=MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(md)
        val node=checkNotNull(tree.findDescendant(MarkdownElementTypes.IMAGE))
        fun shape(n:ASTNode):String=n.type.toString()+n.children.joinToString(",","(",")"){shape(it)}
        if("data:" !in s) println("syntax ${seg.map{it.kind}} ${md==s} ${shape(node)}")
        return node.findDescendant(MarkdownElementTypes.LINK_DESTINATION)?.getTextInNode(md)?.toString()
    }
    @Test fun moveToGroup()=runBlocking {
        val g=FakeRegistryDao();put(g);val h=history(story(one),g); h.reload()
        val w=h.window.value
        val n=plan(one).original
        check(n.a("alt")=="左边是红灯" && single(n,w)==(u to "港口"))
        check(single(n,null)==null)
        val child=group(bento(one)).single()
        check(child.a("ref")==key && (child.a("src")?:"")=="")
        check(CitationRefs.extract(listOf(one))==setOf(key))
        check(bodyReferences(FoldParser.parse(one,"p")).ids.isEmpty())
        val refs=bodyReferences(FoldParser.parse("[ref:$key]","p"))
        check(sourceCards(refs,w::lookup).single().url==u)
    }
    @Test fun sourceChoice()=runBlocking {
        val g=FakeRegistryDao();put(g);val h=history(story(),g);h.reload()
        val w=h.window.value
        val all=plan("<async-image ref='$key' query='渡口' src='$v'/>").original
        check(all.a("query")=="渡口" && all.a("ref")==key && all.a("alt")==null)
        check(single(all,w)==(v to "图片") && single(all,null)==single(all,w))
        val linked=plan("<async-image src={hero} ref='$key'/>").original
        check(linked.attrs["src"] is JsxAttrValue.Expr && single(linked,w)==(u to "港口"))
        check(single(plan("<async-image query='灯'/>").original,w)==null)
    }
    @Test fun kindAndDestination()=runBlocking {
        val g=FakeRegistryDao();val other=put(g,kind="url")
        val text=one.replace(key,other);val h=history(story(text),g);h.reload()
        check(g.getCitation(other)?.kind=="url")
        check(single(plan(text).original,h.window.value)?.first==u)
    }
    @Test fun groupPositions() {
        val first="<async-image src='$u' alt='甲'/>"
        val second="<async-image src='$v' alt='乙'/>"
        val mixed=bento("<carousel-item>$first$second</carousel-item><text>港口说明</text>$first")
        check(mixed.children.size==3 && group(mixed).map{it.a("src")}==listOf(u,u))
        val many=group(bento(first.repeat(7)))
        check(many.size==7 && many.chunked(2).size==4)
        val repeated=bento("{#each [1,2] as i}$first{/each}")
        check(repeated.children.filterIsInstance<Element>().map{it.eachPath}.distinct().size==2)
        check(group(repeated).distinct().size==1)
    }
    @Test fun markdownImages() {
        check(destination("![左边是红灯]($u)")==u)
        check(destination("![红灯][港口]\n\n[港口]: $u")==null)
        val angle=destination("![港口](<$u>)")
        check(angle==null)
        check(destination("![换一个说明]($u)")==u)
    }
    @Test fun sameNameDifferentPlace()=runBlocking {
        val g=FakeRegistryDao();put(g);val next=put(g,src=v,step="screen-B-002")
        val s=story("$one\n$one");val h=history(s,g);h.reload()
        val before=h.window.value
        val changed=before.messages.first().content.replaceFirst(key,next)
        val e=EditMessageUseCase(s){"简报1"}.saveEdit("c","简报",changed)
        h.reload();val after=h.window.value
        fun urls(w:ChatWindow)=w.messages.map{msg->msg.content.lines().map{single(plan(it).original,w)}}
        val a=u to "港口";val b=v to "港口"
        check(urls(before)==List(2){listOf(a,a)} && urls(after)==listOf(listOf(b,a),listOf(a,a)))
        check(e.parentVersionId=="简报0" && e.source==VersionSource.USER_EDIT)
        check(s.getVersion("简报0")!!.content==before.messages.first().content)
        s.setActiveBranch("c","B");h.reload();check(urls(h.window.value)==urls(before))
        check(after.messages.first().versionId!="简报0")
    }
    @Test fun samePrefixNewPicture()=runBlocking {
        val g=FakeRegistryDao();put(g);val s=story();val h=history(s,g);h.reload()
        val before=h.window.value
        check(put(g,src=v,run="common-A-002",step="screen-A-002")==key)
        h.refreshCitations();val after=h.window.value
        check(before.messages==after.messages && g.bindings.size==2 && g.citations.size==1)
        check(before.messages.all{single(plan(it.content).original,before)?.first==u})
        check(after.messages.all{single(plan(it.content).original,after)?.first==v})
        check(put(g,"d",v,"common-A-003","screen-A-003")==key)
        h.refreshCitations();check(h.window.value.lookup(key) is CitationOutcome.Missing)
        check(single(plan(one).original,before)?.first==u)
    }
    @Test fun oneAddressTwoByteSets()=runBlocking {
        val g=FakeRegistryDao();put(g);val h=history(story(),g);h.reload()
        val w=h.window.value
        val files=mutableMapOf(u to png(0xff0000))
        fun read()=w.messages.map{files[single(plan(it.content).original,w)!!.first]?.let(::color)}
        check(read()==listOf(0xff0000,0xff0000));files[u]=png(0x00ff00)
        check(read()==listOf(0x00ff00,0x00ff00));files.clear();check(read()==listOf(null,null))
        check(w.lookup(key) is CitationOutcome.Found)
    }
    private val pics=mapOf(0xff0000 to "@R@",0x00ff00 to "@G@")
    private fun png(rgb:Int)=Base64.getDecoder().decode(pics.getValue(rgb))
    private fun color(b:ByteArray)=pics.entries.single{it.value==Base64.getEncoder().encodeToString(b)}.key
    private fun data(rgb:Int=0xff0000)="data:image/png;base64,"+Base64.getEncoder().encodeToString(png(rgb))
    @Test fun backupVsShare() {
        val g=FakeRegistryDao();put(g);val img=data()
        val raw=listOf(one,"![灯]($u)","![灯]($img)")
        val vers=raw.mapIndexed{i,t->MessageVersionEntity("v$i","m$i",t,source="AI_GENERATION",parentVersionId=null)}
        val root=backup(vers,g);val after=FakeRegistryDao()
        check(restore(root,after)==vers && after.allCitations()==g.allCitations() && after.allBindings()==g.allBindings())
        check(color(inline(destination(vers.last().content)!!))==0xff0000)
        fun share(t:String)=ConversationExporter.buildMarkdown("简报",story(t).branchMessagesWithContent("A"),{null},0)
        check(key in share(one) && u !in share(one))
        check(u in share(raw[1]) && img !in share(raw[1]) && img in share(raw[2]))
    }
    @Test fun imageAsTextAcrossAdapters() {
        val img=data();val raw="$one\n![灯]($img)\n![海报]($u)";val s=story(raw)
        val h=ContextBuilder(s).buildRequestMessages("c")
        check(h.all{it.role=="assistant" && it.content==raw && it.images.isEmpty()})
        val req=ChatRequest(listOf(ChatMessage("user","配图"))+h+ChatMessage("user","只换第一张"),"m")
        providers().forEach{it.generate(req)}
        val(o,a,g,c)=captured
        val out=listOf(o.getJSONArray("messages").getJSONObject(1).getString("content"),
            a.getJSONArray("messages").getJSONObject(1).first("content").getString("text"),
            g.getJSONArray("contents").getJSONObject(1).first("parts").getString("text"),
            c.getJSONArray("input").getJSONObject(1).first("content").getString("text"))
        check(out.all{raw in it});check(captured.size==4)
    }
    @Test fun inlineEncoding() {
        val uri=data();val alt=uri.replace("image/png","image/jpeg")
        check(color(inline(uri))==0xff0000 && inline(uri).contentEquals(inline(alt)))
        check(ImageSupport.parseDataUrl(alt)?.first=="image/jpeg")
        val plain="data:image/png,raw"
        check(inline(plain).isEmpty() && ImageSupport.parseDataUrl(plain)?.second=="raw")
    }
    @Test fun groupCrop() {
        val f=draw("contain",false);val c=draw("contain",true);check(c===ContentScale.Crop && f===ContentScale.Fit)
        val src=Size(800f,400f);val dst=Size(200f,200f)
        fun bounds(s:ContentScale):List<Int>{
            val k=s.computeScaleFactor(src,dst);val wh=IntSize((800*k.scaleX).toInt(),(400*k.scaleY).toInt())
            val o=Alignment.Center.align(wh,IntSize(200,200),LayoutDirection.Ltr)
            return listOf(o.x,o.y,o.x+wh.width,o.y+wh.height)
        }
        check(bounds(c)==listOf(-100,0,300,200) && bounds(f)==listOf(0,50,200,150))
        check(draw("fill",true)===c && draw("none",true)===c)
    }
    @Test fun sampleBoundaries(){
        val cases=listOf(2039 to 4095,2040 to 4095,2039 to 4096,4080 to 4096,8000 to 4000,1020 to 2048)
        check(cases.map{sample(it.first,it.second)}==listOf(1,2,2,4,4,1))
    }
    @Test fun repeatedUseIsNotRepeatedText(){
        val body="{#each [1,2] as i}<async-image src='$u'/>{/each}"
        val before=group(bento(body));val after=group(bento(body.replaceFirst(u,v)))
        check(before.map{it.a("src")}==listOf(u,u) && after.map{it.a("src")}==listOf(v,v))
        check(before[0]===before[1])
    }
    @Test fun newNamesAtSameDestination(){
        val dir=kotlin.io.path.createTempDirectory("proof-only-").toFile()
        try {
            fun publish(rgb:Int)=File(checkNotNull(writePng({}, { privatePng(dir,"port.png") }) {
                it.write(png(rgb));true
            }))
            val a=publish(0xff0000); val b=publish(0x00ff00)
            check(a.name=="port.png" && b.name=="port (1).png")
            check(color(a.readBytes())==0xff0000 && color(b.readBytes())==0x00ff00)
            check(writePng({}, {privatePng(dir,"port.png")}){it.write(png(0x00ff00));false}==null)
            check(dir.list()!!.toSet()==setOf(a.name,b.name))
        } finally { dir.deleteRecursively() }
    }
    @Test fun oldNamesAndNewBranch()=runBlocking {
        val g=FakeRegistryDao();put(g);val k=put(g,src=v,step="screen-B-002")
        val s=story();val h=history(s,g);h.reload();val onA=h.window.value
        s.setActiveBranch("c","B")
        val changed=EditMessageUseCase(s){"B1"}.saveEdit("c","简报",one.replace(key,k))
        h.reload();val onB=h.window.value
        check(changed.source==VersionSource.USER_EDIT && changed.metadataJson=="{}")
        check(onA.messages.first().versionId=="简报0" && onB.messages.first().versionId=="B1")
        check(onA.lookup(k) is CitationOutcome.Found && onB.lookup(key) is CitationOutcome.Found)
        check(s.branchMessagesWithContent("A").all{it.content==one})
        check(ContextBuilder(s).buildRequestMessages("c").first().content==one.replace(key,k))
    }
    @Test fun citationRemovedDuringRead()=runBlocking {
        val g=FakeRegistryDao();put(g);val h=history(story(),g);h.reload()
        val w=h.window.value;val n=plan(one).original
        g.deleteCitationsOfConversation("c"); h.refreshCitations()
        check(single(n,h.window.value)==null && single(n,w)?.first==u)
        check(single(plan("<async-image src='$u'/>" ).original,h.window.value)?.first==u)
    }
    @Test fun tallAnswerReturnIndices(){
        val same=List(4){ChatUiMessage("m$it","稿",false,SpeakerType.AGENT,time=864000000L)}
        val edited=same.mapIndexed{i,x->if(i==1)x.copy(time=864000000L+86400000) else x}
        val (a,x)=strip(same);val (b,y)=strip(edited);val (t,z)=strip(edited,true)
        check(a==3 && x.lastIndex==4 && x[a]==same[2]);check(b==3 && y.lastIndex==6 && y[b]==edited[1])
        check(y.first()==y[4] && t==4 && z[t]==y.first() && z.last()=="streaming")
    }
}
~~~~~

## `links.py`

~~~~~python
import json,sqlite3,itertools
from pathlib import Path
schema=json.loads(Path('app/schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']['entities']
assert len(schema)==31
sql=Path('app/build/generated/ksp/debug/java/ai/roleplay/data/db/dao/RegistryDao_Impl.java').read_text()
put='INSERT OR REPLACE INTO `citations` (`id`,`conversationId`,`runId`,`stepId`,`kind`,`name`,`uri`,`mimeType`,`sizeBytes`,`metadataJson`,`createdAt`) VALUES (?,?,?,?,?,?,?,?,?,?,?)'
read='SELECT * FROM citations WHERE conversationId = ? ORDER BY createdAt DESC LIMIT ?'
assert put in sql and read in sql
db=sqlite3.connect(':memory:',isolation_level=None)
cs=next(e for e in schema if e['tableName']=='citations')
db.execute(cs['createSql'].replace('${TABLE_NAME}','citations'))
for i in cs['indices']:db.execute(i['createSql'].replace('${TABLE_NAME}','citations'))
def rows():return {r[0]:r[6] for r in db.execute(read,('c',2000))}
for seq,cid,expected in [(1,'c','a'),(2,'c','b'),(3,'d',None)]:
    run,step=f'common-A-{seq:03}',f'screen-A-{seq:03}'
    key=f'image-{run[:8]}-{step[:8]}-0'
    db.execute(put,(key,cid,run,step,'image','港口',chr(96+seq),None,None,None,seq))
    assert rows().get(key)==expected and db.execute('select count(*) from citations').fetchone()==(1,)
print('v14',key,'a -> b -> missing')
db.close()

# Separate design model, not the application or a DB migration.
# All uses of the same source. Two indistinguishable titles in each project;
# only second picture in the first brief is the target. Names never used as IDs.
uses=tuple(itertools.product(range(2),range(2),range(2))) # project,work,place
target=(0,0,1)
assert [sum(1 for u in uses if u[:i]==target[:i]) for i in range(4)]==[8,4,2,1]
assert next(u for u in uses if u[:2]==target[:2])!=target
# Stable local IDs but expected revision, policy and user context may move.
# A guard on project+work+place alone would accept all 128. Only one permits both actions here.
from collections import Counter
out=Counter()
for dirty in itertools.product([False,True],repeat=7):
    work,picture,branch,placement,grant,selection,readLost=dirty
    # A branch change cancels this operation, not the independent work itself.
    # A user's new selection must not be stolen even after a valid save.
    mayApply=not (work or picture or branch or placement or grant or readLost)
    canReturn=not (work or branch or selection or readLost)
    out[mayApply,canReturn]+=1
    base={u:'a' for u in uses}; after=base.copy()
    if mayApply:after[target]='b'
    assert [u for u in uses if base[u]!=after[u]]==([target] if mayApply else [])
    assert all(base[u]=='a' for u in uses)
assert out==Counter({(True,True):1,(True,False):1,(False,True):7,(False,False):119})
print('design',out)
~~~~~

## `proof.py`

~~~~~python
# Synthetic, axis-aligned, hand-tagged regions. No image input or output files.
from PIL import Image,ImageDraw
from collections import Counter
from itertools import product
import math
N=Image.Resampling.NEAREST
# 360x180: lamp and ferry centres BEFORE / AFTER. Transpose to vary source orientation.
shots=[((48,48,108,92),(82,54,152,132)), ((48,52,312,52),(122,56,182,116)),
       ((156,64,210,100),(284,36,214,146)), ((118,148,246,146),(200,64,282,64))]
colors=[(212,55,35),(42,119,168)]
def paint(p,portrait):
    im=Image.new('RGB',(360,180),(240,229,199)); draw=ImageDraw.Draw(im)
    for x,y,r,color in [(p[0],p[1],10,colors[0]),(p[2],p[3],16,colors[1])]:
        draw.rectangle((x-r,y-r,x+r-1,y+r-1),fill=color)
    return im.transpose(Image.Transpose.TRANSPOSE) if portrait else im

def box(im,c):
    b=im.convert('L').point([255 if j==c else 0 for j in range(256)]).getbbox()
    return b or (0,0,0,0)
L=[Image.new('RGB',(1,1),c).convert('L').getpixel((0,0)) for c in colors]
assert len(set(L+[Image.new('RGB',(1,1),(240,229,199)).convert('L').getpixel((0,0))]))==3

def choices(im,w,h):
    top=h-h//4 # the bottom band belongs to the title, not the photograph
    def size(k):return round(im.width*k),round(im.height*k)
    W,H=size(max(w/im.width,h/im.height))
    a=[(W,H,round((w-W)*i/16),round((h-H)*i/16)) for i in range(17)]
    F,G=size(min(w/im.width,top/im.height))
    return a+[(F,G,(w-F)//2,(top-G)//2)]

def measure(im,w,h):
    variants={}; out=[]; top=h-h//4
    for W,H,x,y in choices(im,w,h):
        if (W,H) not in variants:
            s=im.resize((W,H),N); variants[W,H]=(s,[box(s,c) for c in L])
        s,regions=variants[W,H]
        inside=[];acc=[]
        for l,t,r,b in regions:
            inside.append(0<=x+l<x+r<=w and 0<=y+t<y+b<=top)
            acc.append(min(r-l,b-t))
        # Verify the bounds decision by compositing and comparing both paint counts.
        test=Image.new('RGB',(w,h)); test.paste(s,(x,y));test.paste(0,(0,top,w,h))
        hist=test.convert('L').histogram()
        for i,(l,t,r,b) in enumerate(regions):
            assert (hist[L[i]]==(r-l)*(b-t)>0)==inside[i]
        out.append((inside[0],inside[1],min(acc)))
    return out

def score(row,cut):
    lamp,ferry,width=row
    return (lamp and ferry and width>=cut,lamp and ferry,lamp,width)
def pick(rows,cut):
    # prefer the closest complete bleed, then a full image fitted above title
    good=[i for i,r in enumerate(rows) if score(r,cut)[0]]
    return min(good,key=lambda i:abs(i-8)) if good else None

tot=Counter(); by=Counter(); demo=[]
for j,p,w,(a,b) in product(range(4),[0,1],[128,240,352],[(16,9),(1,1),(4,5),(9,16)]):
    h=round(w*b/a); cases=[paint(t,p) for t in shots[j]]
    old,now=[measure(im,w,h) for im in cases]
    # Among full-bleed positions, align first mark nearest to the centre of free space.
    W,H,*_=choices(cases[1],w,h)[0];l,t,r,d=box(cases[1].resize((W,H),N),L[0])
    focus=min(range(17),key=lambda i:(2*choices(cases[1],w,h)[i][2]+l+r-w)**2+
              (2*choices(cases[1],w,h)[i][3]+t+d-(h-h//4))**2)
    for cut in [8,12,16]:
        before=pick(old,cut); after=pick(now,cut)
        for name,k in [('centre',8),('lamp',focus),('matte',17),('pair',after),('reuse',before)]:
            tot[cut,name]+=int(k is not None and score(now[k],cut)[0])
        tot[cut,'simple']+=int(any(score(now[k],cut)[0] for k in (8,17)))
        if cut!=12:continue
        by['all']+=1
        for name,k in [('centre',8),('lamp',focus),('matte',17)]:
            lamp,ferry,width=now[k]
            by[name,'both']+=lamp and ferry;by[name,'onlyLamp']+=lamp and not ferry
        by['old']+=before is not None
        # Source long axis: left/right for landscape, above/below after transpose.
        earlier,later=shots[j]
        flipped=(earlier[0]-earlier[2])*(later[0]-later[2])<0
        by['flipped']+=flipped
        by['passButFlip']+=flipped and after is not None
        by['passBothButFlip']+=flipped and before is not None and after is not None
        by['lost']+=before is not None and not score(now[before],cut)[0]
        by['recover']+=before is not None and not score(now[before],cut)[0] and after is not None
        by['bleed' if after is not None and after!=17 else ('frame' if after==17 else 'wait')]+=1
        if before is not None and not score(now[before],cut)[0] and after is not None:
            demo.append((j,p,w,h,before,after,old[before],now[before],now[after]))
print('cut/centre/lamp/matte/simple/pair/reuse')
for cut in [8,12,16]:print(cut,*[tot[cut,q] for q in ['centre','lamp','matte','simple','pair','reuse']])
print(by);print(demo[:3]);assert by['all']==96 and by['flipped']==24
# Four-byte row hypothesis. No decoder, no Bitmap allocations.
for w,h in [(2039,4095),(2040,4095),(2039,4096),(4080,4096),(8000,4000),(1020,2048)]:
    f=1
    while w//(2*f)>=1020 or h//(2*f)>=2048:f*=2
    print('hypothesis',w,h,f,round(4*math.ceil(w/f)*math.ceil(h/f)/2**20,2))
~~~~~
