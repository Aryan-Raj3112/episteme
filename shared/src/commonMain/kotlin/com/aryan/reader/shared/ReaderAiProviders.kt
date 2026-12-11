package com.aryan.reader.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Request shape of a provider.
 *
 * Only two shapes exist in the app today: the OpenAI chat-completions shape
 * (every "OpenAI-compatible" API) and Gemini's native `generateContent` shape.
 * Anthropic's Messages API is deliberately absent: it is not OpenAI-compatible
 * and reaches this app through OpenRouter instead.
 */
enum class ReaderAiProviderDialect {
    OPENAI_CHAT,
    GEMINI,
}

/**
 * A provider the app can send Reader AI requests to.
 *
 * Built-ins ship with the app; custom providers are created by the user and
 * persisted with their settings. [baseUrl] never has a trailing slash and, for
 * OpenAI-compatible providers, is the part *before* `/chat/completions`.
 */
data class ReaderAiProvider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val dialect: ReaderAiProviderDialect,
    val builtIn: Boolean = false,
    /** Body field carrying the output cap: `max_tokens` or `max_completion_tokens`. */
    val maxTokensField: String = READER_AI_MAX_TOKENS_FIELD,
)

/**
 * A user-added provider. Kept separate from [ReaderAiProvider] because this is
 * the persisted shape (it carries the secret) and the UI edits it directly.
 */
data class ReaderAiCustomProvider(
    val id: String,
    val label: String,
    val baseUrl: String,
    val apiKey: String = "",
    val maxTokensField: String = READER_AI_MAX_TOKENS_FIELD,
    /** Native Gemini needs its own request/URL shape; everything else is OpenAI. */
    val dialect: ReaderAiProviderDialect = ReaderAiProviderDialect.OPENAI_CHAT,
)

/**
 * A model the user entered by hand: the id the provider expects on the wire,
 * plus the name shown in pickers. The name is optional — without it the picker
 * falls back to the id, which is what the app did before.
 */
data class ReaderAiCustomModel(
    val id: String,
    val name: String = "",
) {
    val displayName: String get() = name.trim().ifBlank { id }
}

const val READER_AI_MAX_TOKENS_FIELD = "max_tokens"
const val READER_AI_MAX_COMPLETION_TOKENS_FIELD = "max_completion_tokens"

/** Gemini's native API; the key travels in `?key=`, not a bearer header. */
val READER_GEMINI_PROVIDER = ReaderAiProvider(
    id = "gemini",
    label = "Gemini",
    baseUrl = "https://generativelanguage.googleapis.com/v1beta",
    dialect = ReaderAiProviderDialect.GEMINI,
    builtIn = true,
)

/** Groq speaks the OpenAI shape under `/openai/v1`. */
val READER_GROQ_PROVIDER = ReaderAiProvider(
    id = "groq",
    label = "Groq",
    baseUrl = "https://api.groq.com/openai/v1",
    dialect = ReaderAiProviderDialect.OPENAI_CHAT,
    builtIn = true,
)

/**
 * Providers that used to ship as permanent rows. They are no longer listed by
 * default; the definitions stay so old `gemini:*` / `groq:*` selections (and
 * legacy saved keys) keep resolving without showing an empty provider row.
 */
val READER_AI_LEGACY_PROVIDERS: List<ReaderAiProvider> = listOf(
    READER_GEMINI_PROVIDER,
    READER_GROQ_PROVIDER,
)

/**
 * One-tap providers the app already knows the endpoint for.
 *
 * Adding one only asks for the API key; the label and base URL are filled in.
 * They are still stored as ordinary custom providers, so the user can change
 * the URL or drop the provider later — a preset is a shortcut, not a hard-coded
 * provider.
 */
data class ReaderAiProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    /** OpenAI's newer models reject `max_tokens`; most gateways still want it. */
    val maxTokensField: String = READER_AI_MAX_TOKENS_FIELD,
    val dialect: ReaderAiProviderDialect = ReaderAiProviderDialect.OPENAI_CHAT,
)

