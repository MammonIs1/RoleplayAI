"""Generate Destination58Test in a fresh 4439255 archive. See 60-destination.md.

Use this script and the reviewed 58-turn-probes.py from the same docs directory.
No provider credentials, real transport, Android storage or device required.
"""
from hashlib import sha256
from pathlib import Path


def fixed(path, digest):
    data = path.read_bytes()
    if sha256(data).hexdigest() != digest:
        raise SystemExit(f'Unexpected input: {path}')
    return data.decode()


dest = Path('app/src/test/java/ai/roleplay/ui/chat/Destination58Test.kt')
if Path('.git').exists() or not dest.parent.is_dir() or dest.exists():
    raise SystemExit('Use a fresh archive, not a checkout')
previous = fixed(Path(__file__).with_name('58-turn-probes.py'),
                 'b897de08a36c8eeefd5b174155f0db4a234ab6dfdb60cecf302633e7dd399a0e')
observer = fixed(Path('app/src/main/java/ai/roleplay/ui/components/RefreshOnResume.kt'),
                 '5f0140ccb79d32412e01503db98d0f3b7cd79c166a0b7b10b74e26687372b704')
# Reviewed prefix only: check fixture hashes and generate the in-memory Rig (18+24).
# Unlike 58, no internal layout API, artificial stream, menu or clipboard.
exec(previous.split("sub('package ai.roleplay.ui.chat'", 1)[0])
sub('package ai.roleplay.ui.chat', '''package ai.roleplay.ui.chat
import ai.roleplay.ui.stats.StatAgg
import androidx.lifecycle.*''')
sub('"getProvider"->providers[a!![0]]', '''"getProvider"->providers[a!![0]]
            "allProviders"->providers.values.toList()''')
