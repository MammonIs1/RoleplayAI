# 返回的来处、编辑选区和实际取版｜复现

[结论及接线位置](43-back.md) · `8ab9760`，应用与 `6228b71` 相同。合成材料；没有安装、用户数据、真实服务、外发或新增产品逻辑。**两部分不相连**：浏览器是拟议动线，JVM 是 Compose 值与应用既有路径的局部试验；不是从浏览器按钮驱动 Android 请求。

## 环境和复跑顺序

在仓库根创建一次性目录。要求已有 SDK、构建依赖、Python、Node、Playwright Core 与 headless shell。将下方三个程序按小标题原样存进 `$d`，不要放在解包根 `base` 中。设环境变量 `PW` 为 Playwright Core 模块目录，`CHROME` 为 Chromium headless shell 可执行文件全路径。实跑版本：Python 3.12.15、Node 24.22.3、Playwright Core 1.65.1、Chromium 159.0.8154.6；Compose UI Text 1.7.3。

```sh
set -eo pipefail
d=$(mktemp -d)
mkdir "$d/base"
git archive 8ab9760 app gradle gradlew settings.gradle.kts build.gradle.kts gradle.properties | tar -xC "$d/base"
git archive 8ab9760 docs/research/review07/18-attempt-probes.md | tar -xC "$d" --strip-components=3
# 在这里另存三个程序。先核对固定提交 18 的第 23～185 行。
cd "$d/base"
printf '%s\n' 'sdk.dir=/root/android-sdk' > local.properties
./gradlew --offline --no-build-cache --max-workers=1 --stacktrace :app:testDebugUnitTest :app:assembleDebug
# 先统计 app/build/test-results/testDebugUnitTest/TEST-*.xml，限定重跑会替换它们
python3 ../gen.py
./gradlew --offline --no-build-cache --max-workers=1 :app:testDebugUnitTest --tests ai.roleplay.ui.chat.R07BackTest
cd ..
node back.cjs
```

2027-01-01 +0800 执行时 `date`：10:57:19 新解包原版调试构建成功，XML 89 套 963 项零错败跳。10:58:12 另测 4 项；11:02:25 扩到 6 项（含此前 4 项）零错败跳。另测含故意重现错版的断言，**不计入项目测试**。11:00:41 浏览器首批路径通过；11:02:25 另复核首版来处丢失；11:03:37 加入按来处返回；11:04:54 增加动作与顺序核验后通过。初版方向负例还会改变只读判断；终版仅在实际设置选区时丢弃方向，核两组编辑器均可写，11:10:33 提取下方脚本复跑，输出逐字相同。以下只留最终可复跑版本。

## JVM：实际读的历史版本

`gen.py` 只复用已检查的[固定夹具](18-attempt-probes.md) 23～185 行，不执行任意文档。它沿用生产聊天的发送、选择目标、普通生成等方法摘编，增加版本位置与相对切换原文；`Rig` 不是实际 VM。内存消息库、DAO 替身、无真实事务、刷新只做通知。请求使用项目适配器，在应用拦截器中读已构造 JSON 并回合成流，**不调用 `proceed`**。一次控制停在配置链解析前；另一次停在已收请求体、还未交回响应的位置。等第一次切换写完且进入刷新，再用相应版号切回；不假定界面会在这段时间完成两次重绘。不测真实 Room 或调度概率。

`openai_compat / anthropic / gemini / codex` 各自 5 种顺序。每种只有一条明确的新问题和一次拦截，JSON 按整段不同的旧行、新行作包含与排除断言。`read` 为库读取，不是已存在的只读预览按钮。`early / during` 体内有七无八，`read / late / before` 有八无七；最终分支只在 `early / late` 为七。`directedRange` 单用真实库 Saver，`canBeSaved` 恒真，不是 Android Bundle、系统键盘或进程重建；输出 `end=27; before=TextRange(25, 27) saved=TextRange(27, 25) after=null cut=TextRange(2, 2)`。

