package dev.anilbeesetti.nextplayer.core.plugin

import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JsonPathTest {

    private fun root() =
        JSONTokener("{\"a\":{\"b\":\"v1\",\"list\":[{\"t\":\"x\"},{\"t\":\"y\"}]}}").nextValue()

    @Test
    fun nestedAccess() {
        assertEquals(
            listOf<Any?>("v1"),
            JsonPath.eval(
                root(),
                "$.a.b",
            ),
        )
    }

    @Test
    fun wildcardFlattens() {
        assertEquals(
            listOf<Any?>(
                "x",
                "y",
            ),
            JsonPath.eval(
                root(),
                "$.a.list[*].t",
            ),
        )
    }

    @Test
    fun indexAccess() {
        assertEquals(
            listOf<Any?>("y"),
            JsonPath.eval(
                root(),
                "$.a.list[1].t",
            ),
        )
    }

    @Test
    fun missingGivesEmpty() {
        assertTrue(
            JsonPath.eval(
                root(),
                "$.a.zz",
            ).firstOrNull() == null,
        )
    }

    @Test
    fun firstConvenience() {
        assertEquals(
            "x",
            JsonPath.first(
                root(),
                "$.a.list[*].t",
            ),
        )
    }
}
