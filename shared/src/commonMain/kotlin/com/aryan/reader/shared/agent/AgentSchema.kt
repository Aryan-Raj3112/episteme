package com.aryan.reader.shared.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

enum class AgentValueKind {
    STRING,
    INT,
    LONG,
    FLOAT,
    BOOLEAN,
    ENUM,
    STRING_LIST,
    INT_LIST,
    JSON,
}

/**
 * One declared argument. The same declaration validates the request and documents it to
 * agents, so a schema can never describe an argument the parser does not enforce.
 */
data class AgentArg(
    val name: String,
    val kind: AgentValueKind,
    val summary: String,
    val required: Boolean = false,
    val values: List<String> = emptyList(),
    val minimum: Double? = null,
    val maximum: Double? = null,
    val nullable: Boolean = false,
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("name", name)
        put("kind", kind.name.lowercase())
        put("summary", summary)
        put("required", required)
        if (nullable) put("nullable", true)
        if (values.isNotEmpty()) put("values", JsonArray(values.map { JsonPrimitive(it) }))
        minimum?.let { put("minimum", it) }
        maximum?.let { put("maximum", it) }
    }

    fun expectedDescription(): String {
        val base = when (kind) {
            AgentValueKind.STRING -> "a string"
            AgentValueKind.INT -> "an integer"
            AgentValueKind.LONG -> "an integer"
            AgentValueKind.FLOAT -> "a number"
            AgentValueKind.BOOLEAN -> "true or false"
            AgentValueKind.ENUM -> "one of ${values.joinToString(", ")}"
            AgentValueKind.STRING_LIST -> "an array of strings"
            AgentValueKind.INT_LIST -> "an array of integers"
            AgentValueKind.JSON -> "a JSON value"
        }
        val range = when {
            minimum != null && maximum != null -> " between ${minimum.trimmed()} and ${maximum.trimmed()}"
            minimum != null -> " greater than or equal to ${minimum.trimmed()}"
            maximum != null -> " less than or equal to ${maximum.trimmed()}"
            else -> ""
        }
        return if (range.isEmpty()) base else "$base$range"
    }

    private fun Double.trimmed(): String {
        val asLong = toLong()
        return if (asLong.toDouble() == this) asLong.toString() else toString()
    }
}

/**
 * A request's arguments, validated against the op's declaration. Every accessor assumes
 * validation ran first, so ops never repeat type checks.
 */
class AgentArguments(
    val raw: JsonObject,
    private val spec: List<AgentArg>,
) {

    private val byName: Map<String, AgentArg> = spec.associateBy { it.name }

    init {
        validate()
    }

    fun string(name: String): String? = optionalPrimitive(name)?.content

    fun requireString(name: String): String =
        string(name) ?: throw AgentFailure.invalidArgument(name, "a non-empty string")

    fun int(name: String, fallback: Int): Int =
        optionalPrimitive(name)?.intOrNull ?: fallback

    fun requireInt(name: String): Int =
        optionalPrimitive(name)?.intOrNull ?: throw AgentFailure.invalidArgument(name, "an integer")

    fun long(name: String, fallback: Long): Long =
        optionalPrimitive(name)?.longOrNull ?: fallback

    fun float(name: String, fallback: Float): Float =
        optionalPrimitive(name)?.floatOrNull ?: fallback

    fun floatOrNull(name: String): Float? = optionalPrimitive(name)?.floatOrNull

    fun boolean(name: String, fallback: Boolean): Boolean =
        optionalPrimitive(name)?.booleanOrNull ?: fallback

    fun requireBoolean(name: String): Boolean =
        optionalPrimitive(name)?.booleanOrNull ?: throw AgentFailure.invalidArgument(name, "true or false")

    fun stringList(name: String): List<String> {
        val element = raw[name] ?: return emptyList()
        if (element is JsonNull) return emptyList()
        val array = runCatching { element.jsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { entry ->
            runCatching { entry.jsonPrimitive.content }.getOrNull()
        }
    }

    fun intList(name: String): List<Int> {
        val element = raw[name] ?: return emptyList()
        val array = runCatching { element.jsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { entry -> runCatching { entry.jsonPrimitive.intOrNull }.getOrNull() }
    }

    fun objectOrNull(name: String): JsonObject? {
        val element = raw[name] ?: return null
        return runCatching { element as? JsonObject }.getOrNull()
    }

    fun element(name: String): JsonElement? = raw[name]

    private fun optionalPrimitive(name: String): JsonPrimitive? {
        val element = raw[name] ?: return null
        if (element is JsonNull) return null
        return runCatching { element.jsonPrimitive }.getOrNull()
    }

    private fun validate() {
        val declaredNames = byName.keys
        raw.keys.forEach { key ->
            if (key !in declaredNames) {
                throw AgentFailure.invalidArgument(key, "a declared argument (${declaredNames.joinToString(", ")})")
            }
        }
        spec.forEach { arg ->
            val element = raw[arg.name]
            if (element == null || element is JsonNull) {
                if (arg.required) {
                    throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                }
                if (element is JsonNull && !arg.nullable) {
                    throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                }
                return@forEach
            }
            validateValue(arg, element)
        }
    }

    private fun validateValue(arg: AgentArg, element: JsonElement) {
        when (arg.kind) {
            AgentValueKind.STRING -> {
                val text = runCatching { element.jsonPrimitive.content }.getOrNull()
                if (text == null) throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
            }
            AgentValueKind.INT, AgentValueKind.LONG -> {
                val number = runCatching { element.jsonPrimitive.longOrNull }.getOrNull()
                    ?: throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                if (arg.minimum != null && number < arg.minimum) {
                    throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                }
                if (arg.maximum != null && number > arg.maximum) {
                    throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                }
            }
            AgentValueKind.FLOAT -> {
                val number = runCatching { element.jsonPrimitive.floatOrNull }.getOrNull()
                    ?: throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                if (arg.minimum != null && number < arg.minimum) {
                    throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                }
                if (arg.maximum != null && number > arg.maximum) {
                    throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                }
            }
            AgentValueKind.BOOLEAN -> {
                runCatching { element.jsonPrimitive.booleanOrNull }.getOrNull()
                    ?: throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
            }
            AgentValueKind.ENUM -> {
                val text = runCatching { element.jsonPrimitive.content }.getOrNull()
                if (text == null || text !in arg.values) {
                    throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                }
            }
            AgentValueKind.STRING_LIST -> {
                val array = runCatching { element.jsonArray }.getOrNull()
                    ?: throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                array.forEach { entry ->
                    if (runCatching { entry.jsonPrimitive.content }.getOrNull() == null) {
                        throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                    }
                }
            }
            AgentValueKind.INT_LIST -> {
                val array = runCatching { element.jsonArray }.getOrNull()
                    ?: throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                array.forEach { entry ->
                    if (runCatching { entry.jsonPrimitive.intOrNull }.getOrNull() == null) {
                        throw AgentFailure.invalidArgument(arg.name, arg.expectedDescription())
                    }
                }
            }
            AgentValueKind.JSON -> Unit
        }
    }
}