val READER_AI_PROVIDER_PRESETS: List<ReaderAiProviderPreset> = listOf(
    // Gemini has its own request shape; the rest speak the OpenAI dialect.
    ReaderAiProviderPreset(
        id = "gemini",
        label = "Google Gemini",
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        dialect = ReaderAiProviderDialect.GEMINI,
    ),
    ReaderAiProviderPreset("openai", "OpenAI", "https://api.openai.com/v1", READER_AI_MAX_COMPLETION_TOKENS_FIELD),
    ReaderAiProviderPreset("claude", "Anthropic Claude", "https://api.anthropic.com/v1"),
    ReaderAiProviderPreset("groq", "Groq", "https://api.groq.com/openai/v1"),
    ReaderAiProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1"),
    ReaderAiProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1"),
    ReaderAiProviderPreset("xai", "xAI", "https://api.x.ai/v1"),
    ReaderAiProviderPreset("mistral", "Mistral", "https://api.mistral.ai/v1"),
    ReaderAiProviderPreset("together", "Together AI", "https://api.together.xyz/v1"),
    ReaderAiProviderPreset("cerebras", "Cerebras", "https://api.cerebras.ai/v1"),
    ReaderAiProviderPreset("fireworks", "Fireworks", "https://api.fireworks.ai/inference/v1"),
    ReaderAiProviderPreset("perplexity", "Perplexity", "https://api.perplexity.ai"),
    ReaderAiProviderPreset("moonshot", "Moonshot (Kimi)", "https://api.moonshot.ai/v1"),
    ReaderAiProviderPreset("zai", "Z.AI (GLM)", "https://api.z.ai/api/paas/v4"),
    ReaderAiProviderPreset("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1"),
    ReaderAiProviderPreset("sambanova", "SambaNova", "https://api.sambanova.ai/v1"),
    ReaderAiProviderPreset("deepinfra", "DeepInfra", "https://api.deepinfra.com/v1/openai"),
    ReaderAiProviderPreset("nebius", "Nebius", "https://api.studio.nebius.ai/v1"),
    ReaderAiProviderPreset("novita", "Novita", "https://api.novita.ai/v3/openai"),
    ReaderAiProviderPreset("cohere", "Cohere", "https://api.cohere.ai/compatibility/v1"),
)

/** Builds the persisted provider for a one-tap preset. */
fun ReaderAiProviderPreset.toCustomProvider(
    apiKey: String,
    existingIds: Collection<String> = emptyList(),
): ReaderAiCustomProvider = ReaderAiCustomProvider(
    id = readerAiProviderSlug(id, existingIds),
    label = label,
    baseUrl = baseUrl,
    apiKey = apiKey.trim(),
    maxTokensField = maxTokensField,
    dialect = dialect,
)

/** True for a URL the app already knows, i.e. not something the user invented. */
fun isKnownReaderAiProviderBaseUrl(baseUrl: String): Boolean {
    val normalized = normalizeReaderAiBaseUrl(baseUrl) ?: return false
    return READER_AI_PROVIDER_PRESETS.any { it.baseUrl.trimEnd('/') == normalized }
}

/** Fish is BYOK cloud TTS only; it never serves Reader AI text. */
const val READER_FISH_PROVIDER_ID = "fish"

/** Provider ids are slugs so `provider:model` stays unambiguous. */
private val providerIdPattern = Regex("[a-z0-9][a-z0-9._-]{0,39}")

/**
 * Normalizes what a user pasted as a base URL.
 *
 * Deliberately does **not** append `/v1`: Groq is `/openai/v1`, OpenRouter is
 * `/api/v1`, Gemini's OpenAI-compatible surface is `/v1beta/openai`. Guessing a
 * suffix breaks all three. Only the chat endpoint suffix is stripped, because
 * pasting the full endpoint is the common mistake.
 *
 * Returns null when the value cannot be a usable http(s) base URL.
 */
fun normalizeReaderAiBaseUrl(raw: String): String? {
    var value = raw.trim()
    if (value.isEmpty()) return null
    if (value.any { it.isWhitespace() }) return null
    value = value.trimEnd('/')
    value = value.removeSuffix("/chat/completions").trimEnd('/')
    val lower = value.lowercase()
    if (!lower.startsWith("https://") && !lower.startsWith("http://")) return null
    val authority = value.substringAfter("://").substringBefore('/')
    if (authority.isBlank()) return null
    // http is only tolerated for loopback / LAN model servers (Ollama, LM Studio).
    if (lower.startsWith("http://") && !isLocalReaderAiHost(authority.substringBefore(':'))) return null
    return value
}

