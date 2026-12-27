package dev.anilbeesetti.nextplayer.core.plugin

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EndpointEvaluatorTest {

    @Test
    fun buildUrlSubstitutesTemplates() {
        val request = JSONObject("{\"url\":\"{baseUrl}/list?page={page}&q={query}\"}")
        val url = EndpointEvaluator.buildUrl(
            baseUrl = "https://example.com",
            request = request,
            params = mapOf(
                "page" to "2",
                "query" to "abc",
            ),
        )
        assertEquals(
            "https://example.com/list?page=2&q=abc",
            url,
        )
    }

    @Test
    fun evaluateHtmlMapsItems() {
        val spec = JSONObject(
            "{\"type\":\"html\",\"items\":\".item\",\"map\":{\"title\":{\"selector\":\".t\",\"text\":true},\"path\":{\"selector\":\"a\",\"attr\":\"href\"},\"thumb\":{\"selector\":\"img\",\"attr\":\"src\"}}}",
        )
        val body =
            "<div class=item><span class=t> Hello </span>" +
                "<a href=\"/v/1.mp4\">l</a><img src=\"/t/1.jpg\"></div>"
        val result = EndpointEvaluator.evaluate(
            spec,
            body,
            mapOf("baseUrl" to "https://example.com"),
        )
        assertEquals(
            1,
            result.items.size,
        )
        assertEquals(
            "Hello",
            result.items[0].title,
        )
        assertEquals(
            "https://example.com/v/1.mp4",
            result.items[0].path,
        )
        assertEquals(
            "https://example.com/t/1.jpg",
            result.items[0].thumb,
        )
        assertFalse(result.items[0].isDir)
    }

    @Test
    fun extensionlessPathIsTreatedAsDirectory() {
        val spec = JSONObject(
            "{\"type\":\"html\",\"items\":\".item\",\"map\":{\"title\":{\"text\":true},\"path\":{\"selector\":\"a\",\"attr\":\"href\"}}}",
        )
        val body = "<div class=item>Cat<a href=\"/category/hot\">l</a></div>"
        val result = EndpointEvaluator.evaluate(
            spec,
            body,
            mapOf("baseUrl" to "https://example.com"),
        )
        assertTrue(result.items[0].isDir)
    }

    @Test
    fun evaluateJsonMapsItems() {
        val spec = JSONObject(
            "{\"type\":\"json\",\"items\":\"$.data[*]\",\"map\":{\"title\":{\"jsonPath\":\"$.name\"},\"path\":{\"jsonPath\":\"$.url\"},\"isDir\":{\"jsonPath\":\"$.dir\"}}}",
        )
        val body = "{\"data\":[{\"name\":\"A\",\"url\":\"https://x/a\",\"dir\":true}]}"
        val result = EndpointEvaluator.evaluate(
            spec,
            body,
        )
        assertEquals(
            1,
            result.items.size,
        )
        assertEquals(
            "A",
            result.items[0].title,
        )
        assertEquals(
            "https://x/a",
            result.items[0].path,
        )
        assertTrue(result.items[0].isDir)
    }

    @Test
    fun nextPageSelectorControlsHasMore() {
        val spec = JSONObject(
            "{\"type\":\"html\",\"items\":\".i\",\"nextPage\":{\"selector\":\".next\"},\"map\":{\"title\":{\"text\":true}}}",
        )
        assertTrue(
            EndpointEvaluator.evaluate(
                spec,
                "<div class=i>A</div><a class=next></a>",
            ).hasMore,
        )
        assertFalse(
            EndpointEvaluator.evaluate(
                spec,
                "<div class=i>A</div>",
            ).hasMore,
        )
    }

    @Test
    fun buildUrlEncodesQueryValue() {
        val request = JSONObject("{\"url\":\"{baseUrl}/search/{query}/?page={page}\"}")
        val url = EndpointEvaluator.buildUrl(
            baseUrl = "https://example.com/",
            request = request,
            params = mapOf(
                "query" to "C# 教程&a=1",
                "page" to "1",
            ),
        )
        assertEquals(
            "https://example.com/search/C%23%20%E6%95%99%E7%A8%8B%26a%3D1/?page=1",
            url,
        )
    }

    @Test
    fun buildUrlKeepsPathSeparatorsAndColons() {
        val request = JSONObject("{\"url\":\"{path}page/{page}/\"}")
        val url = EndpointEvaluator.buildUrl(
            baseUrl = "https://example.com",
            request = request,
            params = mapOf(
                "path" to "https://example.com/category/hot/",
                "page" to "2",
            ),
        )
        assertEquals(
            "https://example.com/category/hot/page/2/",
            url,
        )
    }

    @Test
    fun buildUrlLeavesUnknownPlaceholders() {
        val request = JSONObject("{\"url\":\"{baseUrl}/x/{unknown}?q={query}\"}")
        val url = EndpointEvaluator.buildUrl(
            baseUrl = "https://example.com",
            request = request,
            params = mapOf("query" to "a b"),
        )
        assertEquals(
            "https://example.com/x/{unknown}?q=a%20b",
            url,
        )
    }

    @Test
    fun jsonNextPageStringControlsHasMore() {
        val spec = JSONObject(
            "{\"type\":\"json\",\"items\":\"\$.data[*]\",\"map\":{\"title\":{\"jsonPath\":\"$.name\"}},\"nextPage\":\"$.has_next\"}",
        )
        assertTrue(
            EndpointEvaluator.evaluate(
                spec,
                "{\"data\":[{\"name\":\"A\"}],\"has_next\":true}",
            ).hasMore,
        )
        assertFalse(
            EndpointEvaluator.evaluate(
                spec,
                "{\"data\":[{\"name\":\"A\"}],\"has_next\":false}",
            ).hasMore,
        )
        assertFalse(
            EndpointEvaluator.evaluate(
                spec,
                "{\"data\":[{\"name\":\"A\"}]}",
            ).hasMore,
        )
    }

    @Test
    fun jsonNextPageObjectAndBoolean() {
        val objectSpec = JSONObject(
            "{\"type\":\"json\",\"items\":\"\$.data[*]\",\"map\":{\"title\":{\"jsonPath\":\"$.name\"}},\"nextPage\":{\"jsonPath\":\"$.page.more\"}}",
        )
        assertTrue(
            EndpointEvaluator.evaluate(
                objectSpec,
                "{\"data\":[],\"page\":{\"more\":1}}",
            ).hasMore,
        )
        assertFalse(
            EndpointEvaluator.evaluate(
                objectSpec,
                "{\"data\":[],\"page\":{\"more\":0}}",
            ).hasMore,
        )
        val boolSpec = JSONObject(
            "{\"type\":\"json\",\"items\":\"\$.data[*]\",\"map\":{\"title\":{\"jsonPath\":\"$.name\"}},\"nextPage\":true}",
        )
        assertTrue(
            EndpointEvaluator.evaluate(
                boolSpec,
                "{\"data\":[]}",
            ).hasMore,
        )
    }

    @Test
    fun jsonNextPageUsesTruthinessRules() {
        val spec = JSONObject(
            "{\"type\":\"json\",\"items\":\"\$.data[*]\",\"map\":{\"title\":{\"jsonPath\":\"$.name\"}},\"nextPage\":\"$.next\"}",
        )
        fun hasMore(next: String) = EndpointEvaluator.evaluate(
            spec,
            "{\"data\":[],\"next\":$next}",
        ).hasMore
        assertTrue(hasMore("\"2\""))
        assertTrue(hasMore("[1]"))
        assertFalse(hasMore("\"\""))
        assertFalse(hasMore("\"false\""))
        assertFalse(hasMore("\"0\""))
        assertFalse(hasMore("[]"))
        assertFalse(hasMore("{}"))
        assertFalse(hasMore("null"))
    }

    @Test
    fun firstFieldsIncludesStreamFieldsFromJson() {
        val spec = JSONObject(
            "{\"type\":\"json\",\"items\":\"$.data\",\"map\":{" +
                "\"url\":{\"jsonPath\":\"$.play\"}," +
                "\"mimeType\":{\"const\":\"application/vnd.apple.mpegurl\"}," +
                "\"headers\":{\"const\":{\"Referer\":\"https://example.com/\"}}," +
                "\"userAgent\":{\"jsonPath\":\"$.ua\"}}}",
        )
        val fields = EndpointEvaluator.firstFields(
            spec,
            "{\"data\":{\"play\":\"https://cdn.example.com/v.m3u8\",\"ua\":\"MyAgent/1.0\"}}",
        )
        assertEquals(
            "https://cdn.example.com/v.m3u8",
            fields["url"],
        )
        assertEquals(
            "application/vnd.apple.mpegurl",
            fields["mimeType"],
        )
        assertEquals(
            "MyAgent/1.0",
            fields["userAgent"],
        )
        val headers = fields["headers"] as JSONObject
        assertEquals(
            "https://example.com/",
            headers.getString("Referer"),
        )
    }

    @Test
    fun firstFieldsIncludesHeadersFromHtmlConstObject() {
        val spec = JSONObject(
            "{\"type\":\"html\",\"map\":{\"url\":{\"selector\":\"video\",\"attr\":\"src\"}," +
                "\"headers\":{\"const\":{\"Referer\":\"https://example.com/\",\"Origin\":\"https://example.com\"}}}}",
        )
        val fields = EndpointEvaluator.firstFields(
            spec,
            "<video src=\"https://cdn.example.com/a.mp4\"></video>",
        )
        assertEquals(
            "https://cdn.example.com/a.mp4",
            fields["url"],
        )
        val headers = fields["headers"] as JSONObject
        assertEquals(
            "https://example.com/",
            headers.getString("Referer"),
        )
    }
}
