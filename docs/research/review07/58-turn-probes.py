"""Run FROM a new 4439255 archive, not a checkout. See 58-turn.md.
Only the previously reviewed, fixed fixture text in that archive is suitable input.
"""
from pathlib import Path
from hashlib import sha256

root = Path('docs/research/review07')
out = Path('app/src/test/java/ai/roleplay/ui/chat/Turn57Test.kt')
if Path('.git').exists() or not out.parent.is_dir() or out.exists():
    raise SystemExit('Use a fresh archive, not a checkout')

ui = Path('app/src/main/java/ai/roleplay/ui')
inputs = {}
for path, expected in [
    (root/'18-attempt-probes.md', '759828bcd227c1af2018783041a724b2592efdcf64025e797bb3d02b7878a5be'),
    (root/'24-reviewer-probes.md', 'bf30a3913a7f767974a20779fbecfa78c4d9aeaeabad36feb2e6ea2fb6c9b113'),
    (root/'39-away-probes.md', 'd8593350bd1f210d9244d79bcc1e33b2201f166aea08b9de2f37aefcf028ebdf'),
    (ui/'chat/ChatScreen.kt', '805f14bbd44b6966466c004d98081ca23ef34b92ffc545458b35b34f5d7d24a1'),
    (ui/'stats/StatsScreen.kt', 'f6dca1f375708bfb7d5b1ad2f2d9bbc8f6ed837685f05ba91e0206521b42122f'),
]:
    payload = path.read_bytes()
    if sha256(payload).hexdigest() != expected:
        raise SystemExit(f'Unexpected fixture version: {path}')
    inputs[path] = payload.decode().splitlines()


def lines(file, first, last):
    return '\n'.join(inputs[root / file][first - 1:last]) + '\n'