sub('fun refresh()=Unit', '''fun refresh()=Unit
    private val _modelOptions=MutableStateFlow<List<ModelOption>>(emptyList())
    fun options():List<ModelOption> {
''' + chat((305, 311)) + '''
        return _modelOptions.value
    }
    fun selectedId()=messageStore.getConversation(conversationId)!!.modelConfigId
''')
sub('class R07RouteTest {', '''class Destination58Test {
    private class Page:LifecycleOwner {
        override val lifecycle=LifecycleRegistry.createUnsafe(this)
        var count=0
        fun attach():()->Unit {
            val owner=this
            val currentBlock:()->Unit={count++}
''' + '\n'.join(observer.splitlines()[23:31]) + '''
            return {owner.lifecycle.removeObserver(observer)}
        }
    }
''' + sliceof('ui/stats/StatsScreen.kt', 95, 109) + sliceof('ui/stats/StatsScreen.kt', 133, 150))
sub('@@tests@@', r'''
    private fun Rig.pair(disableX:Boolean=false,disableY:Boolean=false) {
        add("X",fallback="Y",enabled=!disableX);add("Y",enabled=!disableY)
        for(id in listOf("X","Y"))providers[id]=providers.getValue(id).copy(name="书社")
    }
    private suspend fun Rig.choose(id:String){
        val n=shots.size
        setModelConfig(id);settle();check(selectedId()==id && shots.size==n)
    }
    @Test fun labels()=scenario {
        pair()
        val opts=options()
        check(opts.map{it.id}==listOf("X","Y") && opts.map{it.title}.distinct().size==1)
        for(id in listOf("X","Y","X")){
            choose(id)
            if(shots.size==2)respond={shot,_->
                check(shot.host=="x.invalid")
                providers["X"]=providers.getValue("X").copy(name="新馆")
                200 to O
            }
            send();settle();check(error.value==null)
        }
        check(hosts()=="XYX")
        check(stats.map{it.providerId}==listOf("X","Y","X"))
        check(stats.map{it.providerName}==listOf("书社","书社","新馆"))
        check(opts.map{it.title}.distinct().size==1 && options().map{it.title}.distinct().size==2)
        val names=aggregate(stats){it.providerName}.associate{it.key to it.count}
        val ids=aggregate(stats){it.providerId}.associate{it.key to it.count}
        check(names==mapOf("书社" to 2,"新馆" to 1) && ids==mapOf("X" to 2,"Y" to 1))
        println("options=${opts.map{it.title}} transport=${hosts()} stats=${stats.map{it.providerId+it.providerName}} byName=$names byId=$ids")
    }

    @Test fun sameNameFailures()=scenario {
        pair();configs["X"]=configs.getValue("X").copy(fallbackConfigId=null)
        respond={_,_->400 to "{}"}
        for(id in listOf("X","Y")){choose(id);send();settle();check(error.value!=null)}
        check(hosts()=="XY" && stats.size==2 && stats.all{it.errorCategory!=null})
        val bad=aggregateErrorsIn(stats){it.providerName}.single()
        check(bad.key=="书社" && bad.count==2)
        println("errors=${hosts()} ${bad.key}=${bad.count}")
    }

    private fun gate(bound:Boolean,manual:Boolean,own:Boolean,expect:String)=scenario(
        start.copy(modelConfigId="Y",settingsJson=if(bound)BIND else "{}")
    ){
        pair(disableX=true)
        val items=options()
        check(items.size==2 && items.first().title==items.last().title)
        agent=agent.copy(modelConfigId=if(own)"Y" else null)
        choose("X");check(resolve("X")==null)
        if(manual)stage()
        send();settle()
        check(hosts()==expect && selectedId()=="X")
        check((error.value==null)==expect.isNotEmpty())
        check(rows().size==1+expect.length)
        check(if(expect.isEmpty())stats.isEmpty() else stats.single().providerId=="Y")
        println("bound=$bound staged=$manual own=$own selected=${selectedId()} transport=${hosts().ifEmpty{"none"}} rows=${rows().size} stats=${stats.size} error=${error.value!=null}")
    }
    @Test fun plain()=gate(false,false,false,"Y")
    @Test fun withPendingText()=gate(false,true,false,"")
    @Test fun inherit()=gate(true,false,false,"")
    @Test fun dedicated()=gate(true,false,true,"Y")

    private fun during(before:Boolean)=scenario {
        pair(disableY=before)
        respond={s,_->if(s.host=="x.invalid") {
            if(!before)providers["Y"]=providers.getValue("Y").copy(enabled=false)
            400 to "{}"
        } else {
            check(!providers.getValue("Y").enabled && s.host=="y.invalid")
            200 to O
        }}
        send();settle()
        check(resolve("Y")==null && resolveChain("X").map{it.configId}==listOf("X"))
        check(hosts()==if(before)"X" else "XY")
        check((error.value!=null)==before)
        check(stats.single().providerId==if(before)"X" else "Y")
        println("disableBefore=$before transport=${hosts()} now=${resolveChain("X").map{it.configId}} stats=${stats.single().providerId} error=${error.value!=null}")
    }
    @Test fun initiallyOff()=during(true)
    @Test fun switchedOff()=during(false)

    @Test fun cannotInferFirstAttempt() {
        val reports=mutableListOf<List<Any?>>()
        for(before in listOf(true,false))scenario {
            pair(disableX=before)
            respond={s,_->if(s.host=="x.invalid"){
                check(!before);providers["X"]=providers.getValue("X").copy(enabled=false)
                400 to "{}"
            }else 200 to O}
            send();settle()
            val row=stats.single();val v=version()
            check(hosts()==if(before)"Y" else "XY")
            check(shots.all{it.has(Q)} && selectedId()=="X" && !providers.getValue("X").enabled)
            check(row.messageId!=null && row.providerId=="Y" && error.value==null && rows().size==2)
            val normalized=row.copy(id="-",messageId="-",durationMs=0,firstTokenMs=null,tokensPerSec=null,createdAt=0)
            reports.add(listOf(normalized,selectedId(),options().map{it.title},providers.values.toList(),
                configs.values.toList(),v.content,v.modelConfigId))
            println("sourceOffBefore=$before transport=${hosts()} written=${v.content}/${v.modelConfigId} stats=${row.providerId}")
        }
        check(reports.size==2 && reports[0]==reports[1])
    }

    @Test fun resumed() {
        val up=Lifecycle.State.RESUMED;val down=Lifecycle.State.CREATED
        for(mode in 0..2){
            val p=Page();val life=p.lifecycle
            val detach=p.attach();life.currentState=up;check(p.count==0)
            life.currentState=down
            if(mode!=0)detach()
            if(mode==1)p.attach()
            life.currentState=up
            if(mode==2)p.attach()
            val first=p.count
            life.currentState=down;life.currentState=up
            check(first==if(mode==0)1 else 0);check(p.count==first+1)
            println("observer=$mode firstReturn=$first next=${p.count}")
            life.currentState=Lifecycle.State.DESTROYED
        }
    }
''')
with dest.open('x') as f:
    f.write(code)
