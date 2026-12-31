# 把「开始」和「入场」摆在一起：一次核读的空间实验

**R07-4 × [R07-3 资料审计](14-document.md)。** 本文的交互是研究假设，末尾脚本只生成临时测试页面和数值。不加载应用、不访问用户文件、不发请求、不演示真实模型，也不是新一轮用户审美投票。

## 1　先设计一句话，不先设计一个抽屉

读者收到「晚八点」，准备把这句话转给朋友。通知里也有「晚八点」。**最值得挤进同一屏的却是两个不同的动词：开始、入场。** 一张只列文件名和相关度的卡片会让这两个字离得更远。这也是为什么我不建议把 [字距](11-spacing.md) 的候选尺搬过来：这里没有天然排序，长度、相似度、段落顺序都不是可信度。

**设计提议「借一行」**：平时只读问答。在用户指定的词旁借出一小段正文空间，把原句和问题放到同一视野里；查完原位归还。借的是版面，不是消息版本、下次发送权或永久附件。与 [01 潮汐刊](07-proposals.md) 的一般脚注不同，这一次**保留问题里的谓语**，不把一句短答和一份长文件孤立比较；和 [固定稿件 B](08-wire.md) 不同，一次查证不强迫建立作品。还可直接否决整案：若无可靠的材料身份，不能显示指向某一行的入口。

| 用户所见（建议文案，非现版） | 这一步能做什么，不能替用户做什么 |
|---|---|
| 写「周五读书夜几点开始？」后选本地通知。问题下出现「仅这次 · 给排期 / 模型甲 · 1 段」 | 只在有材料时借一行，允许展开完整接收者、最小摘录、保留期限和移除。若没有可验证接收者，改为「尚未选定接收者」，不要靠截断长名称隐藏差异。选择不自动归档或发送。 |
| 回答「晚八点」后，「核对『晚八点』」 | 在能证明这次请求包含哪些段落、用户仍能读原件时，入口才可导向**当次材料**。若没有回答级明确关联，标题是「本次材料，未指明依据」；不能叫「该句来源」。只检索到、不在请求内的另列「未带入」；历史不明时不补猜。 |
| 核对时：「问：几点**开始**？」「答：晚八点。」「通知 · 第 7 版：……晚八点**入场**，旧通知作废。」 | 一次只对一对短句。重点不是绿色勾选，而是让人读到动词与限定词。可手选词、看完整上下文、关闭；原文不允许原地改。样例里的字由研究者指定，**没有自动判别蕴含**。若要追问，先预览「通知只写了入场，开场时间有说明吗？」；有未发草稿时不覆盖，不自动发。 |
| 原件已改或版本找不回：「原版不可核对」 | 同名、同一时间、相似句都不跳转。能证明旧版本且有查看权才恢复旧位置；选新版是独立比较，不回写旧答。取消、系统返回、旋转和分屏不改变阅读对象。 |
| 换模型后再问：「上次给模型甲，这次将给模型乙」 | 这时才占用醒目空间，讲明是发送哪一段、是否带上含转述的旧答。给「不带资料」「重新核对」等具体选择；不把已发给甲当已允许乙。无依据或不确定时不宣称「仅本地」。 |

**默认阅读节奏。** 文章中问与答不额外复制整页。短问答本已在视口时沿用原行；相距很远才在核读面保留一段可展开的原问，截短不得略去否定、时间范围或条件。同一答复可有多份材料，按明确引用或「本次带入」分类，先显示关系、再显示内容；不把一个句子和所有材料画成全连接图。窄屏证据太长则换到单独阅读面，仍能一键回**原句**。宽屏才考虑让原件与回答各自滚动；两个视图不做比例滚动同步，正文和原文长度并不对应。

## 2　为什么选这些机制，为什么不用它们的成品布局

以下为本批直接查阅的一手资料，非竞品实机测评。前两者提供「怎样看」，中两者提供「看的是谁」，后两者限制「何时不能再看」。

