package ai.roleplay.ui.components.rendering

import ai.roleplay.data.db.entity.CitationEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownSourcesTest {
    private fun refs(text: String) = bodyReferences(FoldParser.parse(text, "version"))

    @Test fun explicitRefsInReadingOrderWithDuplicatesAndPairs() {
        val body = "**见[ref:first]** [ref:second][ref:third]。\n\n- 依据 [ref:first]\n\n> [ref:four]\n\n|X|Y|\n|-|-|\n|x|[ref:five]|"
        assertEquals(listOf("first", "second", "third", "four", "five"), refs(body).ids)
        assertEquals(listOf("a", "b"), refs("[ref:a]\n[ref:b]").ids)
    }

    @Test fun codeAndEscapesDoNotBecomeSources() {
        val body = """
            \[ref:escaped] `[ref:inline]` ``x `[ref:inner]` x``

                [ref:indented]

            ```kt extra info
            [ref:fenced]
            ```
            ~~~
            [ref:tilde]
            ~~~
            > ```
            > [ref:quoted-code]
            > ```

            见 [ref:real]。
            ```
            [ref:unfinished]
        """.trimIndent()
        assertEquals(listOf("real"), refs(body).ids)
    }

    @Test fun markdownLinksImagesDefinitionsAndUrlsAreNotCitations() {
        val body = """
            [ref:link](https://site.test/) ![ref:image](https://site.test/)
            [a [ref:child]](b) 与 [named][ref:label]。
            <https://site.test/[ref:angle]> https://site.test/[ref:auto]
            [link](https://site.test/[ref:destination] "[ref:title]")
            [ref:dEf]。

            [ref:Def]: https://site.test

            [ref:real]
        """.trimIndent()
        assertEquals(listOf("real"), refs(body).ids)
    }

    @Test fun foldAndCitationGrammarsAgreeOnMultiwordInfoAndMatchingClose() {
        val body = "````kt extra\n~~~\n````kt\n```\n[ref:code]\n````` \n[ref:visible]"
        val segments = FoldParser.parse(body, "version")
        assertEquals(listOf(FoldParser.Kind.FENCE, FoldParser.Kind.TEXT), segments.map { it.kind })
        assertEquals(6, segments.first().lineCount)
        assertEquals(listOf("visible"), bodyReferences(segments).ids)
        val unfinished = FoldParser.parse("~~~kt\n```\n~~~lang", "version").single()
        assertTrue(unfinished.title.contains("未闭合"))
        assertEquals(FoldParser.Kind.FENCE, FoldParser.parse("```file sample\n{}\n```", "version").single().kind)
    }

    @Test fun jsxAndNonProseBlocksNeverGenerateBodyCards() {
        val body = """
            <text>[ref:jsx]</text>
            <cite ref="a"/>
            ```file
            [ref:file]
            ```
            ```chart
            [ref:chart]
            ```
            [ref:body]
        """.trimIndent()
        assertEquals(listOf("body"), refs(body).ids)
        assertTrue(refs("<cite ref=\"a\"/>").ids.isEmpty())
    }

    @Test fun invalidTokensAndIncompleteTokensStayLiteral() {
        assertTrue(refs("[ref:] [ref:a b] [ref:url://x] [ref:!!] [ref:${"a".repeat(129)}] [ref:unfinished").ids.isEmpty())
        assertEquals(listOf("x.y_1-2"), refs("见 [ref:x.y_1-2]。").ids)
    }

    @Test fun extractionIsNotPresentationAndDoesNotConfuseHref() {
        val text = """<link href="bad" data-ref="other" ref = ' a '/>""" + "\n`[ref:sample]`"
        assertEquals(setOf("a", "sample"), CitationRefs.extract(listOf(text)))
        assertTrue(refs(text).ids.isEmpty())
    }

    @Test fun tooManyCardsOrTooMuchTextIsExplicitAndBounded() {
        val many = refs((0..30).joinToString("，") { "[ref:c$it]" })
        assertEquals((0..23).map { "c$it" }, many.ids)
        assertNotNull(many.notice)
        val huge = refs("[ref:a]" + "x".repeat(65536))
        assertTrue(huge.ids.isEmpty())
        assertNotNull(huge.notice)
    }

    @Test fun stateProjectionIsHonestAndDoesNotLeakDatabaseErrors() {
        val items = sourceCards(refs("[ref:waiting]，[ref:fake]，[ref:failed]")) {
            when (it) {
                "waiting" -> CitationOutcome.Loading
                "fake" -> CitationOutcome.Missing
                else -> CitationOutcome.Failed("database secrets")
            }
        }
        assertEquals(listOf("来源加载中…", "本会话未登记此来源", "来源查询失败"), items.map { it.title })
        assertEquals(listOf(false, true, true), items.map { it.error })
        assertTrue(items.all { it.url == null })
    }

    @Test fun onlyRegisteredHttpPagesWithoutUserInfoCanBeOpened() {
        fun card(uri: String?) = sourceCards(refs("见 [ref:doc]。")) {
            CitationOutcome.Found(CitationEntity(id = it, kind = "url", name = "来源", uri = uri))
        }.single()
        assertEquals("https://e.test/path?q=x", card("https://e.test/path?q=x").url)
        assertEquals("http://e.test:8080", card("http://e.test:8080").url)
        assertEquals("https://e.test/%F0%9F%98%80", card("https://e.test/😀").url)
        for (bad in listOf(null, "", "http:", "//e.test", "https://a@b/", "https://a:65536/",
            "https://a/\uD800", "https://a\\@b/", "https://a/\nb", "intent://x", "file:///secret", "content://x", "javascript:foo")) {
            assertNull(bad, card(bad).url)
            assertTrue(card(bad).title.contains("来源"))
        }
    }
}
