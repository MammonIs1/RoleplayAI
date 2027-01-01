# 复现：一句要求的 36 对输入与 48 对用途

**[回到结论和两种展开位置](28-layers.md) · #38，末段 #39 复核与补验**。冻结 `c9553f8`，应用同 `6228b71`。以下只用于隔离、合成研究，断言复现的是边界或缺陷，不要求未来实现维持这些行为。没有复制任何本地用户资料、配置或备份；不连接手机、实际服务、模型或工具。以下均为 2027-01-01 +0800，各时刻取自执行时记录。

- 07:20:34 在新临时目录完整归档，JDK 21，离线禁构建缓存，调试构建 20,095,133 字节，89 套 963 测 0 错/败/跳过。项目原套件与以下附加试件分开，先完成基线。不要对开发目录运行生成器。
- 07:24:06 初轮 24 项过。首个 27 项版本的对照读取器假设普通路径总有独立 system 字段，遇到缺项抛异常；修正读取条件后 07:27:44 27 项过，07:30:35 加复述和同文碰撞共 29 项，07:32:14 补无锁边界最终 **30 项**，均已配对核 XML。不是叠加计数。最终两轮投影与 07:27:54 首个通过的投影逐字一致。
- 07:29:29 首轮网页分窗输出里，详情高度覆盖了窗口高度，导致各窗计数全为 0；已分名、断言逐窗之和，并增加原位恢复对照。只报 07:31:00 最终 1440 个条件的结果，网页用的投影与最终 JVM 一致。Node 24.22.3、Playwright 1.65.1、Chromium 159.0.8154.6，禁 GPU，DPR 2。浏览器、字体、长名或字号变化都需重计。没有拿截屏、手势、真人或真机验收。

## 怎么跑

先在仓库根执行归档；下方四段分别以小标题中的文件名存入 `$d`，不是 `$d/base`。需本地 SDK、Gradle 离线缓存和现成的本地无头浏览器，不装包、不传凭据。`PW` 指向 Playwright 模块目录，`CHROME` 指向无头浏览器可执行文件。**先核对** [18 §1](18-attempt-probes.md) 已冻结的代码块，本生成器仅执行其首段，勿对任意文档使用 `exec`。试件依赖精确行号，换版先重新核对所有摘编范围。

```sh
set -eo pipefail
d=$(mktemp -d) && mkdir "$d/base"
git archive c9553f8 | tar -x -C "$d/base"
# 将四段试件保存在 $d
cd "$d/base"
printf 'sdk.dir=/root/android-sdk\n' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
python3 ../make.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests 'ai.roleplay.ui.chat.R07LayerTest'
cd ..
python3 derive.py
# export PW=... CHROME=...
node margin.cjs
```

## 替换与观察边界

1. 沿用 18 的生产聊天函数摘编、ContextBuilder、内存消息库、路由、四适配器与 `.invalid` 主机，应用层拦截器直接返回合成响应，**没有 `proceed`**。无工具、无真实调用。仅关系提取用例启用内存标志，提取止于取得假字符串。`runBlocking` 不是 Android 主线程；事务块直接执行、刷新为空、没有真实 Room、生命周期、能耗、失败恢复或 Compose 界面。固定假回答用于排除模型随机性，不代表模型遵从规则。不同协议线上是否接受这些字段未验。
2. `make.py` 复用模板后加 `PromptAndAppearanceScreens:46–52,57–58,62–120`、`WorldScreens:118–141`、`AppContainer:118–119`，以内存 Persona 和注释值代替真实偏好。DAO 用内存预设、世界书、构建记录，列表按查询的排序键，**不证明数据库同值排序**。`load` 手动触发；模拟已加载后外部行变化或两角色间配置变化，不测并发概率。仅摘编 `DataManageScreen` 中预设与世界条目的 JSON 往返，世界条目只解析到实体，调用保存函数另放回内存；不是覆盖导入。预设、条件、顶层参数等部分试件直接构造已有实体，不能据此宣称有相应 UI。
3. `sameAnswerDifferentUse` 在四协议各跑九对，每对两次独立内存场景。比对 `JSONObject.similar` 结构而非字段顺序、请求头、字节流或服务回执。只为本组无重复标记样本输出站位、角色和数组下标；`none,-1` 无该要求，`system,-1` 为独立系统字段。按 k 和次序标用途，**非**从任意请求文本倒推用途。结果：无变化 8，user 第 1/2 项各 10，system 第 1 项 6、第 3 项 4、独立字段 10。另两个反例故意破坏词串唯一条件。已知假回复不能充当真实下一轮预测。
4. `margin.cjs` 用这些位置与用途填入简写的可读摘要，**不是**展示实际请求全文、生产布局或真实在线打样。一个草稿，原句固定，脚本选中指令里的“开场”，展开首项；A 在该行下、B 在用途清单后；不自动滚动时先量，再让详情靠近视窗边缘，收起并回到草稿。仅 `getBoundingClientRect` 完整落在视口内（上下容差 0.5 CSS px）计全见，另验页面横溢出、按钮至少 48×48 CSS px、回位容差 1。`withRule` 要求详情、第一入口和完整要求都全见；`both` 要求详情与全部入口全见；`full` 在初始视口同时要求三个部分。`ready/held/recovered` 分别是展开前首项全见、收起后原位、只对原先全见者再恢复原偏移后的原位且可见。没有模拟系统键盘；390×336 只是可用空间样本。八种过期信号分别在**展开前**人工改变，拒绝旧面继续展开；不是权限系统和中途遮蔽验收。未测组合输入、真实无障碍、音效、触感、布局稳定性或用户判断。

## `make.py`