private fun isLocalReaderAiHost(host: String): Boolean {
    if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]") return true
    if (host.startsWith("192.168.") || host.startsWith("10.")) return true
    if (host.startsWith("172.")) {
        val second = host.split('.').getOrNull(1)?.toIntOrNull() ?: return false
        return second in 16..31
    }
    return false
}

/** A stable id derived from a display name, unique against [existing]. */
fun readerAiProviderSlug(label: String, existing: Collection<String>): String {
    val base = label.lowercase()
        .map { if (it.isLetterOrDigit()) it else '-' }
        .joinToString("")
        .trim('-')
        .replace(Regex("-+"), "-")
        .take(32)
        .ifBlank { "provider" }
        .let { if (providerIdPattern.matches(it)) it else "provider" }
    if (base !in existing) return base
    var index = 2
    while ("$base-$index" in existing) index++
    return "$base-$index"
}

// ---------------------------------------------------------------------------
// Settings <-> providers
// ---------------------------------------------------------------------------

/** Every text provider currently configured (built-ins first, then custom). */
fun ReaderAiByokSettings.textProviders(): List<ReaderAiProvider> {
    val custom = customProviders.map { entry ->
        ReaderAiProvider(
            id = entry.id,
            label = entry.label,
            baseUrl = normalizeReaderAiBaseUrl(entry.baseUrl) ?: entry.baseUrl.trim().trimEnd('/'),
            dialect = entry.dialect,
            builtIn = false,
            maxTokensField = entry.maxTokensField,
        )
    }
    // Pre-v2 installs kept Gemini/Groq keys in their own fields. Surface them as
    // ordinary provider rows so nothing disappears after the upgrade; removing
    // the row clears the field (see withoutCustomProvider).
    val legacy = READER_AI_LEGACY_PROVIDERS.filter { provider ->
        custom.none { it.id == provider.id } && apiKeyFor(provider.id).isNotBlank()
    }
    return legacy + custom
}

fun ReaderAiByokSettings.providerById(id: String): ReaderAiProvider? =
    textProviders().firstOrNull { it.id == id }
        ?: READER_AI_LEGACY_PROVIDERS.firstOrNull { it.id == id }

fun ReaderAiByokSettings.providerLabel(id: String): String =
    providerById(id)?.label
        ?: if (id == READER_FISH_PROVIDER_ID) "Fish Audio" else id.replaceFirstChar { it.uppercaseChar() }

fun ReaderAiByokSettings.customProviderById(id: String): ReaderAiCustomProvider? =
    customProviders.firstOrNull { it.id == id }

fun ReaderAiByokSettings.customModelsFor(provider: String): List<ReaderAiCustomModel> =
    customModels[provider].orEmpty()

/** Custom TTS models (Gemini/Fish only), keyed by provider id. */
fun ReaderAiByokSettings.customTtsModelsFor(provider: String): List<ReaderAiCustomModel> =
    customTtsModels[provider].orEmpty()

/**
 * Resolves a stored `provider:model` id against the *current* configuration.
 *
 * Unlike [readerAiModelById] this does not consult the static fallback list, so
 * a model the user added by hand, or one a provider started offering this
 * morning, resolves without an app release. The provider id is everything
 * before the first colon; the model id keeps any further colons (Ollama tags
 * such as `llama3:8b` stay intact).
 */
fun ReaderAiByokSettings.modelOptionForId(id: String): ReaderAiModelOption? {
    val parsed = parseReaderAiModelId(id) ?: return null
    val provider = providerById(parsed.first) ?: return null
    val customName = customModels[provider.id].orEmpty()
        .firstOrNull { it.id == parsed.second }?.displayName
    return ReaderAiModelOption(
        provider = provider.id,
        name = parsed.second,
        label = customName?.let { "${provider.label} · $it" } ?: "${provider.label} · ${parsed.second}",
    )
}

fun parseReaderAiModelId(id: String): Pair<String, String>? {
    val trimmed = id.trim()
    val separator = trimmed.indexOf(':')
    if (separator <= 0 || separator == trimmed.lastIndex) return null
    val provider = trimmed.substring(0, separator)
    val model = trimmed.substring(separator + 1).trim().removePrefix("models/")
    if (provider.isBlank() || model.isBlank()) return null
    return provider to model
}

