# 复现：快问、搜索与两处找回

**[进入与重开的取舍](26-return.md) · #37**。冻结 `068063e`，`app` 同 `6228b71`。下列是研究试件，用来复现边界，不向产品写入任何改动，也不把缺陷固化成期望行为。只在新建的临时目录执行，不要连接用户设备、模型、搜索服务或真实资料。所有时间为 2027-01-01 +0800，取自各次实跑。

## 先分清基线和三种局部证据

- `06:52:51` 离线禁构建缓存归档，89 套 963 测，0 失败、错误、跳过，`assembleDebug` 20,095,133 字节。**先做此步，以下额外试验不是原套件的一部分。**
- `06:57:40` Python 3.12.15 / SQLite 3.53.1，v14 表及索引、外键开、KSP 的五条插入和整条查询；人工安排两次写之间停止。**一条转义符的对照只在内存改 SQL 字符串**，不是改源码，不是 Android Room 验证。空分支与有正文未命中分开；错误和零条不是同一结果。
- `06:59:19` 9 项 JVM，`07:07:32` 加强关闭搜索前已有结果断言后重跑，同一组不累加。复用 [18 §1](18-attempt-probes.md) 冻结版生成器：只执行已核对的 Python 前段，保留生产代码摘编与其内存组件、应用层拦截器（不调用 `proceed`）和假回复。增摘 `ChatScreen:718–722,742–766,1124,1473–1483`，用普通字符串代替 Compose 状态，`searchBlocked=false` 对应普通 CHAT。`refresh` 空实现，真实 `ChatHistory` 单独调用，映射仅保留测试所需字段。不包办生命周期、调度、Room 事务或真实来源的核验。`searchMessages` 用内存 contains，不经 SQL；失败和延迟用钩子注入，识别**若能查到以后仍会怎样**。`twoControllersOneCache` 只手工向同一缓存写入另一值，并非真开第二 VM。
- `07:05:00` 无头浏览器原生会话历史对照。`07:06:19` 跨页脚本最终 960 组；早期一次空选区数组导致 DOM 操作失败，已改 `[0,0]`；07:02:37 360 组后加长名，07:03:42 和 07:04:42 各 720 组，发现让控件滚到焦点会改变同屏判断；最终分开量焦点前后并加按需重题。只报最终一批。没有截屏、受试者或 Android 操作。

## 怎么跑

需已缓存的 Gradle 依赖与 SDK。仓库根运行。把以下五个代码块按小标题存入 `$d`（**不是** `$d/base`）。`PW` 指已安装的 Playwright 模块，`CHROME` 指本地无头可执行文件。此处 Node 24.22.3 / Playwright 1.65.1 / Chromium 159.0.8154.6，禁 GPU；跨页实验 DPR 2，几何单位 CSS px。字体和浏览器升级需重计。复用生成器前核实版本；不要对来历不明的文档执行 `exec`。

```sh
set -eo pipefail
d=$(mktemp -d) && mkdir "$d/base"
git archive 068063e | tar -x -C "$d/base"
# 在这里保存下方五个脚本或文本
cd "$d/base"
printf 'sdk.dir=/root/android-sdk\n' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
python3 ../sql.py
python3 ../make.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests ai.roleplay.ui.chat.R07ReentryTest
cd ..
# export PW=... CHROME=...
node history.cjs
node compare.cjs
```

### sql.py