```python
from pathlib import Path
ref=Path('docs/research/review07/18-attempt-probes.md')
s=ref.read_text().split('```python\n',1)[1].split('\n```')[0]
exec(s.split("code=code.replace('@@tests@@'")[0])
def sub(a,b):
    global code
    assert code.count(a)==1,a
    code=code.replace(a,b)
def part(f,*ranges):return ''.join(sliceof('ui/'+f+'.kt',a,b) for a,b in ranges)
def prompt(*r):return part('prompt/PromptAndAppearanceScreens',*r)
def data(*r):return part('data/DataManageScreen',*r)
sub('import ai.roleplay.domain.agent.*','''import ai.roleplay.domain.agent.*
import ai.roleplay.domain.prompt.PromptEngine as PE
import ai.roleplay.data.settings.AppSettings.Persona''')
sub('周五读书夜几点开始？','简报：八点开场。')
sub('else ch.takeIf{it.id==a!![0]}','else cast.firstOrNull{it.id==a!![0]}')
sub('"allEnabled"->listOf(KnowledgeFileEntity("d","通知.md",DOC))','"allEnabled"->emptyList<KnowledgeFileEntity>()')
sub('"insertBuild"->null','''"insertBuild"->{records.add(a!![0] as PromptBuildEntity);null}
            "upsertPreset"->{ val e=a!![0] as PromptPresetEntity;presets[e.id]=e;null }
            "allPresets"->presets.values.sortedByDescending{it.updatedAt}
            "allEntriesAll"->entries.values.toList()
            "enabledEntries"->entries.values.filter{it.worldId==a!![0] && it.enabled}.sortedWith(compareByDescending<WorldbookEntryEntity>{it.priority}.thenBy{it.sortOrder})
            "statesOf"->states.filter{it.worldId==a!![0]}
            "getEntry"->entries[a!![0]]
            "upsertEntry"->{val e=a!![0] as WorldbookEntryEntity;entries[e.id]=e;null}''')
sub('"allPresets","fieldsOf"','"fieldsOf"')
sub('    val roleplayPromptBuilder=RoleplayPromptBuilder(characterDao,worldDao,memoryDao,dao(),dao(),dao())',
'''    val promptDao=dao<PromptDao>()
    val records=mutableListOf<PromptBuildEntity>()
    val presets=linkedMapOf<String,PromptPresetEntity>()
    val entries=linkedMapOf<String,WorldbookEntryEntity>()
    var cast=listOf(ch.copy(worldId="w",name="渡工",promptOverride="卡内补句",promptPresetId="card"),ch.copy(id="s",worldId="w",name="旅客",modelConfigId="Z"))
    var states=listOf<WorldStateEntity>()
    var persona=Persona()
    var authorNote=""
    val roleplayPromptBuilder=RoleplayPromptBuilder(characterDao,worldDao,memoryDao,dao(),dao(),promptDao,
'''+sliceof('di/AppContainer.kt',118,119)+'''    )
    fun openWorld(id:String)=Unit
'''+prompt((46,52),(57,58),(62,120))+part('world/WorldScreens',(118,141))+'''
    fun roundTrip():List<WorldbookEntryEntity>{
        val root=JSONObject()
'''+data((247,248),(356,367),(450,455))+'''        entries.clear();presets.clear()
        return restore(JSONObject(root.toString()))
    }
    fun restore(root:JSONObject):List<WorldbookEntryEntity>{
'''+data((540,544),(672,688),(801,808))+'''        return entriesParsed
    }''')
sub('@@tests@@',Path('../cases.txt').read_text())
sub('class R07RouteTest','class R07LayerTest')
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07LayerTest.kt')
assert not Path('.git').exists() and (not t.exists() or 'class R07LayerTest' in t.read_text())
t.write_text(code)
```

## `cases.txt`

