package com.aryan.reader.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.aryan.reader.shared.AiKeySaveResult
import com.aryan.reader.shared.CloudTtsBackend
import com.aryan.reader.shared.READER_AI_MAX_COMPLETION_TOKENS_FIELD
import com.aryan.reader.shared.READER_FISH_PROVIDER_ID
import com.aryan.reader.shared.READER_AI_MAX_TOKENS_FIELD
import com.aryan.reader.shared.ReaderAiByokSettings
import com.aryan.reader.shared.ReaderAiCustomModel
import com.aryan.reader.shared.ReaderAiCustomProvider
import com.aryan.reader.shared.isFishVoiceEntry
import com.aryan.reader.shared.ReaderAiModelListFailure
import com.aryan.reader.shared.ReaderAiModelListing
import com.aryan.reader.shared.ReaderAiModelOption
import com.aryan.reader.shared.READER_AI_PROVIDER_PRESETS
import com.aryan.reader.shared.isKnownReaderAiProviderBaseUrl
import com.aryan.reader.shared.ReaderAiProviderPreset
import com.aryan.reader.shared.toCustomProvider
import com.aryan.reader.shared.ReaderAiProvider
import com.aryan.reader.shared.ReaderAiProviderDialect
import com.aryan.reader.shared.ReaderCloudTtsVoices
import com.aryan.reader.shared.ReaderFishVoice
import com.aryan.reader.shared.ReaderTtsCacheSummary
import com.aryan.reader.shared.aiKeySaveErrorMessage
import com.aryan.reader.shared.customModelsFor
import com.aryan.reader.shared.customProviderById
import com.aryan.reader.shared.modelOptionForId
import com.aryan.reader.shared.customTtsModelsFor
import com.aryan.reader.shared.normalizeAiKeyEntry
import com.aryan.reader.shared.normalizeReaderAiBaseUrl
import com.aryan.reader.shared.normalizedAiKeyEntry
import com.aryan.reader.shared.parseReaderAiModelId
import com.aryan.reader.shared.providerLabel
import com.aryan.reader.shared.readerAiProviderSlug
import com.aryan.reader.shared.resolveCloudTtsBackend
import com.aryan.reader.shared.textProviders
import com.aryan.reader.shared.withCustomModel
import com.aryan.reader.shared.withCustomProvider
import com.aryan.reader.shared.withCustomTtsModel
import com.aryan.reader.shared.withoutCustomModel
import com.aryan.reader.shared.withoutCustomProvider
import com.aryan.reader.shared.withoutCustomTtsModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

data class SharedAiSettingsStrings(
    val title: String,
    val backDescription: String,
    val savedKeys: String,
    val noKeySaved: String,
    val savedKeyStatus: (String) -> String = { "Saved key: $it" },
    val addOrReplaceKey: String,
    val providerLabel: String,
    val apiKeyLabel: String,
    val saveKey: String,
    val useOneModel: String,
    val useOneModelDescription: String,
    val allFeatures: String,
    val allFeaturesDescription: String,
    val smartDictionary: String,
    val smartDictionaryDescription: String,
    val summaries: String,
    val summariesDescription: String,
    val recaps: String,
    val recapsDescription: String,
    val cloudTts: String,
    val cloudTtsDescription: String,
    val modelLabel: String,
    val noModelSelected: String,
    val saveDialogDescription: String,
    val deleteDialogDescription: String,
    val saveAction: String,
    val deleteAction: String,
    val cancelAction: String,
    val providerLabels: Map<String, String>,
    val saveDialogTitle: (String) -> String,
    val deleteDialogTitle: (String) -> String,
    val deleteKeyDescription: (String) -> String,
    // Fish voice list filter + favorites (mirrors the native TTS voice tabs).
    // Hosts that pass no favorites still get the language filter.
    val languageFilterLabel: String = "Language",
    val favoritesLabel: String = "Favorites",
    val allLanguagesLabel: String = "All",
    val noFishVoicesFound: String = "No Fish voices found. Save a Fish API key and create voices at fish.audio.",
    val noFavoriteVoices: String = "No favorite voices yet. Tap the star on any voice to add it here.",
    val noVoicesForLanguage: (String) -> String = { "No voices for $it yet." },
    val addFavoriteDescription: String = "Add to favorites",
    val removeFavoriteDescription: String = "Remove from favorites",
    // Key save/delete outcomes. The host reports what actually happened so a
    // failed write is visible instead of looking like a no-op.
    val onSaveKeyResult: (AiKeySaveResult) -> Unit = { },
    // Section titles. Voice selection is its own section, separate from keys
    // and models (Android keeps them on different screens).
    val voicesSectionTitle: String = "Read aloud voice",
    val voicesSectionDescription: String = "Pick the voice used for read aloud.",
    /** Trailing half of the save banner; Android's title-cases it (`provider` + "Key saved."). */
    val keySavedMessage: String = "Key saved.",
    // Account reachability, so the backend line can say whether the wallet is
    // actually available. Hosts pass the live values.
    val backendStatusSignedIn: Boolean = false,
    val backendStatusHasToken: Boolean = false,
    val backendStatusHasWorkerUrl: Boolean = false,
    // Universal-provider additions. Defaults are English so hosts that do not
    // localize yet still render correctly.
    val providersSectionTitle: String = "Providers",
    val providersSectionDescription: String =
        "Add any provider you have a key for. Models are listed from the provider when it supports it.",
    val noProvidersYet: String = "No providers yet. Add one to connect your own API key.",
    val addProviderAction: String = "Add provider",
    val addProviderTitle: String = "Add provider",
    val providerNameLabel: String = "Name",
    val providerBaseUrlLabel: String = "Base URL",
    val providerBaseUrlHint: String = "https://api.example.com/v1",
    val providerPresetLabel: String = "Provider",
    val providerPresetCustom: String = "Custom provider",
    val providerPresetKnownHint: String = "This provider's endpoint is known — just paste your key.",
    val providerAlreadyAdded: String = "That provider is already added.",
    val providerAdvancedLabel: String = "Use max_completion_tokens",
    val providerAdvancedDescription: String =
        "Both fields only cap how long the reply can be. Newer OpenAI-style APIs renamed max_tokens to max_completion_tokens; older and self-hosted APIs reject the new name. Turn this on only if the provider complains about max_tokens.",
    val providerNameRequired: String = "Enter a name.",
    val providerBaseUrlInvalid: String = "Enter a valid http(s) base URL. http is only allowed for local servers.",
    val refreshModelsAction: String = "Refresh models",
    val modelsUnavailableHint: String = "Couldn't list models. Add a model ID instead.",
    val modelsNeedKeyHint: String = "Save a key to load this provider's models.",
    val addModelAction: String = "Add model ID",
    val addModelTitle: String = "Add model",
    val modelIdLabel: String = "Model ID",
    val modelNameLabel: String = "Display name (optional)",
    val modelIdRequired: String = "Enter a model ID.",
    val removeProviderTitle: (String) -> String = { "Remove $it?" },
    val removeProviderDescription: String =
        "This removes the provider and its saved key. Models already selected for a feature are cleared.",
    val removeModelDescription: String = "Remove model",
    val customModelBadge: String = "Added by you",
    val searchModelsLabel: String = "Search models",
    val customProviderBadge: String = "Custom",
    val readAloudOnlyBadge: String = "Read aloud only",
    val readAloudOnlyHint: String = "Read-aloud voice provider — not used for text AI.",
    val addTtsModelAction: String = "Add TTS model",
    val addVoiceAction: String = "Add voice ID",
    val voiceNameLabel: String = "Voice name (optional)",
    val modelsCountLabel: (Int) -> String = { "$it models" },
)

