# 折口：提醒换了地方，为什么手指下的句子还是没了？

**R07-4 · [打开离线联排实验](25-fold.html) · [对应智能体审计](23-reviewer.md)**

先试着读到「周五读书夜，晚八点开场」。把「核原句与更正」放在离输入条一指远的地方。此时有人建议改交另一站复核。把提示从标题下挪到输入条上方，句子果然不再往下跳，**但按钮仍可能被挤出可读区**。这两种错觉很容易从单张效果图上漏过去。

本批不再发外观猜测稿。接续[核读](16-proofreading.md)、[改址](19-address.md)与[复写校样](22-proof.md)，把连续对话、原句、来源、草稿、去向和任务进度放回同一阅读面。**当前倾向：保留一句短的阶段提示，只在能排下时再露出变化原因。** 不据此确定全局视觉，不称读者理解了或更喜欢它。

## 1　走一遍；再换成两个人物

这是研究用的 HTML，静态文字、脚本驱动，**不是应用功能**。无模型、真工具、外部请求、持久存储或发送按钮。刷新丢失，别填真实资料。默认 E。点右上角短签打开任务面板，在面板下部可切 A～E 或换样本，切换会清空试写。

1. 在底部试写一句话。点右上角短签，用「模拟下一步」逐步从建议到核对中、未取到、用已给更正拟稿。**查不到并不凭空变成查到了**：样本额外提供一段明确的新通知。看正文里原先的错误说法，打开「核原句与更正」再返回。不修改旧稿。
2. 再推进一步，出现转交提议。打开去向并返回，仍须决定；未处理时不能采用。此例不允许发布，也不给授权发送的捷径，只能放下待定或明确「不转交」。之后点核原句，试「模拟原稿换版」再采用，旧预览失效。重开预览、选择「只在本页采用」，原答下面多一条注记；再从同处撤回。**实际仅演示内存变量、条件和焦点，不应用于下一次生成。** 换版只改试验号，没做真版本差异或合并。
3. 换到《北渡》。渡工读了信，阿芜只见过信封，初遇线不能按重逢线的所知写。人物去向和网络去向同时变化，比名称相同的两个搜索站更难看清。这里读者为有权看材料的作者；不能拿这个例子为剧情角色读取全部资料作证。对照里“未转交”表示放弃新的提议，绝非撤回曾经发出的内容。

**短句换的是动词，不是百分比。** 「仅建议」没有尝试，「核对中」不能暗示对方已收，「未查到」不宣判内容错误，「稿已拟」不意味着已经采用。短签有折角轮廓，需决定时留下断口、换文字和颜色；长行从输入区上方生出，不在说话者和每条回复旁复制图标。正文采用连续衬线字面，用户委托退入左侧缩进，核读对象保留原字重心，只有那一句和局部注记共用下边。亮/暗各有实底，不借毛玻璃暗示下面仍能点。**没有用持续动效伪装工作仍在推进。** 快速切换和焦点静止时优先保住字的位置。细长折口作为状态识别是否有用，仍须有无形状盲对照，否则删。

若以后有真正可交付动作，应在同一任务入口分开「拟稿完成」「交给某处，未获确认」「某处确认收件，哪一版」。收件也不能说收件人读过。本例用户明确不发布，**不演示交付成功**，更不给一个会紧邻“只采用”的发送按钮。过期冲突、输入意图与实际接收者三者不要共享一个绿色勾。

## 2　为什么试这种折口

本批不连外部服务。第一项是独立的本地非 AI 例证，其余是回看此前已记录的一手资料，不宣称新访谈或竞品实机走查。

