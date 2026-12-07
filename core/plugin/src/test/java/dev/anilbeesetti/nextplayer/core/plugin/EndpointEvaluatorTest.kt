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
}