/** Adds (or moves to the front) a hand-entered text model for [provider]. */
fun ReaderAiByokSettings.withCustomModel(
    provider: String,
    modelId: String,
    name: String = "",
): ReaderAiByokSettings {
    val clean = modelId.trim().removePrefix("models/")
    if (clean.isBlank() || provider.isBlank()) return this
    val entry = ReaderAiCustomModel(clean, name.trim())
    val existing = customModels[provider].orEmpty().filterNot { it.id == clean }
    return copy(customModels = customModels + (provider to (listOf(entry) + existing)))
}

fun ReaderAiByokSettings.withoutCustomModel(provider: String, modelId: String): ReaderAiByokSettings {
    val existing = customModels[provider].orEmpty()
    if (existing.none { it.id == modelId }) return this
    val remaining = existing.filterNot { it.id == modelId }
    return copy(
        customModels = if (remaining.isEmpty()) customModels - provider else customModels + (provider to remaining)
    )
}

/** Adds a hand-entered TTS model for `gemini` or `fish`. */
fun ReaderAiByokSettings.withCustomTtsModel(
    provider: String,
    modelId: String,
    name: String = "",
): ReaderAiByokSettings {
    if (provider != "gemini" && provider != READER_FISH_PROVIDER_ID) return this
    val clean = modelId.trim().removePrefix("models/")
    if (clean.isBlank()) return this
    val entry = ReaderAiCustomModel(clean, name.trim())
    val existing = customTtsModels[provider].orEmpty().filterNot { it.id == clean }
    return copy(customTtsModels = customTtsModels + (provider to (listOf(entry) + existing)))
}

fun ReaderAiByokSettings.withoutCustomTtsModel(provider: String, modelId: String): ReaderAiByokSettings {
    val existing = customTtsModels[provider].orEmpty()
    if (existing.none { it.id == modelId }) return this
    val remaining = existing.filterNot { it.id == modelId }
    return copy(
        customTtsModels = if (remaining.isEmpty()) customTtsModels - provider
        else customTtsModels + (provider to remaining)
    )
}

fun ReaderAiByokSettings.withCustomProvider(provider: ReaderAiCustomProvider): ReaderAiByokSettings {
    val others = customProviders.filterNot { it.id == provider.id }
    return copy(customProviders = others + provider)
}

fun ReaderAiByokSettings.withoutCustomProvider(providerId: String): ReaderAiByokSettings {
    val isLegacy = READER_AI_LEGACY_PROVIDERS.any { it.id == providerId } ||
        providerId == READER_FISH_PROVIDER_ID
    if (customProviders.none { it.id == providerId } && !isLegacy) return this
    fun clear(value: String) = value.takeUnless { it.startsWith("$providerId:") }.orEmpty()
    return copy(
        customProviders = customProviders.filterNot { it.id == providerId },
        customModels = customModels - providerId,
        modelForAll = clear(modelForAll),
        defineModel = clear(defineModel),
        summarizeModel = clear(summarizeModel),
        recapModel = clear(recapModel),
        ttsModel = clear(ttsModel),
        ttsSpeakerId = if (ttsModel.startsWith("$providerId:")) DEFAULT_CLOUD_TTS_SPEAKER_ID else ttsSpeakerId,
        // Legacy keys live outside customProviders; dropping the row must drop
        // the key too, otherwise textProviders() would synthesize it right back.
        geminiKey = if (providerId == "gemini") "" else geminiKey,
        groqKey = if (providerId == "groq") "" else groqKey,
        fishKey = if (providerId == READER_FISH_PROVIDER_ID) "" else fishKey,
    )
}

// ---------------------------------------------------------------------------
// Persistence codec (platform stores own the encryption; this is the shape)
// ---------------------------------------------------------------------------

private val providerJson = Json { ignoreUnknownKeys = true }

fun encodeReaderAiCustomProviders(providers: List<ReaderAiCustomProvider>): String =
    buildJsonArray {
        providers.forEach { provider ->
            add(buildJsonObject {
                put("id", provider.id)
                put("label", provider.label)
                put("baseUrl", provider.baseUrl)
                put("apiKey", provider.apiKey)
                put("maxTokensField", provider.maxTokensField)
                put("dialect", provider.dialect.name)
            })
        }
    }.toString()