```python
from pathlib import Path
import json, sqlite3, re
p=Path('app')
schema=json.loads((p/'schemas/ai.roleplay.data.db.AppDatabase/14.json').read_text())['database']
k=(p/'build/generated/ksp/debug/java/ai/roleplay/data/db/dao/MessageDao_Impl.java').read_text().splitlines()
db=sqlite3.connect(':memory:')
db.execute('pragma foreign_keys=ON')
for e in schema['entities']:
    for row in [e,*e['indices']]:
        db.execute(row['createSql'].replace('${TABLE_NAME}', e['tableName']))
# These generated Java literals have the same escapes as JSON. Decode once.
def decode(line):return json.loads(line[line.index('"'):line.rindex('"')+1])
def add(line,*v):return db.execute(decode(k[line-1]),v)
q=''.join(map(decode,k[1361:1370]))
assert q.count("ESCAPE '\\\\'")==1 and q.count('?')==3
control=q.replace("ESCAPE '\\\\'", "ESCAPE '\\'")
def search(sql,term,branch='b'):
    t=term.replace('\\','\\\\').replace('%','\\%').replace('_','\\_')
    return [r[1] for r in db.execute(sql,(branch,t,200))]
add(97,'c','简报','CHAT','b',None,None,None,0,'[]','fixed',None,0,'{}',1,1)
db.commit()
# Forced stop between two DAO commits, not real process death.
assert db.execute('pragma foreign_key_check').fetchall()==[]
assert db.execute('select count(*) from conversations c left join branches b on c.activeBranchId=b.id where b.id is null').fetchone()==(1,)
print('gap: one current branch missing, no FK warning')
for b in ['b','alt']:add(146,b,'c','同名',None,None,None,int(b=='b'),1)
assert search(q,'入场')==[]
for n,text in enumerate(('八点入场','100%', 'a_b', 'a\\b','入场'),1):
    add(179,'m'+str(n),'c',None,'USER',1)
    add(200,'v'+str(n),'m'+str(n),text,'text','{}','USER_INPUT',None,None,'{}',1)
    add(234,'b',n,'m'+str(n),'v'+str(n),int(n==5),n,0)
add(200,'v6','m1','八点开场','text','{}','USER_EDIT',None,None,'{}',1)
add(234,'alt',1,'m1','v6',0,1,0)
assert not db.execute('pragma foreign_key_check').fetchall()
for term,hit in [('入场',[1]),('开场',[]),('%',[2]),('_',[3]),('\\',[4])]:
    try:search(q,term)
    except sqlite3.OperationalError as err:
        assert 'ESCAPE expression must be a single character' in str(err)
        print(repr(term),str(err),'control',search(control,term))
    else:raise AssertionError(term)
    assert search(control,term)==hit
assert search(control,'入场','alt')==[] and search(control,'开场','alt')==[1]
print(sqlite3.sqlite_version, 'same message id, old hit inapplicable to other branch')
```

### make.py

```python
from pathlib import Path
s=Path('docs/research/review07/18-attempt-probes.md').read_text().split('```python\n',1)[1].split('\n```')[0]
s=s.split("code=code.replace('@@tests@@'")[0]
exec(s)
def sub(x,y):
    global code
    assert code.count(x)==1,x
    code=code.replace(x,y)
sub('    fun stage()=', '''    val draftCache=ConcurrentHashMap<String,String>()
    val branches=BranchUseCase(messageStore)
    var input=""
    val searchBlocked=false
    val vm get()=this
    fun type(text:String){input=text;saveDraft(text)}
    var queryHook:(String)->Unit={}
    var beforeWrite:suspend ()->Unit={}
    fun history()=ChatHistory("c",messageStore,FakeRegistryDao(),{r->
        ChatUiMessage(r.messageId,r.content!!,true,SpeakerType.USER,messageId=r.messageId,versionId=r.versionId)
    })
'''+chat((718,722),(742,766),(1124,1124),(1473,1483))+'''    fun stage()=''')
sub('        override fun setModelConfig','''        override fun searchMessages(branchId:String,query:String,limit:Int):List<SearchHitRow>{
            queryHook(query); return memory.searchMessages(branchId,query,limit)
        }
        override fun setModelConfig''')
sub('withTransaction(block:suspend ()->T)=block()', 'withTransaction(block:suspend ()->T):T{beforeWrite();return block()}')
sub('class R07RouteTest','class R07ReentryTest')
sub('@@tests@@',Path('../cases.txt').read_text())
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07ReentryTest.kt')
assert not t.exists()
t.write_text(code)
```