# The 18 test template, then 24's simulated search and real agent loop setup only.
exec(lines('18-attempt-probes.md', 23, 185))
exec(lines('24-reviewer-probes.md', 35, 64))
sub('package ai.roleplay.ui.chat', '''@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE", "CANNOT_OVERRIDE_INVISIBLE_MEMBER")
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package ai.roleplay.ui.chat
import androidx.compose.foundation.lazy.LazyListItemProvider
import androidx.compose.foundation.lazy.LazyListMeasuredItemProvider
import androidx.compose.foundation.lazy.LazyListMeasuredItem
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.measureLazyList
import androidx.compose.foundation.lazy.layout.LazyLayoutItemAnimator
import androidx.compose.foundation.lazy.layout.LazyLayoutKeyIndexMap
import androidx.compose.foundation.lazy.layout.LazyLayoutMeasureScope
import androidx.compose.foundation.lazy.layout.ObservableScopeInvalidator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.mutableStateMapOf
import ai.roleplay.ui.stats.StatsViewModel
import ai.roleplay.core.error.ErrorClassifier
import okio.buffer''')
sub('body(body.toResponseBody())', 'body(slow ?: body.toResponseBody())')
sub('fun refresh()=Unit', '''var slow:Slow?=null
    var refreshed:()->Unit={}
    fun refresh()=refreshed()
    val editMessage get()=EditMessageUseCase(messageStore)
''' + chat((353, 363), (783, 783), (1093, 1095), (1107, 1112)) + '''
    fun now()=rows().map(::mapRow)
    fun project(msg:ChatUiMessage):Pair<ChatUiMessage,ChatUiMessage> {
        val regeneratingId=_regeneratingId.value
        val streamingContent=streamingContent.value
        val streamingReasoning=streamingReasoning.value
        var menuFor:ChatUiMessage?=null
''' + chat((1727, 1734), (1759, 1759)) + '''
        return shown to checkNotNull(menuFor)
    }
''')
sub('class R07RouteTest {', lines('39-away-probes.md', 90, 109) + '''
// No Android clipboard, no rendering. Capture the two original action lambdas separately.
private class Commands(original:ChatUiMessage) {
    private var menuFor:ChatUiMessage?=original
    private var menuAnchor:Any?=null
    private val convLocked=false
    var editFor:ChatUiMessage?=null
    val clicks=mutableMapOf<String,()->Unit>()
    var captured:String?=null
    private val clipboard=object {fun setText(s:AnnotatedString){captured=s.text}}
    private fun MenuRow(icon:Any,text:String,f:()->Unit){clicks[text]=f}
    init {
''' + chat((1924, 1924), (1960, 1961)).replace('Icons.Filled.ContentCopy','Unit').replace('Icons.Filled.Edit','Unit') + '''
        }
    }
}

class Turn57Test: MeasureScope {
    override val density=1f
    override val fontScale=1f
    override val layoutDirection=LayoutDirection.Ltr
''')
sub('@@tests@@', lines('24-reviewer-probes.md', 75, 92) + '''
    private val pre="已核对去年的场次，请注意今年的开场时间与入场时间不同。以主办方最近一次更正为准。节目单另附。"
    private val old=pre+"旧答：七点开场。"
    private val newer=pre+"另答：八点开场。"

    private fun tool(change:Boolean,fail:Boolean)=scenario(bound){
        val (m,v)=insertDelete.appendMessage("c",old,SpeakerType.AGENT)
        val n=editMessage.saveEdit("c",m,newer)
        check(newer.take(40)==old.take(40) && n.id!=v)
        prepare();selected={svc};page={""}
        if(fail)respond={_,_->if(shots.size==1)200 to call() else 400 to "{}"}
        val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        api={_,_->entered.complete(Unit);release.await();SearchOutcome.Failure("模拟未成")}
        send();entered.await()
        try {
            check(state()==Triple(true,"排期","工具调用 ×1：web_search"))
            check(shots.single().has(newer) && !shots.single().has(old))
            check(now().first().content==newer && streamingContent.value==null)
            if(change){
                val swapped=CompletableDeferred<Unit>();refreshed={swapped.complete(Unit)}
                switchVersion(m,v);swapped.await();refreshed={}
                check(now().first().content==old && shots.size==1)
            }
        }finally{release.complete(Unit)}
        settle()
        check(shots.size==2 && shots.last().has(newer) && !shots.last().has(old))
        check(shots.last().has("搜索失败") && steps().single().status=="failed")
        check(now().first().content==if(change)old else newer)
        check(state()==Triple(false,null,null))
        val status=agentRunDao.allRuns().single().status
        if(fail)check(error.value!=null && canRetryGeneration && rows().size==2)
        else check(error.value==null && now().last().content=="晚八点" && status=="success")
        val entry=stats.single()
        check(ErrorClassifier.isFailure(entry.errorCategory)==fail)
        if(!fail)check(entry.totalTokens==entry.completionTokens && entry.totalTokens!=null && entry.promptTokens==null)
        println("change=$change run=$status step=failed request=另答/另答 rows=${rows().size} error=${error.value!=null} stats=${StatsViewModel.tokensOf(entry)}")
    }
    @Test fun didNotSwitch()=tool(false,false)
    @Test fun switched()=tool(true,false)
    @Test fun lastStepFailed()=tool(true,true)

    private fun replacement(saveFirst:Boolean)=scenario {
        add("X")
        insertDelete.appendMessage("c","几点开场？",SpeakerType.USER)
        val (m,v)=insertDelete.appendMessage("c","七点开场",SpeakerType.AGENT)
        val before=now().last();check(project(before)==(before to before))
        val source=Slow();slow=source;regenerateMessage(m)
        val myEdit="七点开场？";val finalAnswer="八点入场，八点半开场"
        suspend fun commit(){
            val wrote=CompletableDeferred<Unit>();refreshed={wrote.complete(Unit)}
            editMessage(m,myEdit);wrote.await();refreshed={}
        }
        try {
            source.read.await();streamingContent.first { it=="八点" }
            val (shown,menu)=project(now().last())
            check(shown.partial && shown.content=="八点" && !menu.partial && menu==before)
            val copy=Commands(menu);copy.clicks.getValue("复制")()
            val edit=Commands(menu);edit.clicks.getValue("编辑")()
            check(copy.captured=="七点开场" && edit.editFor!!.content+"？"==myEdit)
            check(shown.versionId==v && menu.versionId==v)
            if(saveFirst){commit();check(version().content==myEdit);check(project(now().last()).first.content=="八点")}
        }finally{source.go.countDown()}
        settle();check(shots.size==1 && !shots.single().has("七点开场"))
        if(!saveFirst){check(version().content==finalAnswer);commit();settle()}
        val last=version();val parent=messageStore.getVersion(last.parentVersionId!!)!!
        check(parent.parentVersionId==v && messageStore.versionsOf(m).size==3)
        check(last.content==if(saveFirst)finalAnswer else myEdit)
        check(parent.content==if(saveFirst)myEdit else finalAnswer)
        check(project(now().last()).first==project(now().last()).second)
        println("editFirst=$saveFirst body=八点 menu=七点开场 parent=${parent.content} pinned=${last.content}")
    }
    @Test fun editBeforeFinish()=replacement(true)
    @Test fun editAfterFinish()=replacement(false)

    private inline fun <reified T> fake(crossinline f:(String,Array<out Any?>?)->Any?):T =
        Proxy.newProxyInstance(T::class.java.classLoader,arrayOf(T::class.java)){_,m,a->f(m.name,a)} as T
    private data class Record(val info:LazyListLayoutInfo,val canScrollForward:Boolean,val offset:Int)
    private fun measured(scope:CoroutineScope, h:IntArray, start:Int, offset:Int=0):Record {
        val constraints=Constraints.fixed(320,240)
        val animator=LazyLayoutItemAnimator<LazyListMeasuredItem>()
        val keys=object:LazyLayoutKeyIndexMap {
            override fun getIndex(key:Any)=(key as Int).takeIf{it in h.indices}?:-1
            override fun getKey(index:Int)=index.takeIf{it in h.indices}
        }
        val data=fake<LazyListItemProvider>{name,a->when(name){
            "getKeyIndexMap"->keys;"getKey"->a!![0];"getContentType"->null;else->error(name)
        }}
        val measurement=fake<LazyLayoutMeasureScope>{name,a->
            check(name.startsWith("measure-")){name};val i=a!![0] as Int
            listOf(object:Placeable(){
                init {measurementConstraints=Constraints(maxWidth=320);measuredSize=IntSize(320,h[i])}
                override fun get(alignmentLine:AlignmentLine)=AlignmentLine.Unspecified
                override fun placeAt(position:IntOffset,zIndex:Float,layerBlock:(GraphicsLayerScope.()->Unit)?)=Unit
            })
        }
        val provider=object:LazyListMeasuredItemProvider(constraints,true,data,measurement){
            override fun createItem(index:Int,key:Any,contentType:Any?,placeables:List<Placeable>,constraints:Constraints)=
                LazyListMeasuredItem(index,placeables,true,Alignment.Start,null,LayoutDirection.Ltr,false,8,8,
                    if(index==h.lastIndex)0 else 12,IntOffset(0,8),key,contentType,animator,constraints)
        }
        val r=measureLazyList(h.size,provider,240,8,8,12,start,offset,0f,constraints,true,emptyList(),
            Arrangement.spacedBy(12.dp),null,false,this,animator,0,emptyList(),false,false,null,scope,
            ObservableScopeInvalidator(),fake<GraphicsContext>{name,_->error(name)}){w,t,block->layout(w,t,placementBlock=block)}
        return Record(r,r.canScrollForward,r.firstVisibleItemScrollOffset)
    }
    private fun toEnd(messages:List<ChatUiMessage>, speaking:String?):Pair<Int,Int> {
        val runningAgents=speaking!=null;val streamingVisible=false
''' + chat((1567,1567)) + '''
        val actual=run {
''' + chat((1647,1654)) + '''
        }.size + if(speaking!=null)1 else 0
        return itemCount-1 to actual-1
    }
    private fun follow(lastIdx:Int, idx:Int, scrolling:Boolean, canForward:Boolean):Boolean {
        var followBottom=true
''' + chat((1575,1578)) + '''
        return followBottom
    }
    @Test fun measuredTail()=runBlocking {
        val history=List(3){ChatUiMessage("$it","样例",it!=1,if(it==1)SpeakerType.AGENT else SpeakerType.USER,time=1000L)}
        for(last in listOf(52,720)){
            val tool=last==52
            val (asked,actual)=toEnd(if(tool)history else history+history[1].copy(id="3"),if(tool)"排期" else null)
            check(asked==3 && actual==4)
            for(question in listOf(48,320)){
                val sizes=intArrayOf(32,80,110,question,last)
                for((name,idx,off) in listOf(Triple("wired",asked,0),Triple("index",actual,0),Triple("end",actual,maxOf(last-240,0)))){
                    val r=measured(this,sizes,idx,off);val tail=r.info.visibleItemsInfo.singleOrNull{it.index==actual}
                    val visible=tail?.let{maxOf(0,minOf(240,it.offset+it.size)-maxOf(0,it.offset))}?:0
                    val end=tail!=null && tail.offset+tail.size<=240
                    check(end==(!r.canScrollForward))
                    check(end==(name=="end" || last==52 && (name=="index" || question==48)))
                    println("q=$question last=$last $name visible=$visible end=$end")
                }
            }
        }
        val sz=intArrayOf(32,80,110,48,720)
        val atEnd=measured(this,sz,4,480);val up=measured(this,sz,4,400)
        val i=atEnd.info.visibleItemsInfo.single().index;val j=up.info.visibleItemsInfo.single().index
        check(i==j && !atEnd.canScrollForward && up.canScrollForward)
        check(follow(i,j,true,true) && !follow(i,i-1,true,true))
        println("offset=${atEnd.offset}->${up.offset} index=$j follow=true")
    }

    @Test fun daily() {
        fun sample(day:Int,n:Int?,year:Int=2025):GenerationStatsEntity {
            val c=java.util.Calendar.getInstance().apply {clear();set(year,0,day,12,0)}
            return GenerationStatsEntity("$year-$day","c",null,"X","甲","甲","m","cfg","default",
                null,null,null,n,100,null,null,c.timeInMillis,if(n==null)ErrorClassifier.NET else null)
        }
        fun peak(rows:List<GenerationStatsEntity>):Int {
            val data=StatsViewModel.dailyTokens(rows)
''' + sliceof('ui/stats/StatsScreen.kt',432,432) + '''
            check(data.size>=2)
            println("daily=$data sum=${rows.sumOf{StatsViewModel.tokensOf(it)}} peak=${maxV.toInt()}")
            return maxV.toInt()
        }
        val misses=listOf(sample(1,null),sample(2,null));val known=listOf(sample(1,0),sample(2,0))
        check(StatsViewModel.dailyTokens(misses)==StatsViewModel.dailyTokens(known))
        check(peak(misses)==1 && peak(known)==1)
        check(peak(listOf(sample(1,3),sample(2,17)))==17)
        val near=listOf(sample(1,3),sample(2,17),sample(31,5))
        val far=listOf(sample(1,3),sample(30,17),sample(31,5))
        fun visible(rows:List<GenerationStatsEntity>):String {
            val data=StatsViewModel.dailyTokens(rows)
            val w=280f
''' + sliceof('ui/stats/StatsScreen.kt',438,438) + '''
            return "${data.first().first} ${data.mapIndexed {i,p->i*stepX to p.second}} ${data.last().first}"
        }
        check(visible(near)==visible(far));println(visible(near))
        val annual=StatsViewModel.dailyTokens(listOf(sample(1,3),sample(1,17,2026)))
        check(annual.size==2 && annual.first().first==annual.last().first)
    }
''')
with out.open('x') as f:
    f.write(code)