fun decodeReaderAiCustomProviders(raw: String?): List<ReaderAiCustomProvider> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        providerJson.parseToJsonElement(raw).jsonArray.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val label = obj["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val baseUrl = obj["baseUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (id.isBlank() || label.isBlank() || baseUrl.isBlank()) return@mapNotNull null
            ReaderAiCustomProvider(
                id = id,
                label = label,
                baseUrl = baseUrl,
                apiKey = obj["apiKey"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                maxTokensField = obj["maxTokensField"]?.jsonPrimitive?.contentOrNull
                    ?: READER_AI_MAX_TOKENS_FIELD,
                dialect = when (obj["dialect"]?.jsonPrimitive?.contentOrNull) {
                    ReaderAiProviderDialect.GEMINI.name -> ReaderAiProviderDialect.GEMINI
                    else -> ReaderAiProviderDialect.OPENAI_CHAT
                },
            )
        }
    }.getOrDefault(emptyList())
}

/**
 * `{provider: [{id, name}]}`. Plain strings are still accepted so a future
 * downgrade (or an older backup) does not lose the entry.
 */
fun encodeReaderAiCustomModels(models: Map<String, List<ReaderAiCustomModel>>): String =
    buildJsonObject {
        models.forEach { (provider, entries) ->
            put(provider, buildJsonArray {
                entries.forEach { entry ->
                    add(buildJsonObject {
                        put("id", entry.id)
                        put("name", entry.name)
                    })
                }
            })
        }
    }.toString()