```kotlin
    private val rp=start.copy(mode=ConversationMode.ROLEPLAY,characterIdsJson="""["r"]""")
    private val team=rp.copy(mode=ConversationMode.GROUP,characterIdsJson="""["r","s"]""")
    private val bound=start.copy(settingsJson=BIND)
    private val named=rp.copy(promptPresetId="p")
    private fun preset(id:String,json:String,name:String=id,parent:String?=null)=
        PromptPresetEntity(id,name,parent,modulesJson=json)
    private val old=preset("g","""[{"id":"o","content":"全局条款"}]""","全局模块")
    private val custom=preset("p","""[
        {"id":"H","position":"system_head","content":"指定头","priority":12},
        {"id":"T","position":"system_tail","content":"指定尾","priority":110},
        {"id":"D","position":"developer","content":"开发要求","priority":80},
        {"id":"C","position":"context","content":"附加上下文"},
        {"id":"S","position":"suffix","content":"附句"},
        {"id":"U","position":"user_prefix","content":"请改成入场"},
        {"id":"V","position":"user_suffix","content":"只改本版"},
        {"id":"L","position":"history","content":"历史位置"},
        {"id":"J","type":"history","content":"历史类型"}
    ]""")
    private val e=WorldbookEntryEntity("e","w",title="通知",content="替成入场",regex="八点(开场)")
    private fun Rig.seed(i:Int=0){
        listOf("X","Y","Z").forEach{add(it,modes[i])}
        persona=Persona(name="小街",identity="校稿人");authorNote="尾注标志"
        presets["g"]=old;presets["p"]=custom
        presets["card"]=preset("card","""[{"id":"person","content":"卡的预设"}]""")
        respond={s,_->200 to if(s.json.optBoolean("stream")||s.path.contains("streamGenerateContent"))listOf(O,A,G,C)[i] else OK}
    }
    private fun Shot.parts(i:Int):List<Pair<String,String>>{
        val a=json.getJSONArray(listOf("messages","messages","contents","input")[i])
        return (0 until a.length()).map{n->val obj=a.getJSONObject(n)
            obj.getString("role") to if(i==0)obj.getString("content") else obj.getJSONArray(if(i==2)"parts" else "content").getJSONObject(0).getString("text")}
    }
    private fun Shot.head(i:Int)=when(i){1->json.getString("system");2->json.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text");else->parts(i).first().second}
    private fun Rig.build(h:List<ChatMessage>,id:String?=null,budget:Int=3000)=roleplayPromptBuilder.buildFor("c","r",h,budgetTokens=budget,presetId=id)
    private val h=listOf(ChatMessage("user",Q))
    private val parent=preset("base","""[{"id":"a","content":"初版"}]""")
    private fun child(id:String,over:String?=null,enabled:Boolean=true)=preset("next",JSONArray().put(JSONObject().put("id",id).put("override_of",over).put("enabled",enabled).put("content","本版")).toString(),parent="base")
    private fun merged(vararg a:PromptPresetEntity)=PE.resolvePresetModules(a.last().id,a.toList()).map{it.content}
    @Test fun routesAndNote(){
        modes.indices.forEach{i->listOf(start,start.copy(settingsJson="""{"agentId":"absent"}"""),bound,rp,rp.copy(mode=ConversationMode.CUSTOM),team.copy(characterIdsJson=rp.characterIdsJson)).forEachIndexed{k,c->scenario(c){
            seed(i);send();settle();val s=shots.single();check(rows().size==2 && rows().first().content==Q)
            val uses=k>=2;val card=k>=3;check(records.size==if(uses)1 else 0)
            listOf("姓名：小街；身份：校稿人","全局条款","尾注标志").forEach{check(s.has(it)==uses)}
            check(s.has("卡内补句")==card && !s.has("卡的预设"));check(hosts()==if(k==2||k==5)"Y" else "X")
            check(s.parts(i).single{it.first=="user"}.second==Q)
            if(uses){
                val top=s.head(i);check(top.indexOf("全局条款")>top.indexOf("校稿人"));if(card)check(top.indexOf("卡内补句") in 1 until top.indexOf("全局条款"))
                if(i==1||i==2)check(top.endsWith("尾注标志") && s.parts(i).size==1)
                else check(s.parts(i).map{it.first}==listOf("system","user","system") && s.parts(i).last().second.endsWith("尾注标志"))
                val record=records.single();check(!record.modulesJson.contains("作者注释") && !record.finalMessagesJson.contains("小街"))
            }
        }}}
    }
    @Test fun missingNotNull(){listOf("","missing").forEach{id->scenario(rp.copy(promptPresetId=id)){
        seed();send();settle();val s=shots.single();check(s.has("尾注标志") && s.has("卡内补句") && !s.has("全局条款") && !s.has("卡的预设"))
    }}}
    @Test fun explicitFour(){modes.indices.forEach{i->scenario(named){
        seed(i);send();settle();val s=shots.single();val a=s.parts(i);val top=s.head(i)
        check(top.startsWith("指定尾") && top.indexOf("指定头")>top.indexOf("附句") && top.contains("开发要求") && top.contains("附加上下文"))
        check(a.none{it.first=="developer"} && a.single{it.first=="user"}.second=="请改成入场\n$Q\n只改本版" && rows().first().content==Q)
        listOf("全局条款","历史类型","历史位置","卡的预设").forEach{check(!s.has(it))}
        val rec=records.single().modulesJson;check(rec.contains(":J") && !rec.contains(":L") && !rec.contains(":U") && !rec.contains(":V"))
    }}}
    @Test fun explicitAloneNotAlways(){listOf(start,bound).forEach{c->scenario(c.copy(promptPresetId="p")){
        seed();send();settle();val s=shots.single();check(s.has("请改成入场")== (c==bound) && !s.has("全局条款"))
    }}}
    @Test fun groupSplit(){modes.indices.forEach{i->scenario(team.copy(promptPresetId="p")){
        seed(i);entries["e"]=e.copy(regex="晚八点",content="读过信件")
        send();settle();check(hosts()=="YZ" && rows().size==3 && records.size==2)
        val (x,y)=shots;check(x.has("渡工") && y.has("旅客") && x.has("只改本版") && !y.has("只改本版"))
        check(!x.has("读过信件") && y.has("读过信件") && y.parts(i).single{it.first=="user"}.second==Q)
    }}}
    @Test fun worldSharedDespiteSameName()=scenario(team){
        seed();cast=cast.map{it.copy(name="阿芜")};entries["e"]=e.copy(content="只有渡工读过：灯色为青")
        send();settle();check(hosts()=="YZ" && shots.all{it.has("灯色为青")})
    }
    @Test fun swapWhileBetween()=scenario(team){
        seed();respond={s,_->if(s.host=="y.invalid"){authorNote="中途改注";presets.clear()};200 to OK}
        send();settle();check(hosts()=="YZ" && shots.first().has("尾注标志") && shots.first().has("全局条款"))
        check(shots.last().has("中途改注") && !shots.last().has("全局条款"))
    }
    @Test fun literalAndRegex()=scenario(rp){
        seed();authorNote="{{user}} {#if foo} {{getvar::night}}";entries["e"]=e.copy(content="替成入场 {{char}} $1")
        send();settle();val s=shots.single();check(s.has(authorNote) && s.has("替成入场 {{char}} $1") && s.parts(0)[1].second==Q)
        check(rows().first().content==Q && rows().last().content=="晚八点")
    }
    @Test fun searchThenRevision()=scenario(named){
        seed();entries["e"]=e.copy(regex="SEARCH-ONLY|请改成入场",content="命中追加")
        stage();send();settle();val s=shots.single();val u=s.parts(0)[1].second
        check(u.indexOf("SEARCH-ONLY") in 1 until u.indexOf("请改成入场") && !s.has("命中追加"))
        check(rows().first().content==Q);val id=rows().last().messageId
        presets["p"]=custom.copy(modulesJson=custom.modulesJson.replace("只改本版","改后规则"));regenerateMessage(id);settle()
        check(shots.size==2 && shots.last().has("改后规则") && !shots.last().has("SEARCH-ONLY"))
        continueGeneration(id);settle();val cont=shots.last();check(shots.size==3 && cont.has("不要从头开始") && !cont.has("改后规则") && cont.has("尾注标志"))
    }
    @Test fun anotherUse()=scenario(named){
        seed();autoUpdateRelationship=true;extractModelConfigId="Z";stage();send();settle();check(hosts()=="XZ")
        val ex=shots.last();check(ex.has("只改本版") && ex.has("小街") && ex.has("尾注标志") && !ex.has("SEARCH-ONLY"))
    }
    @Test fun stalePrefixOnPinned()=scenario(named){
        seed();val mid=insertDelete.appendMessage("c","旧句",SpeakerType.USER).first;messageStore.toggleLocked("b",mid)
        sendUserMessage("新".repeat(3001)){};settle();val s=shots.single()
        check(s.parts(0).single{it.first=="user"}.second=="请改成入场\n旧句\n只改本版" && !s.has("新新新") && rows()[1].content!!.length==3001)
    }
    @Test fun edgeAfterCrop()=scenario{
        seed();val before=listOf(ChatMessage("user","旧",pinned=true),ChatMessage("assistant","长".repeat(20)))
        val b=build(before,"p",1);check(b.messages.first().content=="请改成入场\n旧\n只改本版" && b.totalTokens>1)
        authorNote="";val c=build(before,"p",1);check(c.messages.single().content==b.messages.first().content && c.totalTokens>1)
    }
    @Test fun sameIdOverrides(){
        check(merged(parent,child("a"))==listOf("本版") && merged(parent,child("b","a"))==listOf("本版"))
        check(merged(parent,child("a","a")).isEmpty() && merged(parent,child("a",enabled=false)).isEmpty())
    }
    @Test fun reusingOldId(){
        val c=child("b","a");val back=parent.copy(id="back",parentPresetId="next")
        check(merged(parent,c,back)==listOf("本版"))
        check(merged(parent,c,back.copy(modulesJson="""[{"id":"a","override_of":"b","content":"终版"}]""")).isEmpty())
    }
    @Test fun cyclesAndMissing(){
        val c=child("b");val loop=parent.copy(parentPresetId="next")
        check(merged(c)==listOf("本版") && merged(c,loop)==listOf("本版","初版") && merged(loop,c)==listOf("初版","本版"))
    }
    @Test fun sameNameSelection()=scenario(rp){
        seed();presets["alt"]=custom.copy(id="alt",name=old.name,updatedAt=1,presetKind="generation")
        load();settle();check(state.value.globalModules.size==9);send();settle();val s=shots.single()
        check(!s.has("全局条款") && s.head(0).contains("历史位置") && s.head(0).contains("只改本版") && s.parts(0)[1].second==Q)
    }
    @Test fun toggleDestroysOtherFields()=scenario{
        val p=custom.copy(name=old.name,parentPresetId="base",presetKind="generation",paramsJson="{\"top_k\":3}",modelConfigId="X")
        presets["p"]=p;load();settle();toggleModule("H");settle();val a=presets.getValue("p")
        check(a.version==2 && a.parentPresetId==null && a.modelConfigId==null && a.paramsJson=="{}" && a.presetKind=="prompt")
        val all=PE.parsePresetModules(a.modulesJson);check(!all.first().enabled && all.all{it.position=="system_tail" && it.priority==60 && it.type=="custom"})
    }
    @Test fun staleLoadedRow()=scenario{
        presets["g"]=old;load();settle();presets["second"]=custom.copy(id="second",name=old.name,updatedAt=2)
        toggleModule("o");settle();check(presets.getValue("g")==old && state.value.globalModules.single()==Rig.PromptModuleUi("o","全局条款",false))
        check(!presets.getValue("second").modulesJson.contains("指定头"))
    }
    @Test fun missingIds()=scenario{
        presets["g"]=old.copy(modulesJson="""[{"content":"甲"},{"content":"乙"}]""");load();settle()
        check(PE.parsePresetModules(presets.getValue("g").modulesJson).map{it.id}==listOf("module_0","module_1"))
        check(state.value.globalModules.map{it.id}==listOf("",""));deleteModule("");settle();check(state.value.globalModules.isEmpty())
    }
    @Test fun editEntryAndBackup()=scenario{
        val a=e.copy(sortOrder=7,activationConditionsJson="""[{"type":"keyword","value":"仅渡工"}]""",refEntryIdsJson="""["t"]""")
        entries[e.id]=a;val p=custom.copy(parentPresetId="base",presetKind="generation",paramsJson="{\"seed\":4}",modelConfigId="X");presets["p"]=p
        val returned=roundTrip().single();check(a==returned);check(presets.getValue("p")==p.copy(presetKind="prompt",paramsJson="{}",modelConfigId=null))
        entries[e.id]=returned;check(!build(h).messages.first().content.contains(e.content))
        saveEntry("w","e","改题","",a.content,emptyList(),a.regex,0,false,false,null);settle();val b=entries.getValue("e")
        check(b.sortOrder==0 && b.activationConditionsJson=="[]" && b.refEntryIdsJson=="[]" && build(h).messages.first().content.contains(e.content))
    }
    private fun active(text:String,vararg entries:WorldbookEntryEntity,budget:Int=800)=PE.activateEntries(entries.toList(),text,budget).map{it.id}
    @Test fun guardIsNotTrigger(){
        val c=e.copy(regex=null,activationConditionsJson="""[{"type":"regex","value":"八点"}]""")
        check(active(Q,c).isEmpty() && active(Q,c.copy(alwaysActive=true))==listOf("e"))
        check(active("别句",c.copy(alwaysActive=true)).isEmpty() && active(Q,e.copy(regex="[")).isEmpty())
        check(active(Q,e.copy(regex="[",keywordsJson="""["八点"]"""))==listOf("e"))
        listOf("bad","[{}]","[{\"type\":\"unknown\"}]").forEach{check(active(Q,e.copy(activationConditionsJson=it))==listOf("e"))}
    }
    @Test fun joinedWindow()=scenario{
        entries["e"]=e.copy(regex="八点\\n开场")
        val a=listOf(ChatMessage("assistant","八点"),ChatMessage("user","开场"))
        fun hit(n:Int)=build(a+List(n){ChatMessage("assistant","…")}).modules.any{it.type=="worldbook"}
        check(hit(6) && !hit(7))
    }
    @Test fun recursiveDepth(){
        fun r(n:Int,word:String,next:String)=e.copy(id="$n",regex=word,content=next,recursive=true)
        val a=r(1,"八点","灯");val b=r(2,"灯","舟");val c=r(3,"舟","雾");val d=r(4,"雾","河")
        check(active(Q,a,b,c,d)==listOf("1","2","3"))
        check(active(Q,a.copy(refEntryIdsJson="""["2"]"""),b,c,d)==listOf("1","2"))
        check(active(Q,a.copy(content="灯".repeat(6)),b,c,d,budget=1)==listOf("2"))
    }
    @Test fun invisibleConsumes(){
        val mods=PE.parsePresetModules(custom.modulesJson).filter{it.id=="J"}.map{it.copy(priority=120)}
        val x=PE.build(PE.Inputs("正文",null,emptyList(),emptyList(),emptyList(),emptyList(),emptyList(),null,emptyList(),emptyList(),presetModules=mods),4)
        check(x.messages.isEmpty() && x.totalTokens==0 && x.modules.single().type=="history" && x.truncations.isNotEmpty())
    }
    @Test fun topLevelOrExtra(){
        for(nested in listOf(true,false))scenario(named){
            seed(3);val a="""{"input_items":[]}""";add("X",modes[3],params=if(nested)"""{"extra":$a}""" else a)
            send();settle();val b=shots.single().json;check(records.size==1 && rows().first().content==Q)
            check(b.getJSONArray("input").length()==(if(nested)3 else 0) && b.has("input_items")==nested)
            check(shots.single().has("只改本版")==nested && shots.single().has(Q)==nested)
        }
    }
    @Test fun sameAnswerDifferentUse(){
        val marker="只把开场改为入场。";val user="user";val main="system"
        val routes=listOf(start,bound,rp,team,rp,bound,bound,rp,team)
        val out=JSONArray()
        modes.indices.forEach{i->routes.forEachIndexed{k,c->
            val pair=mutableListOf<List<Shot>>()
            for(on in listOf(false,true))scenario(c.copy(promptPresetId=if(k<5)"p" else null)){
                seed(i);presets.clear();authorNote="";persona=Persona()
                if(k==4){autoUpdateRelationship=true;extractModelConfigId="Z"}
                if(on)when(k){
                    6,7->authorNote=marker
                    else->presets["p"]=preset("p","""[{"id":"v","position":"user_suffix","content":"$marker"}]""",if(k<5)"指定" else "全局模块")
                } else if(k<5)presets["p"]=preset("p","[]")
                send();settle();check(rows().first().content==Q && rows().last().content=="晚八点")
                pair.add(shots.toList())
            }
            val (a,b)=pair;check(a.size==b.size && a.size==if(k==3||k==4||k==8)2 else 1)
            val seen=b.mapIndexed{n,s->
                check(s.host==a[n].host && !a[n].has(marker))
                val separate=i==1&&s.json.has("system")||i==2&&s.json.has("systemInstruction")
                val hits=s.parts(i).filter{marker in it.second}.map{it.first}+
                    if(separate && marker in s.head(i))listOf(main) else emptyList()
                check(hits.size<=1 && hits.isNotEmpty()==s.has(marker) && a[n].json.similar(s.json)==hits.isEmpty())
                val actual=hits.singleOrNull()?:"none";check(actual==when{ k==0||k==3&&n==1->"none";k<5->user;else->main })
                if(k<5 && actual==user && !(k==4&&n==1))check(s.parts(i).single{it.first==user}.second=="$Q\n$marker")
                Triple(s.host.first().uppercaseChar(),actual,s.parts(i).indexOfFirst{marker in it.second})
            }
            out.put(JSONObject().put("k",k).put("protocol",modes[i]).put("uses",JSONArray(seen.map{listOf(it.first.toString(),it.second,it.third)})))
        }}
        println("TRIAL="+out)
    }
    @Test fun editAfterOtherSave()=scenario{
        presets["g"]=old;load();settle()
        presets["g"]=old.copy(version=2,modulesJson=old.modulesJson.replace("全局条款","他处保存"))
        addModule("又一次添加");settle();val updated=presets.getValue("g")
        check(updated.version==3 && "他处保存" !in updated.modulesJson && "又一次添加" in updated.modulesJson)
    }
    @Test fun echoedByFirst(){modes.indices.forEach{i->scenario(team.copy(promptPresetId="p")){
        seed(i);respond={s,_->200 to if(s.host=="y.invalid")OK.replace("晚八点","只改本版") else OK}
        send();settle();check(hosts()=="YZ" && shots.all{it.has("只改本版")})
        val first=shots.first().parts(i);val second=shots.last().parts(i)
        check(first.single{it.first=="user"}.second.endsWith("只改本版"))
        check(second.single{it.first=="user"}.second==Q)
        check(second.single{it.second=="只改本版"}.first==if(i==2)"model" else "assistant")
    }}}
    @Test fun pairedWitnessCollision(){modes.indices.forEach{i->
        val marker="只把开场改为入场。";val seen=mutableListOf<String>()
        for(on in listOf(false,true))scenario(named){
            seed(i);presets["p"]=preset("p",if(!on)"[]" else """[{"id":"x","position":"user_suffix","content":"$marker"}]""")
            sendUserMessage(marker){};settle();val s=shots.single();check(s.has(marker));seen+=s.parts(i).single{it.first=="user"}.second
        }
        check(seen==listOf(marker,"$marker\n$marker"))
    }}
    @Test fun naturalBoundary()=scenario(rp){
        add("X");cast=cast.map{it.copy(promptOverride=null,promptPresetId=null,worldId=null)}
        val modules=build(emptyList()).modules;check(modules.map{it.type}==listOf("system","character"))
        val user="稿".repeat(3000-modules.sumOf{it.tokens});sendUserMessage(user){};settle()
        val s=shots.single();val rec=records.single()
        check(s.parts(0).single{it.first=="user"}.second==user && s.parts(0).sumOf{TokenEstimator.estimate(it.second)}==3001)
        check(rec.totalTokens==3001 && rec.budgetTokens==3000 && rec.truncationsJson=="[]")
    }
```

