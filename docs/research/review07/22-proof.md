# 旧句留着，以后别照它写

**R07-4 · 「复写校样」与 [记忆穿透审计](20-corrections.md)**。以下是交互设计和局部布局实验，不是现版截图、可交付的记忆功能或审美认可。此前静态探索未获认可，原因不明；这次不再靠换配色猜偏好。

**不推荐把「改原答 / 只纠正以后 / 只对当前分支」做成三选一。** 前两项描述改什么；第三项限定改在哪里。想「原话别动，只让简报以后用八点半」的人必须同时选到后两项。把它们互斥，画得再漂亮也会误导。更不应该让人先去设置查一串没标出处的 `long`，再猜哪条是海报用的。

## 1　让人读到三处后果，再决定是否采用

日常读答案不加工具带。只有当用户选择一句求证、更正，或当前任务确实引用了被修订的依据时，才在原句右下给一个有字的入口。**先钉住正在读的句子，再让页面上其他地方短暂出现「改后校样」。** 不开一个孤立的记忆管理弹窗，也不把版本旋钮、去向和工具步骤全塞到消息动作行。

> 读书夜　简报线　　原句「八点开场」
>
> 后到的通知：八点入场，**八点半开场**。　查看原段
>
> 简报原句　不动　八点开场
>
> 简报以后　改为　**八点半开场**
>
> 海报以后　不动　八点开场
>
> 只改简报以后的依据。保留原答，海报仍有旧说。　放弃 / 采用

这里海报也用旧说，是刻意构造的分支。**不动不等于正确。** 正式设计里，发现有共同来源且相互矛盾的旧说，应给直达核对入口；海报未核前不要默默照旧发布，也不要替用户跨支改。另支内容不可见时不能为了做漂亮的并排效果先把它读出来，甚至不应泄露另支是否存在。例中两线均可读可改，测试未实现权限。

- **通用任务**：归档一个已答复的错误版本，不能悄悄改成「当时就答对了」。保留原答，在它旁边标「后来有更正」；简报今后按新通知。若要改的是尚未交付的稿子，可同时选择「改此句」；新增一版而非涂掉过去，历史导出明确哪一版。若只是有人指出「入场≠开场」，却没有第二份通知，旧结论停用，开场时间应显示**未给出**，不可推成八点半。
- **创作任务**：《北渡》有「初遇」「重逢」两线。作者说「阿芜只看见信封」，读者早已知道信里写了归期。只改初遇线人物所知，不让她在下一段提前说出信的内容。重逢线已读过信不该一起失忆，叙述者也不应失去信息。这里的「以后」要绑定**故事中的节拍和所见人**，不是文件修改时间；回到读信之后可以重新有依据。若当前使用者没有看信的权限，连预览也不能出现信的内容。实验只比较两条线，不建模人物权限和剧情时间。

### 不把预览做成另一份会话

1. **从原处展开**。选择句段时，编辑焦点留在这段下方。正常正文保留字重和行宽，页边一段细竖线只跨过受影响的几行，源文与更正共用一组字形基线；「入场」不动，「开场」才变。多义段落先核对象与出处，不能只靠同文字符串找旧句。锚定到会话、分支、消息版本、段内范围和来源修订。读原文再返回时复位到句子，不靠绝对像素（[核读实验](16-proofreading.md)）。
2. **复写而不改写**。暂借输入位选「改此句」「改以后依据」，都不预勾。「以后」出现后才可扩到有名字的另一线，取消前者也清掉后者。主阅读面只画所选操作的效果；同一句在稿面、未来依据和其他可见线上的后果，用同一短标题和不同动词排列。改动行用实边、动词和加重字，未动行用断边和「不动」；不是把整块卡片变绿。平时不在正文展示 ID，歧义时必须能展开出处和版本。**正文也会成为后续历史**：只改原答不等于对未来零影响，单独的旧依据仍在时必须提示冲突。
3. **后果先于确认**。操作结果随选择实时排版，末端才是「采用」，文字明确不发送。看不到别线原值、状态未加载、要覆盖另一份独立更正、费用/站点变化、正在生成或版本过时，都不能沿用旧预览。小屏用同一个可滚动正文容器，不用挡住上一行的浮动按钮。需要单手时可从已阅读的末行打开确认，不强迫拖到另一条支线。
4. **反悔分三种**。未采用时放弃预览，回原阅读点与未发草稿；已采用、无人引用且修订未变时，能在这次更正旁撤回，不能只给几秒钟浮条；另有编辑、发出过或已有他人依赖时，先列实际受影响者，建议追加新更正，不倒灌旧值。**撤销错误更正 ≠ 重新认证错误旧话**；没别的有效证据就留空。已发送的请求、已分享的海报和实际行动不能随 UI 倒转。
5. **回到任务**。回读旧版本可以看到当时原话和「后来更正」，默认复制原句不能混入批注；引用为当前事实、自动继续、摘要、分享和转交给工具，必须重新核用的是哪种材料。去向有变再用[改址对照](19-address.md)，不要同时开两层抽屉。这样的共同语法能走出聊天页：知识页从来源出发、记忆页从影响出发、角色页从所见人出发、任务页从尚未执行的动作出发，同一次更正只有一个身份。