| 资料与具体机制 | 能迁移的判断 / 不照搬的部分 |
|---|---|
| [Premiere Source / Program Monitor](https://helpx.adobe.com/premiere/desktop/get-started/source-and-program-monitor-adjustments/about-source-monitor-and-program-monitor.html)：素材与已编序列分开，两边都有游标、出入点和时码，动作却不同 | 源文修订和回答版本各自有坐标，不能因两边都是「第 7 版」就建立对应。手机不放两套常驻工具栏；只让正在看的句子拥有一个临时窗口。取用只产生新候选，不改原件。 |
| [Zotero PDF 阅读与笔记](https://www.zotero.org/support/pdf_reader)：摘注可带页链与引文；Show on Page 回页，Show Item 回条目，外部阅读器不一定能复位 | 让「看原句」与「管理这份资料」是不同目的地。借鉴摘注回路而不把引文默认复制进消息或分享。若只能打开整份文件就写「打开文件」，不可声称已定位。 |
| [SillyTavern Data Bank](https://docs.sillytavern.app/usage/core-concepts/data-bank/) 区分全局、角色、聊天及独立消息附件；未启用向量化时直接附件和库文件的行为不同；召回数量、重叠、注入位置另配 | 范围先于召回；开关与实际带入是两件事。不同于按聊天默认所有角色可取，新增用途和新接收者另核。拒绝把所有检索参数常驻输入区；保留高级「试一条」但不外发。 |
| [W3C Web Annotation §4.2.4–5](https://www.w3.org/TR/annotation-model/) 区分规范化摘引及前后文、左闭右开的位置。前者可能多匹配且复制受限文本，后者遇修订容易失效 | 用文档身份、不可变修订、规范化规则版本、位置单位与范围共同定位。多匹配不自动挑第一条；存锚点不默认存摘录，检索窗口与原件坐标分开。Kotlin UTF-16 下标不能直接冒充规范化字符位置，换行、表情、组合字符需有双向映射。 |
| [Android 文档访问](https://developer.android.com/training/data-storage/shared/documents-files?hl=en)：提供方决定显示名，长度可未知，持久 URI 授权也不能保证文件移删后可访问 | 一次副本和长期链接明确分开。前者应说明是否本地留存、能否重查；后者按需取得最小持久权限，撤权后不回退同名副本。并非建议给现有导入一律加长期权限。 |
| [Compose supporting pane](https://developer.android.com/develop/ui/compose/layouts/adaptive/build-a-supporting-pane-layout?hl=en)：小窗单面切换，大窗并读，导航型容器可处理返回 | 先量可用高度再决定是否借行，不按设备型号硬分。当前依赖未显式列 adaptive 三件套（`app/build.gradle.kts:41–72`），清单锁竖向；不能把文档中的便捷接口当已接入或承诺可直接升级。先用现有原生布局与状态门做可行性验证。 |

## 3　验证过的是什么

2027-01-01 04:23:51 +0800，Node 24.22.3 / Playwright Core 1.64.1 / Chromium 159.0.8154.6 无头、禁 GPU，DPR 2。相同内容、字号、按钮和定位顺序，关闭浏览器默认滚动锚定。在前后各 120 遍相同填充句的长文里，把收起的问答块放到可用余高的 80% 处，特意考验**靠近下沿**的情况。展开后立即量问答和原句、返回键的外框是否完整落在视口，不把自动滚动后才点得到算成起初可见。不是随机用户分布。

- **A**：只展开，返回恢复旧绝对滚动值。**B**：若放不下，只向上挪到露出末端，尽量保留 12 CSS px 上距；返回按原对象与原视口相对位置复位。展开时只有前移逻辑改变，返回时只比较恢复方式。**B 光**与 **B 减动**除局部光效和减动条件外，同 B。三种 B 每行结果一致；从未以颜色或动画表示「已证实」。

| 视口 CSS px / 根字号 | 展开块高（约 px） | A：问答与原句 / 返回均完整？ | B：向上移约 px | B：问答与原句 / 返回均完整？ |
|---|---:|---|---:|---|
| 320×568 / 100% | 230 | 是 / 否 | 37 | 是 / 是 |
| 360×640 / 100% | 230 | 是 / 否 | 22 | 是 / 是 |
| 390×760、430×920 / 100% | 230 | 是 / 是 | 0 | 是 / 是 |
| 600×870 / 100% | 205 | 是 / 是 | 0 | 是 / 是 |
| 760×380 / 100% | 205 | 是 / 否 | 47 | 是 / 是 |
| 320×600 / 160% | 376 | 否 / 否 | 116 | 是 / 是 |
| 360×640 / 200% | 458 | 否 / 否 | 158 | 是 / 是 |
| 390×336 / 100% | 230 | 否 / 否 | 83 | 是 / 是 |
| 320×320 / 200% | 509 | 否 / 否 | 61 | **否 / 否** |

**因此不选「所有来源都在行内展开」。** 在这 10 个刻意安排的尺寸中，三项同时可见由 3 个变成 9 个；B 仍有明确反例，极限视口中 509 高的内容不可能同时放进 320。即便能放下，瞬移 158 px 也可能使人找不到原句。先实测展开需求，无法容纳或需要大幅移位时对照独立阅读面与固定稿；不能缩字、剪证据或遮掉返回。独立阅读面尚未在本试件实现。390×336 只是矮窗口，不是 IME 仿真。

**复位比多一层光更有价值的证据。** 10 种尺寸 × 4 条件各展开、返回三次，原句顶点误差 ≤1 CSS px，展开结果三次相同，焦点回入口，预置草稿和选区不变；各组再把同名源 `A:7` 换成 `B:7`，预设逻辑拒绝显示旧句。额外将 390×760 中上方已有内容加高 112 px，再返回，A 偏 112 px，B 偏 0。它证明固定滚动量不够；**并没证明**分页回收、旧页迟到、换版或修改中的真机读者也能找回来。该脚本有已知稳定节点，版本只在打开时校验；真实方案必须在异步结果到达、仍在查看时和动作前复核。

**光效处置。** 试件只让一道窄光沿 3 CSS px 的边缘走一次，180 ms；不点亮整张卡、不动正文。普通开启时观察到一个动画实例，关闭与减动均为零，几何相同。没有测清是否看得懂、是否更喜欢、能耗或帧尾，**因此先以无光版本为基准**，不把它叫性能优化或审美胜利。若后续获准，先在 Android 比较无光与同色静态线，再只加局部 `drawBehind` 短时移动，离屏或减动立即停。不要把 3 px 宽当成 GPU 只重绘 3 px；同机亮度、刷新率和材料固定，量帧时间尾部、峰值内存、空闲功耗和温升。无可辨收益或被误读成可信度即弃。

**Android 验收条件（未做）**：Compose 中先定分支、回复版、问题版、文档修订与范围，再以稳定条目和段内锚点还原，不能只有列表索引。返回顺序尊重 IME、临时阅读、原稿；预测返回取消不提交。读屏先报「查阅，不改变答复」与证据状态，再读问句、答句和材料，关闭归焦；支持文字缩放、深浅色、对比模式与不拖动的单手入口。测试页仅验按钮几何不小于 48 CSS px、页面不横溢、无页面错误或请求；不是 48dp、TalkBack、真实键盘、选择手柄、横屏支持或 GPU 实测。低成本是短文原位比较；中成本是跨布局还原；高成本是权限、真正的范围映射和过期治理，应先验证再投资材质。

**下一项可否决试验**：与独立稿面交替先后，以「八点入场 / 八点开场」「有依据 / 只在本次材料」「同名换版 / 撤权」「首次 / 第三次回原句」的成对题，分别看能否准确复述原文支持到哪、能否说出下次接收者、回到同一选区和未发稿、第一次发现差异的时间以及偏好。把未说明当作已证实、换人未察觉、误提交、追问覆盖、丢焦和设备负担单列，不让视觉偏好抵消。若简洁列文已经能同等完成，就不强推借行。没有读者实验，以上均不是用户态表现。

## 4　可复核的动态与版式试件

只用本地 Node、Playwright Core 与 Chromium headless shell。将下方唯一 JS 块另存成临时 `measure.cjs`，环境变量 `PW`、`CHROME` 分别指向本机模块目录与浏览器可执行文件，运行 `node measure.cjs`。测试使用固定的虚构问答和原件版本标记。`edition` 是外部条件的测试开关，不是从文字推断版本。没有持久化、剪贴板、用户输入、外部素材、模型或截图。

```js
const a = require('node:assert/strict');
const { chromium } = require(process.env.PW);
const cases = [[320,568],[360,640],[390,760],[430,920],[600,870],[760,380],
  [320,600,160],[360,640,200],[390,336],[320,320,200]];
const html = `<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
*{box-sizing:border-box;overflow-anchor:none}
body{margin:0;background:#faf9f6;color:#202633;font:1rem/1.6 sans-serif;overflow-wrap:anywhere}
main{margin:auto;max-width:560px;padding:0 16px}p{margin:0}button,input{font:inherit;min-height:48px;
max-width:100%;border:0;padding:4px 8px;color:#103a5b;background:#e5edf0}
section{padding:8px 0}aside{position:relative;border-inline-start:3px solid #33586c;
margin-top:8px;padding-inline-start:12px}aside p{padding-bottom:8px}
@media(prefers-reduced-motion:no-preference){.light aside::before{content:"";position:absolute;
inset-inline-start:-3px;top:0;width:3px;height:30%;pointer-events:none;
background:linear-gradient(#33586c,#ffe4a5,#33586c);animation:pass 180ms linear 1}}
@keyframes pass{to{transform:translateY(200%)}}
</style><main><p id="prior"></p>
<section id="pair"><p id="claim">问：周五读书夜几点开始？<br>答：晚八点。</p>
<button id="open" aria-controls="side" aria-expanded="false">核对「晚八点」</button>
<aside id="side" hidden><p id="source"></p><button id="back">返回原句</button></aside></section>
<p id="after"></p><input id="draft" aria-label="未发草稿" value="需要再问开场时间。"></main></html>`;
async function run() {
  const b = await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
  try {
    const p = await b.newPage({isMobile:true,hasTouch:true,deviceScaleFactor:2});
    const issues=[]; p.on('request', r=>issues.push(r.url())); p.on('pageerror', e=>issues.push(e.message));
    await p.setContent(html); console.log(b.version());
    const id = s => p.locator('#'+s);
    const setup = async (w,h,z,mode) => {
      await p.setViewportSize({width:w,height:h});
      await p.emulateMedia({reducedMotion:mode===3?'reduce':'no-preference'});
      return p.evaluate(({z,mode})=>{
        const q = s => document.getElementById(s);
        document.documentElement.style.fontSize=z+'%';document.body.className=mode>=2?'light':'';
        q('prior').textContent=q('after').textContent='本次活动由书店和读者共同筹备。'.repeat(120);
        q('draft').setSelectionRange(2,4);
        window.edition='A:7'; window.n=0; const key=window.edition;
        const rect=()=>q('pair').getBoundingClientRect(); let y,origin;
        q('open').onclick=()=>{
          y=scrollY;origin=rect().top; q('open').setAttribute('aria-expanded','true');
          q('source').textContent=key===window.edition?
            '通知 · 第 7 版\n本周五读书夜改为晚八点入场，旧通知作废。':'原版不可核对';
          q('side').hidden=false;
          const r=rect();
          if(mode && r.bottom>innerHeight-12) scrollBy(0,Math.min(r.top-12,r.bottom-innerHeight+12));
          window.n=q('side').getAnimations({subtree:true}).length;
        };
        q('back').onclick=()=>{
          q('side').hidden=true;q('open').setAttribute('aria-expanded','false');
          if(mode) scrollBy(0,rect().top-origin); else scrollTo(0,y);
          q('open').focus({preventScroll:true});
        };
        const top=rect().top+scrollY;
        scrollTo(0,top-Math.floor((innerHeight-rect().height)*.8));
        return rect().top;
      },{z,mode});
    };
    for(const [w,h,z=100] of cases){
      const rows=[];
      for(const mode of [0,1,2,3]){
        const start=await setup(w,h,z,mode);
        const visits=[];
        for(let i=0;i<3;i++){
          await id('open').tap();
          const result=await p.evaluate(()=>{
            const r=s=>document.getElementById(s).getBoundingClientRect();
            const visible=s=>r(s).top>=0 && r(s).bottom<=innerHeight;
            return [visible('claim')&&visible('source'),visible('back'),Math.round(r('pair').top),
              Math.round(r('pair').height),window.n,document.body.scrollWidth,
              ['open','back'].every(s=>r(s).width>=48&&r(s).height>=48)];
          });
          a.equal(result[4],mode===2?1:0); a.ok(result[5]<=w&&result[6]); visits.push(result.slice(0,4));
          await id('back').tap();
          const state=await p.evaluate(()=>{
            const d=document.getElementById('draft');return [document.getElementById('pair').getBoundingClientRect().top,
              document.activeElement.id,d.value,d.selectionStart,d.selectionEnd,document.getElementById('side').hidden];
          });
          a.ok(Math.abs(state[0]-start)<=1); a.deepEqual(state.slice(1),['open','需要再问开场时间。',2,4,true]);
        }
        a.deepEqual(visits[0],visits[1]);a.deepEqual(visits[1],visits[2]);
        await p.evaluate(()=>{window.edition='B:7'}); await id('open').tap();
        a.equal(await id('source').innerText(),'原版不可核对'); await id('back').tap();
        rows.push(visits[0]);
      }
      a.deepEqual(rows[1],rows[2]);a.deepEqual(rows[2],rows[3]);
      console.log([w,h,z],rows[0],rows[1]);
    }
    for(const mode of [0,1]){
      const start=await setup(390,760,100,mode);await id('open').tap();
      await p.evaluate(()=>{document.getElementById('prior').style.paddingTop='112px'});
      await id('back').tap();
      const drift=await id('pair').evaluate(el=>el.getBoundingClientRect().top)-start;
      console.log('earlier content grew 112px',mode,drift);
      a.ok(Math.abs(drift-(mode?0:112))<=1);
      await p.evaluate(()=>{document.getElementById('prior').style.paddingTop='0'});
    }
    a.deepEqual(issues,[]);console.log('checks complete');
  } finally {await b.close();}
}
run().catch(e=>{console.error(e); process.exitCode=1;});
```