## 浏览器：同一通知从两个入口来

试件不是样张。新页面由预写内容和上次传出的普通状态初始化。载入无外网，点按钮、用键盘移动和延展选区、插字、按 Escape 或页面返回；检查焦点、方向、范围、正文、源文、模拟次数。`Escape` 是试件自己的返回分派，不是平台返回或实际恢复历史栈。目标由脚本给定，Playwright 可自行滚到按钮，不统计时间、找回率、可见面积或满意度。

- `A / B` 只改目录按谈话或按工作归组。加载同一份记录后检查标题和按钮顺序不同、按钮文字集合相同。入口内的查找是对每条记录正文作子串过滤。两个场景分别跑，不主张同时解决跨场检索。恢复令牌中的名字只用于固定试件，`rev` 是本机编辑计数，不是生产身份。
- `flat` 重现旧策略：进回信就记稿件选区，新开全文不再记来路；在目录另进与编辑进的全文，页面可读文字与序列化状态相同，重开退两步误入编辑。修订策略只在进全文时记本次去向，并把能承诺的去处写出来。这是**失败诊断**，不是第二组入口实验；没比较提示语的独立效果。`recent / first / sorted` 分别故意改错一个恢复条件。首次写 `first` 负例时直接预期键入会改错，实际被只读挡住，断言失败；保留这一阻断，再验明确接手后仍改错。`recent` 在最新已移到第一处时则直接错写。
- 简报两入口：开场 `[25,27)`，席位 `[10,12)`，方向恢复后继续扩到 `[24,27)`，正向反缩到 `[25,26)`。台词两入口：旅客 `[30,33)`，渡工 `[18,21)`，对应 `[29,33)`、`[30,32)`。页面请求 `0`；另问确认**只加本地模拟计数**，取消不加。不含业务写入、真实取消或平台权限验证。拿掉合成来源时只核目录文字和入口撤下，既有稿与回信说明仍准许显示，不是全域撤权测试。

## 程序

### `gen.py`

```python
from pathlib import Path
source=Path('../18-attempt-probes.md').read_text().splitlines()
exec('\n'.join(source[22:185])) # inspected test template from 8ab9760
code=code.replace('import java.util.UUID','''import java.util.UUID
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue''')
code=code.replace('class R07RouteTest {','class R07BackTest {')
code=code.replace('fun refresh()=Unit','''var onRefresh:()->Unit={}
    fun refresh()=onRefresh()
'''+chat((1092,1095),(1107,1123)))
code=code.replace('fun resolveChain(id:String,maxHops:Int=4)=router.resolveChain(id,maxHops)', '''var pause:()->Unit={}
    fun resolveChain(id:String,maxHops:Int=4)=run {pause();router.resolveChain(id,maxHops)}''')
code=code.replace('@@tests@@',Path('../back.kt').read_text())
t=Path('app/src/test/java/ai/roleplay/ui/chat/R07BackTest.kt')
assert not Path('.git').exists() and (not t.exists() or 'class R07BackTest' in t.read_text())
t.write_text(code)
```

### `back.kt`