/** Android-parity AI/BYOK settings UI. Secure storage and persistence stay platform-owned. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedAiSettingsScreen(
    settings: ReaderAiByokSettings,
    maskedKeys: Map<String, String>,
    strings: SharedAiSettingsStrings,
    onBackClick: () -> Unit,
    /** Persists the key and reports what actually happened. */
    onSaveKey: (provider: String, key: String) -> AiKeySaveResult,
    onDeleteKey: (provider: String) -> Unit,
    onSettingsChange: (ReaderAiByokSettings) -> Unit,
    cloudCacheSummary: ReaderTtsCacheSummary? = null,
    onClearCloudTtsCache: () -> Unit = {},
    // BYOK TTS model picker options. Hosts pass the API's live list (Gemini
    // ListModels filtered to TTS models). Nothing is hardcoded here; users can
    // add an id the API does not surface. Prices render only when an option
    // carries a priceLabel.
    ttsModelOptions: List<ReaderAiModelOption> = emptyList(),
    // Fish voices for BYOK Fish TTS, as exposed by the Fish API (hosts fetch
    // with the user's Fish key). Empty = key missing or fetch failed.
    fishVoices: List<ReaderFishVoice> = emptyList(),
    fishVoicesLoading: Boolean = false,
    // Starred Fish voice reference ids + toggle. Null = no favorites UI.
    favoriteFishVoiceIds: Set<String> = emptySet(),
    onToggleFavoriteFishVoice: ((String) -> Unit)? = null,
    // Persisted Fish language filter selection. Null = manage internally
    // (not persisted); hosts pass their stored value + saver to persist.
    fishLanguageSelection: String? = null,
    onFishLanguageSelectionChange: ((String) -> Unit)? = null,
    // Temporary iOS launch scope (see IosFeatureGating): iOS passes false to
    // hide cloud TTS model/voice/cache controls while the TTS logic stays.
    // Defaults stay true so Android behavior remains the benchmark.
    showCloudTts: Boolean = true,
    /**
     * Loads a provider's live model list. Hosts own HTTP; the screen owns the
     * state, retries and fallbacks. Null keeps the static/list-only behavior
     * (desktop and tests).
     */
    loadModels: (suspend (ReaderAiProvider, String) -> ReaderAiModelListing)? = null,
    modifier: Modifier = Modifier,
) {
    var currentSettings by remember(settings) { mutableStateOf(settings) }
    var selectedProvider by remember { mutableStateOf("gemini") }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var pendingKey by remember { mutableStateOf("") }
    var showSaveConfirm by remember { mutableStateOf(false) }
    var providerToDelete by remember { mutableStateOf<String?>(null) }
    var providerToRemove by remember { mutableStateOf<ReaderAiCustomProvider?>(null) }
    var ttsVoiceMenuExpanded by remember { mutableStateOf(false) }
    var ttsModelMenuExpanded by remember { mutableStateOf(false) }
    var keyBanner by remember { mutableStateOf<SharedAiSettingsBanner?>(null) }
    var pendingKeySnapshot by remember { mutableStateOf("") }
    var showAddProvider by remember { mutableStateOf(false) }
    var providerDraft by remember { mutableStateOf<SharedProviderDraft?>(null) }
    var modelSlot by remember { mutableStateOf<SharedModelSlot?>(null) }
    var addModelSlot by remember { mutableStateOf<SharedAddModelTarget?>(null) }
    // Which feature should receive the model that is being added.
    var addModelForSlot by remember { mutableStateOf<SharedModelSlot?>(null) }
    var modelsByProvider by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var modelFailures by remember { mutableStateOf<Map<String, ReaderAiModelListFailure>>(emptyMap()) }
    var loadingProviders by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Keyed by provider so rotating a key refetches, but a settings change that
    // leaves the key alone does not spam every listing endpoint.
    var loadedKeys by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var reloadToken by remember { mutableStateOf(0) }

    fun reportKeySave(result: AiKeySaveResult, provider: String) {
        strings.onSaveKeyResult(result)
        keyBanner = when (result) {
            is AiKeySaveResult.Saved ->
                SharedAiSettingsBanner.Success("${strings.providerLabels[provider] ?: currentSettings.providerLabel(provider)} ${strings.keySavedMessage}")
            is AiKeySaveResult.Invalid ->
                SharedAiSettingsBanner.Error(aiKeySaveErrorMessage(result.reason))
            is AiKeySaveResult.Failed ->
                SharedAiSettingsBanner.Error(aiKeySaveErrorMessage(result.reason))
        }
    }

    fun updateSettings(updated: ReaderAiByokSettings) {
        currentSettings = updated
        onSettingsChange(updated)
    }

    val providers = currentSettings.textProviders()
    // Text providers plus the two TTS backends, so a Gemini or Fish key can
    // still be saved before (or without) adding a provider row. Gemini shares
    // one key with its text provider when both exist.
    val keyChoices = buildList {
        providers.forEach { provider ->
            add(provider.id to (strings.providerLabels[provider.id] ?: provider.label))
        }
        if (providers.none { it.id == "gemini" }) {
            add("gemini" to (strings.providerLabels["gemini"] ?: "Gemini"))
        }
        if (providers.none { it.id == READER_FISH_PROVIDER_ID }) {
            add(READER_FISH_PROVIDER_ID to (strings.providerLabels[READER_FISH_PROVIDER_ID] ?: "Fish Audio"))
        }
    }

    // Live lists: reload when a key is added/rotated, a provider is added, or
    // the user taps refresh. Parallel per provider so one slow API does not
    // hold up the rest of the screen.
    LaunchedEffect(
        currentSettings.geminiKey,
        currentSettings.groqKey,
        currentSettings.customProviders,
        reloadToken,
    ) {
        val loader = loadModels ?: return@LaunchedEffect
        coroutineScope {
            providers.forEach { provider ->
                val key = currentSettings.apiKeyFor(provider.id)
                if (key.isBlank()) return@forEach
                if (loadedKeys[provider.id] == key) return@forEach
                launch {
                    loadingProviders = loadingProviders + provider.id
                    val listing = runCatching { loader(provider, key) }.getOrElse {
                        ReaderAiModelListing(provider.id, failure = ReaderAiModelListFailure.Network)
                    }
                    modelsByProvider = modelsByProvider + (provider.id to listing.modelIds)
                    loadedKeys = loadedKeys + (provider.id to key)
                    modelFailures = if (listing.failure != null) {
                        modelFailures + (provider.id to listing.failure)
                    } else {
                        modelFailures - provider.id
                    }
                    loadingProviders = loadingProviders - provider.id
                }
            }
        }
    }

    /** Live list + hand-added models + the static fallback, in that order. */
    fun modelOptionsFor(provider: ReaderAiProvider): List<ReaderAiModelOption> {
        val label = provider.label
        val custom = currentSettings.customModelsFor(provider.id).map {
            ReaderAiModelOption(provider.id, it.id, "$label · ${it.displayName}")
        }
        val live = modelsByProvider[provider.id].orEmpty().map {
            ReaderAiModelOption(provider.id, it, "$label · $it")
        }
        // No hard-coded model list: whatever the provider reports (plus ids the
        // user typed) is the whole truth, so renamed models cannot linger here.
        return (custom + live).distinctBy { it.id }
    }

    val allTextModels = providers.flatMap(::modelOptionsFor)

    fun selectedModelLabel(id: String): String =
        allTextModels.firstOrNull { it.id == id }?.label
            ?: currentSettings.modelOptionForId(id)?.label
            ?: id

    Scaffold(
        modifier = modifier,
        topBar = {
            SharedMobileTopAppBar(
                title = { Text(strings.title) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backDescription)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(SharedSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(SharedSpacing.Lg),
        ) {
            // ---- Providers -------------------------------------------------
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(strings.providersSectionTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    strings.providersSectionDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val fishKey = currentSettings.apiKeyFor(READER_FISH_PROVIDER_ID)
            if (providers.isEmpty() && fishKey.isBlank()) {
                Text(
                    strings.noProvidersYet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            providers.forEach { provider ->
                SharedProviderRow(
                    provider = provider,
                    maskedKey = maskedKeys[provider.id]
                        ?: com.aryan.reader.shared.maskedReaderAiKey(currentSettings.apiKeyFor(provider.id)),
                    modelCount = modelOptionsFor(provider).size,
                    loading = provider.id in loadingProviders,
                    failure = modelFailures[provider.id],
                    strings = strings,
                    onRemove = {
                        providerToRemove = currentSettings.customProviderById(provider.id)
                            ?: ReaderAiCustomProvider(
                                id = provider.id,
                                label = provider.label,
                                baseUrl = provider.baseUrl,
                            )
                    },
                )
            }
            // Fish is read-aloud only, so it never appears in textProviders().
            // Once its key is saved, show it here too: users look for it in the
            // provider list and a missing row reads as "key not saved".
            if (fishKey.isNotBlank()) {
                SharedProviderRow(
                    provider = ReaderAiProvider(
                        id = READER_FISH_PROVIDER_ID,
                        label = strings.providerLabels[READER_FISH_PROVIDER_ID] ?: "Fish Audio",
                        baseUrl = "https://api.fish.audio",
                        dialect = ReaderAiProviderDialect.OPENAI_CHAT,
                        builtIn = true,
                    ),
                    maskedKey = maskedKeys[READER_FISH_PROVIDER_ID]
                        ?: com.aryan.reader.shared.maskedReaderAiKey(fishKey),
                    modelCount = 0,
                    loading = false,
                    failure = null,
                    strings = strings,
                    badge = strings.readAloudOnlyBadge,
                    supportingText = strings.readAloudOnlyHint,
                    onRemove = {
                        providerToRemove = ReaderAiCustomProvider(
                            id = READER_FISH_PROVIDER_ID,
                            label = strings.providerLabels[READER_FISH_PROVIDER_ID] ?: "Fish Audio",
                            baseUrl = "https://api.fish.audio",
                        )
                    },
                )
            }
            OutlinedButton(
                onClick = { showAddProvider = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(strings.addProviderAction, modifier = Modifier.padding(start = 8.dp))
            }

            if (providers.any { currentSettings.apiKeyFor(it.id).isNotBlank() }) {
                TextButton(onClick = {
                    modelsByProvider = emptyMap()
                    modelFailures = emptyMap()
                    loadedKeys = emptyMap()
                    reloadToken += 1
                }) { Text(strings.refreshModelsAction) }
            }

            keyBanner?.let { banner ->
                SharedAiSettingsBannerRow(banner) { keyBanner = null }
            }

            HorizontalDivider()
            Text(strings.addOrReplaceKey, style = MaterialTheme.typography.titleMedium)
            SharedExposedDropdownMenuField(
                expanded = providerMenuExpanded,
                onExpandedChange = { providerMenuExpanded = it },
                modifier = Modifier.fillMaxWidth(),
                field = {
                    OutlinedTextField(
                        value = strings.providerLabels[selectedProvider]
                            ?: currentSettings.providerLabel(selectedProvider),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(strings.providerLabel) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerMenuExpanded) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            ) {
                keyChoices.forEach { (id, label) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            selectedProvider = id
                            providerMenuExpanded = false
                        },
                        trailingIcon = if (id == selectedProvider) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else null,
                    )
                }
            }
            OutlinedTextField(
                value = pendingKey,
                onValueChange = { pendingKey = it },
                label = { Text(strings.apiKeyLabel) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            // Fish is read-aloud only, so it has no provider row to show its
            // key in. Report the stored credential here so "saved" is visible
            // for every entry in the picker, not just text providers.
            val storedKey = currentSettings.apiKeyFor(selectedProvider)
            val storedKeyMask = maskedKeys[selectedProvider]?.takeIf { it.isNotBlank() }
                ?: maskSavedKey(storedKey)
            Text(
                text = if (storedKey.isBlank()) strings.noKeySaved else strings.savedKeyStatus(storedKeyMask),
                style = MaterialTheme.typography.bodySmall,
                color = if (storedKey.isBlank()) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentSettings.apiKeyFor(selectedProvider).isNotBlank()) {
                    TextButton(onClick = { providerToDelete = selectedProvider }) { Text(strings.deleteAction) }
                }
                Button(
                    onClick = {
                        pendingKeySnapshot = pendingKey
                        showSaveConfirm = true
                    },
                    enabled = pendingKey.isNotBlank(),
                ) { Text(strings.saveKey) }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(strings.useOneModel, style = MaterialTheme.typography.titleMedium)
                    Text(strings.useOneModelDescription, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = currentSettings.useOneModel,
                    onCheckedChange = { updateSettings(currentSettings.copy(useOneModel = it)) },
                )
            }

            if (currentSettings.useOneModel) {
                SharedAiModelSelector(
                    strings.allFeatures,
                    strings.allFeaturesDescription,
                    selectedModelLabel(currentSettings.modelForAll),
                    hasSelection = currentSettings.modelForAll.isNotBlank(),
                    strings = strings,
                    onOpen = { modelSlot = SharedModelSlot.ALL },
                )
            } else {
                SharedAiModelSelector(
                    strings.smartDictionary,
                    strings.smartDictionaryDescription,
                    selectedModelLabel(currentSettings.defineModel),
                    hasSelection = currentSettings.defineModel.isNotBlank(),
                    strings = strings,
                    onOpen = { modelSlot = SharedModelSlot.DEFINE },
                )
                SharedAiModelSelector(
                    strings.summaries,
                    strings.summariesDescription,
                    selectedModelLabel(currentSettings.summarizeModel),
                    hasSelection = currentSettings.summarizeModel.isNotBlank(),
                    strings = strings,
                    onOpen = { modelSlot = SharedModelSlot.SUMMARIZE },
                )
                SharedAiModelSelector(
                    strings.recaps,
                    strings.recapsDescription,
                    selectedModelLabel(currentSettings.recapModel),
                    hasSelection = currentSettings.recapModel.isNotBlank(),
                    strings = strings,
                    onOpen = { modelSlot = SharedModelSlot.RECAP },
                )
            }

            // ---- Cloud TTS (Gemini + Fish only) ----------------------------
            if (showCloudTts) {
                val ttsOptions = (
                    currentSettings.customTtsModelsFor("gemini").map {
                        ReaderAiModelOption("gemini", it.id, "Gemini · ${it.displayName}")
                    } + currentSettings.customTtsModelsFor("fish").filterNot { it.isFishVoiceEntry() }.map {
                        ReaderAiModelOption("fish", it.id, "Fish · ${it.displayName}")
                    } + ttsModelOptions + currentSettings.ttsModel.toTtsOptionIfKnown()
                    ).distinctBy { it.id }
                val selectedTts = ttsOptions.firstOrNull { it.id == currentSettings.ttsModel }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(strings.cloudTts, style = MaterialTheme.typography.titleMedium)
                    Text(
                        strings.cloudTtsDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SharedExposedDropdownMenuField(
                        expanded = ttsModelMenuExpanded,
                        onExpandedChange = { ttsModelMenuExpanded = it },
                        modifier = Modifier.fillMaxWidth(),
                        field = {
                            OutlinedTextField(
                                value = selectedTts?.label ?: strings.noModelSelected,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(strings.modelLabel) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = ttsModelMenuExpanded) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                    ) {
                        DropdownMenuItem(
                            text = { Text(strings.noModelSelected) },
                            onClick = {
                                updateSettings(currentSettings.copy(ttsModel = ""))
                                ttsModelMenuExpanded = false
                            },
                        )
                        ttsOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    updateSettings(currentSettings.copy(ttsModel = option.id))
                                    ttsModelMenuExpanded = false
                                },
                                trailingIcon = if (option.id == currentSettings.ttsModel) {
                                    { Icon(Icons.Default.Check, contentDescription = null) }
                                } else null,
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(strings.addTtsModelAction) },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                            onClick = {
                                ttsModelMenuExpanded = false
                                addModelSlot = SharedAddModelTarget.TTS
                            },
                        )
                    }
                }

                // Backend line: which key (if any) will actually pay for the
                // audio, per the Android priority (a saved key beats credits).
                CloudTtsBackendStatusLine(
                    backend = resolveCloudTtsBackend(
                        settings = currentSettings,
                        isSignedIn = strings.backendStatusSignedIn,
                        hasAuthToken = strings.backendStatusHasToken,
                        hasWorkerUrl = strings.backendStatusHasWorkerUrl,
                    ),
                    modelLabel = currentSettings.ttsModel,
                )

                // Voice selection is its own section, separate from keys and
                // models: the model says which engine speaks, the voice says who.
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        strings.voicesSectionTitle,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        strings.voicesSectionDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (currentSettings.ttsProvider == "gemini") {
                    SharedExposedDropdownMenuField(
                        expanded = ttsVoiceMenuExpanded,
                        onExpandedChange = { ttsVoiceMenuExpanded = it },
                        modifier = Modifier.fillMaxWidth(),
                        field = {
                            val selectedVoice = ReaderCloudTtsVoices.firstOrNull { it.id == currentSettings.ttsSpeakerId }
                                ?: ReaderCloudTtsVoices.first()
                            OutlinedTextField(
                                value = "${selectedVoice.name} · ${selectedVoice.description}",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Voice") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = ttsVoiceMenuExpanded) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                    ) {
                        ReaderCloudTtsVoices.forEach { voice ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(voice.name)
                                        Text(voice.description, style = MaterialTheme.typography.bodySmall)
                                    }
                                },
                                onClick = {
                                    updateSettings(currentSettings.copy(ttsSpeakerId = voice.id))
                                    ttsVoiceMenuExpanded = false
                                },
                                trailingIcon = if (voice.id == currentSettings.ttsSpeakerId) {
                                    { Icon(Icons.Default.Check, contentDescription = null) }
                                } else null,
                            )
                        }
                    }
                }
                if (currentSettings.ttsProvider == "fish") {
                    var fishVoiceMenuExpanded by remember { mutableStateOf(false) }
                    var fishLanguageMenuExpanded by remember { mutableStateOf(false) }
                    var internalFishLanguage by remember { mutableStateOf(strings.allLanguagesLabel) }
                    // Voices the user added by hand (id + name) behave exactly
                    // like API voices, so a private/unlisted voice is usable.
                    val manualFishVoices = currentSettings.customTtsModelsFor("fish")
                        .filter { it.isFishVoiceEntry() }
                        .map {
                            ReaderFishVoice(id = it.id, referenceId = it.id, title = it.displayName)
                        }
                    val allFishVoices = (fishVoices + manualFishVoices).distinctBy { it.referenceId }
                    // Language filter + favorites mirror the native TTS voice
                    // tabs. Voices without language info are hidden under a
                    // specific language filter.
                    val fishFilterLanguages = remember(allFishVoices) {
                        listOf(strings.favoritesLabel, strings.allLanguagesLabel) +
                            allFishVoices.flatMap { it.languages }.filter { it.isNotBlank() }.distinct().sorted()
                    }
                    val effectiveFishLanguage =
                        (fishLanguageSelection ?: internalFishLanguage).takeIf { it in fishFilterLanguages }
                            ?: strings.allLanguagesLabel
                    val showingFishFavorites = effectiveFishLanguage == strings.favoritesLabel
                    val visibleFishVoices = remember(allFishVoices, effectiveFishLanguage, showingFishFavorites, favoriteFishVoiceIds) {
                        val base = when {
                            showingFishFavorites || effectiveFishLanguage == strings.allLanguagesLabel -> allFishVoices
                            else -> allFishVoices.filter { effectiveFishLanguage in it.languages }
                        }
                        if (showingFishFavorites) {
                            base.filter { it.referenceId in favoriteFishVoiceIds }
                        } else base
                    }
                    if (fishFilterLanguages.size > 2 || onToggleFavoriteFishVoice != null) {
                        SharedExposedDropdownMenuField(
                            expanded = fishLanguageMenuExpanded,
                            onExpandedChange = { fishLanguageMenuExpanded = it },
                            modifier = Modifier.fillMaxWidth(),
                            field = {
                                OutlinedTextField(
                                    value = effectiveFishLanguage,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text(strings.languageFilterLabel) },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fishLanguageMenuExpanded) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                        ) {
                            fishFilterLanguages.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang) },
                                    leadingIcon = if (lang == strings.favoritesLabel) {
                                        {
                                            Icon(
                                                Icons.Default.Star,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    } else null,
                                    trailingIcon = if (lang == effectiveFishLanguage) {
                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        internalFishLanguage = lang
                                        onFishLanguageSelectionChange?.invoke(lang)
                                        fishLanguageMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    if (fishVoicesLoading) {
                        Text(
                            "Loading voices…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (visibleFishVoices.isNotEmpty()) {
                        SharedExposedDropdownMenuField(
                            expanded = fishVoiceMenuExpanded,
                            onExpandedChange = { fishVoiceMenuExpanded = it },
                            modifier = Modifier.fillMaxWidth(),
                            field = {
                                val selectedFishVoice = allFishVoices.firstOrNull {
                                    it.referenceId == currentSettings.ttsSpeakerId || it.id == currentSettings.ttsSpeakerId
                                }
                                OutlinedTextField(
                                    value = selectedFishVoice?.let { "${it.title} · ${it.description}".trimEnd(' ', '·') }
                                        ?: currentSettings.ttsSpeakerId.ifBlank { "Select a voice" },
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Voice") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fishVoiceMenuExpanded) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                        ) {
                            visibleFishVoices.forEach { voice ->
                                val isFavorite = voice.referenceId in favoriteFishVoiceIds
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(voice.title)
                                            if (voice.description.isNotBlank()) {
                                                Text(voice.description, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    },
                                    leadingIcon = if (onToggleFavoriteFishVoice != null) {
                                        {
                                            IconButton(onClick = { onToggleFavoriteFishVoice.invoke(voice.referenceId) }) {
                                                Icon(
                                                    Icons.Default.Star,
                                                    contentDescription = if (isFavorite) {
                                                        strings.removeFavoriteDescription
                                                    } else {
                                                        strings.addFavoriteDescription
                                                    },
                                                    tint = if (isFavorite) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    } else null,
                                    onClick = {
                                        updateSettings(currentSettings.copy(ttsSpeakerId = voice.referenceId))
                                        fishVoiceMenuExpanded = false
                                    },
                                    trailingIcon = if (voice.referenceId == currentSettings.ttsSpeakerId || voice.id == currentSettings.ttsSpeakerId) {
                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                    } else null,
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(strings.addVoiceAction) },
                                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                                onClick = {
                                    fishVoiceMenuExpanded = false
                                    addModelSlot = SharedAddModelTarget.FISH_VOICE
                                },
                            )
                        }
                    } else if (!fishVoicesLoading) {
                        Text(
                            when {
                                allFishVoices.isEmpty() -> strings.noFishVoicesFound
                                showingFishFavorites -> strings.noFavoriteVoices
                                else -> strings.noVoicesForLanguage(effectiveFishLanguage)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { addModelSlot = SharedAddModelTarget.FISH_VOICE }) {
                            Text(strings.addVoiceAction)
                        }
                    }
                }
                if (currentSettings.ttsModel.isNotBlank()) {
                    cloudCacheSummary?.let { cache ->
                        Text(
                            if (cache.hasCachedAudio) {
                                "Cached cloud audio: ${cache.cachedChunkCount} chunks · ${cache.currentVoiceLabel}"
                            } else {
                                "No cached cloud audio"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (cache.hasCachedAudio) {
                            TextButton(onClick = onClearCloudTtsCache) { Text("Clear cached cloud audio") }
                        }
                    }
                }
            }
        }
    }

    // ---- Dialogs ---------------------------------------------------------

    if (showSaveConfirm) {
        val providerLabel = strings.providerLabels[selectedProvider]
            ?: currentSettings.providerLabel(selectedProvider)
        AlertDialog(
            onDismissRequest = { showSaveConfirm = false },
            title = { Text(strings.saveDialogTitle(providerLabel)) },
            text = { Text(strings.saveDialogDescription) },
            confirmButton = {
                TextButton(onClick = {
                    val entry = pendingKeySnapshot
                    pendingKey = ""
                    pendingKeySnapshot = ""
                    showSaveConfirm = false
                    // Validate before persisting so a pasted key with spaces or
                    // a stray "Bearer " prefix is reported instead of silently
                    // becoming an unusable credential.
                    val validated = normalizeAiKeyEntry(entry)
                    if (validated is AiKeySaveResult.Invalid) {
                        reportKeySave(validated, selectedProvider)
                        return@TextButton
                    }
                    // The host owns persistence and is authoritative about the
                    // outcome (a keychain write can fail after validation).
                    reportKeySave(onSaveKey(selectedProvider, entry), selectedProvider)
                }) { Text(strings.saveAction) }
            },
            dismissButton = { TextButton(onClick = { showSaveConfirm = false }) { Text(strings.cancelAction) } },
        )
    }
    providerToDelete?.let { provider ->
        val providerLabel = strings.providerLabels[provider] ?: currentSettings.providerLabel(provider)
        AlertDialog(
            onDismissRequest = { providerToDelete = null },
            title = { Text(strings.deleteDialogTitle(providerLabel)) },
            text = { Text(strings.deleteDialogDescription) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteKey(provider)
                    providerToDelete = null
                    keyBanner = SharedAiSettingsBanner.Success("$providerLabel key removed.")
                }) { Text(strings.deleteAction) }
            },
            dismissButton = { TextButton(onClick = { providerToDelete = null }) { Text(strings.cancelAction) } },
        )
    }
    providerToRemove?.let { provider ->
        AlertDialog(
            onDismissRequest = { providerToRemove = null },
            title = { Text(strings.removeProviderTitle(provider.label)) },
            text = { Text(strings.removeProviderDescription) },
            confirmButton = {
                TextButton(onClick = {
                    updateSettings(currentSettings.withoutCustomProvider(provider.id))
                    modelsByProvider = modelsByProvider - provider.id
                    if (selectedProvider == provider.id) {
                        selectedProvider = providers.firstOrNull { it.id != provider.id }?.id ?: "gemini"
                    }
                    providerToRemove = null
                }) { Text(strings.deleteAction) }
            },
            dismissButton = { TextButton(onClick = { providerToRemove = null }) { Text(strings.cancelAction) } },
        )
    }

    val providerBaseUrls = providers.map { it.baseUrl.trimEnd('/') }.toSet()
    if (showAddProvider) {
        SharedProviderPickerDialog(
            strings = strings,
            availablePresets = READER_AI_PROVIDER_PRESETS.filter {
                it.baseUrl.trimEnd('/') !in providerBaseUrls
            },
            onDismiss = { showAddProvider = false },
            onPickPreset = { preset ->
                showAddProvider = false
                providerDraft = SharedProviderDraft.Preset(preset)
            },
            onPickCustom = {
                showAddProvider = false
                providerDraft = SharedProviderDraft.Custom
            },
        )
    }
    providerDraft?.let { draft ->
        SharedAddProviderDialog(
            strings = strings,
            draft = draft,
            existingIds = providers.map { it.id },
            existingBaseUrls = providerBaseUrls,
            onDismiss = { providerDraft = null },
            onAdd = { provider ->
                updateSettings(currentSettings.withCustomProvider(provider))
                selectedProvider = provider.id
                providerDraft = null
            },
        )
    }

    modelSlot?.let { slot ->
        val selectedId = when (slot) {
            SharedModelSlot.ALL -> currentSettings.modelForAll
            SharedModelSlot.DEFINE -> currentSettings.defineModel
            SharedModelSlot.SUMMARIZE -> currentSettings.summarizeModel
            SharedModelSlot.RECAP -> currentSettings.recapModel
        }
        SharedAiModelPickerDialog(
            title = when (slot) {
                SharedModelSlot.ALL -> strings.allFeatures
                SharedModelSlot.DEFINE -> strings.smartDictionary
                SharedModelSlot.SUMMARIZE -> strings.summaries
                SharedModelSlot.RECAP -> strings.recaps
            },
            selectedId = selectedId,
            options = allTextModels,
            providers = providers,
            providerKeys = providers.mapNotNull { provider ->
                provider.id.takeIf { currentSettings.apiKeyFor(provider.id).isNotBlank() }
            }.toSet(),
            modelFailures = modelFailures,
            strings = strings,
            onDismiss = { modelSlot = null },
            onSelected = { id ->
                // Keep the picked id in customModels even when it came from the
                // live listing: the label survives a provider going offline and
                // the selection is not at the mercy of the next /models call.
                val parsed = parseReaderAiModelId(id)
                val base = parsed?.let { (providerId, modelId) ->
                    currentSettings.withCustomModel(providerId, modelId)
                } ?: currentSettings
                updateSettings(
                    when (slot) {
                        SharedModelSlot.ALL -> base.copy(modelForAll = id)
                        SharedModelSlot.DEFINE -> base.copy(defineModel = id)
                        SharedModelSlot.SUMMARIZE -> base.copy(summarizeModel = id)
                        SharedModelSlot.RECAP -> base.copy(recapModel = id)
                    }
                )
                modelSlot = null
            },
            onAddModel = { providerId ->
                if (providers.isEmpty()) {
                    modelSlot = null
                    showAddProvider = true
                } else {
                    addModelForSlot = slot
                    modelSlot = null
                    addModelSlot = SharedAddModelTarget.Text(providerId)
                }
            },
        )
    }

    addModelSlot?.let { target ->
        val providerChoices = when (target) {
            is SharedAddModelTarget.Text -> providers.map { it.id to it.label }
            SharedAddModelTarget.TTS -> listOf("gemini" to "Gemini", "fish" to "Fish")
            SharedAddModelTarget.FISH_VOICE -> listOf("fish" to "Fish")
        }
        SharedAddModelDialog(
            strings = strings,
            title = when (target) {
                is SharedAddModelTarget.Text -> strings.addModelTitle
                SharedAddModelTarget.TTS -> strings.addTtsModelAction
                SharedAddModelTarget.FISH_VOICE -> strings.addVoiceAction
            },
            providerChoices = providerChoices,
            initialProvider = (target as? SharedAddModelTarget.Text)?.providerId.orEmpty(),
            nameLabel = when (target) {
                SharedAddModelTarget.FISH_VOICE -> strings.voiceNameLabel
                else -> strings.modelNameLabel
            },
            onDismiss = { addModelSlot = null },
            onAdd = { providerId, modelId, name ->
                when (target) {
                    is SharedAddModelTarget.Text -> {
                        val id = "$providerId:${modelId.trim().removePrefix("models/")}"
                        val updated = currentSettings.withCustomModel(providerId, modelId, name)
                        // Adding a model from a feature's picker selects it for
                        // that feature immediately; adding it from the generic
                        // button leaves the current selection alone.
                        updateSettings(
                            when (addModelForSlot) {
                                SharedModelSlot.ALL -> updated.copy(modelForAll = id)
                                SharedModelSlot.DEFINE -> updated.copy(defineModel = id)
                                SharedModelSlot.SUMMARIZE -> updated.copy(summarizeModel = id)
                                SharedModelSlot.RECAP -> updated.copy(recapModel = id)
                                null -> updated
                            }
                        )
                        addModelForSlot = null
                    }
                    SharedAddModelTarget.TTS -> {
                        val cleaned = modelId.trim().removePrefix("models/")
                        updateSettings(
                            currentSettings
                                .withCustomTtsModel(providerId, cleaned, name)
                                .copy(ttsModel = "$providerId:$cleaned")
                        )
                    }
                    SharedAddModelTarget.FISH_VOICE -> {
                        val cleaned = modelId.trim()
                        updateSettings(
                            currentSettings
                                .withCustomTtsModel("fish", cleaned, name)
                                .copy(ttsSpeakerId = cleaned)
                        )
                    }
                }
                addModelSlot = null
            },
        )
    }
}

/** Which feature's model the picker is editing. */
private enum class SharedModelSlot { ALL, DEFINE, SUMMARIZE, RECAP }

private sealed interface SharedAddModelTarget {
    data class Text(val providerId: String) : SharedAddModelTarget
    data object TTS : SharedAddModelTarget
    data object FISH_VOICE : SharedAddModelTarget
}

/** Maps a stored TTS model id back to a displayable option, including the
 * legacy Live model so old selections stay visible until changed. */
private fun String.toTtsOptionIfKnown(): List<ReaderAiModelOption> {
    if (isBlank()) return emptyList()
    if (this == com.aryan.reader.shared.GEMINI_CLOUD_TTS_MODEL_ID) {
        return listOf(ReaderAiModelOption("gemini", com.aryan.reader.shared.GEMINI_CLOUD_TTS_MODEL))
    }
    val parsed = parseReaderAiModelId(this) ?: return emptyList()
    return listOf(ReaderAiModelOption(parsed.first, parsed.second))
}

@Composable
private fun SharedProviderRow(
    provider: ReaderAiProvider,
    maskedKey: String,
    modelCount: Int,
    loading: Boolean,
    failure: ReaderAiModelListFailure?,
    strings: SharedAiSettingsStrings,
    onRemove: () -> Unit,
    badge: String? = null,
    supportingText: String? = null,
) {
    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(provider.label)
                // "Custom" means the URL is not one the app already knows;
                // presets added from the list are normal providers.
                val rowBadge = badge ?: strings.customProviderBadge
                    .takeIf { !isKnownReaderAiProviderBaseUrl(provider.baseUrl) }
                if (rowBadge != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Text(
                            rowBadge,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        supportingContent = {
            Column {
                Text(maskedKey.ifBlank { strings.noKeySaved })
                if (supportingText != null) {
                    Text(
                        supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    return@Column
                }
                when {
                    loading -> Text("Loading models…", style = MaterialTheme.typography.bodySmall)
                    maskedKey.isBlank() -> Text(
                        strings.modelsNeedKeyHint,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    failure != null -> Text(
                        strings.modelsUnavailableHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    modelCount > 0 -> Text(
                        strings.modelsCountLabel(modelCount),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = null)
            }
        },
    )
}

/**
 * Full model picker: search, grouped by provider, plus a hand-entry path.
 *
 * A dropdown was fine for six hardcoded models; an OpenAI-compatible provider
 * can return hundreds, and a retired id has to stay visible so the user can see
 * what broke and replace it.
 */
@Composable
private fun SharedAiModelPickerDialog(
    title: String,
    selectedId: String,
    options: List<ReaderAiModelOption>,
    providers: List<ReaderAiProvider>,
    providerKeys: Set<String>,
    modelFailures: Map<String, ReaderAiModelListFailure>,
    strings: SharedAiSettingsStrings,
    onDismiss: () -> Unit,
    onSelected: (String) -> Unit,
    onAddModel: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(options, query) {
        if (query.isBlank()) {
            options
        } else {
            options.filter {
                it.name.contains(query, ignoreCase = true) || it.label.contains(query, ignoreCase = true)
            }
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.provider } }
    val providerOrder = providers.map { it.id }.filter { grouped.containsKey(it) } +
        grouped.keys.filter { id -> providers.none { it.id == id } }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(SharedSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(SharedSpacing.Sm),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(strings.searchModelsLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    item {
                        DropdownMenuItem(
                            text = { Text(strings.noModelSelected) },
                            onClick = { onSelected("") },
                            trailingIcon = if (selectedId.isBlank()) {
                                { Icon(Icons.Default.Check, contentDescription = null) }
                            } else null,
                        )
                    }
                    providerOrder.forEach { providerId ->
                        val models = grouped[providerId].orEmpty()
                        if (models.isEmpty()) return@forEach
                        item(key = "header-$providerId") {
                            Text(
                                providers.firstOrNull { it.id == providerId }?.label
                                    ?: providerId.replaceFirstChar { it.uppercaseChar() },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(
                                    start = SharedSpacing.Md,
                                    top = SharedSpacing.Md,
                                    bottom = SharedSpacing.Xs,
                                ),
                            )
                        }
                        items(models, key = { it.id }) { option ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(option.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (option.label != option.name && option.label.contains(" · ")) {
                                            Text(
                                                option.label.substringAfter(" · "),
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                },
                                onClick = { onSelected(option.id) },
                                trailingIcon = if (option.id == selectedId) {
                                    { Icon(Icons.Default.Check, contentDescription = null) }
                                } else null,
                            )
                        }
                    }
                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = SharedSpacing.Sm))
                        DropdownMenuItem(
                            text = { Text(strings.addModelAction) },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                            onClick = { onAddModel(providers.firstOrNull()?.id.orEmpty()) },
                        )
                    }
                    providerOrder.filter { modelFailures.containsKey(it) }.forEach { id ->
                        item(key = "failure-$id") {
                            Text(
                                "${providers.firstOrNull { it.id == id }?.label ?: id}: ${strings.modelsUnavailableHint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(SharedSpacing.Md),
                            )
                        }
                    }
                    // Providers with no list and no error: say why, otherwise a
                    // keyless Gemini/Groq looks like an app with no models.
                    providers.filter { grouped[it.id].isNullOrEmpty() && !modelFailures.containsKey(it.id) }
                        .forEach { provider ->
                            item(key = "empty-${provider.id}") {
                                Text(
                                    "${provider.label}: " + if (provider.id in providerKeys) {
                                        strings.modelsUnavailableHint
                                    } else {
                                        strings.modelsNeedKeyHint
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(SharedSpacing.Md),
                                )
                            }
                        }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text(strings.cancelAction) }
                }
            }
        }
    }
}

/** What the add-provider flow is building: a known preset or a manual one. */
private sealed interface SharedProviderDraft {
    data class Preset(val preset: ReaderAiProviderPreset) : SharedProviderDraft
    data object Custom : SharedProviderDraft
}

/**
 * Step 1 of adding a provider: a bounded, scrollable list instead of a
 * dropdown. A dropdown with twenty entries is taller than the screen, and its
 * popup window places the last entries under the system navigation bar.
 */
@Composable
private fun SharedProviderPickerDialog(
    strings: SharedAiSettingsStrings,
    availablePresets: List<ReaderAiProviderPreset>,
    onDismiss: () -> Unit,
    onPickPreset: (ReaderAiProviderPreset) -> Unit,
    onPickCustom: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(SharedSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(SharedSpacing.Xs),
            ) {
                Text(strings.addProviderTitle, style = MaterialTheme.typography.titleLarge)
                Text(
                    strings.providerPresetKnownHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(availablePresets, key = { it.id }) { preset ->
                        ListItem(
                            headlineContent = { Text(preset.label) },
                            supportingContent = { Text(preset.baseUrl, style = MaterialTheme.typography.bodySmall) },
                            modifier = Modifier.clickable { onPickPreset(preset) },
                        )
                    }
                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = SharedSpacing.Xs))
                        ListItem(
                            headlineContent = { Text(strings.providerPresetCustom) },
                            supportingContent = {
                                Text(strings.providerBaseUrlHint, style = MaterialTheme.typography.bodySmall)
                            },
                            modifier = Modifier.clickable(onClick = onPickCustom),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text(strings.cancelAction) }
                }
            }
        }
    }
}

/** Step 2: only the key is required for a preset; custom also needs name + URL. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedAddProviderDialog(
    strings: SharedAiSettingsStrings,
    draft: SharedProviderDraft,
    existingIds: List<String>,
    existingBaseUrls: Set<String>,
    onDismiss: () -> Unit,
    onAdd: (ReaderAiCustomProvider) -> Unit,
) {
    val preset = (draft as? SharedProviderDraft.Preset)?.preset
    var label by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var maxCompletionTokens by remember(preset?.id) {
        mutableStateOf(preset?.maxTokensField == READER_AI_MAX_COMPLETION_TOKENS_FIELD)
    }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.addProviderTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SharedSpacing.Sm)) {
                if (preset != null) {
                    Text(preset.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        preset.baseUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        strings.providerPresetKnownHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(strings.providerNameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text(strings.providerBaseUrlLabel) },
                        placeholder = { Text(strings.providerBaseUrlHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(strings.apiKeyLabel) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = maxCompletionTokens,
                        onCheckedChange = { maxCompletionTokens = it },
                    )
                    Text(
                        strings.providerAdvancedLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Text(
                    strings.providerAdvancedDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val key = normalizedAiKeyEntry(apiKey).orEmpty()
                val maxTokensField = if (maxCompletionTokens) {
                    READER_AI_MAX_COMPLETION_TOKENS_FIELD
                } else {
                    READER_AI_MAX_TOKENS_FIELD
                }
                val provider = if (preset != null) {
                    preset.toCustomProvider(key, existingIds)
                } else {
                    val cleanLabel = label.trim()
                    if (cleanLabel.isBlank()) {
                        error = strings.providerNameRequired
                        return@TextButton
                    }
                    val cleanUrl = normalizeReaderAiBaseUrl(baseUrl)
                    if (cleanUrl == null) {
                        error = strings.providerBaseUrlInvalid
                        return@TextButton
                    }
                    ReaderAiCustomProvider(
                        id = readerAiProviderSlug(cleanLabel, existingIds),
                        label = cleanLabel,
                        baseUrl = cleanUrl,
                        apiKey = key,
                        maxTokensField = maxTokensField,
                    )
                }
                if (provider.baseUrl.trimEnd('/') in existingBaseUrls) {
                    error = strings.providerAlreadyAdded
                    return@TextButton
                }
                onAdd(provider)
            }) { Text(strings.addProviderAction) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancelAction) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedAddModelDialog(
    strings: SharedAiSettingsStrings,
    title: String,
    providerChoices: List<Pair<String, String>>,
    initialProvider: String,
    nameLabel: String,
    onDismiss: () -> Unit,
    onAdd: (providerId: String, modelId: String, name: String) -> Unit,
) {
    var providerId by remember {
        mutableStateOf(
            initialProvider.takeIf { id -> providerChoices.any { it.first == id } }
                ?: providerChoices.firstOrNull()?.first.orEmpty()
        )
    }
    var modelId by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SharedSpacing.Sm)) {
                if (providerChoices.size > 1) {
                    SharedExposedDropdownMenuField(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        modifier = Modifier.fillMaxWidth(),
                        field = {
                            OutlinedTextField(
                                value = providerChoices.firstOrNull { it.first == providerId }?.second
                                    ?: strings.providerLabel,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(strings.providerLabel) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                    ) {
                        providerChoices.forEach { (id, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    providerId = id
                                    expanded = false
                                },
                                trailingIcon = if (id == providerId) {
                                    { Icon(Icons.Default.Check, contentDescription = null) }
                                } else null,
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text(strings.modelIdLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(nameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (modelId.isBlank()) {
                    error = strings.modelIdRequired
                    return@TextButton
                }
                onAdd(providerId, modelId.trim().removePrefix("models/"), name.trim())
            }) { Text(strings.addModelAction) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancelAction) } },
    )
}

/** Outcome of a key save/delete, rendered as a persistent banner. */
internal sealed interface SharedAiSettingsBanner {
    val message: String

    data class Success(override val message: String) : SharedAiSettingsBanner
    data class Error(override val message: String) : SharedAiSettingsBanner
}

/**
 * One-line readout of which backend the current model + keys will actually use.
 *
 * Android parity: a BYOK key always wins over spending credits, Fish before
 * Gemini (`TtsService.audioGenerator`). The previous screen said nothing about
 * this, so a misconfigured setup (e.g. a Fish model selected with only a Gemini
 * key saved) looked configured while quietly spending credits — or, with no
 * credits, silently doing nothing.
 */
@Composable
private fun CloudTtsBackendStatusLine(
    backend: CloudTtsBackend,
    modelLabel: String,
) {
    val (text, isError) = when (backend) {
        CloudTtsBackend.FISH_BYOK -> "Uses your Fish Audio key — no credits spent." to false
        CloudTtsBackend.GEMINI_BYOK -> "Uses your Gemini key — no credits spent." to false
        CloudTtsBackend.WORKER -> "No key for this model, so your wallet pays per chunk." to false
        CloudTtsBackend.UNAVAILABLE ->
            "Not ready: this model has no matching saved key. Save a ${if (modelLabel.startsWith("fish")) "Fish Audio" else "Gemini"} key, or sign in to use the wallet." to true
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SharedAiSettingsBannerRow(
    banner: SharedAiSettingsBanner,
    onDismiss: () -> Unit,
) {
    val isError = banner is SharedAiSettingsBanner.Error
    Surface(
        color = if (isError) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(
                start = SharedSpacing.Md,
                top = SharedSpacing.Sm,
                bottom = SharedSpacing.Sm,
                end = SharedSpacing.Xs,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = banner.message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            // No explicit size: IconButton's 48dp touch target is the minimum, and the 32dp
            // modifier made the dismiss action the smallest hit area on the screen.
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = if (isError) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun SharedAiModelSelector(
    title: String,
    description: String,
    value: String,
    hasSelection: Boolean,
    strings: SharedAiSettingsStrings,
    onOpen: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(
            onClick = onOpen,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    strings.modelLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    value.ifBlank { strings.noModelSelected },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        if (!hasSelection) {
            Text(
                strings.noModelSelected,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
/** Same mask policy as Android's provider rows (`sk-...abc`). */
private fun maskSavedKey(value: String): String {
    val trimmed = value.trim()
    return when {
        trimmed.isBlank() -> ""
        trimmed.length <= 6 -> "***"
        else -> "${trimmed.take(3)}...${trimmed.takeLast(3)}"
    }
}
