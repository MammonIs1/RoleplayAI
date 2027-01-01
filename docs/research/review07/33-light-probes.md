# 复现：一整页淡出，还是只收回查阅面？

[结论、方案和限制](32-light.md)。冻结 `813ad30`，业务同 `6228b71`。不读设备、偏好、真实会话或媒体。JVM 首跑 2027-01-01 08:38:34 +0800 五项，08:40:16 扩至七项，08:41:39 扩至八项，均零错败跳；**不是 20 个不同测试**。08:43:27 按 XML 核对，最终八个名称匹配；前两轮输出行均在最终结果内。运行时刻为本次命令结束 `date`。

## 从冻结归档重跑

需要本机就绪的 Gradle 依赖、Android SDK、Python 3。两段代码按标题存放在 `$d`，不要把生成器对着工作区运行。先核基线，再加局部测试。行号与源码片段固定于上述版本。

```sh
set -eo pipefail
d=$(mktemp -d) && mkdir "$d/src"
git archive 813ad30 | tar -x -C "$d/src"
# 在 $d 保存下文 make.py 和 probe.kt
cd "$d/src"
printf 'sdk.dir=/root/android-sdk\n' > local.properties
./gradlew --offline --no-build-cache :app:testDebugUnitTest :app:assembleDebug
python3 ../make.py
./gradlew --offline --no-build-cache :app:testDebugUnitTest --tests 'ai.roleplay.ui.theme.R07LightTest'
# 读 app/build/test-results/testDebugUnitTest/TEST-ai.roleplay.ui.theme.R07LightTest.xml，尤其 system-out
```

**断言与观察不同。** 08:35:43 基线 89 套 963 项通过、调试构建通过。附加测试只在上述归档运行。`make.py` 提取 `Theme` 的基础调色和 `base.copy`、`NativeComponents` 的四种具名颜色分支、`ChatScreen` 初值与回底计数及条件。由试件传入明暗和强调色，替换系统读数、列表滚动及环境；不调用实际 Composable 和系统图标绘制。直接用项目 `ThemeController.ACCENTS`、`RColors`、`onAccentFor`、`RMaterial.glassFill`、`RMotion`；Compose 实际 `Color.compositeOver/luminance`、`ColorScheme.surfaceColorAtElevation`、`Constraints.constrain`、`FloatTweenSpec`、`LazyListState.Saver`。断言量表面染色是否固定、色板宽度临界、恢复值和滚动请求等；其余为可重算的采样输出，不会因某个值低于可读门槛而自动报红。

| 方法 | 变量、简化与不可外推部分 |
|---|---|
| `paint` | 启用、无按压、静止。无额外祖先色调高度。透明前景先合到底再算亮度，八色范围与未取整的不达数量；传 3 才用 3，其余按 4.5 作保守参考。`focusOut` 用内底上的线与外面比。`fallbackText` 是附加假设配对，不当作实际组件。无字形抗锯齿、动态范围或显示光照模拟。 |
| `namedBadge` | `app/sys` 为“应用是否深 / 系统是否深”；四列依次成功、警告、危险、信息。导航栏示例仅取 Activity 1.9.2 的 API 26～28 默认 scrim，理想黑白图标，不跑 Window。 |
| `swatchWidth` | 无额外横向占用，像素与 dp 一一对应；按库非权重行的余宽和间距推算，`size` 受传入约束限制。没有命中测试。 |
| `reentry` | 真实 Saver 输入列表项 4、偏移 217 像素；记录重入条件请求谁。30 条、无流式与发言占位。没有窗口挂载、布局、真实协程或 `scrollToItem` 执行；同日另有一项日期时末项索引是 30。 |
| `transition` | 不重叠笔画、相同不透明画布的两页，加上方页面整体 alpha。令 `E` 为进页 200ms 曲线，`X` 为出页 120ms 剩余不透明度。进页旧/新文字有效权重 `X(1−E), E`，返回为 `X, E(1−X)`。各自以权重乘实色字，再复合到底。每 1ms 算一次，共 201 个时点；`gap` 为两者都不足的首、末和个数。未模拟位移引起的字形交叠、额外图层、刷新率、实际转场中断或减少动态设置。`morph` 是另设的浅深前景和画布同时按 sRGB 叠色过渡，不是现版主题动画，也不是 Compose `Color.lerp`。 |
| `hand` | 单独把 21 个均匀手势进度映成 0～200ms；假设总时长仅取此路由，非设备手势采样。把 `E(1−X)`、进度本身、保留终点的进度分别映到 0..n 并取整。`positions` 不同位置数，`closed` 仍处预览却显示终点的样本数，`from` 首次到终点的样本序号（除以 20 才是进度），`reverse` 从最大样本倒退仍保持末位的步数。位置单位是可分辨格的假设，不是 dp、帧数或手指距离。 |
| `material` | 256 级均匀灰底，先铺白玻璃令牌、同模式表面同透明度或实色，再上正文或次级字。`minOpacity` 穷举 8 位表面 alpha，看何时所有这些样本都达 4.5。不是照片覆盖证明或推荐透明度。 |
| `tintAndEdge` | 单线强调色对灰底；一对深浅线各自对同灰取较高比值；不同灰底故意让亮线压白、暗线压黑。另看跟随强调色的表面和引用字单换前景。均为对照，非现版已有的动态效果。 |