```kotlin
    @Test fun directedRange() {
        val s="📖 周五 · 席位待定。\n20:00 入场，开场待定。20:20 停止入场？"
        val end=s.lastIndexOf("待定")+2
        val a=TextFieldValue(s,TextRange(end,end-2),TextRange(end-2,end))
        val b=a.copy(selection=TextRange(end-2,end))
        check(a.text==b.text && a.selection!=b.selection && a.selection.reversed)
        val scope=object:SaverScope { override fun canBeSaved(value:Any)=true }
        with(TextFieldValue.Saver) {
            val r=restore(requireNotNull(scope.save(a)))!!
            check(r.text==s && r.selection==a.selection && r.composition==null)
            val changed=r.copy(text=s.replace("开场","散场"))
            check(changed.selection==a.selection && changed.text.substring(end-2,end)=="待定")
            val cut=r.copy(text="📖")
            check(cut.selection==TextRange(2))
            println("end=$end; before=${a.composition} saved=${r.selection} after=${r.composition} cut=${cut.selection}")
        }
    }
    private fun runAt(mode:String)=scenario {
        for(proto in modes) {
            val rig=Rig(viewModelScope)
            with(rig) {
                add("X",proto)
                val old="旧行-第七稿-开场待定";val new="新行-第八稿-开场另核"
                val (m,v)=insertDelete.appendMessage("c",old,SpeakerType.AGENT)
                val n=EditMessageUseCase(messageStore).saveEdit("c",m,new).id
                check(rows().single().versionId==n && shots.isEmpty())
                val here=CompletableDeferred<Unit>();val go=CountDownLatch(1)
                val built=CompletableDeferred<Unit>();val done=CountDownLatch(1)
                val waitHere={here.complete(Unit);check(go.await(10,TimeUnit.SECONDS))}
                pause={if(mode!="late")waitHere()}
                respond={_,_-> if(mode=="late")waitHere()
                    if(mode=="during"){built.complete(Unit);check(done.await(10,TimeUnit.SECONDS))}
                    200 to when(proto){
                    modes[0]->O;modes[1]->A;modes[2]->G;else->C}}
                suspend fun arrow(id:String,delta:Int,want:String) {
                    val refreshed=CompletableDeferred<Unit>();onRefresh={refreshed.complete(Unit)}
                    switchVersionRelative(m,id,delta);refreshed.await()
                    check(rows().first().versionId==want);onRefresh={}
                }
                try {
                    send();here.await()
                    check(isGenerating.value && rows().last().content==Q && rows().first().versionId==n)
                    check(shots.size==if(mode=="late")1 else 0)
                    if(mode=="read")check(messageStore.getVersion(v)!!.content==old)
                    else {
                        arrow(n,-1,v)
                        if(mode=="during"){go.countDown();built.await();check(shots.size==1)}
                        if(mode=="during"||mode=="before")arrow(v,1,n)
                    }
                }finally{go.countDown();done.countDown()}
                settle();val q=shots.single();check(q.has(Q))
                val useOld=mode=="early"||mode=="during"
                check(q.has(old)==useOld && q.has(new)!=useOld)
                check(rows().first().versionId==if(mode=="early"||mode=="late")v else n)
                println("$proto $mode body7=${q.has(old)} body8=${q.has(new)} current7=${rows().first().versionId==v}")
            }
        }
    }
    @Test fun readWithoutPin()=runAt("read")
    @Test fun afterCaptureBeforeHistory()=runAt("early")
    @Test fun bodyAlreadyBuilt()=runAt("late")
    @Test fun bothBeforeHistory()=runAt("before")
    @Test fun builtBetweenArrows()=runAt("during")
```

### `back.cjs`