| 在哪儿遇到类似难题 | 机制与限制 | 迁移后的改变 |
|---|---|---|
| 版本管理：最终画面相同，是否没有待办？ | `2027-01-01 06:26:21 +0800` 在另一个临时空仓用 Git 2.43.0 实测。已提交「八点开场」，将「八点入场」加入索引，再在工作文件改回原话。`git diff --quiet HEAD` 返回 0；两段独立差异各 1 增 1 删。`git status --short` 是 `MM`，长版明确分出准备提交与未暂存两段。两个位置各有含义，但短码需专家记忆 | 如今原话没变，仍可能有待采用更正和待处理转交。不能以“正文相同”收掉提示。用任务动词保留阶段，用一个可返回的入口解释**原稿、将要采用、实际已交给谁**。不把两个字母或软件工程分区移植上手机 |
| 系统实时活动：[Live Activities](https://developer.apple.com/design/human-interface-guidelines/live-activities)，见 [02](02-mechanisms.md) | 紧凑或展开时，固定关键事实的相对位置可以减少重找；缩写不适合说明复杂风险 | 让原句、当前草稿、阶段提示有稳定坐标。**是否有地方展开，取决于刚才正在核的那句话**，不只看屏幕宽度。不是推断 Android 后台保活 |
| 音频混音：[Ardour Aux Sends](https://manual.ardour.org/signal-routing/aux-sends/)，见 [19](19-address.md)；排版校对：[InDesign](https://helpx.adobe.com/indesign/desktop/collaborate-and-review/track-changes-and-review/track-text-changes.html)，见 [22](22-proof.md) | 前者能从接收端回看参与轨道，后者从光标看局部修订。两种视角不适合整页常驻，且改混音与外发资料的可撤回性不一样 | 从“去向”看将交出的材料，从“原句”看可改的范围。两条入口指向同一决策，半途中材料变化要失效。切换视角不改正文，也不把“去向”原位换成确认授权 |

**多出来的一步**：读者不应替机器决定在哪里放“状态栏”。状态更新先试排；如果新条让当前核读句或它的操作消失，就收成原位置的短签。人主动点开再解释。相反，遇到原稿相同但待提交动作不同，短签不能因文字无差异消失。此例把位置保护与内容的阶段分离，不能用单一动画进度描述。

## 3　两次被否定的假设

- **“只在变化时出现肯定更好。”** 不是。空闲确实能还回高度，顶部突然插入会移动阅读目标。把新条改到下面能消位移，但未必保得住句子。
- **“只测正文上方一个位置就够。”** 06:32:45 首轮 4 案、2 样本、10 窗口、亮暗，近上方目标下四案待决定时都为 18/20（亮暗相同）。06:33:37 加下方锚与 E；06:34:11 补核锚点达成与回程，以下取最终一次，不是累积样本。

| 方案 | 平时 → 变化时 | 靠上：决定时句与入口同屏 | 靠下：决定时同屏（原来同屏 → 现在） | 决定时额外详情可见且无需内滚，上 / 下 | 从稿已拟到待决定，目标顶端最大位移 |
|---|---|---:|---:|---:|---:|
| A 常驻 | 顶部阶段与去向一直显示，标题旁是固定入口 | 18/20 | 16 → 16 | 16 / 16 | 0 |
| B 只遇变化 | 失败或新去向在顶部出现 | 18/20 | 20 → 6 | 16 / 16 | 173 |
| C 短签 | 标题旁固定一个当前动词，不另加行 | 18/20 | 20 → 20 | 0 / 0 | 0 |
| D 只遇变化 | 与 B 相同的行放在输入条上方 | 18/20 | 20 → 6 | 16 / 16 | 0 |
| E 折口 | 保留 C，变化时试排 D；提示自身或原句和入口不全则只留 C | 18/20 | 20 → 20 | 16 / 6 | 0 |

**不要把 20 当成人数。** 每列是两套文字 × 十窗口。目标上沿放正文可用高的 20%，或让入口底边距正文底部 16 CSS px。小稿遇长窗滚不到目标点，仍按实际位置计，未删反例。B/C/D/E 各有 13/20 个下方锚精确命中（容差 1），该子集中 B 和 D **13 次都丢了同屏**；E 保住，但 **13 次都没自动露出详情**。不是“下方也可同时看清两者”。C/E 在极小大字靠上时也没让超高内容自动变短。A 不是始终不动，从核对中到拟好，上、下两组的最大位移各为 24，在“拟好”到“待决定”之间才为 0。

- 320×568 待核时 A 正文高 396，其他 454；新去向出现 B/D 回到 396，C 为 454。360×640、字号 200% 时 A 从 372 变 348，B/D 从 520 变 348，B 目标可移动 173；E、C 这组保持 520。A/B/D 的提示本身有 4/20 需内滚（提示区上限 27dvh）。E 改成只留短签。几何量的亚像素取整口径不同，位移不一定正好等于整数高度之差。
- 最终 400 个布局条件：五方案 × 两样本 × 十窗口 × 两锚 × 亮暗。两色下逐项几何结果相同，表只算一次。DOM 触发核去向、返回未决、拒绝、原稿变化时拒用、再开采用与撤回；检查草稿值、1–3 选区、焦点、指定回程滚动差、按钮外框至少 48×48、容器未横溢、页面请求 0。另在 360×640 和 320×320 大字用 E 的创作样本跑 Playwright 指针与 Escape；其自动滚动不等于读者看见或触控成功。没有人工美术或读屏验收。所有窗口为可用网页尺寸，单位 CSS px，字号 160/200% 是根字号试验，不是 Android dp/sp 或真实 IME。

**最强对照是 C，不是 A。** 如果人在短签上已经能判断何时停、何时点开，E 的额外文字未带来理解增益，就选 C。E 只保证样稿在事件发生时检查一次已知句，未做旋转、输入法推挤、快速滚动、长标题、多任务抢占、焦点跨窗口。动态行为是把决定的说明搬到适合的空处，不是依靠动效吸引人。大段正文没有明确锚时不能假装知道眼睛在哪里；处在复制、选字或键盘输入中，优先静止和明确的未决提示。**无论选哪种，未核去向不能自动继续。**

## 4　如果走 Android，先要证明什么

1. **先做无副作用的原生对照。** 以目标版本和句段位置定位，不拿列表行号充当锚。根布局统一消费系统栏和 IME；按实际窗口与字体度量标题及输入区。固定一处任务入口，正常群聊不重复贴工具名。长标题要有可读全名，短签过宽时换到独立任务入口，不能继续挤模型与导航。此样本没有实现整套顶栏和发送控件，故未关闭 AR-44/45。
2. **E 的额外成本与边界。** C 只需稳定标题和任务入口；E 还需在变化时按宽度、字级、方向和状态度量短说明，结合已可见锚范围判定。先试一次不占位测量再决定；不要一帧插入、下一帧收回，也不随 token/滚动每帧试排。测量未知、目标失效、焦点迁移或窗口重建先用 C；一次操作中别反复翻转。比较原生帧时间长尾、重复测量、内存、暗色与省电；无收益不加模糊、着色器或循环光效。
3. **可达性与反馈。** 短签有阶段文字、操作名与明确的未决状态，读屏只在需要人决定、失败和明确完成时提示，不能每个 token 抢焦点。预览关闭先退预览、回原句或入口，不退出会话；系统返回、预测返回、横向长标题、读屏探索顺序、IME 选区和 TalkBack 焦点需在隔离设备验。当前仅网页对照，不借研究安装。
4. **阅读测试先于视觉定案。** 对 C 和 E 随机顺序试同一段，测试人指出“谁说的、哪句有证据、改了什么、谁已经收到、下一步如何不发送”。分别测原句回找、误判已送达、漏读待决定、撤回和主观愿意长期阅读的原因。再逐项比较短签形状、材质与转场，若效果提高误判立即停。多模型配置和角色展示也可沿用“正文不变但接收者变化”的问题，不推定所有页面都应有同一个签。

## 复现脚本

在本文件目录，已有 Node、Playwright 和 Chromium，无需联网。将下段另存到临时目录，设 `PW` 指向 Playwright 模块、`CHROME` 指向无头可执行文件，`node /临时目录/fold.cjs`。本机 Node 24.22.3，Chromium 159.0.8154.6，禁 GPU，DPR 2。换字库、浏览器或文本应重记测量值。

```js
const assert=require('node:assert/strict'),{chromium}=require(process.env.PW);
const html=require('node:fs').readFileSync('25-fold.html','utf8');
const sizes=[[320,568],[360,640],[390,760],[430,920],[600,870],[760,380],[320,600,160],[360,640,200],[390,336],[320,320,200]];
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try{
  const p=await b.newPage({deviceScaleFactor:2,offline:true});let net=0,errors=[];
  p.on('request',()=>net++);p.on('pageerror',e=>errors.push(e.message));await p.setContent(html);
  const data=[];
  for(const [w,h,z=100] of sizes){
   await p.setViewportSize({width:w,height:h});
   for(const theme of ['light','dark']){
    await p.emulateMedia({colorScheme:theme});
    for(const m of 'ABCDE')for(let i=0;i<2;i++)for(const low of [false,true]){
     const r=await p.evaluate(({m,i,z,low})=>{
      const has=(q,id)=>{if(!q)throw Error(`${m}/${i}/${z}: ${id}`)};
      document.documentElement.style.fontSize=z+'%';start(m,i);
      const win=$('read'),draft=$('draft'),bar=$('strip');
      const rect=e=>e.getBoundingClientRect(),tap=id=>$(id).click();
      const fit=()=>{for(const el of [document.documentElement,$('book'),win,bar,$('sheet')])has(el.scrollWidth<=el.clientWidth+1,el.id+' overflow');
       for(const el of document.querySelectorAll('button'))if(el.getClientRects().length)has(rect(el).width>=48&&rect(el).height>=48,el.id+' target')};
      const metrics=()=>{fit();const s=rect($('sentence')),box=rect(win),a=rect($('ref'));
       return {height:win.clientHeight,y:Math.round(s.y),placed:Math.abs(low?box.bottom-a.bottom-16:s.top-box.top-win.clientHeight*.2)<=1,seen:s.top>=box.top-1&&s.bottom<=box.bottom+1&&a.bottom<=box.bottom+1,
        clip:bar.scrollHeight>bar.clientHeight+1,note:bar.hidden?0:Math.round(rect(bar).height),caption:$('task').textContent}};
      const enter=id=>{const before=win.scrollTop;$(id).focus({preventScroll:true});tap(id);has(document.activeElement===$('label'),'panel');fit();return before};
      const closed=(id,t)=>{has(!$('sheet').open&&document.activeElement===$(id),'focus');has(Math.abs(t-win.scrollTop)<=1,'scroll');
       has(draft.value==='留给下一次'&&draft.selectionStart===1&&draft.selectionEnd===3,'draft');fit()};
      draft.value='留给下一次';draft.setSelectionRange(1,3);display(1);
      win.scrollTop+=low?rect($('ref')).bottom-rect(win).bottom+16:rect($('sentence')).y-rect(win).y-win.clientHeight*.2;const work=metrics();
      display(2);const miss=metrics();display(3);const ready=metrics();display(4);const hold=metrics();
      let t=enter('address');tap('back');closed('address',t);has(step===4,'do not approve');
      t=enter('ref');has(!$('use'),'choice pending');tap('back');closed('ref',t);
      enter('task');tap('decide');tap('deny');has(step===5,'refused');const after=metrics();has(document.activeElement===$('task'),'nested return');
      t=enter('ref');tap('conflict');tap('use');has(step===5&&$('use').disabled,'changed');tap('back');closed('ref',t);
      t=enter('ref');tap('use');closed('ref',t);has(step===6&&$('sentence').textContent===item.old,'adopt');
      t=enter('ref');tap('undo');closed('ref',t);has(step===5&&!$('annotation').textContent,'undo');
      return {work,miss,ready,hold,after};
     },{m,i,z,low});data.push({w,h,z,m,i,theme,low,...r});
    }
   }
  }
  for(let j=0;j<data.length;j+=40)for(let k=0;k<20;k++)assert.deepEqual({...data[j+k],theme:'dark'},data[j+k+20]);
  const rows=data.filter(d=>d.theme==='light');
  for(const m of 'ABCDE')for(const low of [false,true]){
   const a=rows.filter(x=>x.m===m&&x.low===low),move=x=>Math.abs(x.hold.y-x.ready.y),cnt=f=>a.filter(f).length;
   console.log(m,low?'low':'high','pending',cnt(x=>x.work.seen),'ready',cnt(x=>x.ready.seen),'decision',cnt(x=>x.hold.seen),
    'lost',cnt(x=>x.ready.seen&&!x.hold.seen),'note',cnt(x=>x.hold.note>0),'clipped',cnt(x=>x.hold.clip),
    'moved',cnt(x=>move(x)>1),'max',Math.max(...a.map(move)),'worst',Math.min(...a.map(x=>x.hold.height)));
   console.log('placed',cnt(x=>x.work.placed),'then lost',cnt(x=>x.work.placed&&x.ready.seen&&!x.hold.seen),'then note',cnt(x=>x.work.placed&&x.hold.note>0),
     'on return',cnt(x=>Math.abs(x.work.y-x.after.y)>1),'first move',Math.max(...a.map(x=>Math.abs(x.ready.y-x.work.y))));
   console.log(a.map(x=>[x.work.height,x.hold.height,move(x)].join('/')).join(' '));
  }
  for(const [width,height,z] of [[360,640,100],[320,320,200]]){
   await p.setViewportSize({width,height});await p.evaluate(v=>{start('E',1);document.documentElement.style.fontSize=v+'%'},z);
   const hit=id=>p.locator('#'+id).click({timeout:3000});await p.locator('#draft').fill('保留');
   for(let i=0;i<4;i++){await hit('task');await hit('next')}
   await hit('address');await p.keyboard.press('Escape');assert.equal(await p.evaluate(()=>step),4);
   await hit('address');await hit('deny');await hit('ref');await hit('use');await hit('ref');await hit('undo');
   assert.deepEqual(await p.evaluate(()=>[step,$('draft').value,document.activeElement.id]),[5,'保留','ref']);
  }
  assert.equal(net,0);assert.deepEqual(errors,[]);console.log('OK',data.length,process.version,b.version());
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
```