## 2　跨行业取什么，舍什么

2027-01-01 +0800，05:22:08 完成下列公开文本采集。读的是资料而非上机体验，不复刻品牌皮肤。另两个未得到正文的资料不用。

| 一手资料与解决的问题 | 机制为什么有用、哪里会失效 | 在这里如何改造 |
|---|---|---|
| [Google Calendar：重复事件的修改范围](https://support.google.com/calendar/answer/37115?hl=en)，电脑说明 | 保存时才选此次、此次及以后、整个系列；第二次起才显示中间项。让人按后果选，不先学规则。日程是一维的，**它的「此次及以后」包括此次** | 这里明确写「不改原答，从下一次使用起」，且分支不是时间序列。选择对象和作用线分开；不能按「全部」把另一人物的认知改掉 |
| [RFC 5545 §3.8.4.4](https://www.rfc-editor.org/rfc/rfc5545.txt)，移动时间后如何定位实例 | 原定周五移到周四，实例标识仍用原周五；范围按原标识而不是当前显示日期推，独立例外不随动。复杂子集甚至要拆系列 | 版本/来源身份不随重新排版与改名变化。将后来单独修订的分支当例外；「以后」要有边界，不能按更新日期批量找字符串。不是推断日历客户端内部按此实现 |
| [Adobe InDesign：Track text changes](https://helpx.adobe.com/indesign/desktop/collaborate-and-review/track-changes-and-review/track-text-changes.html) | 可限定当前 story 或所有 story；光标落在修改处才看用户、时间、类型。停止追踪不会抹去已经记录的更改。专业面板适合密集校对，长期占手机空间不合算 | 以句子作入口，核证时展开操作、来源和受影响的范围。停止维护与撤销已写结果分开。不能把排版软件的 story 误译成剧情分支 |
| [Crossref：Crossmark](https://www.crossref.org/services/crossmark/)，旧论文被引用时怎样知道有修订 | 页首和 PDF 保留查询状态的入口，连已下载副本也能后来查到状态。发布者需维护元数据，标识本身不是保证 | 旧答不无声改字，保留本地「后有更正」与依据。不在每句常驻徽章，不给私人副本植入联网回查。离线导出标截至哪次修订；独立副本无法保证更新 |

**新的组合**：把出版更正的「原处可见」和排版软件的「就地检查」连到日程的「作用范围」，但多出 AI 特有的一项：**下一次生成究竟把哪句当依据**。旧话仍在历史里时，校样不能以「已纠正」三个字遮蔽这一点。既要能回看原答，也要能在发送前看到它将作为过时引述、现行依据还是被排除；没有这种分层就不发布承诺「只纠正以后」的操作。

## 3　把布局假设拿去碰小屏

**假设**：「去掉前后两列，按处所排三行」总能省空间。**不成立。** 05:30:35 第一轮对照显示普通短句在横屏反而是三列占优；05:31:25 加入第三种，自适应把位置与结果排在同一行，空间不足时整组换行。下面报告第二轮全部结果。A 是三列「位置 / 原来 / 采用后」，B 是上方共用一份前后原文、每处标题和投影分行，C 与 B 同内容但结果争取与位置同排，结果区至少 11em、受整行宽度约束。11em 是试验参数，不是规范。**A 比 B/C 逐行多显示原文**；若各处原文不同，不能把省略成本当成布局优势，必须恢复逐行前后对照或先逐项核对。

| 条件 | 简报：采用按钮底边无需滚动 | 初遇：同指标 | 320×568 只改本线以后，按钮底边 y（简报 / 初遇） | 最大超出视口（简报 / 初遇） |
|---|---:|---:|---:|---:|
| A 三列 | 24/40 | 20/40 | 491 / 563 | 717 / 1053 |
| B 逐处分行 | 20/40 | 20/40 | 467 / 491 | 477 / 717 |
| C 允许同排 | 24/40 | 24/40 | 395 / 467 | 477 / 717 |

- 10 个特意选的窗口 × 4 个选择状态 = 每格 40 个确定条件，**不是 40 位用户**。横屏 760×380，简报「仅本线以后」A/B/C 分别为 367、415、343 CSS px；C 在创作任务也到 343。390×336 即便 C 简报也差 7 px，320×320 双倍字创作 C 最多还差 717 px。**不能据此把确认按钮钉死在底部**。应保留可滚动正文与返回；极端窗口优先逐项直读与缩短标签，不缩文字和触区。
- 四种状态：只改原答、仅以后本线、以后两条具名线、原答与本线以后同时改。60 组页面，240 组状态进行 DOM `click()` 预览、放弃再选、采用、撤回断言，以及关闭父项清扩展项、模拟版本迟到阻挡采用和撤销。另在 C 的两个 320 宽窗口 × 两任务用浏览器触控模拟各跑「以后 → 采用 → 撤回」，自动滚到按钮，不能证明首次发现或单手够到。无页面错误及网络请求，预览态文档未横溢、可见按钮外框至少 48×48 CSS px。y 从页面原点算至采用按钮底边，**不是**完整页高度，不含系统栏或 IME。脚本中的草稿是隐藏哨兵值，不是编辑器恢复；撤回只能还原数组，不能处理证据撤销、依赖、持久化或并发。
- 当前推荐：**同源短句试 C，异源逐处核对，不做一律压缩**。A 保留给宽屏多来源工作，不能靠例句相同偷省内容。B 可作为宽度不足时的无障碍直读候选，不能凭高度否定。脚本比较的是更正视图，不测进入/退出原阅读页、文字理解、审美、纸感、遮挡、GPU、帧时间、误触、Android 真机或实际交付。

## 4　如何在 Android 上验证，不让效果掩盖理解

- **排版与材料**：先做无动效的实底基准。正常阅读一层，校样打开时只在改动行边留窄幅「复写」过渡：两端共用未改字符，改变的片段和衬线沿字基线一次移入，余字不跟着晃。断/实线、动词和可读原值始终存在。可对照局部纸背压痕（路径裁切、单层渐隐，避免实时截屏/整页模糊/复制整篇文本纹理），形容词不是收益证据。高对比、减动、长段落、复杂字簇或重排时立即换静态文字；不能让两层文字同时透出假句或重复朗读。若动效不改善定位、误让人以为已经采用，或引起掉帧，就砍掉。**本实验没渲染这些效果。**
- **布局实现**：[Compose 自定义布局](https://developer.android.com/develop/ui/compose/layouts/custom) 指出每个子项不能反复重测来试方案。先按约束、字体比例和已知标签估算是否并排，单次测量放置；不确定直接分行。段落锚点随窗口变动重定位，Lazy 只保留可见区样稿；逻辑顺序始终是对象 → 变化 → 后果 → 动作。[语义](https://developer.android.com/develop/ui/compose/accessibility/semantics) 用 `paneTitle` 标出核对层，合并播报「简报以后改为八点半；海报不动」，只对重要结果用 `liveRegion=Polite`，不播每帧。预览与真实采用不得共用成功提示。
- **返回和冲突**：[预测式返回](https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture) 进度只驱动画面，手势取消恢复校样，完成才退出预览，不能提交或撤回。项目 activity-compose 1.9.2 满足文档示例所述 1.8.0+ 依赖门槛，不等于设备与导航层已经接通。键盘、旋转、进程被收、同名分支、来源变动都要重核身份。不要把正文和私密样稿放进诊断或无保护的全局草稿缓存。
- **下一道门**：用未知开场、后到更正、人物未读、分支例外、同文异源和撤回后无依据六个任务，请读者先说「旧话还在吗、哪边以后会用、是否已发」再操作，记录错改线、错把预览当已采用、无依据补全、回不到原句、滚动与放弃。再测读屏、双倍字、明暗/低对比背景、IME、分屏、长文帧耗与内存。错改范围、无法安全放弃、未确认内容当确定事实，任何一项成立都阻止扩到真实写入。最低成本是只读校样；真实分支级更正和反悔依赖 [20 §5](20-corrections.md) 的来源、授权、事务与请求复核，代价高得多。研究不代替这个前置条件。

## 5　版式和状态复核脚本

在隔离目录把下段存成 `ink.cjs`，设 `PW` 为已安装 Playwright 模块路径，`CHROME` 为已安装无头 Chromium 可执行文件路径，执行 `node ink.cjs`。本次 Node 24.22.3、Chromium 159.0.8154.6、GPU 关闭；依赖字体、换行和浏览器版本，复测须留现场输出。脚本内的数字修订和分支值是玩具状态，不接应用。

```js
const {chromium}=require(process.env.PW), eq=require('node:assert/strict');
const sizes=[[320,568],[360,640],[390,760],[430,920],[600,870],[760,380],[320,600,160],[360,640,200],[390,336],[320,320,200]];
const examples=[['读书夜','八点开场','八点半开场','入场不变','简报','海报'],
 ['北渡','阿芜已知道信中写了归期','阿芜只看见了信封','读者已知，人物不知','初遇','重逢']];
const page=`<!doctype html><html lang="zh"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>
*{box-sizing:border-box;overflow-wrap:anywhere}body{margin:auto;max-width:576px;font:1rem/1.5 sans-serif;color:#292a30;background:#faf7ef}
main{padding:12px 16px}p,h1{font:inherit;margin:0}h1{font-weight:bold}nav{display:flex;flex-wrap:wrap;gap:4px;margin:8px 0}
button{color:inherit;font:inherit;padding:2px 6px;background:none;border:1px solid #746955;min-width:48px;min-height:48px}
[aria-pressed=true],#yes:enabled{background:#173e45;color:white}button:disabled{opacity:.65}article{border-bottom:1px solid #807664;padding-block:6px}
.grid article{display:grid;grid-template-columns:1fr 1.25fr 1.25fr;gap:8px}.print article{padding-inline-start:12px;border-inline-start:3px dotted #847a64}
.print article.hit{border-inline-start:3px solid #174a50}.print b{display:block}.hit strong{color:#16464b}#proof{margin:10px 0;padding:8px;background:#eae4d5}
.compact article{display:flex;flex-wrap:wrap;column-gap:8px}.compact article b{flex:0 0 auto;max-width:100%}
.compact article strong{flex:1 0 11em;max-width:100%}
#proof b{margin-inline-end:8px}.grid #rows:before{content:'位置　／　原来　／　采用后'}[hidden]{display:none!important}
</style><main><h1 id="title"></h1><p id="proof"></p><nav><button id="edit">改此句</button><button id="later">改以后依据</button><button id="both" hidden></button></nav>
<div id="rows"></div><p id="note" role="status"></p><nav><button id="back">放弃预览</button><button id="yes" disabled>采用</button><button id="undo" hidden>撤回更正</button></nav>
<input id="draft" hidden value="未发送的下一句"></main></html>`;
async function run(){
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});try{
 const p=await b.newPage({isMobile:true,hasTouch:true,deviceScaleFactor:2});const faults=[];
 p.on('request',r=>faults.push(r.url()));p.on('pageerror',e=>faults.push(e.message));console.log(b.version());
 const results=[];
 for(const [w,h,z=100] of sizes)for(const [t,words] of examples.entries())for(const mode of ['grid','print','compact']){
  await p.setViewportSize({width:w,height:h});await p.setContent(page);
  const r=await p.evaluate(({words,z,mode})=>{
   document.body.className=mode==='compact'?'print compact':mode;document.documentElement.style.fontSize=z+'%';
   const [project,old,next,why,here,elsewhere]=words,$=id=>document.getElementById(id),labels=[here+'原句',here+'以后',elsewhere+'以后'];
   $('title').textContent=project+' · '+here+'线';$('proof').textContent=old+' → '+next+'。'+why+'。';$('both').textContent='也改'+elsewhere+'线以后';
   let m=[old,old,old],v=1,seen=1,pick=[false,false,false],rollback=null,prev=[];
   const values=()=>m.map((x,i)=>pick[i]?next:x),draw=()=>{
    const out=values(),done=!!rollback;$('rows').replaceChildren();
    out.forEach((text,i)=>{let row=document.createElement('article'),changed=done?m[i]!==rollback.before[i]:pick[i];
     const add=(tag,val)=>{const n=document.createElement(tag);n.textContent=val;row.append(n)};
     row.className=changed?'hit':'';add('b',labels[i]);if(mode==='grid')add('span',done?rollback.before[i]:m[i]);
     add('strong',(changed?(done?'已改 · ':'改为 · '):'不动 · ')+text);$('rows').append(row)});
    ['edit','later','both'].forEach((id,i)=>{$(id).setAttribute('aria-pressed',String(pick[i]));$(id).disabled=done});
    $('both').hidden=!pick[1];$('yes').disabled=done||!pick.some(Boolean);$('back').disabled=done;$('undo').hidden=!done;
    $('note').textContent=done?'已在本地采用。未发送。':pick[0]&&!pick[1]?'只改版本。以后依据仍旧，可能冲突。':'预览。未修改，未发送。';
   };
   const click=id=>$(id).click(),reset=()=>{pick.fill(false);seen=v;draw()};
   ['edit','later','both'].forEach((id,i)=>$(id).onclick=()=>{pick[i]=!pick[i];if(!pick[1])pick[2]=false;draw()});
   $('back').onclick=reset;
   const stale=()=>{$('note').textContent='版本已变，未执行。';$('yes').disabled=true};
   $('yes').onclick=()=>{if(v!==seen)return stale();const out=values();rollback={before:m,rev:++v};m=out;prev.push(m.slice());draw()};
   $('undo').onclick=()=>{if(v!==rollback.rev)return stale();m=rollback.before;rollback=null;v++;reset()};reset();
   const test=(x)=>{if(!x)throw Error('state')},check=a=>test(JSON.stringify(a)===JSON.stringify(m)),base=[old,old,old];
   const sizes=[],measure=()=>{const last=$('yes').getBoundingClientRect().bottom,sc=document.scrollingElement;
    test(sc.scrollWidth===sc.clientWidth);for(const n of document.querySelectorAll('button:not([hidden])')){
     const a=n.getBoundingClientRect();test(a.width>=48&&a.height>=48)}
    return Math.ceil(last)};
   for(const [id,expected] of [['edit',[next,old,old]],['later',[old,next,old]],['later both',[old,next,next]],['edit later',[next,next,old]]]){
    const toggle=()=>id.split(' ').forEach(click);toggle();check(base);sizes.push(measure());click('back');check(base);
    toggle();click('yes');check(expected);test($('rows').querySelectorAll('.hit').length===expected.filter(x=>x===next).length);
    click('undo');check(base);test(!pick.some(Boolean)&&$('draft').value==='未发送的下一句');
   }
   click('later');click('both');click('later');test(!pick.some(Boolean)&&$('yes').disabled);
   click('later');v++;click('yes');check(base);test($('note').textContent.includes('未执行'));click('back');
   click('edit');click('yes');v++;click('undo');check([next,old,old]);test($('note').textContent.includes('未执行'));
   rollback=null;m=base.slice();v++;reset();window.view=()=>m.slice();
   return {sizes,actions:prev.length};
  },{words,z,mode});results.push({w,h,z,t,mode,...r});
  if(mode==='compact'&&[568,320].includes(h)){
   const touch=id=>p.locator('#'+id).tap({timeout:4000}),old=words[1];
   await touch('later');await touch('yes');eq.deepEqual(await p.evaluate(()=>window.view()),[old,words[2],old]);
   await touch('undo');eq.deepEqual(await p.evaluate(()=>window.view()),[old,old,old]);
  }
 }
 for(const m of ['grid','print','compact'])for(const t of [0,1]){
  let a=results.filter(x=>x.mode===m&&x.t===t),ds=a.flatMap(x=>x.sizes.map(y=>y-x.h));
  console.log(m,t,ds.filter(x=>x<=0).length,'/40',Math.max(...ds),a.map(x=>x.sizes.join('/')).join(' '))}
 eq.equal(results.length,60);eq.ok(results.every(x=>x.actions===5));eq.deepEqual(faults,[])
 }finally{await b.close()}}
run().catch(e=>{console.error(e);process.exitCode=1});
```
