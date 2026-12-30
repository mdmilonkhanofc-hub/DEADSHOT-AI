package com.deadshot.ai.core.mcp

import org.json.JSONArray
import org.json.JSONObject

/** Bounded fail-closed validator for the supported MCP JSON Schema subset. */
object McpToolSchemaValidator {
    private data class Budget(var nodes: Int = 0)

    fun validate(schema: JSONObject, arguments: JSONObject) {
        val budget = Budget()
        validateObject(schema, arguments, "arguments", 0, budget, requireObject = true)
    }

    private fun validateObject(
        schema: JSONObject,
        value: JSONObject,
        path: String,
        depth: Int,
        budget: Budget,
        requireObject: Boolean = false
    ) {
        visit(path, depth, budget)
        rejectUnsupported(schema, path)
        val type = schema.optString("type", if (requireObject) "object" else "")
        require(type.isBlank() || type == "object") { "$path must be a JSON object." }
        val properties = schema.optJSONObject("properties") ?: JSONObject()
        val required = schema.optJSONArray("required") ?: JSONArray()
        require(properties.length() <= MAX_PROPERTIES && required.length() <= MAX_PROPERTIES) {
            "$path declares too many properties."
        }
        for (index in 0 until required.length()) {
            val name = required.opt(index)
            require(name is String && name.isNotBlank() && value.has(name)) {
                "$path is missing a required field."
            }
        }
        val additional = schema.opt("additionalProperties")
        require(additional == null || additional is Boolean || additional is JSONObject) {
            "$path has an invalid additionalProperties schema."
        }
        val keys = value.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val property = properties.opt(key)
            when {
                property is JSONObject -> validateValue(property, value.opt(key), "$path.$key", depth + 1, budget)
                properties.has(key) -> throw IllegalArgumentException("$path.$key has an invalid property schema.")
                additional == java.lang.Boolean.FALSE -> throw IllegalArgumentException("$path.$key is not declared by the schema.")
                additional is JSONObject -> validateValue(additional, value.opt(key), "$path.$key", depth + 1, budget)
                else -> throw IllegalArgumentException("$path.$key is not explicitly allowed by the schema.")
            }
        }
    }

    private fun validateValue(
        schema: JSONObject,
        value: Any?,
        path: String,
        depth: Int,
        budget: Budget
    ) {
        visit(path, depth, budget)
        rejectUnsupported(schema, path)
        val type = schema.optString("type")
        val valid = when (type) {
            "", "any" -> true
            "string" -> value is String
            "number" -> value is Number && value.toDouble().isFinite()
            "integer" -> value is Number && value.toDouble().isFinite() && value.toDouble() % 1.0 == 0.0
            "boolean" -> value is Boolean
            "object" -> value is JSONObject
            "array" -> value is JSONArray
            "null" -> value === JSONObject.NULL
            else -> false
        }
        require(valid) { "$path has the wrong JSON type." }
        validateEnum(schema, value, path)

        if (value is String) {
            val min = schema.optInt("minLength", 0).coerceIn(0, MAX_STRING_CHARS)
            val max = schema.optInt("maxLength", DEFAULT_MAX_STRING_CHARS).coerceIn(min, MAX_STRING_CHARS)
            require(value.length in min..max) { "$path violates its string length limit." }
        }
        if (value is Number) {
            val n = value.toDouble()
            if (schema.has("minimum")) require(n >= schema.getDouble("minimum")) { "$path is below minimum." }
            if (schema.has("maximum")) require(n <= schema.getDouble("maximum")) { "$path is above maximum." }
        }
        if (value is JSONObject) validateObject(schema, value, path, depth, budget, requireObject = true)
        if (value is JSONArray) {
            val min = schema.optInt("minItems", 0).coerceIn(0, MAX_ARRAY_ITEMS)
            val max = schema.optInt("maxItems", MAX_ARRAY_ITEMS).coerceIn(min, MAX_ARRAY_ITEMS)
            require(value.length() in min..max) { "$path violates its array item count limit." }
            val itemSchema = schema.optJSONObject("items")
            if (itemSchema != null) {
                for (index in 0 until value.length()) {
                    validateValue(itemSchema, value.opt(index), "$path[$index]", depth + 1, budget)
                }
            }
        }
    }

    private fun validateEnum(schema: JSONObject, value: Any?, path: String) {
        val allowed = schema.optJSONArray("enum") ?: return
        require(allowed.length() in 1..MAX_ENUM_VALUES) { "$path has an invalid enum." }
        val matched = (0 until allowed.length()).any { index ->
            val candidate = allowed.opt(index)
            when {
                candidate is Number && value is Number -> candidate.toDouble() == value.toDouble()
                candidate === JSONObject.NULL -> value === JSONObject.NULL
                else -> candidate?.toString() == value?.toString()
            }
        }
        require(matched) { "$path is not in the allowed enum." }
    }

    private fun rejectUnsupported(schema: JSONObject, path: String) {
        require(UNSUPPORTED.none { schema.has(it) }) {
            "$path uses unsupported JSON Schema features; the MCP call was blocked."
        }
    }

    private fun visit(path: String, depth: Int, budget: Budget) {
        require(depth <= MAX_DEPTH) { "$path exceeds the MCP schema nesting limit." }
        require(++budget.nodes <= MAX_NODES) { "MCP arguments exceed the schema node limit." }
    }

    private const val MAX_DEPTH = 12
    private const val MAX_NODES = 2_048
    private const val MAX_PROPERTIES = 128
    private const val MAX_STRING_CHARS = 16_000
    private const val DEFAULT_MAX_STRING_CHARS = 8_000
    private const val MAX_ARRAY_ITEMS = 256
    private const val MAX_ENUM_VALUES = 100
    private val UNSUPPORTED = setOf("\$ref", "oneOf", "anyOf", "allOf", "not")
}
