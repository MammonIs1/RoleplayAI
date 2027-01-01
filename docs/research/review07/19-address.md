# 模型同名，去向不同：让草稿在原地「改址」

**R07-4 × [路由实验](17-attempts.md)。** 这是一份设计取舍与版式实验，不是新皮肤、现版截图、真机交互或用户选中的方案。所有问题和人名均为合成例，不重发概念图。用户之前只说了不满意，没有指定原因。

## 1　方向：让一个句子有两种读法

**阅读时，先看到人为什么会改变主意。** 问「几点开始」，原文写「八点入场」。[核读](16-proofreading.md)比较的是句意。用户现在想追问「开场时间呢？」。上次的「排期」和这次的「排期」看起来一样，却可能不是同一站，甚至不是用来回答的。这时该比较的不是两句正文，而是即将发生的两个动作。

我建议在写作位置保留一个**能读成自然语言的动作**，不用一排型号、开关和热度值代表它。例：「问甲站」；有材料则「带这段问甲站」。点进短名能看完整站点、协议模型、配置来源和作用范围。长名让位给能消歧的词；**分不清就不要压成短名**。这是一个需要验证的设计要求，下面实验只测了变化时的排布，没证明读者一定看得懂。读旧答案时，发言名旁不追着人显示下一次配置，耗时与计数只属于那次尝试。

### 具体时序（建议，不是现状）

