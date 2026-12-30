package ai.roleplay.ui.components.rendering

import ai.roleplay.domain.rendering.JsxBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.CoroutineContext

/** 控制任务的出队顺序，不用 sleep 猜后台调度或假定设备帧率。 */
class FoldLoadTest {
    private class Queue : CoroutineDispatcher() {
        private val work = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { work.addLast(block) }
        fun runNext() = work.removeFirst().run()
    }

    private fun FoldLoad.ready() = page as FoldPage.Ready

    @Test fun defaultWorkerIsNotTheCallingThreadAndSeesFrozenInput() = runBlocking {
        val ui = Thread.currentThread()
        val message = "```kt\na\nb\n```"
        val load = FoldLoad(message, "m:v1", 1)
        load.load { content, seed, lines, check ->
            assertNotSame(ui, Thread.currentThread())
            assertSame(message, content)
            assertEquals("m:v1", seed)
            assertEquals(1, lines)
            FoldParser.parse(content, seed, lines, check)
        }
        assertSame(ui, Thread.currentThread())
        assertTrue(load.ready().segments.single().autoCollapse)
    }

    @Test fun lateAAndBDoNotReplaceTheSecondAOrItsBlocks() = runBlocking {
        val old = FoldLoad("<input id='q'/>", "m:a", 40)
        val middle = FoldLoad("[ref:b]", "m:b", 40)
        val latest = FoldLoad("<input id='q'/>", "m:a", 40)
        val queue = Queue()
        val a = launch(start = CoroutineStart.UNDISPATCHED) { old.load(queue) }
        val b = launch(start = CoroutineStart.UNDISPATCHED) { middle.load(queue) }
        latest.load(Dispatchers.Unconfined)
        val current = latest.ready()
        assertFalse(current.mayHaveRefs)
        queue.runNext(); queue.runNext()
        a.join(); b.join()
        assertTrue(middle.ready().mayHaveRefs)
        assertNotSame(old.ready().segments.single().jsx, current.segments.single().jsx)
        assertSame(current, latest.page)
    }

    @Test fun equalHashOrEqualTextDoesNotMeanSameContentOrVersion() = runBlocking {
        assertEquals("Aa".hashCode(), "BB".hashCode())
        val first = FoldLoad("Aa", "m:a", 40)
        first.load()
        val changed = FoldLoad("BB", "m:a", 40)
        val other = FoldLoad("Aa", "m:b", 40)
        assertEquals("BB", (changed.page as FoldPage.Loading).text)
        assertEquals("Aa", (other.page as FoldPage.Loading).text)
        changed.load(); other.load()
        assertEquals("BB", changed.ready().segments.single().rawText)
        assertTrue(other.ready().segments.single().blockSeed.startsWith("m:b:"))
        assertNotSame(first.page, other.page)
    }