## `derive.py`

```python
from pathlib import Path
import xml.etree.ElementTree as et, json, re
from collections import Counter
root=et.parse('base/app/build/test-results/testDebugUnitTest/TEST-ai.roleplay.ui.chat.R07LayerTest.xml').getroot()
assert all(root.get(k)=='0' for k in ['failures','errors','skipped'])
names=re.findall(r'@Test fun (\w+)',Path('cases.txt').read_text())
assert len(names)==30 and sorted(names)==sorted(t.get('name') for t in root.findall('testcase'))
a=json.loads(root.findtext('system-out').split('TRIAL=',1)[1].splitlines()[0]); assert len(a)==36
c=Counter();group=Counter()
for row in a:
    k,p,u=row['k'], row['protocol'],row['uses'];group[tuple(x[1] for x in u)]+=1
    assert ''.join(x[0] for x in u)==['X','Y','X','YZ','XZ','Y','Y','X','YZ'][k]
    for n,(host,role,index) in enumerate(u):
        sep=p in ('anthropic','gemini'); loc=-1 if role=='none' or role=='system' and sep else 0 if role=='user' and sep else 1 if role=='user' else 2 if k in (6,7) else 0
        assert index==loc,(row,n,loc);c[role,index]+=1
print('protocol cases',dict(group),'message position',dict(c))
assert len({(r['protocol'],r['k']) for r in a})==36
Path('trial.json').write_text(json.dumps(a))
```

