# 不写文章的人，为什么还要回来？

R07-5 集中反证 · [方向报告](40-direction.md) · [入口反例](41-find.md)。结论：**不把一份文稿当作共同单位，也不把一句话钉在原像素当作共同风格。** 问题、数表、演出、委托各有自己的完成条件。共同的是：看得见自己动的是哪一处，能换个角度看而不改变它，回来还能继续。我们拿三件不写文章的事挑战这套说法。以下不是应用新功能、用户试用或设计定稿。

## 1　电表：给你一张完全正确的图，它仍然答不了这个问题

> “剧场两次联排，这周五平均每小时用电少了吗？”

两根柱子，上周五 12 度，本周五 9 度。**比较总量，少了四分之一。题目问的是每小时。** 假定同一表计、范围一致、两次均有完整耗电量。只改变第二次时长，得到三种答案：

| 时长（上次 → 本次） | 每小时用电量（度） | 能说什么 |
|---|---|---|
| 120 → 120 分钟 | 6 → 4.5 | 少了四分之一 |
| 120 → 60 分钟 | 6 → 9 | 反而多了一半 |
| 120 → 未提供 | 6 → 未知 | 只能比总量，缺本次时长 |

**J，真实解析，非像素比较。** 在行式 `data` 中保留分钟数，只声明电量序列；三份 JSON 不同，`ChartRowParser.parse` 三份相等，`parseChartSpec` 也三份相等。按原始输入另算才得到上表。把分钟数也声明成系列，三份表现模型可区分，却仍共用此试件的 `valueSuffix=" kWh"`，不能直接在同一标尺上比高低。证据：[行式解析](../../../app/src/main/java/ai/roleplay/domain/rendering/ChartRowParser.kt#L91-L179)、[绘制前转换](../../../app/src/main/java/ai/roleplay/ui/components/rendering/ChartBlock.kt#L94-L187)。**这是表示按选定字段投影的边界，不是现版算错或原文丢失的新缺陷**，也不等于实际测了图上每个标签。另见 [AR-62 和内容能力表](12-route.md)。

**设计改判：从“保住图上一根柱”改为“保住提问的量”。** 上次、本次两个日期是稳定的行；在总量旁按“按小时看”，旁边先露出用来相除的时长，再排出各自的结果。两行数字对位，分母直接落在它所解释的数下。两种量分开标尺，不让旧柱平滑变成另一单位的柱；手指松开仍能回到原日期，读屏先读口径再读结论。缺时长就留明确缺口，不能缩成零。核算来源、单位或时段不成立时，只显示“图里是总量，还不能回答每小时”。模型写的说明不算计算证据。**如果只想知道答案，到此结束。** 选择“下周再比”才留本人有权保留的原数修订、时间段、单位与运算规则。重新筛选不重问模型；只有旧图不假装可重算。若普通两行算式已经更清楚，就不做动画或专用图表工作页。

## 2　另两次回访，故意不造一份稿

**旅客在场，还是她听过？** 旅客和渡工同名阿芜。在主线初遇，渡工拆信，旅客只看见信封；在另一条线，渡工当众念了信。让名字、头像、地点乃至选中的台词一样，只换剧情线。若只按人物返回，会把另一条线的告知带过来；若只按场次返回，换看渡工又可能把写作对象换掉。**设计**：舞台退出时，岸线、人物和信封都可去掉，留下“主线 · 初遇 / 正在写阿芜（旅客）”。临时查阅必须写“只看阿芜（渡工）”。返回先核原线、场次和写作人，读权不足不展示另一线的线索。想查同一个人跨场的变化可从人物进入，但切到另一线继续说要另选，明示谁听过什么、哪些没记录。公开说过不能撤作秘密；D11 默认同桌历史不等于密谈隔离。此为设计走查，依据为[现版署名链](04-identity.md)、[多人协议对照](23-reviewer.md)和[找回对照](26-return.md)，没有测人能否认出两位阿芜。

**晚场查完了吗？** 第一次问的是上周五，答复完整；第二次问本周五，只收到“本周五”。若按场馆折成一个“已查”，人会见到上次的答案，或误以为本次有结论。若每次回信都另立一个永不过期的待办，简单问答就成了清空收件箱。**设计**：这一次显示“只收到开头，是否查完还不确定。没有再查。”旧结果写明日期另查。需要人决定的才进入续做；仅查看不做第二次请求。人可以选择不再跟进，撤下提醒，不改成“已查完”，不代表停止远端，按保留许可处理历史。没有本地留存权就不保证下次还能查。重问需要新动作、重核范围与费用；靠本地锁不能保证对侧只做一次。依据为[执行与交付](36-handover.md)、[中断后重开](38-away.md)；这里没有真实查询或新增执行器。

**所以收窄 B 案**：继续的入口不是“所有产出”，而是本人明确要继续的对象，或确实要本人决定的事。角色可以直接开场，不先与助手问答；已处理的受托事项回到有权看的记录，不强迫转成文件。找历史原句用逐处命中，不用目录代表答案。若同样容易从原讨论回来，就不要加一级“续做”。这三题不提供需求频率，不能证明 B 胜过阅读流。

## 3　视觉反例：两段都放得下，第一段却不能保持居中

每题只拿上面**做判断的最短文字**。原对象 A 和查到的事实 B 用同一份文案、同一字号，固定留返回位。比较上下整组重排、A 保在正中而 B 完整放上或下、左右等宽、左右 2:3。正中是压力条件，不代表人通常停在中间。只有两块同时完整、没有横向溢出才算装得下。每题 7 个窗口 × 2 个字号；同一批再禁止把选定的量词、称谓和判断词拆开，不是额外用户样本。

| 条件 | 上下整组 | 保在正中 | 等宽左右 | 2:3 左右 | 四种都装不下 |
|---|---:|---:|---:|---:|---:|
| 普通断行，共 42 | 35 | 24 | 32 | 35 | 7 |
| 保词：电表，14 | 11 | 6 | 10 | 11 | 3 |
| 保词：同名角色，14 | 12 | 9 | 9 | 9 | 2 |
| 保词：查询，14 | 12 | 9 | 10 | 9 | 2 |
| 保词合计，42 | 35 | 24 | 29 | 29 | 7 |

**“正中”列是上下可排条件的子集，不是四种偏好的投票。** 若可用高为 V，第一段高 A，第二段高 B，上下排只需 `V−A ≥ B`，正中还需较大的一侧 `ceil((V−A)/2) ≥ B`。因此前者通过数不会更小。要量的是约束在这些文案上究竟多排除了哪些情况，而不是证明居中必然不好；停在别处、主动重排或分步阅读可能更合适。这也解释了为什么脚本统计“四种都不通过”不用再单列正中。

- **能装下，不等于能原位装下。** 320×568、32px，人物题有效高度 508，A 高 166，B 高 270。总计 436，两者合排能看完；A 居中时两侧各空 171，差 99。此时宁取整页重排，不把 99px 当成可以悄悄推开编辑位置的动效预算。
- **2:3 不一定赢。** 同一题普通断行时等分需 510，2:3 只需 414。要求“阿芜（旅客）”等不拆时，这两种双栏都有文字越界。所有 42 组保词后，等分和 2:3 分别有 9 和 10 组横溢，已扣除；两者总数相同，通过的却不是同一批。840×420、32px 电表题只有 360 高，等分需 372，2:3 只需 228；412×892、32px 查询题反而等分可放、2:3 溢出。**先量文字，再定栏，不依“宽屏”标签。**
- **上下排也不是定律。** 看过首组结果后专门追加 840×224，不纳入上表；16px 电表可用 176，上下需 202，左右均只需 132；32px 可用 164，连 2:3 也要 228。这是主动构造的反例，不是设备份额。若这些词太长仍放不下，先把名称与身份改为相邻、各自读全的两行再测；不许靠裁字通过。

**设计决断**：把“留行”降为局部手段。默认对照页放完整的两边，返回原处；同一关系反复看且原位容得下才试临时让位；两边都可读、并读真有帮助才试并栏。多处比较先选一处，放不下分步读，不在屏外省掉否定、日期或人名。读屏先主体再依据；若视觉只能放在上边，要单验阅读次序。手势退出和返回键不偷偷采用。**要保住的是人正在判断的差别，不是每次都表演同一种移动。**

**证据限制**：离线 Chromium，测文字框，不含柱图、立绘、编辑器、系统栏、真实键盘、读屏、操作时间、实际渲染成本和美感。左右栏在相同可读关系下比较，不允许以并排为由显示无权材料。保词集合是设计压力题，可调整，不宣称所有断词必然误读。上下整组也可在独立页，不能据此区分页数偏好或推断固定导航更好。下一关是控制文案和字体的实际整页对照、原处找回、盲序观感、Android 帧与资源；门见[主报告 §7](40-direction.md)。

## 4　复现，不安装、不修改业务

`a09b28a`（应用同 `6228b71`），2027-01-01 +0800。另建一次性目录，用 `git archive` 取 `app gradle build.gradle.kts settings.gradle.kts gradlew gradle.properties`，在解包根写本地 SDK 路径，依赖已缓存。先跑未加试件的基线：10:27:36 `--offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug` 在 `:app:packageDebug` 失败，只报分包任务，原因不明；同目录加 `--max-workers=1 --stacktrace` 重跑 10:29:11 通过，XML 89 套 963 项，零错败跳。不是两次干净构建或故障修复证明。

之后仅在解包根把下段存为 `app/src/test/java/MeasureTest.kt`，`./gradlew --offline --no-build-cache --max-workers=1 :app:testDebugUnitTest --tests '*MeasureTest'`；10:30:12 两项通过，未计入项目测试。额外的分钟字段是试件数据，不主张图表协议须自动理解未声明字段。

**另一次独立核验，2027-01-01 +0800。** #47 取同一提交的全新隔离归档，先按单 worker 离线禁构建缓存带 `--stacktrace` 跑原基线：10:44:03 调试构建与 XML 89 套 963 项通过，零错败跳；后加入下段，10:44:35 两项通过，零错败跳。10:42:27 复跑 [41](41-find.md) 与本页离线窗口对照，输出逐字同。没有复现前述分包失败，也没有验证其成因。

```kotlin
package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.ChartRowParser
import org.junit.Assert.*
import org.junit.Test

class MeasureTest {
    private fun raw(m:Int?) = """{"chartType":"bar","xKey":"day","valueSuffix":" kWh",
        "series":[{"dataKey":"energy"}],"data":[
        {"day":"上周五","energy":12,"minutes":120},
        {"day":"本周五","energy":9,"minutes":$m}]}"""
    private val cases = listOf(120, 60, null).map(::raw)
    @Test fun totalsAgreeWhenPaceDoesNot() {
        val rows = cases.map { requireNotNull(ChartRowParser.parse(it)) }
        val specs = cases.map { requireNotNull(parseChartSpec(it)) }
        assertEquals(3, cases.distinct().size)
        assertEquals(1, rows.distinct().size)
        assertEquals(1, specs.distinct().size)
        assertEquals(listOf(12f,9f), specs.first().series.single().values)
        assertEquals(" kWh", specs.first().valueSuffix)
        val rates = cases.map { json ->
            val data = org.json.JSONObject(json).getJSONArray("data")
            (0..1).map { i -> data.getJSONObject(i).run {
                if (isNull("minutes")) null else getDouble("energy") * 60 / getInt("minutes")
            } }
        }
        assertEquals(listOf(listOf(6.0,4.5),listOf(6.0,9.0),listOf(6.0,null)), rates)
    }
    @Test fun declaringDurationChangesRepresentation() {
        val explicit = cases.map { requireNotNull(parseChartSpec(it.replace(
            "\"energy\"}]", "\"energy\"},{\"dataKey\":\"minutes\"}]"))) }
        assertEquals(3, explicit.distinct().size)
        assertEquals(listOf(120f,60f,null), explicit.map { it.series[1].values[1] })
        assertTrue(explicit.all { it.valueSuffix == " kWh" })
    }
}
```

另存下段为 `place.cjs`，指定环境变量 `PW` 为 Playwright Core 模块目录，`CHROME` 为既有 headless shell 的完整路径，`node place.cjs`。Node 24.22.3、Playwright Core 1.65.1、Chromium 159.0.8154.6；宿主 `fc-match 'sans-serif:lang=zh-cn'` 返回 Noto Sans CJK JP Regular，不保证逐字字体，复跑换字体可能改数。10:31:08 首轮，10:31:58 补 2:3 和矮窗，再加保词。早期保词测到 320×300 可被溢出撑成 333×313，弃用该版；终版限制容器溢出，横溢一律判失败，断言每次宽高和返回位，10:33:30 通过。网络请求计数为零。输出每行依次为保词、题、样本数、上下通过、居中通过、等分通过、2:3 通过、两种左右横溢数和四种都不通过数。居中按整块外框推算，不是实测动画。

```js
const {chromium}=require(process.env.PW), check=require('node:assert/strict');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--disable-gpu']});
 try {
  const p=await browser.newPage({offline:true,isMobile:true,deviceScaleFactor:2,reducedMotion:'reduce'});
  let net=0;p.on('request',()=>net++);console.log(browser.version());
  await p.setContent(`<!doctype html><html lang=zh-CN><meta name=viewport content="width=device-width,initial-scale=1"><style>
  *{box-sizing:border-box}body{margin:0;font:1rem/1.5 sans-serif;overflow-wrap:anywhere;overflow-x:clip;text-size-adjust:none}
  header{padding:6px 12px;min-height:48px}main{margin:0 16px}section{padding:8px 0}section+section{border-top:2px solid}
  p{margin:0}p+p{margin-top:6px}aside{display:grid;gap:16px}section{min-width:0;overflow:hidden}span{white-space:nowrap}
  </style><header>返回原处</header><main><article></article><aside></aside></main>`);
  const samples={
    chart:[['两次联排 · 总用电量','上周五 12 度，本周五 9 度'],['剧场电表 · 同一表计','上周五 2 小时，每小时 6 度。','本周五 1 小时，每小时 9 度。','总量少了，每小时反而多了。']],
    actor:[['北渡 · 初遇 · 主线','正在写：阿芜（旅客）'],['只看：阿芜（渡工）','渡工拆了信，旅客只看见信封。','没有记录表明旅客读过信。']],
    task:[['本周五有晚场吗？','甲站 · 第二次查询'],['只收到“本周五”。','是否查完还不确定。没有再查。','上一次确认的是上周五。']]
  };
  const rows=[];
  for(const [w,h] of [[320,300],[320,568],[360,400],[360,800],[412,892],[600,600],[840,420],[840,224]]){
   await p.setViewportSize({width:w,height:h});
   for(const size of [16,32])for(const [name,text] of Object.entries(samples))for(const keep of [false,true]){
    const r=await p.evaluate(({text,size,keep})=>{
     const $=s=>document.querySelector(s);document.documentElement.style.fontSize=size+'px';
     const join=x=>keep?x.replace(/上周五|本周五|\d+ (度|小时)|阿芜（旅客）|阿芜（渡工）|没有记录|第二次查询|不确定|没有再查/g,'<span>$&</span>'):x;
     const html=text.map(v=>'<section>'+v.map(x=>`<p>${join(x)}</p>`).join('')+'</section>').join('');
     $('aside').innerHTML=$('article').innerHTML=html;
     const [a,b]=[...$('article').children].map(e=>e.offsetHeight);
     const clipped=area=>[...$(area).querySelectorAll('p')].some(e=>e.scrollWidth>e.clientWidth);
     if(clipped('article'))throw Error('stack overflow');
     function measure(split){
      $('aside').style.gridTemplateColumns=split;
      return clipped('aside')?Infinity:$('aside').offsetHeight;
     }
     const pair=measure('1fr 1fr'),alt=measure('2fr 3fr');
     return {width:innerWidth,height:innerHeight,V:innerHeight-$('header').offsetHeight,a,b,pair,alt};
    },{text,size,keep});
    check.deepEqual([r.width,r.height,r.V],[w,h,h-(size==16?48:60)]);
    const {V,a,b,pair,alt}=r,free=V-a;
    const y=Math.floor(free/2),fit=free>=b,center=free>=0&&Math.max(y,free-y)>=b;
    const side=pair<=V,delta=fit?Math.max(0,b-Math.max(y,free-y)):null;
    rows.push({name,w,h,size,keep,V,a,b,pair,alt,fit,center,side,delta});
   }
  }
  for(const keep of [false,true])for(const name of [...Object.keys(samples),'all']){
   const group=rows.filter(r=>r.keep==keep&&r.h!=224&&(name=='all'||r.name==name));
   const sum=f=>group.filter(f).length;
   console.log(keep,name,group.length,sum(r=>r.fit),sum(r=>r.center),sum(r=>r.side),sum(r=>r.alt<=r.V),
     sum(r=>!isFinite(r.pair)),sum(r=>!isFinite(r.alt)),sum(r=>!r.fit&&!r.side&&r.alt>r.V));
  }
  const stamp=r=>[r.name,r.w,r.h,r.size,+r.keep,r.V,r.a,r.b,r.pair,r.alt,r.delta].join('/');
  console.log('center loses',rows.filter(r=>r.h!=224&&r.delta>0&&r.keep).map(stamp).join(' '));
  console.log('split differs',rows.filter(r=>r.side!=(r.alt<=r.V)).map(stamp).join(' '));
  console.log('examples',rows.filter(r=>r.w==840&&r.name=='chart'||r.w==320&&r.h==568&&r.size==32).map(stamp).join(' '));
  check.equal(net,0);console.log('requests',net);
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
```