```js
const {chromium}=require(process.env.PW),ok=require('node:assert/strict');
const cases=[
 {k:'周五简报 / 主线 / 第八稿', t:'📖 周五 · 席位待定。\n20:00 入场，开场待定。',add:'20:20 停止入场？',word:'待定',put:'20:30',
  a:'排期',b:'校阅',book:'周五简报',q:'能写八点开场吗？',ans:'海报只说八点入场。',
  write:'继续改第八稿',who:'只看第七稿回信',brief:'只核了第七稿。没核第八稿的停止入场时间。',
  ref:{key:'通知 / 第二次更正',label:'读整份更正',body:'周五读书夜。20:00 入场。20:30 开场。上条开场时间作废。未说几点停止入场。'},other:'散场'},
 {k:'北渡 / 主线 / 初遇 / 阿芜（旅客）', t:'🎭 主线 · 初遇\n阿芜（渡工）：这封信。\n阿芜（旅客）：这封信。',add:'信封在哪？',word:'这封信',put:'那个信封',
  a:'排练',b:'读信',book:'北渡 · 初遇',q:'旅客看到什么？',ans:'主线只见信封。',
  write:'继续写主线旅客',who:'只看另线阿芜（渡工）',brief:'作者查阅，不改主线旅客所知。',
  ref:{key:'另线 / 初遇 / 阿芜（渡工）',label:'读另线台词',body:'这封信。渡工当众念了信。旅客听过内容。'}}
];
// The only entrance factor is the grouping of the same records. No links inferred.
function app({f,s,axis,fault}) {
 const root=document.querySelector('main');window.copy=()=>structuredClone(s);
 let where=null,filter='';const flat=fault==='flat';
 if(!s.ref||s.ref.key!==s.trail?.key)delete s.trail;
 const show=(tag,str='')=>{let e=document.createElement(tag);e.textContent=str;root.append(e);return e};
 let back=()=>{};
 function start(title,fn=()=>{}){root.replaceChildren();back=fn;const h=show('h2',title);h.tabIndex=-1;h.focus()}
 function act(id,label,fn){const e=show('button',label);e.id=id;e.onclick=fn}
 const range=e=>[e.selectionStart,e.selectionEnd,e.selectionDirection];
 const basis=()=>[s.work.k,s.work.rev];
 const same=(x,y)=>JSON.stringify(x)===JSON.stringify(y);
 const valid=()=>where&&same(where.base,basis());
 function home(){
   start(axis==='A'?'最近谈话':'续做');const query=show('input');query.placeholder='查原话';
   const rows=[
    [f.a,f.book,f.q+f.ans+'\n'+s.work.t,'edit',f.write,()=>editor(s.work.pos)],
    ['周六排期','周六简报','周六入场，开场也待定。','sat','读周六安排',()=>{start('周六安排',home);act('back','返回',back)}],
    [f.b,f.book,f.who+'。'+f.brief,'review',f.who,()=>reply(false)]
   ];
   if(s.trail)rows.push([f.b,f.book,s.ref.body,'resume','接着读：'+s.ref.key,()=>{where=s.trail;full(!!where.base)}]);
   query.value=filter;
   function draw(){filter=query.value;while(query.nextSibling)query.nextSibling.remove();const groups=new Map();
    for(const [a,b,text,id,label,fn] of rows){
     if(!text.includes(query.value))continue;
     const g=axis==='A'?a:b;if(!groups.has(g))groups.set(g,[]);groups.get(g).push([text,id,label,fn]);
    }
    for(const [title,group] of groups){show('h3',title);for(const [t,id,l,go] of group){show('p',t);act(id,l,go)}}
   }query.oninput=draw;draw();
 }
 function editor(pos,guard=false){
   const w=s.work;start((guard?'原选区 · 只看':'正在写')+'：'+w.k,()=>{if(!guard)w.pos=range(e);home()});
   const e=show('textarea');e.value=w.t;e.readOnly=guard;e.focus();
   e.setSelectionRange(pos[0],pos[1],fault==='sorted'?'forward':pos[2]);
   e.oninput=()=>{w.t=e.value;w.rev++;w.pos=range(e)};
   act('home','回目录',back);
   if(guard)act('use','在原处写',()=>{w.pos=pos;editor(pos)});
   else act('check',f.who,()=>{w.pos=range(e);where={base:basis(),pos:w.pos,key:s.ref?.key};if(flat)s.trail=where;reply(true)});
 }
 function origin(){
   if(!valid()){start('这份已改，不能定位原选区',home);act('home','回目录',back);return}
   let pos=[...where.pos];
   if(fault==='recent')pos=s.work.pos;
   if(fault==='first'){const text=s.work.t,word=text.slice(pos[0],pos[1]),i=text.indexOf(word);pos=[i,i+word.length,pos[2]]}
   editor(pos,!same(s.work.pos,pos));
 }
 function reply(from){
   start(f.who,from?origin:home);show('p',f.brief);act('back',from?'回到查看前':'回目录',back);
   if(s.ref&&(!from||where.key===s.ref.key))act('full',s.ref.label,()=>full(from));
   if(f.a==='排期')act('again','另问一次（模拟）',()=>{start('这会另起一次，不改变旧回信',()=>reply(from));act('confirm','模拟确认',()=>{s.calls++;reply(from)})});
 }
 function full(from){
   if(!flat)s.trail=from?where:{key:s.ref.key};
   start('只看：'+s.ref.key,()=>reply(from));show('p',s.ref.body);
   if(!flat)show('p',!from?'核对后回目录':valid()?'核对后回原选区':'稿已变，原处不可定位');
   act('back','回到核对处',back)
 }
 document.onkeydown=e=>{if(e.key==='Escape'){e.preventDefault();back()}};home();
}
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 let net=0;const errors=[],A=new Map();console.log(b.version());
 try{for(const f of cases)for(const axis of ['A','B']){
  const seed={work:{k:f.k,rev:0,t:f.t,pos:[0,0,'forward']},ref:f.ref,calls:0};let p;
  async function load(s,fault=''){
   if(p)await p.close();p=await b.newPage({offline:true,viewport:{width:390,height:800}});
   p.setDefaultTimeout(3000);p.on('request',()=>net++);p.on('pageerror',e=>errors.push(e.message));
   await p.setContent('<!doctype html><html lang=zh-CN><style>body{font:17px/1.55 sans-serif;margin:20px}button,input{min-height:48px}textarea{display:block;width:96%;height:9em;font:inherit}p{white-space:pre-line}</style><main></main>');
   await p.evaluate(app,{s,axis,f:{...f,ref:null},fault});
  }
  const tap=id=>p.locator('#'+id).click(),press=k=>p.keyboard.press(k),type=t=>p.keyboard.insertText(t);
  const snap=()=>p.evaluate(()=>window.copy()),txt=()=>p.locator('main').innerText();
  const pos=()=>p.locator('textarea').evaluate(e=>{if(document.activeElement!==e)throw Error('focus');return [e.selectionStart,e.selectionEnd,e.selectionDirection]});
  async function move(wordAt){
   await press('Control+End');for(let i=0;i<body.length-wordAt-f.word.length;i++)await press('ArrowLeft');
   for(let i=0;i<f.word.length;i++)await press('Shift+ArrowLeft');
  }
  const body=f.t+f.add,i=body.indexOf(f.word),j=body.lastIndexOf(f.word),r=k=>[k,k+f.word.length,'backward'];ok(i<j);
  async function paths(fault=''){
   await load(seed,fault);await tap('edit');await press('Control+End');await type(f.add);await move(j);ok.deepEqual(await pos(),r(j));
   await tap('check');ok((await txt()).includes(f.brief));const unseen=await snap();await tap('full');ok((await txt()).includes(f.ref.body));
   const mark=await snap(),one=await txt();ok.deepEqual(mark.work,{k:f.k,t:body,pos:r(j),rev:1});ok.equal(mark.calls,0);
   await tap('back');await tap('back');ok.deepEqual(await pos(),r(j));
   await load(mark,fault);
   if(!fault){
    const names=await p.locator('button').allTextContents(),heads=await p.locator('h3').allTextContents();
    if(axis==='A'){ok.deepEqual(heads,[f.a,'周六排期',f.b]);A.set(f.k,names)}
    else{ok.deepEqual(heads,[f.book,'周六简报']);ok.notDeepEqual(names,A.get(f.k));ok.deepEqual(names.sort(),A.get(f.k).sort())}
   }
   await tap('review');await tap('full');const hist=await snap(),two=await txt();
   await tap('back');await tap('back');ok.equal(await p.locator('input').count(),1);
   if(fault){ok.equal(one,two);ok.deepEqual(mark,unseen);ok.deepEqual(mark,hist)}
   else{ok(!unseen.trail);ok.notDeepEqual(hist,mark);ok(one.includes('回原选区')&&two.includes('回目录'))}
   await load(hist,fault);await tap('resume');await tap('back');await tap('back');
   if(fault)ok.deepEqual(await pos(),r(j));else ok.equal(await p.locator('input').count(),1);
   return mark;
  }
  await paths('flat');const mark=await paths();
  async function go(s,fault=''){
   await load(s,fault);await tap('resume');ok((await txt()).includes(f.ref.body));await press('Escape');ok((await txt()).includes(f.brief));await tap('back');
   ok.deepEqual(await snap(),s);
  }
  await go(mark);ok(await p.locator('textarea').isEditable());ok.deepEqual(await pos(),r(j));
  await press('Shift+ArrowLeft');const ext=await pos();ok.deepEqual(ext,[j-1,j+f.word.length,'backward']);
  await go(mark,'sorted');ok(await p.locator('textarea').isEditable());ok.deepEqual(await pos(),[j,j+f.word.length,'forward']);
  await press('Shift+ArrowLeft');const shr=await pos();ok.deepEqual(shr,[j,j+f.word.length-1,'forward']);
  await go(mark,'first');ok.deepEqual(await pos(),r(i));await type(f.put);ok.deepEqual(await snap(),mark);
  await tap('use');await type(f.put);ok.equal((await snap()).work.t,body.replace(f.word,f.put));
  await go(mark);await type(f.put);const patched=await snap();ok.equal(patched.work.t,body.slice(0,j)+f.put+body.slice(j+f.word.length));ok.equal(patched.calls,0);ok.deepEqual(patched.ref,f.ref);
  await go(patched);ok((await txt()).includes('不能定位原选区'));ok.equal(await p.locator('textarea').count(),0);
  await load(mark);await tap('edit');await move(i);await tap('home');const moved=await snap();ok.deepEqual(moved.work,{...mark.work,pos:r(i)});
  await go(moved,'recent');ok.deepEqual(await pos(),r(i));await type(f.put);ok.equal((await snap()).work.t,body.replace(f.word,f.put));
  await go(moved);ok.deepEqual(await pos(),r(j));ok(await p.locator('textarea').evaluate(e=>e.readOnly));await tap('home');await tap('edit');ok.deepEqual(await pos(),r(i));
  await go(moved);await tap('use');ok.deepEqual(await pos(),r(j));await type(f.put);ok.deepEqual(await snap(),patched);
  await load({...mark,ref:null});ok(!(await txt()).includes(f.ref.body));ok.equal(await p.locator('#resume').count(),0);await tap('edit');ok.deepEqual(await pos(),r(j));
  await load(mark);await p.locator('input').fill('周六');ok.equal(await p.locator('button').count(),1);await tap('sat');await press('Escape');ok.equal(await p.locator('input').inputValue(),'周六');await p.locator('input').fill('');await tap('edit');ok.deepEqual(await pos(),r(j));await press('Escape');ok.equal(await p.locator('input').count(),1);
  if(f.a==='排期'){
    await load(mark);await tap('review');await tap('again');await press('Escape');ok.deepEqual(await snap(),mark);await tap('again');await tap('confirm');ok.deepEqual(await snap(),{...mark,calls:1});
    await load(mark);await tap('edit');await move(j-2);await type(f.other);await tap('home');const changed=await snap();ok.equal(changed.work.t,body.replace('开场',f.other));await go(changed);ok((await txt()).includes('不能定位原选区'));
  }
  console.log(axis,f.book,'last',r(j),'first',r(i),'continued',ext,'sorted',shr,'ok');await p.close();
 }ok.deepEqual(errors,[]);ok.equal(net,0);console.log('requests',net)}finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
```