1. **读**：原句与核对入口留在文章里。当前配置、历史收件与下次动作各归其位。阅读时不追滚、不挤标题、不把「服务慢」画成环境光，也不把已保存错写成已发送。草稿出现时才以动作动词和目的地占据原发送位，而不是加第二排永久状态。
2. **改**：选了另一家同名模型，原输入位短暂留给两句对照。旧：「上次　甲站　回答　排期」。新：「这次　**乙站**　回答　排期」。另换一种情况，同站新用途：「这次　甲站　**提取**　排期」。变化列首行靠前，**相同的长模型名排到后面**；方向和动作同时用文字及排布说明，不依赖红绿、手势或动画。上次无凭证则写「上次去向不明」，不编造上半行。把“最后一次成功答复”“最新失败尝试”“尚未发出的这一次”分开；不要把未知说成从未送达。
3. **看范围**：下面写「通知第 7 版一段、上条回答」，允许逐项打开原句。去掉通知仍可能保留转述，不能靠删附件给出「不含资料」保证。标题、提取和导演有各自的用途与材料，变更时各自说明。若一次出现多条新增路径，先列“谁要多拿什么”，可拒绝附属用途而继续主任务；无必要的自动路径优先不启用。不能把通知正文、会话开头和提取近十条缩成同一个「上下文」计数。
4. **决定**：「回草稿」保留编辑和选区。「选这一次」只暂定收件范围，**绝不发请求**；恢复草稿后才有明确命名的独立提交动作。实际实现要防止连续点击穿透，核对态无 IME 发送语义，切换动画中输入无效，返回、Esc、语音、键盘和触控一致。若版本、用途、目的地或资料有变，旧选择失效；回原件和看设置也不代签。
5. **失败**：若甲站已拒绝，不先带材料找乙站再解释。草稿原位改为「甲站拒绝」「考虑改给乙站」，另列是否重带旧答、有没有新的参数缺项。如果结果不明就写不明。已核实留答、仅统计异常时，先说「回答已保存，用量未核实」；**查实未记**才写「未计入汇总」，不出现再次询问模型的默认按钮。[#73 同一条提示，三种账](saved-answer/README.md#L7-L19)。点击停止以后，剩余处理中的状态是「正在停止」，最终只说本机能证明的结果；不能把收起动画当撤回。

**变化的显著性不能靠“更亮”解决。** 变化发生时，句边的细线从正文校读位置移到操作位置，并且只标出一个要做的决定。旧行与新行保持相同左起点；简短时按「对象 / 用途」对齐，换行时退为整句。若要试一种光学表达，变化行左缘短暂扫过纸面反光，跨度固定在本行，不能穿过字面或像运行进度一样循环。真正的重心是旧、新两次动作的**可比较关系**。材料不带授权含义，出现错过率、耗电或看不清就去掉；本批没有理由推荐高成本折射或后台模糊。

## 2　跨行业的三个取舍

以下是直接查阅的公开资料，不是这些产品的实机评估。

| 资料与机制 | 借什么；为什么不照搬 |
|---|---|
| [Ardour Aux Sends](https://manual.ardour.org/signal-routing/aux-sends/)：轨道可以旁送，推子前或后决定是否跟主推子；Show Sends 暂时把同一组大推子借给某条总线，其他控制变样或失去作用，退出后归还。 | 主回答换站不等于标题、提取跟着换；停止一个主动作也不可让人误以为旁路一定没有新调用。借的是**沿目的地反看输入**：点「谁会拿到上条答复」，只显示受这次决定影响的行。音频里复用推子有肌肉记忆优势，聊天里绝不把原「发送」原位悄悄改成「授权并发送」，不同动作必须不同字和可退路。 |
| [Gmail 撤销发送](https://support.google.com/mail/answer/2819488?hl=en)：发送后给可操作的短窗口，取消期可设 5、10、20 或 30 秒。 | 区分还没交付时的反悔与已发请求后的停止。不能从一段界面提示推断其内部实现，也不建议每条聊天都延迟 5 秒。这里把改变去向的选择留在本地，不设倒数、不默认同意；已交给服务后不使用可撤回的视觉语义。 |
| [W3C 防错说明 3.3.4](https://www.w3.org/WAI/WCAG22/Understanding/error-prevention-legal-financial-data.html)：区分可逆、校验、提交前复核，解释为何不是每次保存都确认。 | 用在不可追回的外部披露判断上，是设计类比，不宣称一般聊天受这一条的全部适用条件约束。关键时能改错，不给每次改字都设一道门。视觉同屏是帮助，不是替代校验。 |

**还有一个反方案。** 让每一个配置都是固定收件箱，不支持会话内改站；在乙站另开不带资料的新草稿。它比「改址」简单且更可预测，应作为高敏场景的强对照。代价是追问回到上下文的成本、更容易手动粘贴全部材料、跨箱后历史变碎。多任务批处理可另试宽屏「按接收者看材料」；不把音频跳线矩阵直接缩进手机。若用户常把变更读成“已经发了”，应宁选固定收件箱，也不润色同一交互。

## 3　十种窗口与五个条件

**J 局部实验**：2027-01-01 05:00:08 +0800，Node 24.22.3、Playwright Core 1.65.1、Chromium 159.0.8154.6，headless、DPR 2、禁 GPU。沿用上一批十个**特设**窗口和字号，合成长文、单行草稿、一个「试改去向」按钮。没有实际发送、请求、真实输入法或应用栏；这是一块分配给内容和操作的可用窗口，不能将 CSS px 当 Android dp。用 DOM 外框量正文区高度，不是阅读字数和人眼注视。

- **A 全时**：两行及范围与控制一直在底部，核对时仍保留草稿。太重，所以加了关键的 **A 短**：平时只有当前目的地行，改时才给全部对照，仍保留草稿。**B**：平时不占额外行，修改时对照暂借输入区；若余高不足 128 CSS px，改为独立可滚动面。128 是实验条件，不是通用阈值。
- **B 光 / B 减动**：同样内容与约束，前者增加 180ms 局部亮边平移，后者请求减动。断言执行了 1 / 0 个动画，四项几何结果与 B 一致。并未度量帧率、注意、功耗、美感或视觉偏好。

| 可用窗口，字级 | 平时正文高 A 全 / A 短 / B | 核对时正文高 A 两种 / B | 旧行、新行、范围、两操作首次同屏 |
|---|---:|---:|---|
| 320×568 | 272 / 402 / 456 | 272 / 384 | 均是 |
| 360×640 | 344 / 474 / 528 | 344 / 456 | 均是 |
| 390×760 | 464 / 594 / 648 | 464 / 576 | 均是 |
| 430×920 | 624 / 754 / 808 | 624 / 736 | 均是 |
| 600×870 | 574 / 704 / 758 | 574 / 686 | 均是 |
| 760×380 | 84 / 214 / 268 | 84 / 196 | 均是 |
| 320×600，160% | 131 / 381 / 488 | 131 / 243 | 均是 |
| 360×640，200% | 80 / 386 / 512 | 80 / 208 | 均是 |
| 390×336 | 40 / 170 / 224 | 40 / 152 | 均是 |
| 320×320，200% | 0 / 66 / 192 | 0 / 0 | 均否，B 进入独立面 |

**应当保留的反例**：相对较公平的 A 短，320×568 平时多 54、核对多 112，换来的是核对时草稿暂时不见了。**初见完整五项没有改善，均为 9/10**。极限情况下单独面也要滚动，不能声称“换全屏就能解决”。脚本让 Playwright 在需要时自动滚到按钮，不能据此断言人已看到前文。高风险长内容下一步要比较「目的地与用途在操作前就近再述一次」「先核对差异再打开操作」「保留 A 短」；不能用“滚到底”当阅读证明。两种 A 和 B 同时改变了常驻内容及是否暂藏输入，不把总差归为某个美术技巧。

**操作对照**：每条件每窗口两轮。第一轮换同名站，拿着第 7 版打开，外部将版号改为 8 后试选，拒绝并提示；返回。第二轮重新设第 7 版，同站换用途到提取，选择只存本地试验变量；返回。核对开始焦点在状态文字，回后焦点在入口；草稿值、选区 1–3 和正文滚动值复原；两按钮外框至少 48×48，核对时未见横向超宽或网络请求。测试没有复现屏幕键盘、焦点读出、长名、翻译换行、深色、离开应用或实际误触；`key` 只含合成站、用途、版号、草稿，不是可投入生产的授权依据。状态值固定，并无真正模型选择器、发送或持久状态机。

## 4　原生落点与否决门槛

- **空间**：[Compose 布局](https://developer.android.com/develop/ui/compose/layouts/basics?hl=en) 约束向下、尺寸和放置向上。`ChatScreen:1585–1614,1805–1850` 现有 Scaffold、内边距、IME 和底部区需先搞清一次性消费关系。尝试一个父布局先量变化区与剩余可用空间，再给文章余量；不足则只保留一套可滚动的核对内容，不对同一子项无限重复测量。不能仅凭长宽比或字体百分比设断点。避免焦点移出输入导致键盘收起、可用高度变化又把输入重开；一次核对期间固定目的，重建仅换呈现方式。
- **返回**：[Compose 状态保存](https://developer.android.com/develop/ui/compose/state-saving?hl=en) 的 `LazyListState.Saver` 能恢复滚动状态，但下标不是材料修订。保留原句/版本与相对位置、当前选区、返回目标，用现有草稿所有权承载未发稿，不把整篇原件或许可放进保存状态。应用重启、换分支或失去材料时恢复阅读目标，重新核对，不启动调用。读屏按“还没发送→上次→这次→范围→操作”，状态变化主动宣告一次；热切换字体和旋转时避免两套同时可达的按钮。键盘、系统返回和 TalkBack 需真实验证。
- **成本与取舍**：先验证无特效的 B 对 A 短，原生文字和局部布局成本低于逐帧取背景；**去向可靠、范围可证、重试可控**是成本最高、必须前置的部分。在离线合成端逐个验新站、同站新用途、同名同域不同账户、变化中的设置、旧回执、连续点击、取消/重进、迟到改版。误交付、把已保存当已发、隐去新增用途和改写草稿均为阻断项。再随机平衡对照顺序，分别记答对收件方及用途、恢复原句、误触、完成时间与偏好；未提高识别或牺牲阅读则不引入变形。最后才单开光效，真机核帧时、低电量、减动与浅深色。没有这样的证据，**先保留无特效版本为研究基准，不把它定为视觉方向**。

## 5　复验脚本

以下唯一 JS 块另存为临时 `route.cjs`。环境变量 `PW` 指向本机 Playwright Core 模块目录，`CHROME` 指向已有 Chromium headless shell；运行 `node route.cjs`。打印的三列依次为 A 全、A 短、B，每列是平时正文高、核对正文高、首次同屏、是否独立面。页内无外部资源，不需账号或模型。

```js
const {chromium}=require(process.env.PW), a=require('node:assert/strict');
const cases=[[320,568],[360,640],[390,760],[430,920],[600,870],[760,380],
 [320,600,160],[360,640,200],[390,336],[320,320,200]];
const html=`<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><style>
*{box-sizing:border-box;overflow-wrap:anywhere}body{margin:auto;max-width:580px;display:flex;flex-direction:column;
 height:100dvh;font:1rem/1.5 sans-serif;color:#202633;background:#faf9f6}
main{overflow:auto;flex:1;padding:0 16px}footer{padding:8px 16px;flex:none}p{margin:0}
button,input{font:inherit;min-height:48px;color:#103a5b;background:#e5edf0;border:0;padding:4px 8px;max-width:100%}
input{width:100%;background:white;color:inherit}section{padding:10px 16px;background:#f3eddc;overflow:auto;flex:none}
section p{border-inline-start:3px solid #8c5b27;padding-inline-start:10px;margin:5px 0}
#now{font-weight:bold;position:relative}nav{display:flex;flex-wrap:wrap;gap:6px;justify-content:space-between}
[hidden]{display:none!important}.whole{flex:1}.whole p{margin-block:12px}
@media(prefers-reduced-motion:no-preference){.glow #now::before{position:absolute;content:"";inset-inline-start:-3px;
 top:0;width:3px;height:33%;background:linear-gradient(#8c5b27,#fff6b9,#8c5b27);animation:once 180ms linear 1}}
@keyframes once{to{transform:translateY(200%)}}
</style><main id="read"></main><section hidden id="review" aria-labelledby="status">
<div id="status" tabindex="-1">还没发送</div><p id="before"></p><p id="now"></p><p id="scope">含通知第 7 版一段和上条回答</p>
<nav id="actions"><button id="back">回草稿</button><button id="pick">选这一次</button></nav></section>
<footer id="foot"><input id="draft" value="开场时间呢？" aria-label="草稿"><button id="open">试改去向</button></footer></html>`;
async function go(){
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try {
 const p=await b.newPage({isMobile:true,hasTouch:true,deviceScaleFactor:2});const errors=[];
 p.on('request',r=>errors.push(r.url()));p.on('pageerror',e=>errors.push(e.message));console.log(b.version());
 const el=id=>p.locator('#'+id);
 for(const [w,h,z=100] of cases){const results=[];
 for(const mode of [0,1,2,3,4]){
 await p.setViewportSize({width:w,height:h});await p.emulateMedia({reducedMotion:mode===3?'reduce':'no-preference'});
 await p.setContent(html);
 const start=await p.evaluate(({mode,z})=>{
  document.documentElement.style.fontSize=z+'%';const $=id=>document.getElementById(id);
  const r=$('read'),v=$('review'),f=$('foot'),o=$('open'),d=$('draft');
  r.textContent='周五读书夜几点开始？通知只写了入场，还不能推断开场时间。'.repeat(100);
  const title='排期 · 同名模型'; window.target='甲站';window.use='回答';window.rev=7;window.chosen=null;
  const adaptive=mode>0&&mode<4;const short=()=>{if(mode===4)for(const id of ['before','status','scope','actions'])$(id).hidden=true};
  const key=()=>JSON.stringify([target,use,rev,d.value]);let seen,y;
  function rows(){
   $('before').textContent='上次：甲站 · 回答 · '+title;
   $('now').textContent='这次：'+target+' · '+use+' · '+title;
  }
  window.gauge=()=>{const rect=id=>$(id).getBoundingClientRect();
   const fits=id=>rect(id).top>=0&&rect(id).bottom<=innerHeight;
   return [Math.round(r.getBoundingClientRect().height),['before','now','scope','back','pick'].every(fits),
     v.classList.contains('whole'),document.documentElement.scrollWidth,v.scrollWidth,
     ['back','pick'].every(id=>rect(id).height>=48&&rect(id).width>=48)];};
  if(!adaptive){rows();v.hidden=false;$('pick').disabled=true;short();}
  r.scrollTop=188;d.setSelectionRange(1,3);
  o.onclick=()=>{
    if(use==='回答')window.target='乙站';
    y=r.scrollTop;seen=key();rows();$('pick').disabled=false;$('status').textContent='还没发送';
    for(const id of ['before','status','scope','actions'])$(id).hidden=false;
    v.hidden=false;v.className='';f.hidden=adaptive;
    if(adaptive&&innerHeight-v.offsetHeight<128){r.hidden=true;v.className='whole';}
    if(adaptive&&mode>=2)v.classList.add('glow');v.scrollTop=0;
    $('status').focus({preventScroll:true});window.anim=v.getAnimations({subtree:true}).length;
  };
  $('back').onclick=()=>{r.hidden=f.hidden=false;v.hidden=adaptive;v.className='';$('pick').disabled=true;short();
    r.scrollTop=y;o.focus({preventScroll:true});};
  $('pick').onclick=()=>{if(seen!==key()){$('status').textContent='内容有变，请重看';$('pick').disabled=true;return;}
    chosen=seen;$('status').textContent='已选择，仍未发送';$('pick').disabled=true;};
  return [gauge()[0],r.scrollTop];
 },{mode,z});
 const open=async()=>{await el('open').tap();return p.evaluate(()=>[gauge(),window.anim,document.activeElement.id]);};
 const close=async()=>{await el('back').tap();
  const saved=await p.evaluate(()=>{const d=document.getElementById('draft');return [document.getElementById('read').scrollTop,
   document.activeElement.id,d.value,d.selectionStart,d.selectionEnd]});a.deepEqual(saved,[start[1],'open','开场时间呢？',1,3]);};
 const [measure,n,id]=await open();a.equal(n,mode===2?1:0);a.equal(id,'status');
 a.ok(measure[3]<=w&&measure[4]<=w&&measure[5]);a.match(await el('now').innerText(),/乙站 · 回答/);
 await p.evaluate(()=>{window.rev=8});await el('pick').tap();a.equal(await p.evaluate(()=>window.chosen),null);
 a.equal(await el('status').innerText(),'内容有变，请重看');await close();
 await p.evaluate(()=>{window.rev=7;window.target='甲站';window.use='提取'});await open();
 a.match(await el('now').innerText(),/甲站 · 提取/);await el('pick').tap();
 a.deepEqual(await p.evaluate(()=>JSON.parse(window.chosen)),['甲站','提取',7,'开场时间呢？']);await close();
 results.push([start[0],measure[0],measure[1],measure[2]]);
 }
 a.deepEqual(results[1],results[2]);a.deepEqual(results[2],results[3]);console.log([w,h,z],results[0],results[4],results[1]);
 }
 a.deepEqual(errors,[]);console.log('checks complete');
 }finally{await b.close()}
}
go().catch(e=>{console.error(e);process.exitCode=1});
```