### cases.txt

```kotlin
    @Test fun noModelThenAskAnother() {
        modes.forEachIndexed{i,m->scenario(start.copy(modelConfigId=null)) {
            add("X",m);respond={_,_->200 to listOf(O,A,G,C)[i]}
            type(Q);sendInput();settle()
            check(input=="" && getDraft()=="" && rows().single().content==Q)
            check(shots.isEmpty() && error.value!!.contains("未配置模型"))
            setModelConfig("X");settle();check(shots.isEmpty())
            type("ANOTHER");sendInput();settle()
            check(shots.single().has(Q) && shots.single().has("ANOTHER"))
            check(rows().size==3)
        }}
    }
    @Test fun noModelThenRetry()=scenario(start.copy(modelConfigId=null)) {
        add("X");stage();type(Q);sendInput();settle()
        check(rows().single().content==Q && shots.isEmpty() && error.value!!.contains("重新搜索"))
        setModelConfig("X");settle();retryLastGeneration();settle()
        check(shots.single().has(Q) && !shots.single().has("SEARCH-ONLY") && rows().size==2)
    }
    @Test fun changeBranchBeforeSend()=scenario {
        add("X");val other=branches.forkFrom("c",null,"主")
        switchBranch("b");settle();type("B-DRAFT");stage();switchBranch(other.id);settle()
        check(input==getDraft() && input=="B-DRAFT");sendInput();settle()
        check(shots.single().has("SEARCH-ONLY") && shots.single().has("B-DRAFT"))
        check(rows().isEmpty() && messageStore.branchMessagesWithContent(other.id).first().content=="B-DRAFT")
    }
    @Test fun sameTextNewEdit() {
        listOf("OTHER",Q).forEach{second->scenario {
            add("X");val gate=CompletableDeferred<Unit>()
            beforeWrite={gate.await()};type(Q);sendInput();type("TEMP");type(second)
            gate.complete(Unit);settle()
            check(shots.size==1 && rows().first().content==Q)
            check(getDraft()==input && input==if(second==Q) "" else second)
        }}
    }
    @Test fun twoControllersOneCache()=scenario {
        add("X");val gate=CompletableDeferred<Unit>()
        beforeWrite={gate.await()};type(Q);sendInput()
        // stand-in for another controller writing this same conversation cache
        draftCache["c"]="NEW";gate.complete(Unit);settle()
        check(shots.size==1 && getDraft().isEmpty())
    }
    @Test fun swallowedFailure()=scenario {
        insertDelete.appendMessage("c",Q,SpeakerType.USER)
        searchInConversation("读书夜");settle();check(searchHits.value.size==1)
        queryHook={error("query failed")};searchInConversation("读书夜");settle()
        check(searchHits.value.isEmpty() && error.value==null)
    }
    @Test fun lateSearchAfterClose()=scenario {
        insertDelete.appendMessage("c",Q,SpeakerType.USER)
        searchInConversation("开始");settle();check(searchHits.value.single().snippet==Q)
        val ready=CompletableDeferred<Unit>();val release=CountDownLatch(1)
        queryHook={ready.complete(Unit);check(release.await(5,TimeUnit.SECONDS))}
        searchInConversation("读书夜");ready.await();searchInConversation("");yield()
        check(searchHits.value.isEmpty());release.countDown();settle()
        check(searchHits.value.single().snippet==Q)
    }
    @Test fun sameMessageOtherVersion()=scenario {
        val (id,v)=insertDelete.appendMessage("c",Q,SpeakerType.USER)
        searchInConversation("读书夜");settle();val hit=searchHits.value.single()
        val branch=branches.forkFrom("c",id,"主")
        messageStore.createVersion(messageStore.getVersion(v)!!.copy(id="new",content="只写天气"))
        messageStore.pinVersion(branch.id,id,"new")
        val h=history();h.reload()
        val target=h.window.value.messages.single{it.messageId==hit.messageId}
        check(target.versionId!="" && target.versionId!=v && "读书夜" !in target.content)
        check(searchHits.value.single()==hit)
    }
    @Test fun beyondTenPages()=scenario {
        insertDelete.appendMessage("c",Q,SpeakerType.USER)
        repeat(2200){insertDelete.appendMessage("c","另",SpeakerType.USER)}
        val h=history();h.reload();check(h.window.value.floor==2001)
        searchInConversation("读书夜");settle();val hit=searchHits.value.single()
        h.older(hit.position);check(h.window.value.floor==1 && h.window.value.messages.none{it.messageId==hit.messageId})
        h.older();check(h.window.value.messages.first().messageId==hit.messageId)
        h.reload();check(h.window.value.floor==2001 && h.window.value.messages.size==200)
    }
```

