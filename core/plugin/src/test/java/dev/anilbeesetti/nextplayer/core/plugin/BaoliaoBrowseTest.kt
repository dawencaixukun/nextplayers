package dev.anilbeesetti.nextplayer.core.plugin

import java.io.File
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BaoliaoBrowseTest {
    @Test
    fun browseThumbs() {
        val res = javaClass.getResourceAsStream(
            "/baoliao_endpoints.json",
        )!!.readBytes().decodeToString()
        val endpoints = JSONObject(res)
        val body = File("src/test/resources/baoliao_category.html").readText()
        val result = EndpointEvaluator.evaluate(
            endpoints.getJSONObject("browse").getJSONObject("response"),
            body,
            mapOf(
                "baseUrl" to "https://www.51baoliao01.com",
                "path" to "/category/jrbl/",
                "page" to "1",
            ),
        )
        println("BAOLIAO items=" + result.items.size)
        result.items.take(3).forEach { println("BAOLIAO thumb=" + it.thumb + " path=" + it.path) }
    }
}
