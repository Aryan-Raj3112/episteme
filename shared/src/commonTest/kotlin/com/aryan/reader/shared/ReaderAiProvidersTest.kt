package com.aryan.reader.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderAiProvidersTest {

    private val openRouter = ReaderAiCustomProvider(
        id = "openrouter",
        label = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        apiKey = "sk-or-test",
        maxTokensField = READER_AI_MAX_TOKENS_FIELD,
    )

    // --- sanitize -----------------------------------------------------------

    @Test
    fun sanitizedKeepsModelIdsItDoesNotRecognise() {
        // The old sanitize() filtered against ReaderAiModelOptions, so a groq
        // rename silently erased the saved model and disabled the feature.
        val settings = ReaderAiByokSettings(
            groqKey = "gsk_test",
            modelForAll = "groq:some-model-released-today",
            defineModel = "groq:another-new-model",
        ).sanitized()

        assertEquals("groq:some-model-released-today", settings.modelForAll)
        assertEquals("groq:another-new-model", settings.defineModel)
    }

    @Test
    fun sanitizedDropsUnparseableModelIds() {
        val settings = ReaderAiByokSettings(modelForAll = "not-a-model-id").sanitized()
        assertEquals("", settings.modelForAll)
    }

    @Test
    fun sanitizedKeepsHandEnteredTtsModel() {
        val settings = ReaderAiByokSettings(
            geminiKey = "key",
            ttsModel = "gemini:gemini-custom-tts",
            customTtsModels = mapOf("gemini" to listOf(ReaderAiCustomModel("gemini-custom-tts", "My voice"))),
        ).sanitized()

        assertEquals("gemini:gemini-custom-tts", settings.ttsModel)
    }

    @Test
    fun sanitizedKeepsTtsModelTheApiListsWithoutACustomEntry() {
        // The Gemini/Fish listing is the source of truth; a model id is no
        // longer validated against a hardcoded allow-list.
        val settings = ReaderAiByokSettings(
            geminiKey = "key",
            ttsModel = "gemini:gemini-custom-tts",
        ).sanitized()

        assertEquals("gemini:gemini-custom-tts", settings.ttsModel)
    }

    @Test
    fun removingFishProviderClearsItsKeyAndTtsSelection() {
        val settings = ReaderAiByokSettings(
            fishKey = "sk-fish-key",
            ttsModel = "fish:s3-pro-free",
            customTtsModels = mapOf("fish" to listOf(ReaderAiCustomModel("s3-pro-free", "S3"))),
        )
        val removed = settings.withoutCustomProvider("fish")

        assertEquals("", removed.fishKey)
        assertEquals("", removed.ttsModel)
        assertEquals("", removed.apiKeyFor("fish"))
    }

    // --- custom providers ---------------------------------------------------

    @Test
    fun customProviderResolvesModelAndKey() {
        val settings = ReaderAiByokSettings(customProviders = listOf(openRouter))
            .withCustomModel("openrouter", "anthropic/claude-sonnet-4", "Claude Sonnet")

        val option = settings.modelOptionForId("openrouter:anthropic/claude-sonnet-4")
        assertEquals("openrouter", option?.provider)
        assertEquals("anthropic/claude-sonnet-4", option?.name)
        assertTrue(option?.label.orEmpty().contains("Claude Sonnet"))
        assertEquals("sk-or-test", settings.apiKeyFor("openrouter"))
        assertTrue(settings.hasAnyAiKey)
    }

    @Test
    fun modelIdWithColonKeepsTheWholeModelName() {
        val custom = ReaderAiCustomProvider(
            id = "local",
            label = "Local",
            baseUrl = "http://localhost:11434/v1",
        )
        val settings = ReaderAiByokSettings(customProviders = listOf(custom))
        val option = settings.modelOptionForId("local:llama3:8b")
        assertEquals("llama3:8b", option?.name)
    }

    @Test
    fun removingAProviderClearsItsSelections() {
        val settings = ReaderAiByokSettings(
            customProviders = listOf(openRouter),
            modelForAll = "openrouter:model-a",
            defineModel = "openrouter:model-b",
            summarizeModel = "groq:llama-3.3-70b-versatile",
        ).withoutCustomProvider("openrouter")

        assertEquals("", settings.modelForAll)
        assertEquals("", settings.defineModel)
        assertEquals("groq:llama-3.3-70b-versatile", settings.summarizeModel)
    }

    @Test
    fun slugIsStableAndUnique() {
        assertEquals("my-provider", readerAiProviderSlug("My Provider", emptyList()))
        assertEquals("my-provider-2", readerAiProviderSlug("My Provider", listOf("my-provider")))
    }

    // --- one-tap presets ----------------------------------------------------

    @Test
    fun presetsAreUniqueHttpsEndpoints() {
        val presets = READER_AI_PROVIDER_PRESETS
        assertEquals(presets.size, presets.map { it.id }.toSet().size)
        assertEquals(presets.size, presets.map { it.baseUrl.trimEnd('/') }.toSet().size)
        // Gemini/Groq are now ordinary presets too, but they must keep the
        // native Gemini dialect and Groq's /openai/v1 endpoint.
        assertEquals(
            ReaderAiProviderDialect.GEMINI,
            presets.first { it.id == READER_GEMINI_PROVIDER.id }.dialect,
        )
        assertEquals(
            READER_GROQ_PROVIDER.baseUrl,
            presets.first { it.id == READER_GROQ_PROVIDER.id }.baseUrl,
        )
        presets.forEach { preset ->
            assertEquals(preset.baseUrl, normalizeReaderAiBaseUrl(preset.baseUrl), preset.id)
            assertTrue(preset.baseUrl.startsWith("https://"), preset.id)
        }
    }

    @Test
    fun presetBecomesAnEditableProvider() {
        val preset = READER_AI_PROVIDER_PRESETS.first { it.id == "openai" }
        val provider = preset.toCustomProvider(" sk-test ", listOf("openai"))

        assertEquals("openai-2", provider.id)
        assertEquals("OpenAI", provider.label)
        assertEquals("https://api.openai.com/v1", provider.baseUrl)
        assertEquals("sk-test", provider.apiKey)
        assertEquals(READER_AI_MAX_COMPLETION_TOKENS_FIELD, provider.maxTokensField)
    }

    // --- base URL -----------------------------------------------------------

    @Test
    fun baseUrlNormalizationDoesNotInventAV1Suffix() {
        assertEquals(
            "https://openrouter.ai/api/v1",
            normalizeReaderAiBaseUrl("https://openrouter.ai/api/v1/"),
        )
        assertEquals(
            "https://api.groq.com/openai/v1",
            normalizeReaderAiBaseUrl("https://api.groq.com/openai/v1/chat/completions"),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai",
            normalizeReaderAiBaseUrl("https://generativelanguage.googleapis.com/v1beta/openai"),
        )
    }

    @Test
    fun baseUrlRejectsUnsafeOrInvalidValues() {
        assertNull(normalizeReaderAiBaseUrl(""))
        assertNull(normalizeReaderAiBaseUrl("api.example.com/v1"))
        assertNull(normalizeReaderAiBaseUrl("http://api.example.com/v1"))
        assertEquals("http://localhost:11434/v1", normalizeReaderAiBaseUrl("http://localhost:11434/v1"))
    }

    // --- listing parsers ----------------------------------------------------

    @Test
    fun openAiListingReadsIdsAndSkipsInactiveModels() {
        val body = """
            {"object":"list","data":[
              {"id":"llama-3.3-70b-versatile","active":true},
              {"id":"whisper-large-v3","active":true},
              {"id":"retired-model","active":false},
              {"id":"  "}
            ]}
        """.trimIndent()

        assertEquals(
            listOf("llama-3.3-70b-versatile", "whisper-large-v3"),
            parseOpenAiCompatibleModelIds(body),
        )
    }

    @Test
    fun openAiListingToleratesAnErrorBody() {
        assertEquals(emptyList(), parseOpenAiCompatibleModelIds("""{"error":{"message":"nope"}}"""))
        assertEquals(emptyList(), parseOpenAiCompatibleModelIds("<html>not json</html>"))
    }

    @Test
    fun geminiListingUsesTheNativeTextFilter() {
        val body = """
            {"models":[
              {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent","countTokens"]},
              {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]},
              {"name":"models/imagen-4","supportedGenerationMethods":["predict"]},
              {"name":"models/gemini-tts","supportedGenerationMethods":["generateContent"]}
            ]}
        """.trimIndent()

        assertEquals(
            listOf("gemini-2.5-flash", "gemini-tts"),
            parseGeminiTextModelIds(body),
        )
    }

    @Test
    fun listingUrlFollowsTheDialect() {
        assertEquals(
            "https://api.groq.com/openai/v1/models",
            readerAiModelListUrl(READER_GROQ_PROVIDER, "k"),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models?key=k&pageSize=100",
            readerAiModelListUrl(READER_GEMINI_PROVIDER, "k"),
        )
    }

    @Test
    fun anthropicListingUsesItsOwnHeaders() {
        val claude = READER_AI_PROVIDER_PRESETS.first { it.id == "claude" }
            .toCustomProvider("sk-ant")
        val provider = ReaderAiByokSettings(customProviders = listOf(claude))
            .providerById("claude")!!
        val headers = readerAiModelListHeaders(provider, "sk-ant")

        assertEquals("Bearer sk-ant", headers["Authorization"])
        assertEquals("sk-ant", headers["x-api-key"])
        assertEquals("2023-06-01", headers["anthropic-version"])
        assertEquals("https://api.anthropic.com/v1/models", readerAiModelListUrl(provider, "sk-ant"))
    }

    // --- request spec -------------------------------------------------------

    private fun request(
        modelName: String,
        provider: ReaderAiProvider = READER_GROQ_PROVIDER,
    ) = ReaderByokTextRequest(
        model = ReaderAiModelOption(provider.id, modelName),
        provider = provider,
        feature = ReaderAiFeature.SUMMARIZE,
        apiKey = "secret",
        systemInstruction = "sys",
        userPrompt = "user",
        temperature = 0.2,
        maxTokens = 512,
    )

    @Test
    fun openAiSpecUsesTheProvidersTokenField() {
        val default = request("llama-3.3-70b-versatile").toHttpSpec()
        assertEquals("https://api.groq.com/openai/v1/chat/completions", default.url)
        assertEquals("Bearer secret", default.headers["Authorization"])
        assertTrue(default.body.contains("\"max_tokens\":512"))
        assertTrue(default.body.contains("\"stream\":true"))

        val completionTokens = request(
            "gpt-4o",
            READER_GROQ_PROVIDER.copy(maxTokensField = READER_AI_MAX_COMPLETION_TOKENS_FIELD),
        ).toHttpSpec()
        assertTrue(completionTokens.body.contains("\"max_completion_tokens\":512"))
    }

    @Test
    fun geminiSpecKeepsTheNativeShape() {
        val spec = request("gemini-2.5-flash", READER_GEMINI_PROVIDER).toHttpSpec()
        assertTrue(spec.url.startsWith("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:streamGenerateContent"))
        assertTrue(spec.url.contains("key=secret"))
        assertTrue(spec.body.contains("\"systemInstruction\""))
        assertTrue(spec.body.contains("\"maxOutputTokens\":512"))
    }

    // --- failure classification --------------------------------------------

    @Test
    fun failuresExplainWhatToDo() {
        val rejected = classifyReaderAiFailure(401, """{"error":{"message":"Invalid API key"}}""")
        assertEquals(ReaderAiFailureKind.KEY_REJECTED, rejected.kind)
        assertTrue(readerAiFailureText(rejected, "Groq", "llama").contains("key"))

        val retired = classifyReaderAiFailure(
            404,
            """{"error":{"message":"The model `qwen/qwen3-32b` does not exist"}}""",
        )
        assertEquals(ReaderAiFailureKind.MODEL_UNAVAILABLE, retired.kind)
        assertTrue(readerAiFailureText(retired, "Groq", "qwen/qwen3-32b").contains("no longer offers"))

        assertEquals(ReaderAiFailureKind.RATE_LIMITED, classifyReaderAiFailure(429, "").kind)
    }

    // --- codec --------------------------------------------------------------

    @Test
    fun customModelCodecRoundTripsNames() {
        val encoded = encodeReaderAiCustomModels(
            mapOf("groq" to listOf(ReaderAiCustomModel("m-1", "My model"))),
        )
        assertEquals(
            mapOf("groq" to listOf(ReaderAiCustomModel("m-1", "My model"))),
            decodeReaderAiCustomModels(encoded),
        )
    }

    @Test
    fun customModelCodecAcceptsLegacyStringArrays() {
        assertEquals(
            mapOf("groq" to listOf(ReaderAiCustomModel("m-1"))),
            decodeReaderAiCustomModels("""{"groq":["m-1"]}"""),
        )
    }

    @Test
    fun customProviderCodecRoundTripsTheKey() {
        val encoded = encodeReaderAiCustomProviders(listOf(openRouter))
        assertEquals(listOf(openRouter), decodeReaderAiCustomProviders(encoded))
        assertEquals(emptyList(), decodeReaderAiCustomProviders("not json"))
    }
}