    @Test fun cancelledBeforeDispatchNeverParsesOrPublishes() = runBlocking {
        val queue = Queue()
        val request = FoldLoad("one", "m:v", 40)
        val pending = request.page
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            request.load(queue) { _, _, _, _ -> throw AssertionError("cancelled job started parsing") }
        }
        job.cancel()
        queue.runNext()
        job.join()
        assertTrue(job.isCancelled)
        assertSame(pending, request.page)
    }

    @Test fun cancelledEvenIfWorkReturnsBeforeChecking() = runBlocking {
        val queue = Queue()
        val request = FoldLoad("one", "m:v", 40)
        val pending = request.page
        lateinit var job: kotlinx.coroutines.Job
        job = launch(start = CoroutineStart.UNDISPATCHED) {
            request.load(queue) { _, _, _, _ -> job.cancel(); emptyList() }
        }
        queue.runNext()
        job.join()
        assertTrue(job.isCancelled)
        assertSame(pending, request.page)
    }

    @Test fun cancellationIsNotTurnedIntoAnErrorPage() {
        val request = FoldLoad("current", "m:v", 40)
        val expected = CancellationException("stop")
        val actual = assertThrows(CancellationException::class.java) {
            runBlocking { request.load { _, _, _, _ -> throw expected } }
        }
        assertEquals(expected.message, actual.message)
        assertTrue(request.page is FoldPage.Loading)
    }

    @Test fun segmentationFailureKeepsOnlyTheUnmodifiedSource() = runBlocking {
        val text = "<card>\r\n![t](https://example.org/a)\n[ref:b]\n<form><button submit/></form>"
        val request = FoldLoad(text, "m:v", 40)
        assertEquals(text, (request.page as FoldPage.Loading).text)
        request.load { _, _, _, _ -> error("diagnostic must not be shown") }
        assertEquals(text, (request.page as FoldPage.Failed).pages.wholeForCopy)
    }

    @Test fun staticLiteralPaginationDoesNotLoseOriginalOrGenerateAControlPlan() = runBlocking {
        val text = "<card>" + "x".repeat(65_536) + "\r\n<input id='q'/>"
        val request = FoldLoad(text, "m:v", 40)
        request.load()
        val page = request.ready()
        val literal = page.segments.single().jsx as JsxBlock.Literal
        val pages = page.literals.getValue(literal)
        assertEquals(text, (0 until pages.count).joinToString("") { pages[it] })
        assertTrue(componentPlans(page.segments, MessageScope()).value.isEmpty())
    }

    @Test fun pendingPreviewPreservesBothEndsWithoutSplittingPairs() {
        val prefix = "甲".repeat(1023)
        val suffix = "乙".repeat(1023)
        for (pair in listOf("😀", "\r\n")) {
            val text = prefix + pair + "中".repeat(10_000) + pair + suffix
            assertEquals("$prefix\n… 正在排版 …\n$suffix", pendingText(text))
        }
        val short = "文".repeat(2048)
        assertSame(short, pendingText(short))
    }

    @Test fun eachStreamPrefixShowsItselfWhileWaitingAndOnlyFinalIsComplete() = runBlocking {
        val text = "<card>正在输入<input id='q'/></card>"
        for (n in 1..text.length) {
            val prefix = text.take(n)
            val request = FoldLoad(prefix, "m:v", 40)
            assertEquals(prefix, (request.page as FoldPage.Loading).text)
            request.load(Dispatchers.Unconfined)
            val block = request.ready().segments.single().jsx as? JsxBlock.Parsed
            assertEquals(n == text.length, block?.complete == true)
        }
    }

    @Test fun thresholdChangeTakesEffectOnNextRequestNotHalfwayThroughOne() {
        val message = "```kt\na\nb\n```\n```kt\nc\nd\n```"
        val original = FoldParser.codeMaxLines
        try {
            FoldParser.codeMaxLines = 1
            val first = FoldParser.parse(message, "m:v") { FoldParser.codeMaxLines = 2 }
            val next = FoldParser.parse(message, "m:v")
            assertEquals(listOf(true, true), first.map { it.autoCollapse })
            assertEquals(listOf(false, false), next.map { it.autoCollapse })
            assertEquals(first.map { it.blockSeed }, next.map { it.blockSeed })
        } finally {
            FoldParser.codeMaxLines = original
        }
    }

    @Test fun mixedNewlinesKeepOriginalJsxOffsetsAndNormalizeOnlyCrLfOutsideIt() {
        val jsx = "<card>\r\n<text>内容</text>\r\n</card>"
        val parts = FoldParser.parse("a\rb\r\nc\r\n$jsx\r\n末\r", "m:v")
        assertEquals(listOf("a\rb\nc", jsx, "末\r"), parts.map { it.rawText })
        assertTrue(parts[1].blockSeed.startsWith("m:v:J2:"))
    }

    @Test fun veryWideSeparatorDoesNotRecurseAndInternalEmptyColumnIsRejected() {
        val separator = "|:--: ".repeat(5000) + "|"
        val valid = FoldParser.parse("a|b\n$separator\n1|2", "m:v")
        assertEquals(FoldParser.Kind.TABLE, valid.single().kind)
        for (bad in listOf("|--||--|", "|--|  |--|", "||", "|:|", "|--|:--:x|")) {
            assertTrue(FoldParser.parse("a|b\n$bad\n1|2", "m:v").none { it.kind == FoldParser.Kind.TABLE })
        }
    }

    @Test fun cancellationReachesLongInnerLoopsAndSourceIndexing() {
        val inputs = listOf("```kt\n" + "line\n".repeat(2048), "# 章\n" + "body\n".repeat(2048),
            "- item\n".repeat(2048), "a|b\n---|---\n" + "1|2\n".repeat(2048))
        for (source in inputs) {
            var left = source.count { it == '\n' } * 2 + 128
            assertThrows(CancellationException::class.java) {
                FoldParser.parse(source, "m:v") { if (--left == 0) throw CancellationException() }
            }
        }
        assertThrows(CancellationException::class.java) {
            SourcePages("x".repeat(2048)) { throw CancellationException() }
        }
    }
}