### history.cjs

```js
const {chromium}=require(process.env.PW);
const assert=require('node:assert/strict');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try{
   const p=await browser.newPage();let requests=0;
   await p.route('**/*',r=>{requests++;r.abort()});
   const result=await p.evaluate(async()=>{
     const step=async()=>new Promise(resolve=>{
       addEventListener('popstate',()=>resolve(history.state.name),{once:true});history.back();
     });
     history.replaceState({name:'root'},'');
     const push=name=>history.pushState({name},'');
     push('draft');push('source');const before=history.length;
     const back=await step();push('other');const after=history.length;
     return {before,after,back,rest:[history.state.name,await step(),await step()]};
   });
   assert.equal(requests,0);console.log(result);
   assert.deepEqual(result,{before:3,after:3,back:'draft',rest:['other','draft','root']});
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
```

### compare.cjs

输出前四列：长名压力否/是、入口 0/1/2（阅读、工作、参与者）、题 0/1/2/3（简报、换视角、跨场次、跨作品）、回程 0/1/2/3（仅原组、逐项重题、共题、按需重题）。同题十窗口合计，`heights` 是每个窗口的整个 `main` 外框，不能替代子项同屏。`quick` 是直接问入口，`empty` 为无接收方时输入与配置操作，`start` 为目标分组入口可见。`common` 同组直接有两项、`together` 两项初次同屏，`indexWrong` 把同组另一条提到前面后再用旧按钮序号所指是否已错。`fit` 重开后两项同屏，`after` 聚焦工作项后同屏，`complete` 此时还看得到标题与返回。再聚焦查阅项，`second` 只查该项完整，`named` 还要求它自身带共同字段或整行标题可见。可见按竖向外框 ±0.5，`measure` 在指定节点检查水平宽度和按钮外框；不测遮盖、命中意愿、阅读理解或实际用时。

**重要局限**：脚本知道正确的入口与关系，DOM 直接点击、人工 Escape 事件与选区赋值；不是自动找到证据。换题后按指定记录重开，局部状态先序列化再还原，未关浏览器进程或验证磁盘、权限、并发、冲突、真实系统返回、真实保存或真实发送。其他对象无编辑器，不是两份可并行编辑的文稿。`pending` 只是没有被查阅改变的布尔值。普通与长名只换三轴标签；短语按虚构材料指定，不代表 AI 能判断。`rows` 中两位同名阿芜是不同人，读者是有权比较两场戏的作者，不是角色视角的真实访问控制。