## `margin.cjs`

```javascript
const { chromium } = require(process.env.PW), assert=require('node:assert/strict');
const data= require('./trial.json');
const windows=[[320,568],[360,640],[390,760],[430,920],[600,870],[760,380],
               [320,600,160],[360,640,200],[390,336],[320,320,200]];
const html=`<!DOCTYPE html><html lang="zh"><meta charset="UTF-8"><style>
*{box-sizing:border-box;overflow-wrap:anywhere;overflow-anchor:none}
body{margin:0;color:#252324;font:1rem/1.5 sans-serif}main{padding:12px 16px}
h1{margin:0;font:600 1.1rem/1.4 sans-serif}p{margin:6px 0}
button,textarea{display:block;text-align:left;background:none;color:inherit;width:100%;
 font:inherit;min-height:48px;border:none;border-bottom:1px solid #666;padding:8px 0}
textarea{min-height:5em}button:focus{outline:2px solid #0d6761;outline-offset:-2px}
section{padding:10px 0 10px 10px;border-left:3px solid #0d6761}strong{font-family:serif}
</style><main></main></html>`;
function trial({row,zoom,style,long}){
 const {k,uses,protocol}=row,root=document.querySelector('main'),result={};
 const check=(x,s)=>{if(!x)throw Error([k,protocol,zoom,style,s].join(':'))};
 const Q='简报：八点开场。',M='只把开场改为入场。',src=k<5?'指定后缀':k==6||k==7?'作者注释':'全局模块';
 document.documentElement.style.fontSize=zoom+'%';
 function elem(tag,txt,to=root){const n=document.createElement(tag);n.textContent=txt;to.append(n);return n}
 const visible=n=>{const r=n.getBoundingClientRect();return r.top>=-.5&&r.bottom<=innerHeight+.5};
 const geom=()=>{check(document.documentElement.scrollWidth<=innerWidth,'overflow');
  for(const b of root.querySelectorAll('button'))check(b.offsetHeight>=48 && b.offsetWidth>=48,'size')};
 const names=uses.map(([site],n)=>`${long?'周五读书夜复核组（同名，晚场）·':''}${site}站 · ${k===4&&n?'后台关系提取':k===3||k===8?n?'旅客':'渡工':k===1||k===5||k===6?'智能体':!k?'普通回答':'角色回答'}`);
 const key=['draft','branch','preset','participant','host','purpose','permission','protocol'];
 const frame=Object.fromEntries(key.map(v=>[v,1]));let current={...frame},editor,act,spot,btns,proof;
 let saved=['',0,0,'none'];
 function draft(){root.replaceChildren();elem('h1','读书夜 · 第七稿');elem('p',Q);
  editor=elem('textarea',saved[0]);editor.focus();editor.setSelectionRange(...saved.slice(1));
  act=elem('button','看本地对照');act.onclick=open}
 function stop(){root.replaceChildren();elem('h1','条件有变，回原稿重核');scrollTo(0,0)}
 function live(){return key.every(v=>current[v]===frame[v])}
 function open(){if(!live())return stop();saved=[editor.value,editor.selectionStart,editor.selectionEnd,editor.selectionDirection];root.replaceChildren();
  elem('h1','本地对照 · 未发送');elem('p',`未改原句　${Q}`);spot=elem('p',`${src}　${M}`);
  btns=uses.map(([site,role],n)=>{const verb=role==='none'?'没有这条要求':role==='system'?'并入系统指令':k===4&&n?'进入提取用转述':'附在用户原句后';
   const b=elem('button',names[n]+'　'+verb);b.setAttribute('aria-expanded','false');b.onclick=()=>expand(n);return b});
  act=elem('button','回到草稿');act.onclick=draft;scrollTo(0,0);geom()}
 function expand(n){if(!live())return stop();const [site,role,index]=uses[n];
  proof=document.createElement('section');proof.tabIndex=-1;
  const field=role==='none'?'两次请求体相同':index===-1?protocol==='gemini'?'systemInstruction':'system':
   `${protocol==='gemini'?'contents':protocol==='codex'?'input':'messages'} 第${index+1}项 · ${role}`;
  elem('strong',`${names[n]}　${protocol}`,proof);elem('p',field,proof);
  elem('p',role==='none'?Q:role==='user'?(n&&k===4?'背景中转述：':'')+Q+' '+M:'系统中含：'+M,proof);
  const close=elem('button','收回对照',proof);close.onclick=()=>{
   if(!live())return stop();proof.remove();btns[n].setAttribute('aria-expanded','false');btns[n].focus({preventScroll:true});btns[n].scrollIntoView({block:'nearest'})};
  btns[n].setAttribute('aria-expanded','true');btns[style?btns.length-1:n].after(proof);geom()}
 draft();editor.value=M;editor.setSelectionRange(2,4,'backward');act.click();result.initial=btns.every(visible);
 const mark=btns[0].getBoundingClientRect().top,ready=visible(btns[0]),y0=scrollY;btns[0].focus({preventScroll:true});btns[0].click();
 result.all=btns.every(visible);result.rule=visible(spot)&&result.all;result.full=result.rule&&visible(proof);
 result.move=Math.round(Math.abs(btns[0].getBoundingClientRect().top-mark));
 proof.focus({preventScroll:true});proof.scrollIntoView({block:'nearest'});
 result.proof=visible(proof);result.origin=result.proof&&visible(btns[0]);result.withRule=result.origin&&visible(spot);
 result.both=result.origin&&btns.every(visible);result.proofHeight=Math.round(proof.getBoundingClientRect().height);
 proof.querySelector('button').click();check(document.activeElement===btns[0],'focus');result.returned=visible(btns[0]);
 result.displacement=Math.round(Math.abs(btns[0].getBoundingClientRect().top-mark));
 result.held=result.displacement<=1;result.ready=ready;
 if(ready)scrollTo(0,y0);
 result.recovered=visible(btns[0])&&Math.abs(btns[0].getBoundingClientRect().top-mark)<=1;
 result.revealed=visible(btns[0]);
 act.click();check(editor.value===M && document.activeElement===editor && editor.selectionDirection==='backward' && editor.selectionStart===2 && editor.selectionEnd===4,'draft');
 for(const v of key){current={...frame};open();current[v]++;btns[0].click();check(!root.textContent.includes(M)&&!root.querySelector('button'),'stale')}
 return result;
}
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try{const p=await b.newPage({deviceScaleFactor:2}),out=[],errors=[];
 p.on('pageerror',x=>errors.push(String(x)));await p.route('**/*',r=>{errors.push('network');r.abort()});await p.setContent(html);
 for(const [width,height,zoom=100] of windows){await p.setViewportSize({width,height});
  for(const long of [false,true])for(const style of [0,1])for(const row of data){
   const res=await p.evaluate(trial,{row,zoom,style,long});out.push({n:row.uses.length,k:row.k,long,style,width,height,zoom,...res});
  }}
 assert.deepEqual(errors,[]);console.log(b.version(),out.length);
 const fields=['initial','all','rule','full','proof','origin','withRule','both','returned','ready','held','recovered','revealed'];
 console.log('n long style N',...fields,'maxMove','maxDisplaced');
 for(const n of [1,2])for(const long of [false,true])for(const style of [0,1]){
   const s=out.filter(r=>r.n===n&&r.long===long&&r.style===style);
   console.log(n,+long,style,s.length,...fields.map(f=>s.filter(x=>x[f]).length),Math.max(...s.map(x=>x.move)),Math.max(...s.map(x=>x.displacement)));
   if(n===2)for(const key of ['all','origin','withRule','both','held']){
     const counts=windows.map(([w,h,z=100])=>s.filter(x=>x.width===w&&x.height===h&&x.zoom===z&&x[key]).length);
     assert.equal(counts.reduce((a,b)=>a+b),s.filter(x=>x[key]).length);console.log(key,...counts)
   }
 }
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
```

## #39　独立复跑，及“取走一句”的副作用

新临时归档从上述四个代码块复跑。07:48:11 基线 89 套 963 项 0 错/败/跳过，调试包 20,095,133 字节。07:48:45 附加 30 项，07:48:52 网页 1440 条，`trial.json` 与网页汇总日志分别同 #38 逐字节相同。**不是第二份独立产品实现**。补验首次把两个含同名私有类的 Kotlin 试件放进同包，编译失败；移开原试件，07:50:53 新旧合在一个 `R07PulseTest` 中 **33 项**均过、方法名逐一核 XML。回程脚本首两次匹配缩进失败，修正后 07:52:14 得下列结果。

先完成上文四段，不改它们。把下面两段另存 `$d/pulse.txt` 与 `$d/reentry.py`。从 `$d` 执行。与首次运行等价，也可不用改类名，只保留一个合并后的测试类；不要在真实工作目录执行。

```sh
set -eo pipefail
cd base
mv app/src/test/java/ai/roleplay/ui/chat/R07LayerTest.kt ../R07LayerTest.kt.first
python3 - <<'PY'
from pathlib import Path
s=Path('../make.py').read_text().replace("Path('../cases.txt').read_text()","Path('../cases.txt').read_text()+Path('../pulse.txt').read_text()").replace('R07LayerTest','R07PulseTest')
assert not Path('app/src/test/java/ai/roleplay/ui/chat/R07PulseTest.kt').exists()
exec(s)
PY
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests 'ai.roleplay.ui.chat.R07PulseTest'
python3 - <<'PY'
import pathlib,re,xml.etree.ElementTree as E
p=pathlib.Path('app/build/test-results/testDebugUnitTest/TEST-ai.roleplay.ui.chat.R07PulseTest.xml')
a=E.parse(p).getroot()
n=re.findall(r'@Test fun (\w+)',pathlib.Path('../cases.txt').read_text()+pathlib.Path('../pulse.txt').read_text())
assert len(n)==33 and sorted(n)==sorted(x.get('name') for x in a.findall('testcase'))
assert all(a.get(k)=='0' for k in ('errors','failures','skipped'))
print(*[x for x in a.findtext('system-out').splitlines() if x.startswith('SWAP ')],sep='\n')
PY
cd ..
python3 reentry.py
node reentry.cjs
```

### `pulse.txt`

`SWAP` 后依次为协议索引、余量、开关、问题长度、总估算、裁剪记录。`0..3` 均为：9 开/关 `2937 3001 移除世界书` / `2937 2997 []`；12 开/关 `2934 3002 截断世界书` / `2934 2994 []`；16 开/关 `2930 2999 []` / `2930 2990 []`。每次独立起空历史，不是同一会话二次发言。模块 ID 由生产函数随机生成，按单条内容与启用状态核，不要求 ID 或写入时间相同。单条标题在两边都出现并不证明包含相同正文。`useBoundEditor` 用设置页相同的添加与切换函数，不用导入的复杂预设；`sameRuleDifferentCaller` 用原试件的普通全局行，核原回答重生与构建记录的差异。均沿用上述内存替身。

```kotlin
    @Test fun lessRuleMoreWorld(){
        val marker="只把开场改为入场。";val lamp="【灯】青白"
        check(TokenEstimator.estimate(marker)==9 && TokenEstimator.estimate(lamp)==5)
        modes.indices.forEach{i->for(gap in listOf(9,12,16)){
            val written=mutableListOf<String>()
            for(on in listOf(true,false))scenario(rp){
                seed(i);authorNote="";persona=Persona();presets.clear();load();settle()
                addModule(marker);settle();val clause=state.value.globalModules.single()
                if(!on){toggleModule(clause.id);settle()}
                check(state.value.globalModules.single().enabled==on)
                entries["e"]=e.copy(title="灯",content="青白")
                val weight=build(emptyList()).modules.filter{it.type=="system"||it.type=="character"}.sumOf{it.tokens}
                val text=Q+"稿".repeat(3000-weight-gap-TokenEstimator.estimate(Q));written+=text
                sendUserMessage(text){};settle();val s=shots.single();val rec=records.single()
                val top=s.head(i);val short=on&&gap<14
                check(top.contains(marker)==on && top.contains(lamp)==!short)
                check(top.contains("【灯】…")== (on&&gap==12))
                check(rec.modulesJson.contains("世界书")==(!on||gap!=9))
                check(rec.modulesJson.contains("「灯」")==(!on||gap!=9))
                check(rec.truncationsJson!="[]"==short)
                check(rows().first().content==text && s.parts(i).single{it.first=="user"}.second==text)
                println("SWAP $i $gap $on ${text.length} ${rec.totalTokens} ${rec.truncationsJson}")
            }
            check(written.distinct().size==1)
        }}
    }
    @Test fun useBoundEditor(){
        val marker="只把开场改为入场。"
        modes.indices.forEach{i->listOf(start,bound).forEach{c->for(on in listOf(true,false))scenario(c){
            seed(i);presets.clear();load();settle();addModule(marker);settle()
            if(!on){toggleModule(state.value.globalModules.single().id);settle()}
            send();settle();val s=shots.single()
            check(s.has(marker)==(on&&c==bound) && (s.has("尾注标志")&&s.has("小街"))==(c==bound))
            check(s.parts(i).single{it.first=="user"}.second==Q)
        }}}
    }
    @Test fun sameRuleDifferentCaller(){
        modes.indices.forEach{i->scenario(bound){
            seed(i);send();settle();val mid=rows().last().messageId
            val before=records.single();check(hosts()=="Y" && shots.single().has("尾注标志"))
            regenerateMessage(mid);settle();val b=shots.last()
            check(hosts()=="YX" && !b.has("小街") && !b.has("尾注标志") && !b.has("全局条款"))
            check(before==records.single())
            check(b.parts(i).single{it.first=="user"}.second==Q)
        }}
    }
```

### `reentry.py`

只替换 `margin.cjs` 中的操作驱动和外层计数，不替换 `draft / open / expand / stop`。k4、四协议、长名、两种位置、360×640、100% 字号，已展开后一次只改一个信号。输出 `detail 64 64 0 64`、`draft 64 64 64 0`：各路线的总数、操作前旧详情和要求仍在 DOM、恢复旧文字焦点与选区、无文本框无按钮且原句要求不在页面文本的次数。**不量滚动几何或曝光时长，不等于清理内存、验证权限或发现应用安全事故。**

```python
from pathlib import Path
s=Path('margin.cjs').read_text()
start=s.index(' draft();editor.value=M;'); end=s.index(' return result;',start)
loop=s.index('for(const [width,height,zoom=100]'); close=s.index('}finally{await b.close()}')
out=s[:start]+'''  const each=[];
  for(const v of key){
   for(const mode of ['detail','draft']){
    current={...frame};draft();editor.value=M;editor.setSelectionRange(2,4,'backward');
    act.click();btns[0].click();current[v]++;
    const still=root.contains(proof)&&root.textContent.includes(M);
    (mode==='detail'?proof.querySelector('button'):act).click();
    const field=root.querySelector('textarea');
    each.push([v,mode,still,!!field&&field.value===M&&document.activeElement===field&&
      field.selectionStart===2&&field.selectionEnd===4&&field.selectionDirection==='backward',
      !field&&!root.querySelector('button')&&!root.textContent.includes(M)]);
   }
  }
  result.each=each;
'''+s[end:loop]+'''  await p.setViewportSize({width:360,height:640});
  for(const row of data.filter(r=>r.k===4))for(const style of [0,1]){
   const res=await p.evaluate(trial,{row,zoom:100,style,long:true});out.push(...res.each);
  }
  assert.deepEqual(errors,[]);assert.equal(out.length,128);
  for(const mode of ['detail','draft']){
   const part=out.filter(x=>x[1]===mode);assert.equal(new Set(part.map(x=>x[0])).size,8);
   console.log(mode,part.length,...[2,3,4].map(i=>part.filter(x=>x[i]).length));
  }
'''+s[close:]
Path('reentry.cjs').write_text(out)
```
