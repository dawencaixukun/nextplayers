package dev.anilbeesetti.nextplayer.core.plugin

import org.json.JSONArray
import org.json.JSONObject

/** Minimal JSONPath evaluator: rootdollara.b, rootdollara[*].b, rootdollara.list[0]. */
object JsonPath {

    /** Evaluate [expression] against a parsed JSON root; values flattened for [*]. */
    fun eval(root: Any?, expression: String): List<Any?> {
        var current = listOf(root)
        val tokens = expression.removePrefix("$").split(".")
        for (token in tokens) {
            if (token.isEmpty()) continue
            current = current.flatMap {
                step(
                    it,
                    token,
                )
            }
        }
        return current
    }

    /** First match convenience. */
    fun first(root: Any?, expression: String): Any? = eval(
        root,
        expression,
    ).firstOrNull()

    private fun step(node: Any?, token: String): List<Any?> {
        val name = token.substringBefore("[")
        val brackets = token.substringAfter(
            "[",
            "",
        ).removeSuffix("]")
        val base = when {
            name.isEmpty() -> listOf(node)
            node is JSONObject -> listOf(node.opt(name))
            else -> emptyList()
        }
        if (brackets.isEmpty()) return base
        return if (brackets == "*") {
            base.flatMap { collectAll(it) }
        } else {
            val index = brackets.toIntOrNull() ?: return emptyList()
            base.map {
                collectIndex(
                    it,
                    index,
                )
            }
        }
    }

    private fun collectAll(node: Any?): List<Any?> = when (node) {
        is JSONArray -> (0 until node.length()).map { node.get(it) }
        else -> emptyList()
    }

    private fun collectIndex(node: Any?, index: Int): Any? = when (node) {
        is JSONArray -> node.opt(index)
        else -> null
    }
}