```js
const assert = require('node:assert/strict');
const { chromium } = require(process.env.PW);
const windows = [[320,568],[360,640],[390,760],[430,920],[600,870],[760,380],
                 [320,600,160],[360,640,200],[390,336],[320,320,200]];
const html = `<meta charset="utf-8"><meta name="viewport" content="width=device-width">
<style>*{box-sizing:border-box;overflow-anchor:none}body{margin:0 auto;max-width:600px;
 font:1rem/1.5 sans-serif;color:#182323;background:#f6f4ed;overflow-wrap:anywhere}
main{padding:12px}button,textarea{font:inherit;text-align:start;color:inherit;display:block;
 width:100%;min-height:48px;min-width:48px;padding:10px;border:none;border-bottom:1px solid;
 background:none;white-space:normal;overflow-wrap:anywhere}button:focus{outline:2px solid #08645f;
 outline-offset:-2px}b,span{display:block}span{font-family:serif}p{margin:8px 0}
textarea{height:5em;border:1px solid}h1{font:600 1.125rem/1.5 sans-serif;margin:8px 0}
</style><main></main>`;
// Columns A (reading), B (work), C (participant). Synthetic primary keys never change.
const base = [
 ['读书夜·排期','周五·简报','林澈·编辑','转交待定','开场未定。新提议交给乙站，尚未同意。'],
 ['读书夜·核对','周五·简报','林澈·复核','原件已核','通知第七版只写八点入场。'],
 ['读书夜·排期','周五·海报','林澈·复核','沿用存疑','海报旧稿仍写八点开场。'],
 ['读书夜·核对','周五·海报','林澈·编辑','保留原答','先看原件，海报暂不改。'],
 ['北渡·岸边','渡口·初遇','阿芜·旅客','只见信封','她抬起手，又缩了回去。'],
 ['北渡·船上','渡口·初遇','阿芜·渡工','已经读信','渡工把信重新封好。'],
 ['北渡·岸边','渡口·重逢','阿芜·渡工','渡工没说','他只说江水涨了。'],
 ['北渡·船上','渡口·重逢','阿芜·旅客','后来读信','她在船上拆了信，才知道归期。']
];
const jobs = [[0,1,'回到核过的原句'],[4,5,'改看初遇时的渡工'],
              [4,7,'比较旅客后来所见'],[0,2,'排期还提到哪份旧稿？']];
const long=base.map(row=>row.map((s,i)=>i<3?s.replace('·',
  ['（补记，按早期口述重新整理）·','（系列修订本，内部校样）·','（同名，旧版沿用此名）·'][i]):s));
for(const rows of [base,long])for(const axis of [0,1,2]){
  const key=i=>rows[i][axis], groups=new Set(rows.map(x=>x[axis]));
  let n=0,same=0;
  for(let i=0;i<8;i++)for(let j=i+1;j<8;j++)if((i<4)===(j<4)){n++;if(key(i)===key(j))same++}
  assert.deepEqual([n,same,groups.size,new Set([...groups].map(x=>x.split('·')[0])).size],[12,4,4,2]);
}
function scenario({rows,jobs,axis,task,plan,size}) {
 const root=document.querySelector('main'), result={};
 document.documentElement.style.fontSize=size+'%';
 const ok=(condition,what)=>{if(!condition)throw Error(`${axis}/${task}/${plan}: ${what}`)};
 const el=id=>document.getElementById(id), visible=x=>{
   const r=x.getBoundingClientRect();return r.top>=-0.5 && r.bottom<=innerHeight+0.5;
 };
 const escape=()=>document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape'}));
 let back=()=>{};document.onkeydown=e=>{if(e.key==='Escape')back()};
 function measure(){
   ok(document.documentElement.scrollWidth<=innerWidth,'x overflow');
   for(const b of root.querySelectorAll('button'))ok(b.offsetHeight>=48&&b.offsetWidth>=48,'button');
 }
 function page(title,ret){root.replaceChildren();scrollTo(0,0);back=ret||(()=>{});
   if(ret)put('button','back','返回',ret);put('h1','title',title)}
 function put(type,id,text,fn,parent=root){const n=document.createElement(type);
   n.id=id;n.textContent=text;if(fn)n.onclick=fn;parent.append(n);return n}
 function focus(id){el(id).focus({preventScroll:true});el(id).scrollIntoView({block:'nearest'})}
 const [lead,peer,verb]=jobs[task];
 const shared=rows[lead].findIndex((x,j)=>j<3&&x===rows[peer][j]);
 ok(shared>=0,'no shared group');
 // Each return moves a different row to the front. A row keeps its identity, not its index.
 let order=[4,0,5,3,1,6,2,7], state={draft:'',selection:[0,0],read:null,work:lead,
     version:2,source:7,actor:lead?'guest':'editor',recipient:'X',pending:true};
 let actual={}, active='';
 const key=i=>rows[i][axis],group=i=>'g'+rows.findIndex(x=>x[axis]===key(i));
 function home(){page(['对话','稿件','参与者'][axis]);
   put('button','quick','直接问',()=>{page('直接问',home);put('textarea','ask','');
     put('button','choose','未选接收方 · 配置后再问',()=>{page('配置',()=>elHomeAsk());
       put('p','hint','未配置。未发出。')});focus('ask')});
   for(const label of new Set(order.map(key))){const i=order.find(n=>key(n)===label);
     put('button',group(i),label,()=>list(i))}
 }
 let temp='';function elHomeAsk(){home();el('quick').click();el('ask').value=temp}
 function card(i,omit=axis,ret){const a=put('button','r'+i,'',()=>detail(i,ret));
   put('b','name'+i,rows[i].slice(0,3).filter((_,n)=>n!==omit).join(' · '),null,a);
   put('span','text'+i,rows[i].slice(3).join('　'),null,a)}
 function list(i){page(key(i),()=>{home();focus(group(i))});
   for(const n of order.filter(n=>key(n)===key(i)))card(n)}
 function detail(i,ret){active='r'+i;page(rows[i][3],ret||(()=>{list(i);focus('r'+i)}));
   put('b','who',rows[i].slice(0,3).join(' · '));
   put('p','body',rows[i][4]);if(i!==state.work)return;
   const d=put('textarea','draft','');d.value=state.draft;
   d.setSelectionRange(...state.selection);put('button','read',verb,()=>{
     state.draft=d.value;state.selection=[d.selectionStart,d.selectionEnd];state.read=peer;
     page(rows[peer][3],()=>{detail(i,ret);focus('read')});
     put('b','who',rows[peer].slice(0,3).join(' · '));put('p','quote',rows[peer][4])})}
 function reopen(saved,flag){root.replaceChildren();active='';state=JSON.parse(saved);
   actual={work:lead,read:peer,version:2,source:7,actor:lead?'guest':'editor',recipient:'X',access:true,...flag};
   page('回到上次',home);
   if(!actual.access||actual.actor!==state.actor||actual.work!==state.work||actual.read!==state.read){put('p','stop','不可用');return}
   if(actual.version!==state.version||actual.source!==state.source){put('p','stop','原版不可核');return}
   if(actual.recipient!==state.recipient){put('p','stop','去向有变');return}
   if(plan===0){list(state.work)}
   else {
     function set(full){
       page(full?'回到上次':rows[lead][shared],home);
       for(const i of [state.work,state.read])card(i,full?-1:shared,()=>{reopen(saved,{});focus('r'+i)})
     }
     set(plan===1);
     if(plan===3&&root.getBoundingClientRect().height>innerHeight)set(true);
   }
 }
 home();measure();result.quick=visible(el('quick'));el('quick').click();measure();
 result.empty=visible(el('ask'))&&visible(el('choose'));el('ask').value=temp='何时入场？';
 el('choose').click();escape();ok(el('ask').value===temp,'quick draft');escape();
 result.start=visible(el(group(lead)));el(group(lead)).click();measure();
 result.common=!!el('r'+peer);
 result.together=result.common&&visible(el('r'+lead))&&visible(el('r'+peer));
 const initialIndex=[...root.querySelectorAll('button')].indexOf(el('r'+lead));
 el('r'+lead).click();measure();el('draft').value='留在这份稿里';el('draft').setSelectionRange(1,3);
 el('read').click();ok(el('quote').textContent===rows[peer][4],'peer');escape();
 ok(document.activeElement.id==='read'&&el('draft').selectionEnd===3,'peek return');measure();
 const sibling=order.find(i=>key(i)===key(lead)&&i!==lead);
 order=[sibling,...order.filter(i=>i!==sibling)];escape();
 result.indexWrong=root.querySelectorAll('button')[initialIndex].id!=='r'+lead;
 ok(document.activeElement.id==='r'+lead,'list focus');escape();ok(document.activeElement.id===group(lead),'home focus');
 // Switch to a different subject before reconstructing this record.
 const other=lead?0:4;el(group(other)).click();el('r'+other).click();ok(active==='r'+other&&!el('draft'),'switch');
 const saved=JSON.stringify(state);state=null;
 for(const change of [{access:false},{actor:'another'},{version:3},{source:8},{recipient:'Y'},{work:null},{read:null}]){
   reopen(saved,change);ok(el('stop')&&!el('draft')&&!el('r'+lead)&&!root.textContent.includes(rows[peer][4]),'stale');
 }
 reopen(saved,{});measure();result.fit=!!el('r'+peer)&&visible(el('r'+peer))&&visible(el('r'+lead));
 focus('r'+lead);result.after=!!el('r'+peer)&&visible(el('r'+lead))&&visible(el('r'+peer));
 result.complete=result.after&&visible(el('back'))&&visible(el('title'));
 if(el('r'+peer)){
   focus('r'+peer);result.second=visible(el('r'+peer));
   result.named=result.second&&(el('name'+peer).textContent.includes(rows[lead][shared])||visible(el('title')));
 }
 result.height=Math.round(root.getBoundingClientRect().height);
 if(el('r'+peer))for(const i of [peer,lead]){
   const text=el('title').textContent+el('r'+i).textContent;
   ok(rows[i].every(x=>text.includes(x)),'missing field');
 }
 for(let turn=0;turn<3;turn++){
   el('r'+lead).click();ok(el('draft').value==='留在这份稿里'&&el('draft').selectionStart===1&&el('draft').selectionEnd===3,'resume');
   el('read').click();escape();ok(state.pending && state.work===lead && state.read===peer,'work changed');
   escape();ok(document.activeElement.id==='r'+lead,'resume back');
 }
 return result;
}
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try{const p=await b.newPage({deviceScaleFactor:2});let req=0;const faults=[];
 p.on('pageerror',e=>faults.push(String(e)));await p.route('**/*',r=>{req++;r.abort()});
 await p.setContent(html);const out=[];
 for(const [w,h,size=100] of windows){await p.setViewportSize({width:w,height:h});
  for(const rows of [base,long]){
   for(let axis=0;axis<3;axis++)for(let task=0;task<jobs.length;task++)for(let plan=0;plan<4;plan++){
     const data=await p.evaluate(scenario,{rows,jobs,axis,task,plan,size});out.push({stress:rows===long,axis,task,plan,w,h,size,...data});
   }}}
 assert.equal(req,0);assert.deepEqual(faults,[]);console.log(b.version(),out.length);
 const keys=['quick','empty','start','common','together','indexWrong','fit','after','complete','second','named'];
 console.log('stress axis task plan',...keys,'heights');
 for(const stress of [false,true]){
 for(let a=0;a<3;a++)for(let t=0;t<jobs.length;t++)for(let k=0;k<4;k++){
   const ss=out.filter(r=>r.axis===a&&r.task===t&&r.plan===k&&r.stress===stress);
   if(k===0||a===0)console.log(+stress,a,t,k,...keys.map(x=>ss.filter(r=>r[x]).length),ss.map(r=>r.height).join(','));
   if(k!==0)assert.deepEqual(ss.map(x=>[x.fit,x.height,x.named]),out.filter(r=>!r.axis&&r.task===t&&r.plan===k&&r.stress===stress).map(x=>[x.fit,x.height,x.named]));
 }
 for(const k of [1,2,3])for(const m of ['fit','second','named'])console.log(m,+stress,k,...windows.map(([w,h,s=100])=>out.filter(r=>!r.axis&&r.stress===stress&&r.plan===k&&r[m]&&r.w===w&&r.h===h&&r.size===s).length));
 }
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
```