fun decodeReaderAiCustomModels(raw: String?): Map<String, List<ReaderAiCustomModel>> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        providerJson.parseToJsonElement(raw).jsonObject.mapNotNull { (provider, value) ->
            val entries = (value as? JsonArray)?.mapNotNull { element ->
                when (element) {
                    is JsonPrimitive -> element.contentOrNull?.takeIf { it.isNotBlank() }
                        ?.let { ReaderAiCustomModel(it) }
                    is JsonObject -> element["id"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?.let {
                            ReaderAiCustomModel(
                                id = it,
                                name = element["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            )
                        }
                    else -> null
                }
            } ?: return@mapNotNull null
            if (entries.isEmpty()) null else provider to entries
        }.toMap()
    }.getOrDefault(emptyMap())
}

// ---------------------------------------------------------------------------
// Live model listing (pure parsing; platform code performs the HTTP call)
// ---------------------------------------------------------------------------

sealed interface ReaderAiModelListFailure {
    data object Unauthorized : ReaderAiModelListFailure
    data object NotSupported : ReaderAiModelListFailure
    data object Network : ReaderAiModelListFailure
    data object Empty : ReaderAiModelListFailure
}

data class ReaderAiModelListing(
    val providerId: String,
    val modelIds: List<String> = emptyList(),
    val failure: ReaderAiModelListFailure? = null,
) {
    val isSuccess: Boolean get() = failure == null
}

/**
 * OpenAI-compatible `GET {base}/models`.
 *
 * Returns every id the endpoint reports. There is no portable way to tell a
 * chat model from a whisper/embedding/image one across these APIs, so nothing
 * is filtered here — the user asked for the full list, and a model that cannot
 * chat fails visibly with a provider error the Reader AI surfaces now explain.
 * Groq's `active:false` models are the one native exclusion.
 */
fun parseOpenAiCompatibleModelIds(body: String): List<String> {
    val root = runCatching { providerJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
    val data = root["data"] as? JsonArray ?: return emptyList()
    return data.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        if (obj["active"]?.jsonPrimitive?.contentOrNull == "false") return@mapNotNull null
        obj["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
    }.distinct()
}

/**
 * Gemini `GET /v1beta/models`.
 *
 * Gemini is the one provider with a native text filter:
 * `supportedGenerationMethods` lists `generateContent` only for models that can
 * answer a prompt, which excludes embeddings, Imagen, Veo and TTS without
 * guessing from names. The `models/` prefix is stripped because the wire URL
 * already contains it.
 */
fun parseGeminiTextModelIds(body: String): List<String> {
    val root = runCatching { providerJson.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
    val models = root["models"] as? JsonArray ?: return emptyList()
    return models.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val methods = obj["supportedGenerationMethods"] as? JsonArray
        val canGenerate = methods?.any { it.jsonPrimitive.contentOrNull == "generateContent" } ?: false
        if (!canGenerate) return@mapNotNull null
        obj["name"]?.jsonPrimitive?.contentOrNull
            ?.removePrefix("models/")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }.distinct()
}

/** POST `{base}/models`-adjacent listing endpoint for a provider. */
fun readerAiModelListUrl(provider: ReaderAiProvider, apiKey: String): String? = when (provider.dialect) {
    ReaderAiProviderDialect.OPENAI_CHAT -> "${provider.baseUrl.trimEnd('/')}/models"
    ReaderAiProviderDialect.GEMINI ->
        "${provider.baseUrl.trimEnd('/')}/models?key=${readerAiUrlEncode(apiKey)}&pageSize=100"
}

fun readerAiModelListHeaders(provider: ReaderAiProvider, apiKey: String): Map<String, String> =
    when (provider.dialect) {
        ReaderAiProviderDialect.OPENAI_CHAT -> buildMap {
            put("Authorization", "Bearer $apiKey")
            // Anthropic's OpenAI-compatible layer still wants its own auth
            // header and version on the native models endpoint.
            if (provider.baseUrl.contains("api.anthropic.com")) {
                put("x-api-key", apiKey)
                put("anthropic-version", "2023-06-01")
            }
        }
        ReaderAiProviderDialect.GEMINI -> emptyMap()
    }

fun readerAiModelListFailure(statusCode: Int): ReaderAiModelListFailure = when (statusCode) {
    401, 403 -> ReaderAiModelListFailure.Unauthorized
    404, 405, 501 -> ReaderAiModelListFailure.NotSupported
    else -> ReaderAiModelListFailure.Network
}

/** Parses a successful listing body for [provider] (empty list on a bad body). */
fun parseReaderAiModelList(provider: ReaderAiProvider, body: String): List<String> =
    when (provider.dialect) {
        ReaderAiProviderDialect.OPENAI_CHAT -> parseOpenAiCompatibleModelIds(body)
        ReaderAiProviderDialect.GEMINI -> parseGeminiTextModelIds(body)
    }

fun readerAiUrlEncode(value: String): String {
    val unreserved = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
    val out = StringBuilder(value.length)
    value.encodeToByteArray().forEach { byte ->
        val char = byte.toInt().toChar()
        if (char in unreserved) {
            out.append(char)
        } else {
            val unsigned = byte.toInt() and 0xFF
            out.append('%').append(HEX[unsigned shr 4]).append(HEX[unsigned and 0x0F])
        }
    }
    return out.toString()
}

private const val HEX = "0123456789ABCDEF"

// ---------------------------------------------------------------------------
// Request construction (shared so platforms stop branching on provider ids)
// ---------------------------------------------------------------------------

data class ReaderAiHttpSpec(
    val url: String,
    val headers: Map<String, String>,
    val body: String,
)

fun ReaderByokTextRequest.toHttpSpec(): ReaderAiHttpSpec = when (provider.dialect) {
    ReaderAiProviderDialect.OPENAI_CHAT -> ReaderAiHttpSpec(
        url = "${provider.baseUrl.trimEnd('/')}/chat/completions",
        headers = mapOf("Authorization" to "Bearer $apiKey"),
        body = openAiChatBody(),
    )

    ReaderAiProviderDialect.GEMINI -> ReaderAiHttpSpec(
        url = "${provider.baseUrl.trimEnd('/')}/models/${model.name}:streamGenerateContent?key=${readerAiUrlEncode(apiKey)}",
        headers = emptyMap(),
        body = geminiBody(),
    )
}

private fun ReaderByokTextRequest.openAiChatBody(): String = buildJsonObject {
    put("model", model.name)
    put("messages", buildJsonArray {
        add(buildJsonObject {
            put("role", "system")
            put("content", systemInstruction)
        })
        add(buildJsonObject {
            put("role", "user")
            put("content", userPrompt)
        })
    })
    put("temperature", temperature)
    put("top_p", 0.95)
    put(provider.maxTokensField.ifBlank { READER_AI_MAX_TOKENS_FIELD }, maxTokens)
    put("stream", true)
    // Groq's Qwen builds think by default and burn the whole budget on
    // reasoning; every other provider rejects or ignores this field.
    if (provider.id == READER_GROQ_PROVIDER.id && model.name.contains("qwen")) {
        put("reasoning_effort", "none")
    }
}.toString()

private fun ReaderByokTextRequest.geminiBody(): String = buildJsonObject {
    put("contents", buildJsonArray {
        add(buildJsonObject {
            put("parts", buildJsonArray { add(buildJsonObject { put("text", userPrompt) }) })
        })
    })
    put("systemInstruction", buildJsonObject {
        put("parts", buildJsonArray { add(buildJsonObject { put("text", systemInstruction) }) })
    })
    put("generationConfig", buildJsonObject {
        put("temperature", temperature)
        put("topP", 0.95)
        put("topK", 40)
        put("maxOutputTokens", maxTokens)
        put("response_mime_type", "text/plain")
        if (feature == ReaderAiFeature.DEFINE && model.name.startsWith("gemini")) {
            put("thinkingConfig", buildJsonObject { put("thinkingBudget", 0) })
        }
    })
}.toString()

// ---------------------------------------------------------------------------
// Failure classification (the "handle errors in Reader AI" requirement)
// ---------------------------------------------------------------------------

enum class ReaderAiFailureKind {
    /** The provider rejected the key: 401/403. */
    KEY_REJECTED,

    /** The selected model is gone, renamed, or not enabled for this key. */
    MODEL_UNAVAILABLE,

    /** Quota / rate limit. */
    RATE_LIMITED,

    /** The endpoint rejected the payload shape (usually a compatibility quirk). */
    BAD_REQUEST,

    /** Server-side failure at the provider. */
    PROVIDER_ERROR,
}

data class ReaderAiFailure(
    val kind: ReaderAiFailureKind,
    val detail: String = "",
)

/** Provider JSON error shapes: OpenAI `{"error":{"message"}}`, Gemini `{"error":{"message"}}`. */
fun readerAiErrorDetail(body: String): String {
    if (body.isBlank()) return ""
    val root = runCatching { providerJson.parseToJsonElement(body).jsonObject }.getOrNull()
    val error = root?.get("error")
    val fromObject = (error as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
    val fromString = error?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
    val fromDetail = root?.get("detail")?.jsonPrimitive?.contentOrNull
    return (fromObject ?: fromString ?: fromDetail).orEmpty().trim().take(300)
}

fun classifyReaderAiFailure(statusCode: Int, body: String): ReaderAiFailure {
    val detail = readerAiErrorDetail(body).ifBlank { body.trim().take(200) }
    val lower = detail.lowercase()
    val modelMissing = "model_not_found" in lower ||
        "does not exist" in lower ||
        "not found" in lower ||
        "unknown model" in lower ||
        "invalid model" in lower ||
        "no such model" in lower ||
        "not supported for" in lower
    return when {
        statusCode == 401 || statusCode == 403 -> ReaderAiFailure(ReaderAiFailureKind.KEY_REJECTED, detail)
        statusCode == 404 && modelMissing -> ReaderAiFailure(ReaderAiFailureKind.MODEL_UNAVAILABLE, detail)
        statusCode == 404 -> ReaderAiFailure(ReaderAiFailureKind.MODEL_UNAVAILABLE, detail)
        modelMissing -> ReaderAiFailure(ReaderAiFailureKind.MODEL_UNAVAILABLE, detail)
        statusCode == 429 -> ReaderAiFailure(ReaderAiFailureKind.RATE_LIMITED, detail)
        statusCode == 400 || statusCode == 422 -> ReaderAiFailure(ReaderAiFailureKind.BAD_REQUEST, detail)
        statusCode >= 500 -> ReaderAiFailure(ReaderAiFailureKind.PROVIDER_ERROR, detail)
        else -> ReaderAiFailure(ReaderAiFailureKind.PROVIDER_ERROR, detail)
    }
}

/**
 * User-facing explanation for a provider failure. Says what to do next instead
 * of dumping a raw body: a retired model is the single most common BYOK failure
 * and the old generic "HTTP 404" left no way to recover from it.
 */
fun readerAiFailureText(
    failure: ReaderAiFailure,
    providerLabel: String,
    modelName: String,
): String = when (failure.kind) {
    ReaderAiFailureKind.KEY_REJECTED ->
        "$providerLabel rejected the saved API key. Update it in AI Keys & Models."
    ReaderAiFailureKind.MODEL_UNAVAILABLE ->
        "$providerLabel no longer offers \"$modelName\" (or this key cannot use it). Pick another model in AI Keys & Models."
    ReaderAiFailureKind.RATE_LIMITED ->
        "$providerLabel is rate-limiting requests. Try again in a moment."
    ReaderAiFailureKind.BAD_REQUEST ->
        "$providerLabel rejected the request${failure.detail.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()}"
    ReaderAiFailureKind.PROVIDER_ERROR ->
        "$providerLabel returned an error${failure.detail.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()}"
}
