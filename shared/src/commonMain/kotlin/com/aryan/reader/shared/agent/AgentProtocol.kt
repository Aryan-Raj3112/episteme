package com.aryan.reader.shared.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The agent protocol every transport speaks (CLI, loopback HTTP, MCP bridge, later the
 * in-app AI tool layer). Version 1 is additive-only: fields are added, never renamed or
 * removed, so an agent written against v1 keeps working.
 */
const val AgentProtocolVersion: Int = 1

/** The HTTP header that carries the per-install token; also accepted as a bearer token. */
const val AgentTokenHeader: String = "X-Episteme-Agent-Token"

internal val AgentJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/**
 * Error codes are stable identifiers an agent can branch on; messages are for humans and
 * may change wording at any time.
 */
object AgentErrorCode {
    const val InvalidArgument: String = "invalid_argument"
    const val UnknownOp: String = "unknown_op"
    const val NotFound: String = "not_found"
    const val Conflict: String = "conflict"
    /** The app is still working on the previous request for the same thing; try again shortly. */
    const val Busy: String = "busy"
    const val UnsupportedOnPlatform: String = "unsupported_on_platform"
    const val Disabled: String = "disabled"
    const val Internal: String = "internal"
    /** The app cannot do this on its own yet (the agent starts it anyway, or tells the person). */
    const val UiRequired: String = "ui_required"
    /** This host cannot do it at all (no reading surface, no local book file, …). */
    const val Unsupported: String = "unsupported"
}

/** Thrown by an op for an expected failure; the session turns it into [AgentError]. */
class AgentFailure(
    val code: String,
    message: String,
    val field: String? = null,
    val expected: String? = null,
) : IllegalStateException(message) {

    companion object {
        fun invalidArgument(field: String, expected: String): AgentFailure =
            AgentFailure(
                code = AgentErrorCode.InvalidArgument,
                message = "Invalid \"$field\": expected $expected.",
                field = field,
                expected = expected,
            )

        fun notFound(what: String, id: String): AgentFailure =
            AgentFailure(
                code = AgentErrorCode.NotFound,
                message = "No $what with id \"$id\".",
                field = "id",
            )

        fun conflict(message: String, field: String? = null): AgentFailure =
            AgentFailure(code = AgentErrorCode.Conflict, message = message, field = field)

        fun disabled(message: String): AgentFailure =
            AgentFailure(code = AgentErrorCode.Disabled, message = message)

        fun uiRequired(message: String, field: String? = null): AgentFailure =
            AgentFailure(code = AgentErrorCode.UiRequired, message = message, field = field)

        fun headless(message: String): AgentFailure =
            AgentFailure(code = AgentErrorCode.Unsupported, message = message)

        fun busy(message: String, field: String? = null): AgentFailure =
            AgentFailure(code = AgentErrorCode.Busy, message = message, field = field)

        fun internal(message: String, field: String? = null): AgentFailure =
            AgentFailure(code = AgentErrorCode.Internal, message = message, field = field)

        fun unsupported(message: String, field: String? = null): AgentFailure =
            AgentFailure(code = AgentErrorCode.Unsupported, message = message, field = field)
    }
}

data class AgentRequest(
    val id: String? = null,
    val op: String,
    val args: JsonObject = JsonObject(emptyMap()),
    val dryRun: Boolean = false,
) {

    fun toJson(): JsonObject = buildJsonObject {
        id?.let { put("id", it) }
        put("op", op)
        if (args.isNotEmpty()) put("args", args)
        if (dryRun) put("dryRun", true)
    }

    companion object {

        /** Parses one request; returns null when the envelope itself is unusable. */
        fun fromJson(element: JsonElement?): AgentRequest? {
            val root = element as? JsonObject ?: return null
            val op = root.stringOrNull("op")?.trim()
            if (op.isNullOrBlank()) return null
            return AgentRequest(
                id = root.stringOrNull("id"),
                op = op,
                args = runCatching { root["args"]?.jsonObject }.getOrNull() ?: JsonObject(emptyMap()),
                dryRun = root.booleanOrFalse("dryRun"),
            )
        }
    }
}

data class AgentError(
    val code: String,
    val message: String,
    val field: String? = null,
    val expected: String? = null,
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("code", code)
        put("message", message)
        field?.let { put("field", it) }
        expected?.let { put("expected", it) }
    }

    companion object {
        fun from(failure: AgentFailure): AgentError = AgentError(
            code = failure.code,
            message = failure.message ?: failure.code,
            field = failure.field,
            expected = failure.expected,
        )
    }
}

data class AgentResponse(
    val id: String? = null,
    val ok: Boolean,
    val result: JsonElement? = null,
    val error: AgentError? = null,
    val changed: Boolean = false,
    val dryRun: Boolean = false,
    /** Fields next to `result` for outcomes that outlive the request (a job, a context). */
    val extra: JsonObject = JsonObject(emptyMap()),
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("v", AgentProtocolVersion)
        id?.let { put("id", it) }
        put("ok", ok)
        if (ok) {
            result?.let { put("result", it) }
            extra.forEach { (key, value) -> put(key, value) }
            if (changed) put("changed", true)
            if (dryRun) put("dryRun", true)
        } else {
            put("error", (error ?: AgentError(AgentErrorCode.Internal, "Unknown failure.")).toJson())
        }
    }

    companion object {

        fun success(
            id: String?,
            result: JsonElement = JsonNull,
            changed: Boolean = false,
            dryRun: Boolean = false,
            extra: JsonObject = JsonObject(emptyMap()),
        ): AgentResponse = AgentResponse(
            id = id,
            ok = true,
            result = result,
            changed = changed,
            dryRun = dryRun,
            extra = extra,
        )

        fun failure(id: String?, error: AgentError): AgentResponse =
            AgentResponse(id = id, ok = false, error = error)

        fun failure(id: String?, failure: AgentFailure): AgentResponse =
            failure(id = id, error = AgentError.from(failure))
    }
}

internal fun JsonObject.stringOrNull(name: String): String? =
    runCatching { this[name]?.takeUnless { it is JsonNull }?.jsonPrimitive?.contentOrNull }.getOrNull()

internal fun JsonObject.booleanOrFalse(name: String): Boolean {
    val raw = runCatching { this[name]?.jsonPrimitive }.getOrNull() ?: return false
    return runCatching { raw.contentOrNull?.toBooleanStrictOrNull() }.getOrNull() ?: false
}
