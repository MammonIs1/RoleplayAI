package ai.roleplay.domain.agent

import ai.roleplay.domain.agent.BindingProjection.InvalidPayload
import ai.roleplay.domain.agent.BindingProjection.LimitExceeded
import ai.roleplay.domain.agent.BindingProjection.Ready
import ai.roleplay.domain.agent.BindingUse.BUSINESS_RATING
import ai.roleplay.domain.agent.BindingUse.TEXT
import ai.roleplay.domain.agent.BindingUse.URL_TEXT
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BindingProjectionTest {
    private val web = """{"kind":"url","name":"网页","uri":"https://example.org/a","snippet":"内容"}"""
    private val image = """{"kind":"image","name":"图","uri":"https://img.example/a"}"""
    private val ref = "turn2websearch0"

    private fun project(raw: String, tool: String = "web_search") =
        BindingStep(2, tool, "step").projectResources(raw)

    private fun Ready.readText(path: String) = (read(path, TEXT) as BindingRead.Text).value
    private fun Ready.readUrl(path: String) = (read(path, URL_TEXT) as BindingRead.UrlText).value

    @Test fun requireExactToolNameEvenForIdenticalShortNamesOrPlausiblePayloads() {
        for (tool in listOf("web-search", "websearch", "WEB_SEARCH", "web_fetch", "image.search", "product", "news")) {
            assertEquals(BindingProjection.UnsupportedTool, project("[$web]", tool))
        }
        assertEquals(InvalidPayload, project("[$web]", "image_search"))
        assertEquals(InvalidPayload, project("[$image]"))
        assertEquals(InvalidPayload, project(web))
        assertEquals(InvalidPayload, project("[]"))
    }

    @Test fun webHasExplicitPositionsAndNoContainerOrKindAccess() {
        val rows = project("[ $web , ${web.replace("网页", "另一页")} ]") as Ready
        assertEquals(ref, rows.root)
        assertEquals("另一页", rows.readText("$ref[1].name"))
        assertEquals("内容", rows.readText("$ref[0].snippet"))
        assertEquals("https://example.org/a", rows.readUrl("$ref[0].uri"))
        assertEquals(BindingRead.WrongUse, rows.read("$ref[0].uri", TEXT))
        assertEquals(BindingRead.WrongUse, rows.read("$ref[0].snippet", URL_TEXT))
        assertEquals(BindingRead.WrongUse, rows.read("$ref[0].name", BUSINESS_RATING))
        assertEquals(BindingRead.Undeclared, rows.read("turn3websearch0[0].name", TEXT))
        for (key in listOf("kind", "Name", "title", "pageUrl", "uri.host", "name.length")) {
            assertEquals(BindingRead.Undeclared, rows.read("$ref[0].$key", TEXT))
        }
        assertEquals(BindingRead.OutOfBounds, rows.read("$ref[2].name", TEXT))
        assertEquals(BindingRead.OutOfBounds, rows.read("$ref[999999999].name", TEXT))
        for (bad in listOf(ref, "$ref[0]", "$ref.name", "$ref.items[0].name", "$ref[0][1].name")) {
            assertEquals(BindingRead.InvalidPath, rows.read(bad, TEXT))
        }
    }

    @Test fun pathRejectsDynamicAndAmbiguousSpellingsWithoutNormalizing() {
        val rows = project("[$web]") as Ready
        for (bad in listOf("00", "01", "-1", "+0", "", "0.0", "0e0", "i", "\"0\"", "'0'", " 0", "０", "١",
            "0+1", "2-2", "0] [0", "2147483648", "0".repeat(50_000))) {
            assertEquals(BindingRead.InvalidPath, rows.read("$ref[$bad].name", TEXT))
        }
        for (path in listOf(" $ref[0].name", "$ref[0].name\n", "$ref[0].na+me", "$ref[0].name()", "$ref[0]['name']",
            "$ref[0]..name", "{$ref[0].name}", "$ref[0].name + 'x'", "$ref[0].name.a.b", "$ref[0].name\u0000")) {
            assertEquals(BindingRead.InvalidPath, rows.read(path, TEXT))
        }
    }

    @Test fun optionalDataIsMissingNotEmptyOrFabricated() {
        val titleOnly = JSONObject(web).put("uri", "").put("snippet", " ")
        val rows = project("[$titleOnly,$web]") as Ready
        assertEquals(BindingRead.Missing, rows.read("$ref[0].uri", URL_TEXT))
        assertEquals(BindingRead.Missing, rows.read("$ref[0].snippet", TEXT))
        assertEquals("内容", rows.readText("$ref[1].snippet"))
        assertEquals(InvalidPayload, project("[${web.replace(",\"snippet\":\"内容\"", "")}]"))
    }

    @Test fun onlyActualImageFieldsAndNeverHiddenDescription() {
        val full = JSONObject(image).put("pageUrl", "http://example.org/").put("desc", "不可显示")
        val rows = project("[$image,$full]", "image_search") as Ready
        assertEquals("turn2imagesearch0", rows.root)
        assertEquals(BindingRead.Missing, rows.read("${rows.root}[0].pageUrl", URL_TEXT))
        assertEquals("http://example.org/", rows.readUrl("${rows.root}[1].pageUrl"))
        assertEquals("https://img.example/a", rows.readUrl("${rows.root}[1].uri"))
        for (key in listOf("desc", "description", "snippet", "kind", "url")) {
            assertEquals(BindingRead.Undeclared, rows.read("${rows.root}[1].$key", TEXT))
        }
        for (bad in listOf(full.put("desc", 4).toString(), JSONObject(image).put("uri", "").toString(),
            JSONObject(image).put("pageUrl", JSONObject.NULL).toString(), JSONObject(image).put("snippet", "错").toString())) {
            assertEquals(InvalidPayload, project("[$bad]", "image_search"))
        }
    }

    @Test fun badItemRejectsTheWholeArrayWithoutIndexShifts() {
        for (bad in listOf("null", "42", "[]", "{}", "true", image, web.replace("网页", "\t"),
            web.replace("网页", "   "), web.replace("url", "URL"), web.replace("name", "title"),
            JSONObject(web).put("pageUrl", "https://extra.example").toString(),
            JSONObject(web).put("secret", true).toString())) {
            assertEquals(InvalidPayload, project("[$web,$bad,$web]"))
        }
        for (key in listOf("kind", "name", "uri", "snippet")) {
            for (value in listOf(JSONObject.NULL, 0, true, JSONObject(), listOf("伪造"))) {
                assertEquals(InvalidPayload, project("[${JSONObject(web).put(key, value)}]"))
            }
            assertEquals(InvalidPayload, project("[${JSONObject(web).apply { remove(key) }}]"))
        }
    }

    @Test fun strictJsonAndUnicodeAreIndependentOfPlatformParserQuirks() {
        for (bad in listOf("[$web,]", "[$web]{}", "/*a*/[$web]", "[$web] //", "[$web", "[,$web]",
            "[${web.replace('"', '\'')}]", "[${web.replace("\"name\"", "name")}]", "[${web.dropLast(1)},}]",
            "[${web.dropLast(1)},\"name\":\"x\"}]", "[${web.dropLast(1)},\"n\\u0061me\":\"x\"}]")) {
            assertEquals(InvalidPayload, project(bad))
        }
        for (bad in listOf("\\q", "\\uZZZZ", "\\u００４１", "\\u0000", "\\uD800", "\\uDC80", "\uD800", "a\nb")) {
            assertEquals(InvalidPayload, project("[${web.replace("网页", bad)}]"))
        }
        val escaped = web.replace("网页", """\uD83D\uDE00\n\t\"\\\/[]{}""")
        assertEquals("😀\n\t\"\\/[]{}", (project(" \n[$escaped]\r\t") as Ready).readText("$ref[0].name"))
    }

    @Test fun malformedUrisOrWrongSchemesNeverBecomeApprovedUrlText() {
        for (bad in listOf("file:///x", "data:text/plain,a", "javascript:x", "https:abc", "//relative", "https://",
            "https://a:0/", "https://a:65536/", "https://a:/", "https://x@y/", "https://a b/", "https://a/%g2")) {
            assertEquals(bad, InvalidPayload, project("[${JSONObject(web).put("uri", bad)}]"))
        }
        val good = "HTTPS://example.test:65535/a?x=木#书"
        assertEquals(good, (project("[${JSONObject(web).put("uri", good)}]") as Ready).readUrl("$ref[0].uri"))
    }

    @Test fun rowsFieldUnitsAndPayloadBytesAreBoundedBeforeReturningAnyData() {
        val twenty = List(20) { web }.joinToString(",")
        assertEquals("网页", (project("[$twenty]") as Ready).readText("$ref[19].name"))
        assertEquals(LimitExceeded, project("[$twenty,$web]"))
        for ((original, limit) in listOf("网页" to 1024, "内容" to 4096)) {
            val exact = web.replace(original, "😀".repeat(limit / 2))
            assertTrue(project("[$exact]") is Ready)
            assertEquals(LimitExceeded, project("[${exact.replaceFirst("😀", "😀a")} ]"))
        }
        val payload = "[$web]" + " ".repeat(65_536 - "[$web]".toByteArray().size)
        assertTrue(project(payload) is Ready)
        assertEquals(LimitExceeded, project(payload + " "))
        assertEquals(InvalidPayload, project("[".repeat(50_000)))
    }

    @Test fun productRequiresAllFourFieldsAndAnActualNestedUri() {
        val root = "turn2product0"
        val product = """{"title":"茶","displayed_price":"￥29","merchant":"店","product_page":{"uri":"https://example.org"}}"""
        fun check(raw: String) = EntityContract.PRODUCT.check(root, raw)
        val card = check(product) as Ready
        assertEquals("￥29", card.readText("$root.displayed_price"))
        assertEquals("https://example.org", card.readUrl("$root.product_page.uri"))
        assertEquals(BindingRead.Undeclared, card.read("$root.product_page", TEXT))
        assertEquals(BindingRead.InvalidPath, card.read("$root[0].title", TEXT))
        for (key in listOf("title", "displayed_price", "merchant", "product_page")) {
            assertEquals(InvalidPayload, check(JSONObject(product).apply { remove(key) }.toString()))
            assertEquals(InvalidPayload, check(JSONObject(product).put(key, 1).toString()))
        }
        for (page in listOf("https://example.org", JSONObject(), JSONObject().put("uri", ""),
            JSONObject().put("uri", "https://example.org").put("x", true))) {
            assertEquals(InvalidPayload, check(JSONObject(product).put("product_page", page).toString()))
        }
        assertEquals(InvalidPayload, check(JSONObject(product).apply { remove("product_page") }
            .put("product_page.uri", "https://example.org").toString()))
        assertEquals(BindingProjection.UnsupportedTool, project(product, "product"))
    }

    @Test fun newsAndMerchantCannotBorrowEachOthersFieldsOrReference() {
        val news = """{"title":"新闻","url":{"uri":"https://news.example"}}"""
        val root = "turn1news0"
        val card = EntityContract.NEWS.check(root, news) as Ready
        assertEquals("新闻", card.readText("$root.title"))
        assertEquals("https://news.example", card.readUrl("$root.url.uri"))
        assertEquals(InvalidPayload, EntityContract.NEWS.check("turn0business0", news))
        for (bad in listOf(news.replace("url", "product_page"), news.replace("新闻", " "), news.replace("https", "file"),
            """{"url":{"uri":"https://news.example"}}""", """{"title":"新闻"}""", web)) {
            assertEquals(InvalidPayload, EntityContract.NEWS.check(root, bad))
        }
        for (bad in listOf(news, """{"name":"店"}""", """{"address":"街"}""", """{"name":3,"address":"街"}""")) {
            assertEquals(InvalidPayload, EntityContract.BUSINESS.check(business, bad))
        }
    }

    private val business = "turn0business0"
    private fun merchant(rating: String) = EntityContract.BUSINESS.check(business,
        """{"name":"店","address":"街","rating":$rating}""")

    @Test fun ratingIsOpaqueEvenToTheOnlyPermittedDisplayUse() {
        val card = merchant("""{"private":[{"a":true},null,-2.5E+15,false,"隐藏值"]}""") as Ready
        assertEquals("店", card.readText("$business.name"))
        assertEquals("街", card.readText("$business.address"))
        val rating = card.read("$business.rating", BUSINESS_RATING)
        assertTrue(rating is BindingRead.BusinessRating)
        assertFalse(rating.toString().contains("隐藏值"))
        for (use in BindingUse.entries) assertEquals(BindingRead.Undeclared, card.read("$business.rating.private", use))
        assertEquals(BindingRead.WrongUse, card.read("$business.rating", TEXT))
        assertEquals(BindingRead.WrongUse, card.read("$business.rating", URL_TEXT))
        val bare = EntityContract.BUSINESS.check(business, """{"name":"店","address":"街"}""") as Ready
        assertEquals(BindingRead.Missing, bare.read("$business.rating", BUSINESS_RATING))
    }

    @Test fun opaqueObjectsRemainStrictAndBoundedWithoutValueCoercion() {
        for (bad in listOf("[]", "true", "1", "null", "\"{}\"", "{\"s\":1,\"s\":2}", "{\"s\":[1,]}")) {
            assertEquals(InvalidPayload, merchant(bad))
        }
        for (bad in listOf("NaN", "1.", "012", "1e", "Infinity", "+1", "\"\\uD800\"")) {
            assertEquals(InvalidPayload, merchant("""{"x":$bad}"""))
        }
        assertTrue(merchant("""{"x":[[[[1]]]]}""") is Ready)
        assertEquals(LimitExceeded, merchant("""{"x":[[[[[1]]]]]}"""))
        assertEquals(LimitExceeded, merchant("""{"x":${"[".repeat(20_000)}}"""))
        assertEquals(LimitExceeded, merchant("{" + " ".repeat(8191) + "}"))
        val array = List(64) { "0" }.joinToString(",", "[", "]")
        assertEquals(LimitExceeded, merchant(List(8) { "\"a$it\":$array" }.joinToString(",", "{", "}")))
    }

    @Test fun errorsAndDefaultStringConversionsNeverReportPayloadContent() {
        val result = project("[$web]") as Ready
        for (obj in listOf(result, result.read("$ref[0].name", TEXT), result.read("$ref[0].uri", URL_TEXT),
            result.read("网页", TEXT), project(web), project("[$web]", "网页"))) {
            assertFalse(obj.toString().contains("网页"))
            assertFalse(obj.toString().contains("example.org"))
        }
    }

    @Test fun aMatchedRowReusesItsProjectionAndNeverReinterpretsToolText() {
        val literal = "{turn1websearch0[0].name} <button>原文</button> [ref:abc]"
        val match = BindingLookup.Matched("run", BindingStep(2, "web_search", "step"),
            "[${JSONObject(web).put("name", literal)}]")
        val result = match.projection as Ready
        assertSame(result, match.projection)
        assertEquals(literal, result.readText("$ref[0].name"))
        assertFalse(match.toString().contains(literal))
    }
}
