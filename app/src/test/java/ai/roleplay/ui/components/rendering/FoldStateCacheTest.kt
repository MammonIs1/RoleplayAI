package ai.roleplay.ui.components.rendering

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldStateCacheTest {
    @Test fun codeAnchorsDistinguishSameContentAndSurviveGroupingChanges() {
        val fence = "```kt\nval x = 1\n```"
        val source = "前言\n$fence\n$fence"
        val segments = FoldParser.parse(source, "m1:v1")
        val run = MarkdownRun(segments)
        val first = run.codeKeyAt(run.text.indexOf(fence))
        val second = run.codeKeyAt(run.text.lastIndexOf(fence))
        assertNotNull(first)
        assertNotNull(second)
        assertNotEquals(first, second)
        assertEquals(second, MarkdownRun(listOf(segments.last())).codeKeyAt(0))
        for (other in listOf("m2:v1", "m1:v2")) {
            val otherRun = MarkdownRun(FoldParser.parse(source, other))
            assertNotEquals(first, otherRun.codeKeyAt(otherRun.text.indexOf(fence)))
        }
    }

    @Test fun oldestWriteIsEvictedWithoutBatchReset() {
        val cache = FoldStateCache(2)
        cache.put("z", true)
        cache.put("a", true)
        cache.put("z", true)
        cache.put("third", true)
        assertTrue(cache["z"])
        assertFalse(cache["a"])
        assertTrue(cache["third"])
    }

    @Test fun resetReleasesSlotAndNeverEvictsAnUnrelatedBlock() {
        val cache = FoldStateCache(2)
        cache.put("first", true)
        cache.put("second", true)
        cache.put("other", false)
        cache.put("second", false)
        cache.put("third", true)
        assertTrue(cache["first"])
        assertFalse(cache["second"])
        assertTrue(cache["third"])
    }
}