## 当次核对的上游实现

按本机依赖版本，从 Google Maven 公开源码包核对，非实际设备行为。类名指包内同名 Kotlin 文件。资料只在临时目录阅读，未把源码包、缓存或生成工程收入项目。

- [Activity 1.9.2](https://dl.google.com/dl/android/maven2/androidx/activity/activity/1.9.2/activity-1.9.2-sources.jar)：`EdgeToEdge:38–44,71–96,132–139,185–191,269–322`，`BackEventCompat:43–46`。 [Activity Compose 1.9.2](https://dl.google.com/dl/android/maven2/androidx/activity/activity-compose/1.9.2/activity-compose-1.9.2-sources.jar)：`PredictiveBackHandler:45–59,155–174`。
- [Navigation Compose 2.8.1](https://dl.google.com/dl/android/maven2/androidx/navigation/navigation-compose/2.8.1/navigation-compose-2.8.1-sources.jar)：`NavHost:511–538,559–573,607–707`，准备两项、进度、取消、前后层、保存状态的宿主。
- [Material3 Android 1.3.0](https://dl.google.com/dl/android/maven2/androidx/compose/material3/material3-android/1.3.0/material3-android-1.3.0-sources.jar)：`ColorScheme:293,549,695,896–919,998`，`Surface:104–115,465–474`，`NavigationBar:109–129,191–229,270,290`，`ElevationTokens:24`，`TextFieldDefaults:779–797`。
- Compose 1.7.3：[UI](https://dl.google.com/dl/android/maven2/androidx/compose/ui/ui-android/1.7.3/ui-android-1.7.3-sources.jar) `AndroidDialog.android:93,164–205,327,365–384`，[Animation](https://dl.google.com/dl/android/maven2/androidx/compose/animation/animation-android/1.7.3/animation-android-1.7.3-sources.jar) `AnimatedVisibility:747–787`，[Foundation](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation-android/1.7.3/foundation-android-1.7.3-sources.jar) `LazyListState:82,613–619`，[Foundation Layout](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation-layout-android/1.7.3/foundation-layout-android-1.7.3-sources.jar) `RowColumnMeasurePolicy:118–148` 和 `Size:110,807–808`。

## make.py

```python
from pathlib import Path
u=Path('app/src/main/java/ai/roleplay/ui')
def lines(name,lo,hi):
    return '\n'.join((u/name).read_text().splitlines()[lo-1:hi])
theme='theme/Theme.kt'
base=lines(theme,20,50)
copy=lines(theme,88,99)
colors=lines('components/rendering/NativeComponents.kt',1180,1183)
chat='chat/ChatScreen.kt'
follow=lines(chat,1518,1518).split('mutableStateOf(')[1].split(')')[0]
scroll=lines(chat,1567,1567)+'\n'+lines(chat,1569,1569)
assert 'DarkScheme = darkColorScheme(' in base and 'base.copy(' in copy and 'warning' in colors
out=Path('app/src/test/java/ai/roleplay/ui/theme/R07LightTest.kt')
out.parent.mkdir(exist_ok=True,parents=True)
out.write_text('''package ai.roleplay.ui.theme
import androidx.compose.animation.core.FloatTweenSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.material3.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import org.junit.Test
import kotlin.math.*
import java.util.Locale
''' + base + '''
private fun palette(darkTheme:Boolean,accent:Color):ColorScheme {
''' + copy + '''
    return scheme
}
private fun hue(isDark:Boolean,name:String):Color = when(name){
''' + colors + '''
    else -> error(name)
}
private fun route(followBottom:Boolean=''' + follow + '''):Int? {
    val messages=(1..30).toList(); val streamingVisible=false
    val runningAgents=false; val speaking:String?=null
    var request:Int?=null
    val listState=object {fun scrollToItem(i:Int){request=i}}
''' + scroll + '''
    return request
}
''' + Path('../probe.kt').read_text())
```

## probe.kt

```kotlin
private fun Color.hex() = toArgb().toUInt().toString(16).takeLast(6)
private fun ratio(fg:Color,bg:Color):Float {
    check(bg.alpha==1f)
    val a=fg.compositeOver(bg).luminance()+.05f
    val b=bg.luminance()+.05f
    return max(a,b)/min(a,b)
}
private fun Float.f()=String.format(Locale.ROOT,"%.3f",this)
private val modes=listOf(false,true)
private val swatches=ThemeController.ACCENTS.map{it.second}
private fun List<Float>.report(threshold:Float=4.5f)="${min().f()}..${max().f()} <${threshold}=${count{it<threshold}}/$size"
class R07LightTest {
    @Test fun hand(){
        val enter=FloatTweenSpec(RMotion.normal,0,RMotion.easing)
        val exit=FloatTweenSpec(RMotion.fast,0,RMotion.easing)
        val weight=(0..20).map{
            val t=it*10000000L
            enter.getValueFromNanos(t,0f,1f,0f)*exit.getValueFromNanos(t,0f,1f,0f)
        }
        println("pop coverage ${weight.map{it.f()}}")
        for(span in listOf(8,24,48)){
            val options=listOf(
                weight.map{(it*span).roundToInt()},
                (0..20).map{(it*span/20f).roundToInt()},
                (0..20).map{(it*(span-1)/20f).roundToInt()}
            )
            for((id,trace) in options.withIndex()){
                println("span=$span id=$id positions=${trace.distinct().size} closed=${trace.count{it==span}} from=${trace.indexOf(span)} reverse=${trace.reversed().takeWhile{it==trace.last()}.size-1}")
            }
        }
    }
    @Test fun reentry(){
        @Suppress("UNCHECKED_CAST")
        val saver=LazyListState.Saver as Saver<LazyListState,Any>
        val data=with(saver){SaverScope{true}.save(LazyListState(4,217))!!}
        val restored=saver.restore(data)!!
        check(restored.firstVisibleItemIndex==4 && restored.firstVisibleItemScrollOffset==217)
        check(route(false)==null && route()==29)
        println("restore=$data stay=${route(false)} reenter=${route()}")
    }
    @Test fun tintAndEdge(){
        val gray=(0..255).map{Color(it,it,it)}
        val inks=listOf(RColors.darkOnSurface,RColors.lightOnSurface)
        val edge=gray.map{bg->inks.maxOf{ratio(it,bg)}}
        println("double edge same gray ${edge.report(3f)} adjacent=${ratio(inks[0],inks[1]).f()}")
        println("counteredge different gray ${max(ratio(inks[0],gray.last()),ratio(inks[1],gray.first())).f()}")
        for(d in modes){
            val schemes=swatches.map{palette(d,it)}
            for(h in listOf(2,6)) for(update in modes){
                val dim=schemes.map { s->
                    val bg=(if(update)s.copy(surfaceTint=s.primary) else s).surfaceColorAtElevation(h.dp)
                    ratio(s.onSurfaceVariant,bg)
                }
                println("tint $d h=$h update=$update ${dim.report()}")
            }
            val fail=schemes.map { s->gray.count{ratio(s.primary,it)<3f} }
            println("accent vs gray $d $fail")
            val safe=schemes.map {s-> ratio(s.onSurface,s.primary.copy(alpha=.12f).compositeOver(s.primary.copy(alpha=.10f).compositeOver(s.background))) }
            println("hitCitationOnSurface $d ${safe.report()}")
        }
    }
    @Test fun paint() {
        for(d in modes){
            val schemes=swatches.map{palette(d,it)}
            val s=schemes[0]
            val dock=s.surfaceColorAtElevation(2.dp)
            val panel=s.surfaceColorAtElevation(6.dp)
            println("dark=$d surface=${s.surface.hex()} dock=${dock.hex()} panel=${panel.hex()} nav=${NavigationBarDefaults.Elevation}")
            check(schemes.all{it.surfaceTint==RColors.accent && it.surfaceColorAtElevation(2.dp)==dock})
            check(schemes.map{it.primary}.distinct().size==8)
            fun row(id:String, threshold:Float=4.5f,pair:(ColorScheme)->Pair<Color,Color>){
                val ratios=schemes.map { val (fg,bg)=pair(it);ratio(fg,bg) }
                println("$id ${ratios.report(threshold)}")
            }
            row("navText"){it.primary to it.surface}
            row("navIcon",3f){it.primary to it.primary.copy(alpha=.16f).compositeOver(it.surface)}
            row("navIndicator",3f){it.primary.copy(alpha=.16f) to it.surface}
            row("searchNotice"){it.primary to dock}
            row("dockInfo"){it.onSurfaceVariant to dock}
            row("panelLabel"){it.primary to panel}
            row("focusIn",3f){it.primary.copy(alpha=.5f) to it.background}
            row("focusOut",3f){it.primary.copy(alpha=.5f).compositeOver(it.background) to dock}
            row("aiHitBg",3f){it.primary.copy(alpha=.1f) to it.background}
            row("aiHitText"){it.onSurface to it.primary.copy(alpha=.1f).compositeOver(it.background)}
            row("aiHitCitation"){it.primary to it.primary.copy(alpha=.12f).compositeOver(it.primary.copy(alpha=.1f).compositeOver(it.background))}
            row("userText"){it.onSurface to it.primaryContainer.compositeOver(it.background)}
            row("fallbackText"){it.onSurface to it.primaryContainer.compositeOver(panel)}
            row("send"){it.onPrimary to it.primary}
        }
    }
    @Test fun namedBadge(){
        for(app in modes)for(sys in modes){
            val bg=palette(app,swatches[0]).background
            val ratios=listOf("success","warning","danger","info").map {
                val c=hue(sys,it); ratio(c,c.copy(alpha=.12f).compositeOver(bg))
            }
            println("badge $app/$sys ${ratios.map{it.f()}}")
            val scrim=if(sys)Color(0x801B1B1B) else Color(0xE6FFFFFF)
            val nav=scrim.compositeOver(bg)
            val ideal=if(app) Color.White else Color.Black
            println("26-nav $app/$sys ${nav.hex()} ${ratio(ideal,nav).f()}")
        }
    }
    @Test fun swatchWidth(){
        for(width in listOf(320,344,360,375,376,411)) {
            var remaining=width-4*16
            val widths=swatches.map {
                val parent=Constraints(maxWidth=remaining)
                val child=parent.constrain(Constraints.fixed(32,32)).maxWidth
                remaining-=child+min(8,(remaining-child).coerceAtLeast(0))
                child
            }
            println("palette $width $widths")
            check((widths.min()==32)==(width>=376))
        }
    }
    @Test fun transition(){
        fun x(time:Int,millis:Int)=FloatTweenSpec(millis,0,RMotion.easing).getValueFromNanos(time*1000000L,0f,1f,0f)
        val light=palette(false,swatches[0]); val dark=palette(true,swatches[0])
        val ticks=0..200
        for(s in listOf(light,dark))for(pop in modes){
            val rows=ticks.map { t->
                val entry=x(t,RMotion.normal);val exit=1f-x(t,RMotion.fast)
                fun legibility(alpha:Float)=ratio(s.onSurface.copy(alpha=alpha),s.background)
                val old=legibility(if(pop)exit else exit*(1-entry))
                val new=legibility(if(pop)entry*(1-exit) else entry)
                Triple(t,old,new)
            }
            val gap=rows.filter{max(it.second,it.third)<4.5f}.map{it.first}
            println("${s.background.hex()} pop=$pop gap=${gap.firstOrNull()}..${gap.lastOrNull()}/${gap.size} earliestNew=${rows.first{it.third>=4.5f}.first} lastOld=${rows.last{it.second>=4.5f}.first}")
        }
        fun lerpOver(c0:Color,c1:Color,x:Float)=c1.copy(alpha=x).compositeOver(c0)
        val all=ticks.map{t->
            val x=x(t,RMotion.normal)
            ratio(lerpOver(light.onSurface,dark.onSurface,x),lerpOver(light.background,dark.background,x))
        }
        println("morph ${all.report()} minAt=${all.indexOf(all.min())}")
    }
    @Test fun material(){
        for(d in modes){
            val s=palette(d,swatches[0]); val samples=(0..255).map{Color(it,it,it)}
            for(fill in listOf(RMaterial.glassFill, s.surface.copy(alpha=.72f),s.surface)){
                println("glass $d ${fill.hex()} a=${fill.alpha.f()} ink="+samples.map{ratio(s.onSurface,fill.compositeOver(it))}.report()+" dim="+samples.map{ratio(s.onSurfaceVariant,fill.compositeOver(it))}.report())
            }
            for(ink in listOf(s.onSurface,s.onSurfaceVariant)){
                val minA=(0..255).firstOrNull{a->samples.all{ratio(ink,s.surface.copy(alpha=a/255f).compositeOver(it))>=4.5f}}
                println("minOpacity $d ${ink.alpha.f()} $minA/255")
            }
        }
    }
}
```
